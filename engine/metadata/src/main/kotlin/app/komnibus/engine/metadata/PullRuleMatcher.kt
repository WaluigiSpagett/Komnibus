package app.komnibus.engine.metadata

import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.PullReleaseItem
import app.komnibus.core.model.PullRule
import app.komnibus.core.model.PullRuleKind

/**
 * Evaluates weekly comic/manga releases against user-defined [PullRule]s
 * (Series, Character, Creator, Publisher).
 */
object PullRuleMatcher {

    fun matchRelease(
        release: WeeklyReleaseDto,
        rules: List<PullRule>,
    ): PullRule? {
        for (rule in rules) {
            val target = rule.targetKey.trim().lowercase()
            if (target.isEmpty()) continue
            val matched = when (rule.kind) {
                PullRuleKind.SERIES -> {
                    release.seriesTitle.lowercase().contains(target) ||
                        release.aliases.any { it.lowercase().contains(target) }
                }
                PullRuleKind.CHARACTER -> {
                    release.characters.any { it.lowercase().contains(target) }
                }
                PullRuleKind.CREATOR -> {
                    release.creators.any { it.lowercase().contains(target) }
                }
                PullRuleKind.PUBLISHER -> {
                    release.publisher?.lowercase()?.contains(target) == true
                }
            }
            if (matched) return rule
        }
        return null
    }

    fun findMatchingRule(
        ref: CanonicalIssueRef,
        rules: List<PullRule>,
    ): PullRule? {
        for (rule in rules) {
            val target = rule.targetKey.trim().lowercase()
            if (target.isEmpty()) continue
            val matched = when (rule.kind) {
                PullRuleKind.SERIES -> {
                    ref.seriesTitle.lowercase().contains(target) ||
                        ref.aliases.any { it.lowercase().contains(target) }
                }
                PullRuleKind.PUBLISHER -> {
                    ref.publisher?.lowercase()?.contains(target) == true
                }
                PullRuleKind.CHARACTER, PullRuleKind.CREATOR -> false
            }
            if (matched) return rule
        }
        return null
    }

    fun toPullReleaseItem(
        release: WeeklyReleaseDto,
        rules: List<PullRule>,
    ): PullReleaseItem {
        val matchedRule = matchRelease(release, rules)
        return PullReleaseItem(
            id = release.id,
            canonical = CanonicalIssueRef(
                seriesTitle = release.seriesTitle,
                startYear = release.startYear,
                publisher = release.publisher,
                issueNumber = release.issueNumber,
                aliases = release.aliases,
                canonicalId = release.id,
            ),
            title = release.title,
            coverUrl = release.coverUrl,
            releaseDateIso = release.releaseDateIso,
            matchedRuleId = matchedRule?.id,
        )
    }
}
