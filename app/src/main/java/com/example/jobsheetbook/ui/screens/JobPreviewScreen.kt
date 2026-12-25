package com.example.jobsheetbook.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.jobsheetbook.domain.models.Job
import com.example.jobsheetbook.ui.theme.*
import com.example.jobsheetbook.ui.viewmodel.JobViewModel
import com.example.jobsheetbook.ui.viewmodel.JobPreviewUiState
import com.example.jobsheetbook.util.PhoneNormalizer
import com.example.jobsheetbook.util.StatusUtil
import com.example.jobsheetbook.util.WhatsAppUtil
import java.text.SimpleDateFormat
import java.util.*

import androidx.compose.ui.res.stringResource
import com.example.jobsheetbook.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JobPreviewScreen(
    jobId: Long,
    onBack: () -> Unit,
    onEditClick: (Long) -> Unit,
    onDeleteClick: (Long) -> Unit,
    viewModel: JobViewModel = hiltViewModel(),
    chipLevelViewModel: com.example.jobsheetbook.ui.screens.chiplevel.ChipLevelViewModel = hiltViewModel()
) {
    var partsOrderTrigger by remember { mutableIntStateOf(0) }

    val previewFlow = remember(jobId) {
        viewModel.getJobPreviewUiState(jobId)
    }
    val uiState by previewFlow.collectAsStateWithLifecycle(initialValue = JobPreviewUiState())
    val job = uiState.job
    val events = uiState.events
    val partsState = uiState.partsState
    val pendingTransition by viewModel.pendingStatusTransition.collectAsStateWithLifecycle()

    var showDeleteDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val statuses = listOf("Received", "Work in-progress", "Ready", "Chip-Level", "Pending", "Delivered", "Return")
    val isDark = MaterialTheme.colorScheme.background == com.example.jobsheetbook.ui.theme.DeepNavy

    pendingTransition?.let { pending ->
        if (pending.jobId == jobId) {
            com.example.jobsheetbook.ui.screens.components.TransitionWarningDialog(
                pendingTransition = pending,
                displayJobId = job?.displayId ?: "",
                onConfirm = { viewModel.confirmStatusTransition() },
                onCancel = { viewModel.cancelStatusTransition() }
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = RoundedCornerShape(20.dp),
            title = { Text("Delete Job", fontWeight = FontWeight.Bold) },
            text = { Text("This moves the job to Trash Bin. You can restore it later from Settings.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteJob(jobId) {
                            onDeleteClick(jobId)
                        }
                        showDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteDialog = false },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            job?.displayId ?: "Job #$jobId", 
                            style = MaterialTheme.typography.titleMedium, 
                            fontWeight = FontWeight.Bold,
                            color = LocalSemanticTypography.current.jobId
                        )
                        job?.let {
                            Text(
                                "${it.make} ${it.model}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                actions = {
                    val editColor = LocalSemanticTypography.current.brand
                    val deleteColor = com.example.jobsheetbook.ui.theme.RubyRed
                    val shareColor = LocalSemanticTypography.current.phone

                    IconButton(onClick = { onEditClick(jobId) }) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(editColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit Job",
                                tint = editColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(deleteColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete Job",
                                tint = deleteColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    val whatsAppDigits = PhoneNormalizer.toWhatsAppDigits(job?.customerPhone)
                    if (!job?.customerPhone.isNullOrBlank() && whatsAppDigits != null) {
                        IconButton(onClick = {
                            job?.let {
                                val message = WhatsAppUtil.generateStatusMessage(it)
                                val url = WhatsAppUtil.getWhatsAppIntentUrl(it.customerPhone, message)
                                if (url != null) {
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        data = url.toUri()
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (e: android.content.ActivityNotFoundException) {
                                        android.widget.Toast.makeText(context, context.getString(com.example.jobsheetbook.R.string.no_app_to_open_link), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(shareColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "WhatsApp Receipt",
                                    tint = shareColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        job?.let { currentJob ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(Modifier.height(4.dp))

                // ── Status Section ──
                SectionCard(icon = Icons.Outlined.Build, title = "Repair Status") {
                    val statusColor = StatusUtil.getStatusColor(currentJob.rawStatus)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(statusColor))
                        Spacer(Modifier.width(10.dp))
                        Text(currentJob.rawStatus, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = statusColor)
                    }

                    if (currentJob.rawStatus == "Pending" && currentJob.pendingReason.isNotBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            color = StatusWaiting.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StatusWaiting.copy(alpha = 0.2f))
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Info, contentDescription = null, tint = StatusWaiting, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("On Hold", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = StatusWaiting)
                                    Text(currentJob.pendingReason, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    var expanded by remember { mutableStateOf(false) }
                    var showChipLevelDialog by remember { mutableStateOf(false) }
                    var tmJobId by remember { mutableStateOf("") }
                    var workDone by remember { mutableStateOf("") }
                    var tmCostStr by remember { mutableStateOf("") }
                    var finalCostStr by remember(showChipLevelDialog, currentJob.jobId) {
                        val cost = com.example.jobsheetbook.util.CostUtil.resolveFinalCost(
                            currentJob.finalCost,
                            uiState.chipLevelInfo?.finalCost,
                            currentJob.finalCostManualOverride
                        )
                        mutableStateOf(if (cost > 0) cost.toString() else "")
                    }

                    val calculatedProfit = remember(tmCostStr, finalCostStr, currentJob.finalCost, currentJob.finalCostManualOverride) {
                        val final = finalCostStr.toIntOrNull() ?: if (currentJob.finalCostManualOverride) currentJob.finalCost else 0
                        val tm = tmCostStr.toIntOrNull() ?: 0
                        if (final > 0 || currentJob.finalCostManualOverride) final - tm else 0
                    }

                    LaunchedEffect(currentJob.jobId) {
                        viewModel.uiEvents.collect { event ->
                            when (event) {
                                is com.example.jobsheetbook.ui.viewmodel.JobUiEvent.OpenChipLevelDialog -> {
                                    if (event.jobId == currentJob.jobId) {
                                        tmJobId = event.tmJobId
                                        workDone = event.workDone
                                        tmCostStr = if (event.tmCost > 0) event.tmCost.toString() else ""
                                        finalCostStr = if (event.finalCost > 0) event.finalCost.toString() else ""
                                        showChipLevelDialog = true
                                    }
                                }
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = !expanded }
                    ) {
                        OutlinedTextField(
                            value = currentJob.rawStatus,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Update Status") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            statuses.forEach { status ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(StatusUtil.getStatusColor(status)))
                                            Spacer(Modifier.width(12.dp))
                                            Text(status)
                                        }
                                    },
                                    onClick = {
                                        viewModel.updateJobStatus(currentJob, status)
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (showChipLevelDialog) {
                        AlertDialog(
                            onDismissRequest = { showChipLevelDialog = false },
                            shape = RoundedCornerShape(20.dp),
                            title = { Text("Outsource to Chip-Level", fontWeight = FontWeight.Bold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Enter TechMech tracking details below.")
                                    OutlinedTextField(
                                        value = tmJobId,
                                        onValueChange = { tmJobId = it },
                                        label = { Text("TechMech Job #") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    OutlinedTextField(
                                        value = workDone,
                                        onValueChange = { workDone = it },
                                        label = { Text("Work / Section") },
                                        placeholder = { Text("e.g. IO Section, Display IC") },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    OutlinedTextField(
                                        value = tmCostStr,
                                        onValueChange = { tmCostStr = it.filter { char -> char.isDigit() }.take(9) },
                                        label = { Text("TechMech Cost (₹)") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                        ),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    OutlinedTextField(
                                        value = finalCostStr,
                                        onValueChange = { finalCostStr = it.filter { char -> char.isDigit() }.take(9) },
                                        label = { Text("Final Cost to Customer (₹)") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                        ),
                                        supportingText = if (currentJob.finalCostManualOverride) {
                                            { Text(stringResource(R.string.techmech_manual_override_active, currentJob.finalCost)) }
                                        } else null,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    if (finalCostStr.isNotBlank() || currentJob.finalCostManualOverride) {
                                        Text("Profit: ₹$calculatedProfit", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        chipLevelViewModel.saveChipLevelDetails(
                                            jobId = currentJob.jobId,
                                            tmJobId = tmJobId,
                                            tmCost = tmCostStr.toIntOrNull() ?: 0,
                                            finalCost = finalCostStr.toIntOrNull() ?: 0,
                                            workDone = workDone
                                        )
                                        showChipLevelDialog = false
                                    }
                                ) { Text("Save Details") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showChipLevelDialog = false }) { Text("Skip") }
                            }
                        )
                    }
                }

                if (partsState != null && partsState!!.orderStatus != "Cleared") {
                    PartsOrderCard(
                        partsState = partsState!!,
                        jobId = jobId,
                        itemType = currentJob.itemType,
                        make = currentJob.make,
                        model = currentJob.model,
                        customerName = currentJob.customerName,
                        displayId = currentJob.displayId,
                        onMarkOrdered = { 
                            viewModel.markPartsOrdered(jobId)
                            partsOrderTrigger++
                        },
                        onMarkArrived = { 
                            viewModel.markPartsArrived(jobId)
                            partsOrderTrigger++
                        },
                        onConfirmOrder = { 
                            viewModel.confirmPartsOrder(jobId)
                            partsOrderTrigger++
                        },
                        onSkipOrder = { 
                            viewModel.clearPartsState(jobId)
                            partsOrderTrigger++
                        },
                        context = context
                    )
                }

                // ── Customer Contact ──
                SectionCard(icon = Icons.Outlined.Call, title = "Customer Details") {
                    Text(
                        text = currentJob.customerName, 
                        style = MaterialTheme.typography.titleLarge, 
                        fontWeight = FontWeight.ExtraBold, 
                        color = LocalSemanticTypography.current.customerName
                    )
                    if (currentJob.customerPhone.isNotBlank()) {
                        val dialNumber = PhoneNormalizer.toDialNumber(currentJob.customerPhone)
                        Spacer(Modifier.height(8.dp))
                        val phoneModifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (dialNumber != null) {
                                    Modifier.clickable {
                                        val intent = Intent(Intent.ACTION_DIAL).apply { data = "tel:$dialNumber".toUri() }
                                        try {
                                            context.startActivity(intent)
                                        } catch (e: android.content.ActivityNotFoundException) {
                                            android.widget.Toast.makeText(context, "No dialer app found on this device", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else Modifier
                            )
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                            .padding(horizontal = 16.dp, vertical = 12.dp)

                        Text(
                            text = PhoneNormalizer.formatForDisplay(currentJob.customerPhone),
                            modifier = phoneModifier,
                            style = MaterialTheme.typography.titleMedium, 
                            fontWeight = FontWeight.SemiBold, 
                            color = LocalSemanticTypography.current.phone
                        )
                    }
                }

                // ── Device Details ──
                SectionCard(
                    icon = Icons.Outlined.Devices,
                    title = "Device Details",
                    headerColor = SectionHeaderLite
                ) {
                    DetailRow("Type", currentJob.itemType)
                    DetailRow("Make", currentJob.make, valueColor = LocalSemanticTypography.current.brand)
                    DetailRow("Model", currentJob.model)
                    DetailRow("Serial", currentJob.serialNumber)
                    DetailRow(
                        "Password",
                        if (currentJob.devicePassword.isBlank()) "Not set" else "••••••••"
                    )
                    val isFinished = currentJob.rawStatus.equals("Delivered", ignoreCase = true) || currentJob.rawStatus.startsWith("Return", ignoreCase = true)
                    if (currentJob.dueDate != null && !isFinished) {
                        val status = viewModel.getDueDateStatus(currentJob.dueDate)
                        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(currentJob.dueDate))
                        val (dueText, dueColor) = when (status) {
                            com.example.jobsheetbook.ui.viewmodel.DueDateStatus.OVERDUE -> "Overdue ($dateStr)" to Color(0xFFEF4444)
                            com.example.jobsheetbook.ui.viewmodel.DueDateStatus.TODAY -> "Today ($dateStr)" to Color(0xFFF97316)
                            com.example.jobsheetbook.ui.viewmodel.DueDateStatus.URGENT -> "Urgent ($dateStr)" to Color(0xFFEAB308)
                            else -> dateStr to (if (isDark) DateTimeDark else DateTimeLight)
                        }
                        DetailRow("Target Due Date", dueText, valueColor = dueColor)
                    }

                    val effectiveFinalCost = com.example.jobsheetbook.util.CostUtil.resolveFinalCost(
                        currentJob.finalCost,
                        uiState.chipLevelInfo?.finalCost,
                        currentJob.finalCostManualOverride
                    )
                    if (effectiveFinalCost > 0 || currentJob.finalCostManualOverride) {
                        DetailRow(
                            if (currentJob.finalCostManualOverride) "Final Cost (Manual)" else "Final Cost",
                            "₹$effectiveFinalCost"
                        )
                    }
                }

                // ── Job Types ──
                if (currentJob.jobTypes.isNotEmpty()) {
                    SectionCard(icon = Icons.AutoMirrored.Outlined.Assignment, title = "Job Type Tags") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            currentJob.jobTypes.forEach { type ->
                                SuggestionChip(onClick = {}, label = { Text(type) })
                            }
                        }
                    }
                }

                // ── Accessories ──
                if (currentJob.accessories.isNotEmpty() && currentJob.accessories.any { it.value }) {
                    SectionCard(icon = Icons.Outlined.Inventory2, title = "Accessories") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            currentJob.accessories.filter { it.value }.forEach { (key, _) ->
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = key.replaceFirstChar { it.uppercase() }, 
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), 
                                        style = MaterialTheme.typography.labelMedium, 
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // ── Services and Spares ──
                if (currentJob.lineItems.isNotEmpty()) {
                    SectionCard(
                        icon = Icons.Outlined.Build,
                        title = stringResource(R.string.title_services_and_spares),
                        headerColor = SectionHeaderLite
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            currentJob.lineItems.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val displayName = if (!item.variant.isNullOrBlank()) {
                                            "${item.name} (${item.variant})"
                                        } else {
                                            item.name
                                        }
                                        Text(displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        if (item.quantity > 1) {
                                            Text(
                                                "${item.quantity} × ₹${item.unitPrice}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        "₹${item.quantity * item.unitPrice}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(R.string.label_total),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                val total = currentJob.lineItems.sumOf { it.quantity * it.unitPrice }
                                Text(
                                    "₹$total",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // ── Remarks ──
                if (currentJob.remarks.isNotBlank()) {
                    SectionCard(
                        icon = Icons.AutoMirrored.Outlined.Notes,
                        title = "Remarks",
                        headerColor = SectionHeaderLite
                    ) {
                        Text(currentJob.remarks, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // ── Device Photos ──
                if (currentJob.imagePaths.isNotEmpty()) {
                    SectionCard(icon = Icons.Outlined.PhotoCamera, title = "Device Photos (${currentJob.imagePaths.size})") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(currentJob.imagePaths, key = { index, path -> "${index}_$path" }) { _, path ->
                                Card(
                                    modifier = Modifier.size(100.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(path)
                                            .size(300)
                                            .memoryCacheKey(path + "_thumb")
                                            .build(),
                                        contentDescription = "Device Photo",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                    }
                }

                // ── History Timeline ──
                SectionCard(
                    icon = Icons.Outlined.History,
                    title = "History Log",
                    headerColor = SectionHeaderLite
                ) {
                    if (events.isEmpty()) {
                        Text("No history recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    } else {
                        events.forEachIndexed { index, event ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(24.dp)) {
                                    val dotColor = if (event.eventType == "STATUS_CHANGE") {
                                        val desc = event.description
                                        val matchedStatus = listOf(
                                            "Returned - Awaiting Delivery",
                                            "Work in-progress",
                                            "In Progress",
                                            "In-Progress",
                                            "Chip-Level",
                                            "Sent Out",
                                            "Delivered",
                                            "Pending",
                                            "Ready",
                                            "Return",
                                            "Received"
                                        ).firstOrNull { desc.contains(it, ignoreCase = true) }
                                        if (matchedStatus != null) {
                                            StatusUtil.getStatusColor(matchedStatus)
                                        } else {
                                            MaterialTheme.colorScheme.secondary
                                        }
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                                    if (index < events.size - 1) {
                                        Box(modifier = Modifier.width(1.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(event.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(event.timestamp)), 
                                        style = MaterialTheme.typography.labelSmall, 
                                        color = if (isDark) DateTimeDark else DateTimeLight
                                    )
                                }
                            }
                        }
                    }
                }

                // ── Created Info ──
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Created", style = MaterialTheme.typography.labelSmall, color = SectionHeaderLite.copy(alpha = 0.85f))
                            Text(
                                SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(currentJob.createdAt)), 
                                style = MaterialTheme.typography.bodyMedium, 
                                fontWeight = FontWeight.Medium,
                                color = SectionHeaderLite
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Time", style = MaterialTheme.typography.labelSmall, color = SectionHeaderLite.copy(alpha = 0.85f))
                            Text(
                                SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(currentJob.createdAt)), 
                                style = MaterialTheme.typography.bodyMedium, 
                                fontWeight = FontWeight.Medium,
                                color = SectionHeaderLite
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        } ?: Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
        }
    }
}

@Composable
private fun SectionCard(
    icon: ImageVector,
    title: String,
    headerColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = headerColor)
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = headerColor)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    if (value.isNotBlank()) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = valueColor)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f), modifier = Modifier.padding(vertical = 2.dp))
    }
}

@Composable
private fun PartsOrderCard(
    partsState: com.example.jobsheetbook.data.repository.PartsOrderState,
    jobId: Long,
    itemType: String = "",
    make: String,
    model: String,
    customerName: String,
    displayId: String,
    onMarkOrdered: () -> Unit,
    onMarkArrived: () -> Unit,
    onConfirmOrder: () -> Unit,
    onSkipOrder: () -> Unit,
    context: android.content.Context
) {
    if (partsState.orderStatus == "Pending" && !partsState.confirmedOrder) {
        SectionCard(icon = Icons.Outlined.Build, title = "🔧 Parts Detected") {
            Text("The following parts were mentioned in this job's remarks:\n${partsState.detectedParts.joinToString(", ")}\nDo you need to ORDER these parts, or just noted for reference?", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConfirmOrder, modifier = Modifier.weight(1f)) {
                    Text("Yes, I Need to Order")
                }
                OutlinedButton(onClick = onSkipOrder, modifier = Modifier.weight(1f)) {
                    Text("Just a Note, Skip")
                }
            }
        }
    } else {
        SectionCard(icon = Icons.Outlined.Build, title = "Parts Required") {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                partsState.detectedParts.forEach { part ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = part.replaceFirstChar { it.uppercase() }, 
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), 
                            style = MaterialTheme.typography.labelMedium, 
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            
            Spacer(Modifier.height(12.dp))
            
            val (statusText, statusColor) = when (partsState.orderStatus) {
                "Pending" -> "Pending" to Color(0xFFFFA000) // Amber
                "Ordered" -> "Ordered" to DeepOrangeAccent // Deep Orange
                "Arrived" -> "Arrived" to Color(0xFF388E3C) // Green
                else -> partsState.orderStatus to Color.Gray
            }
            
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Status: ", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                Spacer(Modifier.width(6.dp))
                Text(statusText, style = MaterialTheme.typography.bodyMedium, color = statusColor, fontWeight = FontWeight.Bold)
            }
            
            Spacer(Modifier.height(12.dp))
            
            val deviceSummary = WhatsAppUtil.formatDeviceSummary(itemType, make, model)
            val whatsappMessage = """
Parts Order Request:
Job #$displayId | $customerName
Device: $deviceSummary
Parts needed: ${partsState.detectedParts.joinToString(", ")}
            """.trimIndent()
            
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (partsState.orderStatus) {
                    "Pending" -> {
                        // Track whether the confirmation dialog is open
                        var showOrderConfirm by remember { mutableStateOf(false) }

                        if (showOrderConfirm) {
                            AlertDialog(
                                onDismissRequest = { showOrderConfirm = false },
                                title = { Text("Confirm Parts Order") },
                                text = {
                                    Text(
                                        "Mark this parts order as placed and open WhatsApp to send the order message?\n\n" +
                                        "Parts: ${partsState.detectedParts.joinToString(", ")}"
                                    )
                                },
                                confirmButton = {
                                    Button(onClick = {
                                        showOrderConfirm = false
                                        // Only commit the state change after user confirms
                                        onMarkOrdered()
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            data = android.net.Uri.parse("https://wa.me/?text=" + android.net.Uri.encode(whatsappMessage))
                                        }
                                        try {
                                            context.startActivity(intent)
                                        } catch (e: android.content.ActivityNotFoundException) {
                                            android.widget.Toast.makeText(context, context.getString(com.example.jobsheetbook.R.string.no_app_to_open_link), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }) {
                                        Text("Yes, Mark as Ordered")
                                    }
                                },
                                dismissButton = {
                                    OutlinedButton(onClick = { showOrderConfirm = false }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }

                        Button(
                            onClick = { showOrderConfirm = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Mark as Ordered")
                        }
                        OutlinedButton(onClick = { }, enabled = false, modifier = Modifier.weight(1f)) {
                            Text("Mark as Arrived")
                        }
                    }
                    "Ordered" -> {
                        Button(onClick = { }, enabled = false, modifier = Modifier.weight(1f)) {
                            Text("✓ Ordered")
                        }
                        Button(onClick = onMarkArrived, modifier = Modifier.weight(1f)) {
                            Text("Mark as Arrived")
                        }
                    }
                    "Arrived" -> {
                        Text("✓ Parts Arrived", color = Color(0xFF388E3C), fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                    }
                }
            }
        }
    }
}
