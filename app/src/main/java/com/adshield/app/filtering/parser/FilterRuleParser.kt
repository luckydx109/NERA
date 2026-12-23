package com.adshield.app.filtering.parser

import com.adshield.app.filtering.rules.DomainNormalizer
import com.adshield.app.filtering.rules.FilterParseStats
import com.adshield.app.filtering.rules.ParsedRule
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import java.io.BufferedReader
import java.io.Reader

/**
 * Deterministic parser for hosts files, plain domain lists, wildcard rules,
 * and Adblock-style DNS rules (||example.com^, @@||example.com^).
 *
 * Unknown or unsupported syntax (such as cosmetic rules ## or path/script rules)
 * is explicitly counted and sampled instead of being silently treated as valid.
 */
object FilterRuleParser {

    private const val MAX_SAMPLE_UNSUPPORTED = 5

    private val TRACKER_HINTS = arrayOf(
        "analytics", "telemetry", "tracker", "tracking", "track.", "metrics", "beacon",
        "pixel", "sentry", "crashlytics", "adjust.", "appsflyer", "branch.io",
        "mixpanel", "segment.", "amplitude", "matomo", "hotjar", "stats.",
        "log.", "logs.", "events.", "collect", "scorecardresearch", "quantserve",
        "newrelic", "bugsnag", "datadog"
    )

    private val BLOCK_HOSTS_PREFIXES = setOf("0.0.0.0", "127.0.0.1", "::", "::1")

    private val IGNORED_HOSTS = setOf(
        "localhost", "localhost.localdomain", "local", "broadcasthost",
        "ip6-localhost", "ip6-loopback", "ip6-localnet", "ip6-mcastprefix",
        "ip6-allnodes", "ip6-allrouters", "ip6-allhosts", "0.0.0.0"
    )

    private val SUPPORTED_MODIFIERS = setOf(
        "important", "all", "document", "dnstype=a", "dnstype=aaaa"
    )

    fun inferCategory(domain: String, defaultCategory: RuleCategory): RuleCategory {
        if (defaultCategory != RuleCategory.AD) return defaultCategory
        for (hint in TRACKER_HINTS) {
            if (domain.contains(hint)) return RuleCategory.TRACKER
        }
        return RuleCategory.AD
    }

    /**
     * Parses a single line. Returns a [ParsedRule] if valid & supported, or a [LineOutcome]
     * classifying why it was skipped.
     */
    sealed interface LineOutcome {
        data class Rule(val rule: ParsedRule) : LineOutcome
        data class MultiRules(val rules: List<ParsedRule>) : LineOutcome
        data object Comment : LineOutcome
        data object Empty : LineOutcome
        data class Unsupported(val sample: String) : LineOutcome
        data class Invalid(val sample: String) : LineOutcome
    }

