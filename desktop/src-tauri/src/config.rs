use crate::models::{AppConfig, DpiProfile, DpiRoutingMode};
use rand::Rng;
use reqwest::Url;
use std::fs;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, TcpListener};
use std::path::PathBuf;
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;

pub const SOCKS_HOST: &str = "127.0.0.1";
pub const DYNAMIC_PORT_MIN: u16 = 20000;
pub const DYNAMIC_PORT_SPAN: u16 = 40000;

const DEFAULT_PROFILES_JSON: &str =
    include_str!("../../../app/src/main/assets/profiles/default_profiles.json");

const DEFAULT_FALLBACK_PRIMARY: &[&str] = &["--split", "1+s", "--tlsrec", "1+s"];
const FALLBACK_CLEAN_TLSREC: &[&str] = &["--split", "1", "--split", "1+s", "--tlsrec", "1+s", "--mod-http", "h,d"];
const FALLBACK_LIGHT_DISORDER: &[&str] = &["--disorder", "1+s", "--tlsrec", "1+s"];

pub fn load_default_profiles() -> Vec<DpiProfile> {
    serde_json::from_str::<Vec<DpiProfile>>(DEFAULT_PROFILES_JSON)
        .expect("default_profiles.json geçerli JSON olmalıdır")
}

pub fn load_all_profiles(config: &AppConfig) -> Vec<DpiProfile> {
    let mut profiles = load_default_profiles();
    for mut custom in config.custom_profiles.clone() {
        custom.is_custom = true;
        if let Some(existing) = profiles.iter_mut().find(|p| p.id == custom.id) {
            if !custom.id.starts_with("tr-") {
                *existing = custom;
            }
        } else {
            profiles.push(custom);
        }
    }
    profiles
}

pub fn config_dir_path() -> Result<PathBuf, String> {
    let base = dirs::config_dir().ok_or_else(|| "Yapılandırma dizini bulunamadı".to_string())?;
    Ok(base.join("goodtunnel"))
}

pub fn config_file_path() -> Result<PathBuf, String> {
    Ok(config_dir_path()?.join("config.json"))
}

pub fn load_config() -> AppConfig {
    let Ok(path) = config_file_path() else {
        return AppConfig::default();
    };
    let Ok(content) = fs::read_to_string(path) else {
        return AppConfig::default();
    };
    serde_json::from_str::<AppConfig>(&content).unwrap_or_default()
}

pub fn save_config(config: &AppConfig) -> Result<(), String> {
    let dir = config_dir_path()?;
    fs::create_dir_all(&dir).map_err(|e| format!("Dizin oluşturulamadı: {e}"))?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(&dir, fs::Permissions::from_mode(0o700));
    }

    let path = dir.join("config.json");
    let json = serde_json::to_string_pretty(config)
        .map_err(|e| format!("Yapılandırma serileştirilemedi: {e}"))?;
    let tmp_path = dir.join("config.json.tmp");
    fs::write(&tmp_path, json.as_bytes()).map_err(|e| format!("Dosya yazılamadı: {e}"))?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(&tmp_path, fs::Permissions::from_mode(0o600));
    }
    fs::rename(&tmp_path, &path).map_err(|e| format!("Dosya taşınamadı: {e}"))?;
    Ok(())
}

fn has_forbidden_chars(token: &str) -> bool {
    token.chars().any(|c| {
        c.is_control()
            || matches!(
                c,
                ';' | '&' | '|' | '`' | '$' | '(' | ')' | '<' | '>' | '\n' | '\r'
            )
    })
}

fn is_blocked_value_flag(token: &str) -> bool {
    matches!(
        token,
        "-i" | "--ip"
            | "-p"
            | "--port"
            | "-w"
            | "--pidfile"
            | "-y"
            | "--cache-file"
            | "-H"
            | "--hosts"
            | "-P"
            | "--protect-path"
            | "-L"
            | "--auto-mode"
            | "-u"
            | "--cache-ttl"
            | "-I"
            | "--conn-ip"
            | "-E"
            | "--transparent"
            | "-B"
            | "--copy"
            | "/"
            | "--cache-merge"
    )
}

