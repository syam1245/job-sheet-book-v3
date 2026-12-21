package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.domain.models.LineItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateBookSearchTest {

    private val sampleRates = listOf(
        ComponentRateEntity(
            id = "r1",
            name = "Laptop charger",
            brand = "Dell",
            specOrVariant = "65W C-type",
            category = "Charger",
            accountsCost = 2200,
            customerPrice = null
        ),
        ComponentRateEntity(
            id = "r2",
            name = "Laptop charger",
            brand = "Dell",
            specOrVariant = "65W Normal",
            category = "Charger",
            accountsCost = 1800,
            customerPrice = 2400
        ),
        ComponentRateEntity(
            id = "r3",
            name = "Laptop charger",
            brand = "HP",
            specOrVariant = "65W",
            category = "Charger",
            accountsCost = 1500,
            customerPrice = null
        ),
        ComponentRateEntity(
            id = "r4",
            name = "256GB NVMe SSD",
            brand = "WD",
            specOrVariant = "Gen3",
            category = "Storage",
            accountsCost = 1900,
            customerPrice = 2800
        )
    )

    @Test
    fun `matchesQuery supports multi-token matching across name brand and spec`() {
        val result = RateBookSearch.filterRates(sampleRates, "dell 65 c-type")
        assertEquals(listOf("r1"), result.map { it.id })
    }

    @Test
    fun `filterRates respects category filter case-insensitively`() {
        val result = RateBookSearch.filterRates(sampleRates, "", selectedCategory = "storage")
        assertEquals(listOf("r4"), result.map { it.id })
    }

    @Test
    fun `distinctCategories returns unique sorted non-blank categories`() {
        val withExtra = sampleRates + ComponentRateEntity(id = "r5", name = "Thermal paste", category = "")
        assertEquals(listOf("Charger", "Storage"), RateBookSearch.distinctCategories(withExtra))
    }

    @Test
    fun `toLineItem never copies accountsCost when customerPrice is null`() {
        val lineItem = RateBookSearch.toLineItem(sampleRates[0])
        assertEquals("rate:r1", lineItem.catalogId)
        assertEquals("Dell Laptop charger", lineItem.name)
        assertEquals("65W C-type", lineItem.variant)
        assertEquals(LineItemKind.SPARE, lineItem.kind)
        assertEquals(0, lineItem.unitPrice)
        assertEquals(2200, lineItem.accountsCostSnapshot)
        assertTrue(RateBookSearch.isRateBookLineItem(lineItem.catalogId))
        assertEquals("r1", RateBookSearch.extractRateId(lineItem.catalogId))
    }

    @Test
    fun `toLineItem uses customerPrice when set and avoids duplicate brand in name`() {
        val brandedName = ComponentRateEntity(
            id = "r6",
            name = "Dell 90W charger",
            brand = "Dell",
            specOrVariant = "Normal",
            accountsCost = 2200,
            customerPrice = 2700
        )
        val lineItem = RateBookSearch.toLineItem(brandedName)
        assertEquals("Dell 90W charger", lineItem.name)
        assertEquals(2700, lineItem.unitPrice)
        assertFalse(RateBookSearch.isRateBookLineItem(null))
    }

    @Test
    fun `prioritizeForMake places matching brand items first`() {
        val prioritized = RateBookSearch.prioritizeForMake(sampleRates, "HP")
        assertEquals("r3", prioritized.first().id)
        assertEquals(4, prioritized.size)
    }

    @Test
    fun `matchFromRemarks returns empty when no keyword matches and filters strictly to matching brand`() {
        assertEquals(emptyList<String>(), RateBookSearch.matchFromRemarks(sampleRates, "no").map { it.id })
        assertEquals(emptyList<String>(), RateBookSearch.matchFromRemarks(sampleRates, "hinge broken").map { it.id })

        val matches = RateBookSearch.matchFromRemarks(sampleRates, "need charger", make = "HP")
        assertEquals(listOf("r3"), matches.map { it.id })
    }

    @Test
    fun `matchFromRemarks excludes other brand batteries and ignores generic action words`() {
        val batteryRates = listOf(
            ComponentRateEntity(id = "b_dell", name = "Laptop battery", brand = "Dell", specOrVariant = "3-cell", category = "Battery", accountsCost = 2200),
            ComponentRateEntity(id = "b_hp", name = "Laptop battery (HP)", brand = "", specOrVariant = "4-cell", category = "Battery", accountsCost = 2400),
            ComponentRateEntity(id = "b_lenovo", name = "Laptop battery", brand = "", specOrVariant = "Lenovo IdeaPad", category = "Battery", accountsCost = 2100),
            ComponentRateEntity(id = "b_asus_zen", name = "Laptop battery", brand = "Asus", specOrVariant = "Zenbook", category = "Battery", accountsCost = 3200),
            ComponentRateEntity(id = "b_asus_vivo", name = "Laptop battery", brand = "Asus", specOrVariant = "Vivobook 15", category = "Battery", accountsCost = 2800),
            ComponentRateEntity(id = "disp_asus", name = "Display change", brand = "Asus", specOrVariant = "15.6 FHD", category = "Display", accountsCost = 4500)
        )

        val matches = RateBookSearch.matchFromRemarks(
            rates = batteryRates,
            remarks = "battery change",
            make = "Asus",
            model = "Vivobook 15",
            itemType = "Laptop"
        )
        assertEquals(listOf("b_asus_vivo", "b_asus_zen"), matches.map { it.id })
    }

    @Test
    fun `matchFromRemarks keeps universal components for branded laptop and respects itemType`() {
        val mixedRates = sampleRates + listOf(
            ComponentRateEntity(id = "b_laptop", name = "Laptop battery", brand = "APC", category = "Battery", accountsCost = 2000),
            ComponentRateEntity(id = "b_ups", name = "UPS battery", brand = "APC", specOrVariant = "12V 7Ah", category = "Battery", accountsCost = 1100)
        )

        val ssdMatches = RateBookSearch.matchFromRemarks(
            rates = mixedRates,
            remarks = "ssd upgrade",
            make = "Asus",
            itemType = "Laptop"
        )
        assertEquals(listOf("r4"), ssdMatches.map { it.id })

        val upsMatches = RateBookSearch.matchFromRemarks(
            rates = mixedRates,
            remarks = "battery change",
            make = "APC",
            itemType = "UPS"
        )
        assertEquals(listOf("b_ups"), upsMatches.map { it.id })
    }
}
