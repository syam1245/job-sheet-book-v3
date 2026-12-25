package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import com.example.jobsheetbook.domain.models.LineItem
import com.example.jobsheetbook.domain.models.LineItemKind

/**
 * Pure formatting and multi-token search helpers for [ComponentRateEntity].
 */
object RateBookSearch {

    const val RATE_CATALOG_PREFIX = "rate:"

    fun isRateBookLineItem(catalogId: String?): Boolean =
        catalogId?.startsWith(RATE_CATALOG_PREFIX) == true

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun extractRateId(catalogId: String?): String? =
        catalogId?.takeIf { it.startsWith(RATE_CATALOG_PREFIX) }
            ?.removePrefix(RATE_CATALOG_PREFIX)
            ?.takeIf { it.isNotBlank() }

    fun toLineItem(rate: ComponentRateEntity): LineItem {
        return LineItem(
            catalogId = "$RATE_CATALOG_PREFIX${rate.id}",
            name = formatLineItemName(rate),
            variant = rate.specOrVariant.trim().takeIf { it.isNotBlank() },
            kind = LineItemKind.SPARE,
            quantity = 1,
            unitPrice = rate.customerPrice ?: 0,
            accountsCostSnapshot = rate.accountsCost
        )
    }

    fun formatTitle(rate: ComponentRateEntity): String {
        return formatTitle(rate.name, rate.brand, rate.specOrVariant)
    }

    fun formatTitle(name: String, brand: String, specOrVariant: String): String {
        val parts = buildList {
            if (name.isNotBlank()) add(name.trim())
            if (specOrVariant.isNotBlank()) add("(${specOrVariant.trim()})")
            if (brand.isNotBlank()) add(brand.trim())
        }
        return parts.joinToString(" ")
    }

    fun formatLineItemName(rate: ComponentRateEntity): String {
        val parts = buildList {
            if (nameHasBrand(rate.name, rate.brand) || rate.brand.isBlank()) {
                add(rate.name.trim())
            } else {
                add("${rate.brand.trim()} ${rate.name.trim()}")
            }
        }
        return parts.joinToString(" ").trim()
    }

