package com.goodtunnel.app.diagnostics

import kotlinx.serialization.Serializable

enum class DiagnosticLevel {
    INFO,
    WARN,
    ERROR
}

enum class DiagnosticCategory {
    VPN_LIFECYCLE,
    PROXY_ENGINE,
    PACKET_FILTER,
    DNS_LEAK,
    NETWORK_CHANGE,
    SMART_SELECTOR
}

/**
 * Tanılama olayı kaydı.
 * Gizlilik kuralı: Trafik içeriği, düz metin SSID veya tam URL (path/query) asla saklanmaz.
 */
@Serializable
data class DiagnosticEvent(
    val id: Long,
    val timestampMs: Long,
    val level: DiagnosticLevel,
    val category: DiagnosticCategory,
    val code: String,
    val message: String,
    val metadata: Map<String, String> = emptyMap()
)

internal object DiagnosticSanitizer {
    private val urlPattern = Regex("""https?://([^/\s?#]+)[^\s]*""", RegexOption.IGNORE_CASE)
    private val sensitiveHeaderPattern = Regex(
        """(?i)\b(authorization|proxy-authorization|cookie|set-cookie|x-api-key|x-auth-token)\s*:\s*([^\r\n]+)"""
    )
    private val bearerPattern = Regex("""(?i)\b(bearer)\s+[A-Za-z0-9\-._~+/]+=*""")
    private val sensitiveParamPattern = Regex(
        """(?i)\b(access_token|refresh_token|id_token|token|password|passwd|pwd|secret|api_key|apikey|session|ssid)\s*([=:])\s*(?:"[^"]*"|'[^']*'|[^\s,&;]+)"""
    )
    private val ipv4Pattern = Regex(
        """\b(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}\b"""
    )
    private val ipv6Pattern = Regex(
        """(?i)(?<![:\w])(?:(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}|(?:[0-9a-f]{1,4}:){1,7}:|(?:[0-9a-f]{1,4}:){1,6}:[0-9a-f]{1,4}|(?:[0-9a-f]{1,4}:){1,5}(?::[0-9a-f]{1,4}){1,2}|(?:[0-9a-f]{1,4}:){1,4}(?::[0-9a-f]{1,4}){1,3}|(?:[0-9a-f]{1,4}:){1,3}(?::[0-9a-f]{1,4}){1,4}|(?:[0-9a-f]{1,4}:){1,2}(?::[0-9a-f]{1,4}){1,5}|[0-9a-f]{1,4}:(?::[0-9a-f]{1,4}){1,6}|:(?::[0-9a-f]{1,4}){1,7})(?![:\w])"""
    )
    private val sensitiveMetadataKeys = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "set-cookie",
        "token",
        "access_token",
        "refresh_token",
        "id_token",
        "password",
        "passwd",
        "pwd",
        "secret",
        "api_key",
        "apikey",
        "session",
        "ssid"
    )

    fun sanitize(input: String): String {
        val redactedUrls = urlPattern.replace(input) { match ->
            "host:${match.groupValues[1]}"
        }
        val redactedHeaders = sensitiveHeaderPattern.replace(redactedUrls) { match ->
            "${match.groupValues[1]}:[REDACTED]"
        }
        val redactedBearer = bearerPattern.replace(redactedHeaders) { match ->
            "${match.groupValues[1]} [REDACTED]"
        }
        val redactedParams = sensitiveParamPattern.replace(redactedBearer) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        val redactedIpv4 = ipv4Pattern.replace(redactedParams, "[REDACTED_IP]")
        val redactedIpv6 = ipv6Pattern.replace(redactedIpv4, "[REDACTED_IP]")
        return redactedIpv6.take(240)
    }

    fun sanitizeText(input: String): String = sanitize(input)

    fun sanitizeMetadata(metadata: Map<String, String>): Map<String, String> {
        if (metadata.isEmpty()) return emptyMap()
        return metadata.entries.associate { (key, value) ->
            val sanitizedKey = key.take(40)
            val sanitizedValue = if (sanitizedKey.lowercase() in sensitiveMetadataKeys) {
                "[REDACTED]"
            } else {
                sanitize(value).take(120)
            }
            sanitizedKey to sanitizedValue
        }
    }
}
