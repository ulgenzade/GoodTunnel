package com.goodtunnel.app.adblock

/**
 * Ayrıştırılmış DNS tabanlı filtre kuralları.
 */
data class ParsedFilterRules(
    val blockedDomains: Set<String>,
    val exceptionDomains: Set<String>
)

/**
 * Hosts (`0.0.0.0 domain`), AdGuard/uBlock/EasyList (`||domain^`, `@@||domain^`),
 * wildcard (`*.domain`) ve düz domain listesi satırlarını DNS seviyesine uygun güvenli sınırlarla ayrıştırır.
 *
 * Siteye veya içerik tipine özel (`$domain=...`, `$script`, `$image`, `$csp=`, path `/`) web kurallarını
 * DNS aşamasında tüm siteyi bozmamak için filtreleyip yalnızca alan adı düzeyindeki kuralları alır.
 */
object AdBlockRuleParser {
    private const val DEFAULT_MAX_RULES = 300_000
    private const val MAX_DOMAIN_LENGTH = 253
    private val IPV4_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val LABEL_REGEX = Regex("^[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?$")
    private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")
    private val DNS_SAFE_BLOCK_MODIFIERS = setOf("important", "all", "third-party", "3p")
    private val DNS_SAFE_EXCEPTION_MODIFIERS = setOf("important", "all")
    private val IGNORED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "local",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback"
    )

    fun parse(
        lines: Sequence<String>,
        maxRules: Int = DEFAULT_MAX_RULES
    ): ParsedFilterRules {
        val blocked = HashSet<String>(1024)
        val exceptions = HashSet<String>(64)

        for (rawLine in lines) {
            if (blocked.size + exceptions.size >= maxRules) break

            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith('#') || trimmed.startsWith('!') || trimmed.startsWith('[')) {
                continue
            }

            // Adblock kozmetik veya regex kurallarını DNS aşamasında yoksay
            if (trimmed.contains("##") || trimmed.contains("#@#") || trimmed.contains("#?#") ||
                (trimmed.startsWith("/") && trimmed.endsWith("/"))
            ) {
                continue
            }

            if (trimmed.startsWith("@@")) {
                extractAdblockRuleDomain(trimmed.removePrefix("@@"), isException = true)?.let { domain ->
                    exceptions.add(domain)
                }
                continue
            }

            if (trimmed.startsWith("||")) {
                extractAdblockRuleDomain(trimmed, isException = false)?.let { domain ->
                    blocked.add(domain)
                }
                continue
            }

            // Satır içi # yorumunu temizle
            val withoutComment = trimmed.substringBefore('#').trim()
            if (withoutComment.isEmpty()) continue

            val parts = withoutComment.split(WHITESPACE_SPLIT_REGEX)
            when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::" || parts[0] == "::1") -> {
                    for (i in 1 until parts.size) {
                        val candidate = parts[i].trim()
                        if (candidate.isEmpty() || candidate.startsWith('#')) break
                        normalizeDomain(candidate)?.let { domain ->
                            if (domain !in IGNORED_HOSTS) {
                                blocked.add(domain)
                            }
                        }
                    }
                }

                parts.size == 1 -> {
                    val token = parts[0].removePrefix("*.")
                    normalizeDomain(token)?.let { domain ->
                        if (domain !in IGNORED_HOSTS) {
                            blocked.add(domain)
                        }
                    }
                }
            }
        }

        return ParsedFilterRules(
            blockedDomains = blocked,
            exceptionDomains = exceptions
        )
    }

    private fun extractAdblockRuleDomain(rawRule: String, isException: Boolean): String? {
        var rule = rawRule.trim()
        if (!rule.startsWith("||")) return null
        rule = rule.removePrefix("||")

        val modifierIdx = rule.indexOf('$')
        if (modifierIdx >= 0) {
            val modifiersRaw = rule.substring(modifierIdx + 1)
            val tokens = modifiersRaw.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            val allowedModifiers = if (isException) DNS_SAFE_EXCEPTION_MODIFIERS else DNS_SAFE_BLOCK_MODIFIERS
            if (tokens.any { it !in allowedModifiers }) {
                return null
            }
            rule = rule.substring(0, modifierIdx)
        }

        // Yolu (`||site.com/ads.js`) veya joker (`*`) içeren kuralları DNS düzeyinde tüm domaini kesmemek için atla
        if (rule.contains('/') || rule.contains('?') || rule.contains('=')) return null

        rule = rule.removeSuffix("^").removeSuffix("*").removePrefix("*.")
        return normalizeDomain(rule)?.takeIf { it !in IGNORED_HOSTS }
    }

    fun normalizeDomain(raw: String): String? {
        val cleaned = raw.trim()
            .trim('.')
            .lowercase()
        if (cleaned.isEmpty() || cleaned.length > MAX_DOMAIN_LENGTH) return null
        if (!cleaned.contains('.')) return null
        if (IPV4_REGEX.matches(cleaned) || cleaned.contains(':')) return null
        if (cleaned.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null

        val labels = cleaned.split('.')
        if (labels.size < 2) return null
        if (labels.any { it.isEmpty() || !LABEL_REGEX.matches(it) }) return null
        if (labels.last().all { it.isDigit() }) return null

        return cleaned
    }
}