    fun parseLine(rawLine: String, defaultCategory: RuleCategory = RuleCategory.AD): LineOutcome {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return LineOutcome.Empty

        // Comments and ABP headers
        if (trimmed.startsWith('!') || trimmed.startsWith('#') ||
            trimmed.startsWith(';') || trimmed.startsWith('[')
        ) {
            return LineOutcome.Comment
        }

        // Reject cosmetic, HTML, or scriptlet rules explicitly.
        if (trimmed.contains("##") || trimmed.contains("#@#") ||
            trimmed.contains("#?#") || trimmed.contains("#$#")
        ) {
            return LineOutcome.Unsupported(trimmed.take(80))
        }

        // Regex rules (/pattern/) are not supported in fast DNS matching.
        if (trimmed.startsWith('/') && trimmed.endsWith('/') && trimmed.length > 2) {
            return LineOutcome.Unsupported(trimmed.take(80))
        }

        // Adblock exception rule: @@||example.com^ or @@|...
        if (trimmed.startsWith("@@")) {
            return parseAdblockRule(trimmed.substring(2), RuleAction.ALLOW, defaultCategory, trimmed)
        }

        // Adblock block rule: ||example.com^
        if (trimmed.startsWith("||")) {
            return parseAdblockRule(trimmed, RuleAction.BLOCK, defaultCategory, trimmed)
        }

        // Strip inline comments for hosts / plain domain lines.
        val withoutComment = trimmed.substringBefore('#').substringBefore('!').trim()
        if (withoutComment.isEmpty()) return LineOutcome.Comment

        // Hosts file format: 0.0.0.0 domain1 domain2
        val tokens = withoutComment.split(Regex("\\s+"))
        if (tokens.size >= 2 && tokens[0] in BLOCK_HOSTS_PREFIXES) {
            val rules = ArrayList<ParsedRule>(tokens.size - 1)
            for (i in 1 until tokens.size) {
                val tok = tokens[i].lowercase().trimEnd('.')
                if (tok in IGNORED_HOSTS) continue
                val norm = DomainNormalizer.normalize(tok) ?: continue
                rules.add(
                    ParsedRule(
                        pattern = norm,
                        action = RuleAction.BLOCK,
                        matchKind = RuleMatchKind.EXACT,
                        category = inferCategory(norm, defaultCategory)
                    )
                )
            }
            return when (rules.size) {
                0 -> LineOutcome.Comment
                1 -> LineOutcome.Rule(rules[0])
                else -> LineOutcome.MultiRules(rules)
            }
        }

        // Reject unsupported URL-like / single-pipe / modifier rules.
        if (withoutComment.contains('/') || withoutComment.contains('|') ||
            withoutComment.contains('^') || withoutComment.contains('?') ||
            withoutComment.contains('=')
        ) {
            return LineOutcome.Unsupported(trimmed.take(80))
        }

        // Wildcard domain format: *.example.com or ads.*.example.com
        if (withoutComment.contains('*')) {
            if (withoutComment.startsWith("*.") && !withoutComment.substring(2).contains('*')) {
                val norm = DomainNormalizer.normalize(withoutComment.substring(2))
                    ?: return LineOutcome.Invalid(trimmed.take(80))
                return LineOutcome.Rule(
                    ParsedRule(
                        pattern = norm,
                        action = RuleAction.BLOCK,
                        matchKind = RuleMatchKind.SUFFIX,
                        category = inferCategory(norm, defaultCategory)
                    )
                )
            }
            val wc = DomainNormalizer.normalizeWildcard(withoutComment)
                ?: return LineOutcome.Invalid(trimmed.take(80))
            return LineOutcome.Rule(
                ParsedRule(
                    pattern = wc,
                    action = RuleAction.BLOCK,
                    matchKind = RuleMatchKind.WILDCARD,
                    category = inferCategory(wc, defaultCategory)
                )
            )
        }

        // Plain domain rule (matches domain and subdomains in DNS blocklists)
        val norm = DomainNormalizer.normalize(withoutComment)
            ?: return LineOutcome.Invalid(trimmed.take(80))
        return LineOutcome.Rule(
            ParsedRule(
                pattern = norm,
                action = RuleAction.BLOCK,
                matchKind = RuleMatchKind.SUFFIX,
                category = inferCategory(norm, defaultCategory)
            )
        )
    }

