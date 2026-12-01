package com.example.jobsheetbook.util

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.ui.theme.*

object StatusUtil {
    fun getStatusColor(status: String): Color {
        return when (JobStatus.fromString(status)) {
            JobStatus.RECEIVED -> StatusReceived
            JobStatus.IN_PROGRESS -> Color(0xFF3B82F6) // Blue
            JobStatus.READY -> StatusReady
            JobStatus.SENT_OUT, JobStatus.CHIP_LEVEL -> StatusDiagnosing
            JobStatus.RETURNED_AWAITING_DELIVERY -> Color(0xFF8B5CF6) // Purple/Indigo
            JobStatus.PENDING -> StatusWaiting
            JobStatus.DELIVERED -> StatusDelivered
            JobStatus.RETURN -> StatusReturned
            JobStatus.UNKNOWN -> StatusReceived
        }
    }

    fun getDeviceIcon(itemType: String): ImageVector {
        return when (itemType.lowercase()) {
            "laptop" -> Icons.Default.Laptop
            "desktop" -> Icons.Default.DesktopWindows
            "tablet" -> Icons.Default.TabletAndroid
            "mobile", "phone", "smartphone" -> Icons.Default.PhoneAndroid
            "server" -> Icons.Default.Dns
            "printer" -> Icons.Default.Print
            else -> Icons.Default.DeviceUnknown
        }
    }
}