    private fun nameHasBrand(name: String, brand: String): Boolean {
        val cleanBrand = brand.trim()
        if (cleanBrand.isBlank()) return false
        return Regex("\\b${Regex.escape(cleanBrand)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(name)
    }

    fun matchesQuery(rate: ComponentRateEntity, query: String): Boolean {
        val tokens = query.trim()
            .split(WHITESPACE_REGEX)
            .filter { it.isNotBlank() }
            .map { it.lowercase(java.util.Locale.ROOT) }
        if (tokens.isEmpty()) return true

        val searchable = buildString {
            append(rate.name).append(' ')
            append(rate.brand).append(' ')
            append(rate.specOrVariant).append(' ')
            append(rate.category).append(' ')
            append(rate.supplier).append(' ')
            append(rate.notes)
        }.lowercase(java.util.Locale.ROOT)

        return tokens.all { token -> searchable.contains(token) }
    }

    fun filterRates(
        rates: List<ComponentRateEntity>,
        query: String,
        selectedCategory: String? = null
    ): List<ComponentRateEntity> {
        return rates.filter { rate ->
            val categoryOk = selectedCategory.isNullOrBlank() ||
                rate.category.equals(selectedCategory, ignoreCase = true)
            categoryOk && matchesQuery(rate, query)
        }
    }

    fun distinctCategories(rates: List<ComponentRateEntity>): List<String> {
        return rates.asSequence()
            .map { it.category.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            .sortedBy { it.lowercase(java.util.Locale.ROOT) }
            .toList()
    }

    fun prioritizeForMake(
        rates: List<ComponentRateEntity>,
        make: String
    ): List<ComponentRateEntity> {
        val cleanMake = make.trim()
        if (cleanMake.isBlank()) return rates
        val (matching, others) = rates.partition { rate ->
            rate.brand.equals(cleanMake, ignoreCase = true) ||
                rate.name.contains(cleanMake, ignoreCase = true)
        }
        return matching + others
    }

    private val STOP_WORDS = setOf(
        "change", "changed", "changing", "replace", "replaced", "replacing", "replacement",
        "repair", "repaired", "repairing", "service", "servicing", "issue", "issues",
        "problem", "problems", "broken", "damage", "damaged", "fault", "faulty",
        "working", "work", "works", "need", "needs", "needed", "want", "check", "checking",
        "fix", "fixed", "fixing", "new", "old", "original", "compatible", "for", "and",
        "with", "the", "not", "please", "customer", "said", "says", "device", "system",
        "unit", "only", "also", "very", "bad", "dead", "slow", "high", "low", "all"
    )

    private val DEVICE_TYPE_WORDS = setOf(
        "laptop", "desktop", "printer", "tablet", "server", "ups", "computer", "notebook", "pc"
    )

    private val UNIVERSAL_BRAND_LABELS = setOf(
        "generic", "universal", "compatible", "oem", "any", "all"
    )

    private val COMPONENT_ONLY_BRANDS = setOf(
        "wd", "western digital", "kingston", "crucial", "sandisk", "seagate", "corsair",
        "transcend", "adata", "micron", "hynix", "sk hynix", "intel", "amd", "nvidia",
        "realtek", "broadcom", "logitech", "deepcool", "arctic", "noctua", "tp-link", "d-link",
        "lexar", "kioxia", "patriot", "teamgroup", "gskill", "evga"
    )

    private val KNOWN_DEVICE_BRANDS = setOf(
        "hp", "dell", "lenovo", "asus", "acer", "apple", "msi", "microsoft",
        "samsung", "toshiba", "sony", "vaio", "fujitsu", "compaq", "gateway",
        "lg", "huawei", "honor", "xiaomi", "redmi", "realme", "oneplus", "oppo", "vivo",
        "motorola", "nokia", "google", "poco", "nothing", "alienware", "razer", "gigabyte",
        "canon", "epson", "brother", "ricoh", "xerox", "kyocera", "pantum", "tvs",
        "ibm", "cisco", "hpe", "apc", "microtek", "luminous", "v-guard", "vguard",
        "zebronics", "iball", "ibell", "foxin", "fingers"
    )

    private fun tokenizeWords(text: String): List<String> =
        text.lowercase(java.util.Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }

    private fun tokensMatch(queryToken: String, candidateToken: String): Boolean {
        if (queryToken == candidateToken) return true
        if (candidateToken == "${queryToken}s" || queryToken == "${candidateToken}s") return true
        if (candidateToken == "${queryToken}es" || queryToken == "${candidateToken}es") return true
        if (queryToken.endsWith("y") && queryToken.length >= 4 &&
            candidateToken == "${queryToken.dropLast(1)}ies"
        ) return true
        if (candidateToken.endsWith("y") && candidateToken.length >= 4 &&
            queryToken == "${candidateToken.dropLast(1)}ies"
        ) return true
        return false
    }

    private fun normalizeTargetBrand(make: String, model: String, remarks: String): String {
        val cleanMake = make.trim()
        if (cleanMake.isNotBlank() &&
            !cleanMake.equals("Others", ignoreCase = true) &&
            !cleanMake.equals("Other", ignoreCase = true) &&
            !cleanMake.startsWith("Assembled", ignoreCase = true)
        ) {
            return cleanMake
        }
        val combinedTokens = tokenizeWords("$model $remarks")
        return combinedTokens.firstOrNull { it in KNOWN_DEVICE_BRANDS } ?: ""
    }

    private enum class BrandMatch {
        EXACT, GENERIC, MISMATCH
    }

    private fun evaluateBrandCompatibility(rate: ComponentRateEntity, targetBrand: String): BrandMatch {
        if (targetBrand.isBlank()) return BrandMatch.GENERIC

        val targetTokens = tokenizeWords(targetBrand)
        val primaryTarget = targetTokens.firstOrNull() ?: return BrandMatch.GENERIC
        val rateBrandClean = rate.brand.trim()
        val rateBrandTokens = tokenizeWords(rateBrandClean)
        val nameSpecTokens = tokenizeWords("${rate.name} ${rate.specOrVariant}")

        val matchesTargetInBrand = rateBrandClean.equals(targetBrand, ignoreCase = true) ||
            (rateBrandTokens.isNotEmpty() && targetTokens.any { it in rateBrandTokens })
        val matchesTargetInNameOrSpec = targetTokens.any { it in nameSpecTokens }

        if (matchesTargetInBrand || matchesTargetInNameOrSpec) {
            return BrandMatch.EXACT
        }

        if (rateBrandClean.isNotBlank()) {
            val lowerBrand = rateBrandClean.lowercase(java.util.Locale.ROOT)
            if (lowerBrand in UNIVERSAL_BRAND_LABELS || lowerBrand in COMPONENT_ONLY_BRANDS) {
                val otherDeviceBrandInText = nameSpecTokens.any { token ->
                    token in KNOWN_DEVICE_BRANDS && token != primaryTarget && token !in targetTokens
                }
                return if (otherDeviceBrandInText) BrandMatch.MISMATCH else BrandMatch.GENERIC
            }
            return BrandMatch.MISMATCH
        }

        val otherDeviceBrandInText = nameSpecTokens.any { token ->
            token in KNOWN_DEVICE_BRANDS && token != primaryTarget && token !in targetTokens
        }
        return if (otherDeviceBrandInText) BrandMatch.MISMATCH else BrandMatch.GENERIC
    }

    private fun isItemTypeCompatible(rate: ComponentRateEntity, itemType: String): Boolean {
        val cleanType = itemType.trim().lowercase(java.util.Locale.ROOT)
        if (cleanType.isBlank() || cleanType == "others" || cleanType == "other") return true

        val rateTypeTokens = tokenizeWords("${rate.name} ${rate.category}")
            .filter { it in DEVICE_TYPE_WORDS }
        if (rateTypeTokens.isEmpty()) return true

        return cleanType in rateTypeTokens
    }

    /**
     * Finds Rate Book entries matching meaningful keywords typed in free-text remarks,
     * filtering out conflicting device brands and device types, and ranking exact brand
     * and model matches first.
     */
    fun matchFromRemarks(
        rates: List<ComponentRateEntity>,
        remarks: String,
        make: String = "",
        model: String = "",
        itemType: String = ""
    ): List<ComponentRateEntity> {
        if (rates.isEmpty()) return emptyList()

        val targetBrand = normalizeTargetBrand(make, model, remarks)
        val targetBrandTokens = tokenizeWords(targetBrand).toSet()

        val remarkTokens = tokenizeWords(remarks)
            .filter { it.length >= 3 }
            .filterNot { it in STOP_WORDS || it in DEVICE_TYPE_WORDS || it in targetBrandTokens }
            .distinct()
        if (remarkTokens.isEmpty()) return emptyList()

        val modelTokens = tokenizeWords(model)
            .filter { it.length >= 2 }
            .filterNot { it in STOP_WORDS || it in targetBrandTokens }
            .distinct()

        data class ScoredRate(
            val rate: ComponentRateEntity,
            val brandScore: Int,
            val remarkMatches: Int,
            val modelMatches: Int
        )

        return rates.mapNotNull { rate ->
            if (!isItemTypeCompatible(rate, itemType)) return@mapNotNull null

            val brandMatch = evaluateBrandCompatibility(rate, targetBrand)
            if (brandMatch == BrandMatch.MISMATCH) return@mapNotNull null

            val componentTokens = tokenizeWords("${rate.name} ${rate.specOrVariant} ${rate.category}").distinct()
            val remarkMatchCount = remarkTokens.count { qToken ->
                componentTokens.any { cToken -> tokensMatch(qToken, cToken) }
            }
            if (remarkMatchCount == 0) return@mapNotNull null

            val modelTokensInRate = tokenizeWords("${rate.name} ${rate.specOrVariant} ${rate.notes}").distinct()
            val modelMatchCount = modelTokens.count { mToken ->
                modelTokensInRate.any { cToken -> tokensMatch(mToken, cToken) }
            }

            ScoredRate(
                rate = rate,
                brandScore = if (brandMatch == BrandMatch.EXACT) 1 else 0,
                remarkMatches = remarkMatchCount,
                modelMatches = modelMatchCount
            )
        }
            .sortedWith(
                compareByDescending<ScoredRate> { it.brandScore }
                    .thenByDescending { it.remarkMatches }
                    .thenByDescending { it.modelMatches }
            )
            .map { it.rate }
    }
}
