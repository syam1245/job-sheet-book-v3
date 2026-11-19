package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RemarksBuilderTest {

    @Test
    fun `buildRemarks with items and no free text`() {
        val items = listOf(
            LineItem(
                catalogId = "display_change",
                name = "Display change",
                kind = LineItemKind.SPARE,
                unitPrice = 5000
            ),
            LineItem(
                catalogId = "ssd_install",
                name = "SSD install",
                variant = "256GB",
                kind = LineItemKind.SPARE,
                unitPrice = 5500
            ),
            LineItem(
                catalogId = null,
                name = "Service charge",
                kind = LineItemKind.SERVICE_CHARGE,
                unitPrice = 500
            )
        )
        val remarks = RemarksBuilder.buildRemarks(items, "")
        assertEquals("Display change, SSD install (256GB)", remarks)
    }

    @Test
    fun `buildRemarks with items and free text`() {
        val items = listOf(
            LineItem(
                catalogId = "display_change",
                name = "Display change",
                kind = LineItemKind.SPARE,
                unitPrice = 5000
            )
        )
        val remarks = RemarksBuilder.buildRemarks(items, "Customer needs it by evening")
        assertEquals("Display change | Customer needs it by evening", remarks)
    }

    @Test
    fun `buildRemarks with no items returns free text alone`() {
        val remarks = RemarksBuilder.buildRemarks(emptyList(), "Some issue description")
        assertEquals("Some issue description", remarks)
    }

    @Test
    fun `buildRemarks with only service charge returns free text alone`() {
        val items = listOf(
            LineItem(
                catalogId = null,
                name = "Service charge",
                kind = LineItemKind.SERVICE_CHARGE,
                unitPrice = 500
            )
        )
        val remarks = RemarksBuilder.buildRemarks(items, "Only service fee applied")
        assertEquals("Only service fee applied", remarks)
    }

    @Test
    fun `parseFreeText for job with lineItems recovers text after first pipe`() {
        val remarks = "Display change | Customer needs it by evening"
        val parsed = RemarksBuilder.parseFreeText(remarks, hasLineItems = true)
        assertEquals("Customer needs it by evening", parsed)

        val remarksNoFreeText = "Display change, SSD install (256GB)"
        val parsedEmpty = RemarksBuilder.parseFreeText(remarksNoFreeText, hasLineItems = true)
        assertEquals("", parsedEmpty)
    }

    @Test
    fun `parseFreeText handles additional pipes inside free text`() {
        val remarks = "Display change | Notes part 1 | Notes part 2 | urgent"
        val parsed = RemarksBuilder.parseFreeText(remarks, hasLineItems = true)
        assertEquals("Notes part 1 | Notes part 2 | urgent", parsed)
    }

    @Test
    fun `parseFreeText for job without lineItems returns whole remarks string`() {
        val oldRemarks = "Old style free text remarks without items | some pipe notation"
        val parsed = RemarksBuilder.parseFreeText(oldRemarks, hasLineItems = false)
        assertEquals(oldRemarks, parsed)
    }

    @Test
    fun `round trip with items and free text`() {
        val items = listOf(
            LineItem(
                catalogId = "body_change",
                name = "Body change",
                variant = "Full body",
                kind = LineItemKind.SPARE,
                unitPrice = 6000
            )
        )
        val freeText = "Handle with care"
        val remarks = RemarksBuilder.buildRemarks(items, freeText)
        val recovered = RemarksBuilder.parseFreeText(remarks, hasLineItems = true)
        assertEquals(freeText, recovered)
    }

    @Test
    fun `round trip with items and empty free text`() {
        val items = listOf(
            LineItem(
                catalogId = "touchpad_change",
                name = "Touchpad change",
                kind = LineItemKind.SPARE,
                unitPrice = 1200
            )
        )
        val freeText = ""
        val remarks = RemarksBuilder.buildRemarks(items, freeText)
        val recovered = RemarksBuilder.parseFreeText(remarks, hasLineItems = true)
        assertEquals("", recovered)
    }
}
