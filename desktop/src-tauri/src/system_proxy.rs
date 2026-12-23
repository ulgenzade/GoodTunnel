#[derive(Debug, Clone)]
pub enum ProxyBackup {
    Gnome {
        prev_mode: String,
        prev_socks_host: String,
        prev_socks_port: String,
        prev_ignore_hosts: String,
    },
    Kde {
        tool: String,
        prev_proxy_type: String,
        prev_socks_proxy: String,
    },
    ManualOnly,
}

pub fn detect_desktop_env() -> String {
    #[cfg(target_os = "linux")]
    {
        let raw = std::env::var("XDG_CURRENT_DESKTOP")
            .or_else(|_| std::env::var("DESKTOP_SESSION"))
            .unwrap_or_else(|_| "Linux".to_string());
        raw.trim().to_string()
    }
    #[cfg(not(target_os = "linux"))]
    {
        std::env::consts::OS.to_string()
    }
}

#[cfg(target_os = "linux")]
fn run_cmd_output(program: &str, args: &[&str]) -> Option<String> {
    let output = std::process::Command::new(program).args(args).output().ok()?;
    if !output.status.success() {
        return None;
    }
    Some(String::from_utf8_lossy(&output.stdout).trim().to_string())
}

#[cfg(target_os = "linux")]
fn command_exists(program: &str) -> bool {
    std::process::Command::new("which")
        .arg(program)
        .output()
        .map(|o| o.status.success())
        .unwrap_or(false)
}

/// Root'suz modda masaüstü ortamına göre sistem SOCKS5 vekilini ayarlar ve önceki ayarları yedekler.
pub fn enable_system_proxy(host: &str, port: u16) -> Result<(ProxyBackup, Option<String>), String> {
    #[cfg(target_os = "linux")]
    {
        let de = detect_desktop_env().to_ascii_lowercase();
        let is_gnome_family = de.contains("gnome")
            || de.contains("ubuntu")
            || de.contains("cinnamon")
            || de.contains("mate")
            || de.contains("budgie")
            || de.contains("pop");

        if is_gnome_family && command_exists("gsettings") {
            let prev_mode =
                run_cmd_output("gsettings", &["get", "org.gnome.system.proxy", "mode"])
                    .unwrap_or_else(|| "'none'".to_string());
            let prev_socks_host =
                run_cmd_output("gsettings", &["get", "org.gnome.system.proxy.socks", "host"])
                    .unwrap_or_else(|| "''".to_string());
            let prev_socks_port =
                run_cmd_output("gsettings", &["get", "org.gnome.system.proxy.socks", "port"])
                    .unwrap_or_else(|| "0".to_string());
            let prev_ignore_hosts =
                run_cmd_output("gsettings", &["get", "org.gnome.system.proxy", "ignore-hosts"])
                    .unwrap_or_else(|| "['localhost', '127.0.0.0/8', '::1']".to_string());

            let port_str = port.to_string();
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy.socks", "host", host])
                .status();
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy.socks", "port", &port_str])
                .status();
            let _ = std::process::Command::new("gsettings")
                .args([
                    "set",
                    "org.gnome.system.proxy",
                    "ignore-hosts",
                    "['localhost', '127.0.0.0/8', '::1']",
                ])
                .status();
            let status = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy", "mode", "manual"])
                .status()
                .map_err(|e| format!("gsettings çalıştırılamadı: {e}"))?;

            if status.success() {
                return Ok((
                    ProxyBackup::Gnome {
                        prev_mode,
                        prev_socks_host,
                        prev_socks_port,
                        prev_ignore_hosts,
                    },
                    Some("Sistem SOCKS5 vekili (GNOME/gsettings) otomatik ayarlandı.".to_string()),
                ));
            }
        }

        if de.contains("kde") || de.contains("plasma") {
            let tool = if command_exists("kwriteconfig6") {
                Some(("kwriteconfig6", "kreadconfig6"))
            } else if command_exists("kwriteconfig5") {
                Some(("kwriteconfig5", "kreadconfig5"))
            } else {
                None
            };

            if let Some((writer, reader)) = tool {
                let prev_proxy_type = run_cmd_output(
                    reader,
                    &["--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType"],
                )
                .unwrap_or_else(|| "0".to_string());
                let prev_socks_proxy = run_cmd_output(
                    reader,
                    &["--file", "kioslaverc", "--group", "Proxy Settings", "--key", "socksProxy"],
                )
                .unwrap_or_default();

                let socks_val = format!("socks://{host} {port}");
                let _ = std::process::Command::new(writer)
                    .args([
                        "--file",
                        "kioslaverc",
                        "--group",
                        "Proxy Settings",
                        "--key",
                        "ProxyType",
                        "1",
                    ])
                    .status();
                let status = std::process::Command::new(writer)
                    .args([
                        "--file",
                        "kioslaverc",
                        "--group",
                        "Proxy Settings",
                        "--key",
                        "socksProxy",
                        &socks_val,
                    ])
                    .status()
                    .map_err(|e| format!("{writer} çalıştırılamadı: {e}"))?;

                notify_kde_proxy_reload();

                if status.success() {
                    return Ok((
                        ProxyBackup::Kde {
                            tool: writer.to_string(),
                            prev_proxy_type,
                            prev_socks_proxy,
                        },
                        Some("Sistem SOCKS5 vekili (KDE Plasma) otomatik ayarlandı.".to_string()),
                    ));
                }
            }
        }

        Ok((
            ProxyBackup::ManualOnly,
            Some(format!(
                "Otomatik masaüstü vekili algılanmadı. Tarayıcınızda socks5h://{host}:{port} adresini kullanın."
            )),
        ))
    }

    #[cfg(not(target_os = "linux"))]
    {
        Ok((
            ProxyBackup::ManualOnly,
            Some(format!(
                "Önizleme/geliştirme ortamı: socks5h://{host}:{port}"
            )),
        ))
    }
}

#[cfg(target_os = "linux")]
fn notify_kde_proxy_reload() {
    let _ = std::process::Command::new("dbus-send")
        .args([
            "--type=signal",
            "/KIO/Scheduler",
            "org.kde.KIO.Scheduler.reparseSlaveConfiguration",
            "string:''",
        ])
        .status();
}

pub fn restore_system_proxy(backup: &ProxyBackup) {
    #[cfg(target_os = "linux")]
    match backup {
        ProxyBackup::Gnome {
            prev_mode,
            prev_socks_host,
            prev_socks_port,
            prev_ignore_hosts,
        } => {
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy", "mode", prev_mode])
                .status();
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy.socks", "host", prev_socks_host])
                .status();
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy.socks", "port", prev_socks_port])
                .status();
            let _ = std::process::Command::new("gsettings")
                .args(["set", "org.gnome.system.proxy", "ignore-hosts", prev_ignore_hosts])
                .status();
        }
        ProxyBackup::Kde {
            tool,
            prev_proxy_type,
            prev_socks_proxy,
        } => {
            let _ = std::process::Command::new(tool)
                .args([
                    "--file",
                    "kioslaverc",
                    "--group",
                    "Proxy Settings",
                    "--key",
                    "ProxyType",
                    prev_proxy_type,
                ])
                .status();
            let _ = std::process::Command::new(tool)
                .args([
                    "--file",
                    "kioslaverc",
                    "--group",
                    "Proxy Settings",
                    "--key",
                    "socksProxy",
                    prev_socks_proxy,
                ])
                .status();
            notify_kde_proxy_reload();
        }
        ProxyBackup::ManualOnly => {}
    }

    #[cfg(not(target_os = "linux"))]
    let _ = backup;
}