fn is_blocked_inline_flag(token: &str) -> bool {
    const SHORT_VALUE_PREFIXES: &[&str] = &["-i", "-p", "-w", "-y", "-H", "-P", "-L", "-u", "-I"];
    const LONG_VALUE_PREFIXES: &[&str] = &[
        "--ip=",
        "--port=",
        "--pidfile=",
        "--cache-file=",
        "--hosts=",
        "--protect-path=",
        "--auto-mode=",
        "--cache-ttl=",
        "--conn-ip=",
        "--cache-merge=",
    ];
    SHORT_VALUE_PREFIXES
        .iter()
        .any(|p| token.starts_with(p) && token.len() > p.len())
        || LONG_VALUE_PREFIXES.iter().any(|p| token.starts_with(p))
}

fn is_blocked_bool_flag(token: &str) -> bool {
    matches!(token, "-D" | "--daemon" | "-h" | "--help" | "-v" | "--version")
}

/// Kullanıcı/profil `ciadpi` argümanlarını temizler; çakışan veya tehlikeli bayrakları ayıklar.
pub fn sanitize_ciadpi_args(raw_args: &[String]) -> Vec<String> {
    let mut iter = raw_args.iter().peekable();
    while let Some(tok) = iter.peek() {
        if tok.as_str() == "ciadpi" {
            iter.next();
        } else {
            break;
        }
    }

    let mut out = Vec::with_capacity(raw_args.len());
    while let Some(token) = iter.next() {
        let t = token.trim();
        if t.is_empty() || has_forbidden_chars(t) {
            continue;
        }
        if is_blocked_bool_flag(t) || is_blocked_inline_flag(t) {
            continue;
        }
        if is_blocked_value_flag(t) {
            // Bir sonraki değer token'ını da atla (eğer bayrak değilse)
            if let Some(next) = iter.peek() {
                if !next.starts_with('-') {
                    iter.next();
                }
            }
            continue;
        }
        out.push(t.to_string());
    }
    out
}

struct ParsedGroups {
    first_group: Vec<String>,
    extra_groups: Vec<(String, Vec<String>)>,
}

fn parse_profile_groups(sanitized: &[String]) -> ParsedGroups {
    let mut first_group: Option<Vec<String>> = None;
    let mut extra_groups: Vec<(String, Vec<String>)> = Vec::new();
    let mut current_group: Vec<String> = Vec::new();
    let mut pending_trigger: Option<String> = None;

    let mut i = 0;
    while i < sanitized.len() {
        let token = &sanitized[i];
        if token == "-A" || token == "--auto" {
            if let Some(trigger) = sanitized.get(i + 1) {
                if pending_trigger.is_none() {
                    first_group = Some(std::mem::take(&mut current_group));
                } else if !current_group.is_empty() {
                    extra_groups.push((
                        pending_trigger.take().unwrap_or_default(),
                        std::mem::take(&mut current_group),
                    ));
                }
                pending_trigger = Some(trigger.clone());
                i += 2;
                continue;
            }
            i += 1;
            continue;
        }
        if (token.starts_with("-A") && token.len() > 2) || token.starts_with("--auto=") {
            let trigger = if let Some(rest) = token.strip_prefix("--auto=") {
                rest.to_string()
            } else {
                token[2..].to_string()
            };
            if pending_trigger.is_none() {
                first_group = Some(std::mem::take(&mut current_group));
            } else if !current_group.is_empty() {
                extra_groups.push((
                    pending_trigger.take().unwrap_or_default(),
                    std::mem::take(&mut current_group),
                ));
            }
            pending_trigger = Some(trigger);
            i += 1;
            continue;
        }
        current_group.push(token.clone());
        i += 1;
    }

    if pending_trigger.is_none() {
        first_group = Some(current_group);
    } else if !current_group.is_empty() {
        extra_groups.push((pending_trigger.unwrap_or_default(), current_group));
    }

    let normalized_first = match first_group {
        Some(g) if !g.is_empty() => g,
        _ => DEFAULT_FALLBACK_PRIMARY
            .iter()
            .map(|s| s.to_string())
            .collect(),
    };

    ParsedGroups {
        first_group: normalized_first,
        extra_groups,
    }
}

