package com.example.jobsheetbook.ui.screens.chiplevel.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.jobsheetbook.ui.viewmodel.TechMechPipelineSummary

private data class PipelineStageCardModel(
    val label: String,
    val filterKey: String,
    val count: Int,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun TechMechStageSummary(
    pipeline: TechMechPipelineSummary,
    currentFilter: String,
    onFilterChange: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val totalCount = pipeline.atTechMech + pipeline.backInShop

    val stages = listOf(
        PipelineStageCardModel(
            label = "All",
            filterKey = "All",
            count = totalCount,
            icon = Icons.Outlined.Inventory2,
            accent = colorScheme.secondary
        ),
        PipelineStageCardModel(
            label = "At TechMech",
            filterKey = "At TechMech",
            count = pipeline.atTechMech,
            icon = Icons.Outlined.Build,
            accent = AtTechMechAmber
        ),
        PipelineStageCardModel(
            label = "Follow-up",
            filterKey = "Need follow-up",
            count = pipeline.needsFollowUp,
            icon = Icons.Outlined.NotificationsActive,
            accent = FollowUpOrange
        ),
        PipelineStageCardModel(
            label = "Overdue",
            filterKey = "Overdue",
            count = pipeline.overdue,
            icon = Icons.Outlined.WarningAmber,
            accent = OverdueRed
        ),
        PipelineStageCardModel(
            label = "Back in shop",
            filterKey = "Back from TechMech",
            count = pipeline.backInShop,
            icon = Icons.Outlined.CheckCircle,
            accent = BackInGreen
        )
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Pipeline overview",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurface
            )
            Text(
                text = if (pipeline.incompleteRecords > 0) {
                    "${pipeline.incompleteRecords} missing TM info"
                } else {
                    "Tap a stage to filter"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (pipeline.incompleteRecords > 0) FollowUpOrange else colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            stages.forEach { stage ->
                val isSelected = currentFilter.equals(stage.filterKey, ignoreCase = true)
                PipelineStageCard(
                    stage = stage,
                    isSelected = isSelected,
                    onClick = { onFilterChange(stage.filterKey) }
                )
            }
        }
    }
}

@Composable
private fun PipelineStageCard(
    stage: PipelineStageCardModel,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (isSelected) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surface
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(104.dp)
            .heightIn(min = 84.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${stage.label}, ${stage.count} jobs"
                selected = isSelected
            },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) colorScheme.secondary else colorScheme.outlineVariant
        ),
        color = containerColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = stage.icon,
                contentDescription = null,
                tint = if (isSelected) colorScheme.onPrimaryContainer else stage.accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stage.count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (isSelected) colorScheme.onPrimaryContainer else stage.accent,
                maxLines = 1
            )
            Text(
                text = stage.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
