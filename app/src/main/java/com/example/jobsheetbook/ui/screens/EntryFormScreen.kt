package com.example.jobsheetbook.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.res.stringResource
import com.example.jobsheetbook.R
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.domain.catalog.CatalogItem
import com.example.jobsheetbook.domain.catalog.CatalogVariant
import com.example.jobsheetbook.domain.catalog.PriceType
import com.example.jobsheetbook.domain.catalog.DuplicateMatchKind
import com.example.jobsheetbook.domain.catalog.RateBookDuplicateDetector
import com.example.jobsheetbook.domain.catalog.RateBookSearch
import com.example.jobsheetbook.domain.catalog.ServiceCatalog
import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind
import com.example.jobsheetbook.util.PhoneNormalizer
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.jobsheetbook.ui.theme.*
import com.example.jobsheetbook.ui.viewmodel.JobViewModel
import com.example.jobsheetbook.ui.viewmodel.JobFormUiState
import com.example.jobsheetbook.ui.viewmodel.RateBookViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun EntryFormScreen(
    onSave: (Long) -> Unit,
    onBack: () -> Unit,
    onCaptureImages: () -> Unit,
    viewModel: JobViewModel = hiltViewModel(),
    rateBookViewModel: RateBookViewModel = hiltViewModel()
) {
    val uiState by viewModel.jobFormUiState.collectAsStateWithLifecycle()
    val rateBookState by rateBookViewModel.uiState.collectAsStateWithLifecycle()
    val savedRates = rateBookState.rates
    
    val isEditing = uiState.isEditing
    val jobIdInput = uiState.jobIdInput
    val jobIdError = uiState.jobIdError
    
    val customerPhone = uiState.customerPhone
    val customerName = uiState.customerName

    val make = uiState.make
    val model = uiState.model
    val serialNumber = uiState.serialNumber
    val devicePassword = uiState.devicePassword
    val remarks = uiState.remarks
    val itemType = uiState.itemType

    val jobTypes = uiState.jobTypes
    val dueDate = uiState.dueDate
    val pendingReason = uiState.pendingReason
    val finalCost = uiState.finalCost
    val createdAtInput = uiState.createdAtInput
    val isDeliveredStatus = uiState.isDeliveredStatus
    val deliveredAtInput = uiState.deliveredAtInput

    val capturedImages = uiState.capturedImageUris
    val isDark = MaterialTheme.colorScheme.background == com.example.jobsheetbook.ui.theme.DeepNavy

    // Make selection state (chips) stored in ViewModel so it survives Camera navigation & config changes
    val selectedBrand = uiState.selectedBrand
    val showCustomBrand = uiState.showCustomBrand

    var showAddBottomSheet by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var variantPickerItem by remember { mutableStateOf<CatalogItem?>(null) }
    var focusLineItemIndex by remember { mutableStateOf<Int?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = viewModel.hasUnsavedFormChanges(uiState)

    val attemptBack = {
        if (hasUnsavedChanges && !uiState.isSaving) {
            showDiscardDialog = true
        } else {
            onBack()
        }
    }

    androidx.activity.compose.BackHandler(enabled = hasUnsavedChanges && !uiState.isSaving) {
        showDiscardDialog = true
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard changes?") },
            text = { Text("You have unsaved job details. Are you sure you want to go back?") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Keep Editing")
                }
            }
        )
    }

    val isFormValid = viewModel.isFormValid(uiState)

    // Detect keyboard visibility to hide bottom bar
    val isKeyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (isEditing) "Edit Job" else "New Job",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "#$jobIdInput",
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalSemanticTypography.current.jobId
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = attemptBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            // Hide bottom bar when keyboard is visible to give more screen space
            if (!isKeyboardVisible) {
                Surface(
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp
                ) {
                    Button(
                        onClick = {
                            viewModel.saveJob { id -> onSave(id) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        enabled = isFormValid && !uiState.isSaving,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (uiState.isQuickMode) StatusDelivered else MaterialTheme.colorScheme.secondary,
                            contentColor = Color.White,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        ),
                        contentPadding = PaddingValues(vertical = 16.dp)
                    ) {
                        Text(
                            when {
                                uiState.isQuickMode -> stringResource(R.string.action_save_as_delivered)
                                isEditing -> stringResource(R.string.action_update_job)
                                else -> stringResource(R.string.action_create_job)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            if (!isEditing) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SegmentedButton(
                        selected = !uiState.isQuickMode,
                        onClick = { viewModel.setQuickMode(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text(stringResource(R.string.toggle_full_job))
                    }
                    SegmentedButton(
                        selected = uiState.isQuickMode,
                        onClick = { viewModel.setQuickMode(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text(stringResource(R.string.toggle_quick_job))
                    }
                }

                if (uiState.isQuickMode) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.quick_job_banner_text),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            FormSectionCard(
                icon = Icons.Outlined.Person,
                title = "Customer Details"
            ) {
                OutlinedTextField(
                    value = jobIdInput,
                    onValueChange = { viewModel.onJobIdChange(it) },
                    label = { Text("Job Number") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    isError = jobIdError != null,
                    supportingText = { jobIdError?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    colors = premiumTextFieldColors(LocalSemanticTypography.current.jobId)
                )
                Spacer(Modifier.height(12.dp))
                var phoneWasFocused by remember { mutableStateOf(false) }
                val phoneNorm = PhoneNormalizer.normalize(customerPhone)
                val isPhoneInvalidAndNonBlank = customerPhone.isNotBlank() && phoneNorm is PhoneNormalizer.Result.Invalid

                PremiumTextField(
                    value = customerPhone,
                    onValueChange = { input ->
                        val filtered = input.filter { it in '0'..'9' || it in "+ -()." }.take(20)
                        viewModel.onCustomerPhoneChange(filtered)
                    },
                    label = "Mobile Number",
                    keyboardType = KeyboardType.Phone,
                    color = LocalSemanticTypography.current.phone,
                    isError = isPhoneInvalidAndNonBlank,
                    supportingText = if (isPhoneInvalidAndNonBlank) {
                        { Text(stringResource(R.string.error_phone_invalid)) }
                    } else null,
                    onFocusChanged = { focusState ->
                        if (phoneWasFocused && !focusState.isFocused) {
                            val norm = PhoneNormalizer.normalize(customerPhone)
                            if (norm is PhoneNormalizer.Result.Valid) {
                                viewModel.onCustomerPhoneChange(PhoneNormalizer.formatForDisplay(norm.stored))
                            }
                        }
                        phoneWasFocused = focusState.isFocused
                    }
                )
                Spacer(Modifier.height(12.dp))
                PremiumTextField(
                    value = customerName,
                    onValueChange = { viewModel.onCustomerNameChange(it) },
                    label = "Customer Name",
                    capitalization = KeyboardCapitalization.Words,
                    color = LocalSemanticTypography.current.customerName
                )
            }

            FormSectionCard(
                icon = Icons.AutoMirrored.Outlined.Assignment,
                title = "Job Details"
            ) {
                if (isEditing) {
                    EditableDateField(
                        label = "Creation Date",
                        dateMillis = createdAtInput,
                        isDark = isDark,
                        onDateSelected = { viewModel.onCreatedAtChange(it) }
                    )
                    Spacer(Modifier.height(16.dp))

                    if (isDeliveredStatus) {
                        EditableDateField(
                            label = "Delivered Date",
                            dateMillis = deliveredAtInput,
                            isDark = isDark,
                            placeholder = "Not recorded",
                            onDateSelected = { viewModel.onDeliveredAtChange(it) }
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }

                Text("Job Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val allJobTypes = listOf("HW Repair", "SW Install", "Networking", "Upgrade", "Remote", "On-site", "Data/Backup")
                FlowRow(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allJobTypes.forEach { type ->
                        val isSelected = jobTypes.contains(type)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                val newList = if (isSelected) jobTypes - type else jobTypes + type
                                viewModel.onJobTypesChange(newList)
                            },
                            label = { Text(type) },
                            shape = RoundedCornerShape(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                var showDatePicker by remember { mutableStateOf(false) }
                val datePickerState = rememberDatePickerState(
                    initialSelectedDateMillis = dueDate?.let { com.example.jobsheetbook.util.DatePickerUtil.localMillisToUtcPickerMidnight(it) }
                )
                LaunchedEffect(showDatePicker) {
                    if (showDatePicker) {
                        datePickerState.selectedDateMillis = dueDate?.let {
                            com.example.jobsheetbook.util.DatePickerUtil.localMillisToUtcPickerMidnight(it)
                        }
                    }
                }
                val dueDateInteractionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                LaunchedEffect(dueDateInteractionSource) {
                    dueDateInteractionSource.interactions.collect { interaction ->
                        if (interaction is androidx.compose.foundation.interaction.PressInteraction.Release) {
                            showDatePicker = true
                        }
                    }
                }
                
                val dueDateText = remember(dueDate) {
                    if (dueDate == null) "" else {
                        val status = viewModel.getDueDateStatus(dueDate)
                        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(dueDate!!))
                        when (status) {
                            com.example.jobsheetbook.ui.viewmodel.DueDateStatus.TODAY -> "Today ($dateStr)"
                            com.example.jobsheetbook.ui.viewmodel.DueDateStatus.OVERDUE -> "Overdue ($dateStr)"
                            else -> dateStr
                        }
                    }
                }
                
                OutlinedTextField(
                    value = dueDateText,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Due Date (Optional)") },
                    trailingIcon = { 
                        Row {
                            if (dueDate != null) {
                                IconButton(onClick = { viewModel.onDueDateChange(null) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear Due Date")
                                }
                            }
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = if (isDark) DateTimeDark else DateTimeLight)
                            }
                        }
                    },
                    interactionSource = dueDateInteractionSource,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = premiumTextFieldColors(if (isDark) DateTimeDark else DateTimeLight)
                )

                if (showDatePicker) {
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = {
                            TextButton(onClick = {
                                val localMidnight = datePickerState.selectedDateMillis?.let {
                                    com.example.jobsheetbook.util.DatePickerUtil.utcPickerMillisToLocalMidnight(it)
                                }
                                viewModel.onDueDateChange(localMidnight)
                                showDatePicker = false
                            }) { Text("OK") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
                        }
                    ) {
                        DatePicker(state = datePickerState)
                    }
                }
            }

            FormSectionCard(
                icon = Icons.Outlined.Devices,
                title = "Device Specifications"
            ) {
                // ── Item Type Dropdown ──
                var itemTypeExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = itemTypeExpanded,
                    onExpandedChange = { itemTypeExpanded = it }
                ) {
                    OutlinedTextField(
                        value = itemType,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Item Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = itemTypeExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = premiumTextFieldColors()
                    )
                    ExposedDropdownMenu(
                        expanded = itemTypeExpanded,
                        onDismissRequest = { itemTypeExpanded = false }
                    ) {
                        com.example.jobsheetbook.data.local.ITEM_TYPES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    viewModel.onItemTypeChange(option)
                                    itemTypeExpanded = false
                                },
                                trailingIcon = if (option == itemType) {
                                    { Icon(Icons.Default.Close, contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary) }
                                } else null
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── Make: Cascading Chips ──
                val currentMakes = com.example.jobsheetbook.data.local.makesForItemType(itemType)

                if (currentMakes.isNotEmpty()) {
                    Text("Make", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(currentMakes) { brand ->
                            val isSelected = selectedBrand == brand
                            val brandColor = if (brand == "Others") {
                                Color(0xFF757575)
                            } else {
                                val colors = listOf(
                                    Color(0xFF0096D6), Color(0xFF007DB8), Color(0xFFE2231A),
                                    Color(0xFF00539B), Color(0xFF83B81A), Color(0xFF555555),
                                    Color(0xFF1428A0), Color(0xFFD00000), Color(0xFFF59E0B),
                                    Color(0xFF8B5CF6), Color(0xFF10B981)
                                )
                                colors[kotlin.math.abs(brand.hashCode()) % colors.size]
                            }

                            Surface(
                                modifier = Modifier
                                    .clickable {
                                        viewModel.onBrandChipSelect(brand)
                                    },
                                shape = RoundedCornerShape(16.dp),
                                border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.secondary) 
                                         else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(brandColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = brand.take(2).uppercase(),
                                            color = androidx.compose.ui.graphics.Color.White,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = brand,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                if (showCustomBrand || currentMakes.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    PremiumTextField(
                        value = make,
                        onValueChange = { viewModel.onMakeChange(it) },
                        label = if (currentMakes.isEmpty()) "Make / Brand" else "Custom Make",
                        capitalization = KeyboardCapitalization.Words
                    )
                }

                Spacer(Modifier.height(12.dp))
                PremiumTextField(
                    value = model,
                    onValueChange = { viewModel.onModelChange(it) },
                    label = "Model",
                    capitalization = KeyboardCapitalization.Words
                )
                Spacer(Modifier.height(12.dp))
                PremiumTextField(
                    value = serialNumber,
                    onValueChange = { viewModel.onSerialNumberChange(it) },
                    label = "Serial Number",
                    capitalization = KeyboardCapitalization.Characters
                )
                Spacer(Modifier.height(12.dp))
                var passwordVisible by remember { mutableStateOf(false) }
                PremiumTextField(
                    value = devicePassword,
                    onValueChange = { viewModel.onDevicePasswordChange(it) },
                    label = "Device Password",
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (passwordVisible) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else {
                        androidx.compose.ui.text.input.PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    }
                )
            }

            FormSectionCard(
                icon = Icons.Outlined.CameraAlt,
                title = "Image Documentation"
            ) {
                OutlinedButton(
                    onClick = onCaptureImages,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    Icon(
                        Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Capture Condition Photos",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (capturedImages.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.animateContentSize()
                    ) {
                        itemsIndexed(capturedImages, key = { index, uri -> "${index}_$uri" }) { _, uri ->
                            Card(
                                modifier = Modifier.size(100.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                        .data(uri)
                                        .size(300) // Downsample to 300px
                                        .memoryCacheKey(uri.toString() + "_thumb")
                                        .build(),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }

            FormSectionCard(
                icon = Icons.Outlined.Inventory2,
                title = "Accessories"
            ) {
                val accessoriesList = listOf(
                    "Power Adapter" to "adapter",
                    "Power Cord" to "cord",
                    "Battery" to "battery",
                    "Carry Case" to "bag",
                    "USB Mouse" to "mouse"
                )
                val currentAccessories = uiState.accessories
                accessoriesList.forEach { (label, key) ->
                    val isChecked = currentAccessories[key] == true
                    PremiumAccessoryCheckbox(
                        label = label,
                        checked = isChecked,
                        onCheckedChange = { checked ->
                            val newMap = currentAccessories.toMutableMap()
                            newMap[key] = checked
                            viewModel.onAccessoriesChange(newMap)
                        }
                    )
                }
            }

            FormSectionCard(
                icon = Icons.AutoMirrored.Outlined.Notes,
                title = stringResource(R.string.parts_and_services)
            ) {
                val scope = rememberCoroutineScope()
                val remarksBringIntoViewRequester = remember { BringIntoViewRequester() }
                val pendingBringIntoViewRequester = remember { BringIntoViewRequester() }

                PartsAndServicesCard(
                    lineItems = uiState.lineItems,
                    savedRates = savedRates,
                    serviceCharge = uiState.serviceCharge,
                    itemTotal = uiState.itemTotal,
                    onAddClick = { showAddBottomSheet = true },
                    onUpdateItem = { index, item -> viewModel.updateLineItem(index, item) },
                    onRemoveItem = { index -> viewModel.removeLineItem(index) },
                    onServiceChargeChange = { viewModel.onServiceChargeChange(it) },
                    focusLineItemIndex = focusLineItemIndex,
                    onFocusConsumed = { focusLineItemIndex = null }
                )

                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = remarks,
                    onValueChange = { viewModel.onRemarksChange(it) },
                    label = { Text(stringResource(R.string.label_additional_details)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(remarksBringIntoViewRequester)
                        .onFocusEvent { focusState ->
                            if (focusState.isFocused) {
                                scope.launch { remarksBringIntoViewRequester.bringIntoView() }
                            }
                        },
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Default
                    ),
                    colors = premiumTextFieldColors()
                )

                val remarksRateMatches = remember(savedRates, remarks, make, model, itemType) {
                    RateBookSearch.matchFromRemarks(
                        rates = savedRates,
                        remarks = remarks,
                        make = make,
                        model = model,
                        itemType = itemType
                    ).take(6)
                }
                if (remarksRateMatches.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Matching Rate Book items",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(remarksRateMatches, key = { "remarks_rate_${it.id}" }) { rate ->
                            SuggestionChip(
                                onClick = {
                                    viewModel.addLineItem(RateBookSearch.toLineItem(rate))
                                    if (rate.customerPrice == null) {
                                        focusLineItemIndex = uiState.lineItems.size
                                    }
                                },
                                label = {
                                    Text(
                                        text = "${RateBookSearch.formatTitle(rate)} · ₹${rate.accountsCost}",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = pendingReason,
                    onValueChange = { viewModel.onPendingReasonChange(it) },
                    label = { Text(stringResource(R.string.label_pending_reason)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(pendingBringIntoViewRequester)
                        .onFocusEvent { focusState ->
                            if (focusState.isFocused) {
                                scope.launch { pendingBringIntoViewRequester.bringIntoView() }
                            }
                        },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next
                    ),
                    colors = premiumTextFieldColors()
                )

                Spacer(Modifier.height(16.dp))

                Column(Modifier.fillMaxWidth()) {
                    PremiumTextField(
                        value = if (finalCost > 0) finalCost.toString() else "",
                        onValueChange = { viewModel.onFinalCostChange(it) },
                        label = stringResource(R.string.label_final_cost),
                        readOnly = uiState.isFinalCostReadOnly,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    )
                    if (uiState.finalCostManualOverride || (uiState.hasTrackerRow && uiState.trackerFinalCost > 0) || uiState.hasAnyPricedItem) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when {
                                uiState.finalCostManualOverride -> {
                                    Text(
                                        text = stringResource(R.string.helper_final_cost_manual_override),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (uiState.hasTrackerRow && uiState.trackerFinalCost > 0) {
                                        TextButton(
                                            onClick = { viewModel.setFinalCostManualOverride(false) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text(stringResource(R.string.action_reset_to_techmech), style = MaterialTheme.typography.labelSmall)
                                        }
                                    } else if (uiState.hasAnyPricedItem) {
                                        TextButton(
                                            onClick = { viewModel.resetFinalCostToTotal() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text(stringResource(R.string.action_reset_to_total), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                uiState.hasTrackerRow && uiState.trackerFinalCost > 0 -> {
                                    Text(
                                        text = stringResource(R.string.helper_final_cost_linked_to_tracker, uiState.trackerFinalCost),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                !uiState.finalCostEdited -> {
                                    Text(
                                        text = stringResource(R.string.helper_cost_follows_items),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                else -> {
                                    Text(
                                        text = stringResource(R.string.helper_cost_differs_from_items),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { viewModel.resetFinalCostToTotal() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text(stringResource(R.string.action_reset_to_total), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.setFinalCostManualOverride(!uiState.finalCostManualOverride) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_manual_override),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.subtitle_manual_override),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.finalCostManualOverride,
                            onCheckedChange = { viewModel.setFinalCostManualOverride(it) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        if (showAddBottomSheet) {
            ServiceCatalogBottomSheet(
                itemType = itemType,
                savedRates = savedRates,
                onDismiss = { showAddBottomSheet = false },
                onSelectRate = { rate ->
                    val lineItem = RateBookSearch.toLineItem(rate)
                    viewModel.addLineItem(lineItem)
                    if (rate.customerPrice == null) {
                        focusLineItemIndex = uiState.lineItems.size
                    }
                    showAddBottomSheet = false
                },
                onSelectItem = { item ->
                    if (item.variants.isNotEmpty()) {
                        variantPickerItem = item
                    } else {
                        val lineItem = LineItem(
                            catalogId = item.id,
                            name = item.name,
                            variant = null,
                            kind = item.kind,
                            quantity = 1,
                            unitPrice = item.defaultPrice ?: 0
                        )
                        viewModel.addLineItem(lineItem)
                        if (item.priceType == PriceType.ASK) {
                            focusLineItemIndex = uiState.lineItems.size
                        }
                        showAddBottomSheet = false
                    }
                },
                onCustomItemClick = {
                    showCustomItemDialog = true
                }
            )
        }

        variantPickerItem?.let { item ->
            VariantPickerDialog(
                item = item,
                onDismiss = { variantPickerItem = null },
                onSelectVariant = { variant ->
                    val lineItem = LineItem(
                        catalogId = item.id,
                        name = item.name,
                        variant = variant.name,
                        kind = item.kind,
                        quantity = 1,
                        unitPrice = variant.price ?: 0
                    )
                    viewModel.addLineItem(lineItem)
                    if (variant.price == null) {
                        focusLineItemIndex = uiState.lineItems.size
                    }
                    variantPickerItem = null
                    showAddBottomSheet = false
                }
            )
        }

        if (showCustomItemDialog) {
            CustomItemDialog(
                savedRates = savedRates,
                onDismiss = { showCustomItemDialog = false },
                onSelectSavedRate = { rate ->
                    viewModel.addLineItem(RateBookSearch.toLineItem(rate))
                    if (rate.customerPrice == null) {
                        focusLineItemIndex = uiState.lineItems.size
                    }
                    showCustomItemDialog = false
                    showAddBottomSheet = false
                },
                onAdd = { name, kind, price, saveToRates, accountsCost, brand, spec ->
                    val newRateId = if (saveToRates && accountsCost != null) {
                        UUID.randomUUID().toString().also { generatedId ->
                            rateBookViewModel.saveRate(
                                id = generatedId,
                                name = name,
                                brand = brand,
                                specOrVariant = spec,
                                category = "",
                                accountsCost = accountsCost,
                                customerPrice = price.takeIf { it > 0 }
                            )
                        }
                    } else null

                    val lineItem = LineItem(
                        catalogId = newRateId?.let { "${RateBookSearch.RATE_CATALOG_PREFIX}$it" },
                        name = if (brand.isNotBlank() && !name.contains(brand, ignoreCase = true)) {
                            "${brand.trim()} $name"
                        } else name,
                        variant = spec.trim().takeIf { it.isNotBlank() },
                        kind = kind,
                        quantity = 1,
                        unitPrice = price,
                        accountsCostSnapshot = if (saveToRates) accountsCost else null
                    )
                    viewModel.addLineItem(lineItem)
                    if (price == 0) {
                        focusLineItemIndex = uiState.lineItems.size
                    }
                    showCustomItemDialog = false
                    showAddBottomSheet = false
                }
            )
        }
    }
}

@Composable
private fun FormSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PremiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    readOnly: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    color: Color = MaterialTheme.colorScheme.primary,
    isError: Boolean = false,
    supportingText: @Composable (() -> Unit)? = null,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    trailingIcon: @Composable (() -> Unit)? = null,
    onFocusChanged: ((androidx.compose.ui.focus.FocusState) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        readOnly = readOnly,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusEvent { focusState ->
                if (focusState.isFocused) {
                    scope.launch { bringIntoViewRequester.bringIntoView() }
                }
                onFocusChanged?.invoke(focusState)
            },
        shape = RoundedCornerShape(12.dp),
        singleLine = true,
        isError = isError,
        supportingText = supportingText,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = capitalization,
            imeAction = imeAction
        ),
        colors = premiumTextFieldColors(color)
    )
}

@Composable
private fun premiumTextFieldColors(focusedColor: Color = MaterialTheme.colorScheme.primary) = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = focusedColor,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    focusedLabelColor = focusedColor,
    cursorColor = focusedColor
)

@Composable
private fun PremiumAccessoryCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                checkmarkColor = MaterialTheme.colorScheme.onPrimary
            )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal
        )
    }
}

@Composable
private fun PartsAndServicesCard(
    lineItems: List<LineItem>,
    savedRates: List<ComponentRateEntity>,
    serviceCharge: Int,
    itemTotal: Int,
    onAddClick: () -> Unit,
    onUpdateItem: (Int, LineItem) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onServiceChargeChange: (Int) -> Unit,
    focusLineItemIndex: Int?,
    onFocusConsumed: () -> Unit
) {
    val savedRatesById = remember(savedRates) { savedRates.associateBy { it.id } }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.parts_and_services),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_add_item), style = MaterialTheme.typography.labelMedium)
                }
            }

            if (lineItems.isNotEmpty()) {
                lineItems.forEachIndexed { index, item ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val displayName = if (!item.variant.isNullOrBlank()) {
                                "${item.name} (${item.variant})"
                            } else {
                                item.name
                            }
                            Text(
                                displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            val snapshotCost = item.accountsCostSnapshot
                            val linkedRate = RateBookSearch.extractRateId(item.catalogId)?.let { savedRatesById[it] }
                            if (snapshotCost != null) {
                                Text(
                                    stringResource(R.string.label_ref_accounts_cost, snapshotCost),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else if (linkedRate != null) {
                                Text(
                                    "Current rate: ₹${linkedRate.accountsCost}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else if (RateBookSearch.isRateBookLineItem(item.catalogId)) {
                                Text(
                                    stringResource(R.string.nav_rates),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else if (item.catalogId == null) {
                                Text(
                                    stringResource(R.string.action_custom_item),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        val catalogItem = remember(item.catalogId) {
                            ServiceCatalog.getAllCatalogItems().firstOrNull { it.id == item.catalogId }
                        }
                        val allowQty = item.catalogId == null ||
                            RateBookSearch.isRateBookLineItem(item.catalogId) ||
                            (catalogItem?.allowQuantity == true)
                        if (allowQty) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (item.quantity > 1) {
                                            onUpdateItem(index, item.copy(quantity = item.quantity - 1))
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Remove,
                                        contentDescription = stringResource(R.string.desc_decrease_qty),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    "${item.quantity}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                                IconButton(
                                    onClick = {
                                        if (item.quantity < 99) {
                                            onUpdateItem(index, item.copy(quantity = item.quantity + 1))
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = stringResource(R.string.desc_increase_qty),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        val focusRequester = remember { FocusRequester() }
                        if (focusLineItemIndex == index) {
                            LaunchedEffect(focusRequester) {
                                focusRequester.requestFocus()
                                onFocusConsumed()
                            }
                        }

                        OutlinedTextField(
                            value = if (item.unitPrice > 0) item.unitPrice.toString() else "",
                            onValueChange = { str ->
                                val digits = str.filter { it.isDigit() }
                                val newPrice = if (digits.isEmpty()) 0 else digits.toIntOrNull()
                                if (newPrice != null) {
                                    onUpdateItem(index, item.copy(unitPrice = newPrice))
                                }
                            },
                            placeholder = { Text(stringResource(R.string.hint_price_not_set), style = MaterialTheme.typography.labelSmall) },
                            supportingText = if (item.unitPrice == 0) {
                                { Text(stringResource(R.string.hint_price_not_set), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                            } else null,
                            prefix = { Text("₹") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            colors = premiumTextFieldColors(),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .width(115.dp)
                                .focusRequester(focusRequester)
                        )

                        IconButton(
                            onClick = { onRemoveItem(index) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.desc_remove_item, item.name),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val hasChipLevelSuggestion = remember(lineItems) {
                    lineItems.any { li ->
                        ServiceCatalog.getAllCatalogItems().any { it.id == li.catalogId && it.suggestsChipLevel }
                    }
                }
                if (hasChipLevelSuggestion) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                stringResource(R.string.hint_suggests_chip_level),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (lineItems.isNotEmpty() || serviceCharge > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.label_service_charge),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = if (serviceCharge > 0) serviceCharge.toString() else "",
                        onValueChange = { str ->
                            val digits = str.filter { it.isDigit() }
                            val newCharge = if (digits.isEmpty()) 0 else digits.toIntOrNull()
                            if (newCharge != null) {
                                onServiceChargeChange(newCharge)
                            }
                        },
                        placeholder = { Text("0") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        colors = premiumTextFieldColors(),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.width(115.dp)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.label_total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "₹$itemTotal",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServiceCatalogBottomSheet(
    itemType: String,
    savedRates: List<ComponentRateEntity>,
    onDismiss: () -> Unit,
    onSelectRate: (ComponentRateEntity) -> Unit,
    onSelectItem: (CatalogItem) -> Unit,
    onCustomItemClick: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val matchingRates = remember(savedRates, searchQuery) {
        RateBookSearch.filterRates(savedRates, searchQuery)
    }
    val catalog = remember(itemType) { ServiceCatalog.getCatalogFor(itemType) }
    val filteredCategories = remember(catalog, searchQuery) {
        val filtered = if (searchQuery.isBlank()) {
            catalog
        } else {
            catalog.filter { it.name.contains(searchQuery, ignoreCase = true) || it.category.contains(searchQuery, ignoreCase = true) }
        }
        filtered.groupBy { it.category }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.title_add_part_or_service),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_cancel))
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.placeholder_search_catalog)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    { IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.desc_clear_search)) } }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = premiumTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                if (matchingRates.isEmpty() && filteredCategories.isEmpty()) {
                    item(key = "empty_catalog_hint") {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "No saved rates yet for this search. Use Custom item below to add one."
                            } else {
                                "No matching items found. Use Custom item below to add it."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                }
                if (matchingRates.isNotEmpty()) {
                    item(key = "header_saved_rates") {
                        Text(
                            text = stringResource(R.string.section_saved_rates),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                    items(matchingRates, key = { "rate_${it.id}" }) { rate ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectRate(rate) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = RateBookSearch.formatTitle(rate),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                val sub = buildString {
                                    append(stringResource(R.string.label_ref_accounts_cost, rate.accountsCost))
                                    if (rate.category.isNotBlank()) {
                                        append(" · ${rate.category}")
                                    }
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val priceText = rate.customerPrice?.let { "₹$it" }
                                ?: stringResource(R.string.label_price_ask)
                            Text(
                                text = priceText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (filteredCategories.isNotEmpty() && matchingRates.isNotEmpty()) {
                    item(key = "header_standard_catalog") {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                }

                filteredCategories.forEach { (category, items) ->
                    item(key = "header_$category") {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                        )
                    }
                    items(items, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectItem(item) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val kindLabel = when (item.kind) {
                                    LineItemKind.SPARE -> stringResource(R.string.kind_spare)
                                    LineItemKind.SERVICE -> stringResource(R.string.kind_service)
                                    LineItemKind.UPGRADE -> stringResource(R.string.kind_upgrade)
                                    LineItemKind.SERVICE_CHARGE -> stringResource(R.string.label_service_charge)
                                }
                                Text(kindLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                            val priceLabel = when (item.priceType) {
                                PriceType.FIXED -> "₹${item.defaultPrice}"
                                PriceType.FROM -> stringResource(R.string.label_price_from, item.defaultPrice ?: 0)
                                PriceType.ASK -> stringResource(R.string.label_price_ask)
                            }
                            Text(
                                priceLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = onCustomItemClick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_custom_item))
            }
        }
    }
}

@Composable
private fun VariantPickerDialog(
    item: CatalogItem,
    onDismiss: () -> Unit,
    onSelectVariant: (CatalogVariant) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_select_variant, item.name)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.variants.forEach { variant ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectVariant(variant) }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(variant.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        val priceText = if (variant.price != null) "₹${variant.price}" else stringResource(R.string.label_price_ask)
                        Text(priceText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun CustomItemDialog(
    savedRates: List<ComponentRateEntity>,
    onDismiss: () -> Unit,
    onSelectSavedRate: (ComponentRateEntity) -> Unit,
    onAdd: (
        name: String,
        kind: LineItemKind,
        price: Int,
        saveToRates: Boolean,
        accountsCost: Int?,
        brand: String,
        spec: String
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf(LineItemKind.SPARE) }
    var priceText by remember { mutableStateOf("") }
    var saveToRateBook by remember { mutableStateOf(false) }
    var accountsCostText by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var spec by remember { mutableStateOf("") }

    val autofillMatches = remember(savedRates, name) {
        if (name.trim().length < 2) emptyList()
        else RateBookSearch.filterRates(savedRates, name).take(3)
    }

    val duplicateMatch = remember(savedRates, name, brand, spec, saveToRateBook) {
        if (!saveToRateBook) null
        else RateBookDuplicateDetector.findDuplicate(
            existingRates = savedRates,
            name = name,
            brand = brand,
            specOrVariant = spec
        )
    }
    val isBlockedDuplicate = saveToRateBook && duplicateMatch?.kind == DuplicateMatchKind.EXACT_DUPLICATE

    val parsedAccountsCost = accountsCostText.toIntOrNull()
    val canAdd = name.isNotBlank() && (!saveToRateBook || (parsedAccountsCost != null && !isBlockedDuplicate))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_custom_item)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_item_name)) },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = premiumTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (autofillMatches.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Use saved Rate Book item:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        autofillMatches.forEach { match ->
                            Surface(
                                onClick = { onSelectSavedRate(match) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = RateBookSearch.formatTitle(match),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Accts: ₹${match.accountsCost}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Text(stringResource(R.string.label_kind), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        LineItemKind.SPARE to stringResource(R.string.kind_spare),
                        LineItemKind.SERVICE to stringResource(R.string.kind_service),
                        LineItemKind.UPGRADE to stringResource(R.string.kind_upgrade)
                    ).forEach { (kind, label) ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(stringResource(R.string.label_item_price)) },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(8.dp),
                    colors = premiumTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { saveToRateBook = !saveToRateBook }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = saveToRateBook,
                        onCheckedChange = { saveToRateBook = it }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.label_save_to_rates),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.subtitle_save_to_rates),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (saveToRateBook) {
                    OutlinedTextField(
                        value = accountsCostText,
                        onValueChange = { accountsCostText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("${stringResource(R.string.label_accounts_cost)} *") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(8.dp),
                        colors = premiumTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = brand,
                            onValueChange = { brand = it },
                            label = { Text("Brand") },
                            placeholder = { Text("Dell / HP") },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = premiumTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = spec,
                            onValueChange = { spec = it },
                            label = { Text("Type / Spec") },
                            placeholder = { Text("65W C-type") },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = premiumTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (duplicateMatch != null) {
                        val isExact = duplicateMatch.kind == DuplicateMatchKind.EXACT_DUPLICATE
                        val bannerColor = if (isExact) {
                            com.example.jobsheetbook.ui.theme.RubyRed
                        } else {
                            com.example.jobsheetbook.ui.theme.StatusDiagnosing
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = bannerColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isExact) "Already in Rate Book (saving blocked)" else "Possible duplicate in Rate Book",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = bannerColor
                                )
                                Text(
                                    text = "${duplicateMatch.reason} (Accts: ₹${duplicateMatch.existing.accountsCost})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                TextButton(
                                    onClick = { onSelectSavedRate(duplicateMatch.existing) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text(
                                        "Use Existing Item",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = bannerColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (canAdd) {
                        val parsed = priceText.toIntOrNull() ?: 0
                        onAdd(
                            name.trim(),
                            selectedKind,
                            parsed,
                            saveToRateBook,
                            parsedAccountsCost,
                            brand,
                            spec
                        )
                    }
                },
                enabled = canAdd
            ) {
                Text(stringResource(R.string.action_add_item))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditableDateField(
    label: String,
    dateMillis: Long?,
    isDark: Boolean,
    placeholder: String = "",
    onDateSelected: (Long) -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = dateMillis?.let {
            com.example.jobsheetbook.util.DatePickerUtil.localMillisToUtcPickerMidnight(it)
        }
    )
    LaunchedEffect(showDatePicker, dateMillis) {
        if (showDatePicker) {
            datePickerState.selectedDateMillis = dateMillis?.let {
                com.example.jobsheetbook.util.DatePickerUtil.localMillisToUtcPickerMidnight(it)
            }
        }
    }
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.PressInteraction.Release) {
                showDatePicker = true
            }
        }
    }

    val dateText = remember(dateMillis) {
        if (dateMillis == null) "" else {
            SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(dateMillis))
        }
    }

    OutlinedTextField(
        value = dateText,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder) }) else null,
        trailingIcon = {
            IconButton(onClick = { showDatePicker = true }) {
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = if (isDark) DateTimeDark else DateTimeLight
                )
            }
        },
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = premiumTextFieldColors(if (isDark) DateTimeDark else DateTimeLight)
    )

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let {
                        onDateSelected(
                            com.example.jobsheetbook.util.DatePickerUtil.utcPickerMillisToLocalMidnight(it)
                        )
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
