package com.example.jobsheetbook.ui.screens.chiplevel.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.jobsheetbook.R
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.ui.theme.LocalSemanticTypography
import com.example.jobsheetbook.ui.viewmodel.ChipLevelJobItem
import com.example.jobsheetbook.util.CostUtil
import com.example.jobsheetbook.util.FollowUpState
import com.example.jobsheetbook.util.PhoneNormalizer
import com.example.jobsheetbook.util.StatusUtil
import com.example.jobsheetbook.util.TechMechStatusUtil

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TechMechCard(
    item: ChipLevelJobItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val longClickLabel = stringResource(R.string.techmech_enquiry_long_click_label)
    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = LocalSemanticTypography.current

    val isAtTechMech = item.job.status == JobStatus.CHIP_LEVEL ||
        item.job.status == JobStatus.SENT_OUT
    val sinceMillis = item.info.pickedUpAt ?: item.job.createdAt
    val daysAtTm = TechMechStatusUtil.daysSince(sinceMillis)
    val followUpState = TechMechStatusUtil.getFollowUpState(
        isAtTechMech = isAtTechMech,
        sinceMillis = sinceMillis
    )

    val statusColor = when {
        followUpState == FollowUpState.OVERDUE -> OverdueRed
        followUpState == FollowUpState.NEEDS_FOLLOW_UP -> FollowUpOrange
        isAtTechMech -> AtTechMechAmber
        item.job.status == JobStatus.READY ||
            item.job.status == JobStatus.DELIVERED -> BackInGreen
        item.job.status == JobStatus.RETURN -> AwaitingGray
        else -> AtTechMechAmber
    }

    val stageBadgeText = when {
        followUpState == FollowUpState.OVERDUE -> "Overdue"
        followUpState == FollowUpState.NEEDS_FOLLOW_UP -> "Follow-up"
        isAtTechMech -> "At TechMech"
        item.job.status == JobStatus.READY -> "Ready"
        item.job.status == JobStatus.DELIVERED -> "Delivered"
        item.job.status == JobStatus.RETURN -> "Returned"
        else -> TechMechStatusUtil.getOutcomeLabel(item.job.status)
    }

    val durationBadgeText = when {
        isAtTechMech && daysAtTm == 0 -> "Sent today"
        isAtTechMech -> "${daysAtTm}d at TM"
        else -> "Back in shop"
    }

    val cardContainerColor = when {
        followUpState == FollowUpState.OVERDUE -> OverdueRed.copy(alpha = 0.04f).compositeOver(colorScheme.surface)
        item.job.status == JobStatus.READY || item.job.status == JobStatus.DELIVERED ->
            BackInGreen.copy(alpha = 0.06f).compositeOver(colorScheme.surface)
        else -> colorScheme.surface
    }

    val cardBorderColor = when {
        followUpState == FollowUpState.OVERDUE -> OverdueRed.copy(alpha = 0.32f)
        followUpState == FollowUpState.NEEDS_FOLLOW_UP -> FollowUpOrange.copy(alpha = 0.40f)
        item.job.status == JobStatus.READY -> BackInGreen.copy(alpha = 0.45f)
        else -> colorScheme.outlineVariant
    }

    val effectiveFinalCost = CostUtil.resolveFinalCost(
        jobFinalCost = item.job.finalCost,
        trackerFinalCost = item.info.finalCost,
        isManualOverride = item.job.finalCostManualOverride
    )
    val hasCostData = item.info.tmCost > 0 || effectiveFinalCost > 0 || item.job.finalCostManualOverride
    val profit = if (effectiveFinalCost > 0 || item.job.finalCostManualOverride) {
        effectiveFinalCost - item.info.tmCost
    } else {
        0
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
                onLongClickLabel = if (onLongClick != null) longClickLabel else null
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = BorderStroke(
            width = 1.dp,
            color = cardBorderColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Left gradient status stripe matching Dashboard JobCard
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                statusColor.copy(alpha = 0.1f),
                                statusColor,
                                statusColor.copy(alpha = 0.1f)
                            )
                        ),
                        shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
                    )
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ── Top Two-Column Row: Job Core Info + Badges ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = item.job.displayId,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            ),
                            color = semanticColors.jobId,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.job.customerName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = semanticColors.customerName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Device row
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = StatusUtil.getDeviceIcon(item.job.itemType),
                                contentDescription = null,
                                tint = semanticColors.brand,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(
                                        SpanStyle(
                                            color = semanticColors.brand,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    ) {
                                        append(item.job.make)
                                    }
                                    if (item.job.model.isNotBlank()) {
                                        withStyle(SpanStyle(color = colorScheme.onSurfaceVariant)) {
                                            append(" ${item.job.model}")
                                        }
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val issueText = if (item.job.remarks.isNotBlank()) {
                            item.job.remarks
                        } else {
                            item.job.jobTypes.joinToString(", ")
                        }
                        if (issueText.isNotBlank()) {
                            Text(
                                text = issueText,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (item.job.customerPhone.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                val dialNumber = PhoneNormalizer.toDialNumber(item.job.customerPhone)
                                if (dialNumber != null) {
                                    Icon(
                                        Icons.Default.Phone,
                                        contentDescription = "Call",
                                        tint = semanticColors.phone,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable {
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialNumber"))
                                                try {
                                                    context.startActivity(intent)
                                                } catch (_: android.content.ActivityNotFoundException) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "No dialer app found on this device",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                    )
                                }
                                Text(
                                    text = PhoneNormalizer.formatForDisplay(item.job.customerPhone),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = semanticColors.phone
                                )
                            }
                        }
                    }

                    // ── Right Column: Status & Duration Badges ──
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        StatusPillBadge(
                            text = stageBadgeText,
                            color = statusColor,
                            bold = true
                        )

                        StatusPillBadge(
                            text = durationBadgeText,
                            color = if (isAtTechMech) statusColor else colorScheme.onSurfaceVariant,
                            neutral = !isAtTechMech,
                            bold = isAtTechMech
                        )

                        if (isAtTechMech && onLongClick != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Hold to enquire",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                // ── Bottom TechMech Metadata & Cost Strip ──
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.65f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val hasTmId = item.info.tmJobId.isNotBlank()
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (hasTmId) {
                                semanticColors.techMechId.copy(alpha = 0.12f)
                            } else {
                                colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                1.dp,
                                if (hasTmId) semanticColors.techMechId.copy(alpha = 0.35f) else colorScheme.outlineVariant
                            )
                        ) {
                            Text(
                                text = if (hasTmId) "TM# ${item.info.tmJobId}" else "TM# Pending",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                color = if (hasTmId) semanticColors.techMechId else colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = item.info.workDone.ifBlank { "Tap to update work & charges" },
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = if (item.info.workDone.isNotBlank()) {
                                colorScheme.onSurfaceVariant
                            } else {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Edit TechMech details",
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (hasCostData) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CostMetric(
                                    label = "TM Cost",
                                    value = if (item.info.tmCost > 0) "₹${item.info.tmCost}" else "—",
                                    valueColor = colorScheme.onSurface
                                )
                                CostMetric(
                                    label = "Final",
                                    value = if (effectiveFinalCost > 0 || item.job.finalCostManualOverride) "₹$effectiveFinalCost" else "—",
                                    valueColor = colorScheme.onSurface
                                )
                                CostMetric(
                                    label = "Profit",
                                    value = if (profit != 0) "₹$profit" else "—",
                                    valueColor = when {
                                        profit > 0 -> BackInGreen
                                        profit < 0 -> OverdueRed
                                        else -> colorScheme.onSurfaceVariant
                                    },
                                    alignEnd = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPillBadge(
    text: String,
    color: Color,
    bold: Boolean = false,
    neutral: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val bgColor = if (neutral) colorScheme.surfaceVariant else color.copy(alpha = 0.12f)
    val borderColor = if (neutral) colorScheme.outlineVariant else color.copy(alpha = 0.32f)

    Box(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(12.dp))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CostMetric(
    label: String,
    value: String,
    valueColor: Color,
    alignEnd: Boolean = false
) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            ),
            color = valueColor
        )
    }
}
