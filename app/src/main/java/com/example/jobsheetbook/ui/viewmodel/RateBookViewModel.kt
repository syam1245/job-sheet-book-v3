package com.example.jobsheetbook.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.repository.RateBookRepository
import com.example.jobsheetbook.domain.catalog.RateBookSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RateBookUiState(
    val rates: List<ComponentRateEntity> = emptyList(),
    val categories: List<String> = emptyList(),
    val totalCount: Int = 0,
    val searchQuery: String = "",
    val selectedCategory: String? = null
)

@HiltViewModel
class RateBookViewModel @Inject constructor(
    private val rateBookRepository: RateBookRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow<String?>(null)

    val allRates: StateFlow<List<ComponentRateEntity>> = rateBookRepository.activeRates
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val uiState: StateFlow<RateBookUiState> = combine(
        rateBookRepository.activeRates,
        _searchQuery,
        _selectedCategory
    ) { allRates, query, category ->
        val categories = RateBookSearch.distinctCategories(allRates)
        val effectiveCategory = category?.takeIf { cat ->
            categories.any { it.equals(cat, ignoreCase = true) }
        }
        val filtered = RateBookSearch.filterRates(
            rates = allRates,
            query = query,
            selectedCategory = effectiveCategory
        )
        RateBookUiState(
            rates = filtered,
            categories = categories,
            totalCount = allRates.size,
            searchQuery = query,
            selectedCategory = effectiveCategory
        )
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RateBookUiState()
    )

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: String?) {
        _selectedCategory.value = if (_selectedCategory.value.equals(category, ignoreCase = true)) {
            null
        } else {
            category
        }
    }

    fun saveRate(
        id: String? = null,
        name: String,
        brand: String,
        specOrVariant: String,
        category: String,
        accountsCost: Int,
        customerPrice: Int?,
        supplier: String = "",
        notes: String = ""
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                rateBookRepository.saveRate(
                    id = id,
                    name = name,
                    brand = brand,
                    specOrVariant = specOrVariant,
                    category = category,
                    accountsCost = accountsCost,
                    customerPrice = customerPrice,
                    supplier = supplier,
                    notes = notes
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("RateBookViewModel", "Failed to save rate", e)
            }
        }
    }

    fun deleteRate(rate: ComponentRateEntity) {
        viewModelScope.launch {
            try {
                rateBookRepository.deleteRate(rate.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("RateBookViewModel", "Failed to delete rate", e)
            }
        }
    }

    fun restoreRate(rate: ComponentRateEntity) {
        viewModelScope.launch {
            try {
                rateBookRepository.restoreRate(rate)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("RateBookViewModel", "Failed to restore rate", e)
            }
        }
    }
}