fn uses_clean_split_tlsrec_1s(group_args: &[String]) -> bool {
    let has_disorder_or_fake = group_args.iter().any(|t| {
        t == "-d"
            || t == "--disorder"
            || (t.starts_with("-d") && t.len() > 2)
            || t.starts_with("--disorder=")
            || t == "-f"
            || t == "--fake"
            || (t.starts_with("-f") && t.len() > 2)
            || t.starts_with("--fake=")
    });
    if has_disorder_or_fake {
        return false;
    }
    group_args
        .windows(2)
        .any(|w| (w[0] == "-r" || w[0] == "--tlsrec") && w[1] == "1+s")
        || group_args
            .iter()
            .any(|t| t == "-r1+s" || t == "--tlsrec=1+s")
}

/// Android `DpiEngineConfigBuilder.buildProxyArgs` ile birebir aynı mantıkta
/// Linux `ciadpi` komut satırı argümanlarını üretir.
pub fn build_proxy_args(
    raw_profile_args: &[String],
    socks_host: &str,
    socks_port: u16,
    routing_mode: DpiRoutingMode,
    hosts_file_path: Option<&str>,
    bind_ip: Option<&str>,
    include_auto_fallback: bool,
) -> Vec<String> {
    let sanitized = sanitize_ciadpi_args(raw_profile_args);
    let parsed = parse_profile_groups(&sanitized);

    let mut args = Vec::with_capacity(sanitized.len() + 28);
    args.push("-i".to_string());
    args.push(socks_host.to_string());
    args.push("-p".to_string());
    args.push(socks_port.to_string());
    args.push("-b".to_string());
    args.push("32768".to_string());
    args.push("-c".to_string());
    args.push("1024".to_string());
    if let Some(ip) = bind_ip.filter(|s| !s.trim().is_empty()) {
        args.push("-I".to_string());
        args.push(ip.trim().to_string());
    }

    match (routing_mode, hosts_file_path) {
        (DpiRoutingMode::AllExceptBypass, Some(hosts_path)) => {
            args.push("-H".to_string());
            args.push(hosts_path.to_string());
            args.push("-A".to_string());
            args.push("n".to_string());
            args.extend(parsed.first_group.clone());
            for (trigger, group_args) in &parsed.extra_groups {
                args.push("-A".to_string());
                args.push(trigger.clone());
                args.extend(group_args.clone());
            }
        }
        (DpiRoutingMode::OnlyTargetDomains, Some(hosts_path)) => {
            args.push("-H".to_string());
            args.push(hosts_path.to_string());
            args.extend(parsed.first_group.clone());
            for (trigger, group_args) in &parsed.extra_groups {
                args.push("-A".to_string());
                args.push(trigger.clone());
                args.push("-H".to_string());
                args.push(hosts_path.to_string());
                args.extend(group_args.clone());
            }
        }
        _ => {
            args.extend(parsed.first_group.clone());
            for (trigger, group_args) in &parsed.extra_groups {
                args.push("-A".to_string());
                args.push(trigger.clone());
                args.extend(group_args.clone());
            }
        }
    }

    if include_auto_fallback && parsed.extra_groups.is_empty() {
        let fallback: Vec<String> = if uses_clean_split_tlsrec_1s(&parsed.first_group) {
            FALLBACK_LIGHT_DISORDER
        } else {
            FALLBACK_CLEAN_TLSREC
        }
        .iter()
        .map(|s| s.to_string())
        .collect();

        if parsed.first_group != fallback {
            args.push("-A".to_string());
            args.push("torst".to_string());
            if routing_mode == DpiRoutingMode::OnlyTargetDomains {
                if let Some(hosts_path) = hosts_file_path {
                    args.push("-H".to_string());
                    args.push(hosts_path.to_string());
                }
            }
            args.extend(fallback);
        }
    }

    args
}

