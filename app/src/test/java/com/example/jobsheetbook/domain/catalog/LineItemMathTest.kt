package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind
import org.junit.Assert.assertEquals
import org.junit.Test

class LineItemMathTest {

    @Test
    fun `default service charge is 500 when at least one spare is present`() {
        val withSpare = listOf(
            LineItem(
                catalogId = "display_change",
                name = "Display change",
                kind = LineItemKind.SPARE,
                unitPrice = 5000
            )
        )
        assertEquals(500, LineItemMath.defaultServiceCharge(withSpare))
    }

    @Test
    fun `default service charge is 0 when no spare is present`() {
        val onlyService = listOf(
            LineItem(
                catalogId = "os_install",
                name = "OS install",
                kind = LineItemKind.SERVICE,
                unitPrice = 600
            )
        )
        assertEquals(0, LineItemMath.defaultServiceCharge(onlyService))

        val empty = emptyList<LineItem>()
        assertEquals(0, LineItemMath.defaultServiceCharge(empty))

        val onlyUpgrade = listOf(
            LineItem(
                catalogId = "ram_upgrade",
                name = "RAM upgrade",
                kind = LineItemKind.UPGRADE,
                unitPrice = 2000
            )
        )
        assertEquals(0, LineItemMath.defaultServiceCharge(onlyUpgrade))
    }

    @Test
    fun `calculateTotal multiplies quantity and sums all items including service charge`() {
        val items = listOf(
            LineItem(
                catalogId = "ups_battery_change",
                name = "Battery change",
                kind = LineItemKind.SPARE,
                quantity = 3,
                unitPrice = 1200
            ),
            LineItem(
                catalogId = "os_install",
                name = "OS install",
                kind = LineItemKind.SERVICE,
                quantity = 1,
                unitPrice = 600
            ),
            LineItem(
                catalogId = null,
                name = "Service charge",
                kind = LineItemKind.SERVICE_CHARGE,
                quantity = 1,
                unitPrice = 500
            )
        )
        // 3 * 1200 (3600) + 1 * 600 (600) + 1 * 500 (500) = 4700
        assertEquals(4700, LineItemMath.calculateTotal(items))
    }

    @Test
    fun `calculatePartsSubtotal sums only SPARE kind items with quantity`() {
        val items = listOf(
            LineItem(
                catalogId = "display_change",
                name = "Display change",
                kind = LineItemKind.SPARE,
                quantity = 2,
                unitPrice = 5000
            ),
            LineItem(
                catalogId = "os_install",
                name = "OS install",
                kind = LineItemKind.SERVICE,
                quantity = 1,
                unitPrice = 600
            ),
            LineItem(
                catalogId = null,
                name = "Service charge",
                kind = LineItemKind.SERVICE_CHARGE,
                quantity = 1,
                unitPrice = 500
            )
        )
        // 2 * 5000 = 10000
        assertEquals(10000, LineItemMath.calculatePartsSubtotal(items))
    }

    @Test
    fun `zero price items do not crash and compute correctly`() {
        val items = listOf(
            LineItem(
                catalogId = "touchpad_change",
                name = "Touchpad change",
                kind = LineItemKind.SPARE,
                quantity = 1,
                unitPrice = 0
            ),
            LineItem(
                catalogId = null,
                name = "Custom part",
                kind = LineItemKind.SPARE,
                quantity = 2,
                unitPrice = 0
            )
        )
        assertEquals(0, LineItemMath.calculateTotal(items))
        assertEquals(0, LineItemMath.calculatePartsSubtotal(items))
        assertEquals(500, LineItemMath.defaultServiceCharge(items))
    }

    @Test
    fun `custom items and ask items with user entered prices calculate properly`() {
        val customItem = LineItem(
            catalogId = null,
            name = "Special cable",
            variant = null,
            kind = LineItemKind.SPARE,
            quantity = 2,
            unitPrice = 350
        )
        val askItem = LineItem(
            catalogId = "smps_replace",
            name = "SMPS replace",
            variant = null,
            kind = LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 1400
        )
        val fromItem = LineItem(
            catalogId = "cabinet_change",
            name = "Cabinet change",
            variant = null,
            kind = LineItemKind.SPARE,
            quantity = 1,
            unitPrice = 2200
        )

        val items = listOf(customItem, askItem, fromItem)
        // 2 * 350 (700) + 1 * 1400 (1400) + 1 * 2200 (2200) = 4300
        assertEquals(4300, LineItemMath.calculateTotal(items))
        assertEquals(4300, LineItemMath.calculatePartsSubtotal(items))
    }
}
