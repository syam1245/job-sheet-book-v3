package com.example.jobsheetbook.domain.usecase

import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.JobRepository
import com.example.jobsheetbook.data.repository.PartsOrderRepository
import com.example.jobsheetbook.data.repository.PartsOrderState
import com.example.jobsheetbook.data.sync.FirestoreSyncManager
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.util.PartsKeywordDetector
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

class ManageJobUseCase @Inject constructor(
    private val jobRepository: JobRepository,
    private val partsOrderRepo: PartsOrderRepository,
    private val chipLevelRepo: ChipLevelRepository,
    private val syncManager: FirestoreSyncManager
) {
    private fun canonicalStatus(job: Job): String =
        if (job.status == JobStatus.UNKNOWN) job.rawStatus else job.status.value

    suspend fun saveJob(job: Job): Long {
        val id = jobRepository.saveJob(job)
        managePartsOrderState(id, job.remarks, canonicalStatus(job))
        return id
    }

    suspend fun updateJob(job: Job): Boolean {
        val updated = jobRepository.updateJob(job)
        if (updated) {
            managePartsOrderState(job.jobId, job.remarks, canonicalStatus(job))
        }
        return updated
    }

    suspend fun updateJobWithEvent(job: Job, event: com.example.jobsheetbook.data.local.entities.JobEventEntity): Boolean {
        val updated = jobRepository.updateJobWithEvent(job, event)
        if (updated) {
            managePartsOrderState(job.jobId, job.remarks, canonicalStatus(job))
        }
        return updated
    }

    suspend fun deleteJob(jobId: Long) {
        jobRepository.deleteJob(jobId)
        // Keep the phone-only parts record so restoring this job also restores its tracking.
        if (chipLevelRepo.getChipLevelInfo(jobId) != null) {
            chipLevelRepo.deleteChipLevelInfo(jobId)
            jobRepository.enqueueChipDelete(jobId)
            try {
                syncManager.deleteChipLevel(jobId, enqueueOutbox = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ManageJobUseCase", "Chip-level deletion upload failed", e)
            }
        }
    }

    private suspend fun managePartsOrderState(jobId: Long, remarks: String, status: String) {
        val parsedStatus = JobStatus.fromString(status)
        if (parsedStatus == JobStatus.DELIVERED || parsedStatus == JobStatus.RETURN) {
            partsOrderRepo.clearState(jobId)
            return
        }

        val detectedParts = PartsKeywordDetector.detectParts(remarks)
        val isOutsourced = parsedStatus == JobStatus.CHIP_LEVEL || parsedStatus == JobStatus.SENT_OUT
        if (detectedParts.isNotEmpty() && !isOutsourced) {
            val existing = partsOrderRepo.getState(jobId)
            if (existing == null) {
                partsOrderRepo.saveState(PartsOrderState(jobId = jobId, detectedParts = detectedParts))
            } else if (existing.detectedParts != detectedParts) {
                partsOrderRepo.saveState(existing.copy(detectedParts = detectedParts))
            }
        } else if (detectedParts.isEmpty()) {
            val existing = partsOrderRepo.getState(jobId)
            if (existing != null && existing.orderStatus == "Pending") {
                partsOrderRepo.clearState(jobId)
            }
        }
    }
}
