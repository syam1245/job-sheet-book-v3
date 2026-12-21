package com.example.jobsheetbook.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.room.withTransaction
import com.example.jobsheetbook.data.local.AppDatabase
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.local.entities.WorkDayEntity
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.entities.JobIdSequenceEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.repository.PartsOrderState
import com.example.jobsheetbook.data.sync.SyncPreferences
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

enum class ExportScope { ACTIVE_ONLY, FULL_HISTORY }
enum class CustomerScope { ACTIVE_ONLY, ALL }
enum class ExportFormat(val extension: String) { CSV("csv"), JSON("json") }

private fun csvText(value: String): String {
    val firstMeaningfulChar = value.indexOfFirst { !it.isWhitespace() && it != '\u00A0' }
    val needsFormulaProtection = (firstMeaningfulChar >= 0 && value[firstMeaningfulChar] in "=+-@") ||
        value.startsWith('\t') || value.startsWith('\r') || value.startsWith('\n')
    val safeValue = if (needsFormulaProtection) "'$value" else value
    return "\"${safeValue.replace("\"", "\"\"")}\""
}

private fun exportTimestamp(): String = SimpleDateFormat(
    "yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT
).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

@Singleton
class DataExportManager @Inject constructor(
    private val appDatabase: AppDatabase,
    private val jobDao: JobDao,
    private val jobEventDao: JobEventDao,
    private val chipLevelRepo: ChipLevelRepository,
    private val partsOrderRepo: PartsOrderRepository,
    private val syncPreferences: SyncPreferences,
    @ApplicationContext private val context: Context
) {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    suspend fun exportDatabase(scope: ExportScope, format: ExportFormat): File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val allDbJobs = jobDao.getAllJobsList()
        val jobs = if (scope == ExportScope.ACTIVE_ONLY) {
            allDbJobs.filter { !it.isDeleted && !it.isArchived && !it.status.equals("Delivered", ignoreCase = true) && !it.status.equals("Return", ignoreCase = true) }
        } else {
            allDbJobs
        }

        val allJobIds = jobs.map { it.jobId }.toSet()
        val events = jobEventDao.getAllEventsList().filter { it.jobId in allJobIds }
        val chipLevelData = chipLevelRepo.chipLevelData.value
        val partsOrders = partsOrderRepo.getAllPendingStates().filter { it.jobId in allJobIds }

        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())
        val fileName = "JobSheetBook_backup_$timestamp.${format.extension}"
        val file = File(downloadsDir, fileName)

        if (format == ExportFormat.JSON) {
            val componentRates = appDatabase.componentRateDao().getAllRatesList().filter { !it.isDeleted }
            val workDays = appDatabase.workDayDao().getAllWorkDaysList().filter { !it.isDeleted }
            val displaySeq = syncPreferences.getRawDisplayJobSequence()
            val exportMap = mapOf(
                "export_date" to exportTimestamp(),
                "scope" to scope.name.lowercase(Locale.ROOT),
                // Device passwords are local-only secrets and must never be included in exports.
                "jobs" to jobs.map { it.copy(devicePassword = "") },
                "events" to events,
                "chip_level_info" to chipLevelData.values.filter { it.jobId in allJobIds },
                "parts_orders" to partsOrders,
                "component_rates" to componentRates,
                "work_days" to workDays,
                "display_job_sequence" to displaySeq?.let { mapOf("year" to it.first, "last_serial" to it.second) }
            )
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                gson.toJson(exportMap, writer)
            }
        } else {
            // Stream CSV with UTF-8 BOM so Excel renders ₹ and non-ASCII text properly.
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write("\uFEFF")
                writer.appendLine("job_id,display_id,customer_name,device_make,device_model,status,remarks,created_at,chip_level_status,tm_cost,final_cost")
                for (job in jobs) {
                    val chipInfo = chipLevelData[job.jobId]
                    val tmStatus = TechMechStatusUtil.getOutcomeLabel(job.status)
                    val tmCost = chipInfo?.tmCost ?: 0
                    val finalCost = CostUtil.resolveFinalCost(job.finalCost, chipInfo?.finalCost, job.finalCostManualOverride)
                    val dateStr = dateFormat.format(Date(job.createdAt))
                    writer.appendLine("${job.jobId},${csvText(job.displayId)},${csvText(job.customerName)},${csvText(job.make)},${csvText(job.model)},${csvText(job.status)},${csvText(job.remarks)},$dateStr,${csvText(tmStatus)},$tmCost,$finalCost")
                }
            }
        }
        file
    }

    suspend fun exportCustomerList(scope: CustomerScope, format: ExportFormat): File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val allDbJobs = jobDao.getAllJobsList()
        val scopedJobs = if (scope == CustomerScope.ACTIVE_ONLY) {
            allDbJobs.filter {
                !it.isDeleted && !it.isArchived &&
                    !it.status.equals("Delivered", ignoreCase = true) &&
                    !it.status.equals("Return", ignoreCase = true)
            }
        } else {
            allDbJobs.filter { !it.isDeleted }
        }

        // Group by phone number when present; keep each blank-phone walk-in job distinct.
        val customersMap = scopedJobs.groupBy { job ->
            if (job.customerPhone.isNotBlank()) "phone:${job.customerPhone}" else "walkin:${job.jobId}"
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val customerList = customersMap.mapNotNull { (_, customerJobs) ->
            val validJobs = customerJobs.sortedBy { it.createdAt }
            if (validJobs.isEmpty()) return@mapNotNull null

            val latestJob = validJobs.last()
            val name = validJobs.maxByOrNull { it.createdAt }?.customerName ?: ""
            val phone = latestJob.customerPhone
            val devices = validJobs.map { "${it.make} ${it.model}" }.distinct()
            val firstVisit = dateFormat.format(Date(validJobs.minOf { it.createdAt }))
            val lastVisit = dateFormat.format(Date(validJobs.maxOf { it.createdAt }))
            
            mapOf(
                "name" to name,
                "phone" to phone,
                "device_brand" to latestJob.make,
                "device_model" to latestJob.model,
                "devices" to devices,
                "first_visit" to firstVisit,
                "last_visit" to lastVisit,
                "job_count" to validJobs.size
            )
        }.sortedBy { it["name"].toString() }

        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())
        val fileName = "JobSheetBook_customers_$timestamp.${format.extension}"
        val file = File(downloadsDir, fileName)

        if (format == ExportFormat.JSON) {
            val exportMap = mapOf(
                "export_date" to exportTimestamp(),
                "scope" to scope.name.lowercase(Locale.ROOT),
                "customer_count" to customerList.size,
                "customers" to customerList
            )
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                gson.toJson(exportMap, writer)
            }
        } else {
            // Stream CSV with UTF-8 BOM so Excel renders non-ASCII text properly.
            file.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write("\uFEFF")
                writer.appendLine("customer_name,phone_number,device_brand,device_model,first_visit,last_visit,job_count")
                for (c in customerList) {
                    writer.appendLine("${csvText(c["name"].toString())},${csvText(c["phone"].toString())},${csvText(c["device_brand"].toString())},${csvText(c["device_model"].toString())},${csvText(c["first_visit"].toString())},${csvText(c["last_visit"].toString())},${c["job_count"]}")
                }
            }
        }
        file
    }

    suspend fun readBackupScope(file: File): String? = withContext(Dispatchers.IO) {
        try {
            if (!file.exists() || file.length() > MAX_BACKUP_FILE_BYTES) return@withContext null
            val type = object : TypeToken<Map<String, Any?>>() {}.type
            val map: Map<String, Any?> = file.bufferedReader(Charsets.UTF_8).use { reader ->
                gson.fromJson(reader, type)
            } ?: return@withContext null
            (map["scope"] as? String)?.lowercase(Locale.ROOT)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun restoreDatabase(file: File): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            if (!file.exists() || file.length() > MAX_BACKUP_FILE_BYTES) {
                throw IllegalArgumentException("Backup file is missing or exceeds maximum supported size.")
            }
            val type = object : TypeToken<Map<String, Any?>>() {}.type
            val map: Map<String, Any?> = file.bufferedReader(Charsets.UTF_8).use { reader ->
                gson.fromJson(reader, type)
            } ?: throw IllegalArgumentException("Invalid backup file: Empty or malformed JSON.")

            val rawJobs = map["jobs"]
            if (rawJobs !is List<*>) {
                throw IllegalArgumentException("Invalid backup file: Missing or invalid jobs array.")
            }

            // Parse via JobEntity.fromMap so omitted fields from older backups get safe Kotlin defaults,
            // devicePassword is always stripped, and generic collections are safely type-checked.
            val jobs: List<JobEntity> = rawJobs.mapNotNull { elem ->
                val rawMap = elem as? Map<*, *> ?: return@mapNotNull null
                val stringKeyMap = rawMap.entries.mapNotNull { (k, v) ->
                    (k as? String)?.let { it to v }
                }.toMap()
                JobEntity.fromMap(stringKeyMap)
            }

            val validJobs = jobs.filter { it.jobId > 0L }.distinctBy { it.jobId }
            if (validJobs.isEmpty() && jobs.isNotEmpty()) {
                throw IllegalArgumentException("Invalid backup file: No valid job records found.")
            }

            val eventsJson = gson.toJson(map["events"])
            val eventsType = object : TypeToken<List<JobEventEntity>>() {}.type
            val events: List<JobEventEntity> = gson.fromJson(eventsJson, eventsType) ?: emptyList()

            val chipJson = gson.toJson(map["chip_level_info"])
            val chipType = object : TypeToken<List<ChipLevelInfo>>() {}.type
            val chips: List<ChipLevelInfo> = gson.fromJson(chipJson, chipType) ?: emptyList()

            val partsJson = gson.toJson(map["parts_orders"])
            val partsType = object : TypeToken<List<PartsOrderState>>() {}.type
            val parts: List<PartsOrderState> = gson.fromJson(partsJson, partsType) ?: emptyList()

            val rawRates = map["component_rates"]
            val hasValidComponentRatesKey = rawRates is List<*>
            val restoredRates: List<ComponentRateEntity> = if (hasValidComponentRatesKey) {
                val ratesJson = gson.toJson(rawRates)
                val ratesType = object : TypeToken<List<ComponentRateEntity>>() {}.type
                gson.fromJson<List<ComponentRateEntity>>(ratesJson, ratesType)
                    ?.filter { it.id.isNotBlank() && it.name.isNotBlank() }
                    ?.map { it.copy(accountsCost = it.accountsCost.coerceAtLeast(0), customerPrice = it.customerPrice?.coerceAtLeast(0)) }
                    ?: emptyList()
            } else {
                emptyList()
            }

            val rawWorkDays = map["work_days"]
            val hasValidWorkDaysKey = rawWorkDays is List<*>
            val restoredWorkDays: List<WorkDayEntity> = if (hasValidWorkDaysKey) {
                val workDaysJson = gson.toJson(rawWorkDays)
                val workDaysType = object : TypeToken<List<WorkDayEntity>>() {}.type
                gson.fromJson<List<WorkDayEntity>>(workDaysJson, workDaysType)
                    ?.filter { it.dateKey.isNotBlank() && it.status.isNotBlank() }
                    ?: emptyList()
            } else {
                emptyList()
            }

            if (validJobs.isEmpty() && restoredRates.isEmpty() && restoredWorkDays.isEmpty()) {
                throw IllegalArgumentException("Invalid backup file: Refusing to wipe existing data with an empty backup.")
            }

            val customersMap = validJobs.groupBy { job ->
                if (job.customerPhone.isNotBlank()) "phone:${job.customerPhone}" else "walkin:${job.jobId}"
            }
            val now = System.currentTimeMillis()
            val customersToInsert = customersMap.mapNotNull { (_, customerJobs) ->
                val validCustomerJobs = customerJobs.sortedBy { it.createdAt }
                if (validCustomerJobs.isEmpty()) return@mapNotNull null
                val latestJob = validCustomerJobs.last()
                val name = validCustomerJobs.maxByOrNull { it.createdAt }?.customerName ?: ""
                val phone = latestJob.customerPhone
                if (phone.isBlank()) return@mapNotNull null
                CustomerEntity(phone, name, now, false)
            }.distinctBy { it.phoneNumber }

            val maxJobId = validJobs.maxOfOrNull { it.jobId } ?: 0L
            // Device passwords are local-only secrets; never import arbitrary passwords from backup files.
            val restoredJobs = validJobs.map {
                it.copy(
                    devicePassword = "",
                    finalCost = it.finalCost.coerceAtLeast(0),
                    lastModified = now
                )
            }
            val restoredEvents = events.filter { it.jobId > 0L && it.eventId.isNotBlank() }.map { it.copy(lastModified = now) }
            val restoredChips = chips.filter { it.jobId > 0L }.map { it.copy(lastSyncUpdate = now) }
            val stampedRates = restoredRates.map { it.copy(updatedAt = now) }
            val stampedWorkDays = restoredWorkDays.map { it.copy(updatedAt = now) }

            val outboxEntries = buildList {
                restoredJobs.forEach { job ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.jobKey(job.jobId),
                            entityType = SyncOutboxEntity.TYPE_JOB,
                            entityId = job.jobId.toString(),
                            updatedAt = job.lastModified
                        )
                    )
                }
                restoredEvents.forEach { event ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.eventKey(event.eventId),
                            entityType = SyncOutboxEntity.TYPE_EVENT,
                            entityId = event.eventId,
                            updatedAt = event.lastModified
                        )
                    )
                }
                customersToInsert.forEach { customer ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.customerKey(customer.phoneNumber),
                            entityType = SyncOutboxEntity.TYPE_CUSTOMER,
                            entityId = customer.phoneNumber,
                            updatedAt = customer.lastModified
                        )
                    )
                }
                restoredChips.forEach { chip ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.chipKey(chip.jobId),
                            entityType = SyncOutboxEntity.TYPE_CHIP,
                            entityId = chip.jobId.toString(),
                            updatedAt = chip.lastSyncUpdate
                        )
                    )
                }
                stampedRates.forEach { rate ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.rateKey(rate.id),
                            entityType = SyncOutboxEntity.TYPE_RATE,
                            entityId = rate.id,
                            updatedAt = rate.updatedAt
                        )
                    )
                }
                stampedWorkDays.forEach { workDay ->
                    add(
                        SyncOutboxEntity(
                            outboxKey = SyncOutboxEntity.workDayKey(workDay.dateKey),
                            entityType = SyncOutboxEntity.TYPE_WORK_DAY,
                            entityId = workDay.dateKey,
                            updatedAt = workDay.updatedAt
                        )
                    )
                }
            }

            val previousChips = chipLevelRepo.getAllRecords()
            val previousParts = partsOrderRepo.partsData.value.values.toList()

            appDatabase.withTransaction<Unit> {
                // Delete current data while preserving permanent-deletion tombstones so
                // previously deleted jobs cannot resurrect during the subsequent resync.
                jobDao.deleteAllJobs()
                jobEventDao.deleteAllEvents()
                appDatabase.customerDao().deleteAllCustomers()
                appDatabase.syncOutboxDao().clearAll()

                if (restoredJobs.isNotEmpty()) {
                    jobDao.insertJobs(restoredJobs)
                }

                if (restoredEvents.isNotEmpty()) {
                    jobEventDao.insertEvents(restoredEvents)
                }

                if (customersToInsert.isNotEmpty()) {
                    appDatabase.customerDao().insertCustomers(customersToInsert)
                }

                val existingNextId = jobDao.getStoredNextJobId() ?: JobIdSequenceEntity.FIRST_JOB_ID
                val nextJobId = maxOf(existingNextId, maxJobId + 1, JobIdSequenceEntity.FIRST_JOB_ID)
                jobDao.saveJobIdSequence(JobIdSequenceEntity(JobIdSequenceEntity.SINGLETON_ID, nextJobId))

                val (currentYear, _) = DisplayJobIdFormatter.yearAndMonth()
                val restoredMaxDisplaySerial = restoredJobs
                    .mapNotNull { it.displayJobId?.let(DisplayJobIdFormatter::parse) }
                    .filter { it.year == currentYear }
                    .maxOfOrNull { it.serial } ?: 0
                if (restoredMaxDisplaySerial > 0) {
                    syncPreferences.setDisplayJobSequence(currentYear, restoredMaxDisplaySerial)
                }

                if (outboxEntries.isNotEmpty()) {
                    appDatabase.syncOutboxDao().upsertAll(outboxEntries)
                }

                if (hasValidComponentRatesKey) {
                    appDatabase.componentRateDao().deleteAllRates()
                    if (stampedRates.isNotEmpty()) {
                        appDatabase.componentRateDao().upsertRates(stampedRates)
                    }
                }

                if (hasValidWorkDaysKey) {
                    appDatabase.workDayDao().deleteAllWorkDays()
                    if (stampedWorkDays.isNotEmpty()) {
                        appDatabase.workDayDao().upsertWorkDays(stampedWorkDays)
                    }
                }
            }

            // Update SharedPreferences ONLY after the Room transaction commits cleanly.
            try {
                chipLevelRepo.deleteAllRecords()
                partsOrderRepo.deleteAllStates()

                for (chip in restoredChips) {
                    chipLevelRepo.saveChipLevelInfo(chip, preserveLastModified = true)
                }

                for (part in parts) {
                    partsOrderRepo.saveState(part)
                }
            } catch (e: Exception) {
                chipLevelRepo.deleteAllRecords()
                partsOrderRepo.deleteAllStates()
                previousChips.forEach { chipLevelRepo.saveChipLevelInfo(it, preserveLastModified = true) }
                previousParts.forEach { partsOrderRepo.saveState(it) }
                throw e
            }

            syncPreferences.clearAllCursors()

            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("DataExportManager", "Failed to restore database", e)
            false
        }
    }

    fun getLocalDbSize(context: Context): String {
        val dbFile = context.getDatabasePath("jobsheet_db")
        val walFile = File(dbFile.path + "-wal")
        val shmFile = File(dbFile.path + "-shm")

        var totalBytes = 0L
        if (dbFile.exists()) totalBytes += dbFile.length()
        if (walFile.exists()) totalBytes += walFile.length()
        if (shmFile.exists()) totalBytes += shmFile.length()

        if (totalBytes == 0L) return "0 B"
        val kb = totalBytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            String.format(Locale.US, "%.2f KB", kb)
        }
    }

    suspend fun saveLocalDbSnapshot(context: Context): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        // 1. Force WAL checkpoint and fail if blocked so we never copy a partial/inconsistent database.
        appDatabase.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
            if (cursor.moveToFirst()) {
                val isBlocked = cursor.getInt(0)
                if (isBlocked != 0) {
                    throw IllegalStateException("Database is busy; please retry snapshot in a moment.")
                }
            }
        }

        val dbFile = context.getDatabasePath("jobsheet_db")
        if (!dbFile.exists()) {
            throw java.lang.IllegalStateException("Database file not found")
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        val fileName = "JobSheetBook_snapshot_$timestamp.db"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.sqlite3")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/JobSheetBook")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), contentValues)
                ?: throw java.lang.IllegalStateException("Failed to create MediaStore entry")

            try {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(dbFile).use { input ->
                        input.copyTo(output)
                    }
                } ?: throw java.lang.IllegalStateException("Failed to open output stream")

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, publishValues, null, null)
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }

            return@withContext "Documents/JobSheetBook/$fileName"
        } else {
            // Fallback for API 24-28
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val appDir = File(docsDir, "JobSheetBook")
            if (!appDir.exists() && !appDir.mkdirs()) {
                throw IllegalStateException("Failed to create snapshot directory")
            }
            val destFile = File(appDir, fileName)
            FileInputStream(dbFile).use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            return@withContext "Documents/JobSheetBook/$fileName"
        }
    }

    companion object {
        private const val MAX_BACKUP_FILE_BYTES = 50L * 1024L * 1024L
    }
}
