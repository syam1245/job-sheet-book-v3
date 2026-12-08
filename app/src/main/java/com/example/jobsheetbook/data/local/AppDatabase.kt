package com.example.jobsheetbook.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.jobsheetbook.data.local.dao.CustomerDao
import com.example.jobsheetbook.data.local.dao.JobDao
import com.example.jobsheetbook.data.local.dao.JobDeletionDao
import com.example.jobsheetbook.data.local.dao.JobEventDao
import com.example.jobsheetbook.data.local.dao.SyncOutboxDao
import com.example.jobsheetbook.data.local.entities.CustomerEntity
import com.example.jobsheetbook.data.local.entities.JobDeletionEntity
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.local.entities.JobIdSequenceEntity
import com.example.jobsheetbook.data.local.entities.SyncOutboxEntity

@Database(
    entities = [CustomerEntity::class, JobEntity::class, JobEventEntity::class, JobDeletionEntity::class, JobIdSequenceEntity::class, SyncOutboxEntity::class],
    version = 16,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun jobDao(): JobDao
    abstract fun jobDeletionDao(): JobDeletionDao
    abstract fun jobEventDao(): JobEventDao
    abstract fun syncOutboxDao(): SyncOutboxDao

    companion object {
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN estimatedCost INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE jobs ADD COLUMN finalCost INTEGER NOT NULL DEFAULT 0")
            }
        }
        
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN displayJobId TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                var hasLineItems = false
                try {
                    val cursor = db.query("PRAGMA table_info(jobs)")
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex != -1 && cursor.getString(nameIndex) == "lineItems") {
                            hasLineItems = true
                            break
                        }
                    }
                    cursor.close()
                } catch (_: Exception) {}

                if (!hasLineItems) {
                    try {
                        db.execSQL("ALTER TABLE jobs ADD COLUMN lineItems TEXT NOT NULL DEFAULT '[]'")
                    } catch (_: Exception) {}
                }

                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_jobs_customerPhone ON jobs (customerPhone)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_jobs_isDeleted_isArchived_status_createdAt ON jobs (isDeleted, isArchived, status, createdAt)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_jobs_isDeleted_dueDate ON jobs (isDeleted, dueDate)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_jobs_lastModified ON jobs (lastModified)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_job_events_jobId ON job_events (jobId)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_job_events_jobId_isDeleted_eventType_timestamp ON job_events (jobId, isDeleted, eventType, timestamp)") } catch (_: Exception) {}
                try { db.execSQL("CREATE INDEX IF NOT EXISTS index_customers_phoneNumber ON customers (phoneNumber)") } catch (_: Exception) {}
            }
        }

        private fun migrateJobsTableToV11(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS `jobs_new` (
                    `jobId` INTEGER NOT NULL,
                    `customerPhone` TEXT NOT NULL,
                    `customerName` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `itemType` TEXT NOT NULL,
                    `make` TEXT NOT NULL,
                    `model` TEXT NOT NULL,
                    `serialNumber` TEXT NOT NULL,
                    `devicePassword` TEXT NOT NULL,
                    `remarks` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `imagePaths` TEXT NOT NULL,
                    `accessories` TEXT NOT NULL,
                    `priority` TEXT NOT NULL,
                    `jobTypes` TEXT NOT NULL,
                    `dueDate` INTEGER,
                    `pendingReason` TEXT NOT NULL,
                    `estimatedCost` INTEGER NOT NULL,
                    `finalCost` INTEGER NOT NULL,
                    `lastModified` INTEGER NOT NULL,
                    `isDeleted` INTEGER NOT NULL,
                    `displayJobId` TEXT,
                    `isArchived` INTEGER NOT NULL,
                    `lineItems` TEXT NOT NULL DEFAULT '[]',
                    PRIMARY KEY(`jobId`)
                )
            """)

            var hasLineItems = false
            var hasEstimatedCost = false
            var hasFinalCost = false
            var hasDisplayJobId = false
            var hasIsArchived = false

            try {
                val cursor = db.query("PRAGMA table_info(jobs)")
                val nameIndex = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIndex != -1) {
                        when (cursor.getString(nameIndex)) {
                            "lineItems" -> hasLineItems = true
                            "estimatedCost" -> hasEstimatedCost = true
                            "finalCost" -> hasFinalCost = true
                            "displayJobId" -> hasDisplayJobId = true
                            "isArchived" -> hasIsArchived = true
                        }
                    }
                }
                cursor.close()
            } catch (_: Exception) {}

            val lineItemsSelect = if (hasLineItems) "COALESCE(lineItems, '[]')" else "'[]'"
            val estimatedCostSelect = if (hasEstimatedCost) "COALESCE(estimatedCost, 0)" else "0"
            val finalCostSelect = if (hasFinalCost) "COALESCE(finalCost, 0)" else "0"
            val displayJobIdSelect = if (hasDisplayJobId) "displayJobId" else "NULL"
            val isArchivedSelect = if (hasIsArchived) "COALESCE(isArchived, 0)" else "0"

            db.execSQL("""
                INSERT OR IGNORE INTO `jobs_new` (
                    `jobId`, `customerPhone`, `customerName`, `createdAt`, `itemType`, `make`, `model`, `serialNumber`,
                    `devicePassword`, `remarks`, `status`, `imagePaths`, `accessories`, `priority`, `jobTypes`, `dueDate`,
                    `pendingReason`, `estimatedCost`, `finalCost`, `lastModified`, `isDeleted`, `displayJobId`, `isArchived`, `lineItems`
                )
                SELECT 
                    `jobId`, `customerPhone`, `customerName`, `createdAt`, `itemType`, `make`, `model`, `serialNumber`,
                    `devicePassword`, `remarks`, `status`, `imagePaths`, `accessories`, `priority`, `jobTypes`, `dueDate`,
                    `pendingReason`, $estimatedCostSelect, $finalCostSelect, `lastModified`, `isDeleted`, $displayJobIdSelect, $isArchivedSelect, $lineItemsSelect
                FROM `jobs`
            """)

            db.execSQL("DROP TABLE `jobs`")
            db.execSQL("ALTER TABLE `jobs_new` RENAME TO `jobs`")

            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_customerPhone` ON `jobs` (`customerPhone`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_isDeleted_isArchived_status_createdAt` ON `jobs` (`isDeleted`, `isArchived`, `status`, `createdAt`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_isDeleted_dueDate` ON `jobs` (`isDeleted`, `dueDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_lastModified` ON `jobs` (`lastModified`)")

            try { db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_events_jobId` ON `job_events` (`jobId`)") } catch (_: Exception) {}
            try { db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_events_jobId_isDeleted_eventType_timestamp` ON `job_events` (`jobId`, `isDeleted`, `eventType`, `timestamp`)") } catch (_: Exception) {}
            try { db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_phoneNumber` ON `customers` (`phoneNumber`)") } catch (_: Exception) {}
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateJobsTableToV11(db)
            }
        }

        val MIGRATION_9_11 = object : Migration(9, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateJobsTableToV11(db)
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `job_deletions` (
                        `jobId` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`jobId`)
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `job_id_sequence` (
                        `id` INTEGER NOT NULL,
                        `nextId` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT OR IGNORE INTO `job_id_sequence` (`id`, `nextId`)
                    VALUES (
                        1,
                        MAX(
                            12983,
                            COALESCE((SELECT MAX(`jobId`) + 1 FROM `jobs`), 12983),
                            COALESCE((SELECT MAX(`jobId`) + 1 FROM `job_deletions`), 12983)
                        )
                    )
                """.trimIndent())

                val cursor = db.query("SELECT `jobId`, `devicePassword` FROM `jobs` WHERE `devicePassword` != ''")
                val legacyPasswords = mutableListOf<Pair<Long, String>>()
                try {
                    while (cursor.moveToNext()) {
                        legacyPasswords += cursor.getLong(0) to cursor.getString(1)
                    }
                } finally {
                    cursor.close()
                }
                legacyPasswords.forEach { (jobId, password) ->
                    db.execSQL(
                        "UPDATE `jobs` SET `devicePassword` = ? WHERE `jobId` = ?",
                        arrayOf(DevicePasswordCrypto.encrypt(password), jobId)
                    )
                }
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN finalCostManualOverride INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE `jobs_new` (
                        `jobId` INTEGER NOT NULL,
                        `customerPhone` TEXT NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `itemType` TEXT NOT NULL,
                        `make` TEXT NOT NULL,
                        `model` TEXT NOT NULL,
                        `serialNumber` TEXT NOT NULL,
                        `devicePassword` TEXT NOT NULL,
                        `remarks` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `imagePaths` TEXT NOT NULL,
                        `accessories` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `jobTypes` TEXT NOT NULL,
                        `dueDate` INTEGER,
                        `pendingReason` TEXT NOT NULL,
                        `finalCost` INTEGER NOT NULL,
                        `lastModified` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `displayJobId` TEXT,
                        `isArchived` INTEGER NOT NULL,
                        `lineItems` TEXT NOT NULL DEFAULT '[]',
                        `finalCostManualOverride` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`jobId`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `jobs_new` (
                        `jobId`, `customerPhone`, `customerName`, `createdAt`, `itemType`, `make`, `model`,
                        `serialNumber`, `devicePassword`, `remarks`, `status`, `imagePaths`, `accessories`,
                        `priority`, `jobTypes`, `dueDate`, `pendingReason`, `finalCost`, `lastModified`,
                        `isDeleted`, `displayJobId`, `isArchived`, `lineItems`, `finalCostManualOverride`
                    )
                    SELECT
                        `jobId`, `customerPhone`, `customerName`, `createdAt`, `itemType`, `make`, `model`,
                        `serialNumber`, `devicePassword`, `remarks`, `status`, `imagePaths`, `accessories`,
                        `priority`, `jobTypes`, `dueDate`, `pendingReason`, `finalCost`, `lastModified`,
                        `isDeleted`, `displayJobId`, `isArchived`, `lineItems`, `finalCostManualOverride`
                    FROM `jobs`
                """.trimIndent())
                db.execSQL("DROP TABLE `jobs`")
                db.execSQL("ALTER TABLE `jobs_new` RENAME TO `jobs`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_customerPhone` ON `jobs` (`customerPhone`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_isDeleted_isArchived_status_createdAt` ON `jobs` (`isDeleted`, `isArchived`, `status`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_isDeleted_dueDate` ON `jobs` (`isDeleted`, `dueDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jobs_lastModified` ON `jobs` (`lastModified`)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `sync_outbox` (
                        `outboxKey` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`outboxKey`)
                    )
                """.trimIndent())
            }
        }
    }
}
