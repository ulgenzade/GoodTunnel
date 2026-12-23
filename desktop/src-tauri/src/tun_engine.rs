#[cfg(target_os = "linux")]
use crate::config::{
    allocate_random_loopback_port, await_socks5_ready, build_proxy_args, SOCKS_HOST,
};
use crate::doh::LocalDohProxy;
use crate::models::{DpiProfile, DpiRoutingMode};
#[cfg(target_os = "linux")]
use crate::sidecar::{resolve_binary, runtime_staging_dir, stage_executable, write_hosts_file};
use std::collections::VecDeque;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;
#[cfg(target_os = "linux")]
use std::process::Stdio;
#[cfg(target_os = "linux")]
use std::time::Duration;
#[cfg(target_os = "linux")]
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::process::Child;
#[cfg(target_os = "linux")]
use tokio::process::Command;
use tokio::sync::Mutex;

#[cfg(target_os = "linux")]
const TUN_IFACE: &str = "gtun0";

pub struct TunSession {
    child: Child,
    pub socks_port: u16,
    pub doh_port: u16,
    hev_config_file: PathBuf,
    hosts_file: Option<PathBuf>,
}

#[cfg(target_os = "linux")]
fn build_hev_config(socks_port: u16) -> String {
    format!(
        "tunnel:\n  name: {TUN_IFACE}\n  mtu: 1500\n  multi-queue: false\n  ipv4: 198.18.0.1\n  icmp: 'off'\n\nsocks5:\n  port: {socks_port}\n  address: '{SOCKS_HOST}'\n  udp: 'udp'\n  mark: 360\n\nmisc:\n  task-stack-size: 81920\n  tcp-buffer-size: 65536\n  udp-recv-buffer-size: 524288\n  connect-timeout: 10000\n  tcp-read-write-timeout: 300000\n  udp-read-write-timeout: 60000\n  limit-nofile: 65535\n  log-level: warn\n"
    )
}

pub fn read_tun_bytes() -> (u64, u64) {
    #[cfg(target_os = "linux")]
    {
        let tx = fs::read_to_string(format!("/sys/class/net/{TUN_IFACE}/statistics/tx_bytes"))
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .unwrap_or(0);
        let rx = fs::read_to_string(format!("/sys/class/net/{TUN_IFACE}/statistics/rx_bytes"))
            .ok()
            .and_then(|s| s.trim().parse::<u64>().ok())
            .unwrap_or(0);
        (tx, rx)
    }
    #[cfg(not(target_os = "linux"))]
    {
        (0, 0)
    }
}

