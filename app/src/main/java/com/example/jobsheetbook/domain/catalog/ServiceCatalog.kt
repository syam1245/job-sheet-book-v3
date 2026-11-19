package com.example.jobsheetbook.domain.catalog

import androidx.annotation.Keep
import com.example.jobsheetbook.domain.models.LineItemKind

@Keep
enum class PriceType {
    FIXED, FROM, ASK
}

@Keep
data class CatalogVariant(
    val name: String,
    val price: Int? = null
)

@Keep
data class CatalogItem(
    val id: String,
    val name: String,
    val category: String,
    val kind: LineItemKind,
    val priceType: PriceType,
    val defaultPrice: Int? = null,
    val variants: List<CatalogVariant> = emptyList(),
    val allowQuantity: Boolean = false,
    val expectedPartCategories: Set<String> = emptySet(),
    val suggestsChipLevel: Boolean = false
)

object ServiceCatalog {

    val LAPTOP_AND_DESKTOP_COMMON: List<CatalogItem> = listOf(
        CatalogItem(
            id = "display_change",
            name = "Display change",
            category = "Display",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 5000,
            expectedPartCategories = setOf("Display")
        ),
        CatalogItem(
            id = "display_cable_change",
            name = "Display cable change",
            category = "Display",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 1500,
            expectedPartCategories = setOf("Display")
        ),
        CatalogItem(
            id = "battery_change",
            name = "Battery change",
            category = "Power",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 3500,
            expectedPartCategories = setOf("Battery")
        ),
        CatalogItem(
            id = "not_powering_on_chip_level",
            name = "Not powering ON (Chip-level)",
            category = "Power",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.FIXED,
            defaultPrice = 2500,
            suggestsChipLevel = true,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "keyboard_change",
            name = "Keyboard change",
            category = "Input",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 2000,
            expectedPartCategories = setOf("Keyboard", "Motherboard")
        ),
        CatalogItem(
            id = "speaker_change",
            name = "Speaker change",
            category = "Audio",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 2000,
            expectedPartCategories = setOf("Speaker")
        ),
        CatalogItem(
            id = "body_change",
            name = "Body change",
            category = "Body",
            kind = LineItemKind.SPARE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            variants = listOf(
                CatalogVariant("Half body", 3000),
                CatalogVariant("Full body", 6000),
                CatalogVariant("Body with hinges", 6000)
            ),
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "ssd_install",
            name = "SSD install",
            category = "Storage",
            kind = LineItemKind.SPARE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            variants = listOf(
                CatalogVariant("128GB", 3500),
                CatalogVariant("256GB", 5500),
                CatalogVariant("512GB", null),
                CatalogVariant("1TB", null),
                CatalogVariant("Other size", null)
            ),
            expectedPartCategories = setOf("Storage")
        ),
        CatalogItem(
            id = "hdd_replace",
            name = "HDD replace",
            category = "Storage",
            kind = LineItemKind.SPARE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = setOf("Storage")
        ),
        CatalogItem(
            id = "ram_upgrade",
            name = "RAM upgrade",
            category = "Memory",
            kind = LineItemKind.UPGRADE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = setOf("RAM")
        ),
        CatalogItem(
            id = "os_install",
            name = "OS install",
            category = "Software",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.FIXED,
            defaultPrice = 600,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "virus_or_software_fix",
            name = "Virus or software fix",
            category = "Software",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "dust_cleaning_and_thermal_paste",
            name = "Dust cleaning and thermal paste",
            category = "Maintenance",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        )
    )

    val LAPTOP_SPECIFIC: List<CatalogItem> = listOf(
        CatalogItem(
            id = "hinge_or_bezel_repair",
            name = "Hinge or bezel repair",
            category = "Display",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "charger_or_adapter",
            name = "Charger or adapter",
            category = "Power",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 1800,
            expectedPartCategories = setOf("Charging")
        ),
        CatalogItem(
            id = "charging_port_repair",
            name = "Charging port repair",
            category = "Power",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = setOf("Charging")
        ),
        CatalogItem(
            id = "touchpad_change",
            name = "Touchpad change",
            category = "Input",
            kind = LineItemKind.SPARE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = setOf("Touchpad")
        )
    )

    val DESKTOP_SPECIFIC: List<CatalogItem> = listOf(
        CatalogItem(
            id = "motherboard_replace",
            name = "Motherboard replace",
            category = "Board",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 5000,
            expectedPartCategories = setOf("Motherboard")
        ),
        CatalogItem(
            id = "cabinet_change",
            name = "Cabinet change",
            category = "Body",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FROM,
            defaultPrice = 2000,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "smps_replace",
            name = "SMPS replace",
            category = "Power",
            kind = LineItemKind.SPARE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "graphics_card_upgrade",
            name = "Graphics card upgrade",
            category = "Upgrade",
            kind = LineItemKind.UPGRADE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "processor_upgrade",
            name = "Processor upgrade",
            category = "Upgrade",
            kind = LineItemKind.UPGRADE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        )
    )

    val UPS_ITEMS: List<CatalogItem> = listOf(
        CatalogItem(
            id = "ups_battery_change",
            name = "Battery change",
            category = "Power",
            kind = LineItemKind.SPARE,
            priceType = PriceType.FIXED,
            defaultPrice = 1200,
            allowQuantity = true,
            expectedPartCategories = setOf("Battery")
        ),
        CatalogItem(
            id = "ups_not_charging",
            name = "Not charging",
            category = "Power",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "ups_not_turning_on",
            name = "Not turning ON",
            category = "Power",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "ups_overload_or_beeping",
            name = "Overload or beeping",
            category = "Power",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        ),
        CatalogItem(
            id = "ups_pcb_repair",
            name = "PCB repair",
            category = "Board",
            kind = LineItemKind.SERVICE,
            priceType = PriceType.ASK,
            defaultPrice = null,
            expectedPartCategories = emptySet()
        )
    )

    fun getAllCatalogItems(): List<CatalogItem> {
        return LAPTOP_AND_DESKTOP_COMMON + LAPTOP_SPECIFIC + DESKTOP_SPECIFIC + UPS_ITEMS
    }

    fun getCatalogFor(itemType: String): List<CatalogItem> {
        return when (itemType.lowercase()) {
            "laptop" -> {
                val display = LAPTOP_AND_DESKTOP_COMMON.filter { it.category == "Display" } +
                    LAPTOP_SPECIFIC.filter { it.category == "Display" }
                val power = LAPTOP_AND_DESKTOP_COMMON.filter { it.category == "Power" } +
                    LAPTOP_SPECIFIC.filter { it.category == "Power" }
                val input = LAPTOP_AND_DESKTOP_COMMON.filter { it.category == "Input" } +
                    LAPTOP_SPECIFIC.filter { it.category == "Input" }
                val other = LAPTOP_AND_DESKTOP_COMMON.filter { it.category !in listOf("Display", "Power", "Input") }
                display + power + input + other
            }
            "desktop" -> {
                val commonWithoutLaptopOnly = LAPTOP_AND_DESKTOP_COMMON
                val desktopExtra = DESKTOP_SPECIFIC
                commonWithoutLaptopOnly + desktopExtra
            }
            "ups" -> {
                UPS_ITEMS
            }
            else -> emptyList()
        }
    }

    fun getCategoriesAndItemsFor(itemType: String): Map<String, List<CatalogItem>> {
        val items = getCatalogFor(itemType)
        return items.groupBy { it.category }
    }
}
