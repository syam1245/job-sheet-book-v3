package com.example.jobsheetbook.domain.catalog

import com.example.jobsheetbook.data.local.entities.ComponentRateEntity
import kotlin.math.min

enum class DuplicateMatchKind {
    /** Same canonical component, brand, and spec (including typos/synonyms/word-order). Block saving. */
    EXACT_DUPLICATE,
    /** Same canonical component and brand, but one is missing spec or has a partial overlap. Warn user. */
    POSSIBLE_DUPLICATE
}

data class DuplicateMatch(
    val existing: ComponentRateEntity,
    val kind: DuplicateMatchKind,
    val reason: String
)

/**
 * Detects duplicate or near-duplicate Rate Book entries across word-order changes,
 * repair-shop synonyms (charger/adapter/adaptor), field mixing (brand/spec inside name),
 * unit formatting (65 W / 65W, C-type / Type-C), and common typos (adaptop, chargering).
 */
object RateBookDuplicateDetector {

    private val NOISE_WORDS = setOf(
        "laptop", "desktop", "pc", "computer", "notebook", "for", "and", "with",
        "the", "new", "unit", "item", "part", "spare", "change", "replacement"
    )

    private val SYNONYMS: Map<String, String> = mapOf(
        "charger" to "charger",
        "chargers" to "charger",
        "charging" to "charger",
        "chargering" to "charger",
        "adapter" to "charger",
        "adapters" to "charger",
        "adaptor" to "charger",
        "adaptors" to "charger",
        "adaptop" to "charger",
        "psu" to "charger",
        "display" to "display",
        "displays" to "display",
        "screen" to "display",
        "screens" to "display",
        "lcd" to "lcd",
        "led" to "led",
        "panel" to "display",
        "battery" to "battery",
        "batteries" to "battery",
        "batt" to "battery",
        "battry" to "battery",
        "keyboard" to "keyboard",
        "keyboards" to "keyboard",
        "keybord" to "keyboard",
        "kb" to "keyboard",
        "keypad" to "keyboard",
        "speaker" to "speaker",
        "speakers" to "speaker",
        "hinge" to "hinge",
        "hinges" to "hinge",
        "fan" to "fan",
        "fans" to "fan",
        "cooler" to "fan",
        "ssd" to "ssd",
        "nvme" to "nvme",
        "hdd" to "hdd",
        "ram" to "ram",
        "memory" to "ram",
        "touchpad" to "touchpad",
        "motherboard" to "motherboard",
        "mobo" to "motherboard",
        "cable" to "cable",
        "cables" to "cable",
        "body" to "body",
        "casing" to "body",
        "chassis" to "body",
        "toner" to "toner",
        "cartridge" to "cartridge",
        "drum" to "drum",
        "thermalpaste" to "thermalpaste"
    )

    private val FUZZY_DICTIONARY: List<String> = SYNONYMS.keys.toList()

    private val TYPE_C_REGEX = Regex("\\b(c[-\\s]*type|type[-\\s]*c)\\b")
    private val HDD_REGEX = Regex("\\bhard\\s*(disk|drive)\\b")
    private val CHARGER_REGEX = Regex("\\b(power\\s*supply|ac\\s*adapt[eo]r)\\b")
    private val TOUCHPAD_REGEX = Regex("\\b(touch|track)\\s*pad\\b")
    private val MOBO_REGEX = Regex("\\b(mother|main|logic)\\s*board\\b")
    private val THERMAL_REGEX = Regex("\\bthermal\\s*paste\\b")
    private val UNIT_REGEX = Regex("\\b(\\d+(?:\\.\\d+)?)\\s*(w|watt|watts|gb|tb|mb|mah|v|volt|a|amp|hz)\\b")

