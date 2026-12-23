use std::fs;
use std::path::{Path, PathBuf};

fn candidate_binary_paths(name: &str, resource_dir: Option<&Path>) -> Vec<PathBuf> {
    let mut paths = Vec::new();
    let triple_name = format!("{name}-{}", std::env::consts::ARCH);
    let linux_gnu = format!("{name}-{}-unknown-linux-gnu", std::env::consts::ARCH);

    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            paths.push(dir.join(name));
            paths.push(dir.join(&linux_gnu));
            paths.push(dir.join(&triple_name));
            paths.push(dir.join("binaries").join(&linux_gnu));
            paths.push(dir.join("binaries").join(name));
            paths.push(dir.join("../lib/GoodTunnel").join(name));
        }
    }
    if let Some(res) = resource_dir {
        paths.push(res.join(name));
        paths.push(res.join("binaries").join(name));
        paths.push(res.join("binaries").join(&linux_gnu));
        paths.push(res.join("scripts").join(name));
    }
    paths.push(PathBuf::from("src-tauri/binaries").join(&linux_gnu));
    paths.push(PathBuf::from("src-tauri/binaries").join(name));
    paths.push(PathBuf::from("scripts").join(name));
    paths.push(PathBuf::from("/usr/lib/GoodTunnel").join(name));
    paths.push(PathBuf::from("/usr/bin").join(name));
    paths
}

pub fn resolve_binary(name: &str, resource_dir: Option<&Path>) -> Option<PathBuf> {
    for p in candidate_binary_paths(name, resource_dir) {
        if p.is_file() {
            return Some(p);
        }
    }
    // PATH içinde ara
    if let Ok(path_var) = std::env::var("PATH") {
        let sep = if cfg!(windows) { ';' } else { ':' };
        for dir in path_var.split(sep) {
            let p = Path::new(dir).join(name);
            if p.is_file() {
                return Some(p);
            }
        }
    }
    None
}

pub fn runtime_staging_dir() -> PathBuf {
    #[cfg(unix)]
    {
        let uid = std::env::var("UID")
            .ok()
            .or_else(|| {
                std::process::Command::new("id")
                    .arg("-u")
                    .output()
                    .ok()
                    .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
            })
            .unwrap_or_else(|| "0".to_string());
        std::env::temp_dir().join(format!("goodtunnel-runtime-{uid}"))
    }
    #[cfg(not(unix))]
    {
        std::env::temp_dir().join("goodtunnel-runtime")
    }
}

/// AppImage FUSE mount altında `pkexec`/root erişim hatalarını önlemek için
/// yürütülebilir ikili ve betikleri geçici çalışma dizinine kopyalar.
pub fn stage_executable(source: &Path, target_name: &str) -> Result<PathBuf, String> {
    let dir = runtime_staging_dir();
    fs::create_dir_all(&dir).map_err(|e| format!("Geçici dizin oluşturulamadı: {e}"))?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(&dir, fs::Permissions::from_mode(0o755));
    }
    let dst = dir.join(target_name);
    fs::copy(source, &dst).map_err(|e| {
        format!(
            "{} geçici dizine kopyalanamadı: {e}",
            source.to_string_lossy()
        )
    })?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        fs::set_permissions(&dst, fs::Permissions::from_mode(0o755))
            .map_err(|e| format!("Çalıştırma izni verilemedi: {e}"))?;
    }
    Ok(dst)
}

pub fn write_hosts_file(domains: &[String], file_name: &str) -> Result<Option<PathBuf>, String> {
    let cleaned: Vec<String> = domains
        .iter()
        .filter_map(|d| crate::config::normalize_domain(d))
        .collect();
    if cleaned.is_empty() {
        return Ok(None);
    }
    let dir = runtime_staging_dir();
    fs::create_dir_all(&dir).map_err(|e| format!("Geçici dizin oluşturulamadı: {e}"))?;
    let path = dir.join(file_name);
    fs::write(&path, cleaned.join("\n")).map_err(|e| format!("Hosts dosyası yazılamadı: {e}"))?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = fs::set_permissions(&path, fs::Permissions::from_mode(0o600));
    }
    Ok(Some(path))
}
