package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.util.PartsKeywordDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceCatalogTest {

    @Test
    fun `all catalog item ids are unique`() {
        val allItems = ServiceCatalog.getAllCatalogItems()
        val ids = allItems.map { it.id }
        assertEquals("IDs should be unique", ids.distinct().size, ids.size)
    }

    @Test
    fun `item names are unique within each item type`() {
        listOf("laptop", "desktop", "ups").forEach { itemType ->
            val catalog = ServiceCatalog.getCatalogFor(itemType)
            val names = catalog.map { it.name }
            assertEquals("Names should be unique in $itemType catalog", names.distinct().size, names.size)
        }
    }

    @Test
    fun `fixed and from items have a price, ask items have null price`() {
        ServiceCatalog.getAllCatalogItems().forEach { item ->
            when (item.priceType) {
                PriceType.FIXED, PriceType.FROM -> {
                    assertNotNull("Item ${item.id} with ${item.priceType} must have defaultPrice", item.defaultPrice)
                    assertTrue("Item ${item.id} price must be > 0", item.defaultPrice!! > 0)
                }
                PriceType.ASK -> {
                    assertNull("Item ${item.id} with ASK should have null defaultPrice", item.defaultPrice)
                }
            }
        }
    }

    @Test
    fun `variant lists exist only for SSD install and Body change`() {
        ServiceCatalog.getAllCatalogItems().forEach { item ->
            if (item.variants.isNotEmpty()) {
                assertTrue(
                    "Only ssd_install and body_change should have variants, but ${item.id} has variants",
                    item.id in setOf("ssd_install", "body_change")
                )
            } else {
                assertTrue(
                    "ssd_install and body_change must have variants",
                    item.id !in setOf("ssd_install", "body_change")
                )
            }
        }
    }

    @Test
    fun `detector check for all catalog items and variants matches expectedPartCategories`() {
        ServiceCatalog.getAllCatalogItems().forEach { item ->
            if (item.variants.isNotEmpty()) {
                item.variants.forEach { variant ->
                    val remarks = RemarksBuilder.buildRemarks(
                        listOf(
                            LineItem(
                                catalogId = item.id,
                                name = item.name,
                                variant = variant.name,
                                kind = item.kind,
                                quantity = 1,
                                unitPrice = variant.price ?: 0
                            )
                        )
                    )
                    val detected = PartsKeywordDetector.detectParts(remarks).toSet()
                    assertEquals(
                        "Detector mismatch for ${item.id} variant ${variant.name} (remarks: '$remarks')",
                        item.expectedPartCategories,
                        detected
                    )
                }
            } else {
                val remarks = RemarksBuilder.buildRemarks(
                    listOf(
                        LineItem(
                            catalogId = item.id,
                            name = item.name,
                            variant = null,
                            kind = item.kind,
                            quantity = 1,
                            unitPrice = item.defaultPrice ?: 0
                        )
                    )
                )
                val detected = PartsKeywordDetector.detectParts(remarks).toSet()
                assertEquals(
                    "Detector mismatch for ${item.id} (remarks: '$remarks')",
                    item.expectedPartCategories,
                    detected
                )
            }
        }
    }

    @Test
    fun `keyboard change specifically matches both Keyboard and Motherboard due to board keyword`() {
        val detected = PartsKeywordDetector.detectParts("Keyboard change").toSet()
        assertEquals(setOf("Keyboard", "Motherboard"), detected)
    }
}
