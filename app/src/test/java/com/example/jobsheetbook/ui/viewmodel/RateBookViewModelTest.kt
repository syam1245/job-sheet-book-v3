package com.example.jobsheetbook.ui.viewmodel

import app.cash.turbine.test
import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.data.repository.RateBookRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RateBookViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val ratesFlow = MutableStateFlow(
        listOf(
            ComponentRateEntity(
                id = "r1",
                name = "Laptop charger",
                brand = "Dell",
                specOrVariant = "65W C-type",
                category = "Charger",
                accountsCost = 2200
            ),
            ComponentRateEntity(
                id = "r2",
                name = "Laptop charger",
                brand = "HP",
                specOrVariant = "65W",
                category = "Charger",
                accountsCost = 1500
            ),
            ComponentRateEntity(
                id = "r3",
                name = "256GB SSD",
                brand = "WD",
                specOrVariant = "NVMe",
                category = "Storage",
                accountsCost = 1900
            )
        )
    )

    private lateinit var repository: RateBookRepository
    private lateinit var viewModel: RateBookViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        every { repository.activeRates } returns ratesFlow
        viewModel = RateBookViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState filters by search query and category dynamically`() = runTest(testDispatcher) {
        viewModel.uiState.test {
            assertEquals(RateBookUiState(), awaitItem())

            val loaded = awaitItem()
            assertEquals(3, loaded.totalCount)
            assertEquals(listOf("Charger", "Storage"), loaded.categories)
            assertEquals(3, loaded.rates.size)

            viewModel.onSearchQueryChange("dell c-type")
            val searched = awaitItem()
            assertEquals(listOf("r1"), searched.rates.map { it.id })

            viewModel.onSearchQueryChange("")
            awaitItem()

            viewModel.onCategorySelected("Storage")
            val byCategory = awaitItem()
            assertEquals(listOf("r3"), byCategory.rates.map { it.id })

            // Selecting same category again toggles it off
            viewModel.onCategorySelected("Storage")
            val clearedCategory = awaitItem()
            assertEquals(3, clearedCategory.rates.size)
        }
    }

    @Test
    fun `saveRate deleteRate and restoreRate delegate to repository`() = runTest(testDispatcher) {
        viewModel.saveRate(
            id = null,
            name = "Laptop charger",
            brand = "Asus",
            specOrVariant = "45W",
            category = "Charger",
            accountsCost = 1500,
            customerPrice = null,
            supplier = "Accounts",
            notes = ""
        )
        advanceUntilIdle()
        coVerify(exactly = 1) {
            repository.saveRate(
                id = null,
                name = "Laptop charger",
                brand = "Asus",
                specOrVariant = "45W",
                category = "Charger",
                accountsCost = 1500,
                customerPrice = null,
                supplier = "Accounts",
                notes = ""
            )
        }

        val item = ratesFlow.value.first()
        viewModel.deleteRate(item)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.deleteRate("r1") }

        viewModel.restoreRate(item)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.restoreRate(item) }
    }
}
