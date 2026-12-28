use crate::config::{
    allocate_random_loopback_port, await_socks5_ready, build_proxy_args, normalize_domain,
    SOCKS_HOST,
};
use crate::doh::LocalDohProxy;
use crate::models::{
    DpiProfile, DpiRoutingMode, ProbeTarget, ProfileEvaluation, ScanProgressEvent,
    TargetProbeResult,
};
use crate::sidecar::resolve_binary;
use rustls::pki_types::ServerName;
use rustls::{ClientConfig, RootCertStore};
use std::collections::HashSet;
use std::net::Ipv4Addr;
use std::path::Path;
use std::process::Stdio;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::process::Command;
use tokio::sync::Semaphore;
use tokio_rustls::TlsConnector;

const MAX_CONCURRENT_PROBES: usize = 4;
const PROBE_TIMEOUT_MS: u64 = 3500;

pub fn default_targets(custom_domains: &[String]) -> Vec<ProbeTarget> {
    let base: &[(&str, &str, bool)] = &[
        ("www.roblox.com", "Roblox Web/API (R1)", false),
        ("apis.roblox.com", "Roblox Web/API (R1)", false),
        ("arkoselabs.com", "Roblox Web/API (R1)", false),
        ("tr.rbxcdn.com", "Roblox CDN/Asset (R2)", false),
        ("gamejoin.roblox.com", "Roblox Oyun Oturumu (R3)", true),
        ("discord.com", "Discord Web/API", false),
        ("discord.gg", "Discord Web/API", false),
        ("cdn.discordapp.com", "Discord CDN", false),
        ("latency.discord.media", "Discord Ses", true),
        ("www.wattpad.com", "BTK Engelli", false),
        ("pastebin.com", "BTK Engelli", false),
        ("imgur.com", "BTK Engelli", false),
        ("onlyfans.com", "BTK Engelli", false),
        ("archive.org", "BTK Engelli", false),
        ("eksisozluk.com", "BTK Engelli", false),
    ];

    let mut seen = HashSet::new();
    let mut targets = Vec::with_capacity(base.len() + custom_domains.len());
    for (host, category, requires_udp) in base {
        seen.insert(host.to_string());
        targets.push(ProbeTarget {
            host: host.to_string(),
            port: 443,
            category: category.to_string(),
            requires_udp: *requires_udp,
            is_custom: false,
        });
    }
    for raw in custom_domains {
        if let Some(domain) = normalize_domain(raw) {
            if seen.insert(domain.clone()) {
                targets.push(ProbeTarget {
                    host: domain,
                    port: 443,
                    category: "Özel Hedef".to_string(),
                    requires_udp: false,
                    is_custom: true,
                });
            }
        }
    }
    targets
}

fn build_tls_connector() -> TlsConnector {
    let mut root_store = RootCertStore::empty();
    root_store.extend(webpki_roots::TLS_SERVER_ROOTS.iter().cloned());
    #[allow(deprecated)]
    let config = ClientConfig::builder()
        .with_root_certificates(root_store)
        .with_no_client_auth();
    TlsConnector::from(Arc::new(config))
}

async fn socks5_connect_ipv4(
    socks_port: u16,
    ip: Ipv4Addr,
    target_port: u16,
) -> Result<TcpStream, (String, String)> {
    let mut stream = TcpStream::connect((SOCKS_HOST, socks_port))
        .await
        .map_err(|e| ("ERR_PROXY_CONN".to_string(), format!("Proxy bağlantı hatası: {e}")))?;

    stream
        .write_all(&[0x05, 0x01, 0x00])
        .await
        .map_err(|e| ("ERR_PROXY_IO".to_string(), format!("SOCKS5 el sıkışma hatası: {e}")))?;

    let mut greeting_resp = [0u8; 2];
    stream
        .read_exact(&mut greeting_resp)
        .await
        .map_err(|_| ("ERR_PROXY_IO".to_string(), "SOCKS5 yanıt vermedi".to_string()))?;

    if greeting_resp != [0x05, 0x00] {
        return Err(("ERR_PROXY_AUTH".to_string(), "SOCKS5 reddedildi".to_string()));
    }

    let oct = ip.octets();
    let port_bytes = target_port.to_be_bytes();
    let req = [
        0x05,
        0x01,
        0x00,
        0x01, // IPv4
        oct[0],
        oct[1],
        oct[2],
        oct[3],
        port_bytes[0],
        port_bytes[1],
    ];
    stream
        .write_all(&req)
        .await
        .map_err(|e| ("ERR_PROXY_IO".to_string(), format!("SOCKS5 CONNECT gönderilemedi: {e}")))?;

    let mut hdr = [0u8; 4];
    stream
        .read_exact(&mut hdr)
        .await
        .map_err(|_| ("ERR_CONN_RESET".to_string(), "Bağlantı sıfırlandı (RST)".to_string()))?;

    if hdr[0] != 0x05 || hdr[1] != 0x00 {
        return Err((
            "ERR_CONN_RESET".to_string(),
            format!("SOCKS5 hata kodu: {}", hdr[1]),
        ));
    }

    // Kalan bağlı adresi tüket
    let skip = match hdr[3] {
        0x01 => 6usize,  // IPv4 + port
        0x04 => 18usize, // IPv6 + port
        0x03 => {
            let mut len = [0u8; 1];
            let _ = stream.read_exact(&mut len).await;
            (len[0] as usize) + 2
        }
        _ => 0,
    };
    if skip > 0 {
        let mut sink = vec![0u8; skip];
        let _ = stream.read_exact(&mut sink).await;
    }

    Ok(stream)
}

