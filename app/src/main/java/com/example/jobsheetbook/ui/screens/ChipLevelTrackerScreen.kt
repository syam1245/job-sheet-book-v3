package com.example.jobsheetbook.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.jobsheetbook.ui.screens.chiplevel.ChipLevelViewModel
import com.example.jobsheetbook.ui.screens.chiplevel.components.AtTechMechAmber
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechCard
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechDetailsSheet
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechEnquirySheet
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechStageSummary
import com.example.jobsheetbook.ui.screens.chiplevel.components.rememberTechMechEnquiryLabels
import com.example.jobsheetbook.ui.theme.DeepNavy
import com.example.jobsheetbook.util.PdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChipLevelTrackerScreen(
    onBack: () -> Unit,
    onNavigateToJob: (Long) -> Unit,
    viewModel: ChipLevelViewModel = hiltViewModel()
) {
    val jobs by viewModel.chipLevelJobsFlow.collectAsStateWithLifecycle()
    val pipeline by viewModel.techMechPipelineSummary.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val currentFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val enquiryState by viewModel.techMechEnquiryState.collectAsStateWithLifecycle()
    val enquiryLabels = rememberTechMechEnquiryLabels()

    var selectedJobIdForDetails by remember { mutableStateOf<Long?>(null) }
    val selectedJobForDetails = selectedJobIdForDetails?.let { id ->
        jobs.firstOrNull { it.job.jobId == id }
    }
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        containerColor = colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            // ── Top Bar matching Dashboard aesthetic ──
            item {
                var isExportingPdf by remember { mutableStateOf(false) }
                TrackerTopBar(
                    onBack = onBack,
                    onExportPdf = {
                        if (isExportingPdf) return@TrackerTopBar
                        isExportingPdf = true
                        coroutineScope.launch(Dispatchers.IO) {
                            val file = try {
                                PdfGenerator.generateChipLevelReportPdf(context, jobs)
                            } finally {
                                withContext(Dispatchers.Main) { isExportingPdf = false }
                            }
                            withContext(Dispatchers.Main) {
                                if (file == null) {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Failed to generate PDF report",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    return@withContext
                                }
                                try {
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, "application/pdf")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Open TechMech Report"))
                                } catch (_: android.content.ActivityNotFoundException) {
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(com.example.jobsheetbook.R.string.no_app_to_open_link),
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    android.widget.Toast.makeText(
                                        context,
                                        "Unable to open PDF report",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                )
            }

            // ── Interactive Pipeline Overview Strip ──
            item {
                TechMechStageSummary(
                    pipeline = pipeline,
                    currentFilter = currentFilter,
                    onFilterChange = viewModel::onFilterChange
                )
            }

            // ── Search Bar ──
            item {
                TrackerSearchBar(
                    query = searchQuery,
                    onQueryChange = viewModel::onSearchQueryChange
                )
            }

            // ── Section Header + Count + Active Filter Chip ──
            item {
                TrackerListHeader(
                    searchQuery = searchQuery,
                    currentFilter = currentFilter,
                    resultCount = jobs.size,
                    onClearFilter = { viewModel.onFilterChange("All") }
                )
            }

            // ── Job Cards / Empty State ──
            if (jobs.isEmpty()) {
                item {
                    TrackerEmptyState(
                        hasSearch = searchQuery.isNotBlank(),
                        hasStageFilter = !currentFilter.equals("All", ignoreCase = true),
                        currentFilter = currentFilter,
                        onClearSearch = { viewModel.onSearchQueryChange("") },
                        onResetFilter = { viewModel.onFilterChange("All") }
                    )
                }
            } else {
                items(jobs, key = { it.job.jobId }) { item ->
                    TechMechCard(
                        item = item,
                        onClick = { selectedJobIdForDetails = item.job.jobId },
                        onLongClick = { viewModel.onJobCardLongClick(item.job, enquiryLabels) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    // ── Unified Details Sheet ──
    selectedJobForDetails?.let { item ->
        TechMechDetailsSheet(
            item = item,
            onDismiss = { selectedJobIdForDetails = null },
            onOpenFullJob = {
                selectedJobIdForDetails = null
                onNavigateToJob(item.job.jobId)
            },
            onSaveDetails = { tmJobId, tmCost, finalCost, workDone ->
                viewModel.saveChipLevelDetails(item.job.jobId, tmJobId, tmCost, finalCost, workDone)
            }
        )
    }

    // ── TechMech Enquiry Bottom Sheet ──
    enquiryState?.let { state ->
        TechMechEnquirySheet(
            state = state,
            onDismiss = { viewModel.dismissTechMechEnquiry() }
        )
    }
}

@Composable
private fun TrackerTopBar(
    onBack: () -> Unit,
    onExportPdf: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.padding(start = 2.dp, end = 8.dp)) {
                val isDark = colorScheme.background == DeepNavy
                Text(
                    text = "TechMech Tracker",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = (-0.35).sp
                    ),
                    color = if (isDark) AtTechMechAmber else Color(0xFFB45309),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Chip-level pipeline",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        FilledTonalButton(
            onClick = onExportPdf,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = Icons.Default.PictureAsPdf,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("PDF", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TrackerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = "Search job ID, TM#, customer, phone or model",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = colorScheme.surface,
                focusedContainerColor = colorScheme.surface,
                unfocusedBorderColor = Color(0xFF60A5FA).copy(alpha = 0.40f),
                focusedBorderColor = colorScheme.secondary,
                cursorColor = colorScheme.secondary,
                focusedTextColor = colorScheme.onSurface,
                unfocusedTextColor = colorScheme.onSurface
            )
        )
    }
}

@Composable
private fun TrackerListHeader(
    searchQuery: String,
    currentFilter: String,
    resultCount: Int,
    onClearFilter: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isSearching = searchQuery.isNotBlank()
    val hasStageFilter = !currentFilter.equals("All", ignoreCase = true)

    val title = when {
        isSearching -> "Search results"
        currentFilter.equals("At TechMech", ignoreCase = true) -> "At TechMech"
        currentFilter.equals("Need follow-up", ignoreCase = true) -> "Needs follow-up"
        currentFilter.equals("Overdue", ignoreCase = true) -> "Overdue"
        currentFilter.equals("Back from TechMech", ignoreCase = true) -> "Back in shop"
        else -> "Tracked jobs"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceVariant
            ) {
                Text(
                    text = "$resultCount ${if (resultCount == 1) "job" else "jobs"}",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        if (isSearching || hasStageFilter) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSearching) {
                    Text(
                        text = "For \"$searchQuery\"",
                        modifier = Modifier.weight(1f, fill = !hasStageFilter),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasStageFilter) {
                    Surface(
                        onClick = onClearFilter,
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = currentFilter,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear $currentFilter filter",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackerEmptyState(
    hasSearch: Boolean,
    hasStageFilter: Boolean,
    currentFilter: String,
    onClearSearch: () -> Unit,
    onResetFilter: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = colorScheme.primaryContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (hasSearch) Icons.Default.Search else Icons.Outlined.Memory,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                hasSearch && hasStageFilter -> "No jobs match both filters"
                hasSearch -> "No matching TechMech jobs"
                hasStageFilter -> "No ${currentFilter.lowercase()} jobs"
                else -> "No chip-level jobs tracked"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                hasSearch && hasStageFilter -> "Try clearing the search or switching stages."
                hasSearch -> "Try another job ID, TM#, customer, or device model."
                hasStageFilter -> "Switch back to All to view all tracked jobs."
                else -> "Jobs marked Chip-Level will appear here automatically."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant
        )
        if (hasSearch || hasStageFilter) {
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = {
                    if (hasSearch) onClearSearch()
                    if (hasStageFilter) onResetFilter()
                }
            ) {
                Text(
                    when {
                        hasSearch && hasStageFilter -> "Clear search and filter"
                        hasSearch -> "Clear search"
                        else -> "Show all tracked jobs"
                    }
                )
            }
        }
    }
}
