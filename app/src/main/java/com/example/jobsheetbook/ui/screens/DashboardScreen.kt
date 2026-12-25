package com.example.jobsheetbook.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.domain.models.JobStatus
import com.example.jobsheetbook.ui.theme.*
import com.example.jobsheetbook.ui.viewmodel.JobViewModel
import com.example.jobsheetbook.util.PhoneNormalizer
import com.example.jobsheetbook.util.StatusUtil
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.jobsheetbook.R
import com.example.jobsheetbook.ui.screens.chiplevel.components.TechMechEnquirySheet
import com.example.jobsheetbook.ui.screens.chiplevel.components.rememberTechMechEnquiryLabels
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onJobClick: (Long) -> Unit,
    onNewJobClick: () -> Unit,
    viewModel: JobViewModel = hiltViewModel()
) {
    val uiState by viewModel.dashboardUiState.collectAsStateWithLifecycle()
    val enquiryLabels = rememberTechMechEnquiryLabels()
    val enquiryState by viewModel.techMechEnquiryState.collectAsStateWithLifecycle()
    
    val totalJobsCount = uiState.totalJobsCount
    val ready = uiState.readyCount
    val inProgressCount = uiState.inProgressCount
    val chipLevelCount = uiState.activeChipLevelCount
    val intakeCount = uiState.receivedCount
    val urgentJobCount = uiState.urgentJobCount
    val returnCount = uiState.returnCount
    val deliveredCount = uiState.deliveredCount

    val searchQuery = uiState.searchQuery
    val selectedStatusFilter = uiState.selectedStatusFilter

    val currentJobs = uiState.currentJobs
    val filteredJobsCount = uiState.filteredJobsCount

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val savedScroll = remember { viewModel.getSavedDashboardScrollState() }
    var hasRestoredScroll by remember { mutableStateOf(savedScroll.firstVisibleItemIndex == 0 && savedScroll.firstVisibleItemScrollOffset == 0) }
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 40 }
    }

    // Restore the last scrolled position once the expanded jobs are loaded into the list.
    LaunchedEffect(currentJobs.size, searchQuery) {
        if (!hasRestoredScroll && searchQuery.isBlank() && currentJobs.isNotEmpty()) {
            val targetIndex = savedScroll.firstVisibleItemIndex
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > targetIndex) {
                listState.scrollToItem(targetIndex, savedScroll.firstVisibleItemScrollOffset)
                hasRestoredScroll = true
            }
        }
    }

    // Persist scroll position whenever scrolling settles (only after initial restore).
    LaunchedEffect(listState, searchQuery) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }.collect { (index, offset, isScrolling) ->
            if (hasRestoredScroll && !isScrolling && searchQuery.isBlank()) {
                viewModel.saveDashboardScrollState(index, offset)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (hasRestoredScroll && searchQuery.isBlank()) {
                viewModel.saveDashboardScrollState(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedVisibility(
                    visible = showScrollToTop,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut()
                ) {
                    SmallFloatingActionButton(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        shape = CircleShape,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Scroll to top"
                        )
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = onNewJobClick,
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    shape = RoundedCornerShape(18.dp),
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                    icon = {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    text = { Text("New job", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            // ── Top App Bar ──
            item {
                TopBarSection(
                    onReportClick = {
                        viewModel.generateAndCopyDailyReport(context) {
                            // Save to SharedPreferences
                            val sdf = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault())
                            context.getSharedPreferences("report_prefs", android.content.Context.MODE_PRIVATE)
                                .edit()
                                .putString("last_report_date", sdf.format(java.util.Date()))
                                .apply()
                            
                            // Show Snackbar
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Report copied to clipboard!")
                            }
                        }
                    }
                )
            }

            // ── Status Dashboard Row ──
            item {
                StatusDashboardRow(
                    total = totalJobsCount,
                    received = intakeCount,
                    inProgress = inProgressCount,
                    ready = ready,
                    chipLevel = chipLevelCount,
                    selectedStatusFilter = selectedStatusFilter,
                    onStatusSelected = { viewModel.onStatusFilterChange(it) }
                )
            }

            // ── Search & Filter Section ──
            item {
                SearchBarSection(
                    query = searchQuery,
                    onQueryChange = { viewModel.onSearchQueryChange(it) }
                )
            }

            item {
                val counts = remember(totalJobsCount, uiState.newestJobsCount, uiState.oldJobsCount, intakeCount, inProgressCount, ready, chipLevelCount, urgentJobCount, returnCount, deliveredCount) {
                    mapOf(
                        null to totalJobsCount,
                        "Newest" to uiState.newestJobsCount,
                        "Received" to intakeCount,
                        "Work in-progress" to inProgressCount,
                        "Ready" to ready,
                        "Chip-Level" to chipLevelCount,
                        "Urgent" to urgentJobCount,
                        "Return" to returnCount,
                        "Delivered" to deliveredCount,
                        "Old-Jobs" to uiState.oldJobsCount
                    )
                }
                FilterChipsRow(
                    selectedStatus = selectedStatusFilter,
                    onStatusSelected = { viewModel.onStatusFilterChange(it) },
                    counts = counts
                )
            }

            // ── List Header ──
            item {
                JobListHeader(
                    isSearching = searchQuery.isNotBlank(),
                    searchQuery = searchQuery,
                    selectedStatus = selectedStatusFilter,
                    resultCount = filteredJobsCount,
                    onClearStatus = { viewModel.onStatusFilterChange(null) }
                )
            }

            // ── Job List ──
            if (currentJobs.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 220.dp)
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val hasSearch = searchQuery.isNotBlank()
                        val hasStageFilter = selectedStatusFilter != null
                        val emptyStageLabel = when (selectedStatusFilter) {
                            "Work in-progress", "In Progress" -> "in-progress"
                            "Chip-Level" -> "chip-level"
                            "Old-Jobs" -> "older"
                            else -> selectedStatusFilter?.lowercase().orEmpty()
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (hasSearch) Icons.Default.Search else Icons.Outlined.Inventory,
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = when {
                                hasSearch && hasStageFilter -> "No jobs match both filters"
                                hasSearch -> "No matching jobs"
                                hasStageFilter -> "No $emptyStageLabel jobs"
                                else -> "No jobs yet"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when {
                                hasSearch && hasStageFilter -> "Try changing your search or stage, or clear both filters."
                                hasSearch -> "Try another job ID, customer, phone or device."
                                hasStageFilter -> "Try another stage or show all jobs."
                                else -> "Create a job sheet to start tracking repairs here."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        when {
                            hasSearch || hasStageFilter -> TextButton(
                                onClick = {
                                    if (hasSearch) viewModel.onSearchQueryChange("")
                                    if (hasStageFilter) viewModel.onStatusFilterChange(null)
                                }
                            ) {
                                Text(
                                    when {
                                        hasSearch && hasStageFilter -> "Clear search and filter"
                                        hasSearch -> "Clear search"
                                        else -> "Show all jobs"
                                    }
                                )
                            }
                            else -> Button(onClick = onNewJobClick) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create first job")
                            }
                        }
                    }
                }
            } else {
                items(
                    items = currentJobs,
                    key = { job -> job.jobId }
                ) { job ->
                    JobCard(
                        job = job,
                        onClick = { onJobClick(job.jobId) },
                        onLongClick = { viewModel.onJobCardLongClick(job, enquiryLabels) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                if (currentJobs.size < filteredJobsCount) {
                    item(key = "load_more_button") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.loadMoreJobs() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Load More Jobs (${currentJobs.size} of $filteredJobsCount)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    enquiryState?.let { state ->
        TechMechEnquirySheet(
            job = state.job,
            message = state.message,
            onDismiss = { viewModel.dismissTechMechEnquiry() }
        )
    }
}

// ═══════════════════════════════════════════════════════
//  TOP APP BAR
// ═══════════════════════════════════════════════════════

@Composable
private fun TopBarSection(onReportClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Job Sheet Book",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = (-0.35).sp
                ),
                color = LocalSemanticTypography.current.jobId,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Admin Info Solution · Haripad",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        FilledTonalButton(
            onClick = onReportClick,
            modifier = Modifier
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = Icons.Default.Assessment,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("Report", fontWeight = FontWeight.SemiBold)
        }
    }
}

// ═══════════════════════════════════════════════════════
//  STATUS DASHBOARD ROW
// ═══════════════════════════════════════════════════════

@Composable
private fun StatusDashboardRow(
    received: Int,
    inProgress: Int,
    ready: Int,
    chipLevel: Int,
    total: Int = 0,
    selectedStatusFilter: String? = null,
    onStatusSelected: (String?) -> Unit = {}
) {
    val cards = listOf(
        DashboardStageSummary("All jobs", total, null, selectedStatusFilter == null, MaterialTheme.colorScheme.secondary),
        DashboardStageSummary("Received", received, "Received", selectedStatusFilter == "Received", StatusReceived),
        DashboardStageSummary(
            "In progress", inProgress, "Work in-progress",
            selectedStatusFilter == "Work in-progress" || selectedStatusFilter == "In Progress",
            StatusInProgressBlue
        ),
        DashboardStageSummary("Ready", ready, "Ready", selectedStatusFilter == "Ready", StatusReady),
        DashboardStageSummary("Chip level", chipLevel, "Chip-Level", selectedStatusFilter == "Chip-Level", StatusDiagnosing)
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
                text = "Job overview",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Tap a stage to filter",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            cards.forEach { card ->
                StatusOverviewCard(card = card) {
                    onStatusSelected(card.filter)
                }
            }
        }
    }
}

private data class DashboardStageSummary(
    val label: String,
    val count: Int,
    val filter: String?,
    val isSelected: Boolean,
    val accent: Color
)

@Composable
private fun StatusOverviewCard(
    card: DashboardStageSummary,
    onClick: () -> Unit
) {
    val containerColor = if (card.isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(100.dp)
            .heightIn(min = 80.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${card.label}, ${card.count} jobs"
                selected = card.isSelected
            },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (card.isSelected) 2.dp else 1.dp,
            color = if (card.isSelected) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.outlineVariant
        ),
        color = containerColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = card.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (card.isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = card.count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (card.isSelected) MaterialTheme.colorScheme.onPrimaryContainer else card.accent,
                maxLines = 1
            )
        }
    }
}
@Composable
private fun StatusWidget(
    icon: ImageVector,
    count: Int,
    label: String,
    color: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Black
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ═══════════════════════════════════════════════════════
//  SEARCH BAR SECTION
// ═══════════════════════════════════════════════════════

@Composable
private fun SearchBarSection(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    "Search ID, customer, phone, device or issue",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = Color(0xFF60A5FA).copy(alpha = 0.40f),
                focusedBorderColor = MaterialTheme.colorScheme.secondary,
                cursorColor = MaterialTheme.colorScheme.secondary,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            )
        )

    }
}

