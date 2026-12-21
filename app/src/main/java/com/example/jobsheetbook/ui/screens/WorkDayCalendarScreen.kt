package com.example.jobsheetbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.jobsheetbook.domain.workday.CalendarDayInfo
import com.example.jobsheetbook.domain.workday.DayAttendanceState
import com.example.jobsheetbook.domain.workday.WorkDayAnalyzer
import com.example.jobsheetbook.ui.theme.RubyRed
import com.example.jobsheetbook.ui.theme.StatusDiagnosing
import com.example.jobsheetbook.ui.theme.StatusReady
import com.example.jobsheetbook.ui.viewmodel.WorkDayViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkDayCalendarScreen(
    onBack: () -> Unit,
    viewModel: WorkDayViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val summary = uiState.monthSummary
    var selectedDay by remember { mutableStateOf<CalendarDayInfo?>(null) }

    val monthTitle = remember(uiState.selectedYear, uiState.selectedMonthZeroBased) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, uiState.selectedYear)
            set(Calendar.MONTH, uiState.selectedMonthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Leave & Work Calendar",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Unconfirmed Missed Workdays Prompt (only inside Settings -> Leave & Work Calendar)
            val missedDays = uiState.missedWorkDays
            if (missedDays.isNotEmpty()) {
                val first = missedDays.first()
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusDiagnosing.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, StatusDiagnosing.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (missedDays.size == 1) {
                                "No jobs on ${first.displayDate} — were you on leave?"
                            } else {
                                "${missedDays.size} workdays had no jobs (latest: ${first.displayDate})"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        missedDays.take(5).forEach { day ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = day.displayDate,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.markNoJobsWorking(day.dateKey) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text("0 Jobs", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = { viewModel.markLeave(day.dateKey) },
                                        colors = ButtonDefaults.buttonColors(containerColor = RubyRed),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text("On Leave", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Monthly Summary Strip
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SummaryStatItem("Working", summary.workingDays.toString(), StatusReady)
                    SummaryStatItem("Leaves", summary.leaveDays.toString(), RubyRed)
                    SummaryStatItem("Sundays", summary.sundayOffDays.toString(), MaterialTheme.colorScheme.onSurfaceVariant)
                    SummaryStatItem("Jobs", summary.totalJobs.toString(), MaterialTheme.colorScheme.primary)
                }
            }

            // Month Switcher + Grid
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { viewModel.previousMonth() }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                        }
                        Text(
                            text = monthTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        IconButton(onClick = { viewModel.nextMonth() }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Weekday headers (Mon .. Sun)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { idx, label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (idx == 6) RubyRed.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val firstDay = summary.days.firstOrNull()
                    // Convert Calendar.DAY_OF_WEEK (Sun=1, Mon=2..Sat=7) -> Mon=0..Sun=6
                    val leadingEmpty = if (firstDay == null) 0 else (firstDay.dayOfWeek + 5) % 7
                    val cells: List<CalendarDayInfo?> = List(leadingEmpty) { null } + summary.days
                    val rows = cells.chunked(7)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rows.forEach { week ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (i in 0 until 7) {
                                    val day = week.getOrNull(i)
                                    if (day == null) {
                                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                    } else {
                                        CalendarDayCell(
                                            day = day,
                                            modifier = Modifier.weight(1f),
                                            onClick = { selectedDay = day }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Legend
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Tap any date to mark Leave or Working (0 jobs).",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LegendDot("Worked", StatusReady)
                        LegendDot("On Leave", RubyRed)
                        LegendDot("Unconfirmed", StatusDiagnosing)
                        LegendDot("Sun Off", MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    selectedDay?.let { day ->
        DayActionDialog(
            day = day,
            onDismiss = { selectedDay = null },
            onMarkLeave = { note ->
                viewModel.markLeave(day.dateKey, note)
                selectedDay = null
            },
            onMarkNoJobs = {
                viewModel.markNoJobsWorking(day.dateKey)
                selectedDay = null
            },
            onMarkWorkedExtra = {
                viewModel.markWorkedExtra(day.dateKey)
                selectedDay = null
            },
            onClear = {
                viewModel.clearWorkDay(day.dateKey)
                selectedDay = null
            }
        )
    }
}

@Composable
private fun SummaryStatItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CalendarDayCell(
    day: CalendarDayInfo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor: Color
    val borderColor: Color
    val textColor: Color

    when (day.state) {
        DayAttendanceState.WORKED -> {
            bgColor = StatusReady.copy(alpha = 0.16f)
            borderColor = StatusReady.copy(alpha = 0.5f)
            textColor = MaterialTheme.colorScheme.onSurface
        }
        DayAttendanceState.ON_LEAVE -> {
            bgColor = RubyRed.copy(alpha = 0.16f)
            borderColor = RubyRed.copy(alpha = 0.6f)
            textColor = RubyRed
        }
        DayAttendanceState.UNCONFIRMED -> {
            bgColor = StatusDiagnosing.copy(alpha = 0.14f)
            borderColor = StatusDiagnosing.copy(alpha = 0.6f)
            textColor = MaterialTheme.colorScheme.onSurface
        }
        DayAttendanceState.SUNDAY_OFF -> {
            bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            borderColor = Color.Transparent
            textColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        }
        DayAttendanceState.NO_JOBS_WORKING -> {
            bgColor = MaterialTheme.colorScheme.surface
            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            textColor = MaterialTheme.colorScheme.onSurface
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = day.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (day.state == DayAttendanceState.ON_LEAVE || day.jobCount > 0) FontWeight.Bold else FontWeight.Medium
                ),
                color = textColor
            )
            if (day.jobCount > 0) {
                Text(
                    text = "${day.jobCount}j",
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    color = StatusReady,
                    fontWeight = FontWeight.Bold
                )
            } else if (day.state == DayAttendanceState.ON_LEAVE) {
                Text(
                    text = "L",
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    color = RubyRed,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DayActionDialog(
    day: CalendarDayInfo,
    onDismiss: () -> Unit,
    onMarkLeave: (String) -> Unit,
    onMarkNoJobs: () -> Unit,
    onMarkWorkedExtra: () -> Unit,
    onClear: () -> Unit
) {
    var note by remember(day.dateKey) { mutableStateOf(day.note) }
    val isSunday = day.dayOfWeek == Calendar.SUNDAY

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = WorkDayAnalyzer.formatDisplayDate(day.dateKey),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val statusLabel = when (day.state) {
                    DayAttendanceState.WORKED -> if (day.jobCount > 0) "Worked (${day.jobCount} jobs)" else "Worked (Extra day)"
                    DayAttendanceState.ON_LEAVE -> "On Leave"
                    DayAttendanceState.NO_JOBS_WORKING -> "Working day (0 jobs)"
                    DayAttendanceState.UNCONFIRMED -> "Unconfirmed (0 jobs logged)"
                    DayAttendanceState.SUNDAY_OFF -> "Sunday (Weekly Off)"
                }
                Text(
                    text = "Current: $statusLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Leave note (optional)") },
                    placeholder = { Text("e.g. Personal, Festival, Sick leave") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onMarkLeave(note) },
                        colors = ButtonDefaults.buttonColors(containerColor = RubyRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Mark as On Leave")
                    }
                    if (!isSunday) {
                        OutlinedButton(
                            onClick = onMarkNoJobs,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Working Day (0 Jobs)")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onMarkWorkedExtra,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Mark Sunday as Worked")
                        }
                    }
                    if (day.state == DayAttendanceState.ON_LEAVE || day.state == DayAttendanceState.NO_JOBS_WORKING ||
                        (isSunday && day.state == DayAttendanceState.WORKED && day.jobCount == 0)
                    ) {
                        TextButton(
                            onClick = onClear,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clear Custom Status")
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
