package com.example.jobsheetbook.domain.models

enum class JobStatus(val value: String) {
    RECEIVED("Received"),
    IN_PROGRESS("Work in-progress"),
    READY("Ready"),
    CHIP_LEVEL("Chip-Level"),
    PENDING("Pending"),
    DELIVERED("Delivered"),
    RETURN("Return"),
    SENT_OUT("Sent Out"),
    RETURNED_AWAITING_DELIVERY("Returned - Awaiting Delivery"),
    UNKNOWN("Unknown");

    companion object {
        fun fromString(status: String?): JobStatus {
            val normalized = status?.trim() ?: return UNKNOWN
            return entries.find { it.value.equals(normalized, ignoreCase = true) }
                ?: when (normalized.lowercase(java.util.Locale.ROOT)) {
                    "in progress", "in-progress" -> IN_PROGRESS
                    else -> UNKNOWN
                }
        }
    }
}