    private fun parseAdblockRule(
        body: String,
        action: RuleAction,
        defaultCategory: RuleCategory,
        original: String
    ): LineOutcome {
        if (!body.startsWith("||")) {
            return LineOutcome.Unsupported(original.take(80))
        }
        val dollarIdx = body.indexOf('$')
        var important = false
        val rulePart = if (dollarIdx >= 0) {
            val modString = body.substring(dollarIdx + 1).lowercase()
            val mods = modString.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            for (m in mods) {
                if (m == "important") {
                    important = true
                } else if (m !in SUPPORTED_MODIFIERS) {
                    // Unsupported DNS/HTTP modifier (e.g. $client=, $third-party, $script, $dnsrewrite=)
                    return LineOutcome.Unsupported(original.take(80))
                }
            }
            body.substring(0, dollarIdx)
        } else {
            body
        }

        var domainPart = rulePart.removePrefix("||")
        val hasCaret = domainPart.endsWith('^')
        if (hasCaret) {
            domainPart = domainPart.dropLast(1)
        }

        // Reject path-based rules like ||example.com/ads.js
        if (domainPart.contains('/') || domainPart.contains('^') || domainPart.contains('?') ||
            domainPart.contains(':')
        ) {
            return LineOutcome.Unsupported(original.take(80))
        }

        if (domainPart.contains('*')) {
            if (domainPart.startsWith("*.") && !domainPart.substring(2).contains('*')) {
                val norm = DomainNormalizer.normalize(domainPart.substring(2))
                    ?: return LineOutcome.Invalid(original.take(80))
                return LineOutcome.Rule(
                    ParsedRule(
                        pattern = norm,
                        action = action,
                        matchKind = RuleMatchKind.SUFFIX,
                        category = inferCategory(norm, defaultCategory),
                        important = important
                    )
                )
            }
            val wc = DomainNormalizer.normalizeWildcard(domainPart)
                ?: return LineOutcome.Invalid(original.take(80))
            return LineOutcome.Rule(
                ParsedRule(
                    pattern = wc,
                    action = action,
                    matchKind = RuleMatchKind.WILDCARD,
                    category = inferCategory(wc, defaultCategory),
                    important = important
                )
            )
        }

        val norm = DomainNormalizer.normalize(domainPart)
            ?: return LineOutcome.Invalid(original.take(80))
        return LineOutcome.Rule(
            ParsedRule(
                pattern = norm,
                action = action,
                matchKind = RuleMatchKind.SUFFIX,
                category = inferCategory(norm, defaultCategory),
                important = important
            )
        )
    }

    /**
     * Streams lines from a [Reader] without loading the entire text file into memory.
     */
    fun parseStream(
        reader: Reader,
        defaultCategory: RuleCategory = RuleCategory.AD,
        maxRules: Int = 500_000,
        onRule: (ParsedRule) -> Unit
    ): FilterParseStats {
        var imported = 0
        var allowCount = 0
        var blockCount = 0
        var comments = 0
        var empty = 0
        var unsupported = 0
        var invalid = 0
        val samples = ArrayList<String>(MAX_SAMPLE_UNSUPPORTED)

        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader, 16 * 1024)
        buffered.forEachLine { line ->
            if (imported >= maxRules) {
                unsupported++
                return@forEachLine
            }
            when (val outcome = parseLine(line, defaultCategory)) {
                is LineOutcome.Rule -> {
                    onRule(outcome.rule)
                    imported++
                    if (outcome.rule.action == RuleAction.ALLOW) allowCount++ else blockCount++
                }
                is LineOutcome.MultiRules -> {
                    for (r in outcome.rules) {
                        if (imported >= maxRules) break
                        onRule(r)
                        imported++
                        if (r.action == RuleAction.ALLOW) allowCount++ else blockCount++
                    }
                }
                LineOutcome.Comment -> comments++
                LineOutcome.Empty -> empty++
                is LineOutcome.Unsupported -> {
                    unsupported++
                    if (samples.size < MAX_SAMPLE_UNSUPPORTED) samples.add(outcome.sample)
                }
                is LineOutcome.Invalid -> {
                    invalid++
                    if (samples.size < MAX_SAMPLE_UNSUPPORTED) samples.add(outcome.sample)
                }
            }
        }

        return FilterParseStats(
            importedCount = imported,
            allowRuleCount = allowCount,
            blockRuleCount = blockCount,
            commentLines = comments,
            emptyLines = empty,
            unsupportedLines = unsupported,
            invalidLines = invalid,
            sampleUnsupported = samples
        )
    }
}
