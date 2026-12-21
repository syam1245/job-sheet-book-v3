package com.example.jobsheetbook.data.local.dao

import androidx.annotation.Keep
import androidx.paging.PagingSource
import androidx.room.*
import com.example.jobsheetbook.data.local.entities.JobEntity
import com.example.jobsheetbook.data.local.entities.JobIdSequenceEntity
import kotlinx.coroutines.flow.Flow

@Keep
data class DashboardSummaryCounts(
    @ColumnInfo(name = "totalCount")
    val totalCount: Int = 0,
    @ColumnInfo(name = "activeCount")
    val activeCount: Int = 0,
    @ColumnInfo(name = "receivedCount")
    val receivedCount: Int = 0,
    @ColumnInfo(name = "readyCount")
    val readyCount: Int = 0,
    @ColumnInfo(name = "inProgressCount")
    val inProgressCount: Int = 0,
    @ColumnInfo(name = "chipLevelCount")
    val chipLevelCount: Int = 0,
    @ColumnInfo(name = "returnCount")
    val returnCount: Int = 0,
    @ColumnInfo(name = "deliveredCount")
    val deliveredCount: Int = 0,
    @ColumnInfo(name = "newestCount")
    val newestCount: Int = 0,
    @ColumnInfo(name = "oldJobsCount")
    val oldJobsCount: Int = 0
)

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs WHERE isDeleted = 0 AND isArchived = 0 ORDER BY createdAt DESC, jobId DESC")
    fun getAllJobsPaging(): PagingSource<Int, JobEntity>

    @Query("SELECT * FROM jobs WHERE jobId = :jobId AND isDeleted = 0")
    suspend fun getJobById(jobId: Long): JobEntity?

    @Query("SELECT * FROM jobs WHERE jobId = :jobId AND isDeleted = 0")
    fun getJobByIdFlow(jobId: Long): Flow<JobEntity?>

    @Query("SELECT * FROM jobs WHERE jobId = :jobId")
    suspend fun getJobByIdIncludingDeleted(jobId: Long): JobEntity?

    @Query("""
        SELECT displayJobId FROM jobs
        WHERE displayJobId IS NOT NULL
          AND UPPER(displayJobId) LIKE '%' || :yearSuffix || '-%'
    """)
    suspend fun getDisplayJobIdsByYearSuffix(yearSuffix: String): List<String>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM jobs
            WHERE isDeleted = 0
              AND displayJobId IS NOT NULL
              AND UPPER(displayJobId) = UPPER(:displayJobId)
              AND (:excludeJobId IS NULL OR jobId != :excludeJobId)
        )
    """)
    suspend fun existsByDisplayJobId(displayJobId: String, excludeJobId: Long? = null): Boolean

    @Query("DELETE FROM jobs")
    suspend fun deleteAllJobs()

    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 1
          AND (:query = '' OR displayJobId LIKE '%' || :query || '%'
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%'
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%'
            OR customerName LIKE '%' || :query || '%'
            OR customerPhone LIKE '%' || :query || '%'
            OR make LIKE '%' || :query || '%'
            OR model LIKE '%' || :query || '%'
            OR remarks LIKE '%' || :query || '%')
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun searchDeletedJobs(query: String): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs 
        WHERE (:query = '' OR customerPhone LIKE '%' || :query || '%' OR displayJobId LIKE '%' || :query || '%' OR printf('D-%05d', jobId) LIKE '%' || :query || '%' OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' OR customerName LIKE '%' || :query || '%' OR make LIKE '%' || :query || '%' OR model LIKE '%' || :query || '%' OR remarks LIKE '%' || :query || '%')
        AND (
            (:status = 'Newest' AND status NOT IN ('Delivered', 'Return') AND isArchived = 0) OR
            (:status = 'Old-Jobs' AND createdAt < :ninetyDaysAgo) OR
            (:status = 'Chip-Level' AND (status LIKE '%Chip%Level%' OR status LIKE '%chip%level%') AND isArchived = 0) OR
            (:status = 'Delivered' AND status = 'Delivered') OR
            (:status = 'Return' AND status = 'Return') OR
            (:status = 'Work in-progress' AND status IN ('Work in-progress', 'In Progress', 'In-Progress', 'Pending') AND isArchived = 0) OR
            (:status NOT IN ('Newest', 'Old-Jobs', 'Chip-Level', 'Delivered', 'Return', 'Work in-progress') AND status = :status AND isArchived = 0)
        )
        AND isDeleted = 0
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun searchJobsByCategoryPaging(query: String, status: String, ninetyDaysAgo: Long): PagingSource<Int, JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE (:query = '' OR
            customerPhone LIKE '%' || :query || '%' 
            OR displayJobId LIKE '%' || :query || '%' 
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%' 
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' 
            OR customerName LIKE '%' || :query || '%'
            OR make LIKE '%' || :query || '%'
            OR model LIKE '%' || :query || '%'
            OR remarks LIKE '%' || :query || '%')
        AND isDeleted = 0
        AND isArchived = 0
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun searchActiveJobsWithQuery(query: String): PagingSource<Int, JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE (:query = '' OR
            customerPhone LIKE '%' || :query || '%' 
            OR displayJobId LIKE '%' || :query || '%' 
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%' 
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' 
            OR customerName LIKE '%' || :query || '%'
            OR make LIKE '%' || :query || '%'
            OR model LIKE '%' || :query || '%'
            OR remarks LIKE '%' || :query || '%')
        AND isDeleted = 0
        AND isArchived = 1
        ORDER BY jobId DESC
    """)
    fun searchColdStorageJobsWithQuery(query: String): PagingSource<Int, JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE (:query = '' OR
            customerPhone LIKE '%' || :query || '%' 
            OR displayJobId LIKE '%' || :query || '%' 
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%' 
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' 
            OR customerName LIKE '%' || :query || '%'
            OR make LIKE '%' || :query || '%'
            OR model LIKE '%' || :query || '%'
            OR remarks LIKE '%' || :query || '%')
        AND isDeleted = 0
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun searchAllJobsWithQuery(query: String): PagingSource<Int, JobEntity>

    @Query("""
        SELECT COUNT(*) FROM jobs 
        WHERE (
            status = :status 
            OR (:status = 'Chip-Level' AND (status LIKE '%Chip%Level%' OR status LIKE '%chip%level%'))
            OR (:status = 'Work in-progress' AND status IN ('Work in-progress', 'In Progress', 'In-Progress', 'Pending'))
        ) 
        AND (:status IN ('Delivered', 'Return') OR isArchived = 0)
        AND isDeleted = 0
    """)
    fun getStatusCount(status: String): Flow<Int>

    @Query("SELECT createdAt FROM jobs WHERE isDeleted = 0")
    fun getAllActiveJobCreationTimestamps(): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM jobs WHERE isDeleted = 0")
    fun getTotalJobsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM jobs WHERE isDeleted = 0 AND isArchived = 0 AND status NOT IN ('Delivered', 'Return')")
    fun getNewestJobsCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM jobs WHERE isDeleted = 0 AND createdAt < :ninetyDaysAgo")
    fun getOldJobsCount(ninetyDaysAgo: Long): Flow<Int>

    @Query("""
        SELECT 
            COUNT(*) AS totalCount,
            COALESCE(SUM(CASE WHEN status NOT IN ('Delivered', 'Return') AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS activeCount,
            COALESCE(SUM(CASE WHEN status = 'Received' AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS receivedCount,
            COALESCE(SUM(CASE WHEN status = 'Ready' AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS readyCount,
            COALESCE(SUM(CASE WHEN status IN ('Work in-progress', 'In Progress', 'In-Progress', 'Pending') AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS inProgressCount,
            COALESCE(SUM(CASE WHEN (status LIKE '%Chip%Level%' OR status LIKE '%chip%level%') AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS chipLevelCount,
            COALESCE(SUM(CASE WHEN status = 'Return' THEN 1 ELSE 0 END), 0) AS returnCount,
            COALESCE(SUM(CASE WHEN status = 'Delivered' THEN 1 ELSE 0 END), 0) AS deliveredCount,
            COALESCE(SUM(CASE WHEN status NOT IN ('Delivered', 'Return') AND isArchived = 0 THEN 1 ELSE 0 END), 0) AS newestCount,
            COALESCE(SUM(CASE WHEN createdAt < :ninetyDaysAgo THEN 1 ELSE 0 END), 0) AS oldJobsCount
        FROM jobs
        WHERE isDeleted = 0
    """)
    fun getDashboardSummaryCounts(ninetyDaysAgo: Long): Flow<DashboardSummaryCounts>

    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0
        AND (:query != '' OR :status IS NULL OR :status IN ('Old-Jobs', 'Delivered', 'Return') OR isArchived = 0)
        AND (
            :query != ''
            OR :status IS NULL 
            OR (:status = 'Newest' AND status NOT IN ('Delivered', 'Return')) 
            OR (:status = 'Old-Jobs' AND createdAt < :ninetyDaysAgo) 
            OR (:status = 'Chip-Level' AND (status LIKE '%Chip%Level%' OR status LIKE '%chip%level%')) 
            OR (:status = 'Work in-progress' AND status IN ('Work in-progress', 'In Progress', 'In-Progress', 'Pending')) 
            OR (:status = 'Urgent' AND dueDate >= :tomorrowStart AND dueDate < :thirdDayStart AND status NOT IN ('Ready', 'Delivered', 'Return') AND isArchived = 0)
            OR (:status NOT IN ('Newest', 'Old-Jobs', 'Chip-Level', 'Work in-progress', 'Urgent') AND status = :status)
        )
        AND (
            :query = '' 
            OR customerPhone LIKE '%' || :query || '%' 
            OR displayJobId LIKE '%' || :query || '%' 
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%' 
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' 
            OR customerName LIKE '%' || :query || '%' 
            OR make LIKE '%' || :query || '%' 
            OR model LIKE '%' || :query || '%' 
            OR remarks LIKE '%' || :query || '%'
        )
        ORDER BY createdAt DESC, jobId DESC
        LIMIT :limit
    """)
    fun getJobsWithLimit(
        query: String,
        status: String?,
        limit: Int,
        ninetyDaysAgo: Long,
        tomorrowStart: Long,
        thirdDayStart: Long
    ): Flow<List<JobEntity>>

    @Query("""
        SELECT COUNT(*) FROM jobs 
        WHERE isDeleted = 0
        AND (:query != '' OR :status IS NULL OR :status IN ('Old-Jobs', 'Delivered', 'Return') OR isArchived = 0)
        AND (
            :query != ''
            OR :status IS NULL 
            OR (:status = 'Newest' AND status NOT IN ('Delivered', 'Return')) 
            OR (:status = 'Old-Jobs' AND createdAt < :ninetyDaysAgo) 
            OR (:status = 'Chip-Level' AND (status LIKE '%Chip%Level%' OR status LIKE '%chip%level%')) 
            OR (:status = 'Work in-progress' AND status IN ('Work in-progress', 'In Progress', 'In-Progress', 'Pending')) 
            OR (:status = 'Urgent' AND dueDate >= :tomorrowStart AND dueDate < :thirdDayStart AND status NOT IN ('Ready', 'Delivered', 'Return') AND isArchived = 0)
            OR (:status NOT IN ('Newest', 'Old-Jobs', 'Chip-Level', 'Work in-progress', 'Urgent') AND status = :status)
        )
        AND (
            :query = '' 
            OR customerPhone LIKE '%' || :query || '%' 
            OR displayJobId LIKE '%' || :query || '%' 
            OR printf('D-%05d', jobId) LIKE '%' || :query || '%' 
            OR CAST(jobId AS TEXT) LIKE '%' || :query || '%' 
            OR customerName LIKE '%' || :query || '%' 
            OR make LIKE '%' || :query || '%' 
            OR model LIKE '%' || :query || '%' 
            OR remarks LIKE '%' || :query || '%'
        )
    """)
    fun getFilteredJobsCount(
        query: String,
        status: String?,
        ninetyDaysAgo: Long,
        tomorrowStart: Long,
        thirdDayStart: Long
    ): Flow<Int>

    @Query("""
        SELECT * FROM jobs 
        WHERE status NOT IN ('Delivered', 'Return') 
        AND isDeleted = 0 
        AND isArchived = 0 
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getActiveJobsPaging(): PagingSource<Int, JobEntity>

    @Query("SELECT * FROM jobs WHERE isDeleted = 0 ORDER BY createdAt DESC, jobId DESC")
    fun getAllNonDeletedJobsPaging(): PagingSource<Int, JobEntity>

    @Query("SELECT COUNT(*) FROM jobs WHERE status NOT IN ('Delivered', 'Return') AND isDeleted = 0 AND isArchived = 0")
    fun getActiveJobsCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertJob(job: JobEntity): Long

    @Query("SELECT `nextId` FROM `job_id_sequence` WHERE `id` = 1")
    suspend fun getStoredNextJobId(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveJobIdSequence(sequence: JobIdSequenceEntity)

    @Query("""
        SELECT MAX(jobId) FROM (
            SELECT jobId FROM jobs
            UNION ALL
            SELECT jobId FROM job_deletions
        )
    """)
    suspend fun getMaxUsedJobId(): Long?

    @Query("""
        SELECT MAX(jobId) FROM (
            SELECT jobId FROM jobs WHERE jobId BETWEEN :blockStart AND :blockEnd
            UNION ALL
            SELECT jobId FROM job_deletions WHERE jobId BETWEEN :blockStart AND :blockEnd
        )
    """)
    suspend fun getMaxUsedJobIdInRange(blockStart: Long, blockEnd: Long): Long?

    suspend fun peekNextJobId(): Long {
        val maxUsedId = getMaxUsedJobId() ?: 0L
        val storedNextId = getStoredNextJobId() ?: JobIdSequenceEntity.FIRST_JOB_ID
        return maxOf(
            JobIdSequenceEntity.FIRST_JOB_ID,
            storedNextId,
            maxUsedId + 1L
        )
    }

    suspend fun peekNextJobIdInBlock(blockStart: Long, blockEnd: Long): Long? {
        val maxUsedInBlock = getMaxUsedJobIdInRange(blockStart, blockEnd)
        val storedNextId = getStoredNextJobId() ?: blockStart
        val candidate = maxOf(
            blockStart,
            if (storedNextId in blockStart..blockEnd) storedNextId else blockStart,
            if (maxUsedInBlock != null) maxUsedInBlock + 1L else blockStart
        )
        return if (candidate in blockStart..blockEnd) candidate else null
    }

    @Transaction
    suspend fun allocateNextJobId(): Long {
        val allocatedId = peekNextJobId()
        saveJobIdSequence(JobIdSequenceEntity(nextId = allocatedId + 1L))
        return allocatedId
    }

    @Transaction
    suspend fun allocateNextJobIdInBlock(blockStart: Long, blockEnd: Long): Long? {
        val allocatedId = peekNextJobIdInBlock(blockStart, blockEnd) ?: return null
        saveJobIdSequence(JobIdSequenceEntity(nextId = allocatedId + 1L))
        return allocatedId
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJobs(jobs: List<JobEntity>)

    @Update
    suspend fun updateJob(job: JobEntity)

    @Delete
    suspend fun deleteJob(job: JobEntity)

    @Query("UPDATE jobs SET isDeleted = 1, lastModified = :timestamp WHERE jobId = :jobId")
    suspend fun softDeleteJob(jobId: Long, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM jobs WHERE jobId = :jobId")
    suspend fun deleteJobPermanently(jobId: Long)

    @Query("DELETE FROM jobs WHERE jobId IN (:jobIds)")
    suspend fun deleteJobsPermanentlyInternal(jobIds: List<Long>)

    suspend fun deleteJobsPermanently(jobIds: List<Long>) {
        if (jobIds.isEmpty()) return
        jobIds.chunked(450).forEach { chunk -> deleteJobsPermanentlyInternal(chunk) }
    }

    @Query("SELECT jobId FROM jobs WHERE jobId IN (:jobIds)")
    suspend fun getExistingJobIdsInternal(jobIds: List<Long>): List<Long>

    suspend fun getExistingJobIds(jobIds: List<Long>): List<Long> {
        if (jobIds.isEmpty()) return emptyList()
        return jobIds.chunked(450).flatMap { chunk -> getExistingJobIdsInternal(chunk) }
    }

    @Query("SELECT MAX(jobId) FROM jobs")
    suspend fun getMaxJobId(): Long?
    
    @Query("SELECT * FROM jobs WHERE lastModified > :since")
    suspend fun getJobsModifiedSince(since: Long): List<JobEntity>

    @Query("SELECT COUNT(*) FROM jobs WHERE status IN ('Sent Out', 'Returned - Awaiting Delivery')")
    suspend fun countLegacyVendorStatusJobs(): Int



    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 0
          AND status IN ('Chip-Level', 'Sent Out')
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getChipLevelOnlyJobs(): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 0
          AND (status IN ('Chip-Level', 'Sent Out') OR jobId IN (:jobIds))
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getJobsForTracker(jobIds: List<Long>): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE isDeleted = 0 ORDER BY createdAt DESC, jobId DESC")
    fun getAllJobs(): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 0 AND (createdAt >= :cutoffMs OR status IN ('Chip-Level', 'Sent Out'))
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getAllJobsFromDateOrActive(cutoffMs: Long): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0 AND isArchived = 0 
        AND status NOT IN ('Delivered', 'Return')
        AND (createdAt >= :cutoffMs OR status IN ('Chip-Level', 'Sent Out'))
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getAllJobsPagingFromDate(cutoffMs: Long): PagingSource<Int, JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0 AND isArchived = 0
        AND status NOT IN ('Delivered', 'Return')
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getAllJobsPagingAllTime(): PagingSource<Int, JobEntity>

    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 0 AND isArchived = 0
        AND (status = 'Chip-Level' OR status = 'Sent Out')
        AND createdAt >= :cutoffMs
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getChipLevelJobsFromDate(cutoffMs: Long): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs
        WHERE isDeleted = 0 AND isArchived = 0
        AND (status = 'Chip-Level' OR status = 'Sent Out')
        ORDER BY createdAt DESC, jobId DESC
    """)
    fun getChipLevelJobsAllTime(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs")
    suspend fun getAllJobsList(): List<JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0 
        AND isArchived = 0
        AND status NOT IN ('Delivered', 'Return') 
        ORDER BY jobId ASC
    """)
    suspend fun getActiveJobsForNotification(): List<JobEntity>

    @Query("SELECT MAX(lastModified) FROM jobs")
    suspend fun getMaxLastModified(): Long?

    // Jobs received (created) today
    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0 
        AND createdAt >= :startOfDay 
        AND createdAt <= :endOfDay
        ORDER BY jobId ASC
    """)
    suspend fun getJobsCreatedToday(startOfDay: Long, endOfDay: Long): List<JobEntity>

    // Jobs whose status is Delivered and changed to Delivered today
    @Query("""
        SELECT DISTINCT j.* FROM jobs j
        INNER JOIN job_events e ON j.jobId = e.jobId
        WHERE j.isDeleted = 0
        AND j.status = 'Delivered'
        AND e.isDeleted = 0
        AND e.eventType = 'STATUS_CHANGE'
        AND (e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%')
        AND e.timestamp >= :startOfDay
        AND e.timestamp <= :endOfDay
        ORDER BY j.jobId ASC
    """)
    suspend fun getJobsDeliveredToday(startOfDay: Long, endOfDay: Long): List<JobEntity>

    @Query("""
        SELECT DISTINCT j.* FROM jobs j
        INNER JOIN job_events e ON j.jobId = e.jobId
        WHERE j.isDeleted = 0
        AND e.isDeleted = 0
        AND e.eventType = 'STATUS_CHANGE'
        AND (e.description LIKE 'Chip-Level%' OR e.description LIKE '[Policy Override] Chip-Level%')
        AND e.timestamp >= :startOfDay
        AND e.timestamp <= :endOfDay
        ORDER BY j.jobId ASC
    """)
    suspend fun getJobsSentToChipLevelToday(startOfDay: Long, endOfDay: Long): List<JobEntity>

    @Query("""
        SELECT * FROM jobs 
        WHERE isDeleted = 0 
        AND status = 'Ready' 
        ORDER BY jobId ASC
    """)
    suspend fun getAllReadyJobs(): List<JobEntity>

    /**
     * Archives jobs that have been in "Delivered" or "Return" status for longer than the
     * given threshold. Uses the most recent STATUS_CHANGE event timestamp (when the job
     * was actually delivered/returned), falling back to lastModified for older jobs that
     * predate the event-tracking system. Does NOT use createdAt — a job created weeks ago
     * but delivered today must NOT be immediately archived.
     */
    @Query("""
        SELECT * FROM jobs
        WHERE status IN ('Delivered', 'Return')
        AND isArchived = 0
        AND isDeleted = 0
        AND lastModified < :threshold
        AND NOT EXISTS (
            SELECT 1 FROM job_events e
            WHERE e.jobId = jobs.jobId
              AND e.isDeleted = 0
              AND e.eventType = 'STATUS_CHANGE'
              AND (
                  (jobs.status = 'Delivered' AND (e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%'))
                  OR (jobs.status = 'Return' AND (e.description LIKE 'Return%' OR e.description LIKE '[Policy Override] Return%'))
              )
        )
    """)
    suspend fun getTerminalJobsMissingEventBeforeArchive(threshold: Long): List<JobEntity>

    @Query("""
        SELECT jobId FROM jobs
        WHERE status IN ('Delivered', 'Return')
        AND isArchived = 0
        AND isDeleted = 0
        AND COALESCE(
            (SELECT MAX(e.timestamp) FROM job_events e
             WHERE e.jobId = jobs.jobId
               AND e.isDeleted = 0
               AND e.eventType = 'STATUS_CHANGE'
               AND (
                   e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%'
                   OR e.description LIKE 'Return%' OR e.description LIKE '[Policy Override] Return%'
               )),
            lastModified
        ) < :threshold
    """)
    suspend fun getJobIdsEligibleForArchive(threshold: Long): List<Long>

    @Query("UPDATE jobs SET isArchived = 1, lastModified = :timestamp WHERE jobId IN (:jobIds) AND status IN ('Delivered', 'Return') AND isArchived = 0 AND isDeleted = 0")
    suspend fun markJobsArchivedByIdsInternal(jobIds: List<Long>, timestamp: Long): Int

    suspend fun markJobsArchivedByIds(jobIds: List<Long>, timestamp: Long): Int {
        if (jobIds.isEmpty()) return 0
        var total = 0
        jobIds.chunked(450).forEach { chunk ->
            total += markJobsArchivedByIdsInternal(chunk, timestamp)
        }
        return total
    }

    @Query("""
        UPDATE jobs SET isArchived = 1, lastModified = :timestamp
        WHERE status IN ('Delivered', 'Return')
        AND isArchived = 0
        AND isDeleted = 0
        AND COALESCE(
            (SELECT MAX(e.timestamp) FROM job_events e
             WHERE e.jobId = jobs.jobId
               AND e.isDeleted = 0
               AND e.eventType = 'STATUS_CHANGE'
               AND (
                   e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%'
                   OR e.description LIKE 'Return%' OR e.description LIKE '[Policy Override] Return%'
               )),
            lastModified
        ) < :threshold
    """)
    suspend fun markAsArchived(threshold: Long, timestamp: Long): Int

    @Query("""
        SELECT jobId FROM jobs
        WHERE status IN ('Delivered', 'Return')
        AND isArchived = 1
        AND isDeleted = 0
        AND COALESCE(
            (SELECT MAX(e.timestamp) FROM job_events e
             WHERE e.jobId = jobs.jobId
               AND e.isDeleted = 0
               AND e.eventType = 'STATUS_CHANGE'
               AND (
                   e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%'
                   OR e.description LIKE 'Return%' OR e.description LIKE '[Policy Override] Return%'
               )),
            lastModified
        ) >= :cutoff
    """)
    suspend fun getRecentArchivedDeliveredIds(cutoff: Long): List<Long>

    @Query("""
        UPDATE jobs SET isArchived = 0, lastModified = :timestamp
        WHERE status IN ('Delivered', 'Return')
        AND isArchived = 1
        AND isDeleted = 0
        AND COALESCE(
            (SELECT MAX(e.timestamp) FROM job_events e
             WHERE e.jobId = jobs.jobId
               AND e.isDeleted = 0
               AND e.eventType = 'STATUS_CHANGE'
               AND (
                   e.description LIKE 'Delivered%' OR e.description LIKE '[Policy Override] Delivered%'
                   OR e.description LIKE 'Return%' OR e.description LIKE '[Policy Override] Return%'
               )),
            lastModified
        ) >= :cutoff
    """)
    suspend fun unarchiveRecentDelivered(cutoff: Long, timestamp: Long)

    @Query("""
        SELECT * FROM jobs 
        WHERE dueDate IS NOT NULL 
        AND dueDate < :startOfToday
        AND status NOT IN ('Ready', 'Delivered', 'Return')
        AND isDeleted = 0
        AND isArchived = 0
        ORDER BY dueDate ASC
    """)
    fun getOverdueJobs(startOfToday: Long): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs 
        WHERE dueDate IS NOT NULL 
        AND dueDate >= :tomorrowStart AND dueDate < :thirdDayStart
        AND status NOT IN ('Ready', 'Delivered', 'Return')
        AND isDeleted = 0
        AND isArchived = 0
        ORDER BY dueDate ASC
    """)
    fun getUrgentJobs(tomorrowStart: Long, thirdDayStart: Long): Flow<List<JobEntity>>

    @Query("""
        SELECT * FROM jobs 
        WHERE dueDate >= :tomorrowStart AND dueDate < :thirdDayStart
        AND status NOT IN ('Ready', 'Delivered', 'Return')
        AND isDeleted = 0
        AND isArchived = 0
        ORDER BY dueDate ASC
    """)
    fun getUrgentJobsPaging(
        tomorrowStart: Long,
        thirdDayStart: Long
    ): PagingSource<Int, JobEntity>

    @Query("""
        SELECT COUNT(*) FROM jobs 
        WHERE dueDate >= :tomorrowStart AND dueDate < :thirdDayStart
        AND status NOT IN ('Ready', 'Delivered', 'Return')
        AND isDeleted = 0
        AND isArchived = 0
    """)
    fun getUrgentJobCount(
        tomorrowStart: Long,
        thirdDayStart: Long
    ): Flow<Int>

    /**
     * Returns delivered jobs whose delivery date falls within [startOfRange, endOfRange].
     * The delivery date is determined by the most recent non-deleted STATUS_CHANGE event
     * with 'Delivered' in its description. Jobs without a recorded delivery event are excluded
     * rather than falling back to mutable sync metadata (lastModified).
     * Does NOT filter on isArchived — archived delivered jobs must appear in historical reports.
     */
    @Query("""
        SELECT j.*, d.deliveredAt AS deliveredAt
        FROM jobs j
        INNER JOIN (
            SELECT jobId, MAX(timestamp) AS deliveredAt
            FROM job_events
            WHERE isDeleted = 0
              AND eventType = 'STATUS_CHANGE'
              AND (description LIKE 'Delivered%' OR description LIKE '[Policy Override] Delivered%')
            GROUP BY jobId
        ) d ON j.jobId = d.jobId
        WHERE j.status = 'Delivered'
          AND j.isDeleted = 0
          AND d.deliveredAt BETWEEN :startOfRange AND :endOfRange
        ORDER BY j.jobId ASC
    """)
    suspend fun getDeliveredJobsInRange(startOfRange: Long, endOfRange: Long): List<JobWithDeliveredAt>

    @Query("""
        SELECT * FROM jobs 
        WHERE status IN ('Ready', 'Delivered') 
        AND finalCost = 0 
        AND isArchived = 0
        AND finalCostManualOverride = 0
        AND isDeleted = 0
        ORDER BY createdAt ASC
    """)
    suspend fun getJobsMissingFinalCost(): List<JobEntity>
}
