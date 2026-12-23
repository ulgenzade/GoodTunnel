use crate::models::{
    AppConfig, DiagnosticEvent, DnsLogEntry, DpiProfile, EngineStateSnapshot, ProfileEvaluation,
};
use crate::sidecar::resolve_binary;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs;
use std::path::Path;
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BugReportResult {
    pub text: String,
    pub saved_path: Option<String>,
}

#[cfg(target_os = "linux")]
fn cmd_exists(bin: &str) -> bool {
    std::process::Command::new("which")
        .arg(bin)
        .output()
        .map(|o| o.status.success())
        .unwrap_or(false)
}

#[cfg(target_os = "linux")]
fn run_short(bin: &str, args: &[&str]) -> String {
    match std::process::Command::new(bin).args(args).output() {
        Ok(out) => {
            let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
            if s.is_empty() {
                let e = String::from_utf8_lossy(&out.stderr).trim().to_string();
                if e.is_empty() {
                    "(boş)".to_string()
                } else {
                    e
                }
            } else {
                s
            }
        }
        Err(_) => "(çalıştırılamadı)".to_string(),
    }
}

#[cfg(target_os = "linux")]
fn read_tail_lines(path: &str, max_lines: usize) -> Vec<String> {
    let Ok(content) = fs::read_to_string(path) else {
        return Vec::new();
    };
    let lines: Vec<String> = content.lines().map(|l| l.to_string()).collect();
    let start = lines.len().saturating_sub(max_lines);
    lines[start..].to_vec()
}

pub fn collect_system_info(resource_dir: Option<&Path>) -> (String, Vec<String>, Vec<String>) {
    #[cfg(target_os = "linux")]
    {
        let os_pretty = fs::read_to_string("/etc/os-release")
            .ok()
            .and_then(|s| {
                s.lines()
                    .find(|l| l.starts_with("PRETTY_NAME="))
                    .map(|l| l.trim_start_matches("PRETTY_NAME=").trim_matches('"').to_string())
            })
            .unwrap_or_else(|| "Bilinmeyen Linux".to_string());

        let kernel = run_short("uname", &["-r"]);
        let arch = run_short("uname", &["-m"]);
        let session_type = std::env::var("XDG_SESSION_TYPE").unwrap_or_else(|_| "bilinmiyor".to_string());
        let desktop = std::env::var("XDG_CURRENT_DESKTOP")
            .or_else(|_| std::env::var("DESKTOP_SESSION"))
            .unwrap_or_else(|_| "bilinmiyor".to_string());
        let is_appimage = std::env::var("APPIMAGE").map(|v| !v.is_empty()).unwrap_or(false);
        let tun_dev = Path::new("/dev/net/tun").exists();

        let tools = [
            "pkexec",
            "ip",
            "iptables",
            "nft",
            "resolvectl",
            "systemctl",
            "gsettings",
            "kwriteconfig6",
            "kwriteconfig5",
            "fusermount3",
            "fusermount",
        ];
        let tool_line = tools
            .iter()
            .map(|t| format!("{t}:{}", if cmd_exists(t) { "OK" } else { "YOK" }))
            .collect::<Vec<_>>()
            .join(", ");

        let ciadpi_path = resolve_binary("ciadpi", resource_dir)
            .map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_else(|| "BULUNAMADI".to_string());
        let hev_path = resolve_binary("hev-socks5-tunnel", resource_dir)
            .map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_else(|| "BULUNAMADI".to_string());
        let helper_path = resolve_binary("goodtunnel-tun-helper.sh", resource_dir)
            .map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_else(|| "BULUNAMADI".to_string());

        let default_route = run_short("ip", &["-4", "route", "show", "default"]);
        let tun_state = run_short("ip", &["link", "show", "gtun0"]);
        let resolv_ns = fs::read_to_string("/etc/resolv.conf")
            .ok()
            .map(|s| {
                s.lines()
                    .filter(|l| l.trim_start().starts_with("nameserver"))
                    .collect::<Vec<_>>()
                    .join(" | ")
            })
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "(okunamadı)".to_string());

        let info = format!(
            "- Dağıtım: {os_pretty}\n\
             - Çekirdek / Mimari: {kernel} / {arch}\n\
             - Masaüstü / Oturum: {desktop} / {session_type}\n\
             - Çalıştırma Şekli: {}\n\
             - /dev/net/tun: {}\n\
             - Araçlar: {tool_line}\n\
             - Sidecar ciadpi: {ciadpi_path}\n\
             - Sidecar hev-socks5-tunnel: {hev_path}\n\
             - Sidecar tun-helper: {helper_path}\n\
             - Varsayılan Rota: {default_route}\n\
             - gtun0 Durumu: {tun_state}\n\
             - /etc/resolv.conf: {resolv_ns}",
            if is_appimage { "AppImage" } else { "Kurulu / Binary" },
            if tun_dev { "VAR" } else { "YOK" }
        );

        let ciadpi_tail = read_tail_lines("/tmp/goodtunnel-ciadpi.log", 40);
        let hev_tail = read_tail_lines("/tmp/goodtunnel-hev.log", 40);
        (info, ciadpi_tail, hev_tail)
    }

    #[cfg(not(target_os = "linux"))]
    {
        let ciadpi_path = resolve_binary("ciadpi", resource_dir)
            .map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_else(|| "BULUNAMADI".to_string());
        let info = format!(
            "- İşletim Sistemi: {} ({})\n- Sidecar ciadpi: {ciadpi_path}\n- Not: Detaylı ağ/araç kontrolleri Linux ortamında toplanır.",
            std::env::consts::OS,
            std::env::consts::ARCH
        );
        (info, Vec::new(), Vec::new())
    }
}

