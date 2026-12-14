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
    val firstMeaningfulChar = value.indexOfFirst { !it.isWhitespace() }
    val needsFormulaProtection = firstMeaningfulChar >= 0 &&
        value[firstMeaningfulChar] in "=+-@"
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

        val allJobIds = jobs.map { it.jobId }
        val events = jobEventDao.getAllEventsList().filter { it.jobId in allJobIds }
        val chipLevelData = chipLevelRepo.chipLevelData.value
        val partsOrders = partsOrderRepo.getAllPendingStates().filter { it.jobId in allJobIds }

        val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "JobSheetBook_backup_$timestamp.${format.extension}"
        val file = File(downloadsDir, fileName)

        if (format == ExportFormat.JSON) {
            val exportMap = mapOf(
                "export_date" to exportTimestamp(),
                "scope" to scope.name.lowercase(),
                // Device passwords are local-only secrets and must never be included in exports.
                "jobs" to jobs.map { it.copy(devicePassword = "") },
                "events" to events,
                "chip_level_info" to chipLevelData.values.filter { it.jobId in allJobIds },
                "parts_orders" to partsOrders
            )
            file.writeText(gson.toJson(exportMap))
        } else {
            // CSV Format
            val sb = StringBuilder()
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            // Write Jobs
            sb.appendLine("job_id,display_id,customer_name,device_make,device_model,status,remarks,created_at,chip_level_status,tm_cost,final_cost")
            for (job in jobs) {
                val chipInfo = chipLevelData[job.jobId]
                val tmStatus = TechMechStatusUtil.getOutcomeLabel(job.status)
                val tmCost = chipInfo?.tmCost ?: 0
                val finalCost = CostUtil.resolveFinalCost(job.finalCost, chipInfo?.finalCost, job.finalCostManualOverride)
                val dateStr = dateFormat.format(Date(job.createdAt))
                sb.appendLine("${job.jobId},${csvText(job.displayId)},${csvText(job.customerName)},${csvText(job.make)},${csvText(job.model)},${csvText(job.status)},${csvText(job.remarks)},$dateStr,${csvText(tmStatus)},$tmCost,$finalCost")
            }
            file.writeText(sb.toString())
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

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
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
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "JobSheetBook_customers_$timestamp.${format.extension}"
        val file = File(downloadsDir, fileName)

        if (format == ExportFormat.JSON) {
            val exportMap = mapOf(
                "export_date" to exportTimestamp(),
                "scope" to scope.name.lowercase(),
                "customer_count" to customerList.size,
                "customers" to customerList
            )
            file.writeText(gson.toJson(exportMap))
        } else {
            val sb = StringBuilder()
            sb.appendLine("customer_name,phone_number,device_brand,device_model,first_visit,last_visit,job_count")
            for (c in customerList) {
                sb.appendLine("${csvText(c["name"].toString())},${csvText(c["phone"].toString())},${csvText(c["device_brand"].toString())},${csvText(c["device_model"].toString())},${csvText(c["first_visit"].toString())},${csvText(c["last_visit"].toString())},${c["job_count"]}")
            }
            file.writeText(sb.toString())
        }
        file
    }

    suspend fun restoreDatabase(file: File): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val jsonString = file.readText()
            val type = object : TypeToken<Map<String, Any>>() {}.type
            val map: Map<String, Any> = gson.fromJson(jsonString, type)

            if (!map.containsKey("jobs")) {
                throw IllegalArgumentException("Invalid backup file: Missing jobs data.")
            }

            val jobsJson = gson.toJson(map["jobs"])
            val jobsType = object : TypeToken<List<JobEntity>>() {}.type
            val jobs: List<JobEntity> = gson.fromJson(jobsJson, jobsType)

            val eventsJson = gson.toJson(map["events"])
            val eventsType = object : TypeToken<List<JobEventEntity>>() {}.type
            val events: List<JobEventEntity> = gson.fromJson(eventsJson, eventsType) ?: emptyList()

            val chipJson = gson.toJson(map["chip_level_info"])
            val chipType = object : TypeToken<List<ChipLevelInfo>>() {}.type
            val chips: List<ChipLevelInfo> = gson.fromJson(chipJson, chipType) ?: emptyList()

            val partsJson = gson.toJson(map["parts_orders"])
            val partsType = object : TypeToken<List<PartsOrderState>>() {}.type
            val parts: List<PartsOrderState> = gson.fromJson(partsJson, partsType) ?: emptyList()

            val customersMap = jobs.groupBy { job ->
                if (job.customerPhone.isNotBlank()) "phone:${job.customerPhone}" else "walkin:${job.jobId}"
            }
            val now = System.currentTimeMillis()
            val customersToInsert = customersMap.mapNotNull { (_, customerJobs) ->
                val validJobs = customerJobs.sortedBy { it.createdAt }
                if (validJobs.isEmpty()) return@mapNotNull null
                val latestJob = validJobs.last()
                val name = validJobs.maxByOrNull { it.createdAt }?.customerName ?: ""
                val phone = latestJob.customerPhone
                if (phone.isBlank()) return@mapNotNull null
                CustomerEntity(phone, name, now, false)
            }.distinctBy { it.phoneNumber }
            
            val maxJobId = jobs.maxOfOrNull { it.jobId } ?: 0L
            val restoredJobs = jobs.map { it.copy(lastModified = now) }
            val restoredEvents = events.map { it.copy(lastModified = now) }
            val restoredChips = chips.map { it.copy(lastSyncUpdate = now) }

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
            }

            val previousChips = chipLevelRepo.getAllRecords()
            val previousParts = partsOrderRepo.partsData.value.values.toList()

            appDatabase.withTransaction<Unit> {
                // Delete current data
                jobDao.deleteAllJobs()
                jobEventDao.deleteAllEvents()
                appDatabase.customerDao().deleteAllCustomers()
                appDatabase.jobDeletionDao().clearAll()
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

                jobDao.saveJobIdSequence(JobIdSequenceEntity(JobIdSequenceEntity.SINGLETON_ID, maxJobId + 1))

                if (outboxEntries.isNotEmpty()) {
                    appDatabase.syncOutboxDao().upsertAll(outboxEntries)
                }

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
        // 1. Force WAL checkpoint
        appDatabase.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
            if (cursor.moveToFirst()) {
                val isBlocked = cursor.getInt(0)
            }
        }

        val dbFile = context.getDatabasePath("jobsheet_db")
        if (!dbFile.exists()) {
            throw java.lang.IllegalStateException("Database file not found")
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "JobSheetBook_snapshot_$timestamp.db"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.sqlite3")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/JobSheetBook")
            }

            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), contentValues)
                ?: throw java.lang.IllegalStateException("Failed to create MediaStore entry")

            context.contentResolver.openOutputStream(uri)?.use { output ->
                FileInputStream(dbFile).use { input ->
                    input.copyTo(output)
                }
            } ?: throw java.lang.IllegalStateException("Failed to open output stream")

            return@withContext "Documents/JobSheetBook/$fileName"
        } else {
            // Fallback for API 24-28
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val appDir = File(docsDir, "JobSheetBook")
            if (!appDir.exists()) {
                appDir.mkdirs()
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
}