// ═══════════════════════════════════════════════════════
//  FILTER CHIPS ROW
// ═══════════════════════════════════════════════════════

@Composable
private fun FilterChipsRow(
    selectedStatus: String?,
    onStatusSelected: (String?) -> Unit,
    counts: Map<String?, Int>
) {
    val filters = listOf(
        "Newest" to "Newest",
        "Ready" to "Ready",
        "All jobs" to null,
        "Urgent" to "Urgent",
        "In progress" to "Work in-progress",
        "Received" to "Received",
        "Chip level" to "Chip-Level",
        "Return" to "Return",
        "Delivered" to "Delivered",
        "Old jobs" to "Old-Jobs"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        filters.forEach { (label, statusValue) ->
            val isSelected = selectedStatus == statusValue
            val count = counts[statusValue]

            Surface(
                onClick = { onStatusSelected(statusValue) },
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface,
                border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { selected = isSelected }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (count != null) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = count.toString(),
                                modifier = Modifier.padding(horizontal = 4.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isSelected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════
//  JOB LIST HEADER
// ═══════════════════════════════════════════════════════

@Composable
private fun JobListHeader(
    isSearching: Boolean,
    searchQuery: String,
    selectedStatus: String?,
    resultCount: Int,
    onClearStatus: () -> Unit
) {
    val title = when {
        isSearching -> "Search results"
        selectedStatus == null -> "Jobs"
        selectedStatus == "Work in-progress" || selectedStatus == "In Progress" -> "In progress"
        selectedStatus == "Chip-Level" -> "Chip level"
        selectedStatus == "Old-Jobs" -> "Older jobs"
        else -> selectedStatus
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "$resultCount ${if (resultCount == 1) "job" else "jobs"}",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isSearching || selectedStatus != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSearching) {
                    Text(
                        text = "For \"$searchQuery\"",
                        modifier = Modifier.weight(1f, fill = selectedStatus == null),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedStatus != null) {
                    Surface(
                        onClick = onClearStatus,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = selectedStatus,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear $selectedStatus filter",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════
//  JOB CARD
// ═══════════════════════════════════════════════════════

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JobCard(
    job: Job,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val date = remember(job.createdAt) {
        java.text.SimpleDateFormat("d MMM, yyyy", java.util.Locale.getDefault())
            .format(java.util.Date(job.createdAt))
    }

    val statusColor = StatusUtil.getStatusColor(job.rawStatus)

    val statusDisplayText = when (job.rawStatus) {
        "Received" -> "Received"
        "Work in-progress" -> "In Progress"
        "Ready" -> "Ready"
        "Chip-Level" -> "Chip-Level"
        "Pending" -> "Pending"
        "Delivered" -> "Delivered"
        "Return" -> "Return"
        else -> job.rawStatus
    }

    val isReady = job.rawStatus == "Ready"
    val isDelivered = job.rawStatus.equals("Delivered", ignoreCase = true)
    val isReturn = job.rawStatus.startsWith("Return", ignoreCase = true)

    val cardContainerColor = when {
        isDelivered -> StatusDelivered.copy(alpha = 0.08f).compositeOver(MaterialTheme.colorScheme.surface)
        isReturn -> StatusReturned.copy(alpha = 0.10f).compositeOver(MaterialTheme.colorScheme.surface)
        else -> MaterialTheme.colorScheme.surface
    }

    val cardBorderColor = when {
        isReady -> StatusReady.copy(alpha = 0.5f)
        isDelivered -> StatusDelivered.copy(alpha = 0.35f)
        isReturn -> StatusReturned.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = BorderStroke(
            width = if (isReady) 1.5.dp else 1.dp,
            color = cardBorderColor
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
                onLongClickLabel = stringResource(R.string.techmech_enquiry_long_click_label)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Left color stripe
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                statusColor.copy(alpha = 0.1f),
                                statusColor,
                                statusColor.copy(alpha = 0.1f)
                            )
                        ),
                        shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
                    )
            )

            // Main Content Area
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // ── Left Column: Core Info ──
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = job.displayId,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        ),
                        color = LocalSemanticTypography.current.jobId,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = job.customerName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        ),
                        color = LocalSemanticTypography.current.customerName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    // Device Row
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = StatusUtil.getDeviceIcon(job.itemType),
                            contentDescription = null,
                            tint = LocalSemanticTypography.current.brand,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = androidx.compose.ui.text.buildAnnotatedString {
                                withStyle(
                                    androidx.compose.ui.text.SpanStyle(
                                        color = LocalSemanticTypography.current.brand,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                ) {
                                    append(job.make)
                                }
                                if (job.model.isNotBlank()) {
                                    withStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    ) {
                                        append(" ${job.model}")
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

                    // Issue / Remarks
                    if (job.remarks.isNotBlank()) {
                        Text(
                            text = job.remarks,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Phone and Chevron
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        if (job.customerPhone.isNotBlank()) {
                            val dialNumber = PhoneNormalizer.toDialNumber(job.customerPhone)
                            if (dialNumber != null) {
                                Icon(
                                    Icons.Default.Phone,
                                    contentDescription = "Call",
                                    tint = LocalSemanticTypography.current.phone,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            val intent = Intent(Intent.ACTION_DIAL).apply {
                                                data = Uri.parse("tel:$dialNumber")
                                            }
                                            try {
                                                context.startActivity(intent)
                                            } catch (e: android.content.ActivityNotFoundException) {
                                                android.widget.Toast.makeText(context, "No dialer app found on this device", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                )
                                Spacer(Modifier.width(2.dp))
                            }
                            Text(
                                text = PhoneNormalizer.formatForDisplay(job.customerPhone),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                ),
                                color = LocalSemanticTypography.current.phone
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // ── Right Column: Badges ──
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    // Status Badge
                    Box(
                        modifier = Modifier
                            .background(statusColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                            .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = statusDisplayText,
                            color = statusColor,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (job.isDeleted || job.isArchived) {
                        Text(
                            text = if (job.isDeleted) "Deleted record" else "Archived",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                        )
                    }

                    // Date Badge
                    Box(
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = date,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Age Badge
                    val ageText = getAgeBadgeText(job.createdAt)
                    val ageColor = getAgeBadgeColor(job.createdAt)
                    Box(
                        modifier = Modifier
                            .background(ageColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                            .border(1.dp, ageColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = ageText,
                            color = ageColor,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Due Date Badge
                    val isFinished = job.rawStatus.equals("Delivered", ignoreCase = true) || job.rawStatus.startsWith("Return", ignoreCase = true)
                    if (job.dueDate != null && !isFinished) {
                        val calDue = java.util.Calendar.getInstance().apply { timeInMillis = job.dueDate!!; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
                        val calToday = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
                        val daysUntilDue = kotlin.math.round((calDue.timeInMillis - calToday.timeInMillis).toDouble() / (24 * 60 * 60 * 1000L)).toLong()
                        
                        val (badgeColor, badgeText) = when {
                            daysUntilDue < 0 -> MaterialTheme.colorScheme.error to "Overdue ${-daysUntilDue}d"
                            daysUntilDue == 0L -> MaterialTheme.colorScheme.secondary to "Due today"
                            daysUntilDue == 1L -> MaterialTheme.colorScheme.secondary to "Due tomorrow"
                            daysUntilDue in 2..3 -> MaterialTheme.colorScheme.secondary to "Due in ${daysUntilDue}d"
                            else -> MaterialTheme.colorScheme.onSurfaceVariant to "Due in ${daysUntilDue}d"
                        }

                        Box(
                            modifier = Modifier
                                .background(badgeColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                .border(1.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeColor,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun getAgeBadgeText(createdAt: Long): String {
    val diffMs = System.currentTimeMillis() - createdAt
    val days = (diffMs / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(0)
    
    return when {
        days == 0 -> "Today"
        days == 1 -> "1d"
        days in 2..29 -> "Age ${days}d"
        days in 30..89 -> "Age ${days / 7}w"
        else -> "90+d"
    }
}

private fun getAgeBadgeColor(createdAt: Long): Color {
    val diffMs = System.currentTimeMillis() - createdAt
    val days = (diffMs / (1000 * 60 * 60 * 24)).toInt().coerceAtLeast(0)

    return when {
        days <= 6   -> Color(0xFF10B981) // Green
        days in 7..13  -> Color(0xFFF59E0B) // Amber
        days in 14..89 -> Color(0xFFEF4444) // Red
        else           -> Color(0xFF757575) // Neutral Grey — visible on both light and dark
    }
}
