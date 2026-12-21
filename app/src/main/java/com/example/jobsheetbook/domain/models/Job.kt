package com.example.jobsheetbook.domain.models

import androidx.compose.runtime.Immutable

const val WALK_IN_NAME = "Walk-in"

@Immutable
data class Job(
    val jobId: Long,
    val customerPhone: String,
    val customerName: String,
    val createdAt: Long,
    val itemType: String,
    val make: String,
    val model: String,
    val serialNumber: String,
    val devicePassword: String,
    val remarks: String,
    val status: JobStatus,
    val rawStatus: String,
    val imagePaths: List<String>,
    val accessories: Map<String, Boolean>,
    val jobTypes: List<String>,
    val dueDate: Long?,
    val pendingReason: String,
    val finalCost: Int,
    val lastModified: Long,
    val isDeleted: Boolean,
    val displayJobId: String?,
    val isArchived: Boolean,
    val lineItems: List<LineItem> = emptyList(),
    val finalCostManualOverride: Boolean = false
) {
    val displayId: String
        get() = if (!displayJobId.isNullOrBlank()) displayJobId else String.format(java.util.Locale.US, "D-%05d", jobId)
}
