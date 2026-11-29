package com.goodtunnel.app.ui

import com.goodtunnel.app.diagnostics.DiagnosticSanitizer
import com.goodtunnel.app.diagnostics.SpeedTestPhase
import com.goodtunnel.app.vpn.VpnState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticsReportBuilder {

    fun buildReport(uiState: MainUiState): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        val generatedAt = formatter.format(Date())

        return buildString {
            appendLine("=== GoodTunnel Tanılama Raporu ===")
            appendLine("Oluşturulma: $generatedAt")
            appendLine()

            appendLine("[VPN Durumu]")
            when (val vpn = uiState.vpnState) {
                VpnState.Disconnected -> appendLine("Durum: Bağlı değil")
                VpnState.Connecting -> appendLine("Durum: Bağlanıyor")
                is VpnState.Connected -> {
                    appendLine("Durum: Bağlı")
                    appendLine("Aktif Profil: ${vpn.profileName} (${vpn.profileId})")
                    appendLine("Aktif DNS: ${DiagnosticSanitizer.sanitizeText(vpn.activeDns)}")
                    appendLine("QUIC Engelleme: ${if (vpn.dropQuic) "Açık" else "Kapalı"}")
                    appendLine(
                        "Trafik: TX=${formatBytes(vpn.txBytes)} (${formatBps(vpn.txSpeedBps)}), " +
                            "RX=${formatBytes(vpn.rxBytes)} (${formatBps(vpn.rxSpeedBps)})"
                    )
                }
                is VpnState.Error -> {
                    appendLine("Durum: Hata (${vpn.code})")
                    appendLine("Mesaj: ${DiagnosticSanitizer.sanitizeText(vpn.message)}")
                }
            }
            if (uiState.isAnotherVpnActive) {
                appendLine("Uyarı: Başka bir VPN bağlantısı aktif görünüyor.")
            }
            appendLine()

            appendLine("[Seçili Profil ve Ayarlar]")
            val selected = uiState.selectedProfile
            appendLine("Seçili Profil: ${selected?.name ?: "-"} (${uiState.selectedProfileId.ifBlank { "-" }})")
            appendLine("Etkili QUIC Engelleme: ${if (uiState.effectiveDropQuic) "Açık" else "Kapalı"}")
            appendLine("DoH Önayarı: ${uiState.selectedDnsPreset.displayName}")
            appendLine("Profil DNS Önceliği: ${if (uiState.useProfileDns) "Açık" else "Kapalı"}")
            appendLine("Ağ Değişiminde Otomatik Geçiş: ${if (uiState.autoSwitchOnNetworkChange) "Açık" else "Kapalı"}")
            appendLine("Açılışta Otomatik Başlatma: ${if (uiState.autoStartOnBoot) "Açık" else "Kapalı"}")
            appendLine("Bölünmüş Tünelleme Modu: ${uiState.splitTunnelMode.name} (${uiState.disallowedPackages.size} uygulama)")
            appendLine("Alan Adı Bypass Kuralları: ${uiState.bypassDomains.size} kural")
            appendLine()

            appendLine("[Son Hedef / Ping Test Sonuçları]")
            if (uiState.probeResults.isEmpty()) {
                appendLine("Henüz hedef erişim testi çalıştırılmadı.")
            } else {
                appendLine("Test Edilen Profil: ${uiState.lastTestedProfileName ?: "-"}")
                uiState.selectorSummary?.let { summary ->
                    appendLine("Özet: ${DiagnosticSanitizer.sanitizeText(summary)}")
                }
                uiState.probeResults.forEach { probe ->
                    val status = if (probe.reachable) "OK" else "FAIL"
                    val codePart = probe.errorCode?.let { " | kod=$it" }.orEmpty()
                    val httpPart = probe.httpStatusCode?.let { " | http=$it" }.orEmpty()
                    val errPart = probe.errorSummary?.let { " | ${DiagnosticSanitizer.sanitizeText(it)}" }.orEmpty()
                    appendLine("- [$status] ${probe.target.host}:${probe.target.port} (${probe.latencyMs} ms$httpPart$codePart$errPart)")
                }
            }
            appendLine()

            if (uiState.speedTestResult.phase != SpeedTestPhase.IDLE) {
                val st = uiState.speedTestResult
                appendLine("[Son Hız Testi]")
                appendLine("Aşama: ${st.phase.name} | Tünel: ${if (st.viaTunnel) "VPN" else "Doğrudan"}")
                appendLine(
                    "Ping: ${st.pingMs ?: "-"} ms | Jitter: ${st.jitterMs ?: "-"} ms | " +
                        "İndirme: ${st.downloadMbps?.let { String.format(Locale.ROOT, "%.2f Mbps", it) } ?: "-"} | " +
                        "Yükleme: ${st.uploadMbps?.let { String.format(Locale.ROOT, "%.2f Mbps", it) } ?: "-"}"
                )
                st.errorMessage?.let { err ->
                    appendLine("Hata: ${DiagnosticSanitizer.sanitizeText(err)}")
                }
                appendLine()
            }

            appendLine("[Son DNS ve IPv6 Sızıntı Testi]")
            val leak = uiState.leakTestResult
            if (leak == null) {
                appendLine("Henüz sızıntı testi çalıştırılmadı.")
            } else {
                appendLine("Sonuç: ${if (leak.overallPassed) "GEÇTİ" else "UYARI"} (VPN=${if (leak.isVpnActive) "aktif" else "kapalı"})")
                appendLine("Çıkış Bilgisi: ${DiagnosticSanitizer.sanitizeText(leak.egressInfo)}")
                listOf(leak.dohCheck, leak.ipv6Check, leak.tunnelCheck).forEach { item ->
                    val mark = if (item.passed) "OK" else "UYARI"
                    appendLine("- [$mark] ${item.title}: ${DiagnosticSanitizer.sanitizeText(item.summary)}")
                }
            }
            appendLine()

            appendLine("[Tanılama Olayları (${uiState.diagnosticEvents.size})]")
            if (uiState.diagnosticEvents.isEmpty()) {
                appendLine("Kayıtlı tanılama olayı yok.")
            } else {
                uiState.diagnosticEvents.forEach { event ->
                    val time = formatter.format(Date(event.timestampMs))
                    val metaText = if (event.metadata.isEmpty()) {
                        ""
                    } else {
                        " | " + event.metadata.entries.joinToString(", ") { (k, v) -> "$k=$v" }
                    }
                    appendLine("[$time] [${event.level.name}] [${event.category.name}] [${event.code}] ${event.message}$metaText")
                }
            }
        }
    }

    private fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.ROOT, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun formatBps(bps: Long): String {
        val safe = bps.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B/s"
            safe < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB/s", safe / 1024.0)
            else -> String.format(Locale.ROOT, "%.2f MB/s", safe / (1024.0 * 1024.0))
        }
    }
}