pub fn build_bug_report(
    config: &AppConfig,
    state: &EngineStateSnapshot,
    active_profile: Option<&DpiProfile>,
    system_info: &str,
    evaluations: &[ProfileEvaluation],
    dns_logs: &[DnsLogEntry],
    events: &[DiagnosticEvent],
    stderr_lines: &[String],
    ciadpi_log_tail: &[String],
    hev_log_tail: &[String],
) -> String {
    let ts = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);

    let mut out = String::with_capacity(4096);
    out.push_str("=== GoodTunnel Linux Hata Raporu ===\n");
    out.push_str(&format!("Zaman (Unix UTC): {ts}\n"));
    out.push_str(&format!("Sürüm: v{}\n\n", state.version));

    out.push_str("## 1. Uygulama & Bağlantı Durumu\n");
    out.push_str(&format!("- Durum: {:?}\n", state.status));
    out.push_str(&format!("- Seçili Mod: {:?}\n", config.tunnel_mode));
    out.push_str(&format!("- Aktif Mod: {:?}\n", state.mode));
    out.push_str(&format!(
        "- Profil: {} ({})\n",
        active_profile.map(|p| p.name.as_str()).unwrap_or("-"),
        config.selected_profile_id
    ));
    if let Some(p) = active_profile {
        out.push_str(&format!("- Profil Argümanları: {}\n", p.ciadpi_args.join(" ")));
    }
    out.push_str(&format!(
        "- SOCKS Adresi: {}\n",
        state.socks_address.as_deref().unwrap_or("-")
    ));
    out.push_str(&format!(
        "- DoH Portu: {}\n",
        state.doh_port.map(|p| p.to_string()).unwrap_or_else(|| "-".to_string())
    ));
    out.push_str(&format!(
        "- DNS Sağlayıcısı: {}\n",
        config.selected_dns_preset_id
    ));
    out.push_str(&format!(
        "- QUIC Engelleme Override: {:?}\n",
        config.drop_quic_override
    ));
    out.push_str(&format!("- AdBlock: {}\n", config.ad_block_enabled));
    out.push_str(&format!("- Yönlendirme Modu: {:?}\n", config.routing_mode));
    out.push_str(&format!(
        "- TX / RX: {} / {} bayt\n",
        state.tx_bytes, state.rx_bytes
    ));
    out.push_str(&format!(
        "- Son Hata: {}\n",
        state.last_error.as_deref().unwrap_or("yok")
    ));
    out.push_str(&format!(
        "- Vekil Bildirimi: {}\n\n",
        state.proxy_notice.as_deref().unwrap_or("yok")
    ));

    out.push_str("## 2. Sistem & Araç Kontrolü\n");
    out.push_str(system_info);
    out.push_str("\n\n");

    out.push_str("## 3. Son Tarama / Test Özeti\n");
    if evaluations.is_empty() {
        out.push_str("(Henüz test veya strateji taraması çalıştırılmadı.)\n\n");
    } else {
        for ev in evaluations.iter().take(10) {
            out.push_str(&format!(
                "- {}: {}/{} (%{} • {} ms)\n",
                ev.profile.name,
                ev.passed_count,
                ev.total_count,
                ev.success_percent,
                ev.average_latency_ms
            ));
            let failed: Vec<String> = ev
                .target_results
                .iter()
                .filter(|r| !r.reachable)
                .take(5)
                .map(|r| {
                    format!(
                        "{} ({})",
                        r.target.host,
                        r.error_code.as_deref().unwrap_or("ERR")
                    )
                })
                .collect();
            if !failed.is_empty() {
                out.push_str(&format!("  Başarısız: {}\n", failed.join(", ")));
            }
        }
        out.push('\n');
    }

    out.push_str("## 4. DNS Monitör Özeti (Gizlilik Korumalı)\n");
    if dns_logs.is_empty() {
        out.push_str("(Henüz DNS sorgusu yok.)\n\n");
    } else {
        let mut counts: BTreeMap<&str, usize> = BTreeMap::new();
        for entry in dns_logs {
            *counts.entry(entry.action.as_str()).or_insert(0) += 1;
        }
        let summary = counts
            .iter()
            .map(|(k, v)| format!("{k}: {v}"))
            .collect::<Vec<_>>()
            .join(", ");
        out.push_str(&format!("Toplam: {} sorgu ({summary})\n\n", dns_logs.len()));
    }

    out.push_str("## 5. Olay Günlüğü\n");
    if events.is_empty() {
        out.push_str("(Kayıt yok.)\n\n");
    } else {
        for e in events.iter().take(60) {
            out.push_str(&format!("[{}] [{}] {}\n", e.level, e.category, e.message));
        }
        out.push('\n');
    }

    out.push_str("## 6. Native Süreç Çıktıları\n");
    if !stderr_lines.is_empty() {
        out.push_str("--- Uygulama Alt Süreç (stderr) ---\n");
        for l in stderr_lines {
            out.push_str(l);
            out.push('\n');
        }
    }
    if !ciadpi_log_tail.is_empty() {
        out.push_str("--- /tmp/goodtunnel-ciadpi.log (son 40 satır) ---\n");
        for l in ciadpi_log_tail {
            out.push_str(l);
            out.push('\n');
        }
    }
    if !hev_log_tail.is_empty() {
        out.push_str("--- /tmp/goodtunnel-hev.log (son 40 satır) ---\n");
        for l in hev_log_tail {
            out.push_str(l);
            out.push('\n');
        }
    }
    if stderr_lines.is_empty() && ciadpi_log_tail.is_empty() && hev_log_tail.is_empty() {
        out.push_str("(Henüz native log çıktısı yok.)\n");
    }

    out
}