pub fn normalize_domain(raw: &str) -> Option<String> {
    let mut cleaned = raw.trim().to_ascii_lowercase();
    if let Some(rest) = cleaned.strip_prefix("https://") {
        cleaned = rest.to_string();
    } else if let Some(rest) = cleaned.strip_prefix("http://") {
        cleaned = rest.to_string();
    }
    if let Some(idx) = cleaned.find('/') {
        cleaned.truncate(idx);
    }
    let cleaned = cleaned.trim_end_matches('.');
    if cleaned.is_empty()
        || cleaned.len() > 253
        || cleaned.contains("..")
        || cleaned.starts_with('.')
        || cleaned.starts_with('-')
        || cleaned.ends_with('-')
    {
        return None;
    }
    let parts: Vec<&str> = cleaned.split('.').collect();
    if parts.len() < 2 {
        return None;
    }
    let tld = parts.last()?;
    if tld.len() < 2 || !tld.chars().all(|c| c.is_ascii_alphabetic()) {
        return None;
    }
    for label in &parts {
        if label.is_empty()
            || label.len() > 63
            || label.starts_with('-')
            || label.ends_with('-')
            || !label.chars().all(|c| c.is_ascii_alphanumeric() || c == '-')
        {
            return None;
        }
    }
    Some(cleaned.to_string())
}

fn is_forbidden_ipv4(ip: Ipv4Addr) -> bool {
    let oct = ip.octets();
    ip.is_private()
        || ip.is_loopback()
        || ip.is_link_local()
        || ip.is_unspecified()
        || ip.is_broadcast()
        || ip.is_multicast()
        || (oct[0] == 100 && (oct[1] & 0xC0) == 64) // CGNAT 100.64.0.0/10
        || (oct[0] == 192 && oct[1] == 0 && oct[2] == 0) // IETF protocol assignments
        || (oct[0] == 198 && (oct[1] == 18 || oct[1] == 19)) // Benchmarking / fake TUN range
}

fn is_forbidden_ipv6(ip: Ipv6Addr) -> bool {
    if let Some(v4) = ip.to_ipv4_mapped() {
        return is_forbidden_ipv4(v4);
    }
    let seg = ip.segments();
    ip.is_loopback()
        || ip.is_unspecified()
        || ip.is_multicast()
        || (seg[0] & 0xfe00) == 0xfc00 // ULA fc00::/7
        || (seg[0] & 0xffc0) == 0xfe80 // Link-local fe80::/10
}

/// Özel DoH URL'si için SSRF korumalı doğrulama.
pub fn validate_custom_doh_url(raw_url: &str) -> Result<Url, String> {
    let trimmed = raw_url.trim();
    if trimmed.is_empty() {
        return Err("DoH URL boş olamaz".to_string());
    }
    let parsed = Url::parse(trimmed).map_err(|e| format!("Geçersiz URL: {e}"))?;
    if parsed.scheme() != "https" {
        return Err("DoH adresi yalnızca https:// protokolünü kullanmalıdır".to_string());
    }
    let host = parsed
        .host_str()
        .ok_or_else(|| "DoH URL bir ana bilgisayar adı içermelidir".to_string())?
        .trim_matches(['[', ']'])
        .to_ascii_lowercase();

    if host == "localhost"
        || host.ends_with(".localhost")
        || host.ends_with(".local")
        || host.ends_with(".internal")
        || host == "metadata.google.internal"
    {
        return Err("Yerel veya dahili ağ adresleri DoH sunucusu olarak kullanılamaz".to_string());
    }

    if let Ok(ip) = host.parse::<IpAddr>() {
        let forbidden = match ip {
            IpAddr::V4(v4) => is_forbidden_ipv4(v4),
            IpAddr::V6(v6) => is_forbidden_ipv6(v6),
        };
        if forbidden {
            return Err("Özel/loopback/link-local IP adreslerine izin verilmez".to_string());
        }
    }

    Ok(parsed)
}

