package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RateBookDuplicateDetectorTest {

    private val existingRates = listOf(
        ComponentRateEntity(
            id = "r1",
            name = "charger",
            brand = "Dell",
            specOrVariant = "",
            accountsCost = 1500
        ),
        ComponentRateEntity(
            id = "r2",
            name = "Laptop charger",
            brand = "HP",
            specOrVariant = "65W C-type",
            accountsCost = 1800
        )
    )

    @Test
    fun `blocks all word-order, synonym, and typo charger duplicates for Dell`() {
        val variants = listOf(
            "charger laptop",
            "laptop charger",
            "Adaptor",
            "laptop Adaptop",
            "chargering adaptor"
        )
        variants.forEach { variant ->
            val match = RateBookDuplicateDetector.findDuplicate(
                existingRates = existingRates,
                name = variant,
                brand = "Dell",
                specOrVariant = ""
            )
            assertNotNull("Expected duplicate for '$variant'", match)
            assertEquals("Expected EXACT_DUPLICATE for '$variant'", DuplicateMatchKind.EXACT_DUPLICATE, match?.kind)
            assertEquals("r1", match?.existing?.id)
        }
    }

    @Test
    fun `blocks brand and spec mixed into name with unit spacing variations`() {
        val match = RateBookDuplicateDetector.findDuplicate(
            existingRates = existingRates,
            name = "HP 65 W Type-C Adaptor",
            brand = "",
            specOrVariant = ""
        )
        assertNotNull(match)
        assertEquals(DuplicateMatchKind.EXACT_DUPLICATE, match?.kind)
        assertEquals("r2", match?.existing?.id)
    }

    @Test
    fun `allows different spec variant for same brand and component`() {
        val match = RateBookDuplicateDetector.findDuplicate(
            existingRates = existingRates,
            name = "Laptop charger",
            brand = "HP",
            specOrVariant = "65W Normal"
        )
        assertNull(match)
    }

    @Test
    fun `warns on possible duplicate when spec is omitted`() {
        val match = RateBookDuplicateDetector.findDuplicate(
            existingRates = existingRates,
            name = "Laptop adaptor",
            brand = "HP",
            specOrVariant = ""
        )
        assertNotNull(match)
        assertEquals(DuplicateMatchKind.POSSIBLE_DUPLICATE, match?.kind)
        assertEquals("r2", match?.existing?.id)
    }

    @Test
    fun `excludes item being edited from duplicate check`() {
        val match = RateBookDuplicateDetector.findDuplicate(
            existingRates = existingRates,
            name = "charger",
            brand = "Dell",
            specOrVariant = "",
            excludeId = "r1"
        )
        assertNull(match)
    }
}