async fn probe_single_target(
    target: ProbeTarget,
    socks_port: u16,
    doh: LocalDohProxy,
    connector: TlsConnector,
) -> TargetProbeResult {
    let start = Instant::now();
    let outcome = tokio::time::timeout(Duration::from_millis(PROBE_TIMEOUT_MS), async {
        let ip = doh
            .resolve_a_record(&target.host)
            .await
            .map_err(|e| ("ERR_DNS".to_string(), e))?;

        let tcp = socks5_connect_ipv4(socks_port, ip, target.port).await?;
        let server_name = ServerName::try_from(target.host.clone())
            .map_err(|_| ("ERR_TLS".to_string(), "Geçersiz SNI adı".to_string()))?;

        let mut tls = connector.connect(server_name, tcp).await.map_err(|e| {
            let msg = e.to_string();
            if msg.to_ascii_lowercase().contains("reset")
                || msg.to_ascii_lowercase().contains("unexpected eof")
            {
                ("ERR_CONN_RESET".to_string(), "Bağlantı sıfırlandı (RST)".to_string())
            } else {
                ("ERR_TLS".to_string(), format!("TLS/DPI hatası: {msg}"))
            }
        })?;

        let req = format!(
            "HEAD / HTTP/1.1\r\nHost: {}\r\nUser-Agent: GoodTunnel/2.2\r\nConnection: close\r\n\r\n",
            target.host
        );
        tls.write_all(req.as_bytes())
            .await
            .map_err(|_| ("ERR_CONN_RESET".to_string(), "HTTP isteği sıfırlandı".to_string()))?;

        let mut buf = [0u8; 256];
        let n = tls
            .read(&mut buf)
            .await
            .map_err(|_| ("ERR_CONN_RESET".to_string(), "HTTP yanıtı sıfırlandı".to_string()))?;

        if n == 0 {
            return Err(("ERR_CONN_RESET".to_string(), "Boş HTTP yanıtı (RST)".to_string()));
        }
        let line = String::from_utf8_lossy(&buf[..n]);
        let status_code = line
            .split_whitespace()
            .nth(1)
            .and_then(|s| s.parse::<u16>().ok());
        Ok::<Option<u16>, (String, String)>(status_code)
    })
    .await;

    let latency_ms = start.elapsed().as_millis() as u64;
    match outcome {
        Ok(Ok(status_code)) => TargetProbeResult {
            target,
            reachable: true,
            latency_ms,
            http_status_code: status_code,
            error_summary: None,
            error_code: None,
        },
        Ok(Err((code, summary))) => TargetProbeResult {
            target,
            reachable: false,
            latency_ms,
            http_status_code: None,
            error_summary: Some(summary),
            error_code: Some(code),
        },
        Err(_) => TargetProbeResult {
            target,
            reachable: false,
            latency_ms,
            http_status_code: None,
            error_summary: Some("Zaman aşımı".to_string()),
            error_code: Some("ERR_TIMEOUT".to_string()),
        },
    }
}