pub fn validate_bootstrap_ip(raw_ip: &str) -> Result<Option<IpAddr>, String> {
    let trimmed = raw_ip.trim();
    if trimmed.is_empty() {
        return Ok(None);
    }
    let ip = trimmed
        .parse::<IpAddr>()
        .map_err(|_| "Geçersiz Bootstrap IP adresi".to_string())?;
    let forbidden = match ip {
        IpAddr::V4(v4) => is_forbidden_ipv4(v4),
        IpAddr::V6(v6) => is_forbidden_ipv6(v6),
    };
    if forbidden {
        return Err("Özel veya loopback IP adresi bootstrap olarak kullanılamaz".to_string());
    }
    Ok(Some(ip))
}

pub fn allocate_random_loopback_port(exclude_port: u16) -> Result<u16, String> {
    let mut rng = rand::thread_rng();
    for _ in 0..32 {
        let candidate = DYNAMIC_PORT_MIN + rng.gen_range(0..DYNAMIC_PORT_SPAN);
        if candidate == exclude_port {
            continue;
        }
        let addr = SocketAddr::from((Ipv4Addr::LOCALHOST, candidate));
        if let Ok(listener) = TcpListener::bind(addr) {
            drop(listener);
            return Ok(candidate);
        }
    }
    let fallback = TcpListener::bind(SocketAddr::from((Ipv4Addr::LOCALHOST, 0)))
        .map_err(|e| format!("Boş TCP portu bulunamadı: {e}"))?;
    let port = fallback
        .local_addr()
        .map_err(|e| format!("Port okunamadı: {e}"))?
        .port();
    Ok(port)
}

/// Yerel `ciadpi` SOCKS5 sunucusunun gerçek SOCKS5 el sıkışmasına hazır olduğunu doğrular.
pub async fn await_socks5_ready(host: &str, port: u16, max_wait_ms: u64) -> bool {
    if port == 0 {
        return false;
    }
    let deadline = Instant::now() + Duration::from_millis(max_wait_ms);
    let addr = format!("{host}:{port}");
    while Instant::now() < deadline {
        let attempt = tokio::time::timeout(Duration::from_millis(220), async {
            let mut stream = TcpStream::connect(&addr).await?;
            stream.write_all(&[0x05, 0x01, 0x00]).await?;
            let mut buf = [0u8; 2];
            stream.read_exact(&mut buf).await?;
            Ok::<bool, std::io::Error>(buf == [0x05, 0x00])
        })
        .await;
        if matches!(attempt, Ok(Ok(true))) {
            return true;
        }
        tokio::time::sleep(Duration::from_millis(45)).await;
    }
    false
}