    private fun preNormalize(raw: String): String {
        var s = raw.lowercase(java.util.Locale.ROOT).trim()
        s = s.replace(TYPE_C_REGEX, " typec ")
        s = s.replace(HDD_REGEX, " hdd ")
        s = s.replace(CHARGER_REGEX, " charger ")
        s = s.replace(TOUCHPAD_REGEX, " touchpad ")
        s = s.replace(MOBO_REGEX, " motherboard ")
        s = s.replace(THERMAL_REGEX, " thermalpaste ")
        s = s.replace(UNIT_REGEX) { m ->
            val num = m.groupValues[1]
            val unit = when (m.groupValues[2]) {
                "watt", "watts" -> "w"
                "volt" -> "v"
                "amp" -> "a"
                else -> m.groupValues[2]
            }
            " $num$unit "
        }
        return s
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun canonicalizeToken(token: String): String {
        SYNONYMS[token]?.let { return it }

        // Stem common noisy suffixes like "chargering" -> "charger"
        if (token.startsWith("charg") && token.length >= 6) return "charger"
        if (token.startsWith("adapt") && token.length >= 5) return "charger"

        if (token.length >= 5) {
            val maxDist = if (token.length >= 7) 2 else 1
            var bestKey: String? = null
            var bestDist = maxDist + 1
            for (dictWord in FUZZY_DICTIONARY) {
                if (kotlin.math.abs(dictWord.length - token.length) > maxDist) continue
                val d = levenshtein(token, dictWord)
                if (d < bestDist) {
                    bestDist = d
                    bestKey = dictWord
                }
            }
            if (bestKey != null) {
                return SYNONYMS[bestKey] ?: bestKey
            }
        }

        // Singularize simple plurals for non-dictionary words
        if (token.length >= 4 && token.endsWith("s") && !token.endsWith("ss")) {
            return token.dropLast(1)
        }
        return token
    }

    private fun extractCanonicalTokens(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        return preNormalize(text)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() && it !in NOISE_WORDS }
            .map { canonicalizeToken(it) }
            .toSet()
    }

    /**
     * Checks whether a candidate Rate Book entry duplicates or closely matches any existing active rate.
     */
    fun findDuplicate(
        existingRates: List<ComponentRateEntity>,
        name: String,
        brand: String,
        specOrVariant: String,
        excludeId: String? = null
    ): DuplicateMatch? {
        val candidateAllTokens = extractCanonicalTokens("$name $brand $specOrVariant")
        if (candidateAllTokens.isEmpty()) return null

        val candidateBrandTokens = extractCanonicalTokens(brand)
        val candidateSpecTokens = extractCanonicalTokens(specOrVariant)

        var bestPossible: DuplicateMatch? = null

        for (rate in existingRates) {
            if (rate.isDeleted) continue
            if (excludeId != null && rate.id == excludeId) continue

            val rateAllTokens = extractCanonicalTokens("${rate.name} ${rate.brand} ${rate.specOrVariant}")
            if (rateAllTokens.isEmpty()) continue

            // Exact canonical token-set match (catches word order, synonyms, typos, and brand/spec field mixing)
            if (candidateAllTokens == rateAllTokens) {
                return DuplicateMatch(
                    existing = rate,
                    kind = DuplicateMatchKind.EXACT_DUPLICATE,
                    reason = "Matches existing item \"${RateBookSearch.formatTitle(rate)}\""
                )
            }

            // Check if one is a subset of the other when brand matches and one side omitted spec
            val rateBrandTokens = extractCanonicalTokens(rate.brand)
            val brandsCompatible = candidateBrandTokens == rateBrandTokens ||
                (candidateBrandTokens.isEmpty() && rateBrandTokens.all { it in candidateAllTokens }) ||
                (rateBrandTokens.isEmpty() && candidateBrandTokens.all { it in rateAllTokens })

            if (!brandsCompatible) continue

            val rateSpecTokens = extractCanonicalTokens(rate.specOrVariant)
            val oneSpecEmpty = candidateSpecTokens.isEmpty() || rateSpecTokens.isEmpty()

            if (oneSpecEmpty) {
                val intersection = candidateAllTokens.intersect(rateAllTokens)
                val smallerSize = min(candidateAllTokens.size, rateAllTokens.size)
                if (smallerSize > 0 && intersection.size == smallerSize && bestPossible == null) {
                    bestPossible = DuplicateMatch(
                        existing = rate,
                        kind = DuplicateMatchKind.POSSIBLE_DUPLICATE,
                        reason = "Similar item exists: \"${RateBookSearch.formatTitle(rate)}\""
                    )
                }
            }
        }

        return bestPossible
    }
}
