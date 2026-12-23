use crate::config::{
    allocate_random_loopback_port, await_socks5_ready, build_proxy_args, SOCKS_HOST,
};
use crate::models::{DpiProfile, DpiRoutingMode};
use crate::sidecar::{resolve_binary, write_hosts_file};
use crate::system_proxy::{enable_system_proxy, restore_system_proxy, ProxyBackup};
use std::path::{Path, PathBuf};
use std::process::Stdio;
use tokio::process::{Child, Command};

pub struct ProxySession {
    child: Child,
    pub socks_port: u16,
    backup: ProxyBackup,
    hosts_file: Option<PathBuf>,
    pub notice: Option<String>,
}

impl ProxySession {
    pub async fn start(
        profile: &DpiProfile,
        routing_mode: DpiRoutingMode,
        bypass_domains: &[String],
        resource_dir: Option<&Path>,
    ) -> Result<Self, String> {
        let ciadpi_bin = resolve_binary("ciadpi", resource_dir).ok_or_else(|| {
            "ciadpi yürütülebilir dosyası bulunamadı. Linux derlemesinde paketlenir veya PATH içinde olmalıdır.".to_string()
        })?;

        let port = allocate_random_loopback_port(0)?;
        let hosts_file = write_hosts_file(bypass_domains, "proxy-hosts.txt")?;
        let hosts_str = hosts_file.as_ref().map(|p| p.to_string_lossy().into_owned());

        let args = build_proxy_args(
            &profile.ciadpi_args,
            SOCKS_HOST,
            port,
            routing_mode,
            hosts_str.as_deref(),
            None,
            true,
        );

        let mut child = Command::new(&ciadpi_bin)
            .args(&args)
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::piped())
            .kill_on_drop(true)
            .spawn()
            .map_err(|e| format!("ciadpi başlatılamadı: {e}"))?;

        if !await_socks5_ready(SOCKS_HOST, port, 2500).await {
            let _ = child.kill().await;
            return Err("ciadpi SOCKS5 el sıkışmasına zamanında hazır olmadı.".to_string());
        }

        let (backup, notice) = match enable_system_proxy(SOCKS_HOST, port) {
            Ok(res) => res,
            Err(err) => (
                ProxyBackup::ManualOnly,
                Some(format!(
                    "Sistem vekili ayarlanamadı ({err}). Manuel adres: socks5h://{SOCKS_HOST}:{port}"
                )),
            ),
        };

        Ok(Self {
            child,
            socks_port: port,
            backup,
            hosts_file,
            notice,
        })
    }

    pub async fn stop(mut self) {
        restore_system_proxy(&self.backup);
        let _ = self.child.kill().await;
        let _ = self.child.wait().await;
        if let Some(path) = self.hosts_file {
            let _ = std::fs::remove_file(path);
        }
    }

    pub fn is_alive(&mut self) -> bool {
        matches!(self.child.try_wait(), Ok(None))
    }
}
