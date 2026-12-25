package com.example.jobsheetbook.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.jobsheetbook.R
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.domain.catalog.DuplicateMatchKind
import com.example.jobsheetbook.domain.catalog.RateBookDuplicateDetector
import com.example.jobsheetbook.domain.catalog.RateBookSearch
import com.example.jobsheetbook.ui.theme.LocalSemanticTypography
import com.example.jobsheetbook.ui.viewmodel.RateBookViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RateBookScreen(
    viewModel: RateBookViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allRates by viewModel.allRates.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEditor by remember { mutableStateOf(false) }
    var editingRate by remember { mutableStateOf<ComponentRateEntity?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingRate = null
                    showEditor = true
                },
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
                text = { Text(stringResource(R.string.action_add_rate), fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
            item {
                RateBookTopBar(totalCount = uiState.totalCount)
            }

            item {
                RateBookSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = viewModel::onSearchQueryChange
                )
            }

            if (uiState.categories.isNotEmpty()) {
                item {
                    RateBookCategoryRow(
                        categories = uiState.categories,
                        selectedCategory = uiState.selectedCategory,
                        onSelect = viewModel::onCategorySelected
                    )
                }
            }

            if (uiState.rates.isEmpty()) {
                item {
                    RateBookEmptyState(
                        hasSearch = uiState.searchQuery.isNotBlank(),
                        hasCategory = uiState.selectedCategory != null,
                        onClearFilters = {
                            viewModel.onSearchQueryChange("")
                            if (uiState.selectedCategory != null) {
                                viewModel.onCategorySelected(null)
                            }
                        },
                        onAddFirst = {
                            editingRate = null
                            showEditor = true
                        }
                    )
                }
            } else {
                items(
                    items = uiState.rates,
                    key = { it.id }
                ) { rate ->
                    ComponentRateCard(
                        rate = rate,
                        onClick = {
                            editingRate = rate
                            showEditor = true
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    if (showEditor) {
        RateEditorDialog(
            initial = editingRate,
            existingRates = allRates,
            existingCategories = uiState.categories,
            onEditExisting = { existing -> editingRate = existing },
            onDismiss = {
                showEditor = false
                editingRate = null
            },
            onSave = { name, brand, spec, category, accountsCost, customerPrice, supplier, notes ->
                viewModel.saveRate(
                    id = editingRate?.id,
                    name = name,
                    brand = brand,
                    specOrVariant = spec,
                    category = category,
                    accountsCost = accountsCost,
                    customerPrice = customerPrice,
                    supplier = supplier,
                    notes = notes
                )
                showEditor = false
                editingRate = null
            },
            onDelete = editingRate?.let { target ->
                {
                    showEditor = false
                    editingRate = null
                    viewModel.deleteRate(target)
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = "Removed ${RateBookSearch.formatTitle(target)}",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreRate(target)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun RateBookTopBar(totalCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.rate_book_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    letterSpacing = (-0.35).sp
                ),
                color = LocalSemanticTypography.current.phone,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.rate_book_subtitle),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = "$totalCount ${if (totalCount == 1) "item" else "items"}",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RateBookSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        placeholder = {
            Text(
                text = stringResource(R.string.placeholder_search_rates),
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
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

@Composable
private fun RateBookCategoryRow(
    categories: List<String>,
    selectedCategory: String?,
    onSelect: (String?) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onSelect(null) },
            label = { Text("All") },
            shape = RoundedCornerShape(20.dp)
        )
        categories.forEach { category ->
            val isSelected = selectedCategory.equals(category, ignoreCase = true)
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(category) },
                label = { Text(category) },
                shape = RoundedCornerShape(20.dp)
            )
        }
    }
}

@Composable
private fun ComponentRateCard(
    rate: ComponentRateEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val updatedText = remember(rate.updatedAt) {
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(rate.updatedAt))
    }
    val title = remember(rate.name, rate.brand, rate.specOrVariant) {
        RateBookSearch.formatTitle(rate)
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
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
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaParts = buildList {
                    if (rate.category.isNotBlank()) add(rate.category)
                    if (rate.supplier.isNotBlank()) add(rate.supplier)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalSemanticTypography.current.brand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (rate.notes.isNotBlank()) {
                    Text(
                        text = rate.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "Updated $updatedText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "Accounts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                        Text(
                            text = "₹${rate.accountsCost}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                rate.customerPrice?.let { custPrice ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = stringResource(R.string.label_customer_rate_short, custPrice),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = LocalSemanticTypography.current.phone
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RateBookEmptyState(
    hasSearch: Boolean,
    hasCategory: Boolean,
    onClearFilters: () -> Unit,
    onAddFirst: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (hasSearch) Icons.Default.Search else Icons.Default.Sell,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (hasSearch || hasCategory) "No matching components" else "No component rates yet",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasSearch || hasCategory) {
                "Try another keyword (like brand, wattage, or C-type) or clear filters."
            } else {
                "Save component rates as you get them from accounts (for example: Laptop charger 65W C-type Dell - ₹2200) and update prices anytime."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        if (hasSearch || hasCategory) {
            TextButton(onClick = onClearFilters) {
                Text("Clear filters")
            }
        } else {
            Button(
                onClick = onAddFirst,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_rate))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RateEditorDialog(
    initial: ComponentRateEntity?,
    existingRates: List<ComponentRateEntity>,
    existingCategories: List<String>,
    onEditExisting: (ComponentRateEntity) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        brand: String,
        spec: String,
        category: String,
        accountsCost: Int,
        customerPrice: Int?,
        supplier: String,
        notes: String
    ) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var brand by remember(initial?.id) { mutableStateOf(initial?.brand.orEmpty()) }
    var spec by remember(initial?.id) { mutableStateOf(initial?.specOrVariant.orEmpty()) }
    var category by remember(initial?.id) { mutableStateOf(initial?.category.orEmpty()) }
    var accountsCostText by remember(initial?.id) {
        mutableStateOf(initial?.accountsCost?.toString().orEmpty())
    }
    var customerPriceText by remember(initial?.id) {
        mutableStateOf(initial?.customerPrice?.toString().orEmpty())
    }
    var supplier by remember(initial?.id) { mutableStateOf(initial?.supplier.orEmpty()) }
    var notes by remember(initial?.id) { mutableStateOf(initial?.notes.orEmpty()) }

    val duplicateMatch = remember(existingRates, name, brand, spec, initial?.id) {
        RateBookDuplicateDetector.findDuplicate(
            existingRates = existingRates,
            name = name,
            brand = brand,
            specOrVariant = spec,
            excludeId = initial?.id
        )
    }
    val isBlockedDuplicate = duplicateMatch?.kind == DuplicateMatchKind.EXACT_DUPLICATE
    val parsedAccountsCost = accountsCostText.toIntOrNull()
    val canSave = name.isNotBlank() && parsedAccountsCost != null && !isBlockedDuplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (initial == null) "Add Component Rate" else "Edit Component Rate",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete rate",
                            tint = com.example.jobsheetbook.ui.theme.RubyRed
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Component Name *") },
                    placeholder = { Text("e.g. Laptop charger") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (duplicateMatch != null) {
                    val isExact = duplicateMatch.kind == DuplicateMatchKind.EXACT_DUPLICATE
                    val bannerColor = if (isExact) {
                        com.example.jobsheetbook.ui.theme.RubyRed
                    } else {
                        com.example.jobsheetbook.ui.theme.StatusDiagnosing
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isExact) "Duplicate entry blocked" else "Possible duplicate",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = bannerColor
                            )
                            Text(
                                text = "${duplicateMatch.reason} (Accts: ₹${duplicateMatch.existing.accountsCost})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = { onEditExisting(duplicateMatch.existing) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text(
                                    "Edit Existing Item",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = bannerColor
                                )
                            }
                        }
                    }
                }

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
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = spec,
                        onValueChange = { spec = it },
                        label = { Text("Type / Spec") },
                        placeholder = { Text("65W C-type") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = accountsCostText,
                    onValueChange = { accountsCostText = it.filter { ch -> ch.isDigit() }.take(9) },
                    label = { Text(stringResource(R.string.label_accounts_cost)) },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = customerPriceText,
                    onValueChange = { customerPriceText = it.filter { ch -> ch.isDigit() }.take(9) },
                    label = { Text(stringResource(R.string.label_customer_price_optional)) },
                    supportingText = { Text(stringResource(R.string.helper_customer_price_optional)) },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (optional)") },
                    placeholder = { Text("e.g. Charger, Display, SSD") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (existingCategories.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        existingCategories.take(6).forEach { existingCat ->
                            SuggestionChip(
                                onClick = { category = existingCat },
                                label = { Text(existingCat, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = supplier,
                    onValueChange = { supplier = it },
                    label = { Text("Source / Supplier (optional)") },
                    placeholder = { Text("e.g. Accounts, Main distributor") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 2,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cost = parsedAccountsCost ?: return@Button
                    val custPrice = customerPriceText.toIntOrNull()
                    onSave(name, brand, spec, category, cost, custPrice, supplier, notes)
                },
                enabled = canSave
            ) {
                Text(if (initial == null) "Save Rate" else "Update Rate")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