pub async fn evaluate_profile(
    profile: DpiProfile,
    targets: Vec<ProbeTarget>,
    doh: LocalDohProxy,
    resource_dir: Option<&Path>,
) -> Result<ProfileEvaluation, String> {
    let ciadpi_bin = resolve_binary("ciadpi", resource_dir).ok_or_else(|| {
        "ciadpi yürütülebilir dosyası bulunamadı. Tarama için Linux binary gereklidir.".to_string()
    })?;

    let port = allocate_random_loopback_port(0)?;
    let args = build_proxy_args(
        &profile.ciadpi_args,
        SOCKS_HOST,
        port,
        DpiRoutingMode::AllExceptBypass,
        None,
        None,
        true,
    );

    let mut child = Command::new(&ciadpi_bin)
        .args(&args)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .kill_on_drop(true)
        .spawn()
        .map_err(|e| format!("Test ciadpi başlatılamadı: {e}"))?;

    let ready = await_socks5_ready(SOCKS_HOST, port, 1800).await;
    if !ready {
        let _ = child.kill().await;
        return Err(format!("{} için test motoru hazır olmadı", profile.name));
    }

    let connector = build_tls_connector();
    let sem = Arc::new(Semaphore::new(MAX_CONCURRENT_PROBES));
    let mut handles = Vec::with_capacity(targets.len());

    for target in targets {
        let permit = sem.clone().acquire_owned().await.map_err(|e| e.to_string())?;
        let doh_c = doh.clone();
        let conn_c = connector.clone();
        handles.push(tokio::spawn(async move {
            let _permit = permit;
            probe_single_target(target, port, doh_c, conn_c).await
        }));
    }

    let mut target_results = Vec::with_capacity(handles.len());
    for h in handles {
        if let Ok(res) = h.await {
            target_results.push(res);
        }
    }

    let _ = child.kill().await;
    let _ = child.wait().await;

    let total_count = target_results.len();
    let passed_count = target_results.iter().filter(|r| r.reachable).count();
    let success_percent = if total_count == 0 {
        0
    } else {
        ((passed_count * 100) / total_count) as u8
    };
    let avg_latency_ms = if passed_count == 0 {
        0
    } else {
        let sum: u64 = target_results
            .iter()
            .filter(|r| r.reachable)
            .map(|r| r.latency_ms)
            .sum();
        sum / (passed_count as u64)
    };

    Ok(ProfileEvaluation {
        profile,
        passed_count,
        total_count,
        success_percent,
        average_latency_ms: avg_latency_ms,
        target_results,
    })
}

pub async fn run_strategy_scan<F>(
    profiles: Vec<DpiProfile>,
    targets: Vec<ProbeTarget>,
    doh: LocalDohProxy,
    resource_dir: Option<&Path>,
    cancel_flag: Arc<AtomicBool>,
    mut on_progress: F,
) -> Vec<ProfileEvaluation>
where
    F: FnMut(ScanProgressEvent),
{
    let total = profiles.len();
    let mut completed: Vec<ProfileEvaluation> = Vec::with_capacity(total);

    for (idx, profile) in profiles.into_iter().enumerate() {
        if cancel_flag.load(Ordering::Relaxed) {
            on_progress(ScanProgressEvent {
                current_profile_index: idx,
                total_profiles: total,
                current_profile_name: "İptal edildi".to_string(),
                completed_evaluations: completed.clone(),
                finished: true,
                cancelled: true,
            });
            return completed;
        }

        on_progress(ScanProgressEvent {
            current_profile_index: idx + 1,
            total_profiles: total,
            current_profile_name: profile.name.clone(),
            completed_evaluations: completed.clone(),
            finished: false,
            cancelled: false,
        });

        match evaluate_profile(profile.clone(), targets.clone(), doh.clone(), resource_dir).await {
            Ok(eval) => completed.push(eval),
            Err(err) => {
                completed.push(ProfileEvaluation {
                    profile,
                    passed_count: 0,
                    total_count: targets.len(),
                    success_percent: 0,
                    average_latency_ms: 0,
                    target_results: vec![TargetProbeResult {
                        target: ProbeTarget {
                            host: "ciadpi".to_string(),
                            port: 0,
                            category: "Sistem".to_string(),
                            requires_udp: false,
                            is_custom: false,
                        },
                        reachable: false,
                        latency_ms: 0,
                        http_status_code: None,
                        error_summary: Some(err),
                        error_code: Some("ERR_ENGINE".to_string()),
                    }],
                });
            }
        }

        completed.sort_by(|a, b| {
            b.passed_count
                .cmp(&a.passed_count)
                .then_with(|| a.average_latency_ms.cmp(&b.average_latency_ms))
        });
    }

    on_progress(ScanProgressEvent {
        current_profile_index: total,
        total_profiles: total,
        current_profile_name: "Tamamlandı".to_string(),
        completed_evaluations: completed.clone(),
        finished: true,
        cancelled: false,
    });

    completed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_targets_has_fifteen_entries_and_dedups_custom() {
        let targets = default_targets(&[
            "https://Example.com/test".to_string(),
            "example.com".to_string(),
            "discord.com".to_string(),
            "bad..host".to_string(),
        ]);
        assert_eq!(targets.len(), 16);
        assert!(targets.iter().any(|t| t.host == "example.com" && t.is_custom));
        assert_eq!(targets.iter().filter(|t| t.host == "discord.com").count(), 1);
    }
}