pub fn save_bug_report_to_disk(text: &str) -> Option<String> {
    let ts = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let file_name = format!("goodtunnel-hata-raporu-{ts}.txt");
    let target_dir = dirs::desktop_dir()
        .or_else(dirs::home_dir)
        .unwrap_or_else(std::env::temp_dir);
    let _ = fs::create_dir_all(&target_dir);
    let path = target_dir.join(file_name);
    fs::write(&path, text.as_bytes()).ok()?;
    Some(path.to_string_lossy().into_owned())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::{ConnectionStatus, TunnelMode};

    #[test]
    fn bug_report_contains_sections_and_omits_raw_dns_domains() {
        let cfg = AppConfig::default();
        let state = EngineStateSnapshot {
            status: ConnectionStatus::Error,
            mode: TunnelMode::Tun,
            active_profile_id: Some("tr-genel-1".to_string()),
            active_profile_name: Some("TR Genel-1".to_string()),
            socks_address: None,
            doh_port: None,
            connected_since_epoch_ms: None,
            tx_bytes: 0,
            rx_bytes: 0,
            last_error: Some("pkexec hatası".to_string()),
            proxy_notice: None,
            desktop_env: "GNOME".to_string(),
            version: "2.1.0".to_string(),
        };
        let dns_logs = vec![DnsLogEntry {
            timestamp_ms: 1,
            domain: "gizli-domain-test.example".to_string(),
            qtype: "A".to_string(),
            action: "DoH".to_string(),
            latency_ms: 25,
        }];
        let text = build_bug_report(
            &cfg,
            &state,
            None,
            "- Dağıtım: Test Linux",
            &[],
            &dns_logs,
            &[],
            &["[pkexec/tun] denied".to_string()],
            &[],
            &[],
        );

        assert!(text.contains("## 1. Uygulama & Bağlantı Durumu"));
        assert!(text.contains("## 2. Sistem & Araç Kontrolü"));
        assert!(text.contains("## 3. Son Tarama / Test Özeti"));
        assert!(text.contains("## 4. DNS Monitör Özeti"));
        assert!(text.contains("DoH: 1"));
        assert!(!text.contains("gizli-domain-test.example"));
        assert!(text.contains("[pkexec/tun] denied"));
    }
}