pub fn set_autostart(enabled: bool) -> Result<(), String> {
    #[cfg(target_os = "linux")]
    {
        let dir = dirs::config_dir()
            .ok_or_else(|| "Yapılandırma dizini bulunamadı".to_string())?
            .join("autostart");
        let file = dir.join("goodtunnel.desktop");
        if !enabled {
            if file.exists() {
                let _ = fs::remove_file(&file);
            }
            return Ok(());
        }
        fs::create_dir_all(&dir).map_err(|e| format!("Autostart dizini oluşturulamadı: {e}"))?;
        let exec_path = std::env::var("APPIMAGE")
            .ok()
            .filter(|s| !s.trim().is_empty())
            .or_else(|| {
                std::env::current_exe()
                    .ok()
                    .map(|p| p.to_string_lossy().into_owned())
            })
            .ok_or_else(|| "Uygulama yolu belirlenemedi".to_string())?;
        let content = format!(
            "[Desktop Entry]\nType=Application\nName=GoodTunnel\nComment=Yerel DPI aşım ve şifreli DNS\nExec=\"{exec_path}\"\nIcon=goodtunnel-desktop\nTerminal=false\nCategories=Network;\nX-GNOME-Autostart-enabled=true\n"
        );
        fs::write(&file, content).map_err(|e| format!("Autostart dosyası yazılamadı: {e}"))?;
        Ok(())
    }
    #[cfg(not(target_os = "linux"))]
    {
        let _ = enabled;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn loads_all_nine_default_profiles() {
        let profiles = load_default_profiles();
        assert_eq!(profiles.len(), 9);
        assert!(profiles.iter().any(|p| p.id == "tr-genel-1"));
        assert!(profiles.iter().any(|p| p.id == "tr-auto-torst"));
    }

    #[test]
    fn sanitize_strips_forbidden_flags_and_shell_chars() {
        let raw: Vec<String> = vec![
            "ciadpi",
            "-i",
            "0.0.0.0",
            "-p",
            "1080",
            "-D",
            "-L",
            "swop",
            "-u",
            "600",
            "--split",
            "1+s",
            "--tlsrec",
            "1+s",
            "foo;rm -rf /",
        ]
        .into_iter()
        .map(String::from)
        .collect();

        let cleaned = sanitize_ciadpi_args(&raw);
        assert_eq!(cleaned, vec!["--split", "1+s", "--tlsrec", "1+s"]);
    }

    #[test]
    fn build_proxy_args_handles_bypass_and_fallback() {
        let raw: Vec<String> = vec!["--disorder", "3+s", "--tlsrec", "3+s"]
            .into_iter()
            .map(String::from)
            .collect();
        let args = build_proxy_args(
            &raw,
            "127.0.0.1",
            25000,
            DpiRoutingMode::AllExceptBypass,
            Some("/tmp/bypass.txt"),
            Some("192.168.1.50"),
            true,
        );
        assert_eq!(&args[0..10], &["-i", "127.0.0.1", "-p", "25000", "-b", "32768", "-c", "1024", "-I", "192.168.1.50"]);
        assert_eq!(&args[10..14], &["-H", "/tmp/bypass.txt", "-A", "n"]);
        assert!(args.windows(2).any(|w| w[0] == "-A" && w[1] == "torst"));
        assert!(args.contains(&"--mod-http".to_string()));
    }

    #[test]
    fn build_proxy_args_uses_light_disorder_for_clean_split_1s() {
        let raw: Vec<String> = vec!["--split", "1", "--tlsrec", "1+s"]
            .into_iter()
            .map(String::from)
            .collect();
        let args = build_proxy_args(
            &raw,
            "127.0.0.1",
            26000,
            DpiRoutingMode::AllExceptBypass,
            None,
            None,
            true,
        );
        let torst_pos = args.iter().position(|t| t == "torst").unwrap();
        assert_eq!(&args[torst_pos + 1..], &["--disorder", "1+s", "--tlsrec", "1+s"]);
    }

    #[test]
    fn build_proxy_args_strips_auto_mode_and_cache_ttl() {
        let raw: Vec<String> = vec!["--split", "1", "-L", "onreconn", "--cache-ttl=300", "--tlsrec", "1+s"]
            .into_iter()
            .map(String::from)
            .collect();
        let args = build_proxy_args(&raw, "127.0.0.1", 27000, DpiRoutingMode::AllExceptBypass, None, None, false);
        assert!(!args.iter().any(|a| a == "-L" || a.starts_with("--cache-ttl")));
    }

    #[test]
    fn validate_custom_doh_url_blocks_ssrf() {
        assert!(validate_custom_doh_url("http://1.1.1.1/dns-query").is_err());
        assert!(validate_custom_doh_url("https://127.0.0.1/dns-query").is_err());
        assert!(validate_custom_doh_url("https://10.0.0.5/dns-query").is_err());
        assert!(validate_custom_doh_url("https://192.168.1.1/dns-query").is_err());
        assert!(validate_custom_doh_url("https://169.254.169.254/latest/meta-data").is_err());
        assert!(validate_custom_doh_url("https://localhost/dns-query").is_err());
        assert!(validate_custom_doh_url("https://dns.example.org/dns-query").is_ok());
        assert!(validate_custom_doh_url("https://1.1.1.1/dns-query").is_ok());
    }

    #[test]
    fn normalize_domain_matches_android_rules() {
        assert_eq!(normalize_domain("https://Example.COM/foo/bar"), Some("example.com".to_string()));
        assert_eq!(normalize_domain("sub.domain.org."), Some("sub.domain.org".to_string()));
        assert_eq!(normalize_domain("invalid..com"), None);
        assert_eq!(normalize_domain("-bad.com"), None);
        assert_eq!(normalize_domain("localhost"), None);
    }
}