impl TunSession {
    pub async fn start(
        profile: &DpiProfile,
        routing_mode: DpiRoutingMode,
        bypass_domains: &[String],
        drop_quic: bool,
        doh: &LocalDohProxy,
        resource_dir: Option<&Path>,
        stderr_log: Arc<Mutex<VecDeque<String>>>,
    ) -> Result<Self, String> {
        #[cfg(not(target_os = "linux"))]
        {
            let _ = (profile, routing_mode, bypass_domains, drop_quic, doh, resource_dir, stderr_log);
            return Err("Sistem geneli TUN modu yalnızca Linux ortamında desteklenir.".to_string());
        }

        #[cfg(target_os = "linux")]
        {
            let ciadpi_src = resolve_binary("ciadpi", resource_dir)
                .ok_or_else(|| "ciadpi yürütülebilir dosyası bulunamadı.".to_string())?;
            let hev_src = resolve_binary("hev-socks5-tunnel", resource_dir)
                .ok_or_else(|| "hev-socks5-tunnel yürütülebilir dosyası bulunamadı.".to_string())?;
            let helper_src = resolve_binary("goodtunnel-tun-helper.sh", resource_dir)
                .ok_or_else(|| "goodtunnel-tun-helper.sh betiği bulunamadı.".to_string())?;

            let ciadpi_staged = stage_executable(&ciadpi_src, "ciadpi")?;
            let hev_staged = stage_executable(&hev_src, "hev-socks5-tunnel")?;
            let helper_staged = stage_executable(&helper_src, "goodtunnel-tun-helper.sh")?;

            let socks_port = allocate_random_loopback_port(0)?;
            let doh_port = doh.start_udp().await?;
            let doh_ip = doh
                .current_bootstrap_ip()
                .await
                .map(|ip| ip.to_string())
                .unwrap_or_else(|| "1.1.1.1".to_string());

            let stage_dir = runtime_staging_dir();
            let hev_config_file = stage_dir.join("hev-socks5-tunnel.yml");
            fs::write(&hev_config_file, build_hev_config(socks_port))
                .map_err(|e| format!("TUN yapılandırması yazılamadı: {e}"))?;

            let hosts_file = write_hosts_file(bypass_domains, "tun-hosts.txt")?;
            let hosts_str = hosts_file.as_ref().map(|p| p.to_string_lossy().into_owned());

            let ciadpi_args = build_proxy_args(
                &profile.ciadpi_args,
                SOCKS_HOST,
                socks_port,
                routing_mode,
                hosts_str.as_deref(),
                None,
                true,
            );

            let mut cmd = Command::new("pkexec");
            cmd.arg("/bin/bash")
                .arg(&helper_staged)
                .arg("--ciadpi")
                .arg(&ciadpi_staged)
                .arg("--hev")
                .arg(&hev_staged)
                .arg("--hev-config")
                .arg(&hev_config_file)
                .arg("--socks-port")
                .arg(socks_port.to_string())
                .arg("--doh-port")
                .arg(doh_port.to_string())
                .arg("--doh-ip")
                .arg(&doh_ip)
                .arg("--drop-quic")
                .arg(if drop_quic { "1" } else { "0" })
                .arg("--parent-pid")
                .arg(std::process::id().to_string())
                .arg("--")
                .args(&ciadpi_args)
                .stdin(Stdio::null())
                .stdout(Stdio::piped())
                .stderr(Stdio::piped())
                .kill_on_drop(true);

            let mut child = cmd
                .spawn()
                .map_err(|e| format!("pkexec başlatılamadı (polkit gerekli): {e}"))?;

            if let Some(stderr) = child.stderr.take() {
                let sink = stderr_log.clone();
                tokio::spawn(async move {
                    let mut err_lines = BufReader::new(stderr).lines();
                    while let Ok(Some(line)) = err_lines.next_line().await {
                        let trimmed = line.trim();
                        if trimmed.is_empty() {
                            continue;
                        }
                        let mut guard = sink.lock().await;
                        if guard.len() >= 40 {
                            guard.pop_front();
                        }
                        guard.push_back(format!("[pkexec/tun] {trimmed}"));
                    }
                });
            }

            let stdout = child
                .stdout
                .take()
                .ok_or_else(|| "TUN yardımcı çıktısı alınamadı".to_string())?;
            let mut reader = BufReader::new(stdout).lines();

            let ready = tokio::time::timeout(Duration::from_secs(45), async {
                while let Ok(Some(line)) = reader.next_line().await {
                    if line.contains("GOODTUNNEL_TUN_READY") {
                        return Ok::<(), String>(());
                    }
                    if line.starts_with("ERROR:") {
                        return Err(line.trim_start_matches("ERROR:").trim().to_string());
                    }
                }
                Err("TUN yardımcı süreci yetki verilmeden kapandı.".to_string())
            })
            .await;

            match ready {
                Ok(Ok(())) => {}
                Ok(Err(msg)) => {
                    let _ = child.kill().await;
                    doh.stop_udp().await;
                    return Err(msg);
                }
                Err(_) => {
                    let _ = child.kill().await;
                    doh.stop_udp().await;
                    return Err("TUN bağlantısı zaman aşımına uğradı.".to_string());
                }
            }

            if !await_socks5_ready(SOCKS_HOST, socks_port, 2500).await {
                let _ = child.kill().await;
                doh.stop_udp().await;
                return Err("TUN başlatıldı ancak yerel SOCKS5 motoru yanıt vermedi.".to_string());
            }

            Ok(Self {
                child,
                socks_port,
                doh_port,
                hev_config_file,
                hosts_file,
            })
        }
    }

    pub async fn stop(mut self, doh: &LocalDohProxy) {
        // pkexec altındaki helper'ın trap cleanup'ını tetiklemek için önce SIGTERM gönder
        #[cfg(target_os = "linux")]
        if let Some(pid) = self.child.id() {
            let _ = std::process::Command::new("kill")
                .args(["-TERM", &pid.to_string()])
                .status();
            let _ = tokio::time::timeout(Duration::from_secs(3), self.child.wait()).await;
        }
        let _ = self.child.kill().await;
        let _ = self.child.wait().await;
        doh.stop_udp().await;
        let _ = fs::remove_file(&self.hev_config_file);
        if let Some(path) = self.hosts_file {
            let _ = fs::remove_file(path);
        }
    }

    pub fn is_alive(&mut self) -> bool {
        matches!(self.child.try_wait(), Ok(None))
    }
}
