package app.komnibus.engine.resolver

import app.komnibus.core.model.CanonicalIssueRef

/**
 * Pure-Kotlin fuzzy matcher for Western comic, manga, and webtoon titles + issue numbers.
 * Handles parenthesized years ("House of X (2019)"), volume suffixes ("Vol. 1"),
 * leading articles ("The "), zero-padded numbers ("#001"), and decimals ("1.5").
 */
object TitleAndIssueMatcher {

    private val trailingYearRegex = Regex("\\s*\\((?:19|20)\\d{2}\\)\\s*$")
    private val volumeSuffixRegex = Regex("\\s*(?:vol(?:ume)?\\.?\\s*\\d+)\\s*$", RegexOption.IGNORE_CASE)
    private val nonAlnumRegex = Regex("[^a-z0-9]+")
    private val issueNumberExtractRegex = Regex(
        "(?:#|issue\\s*|ch(?:apter)?\\.?\\s*|ep(?:isode)?\\.?\\s*)?(\\d+(?:\\.\\d+)?)",
        RegexOption.IGNORE_CASE,
    )

    fun normalizeTitle(raw: String): String {
        var cleaned = raw.trim().lowercase()
        cleaned = trailingYearRegex.replace(cleaned, "")
        cleaned = volumeSuffixRegex.replace(cleaned, "")
        cleaned = cleaned.removePrefix("the ").removePrefix("a ").removePrefix("an ")
        cleaned = nonAlnumRegex.replace(cleaned, " ").trim()
        return cleaned
    }

    fun titleSimilarity(candidateTitle: String, ref: CanonicalIssueRef): Float {
        val candidateNorm = normalizeTitle(candidateTitle)
        if (candidateNorm.isEmpty()) return 0f

        val targets = (listOf(ref.seriesTitle) + ref.aliases)
            .map(::normalizeTitle)
            .filter { it.isNotEmpty() }

        var best = 0f
        for (target in targets) {
            val score = when {
                candidateNorm == target -> 1.0f
                candidateNorm.startsWith("$target ") || target.startsWith("$candidateNorm ") -> 0.88f
                else -> tokenJaccard(candidateNorm, target)
            }
            if (score > best) best = score
        }

        // Small boost when candidate explicitly mentions the matching start year
        if (ref.startYear != null && candidateTitle.contains(ref.startYear.toString()) && best >= 0.7f) {
            best = (best + 0.08f).coerceAtMost(1.0f)
        }
        return best
    }

    fun parseNumericIssue(raw: String): Float? {
        val trimmed = raw.trim()
        trimmed.toFloatOrNull()?.let { return it }
        val hashMatch = Regex("#(\\d+(?:\\.\\d+)?)").find(trimmed)
        if (hashMatch != null) return hashMatch.groupValues[1].toFloatOrNull()
        val labeledMatch = Regex(
            "(?:issue|ch(?:apter)?\\.?|ep(?:isode)?\\.?)\\s*(\\d+(?:\\.\\d+)?)",
            RegexOption.IGNORE_CASE,
        ).find(trimmed)
        if (labeledMatch != null) return labeledMatch.groupValues[1].toFloatOrNull()
        val matches = issueNumberExtractRegex.findAll(trimmed)
            .mapNotNull { it.groupValues.getOrNull(1)?.toFloatOrNull() }
            .filter { num ->
                // Avoid misreading standalone 4-digit years in titles like "2024 Annual" or "Blade Runner 2049"
                val isYear = num % 1f == 0f && num in 1900f..2099f
                !isYear
            }
            .toList()
        return matches.lastOrNull()
    }

    fun issueMatches(
        candidateTitle: String,
        candidateNumber: Float?,
        expectedIssueNumber: String,
    ): Boolean {
        val expectedTrimmed = expectedIssueNumber.trim()
        if (expectedTrimmed.isEmpty()) return false
        val expectedNum = parseNumericIssue(expectedTrimmed)
        if (expectedNum != null) {
            if (candidateNumber != null && kotlin.math.abs(candidateNumber - expectedNum) < 0.001f) {
                return true
            }
            val parsedFromTitle = parseNumericIssue(candidateTitle)
            if (parsedFromTitle != null && kotlin.math.abs(parsedFromTitle - expectedNum) < 0.001f) {
                return true
            }
            // Do not fall through to substring matching for numeric issues (e.g. "1" must NOT match "#10" or "#11")
            if (candidateNumber != null || parsedFromTitle != null) {
                return false
            }
        }
        val boundaryRegex = Regex(
            "(?<![a-z0-9])${Regex.escape(expectedTrimmed.lowercase())}(?![a-z0-9])",
        )
        return boundaryRegex.containsMatchIn(candidateTitle.lowercase())
    }

    private fun tokenJaccard(a: String, b: String): Float {
        val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val intersection = tokensA.intersect(tokensB).size.toFloat()
        val union = tokensA.union(tokensB).size.toFloat()
        return intersection / union
    }
}
