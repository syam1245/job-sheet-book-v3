package com.example.jobsheetbook.domain.usecase

import com.example.jobsheetbook.data.local.entities.JobEventEntity
import com.example.jobsheetbook.data.repository.ChipLevelInfo
import com.example.jobsheetbook.data.repository.ChipLevelRepository
import com.example.jobsheetbook.data.repository.JobRepository
import javax.inject.Inject

class SaveChipLevelChargesUseCase @Inject constructor(
    private val chipLevelRepo: ChipLevelRepository,
    private val jobRepository: JobRepository,
    private val manageJobUseCase: ManageJobUseCase
) {
    suspend fun execute(
        jobId: Long,
        tmJobId: String,
        workDone: String,
        tmCost: Int,
        finalCost: Int,
        clearManualOverride: Boolean = false
    ) {
        val existing = chipLevelRepo.getChipLevelInfo(jobId)
        val safeTmCost = tmCost.coerceAtLeast(0)
        val safeFinalCost = finalCost.coerceAtLeast(0)
        val isPickedUp = existing?.pickedUp ?: true
        val info = ChipLevelInfo(
            jobId = jobId,
            tmJobId = tmJobId,
            tmCost = safeTmCost,
            finalCost = safeFinalCost,
            workDone = workDone,
            tmStatus = existing?.tmStatus ?: "Not Marked",
            pickedUp = isPickedUp,
            pickedUpAt = if (isPickedUp) (existing?.pickedUpAt ?: System.currentTimeMillis()) else null
        )
        // Enqueue outbox BEFORE mutating SharedPreferences so a crash between writes cannot drop sync.
        jobRepository.enqueueChipUpload(jobId)
        val savedInfo = chipLevelRepo.saveChipLevelInfo(info)
        // Upload/enqueue the exact stamped record immediately so a subsequent updateJob() error cannot lose sync state.
        jobRepository.uploadChipLevelInfo(savedInfo)

        val job = jobRepository.getJobById(jobId)
        if (
            job != null &&
            safeFinalCost > 0 &&
            (!job.finalCostManualOverride || clearManualOverride) &&
            (job.finalCost != safeFinalCost || (clearManualOverride && job.finalCostManualOverride))
        ) {
            manageJobUseCase.updateJob(
                job.copy(
                    finalCost = safeFinalCost,
                    finalCostManualOverride = false
                )
            )
        }

        jobRepository.insertEvent(
            JobEventEntity(
                jobId = jobId,
                eventType = "NOTE",
                description = "TechMech Update: Cost set to ₹$safeTmCost / Notes added: $workDone"
            )
        )
    }
}
