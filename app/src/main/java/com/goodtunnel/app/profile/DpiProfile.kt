package com.goodtunnel.app.profile

import kotlinx.serialization.Serializable

@Serializable
data class DpiProfile(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val description: String = "",
    val ciadpiArgs: List<String>,
    val udp: UdpConfig = UdpConfig(),
    val dns: DnsConfig = DnsConfig(),
    val tags: List<String> = emptyList(),
    val verifiedOn: List<VerificationEntry> = emptyList()
)

@Serializable
data class UdpConfig(
    val mode: String = "udp",
    val dropQuic: Boolean = false
)

@Serializable
data class DnsConfig(
    val type: String = "doh",
    val server: String = "cloudflare",
    val endpoint: String = "https://1.1.1.1/dns-query",
    val bootstrapIp: String = "1.1.1.1"
)

@Serializable
enum class SplitTunnelMode {
    EXCLUDE,
    INCLUDE
}

@Serializable
enum class DpiRoutingMode {
    ALL_EXCEPT_BYPASS,
    ONLY_TARGET_DOMAINS
}

@Serializable
data class VerificationEntry(
    val isp: String,
    val connectionType: String,
    val date: String,
    val result: String,
    val note: String = ""
)
