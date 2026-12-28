use crate::config::{
    load_all_profiles, load_config, normalize_domain, save_config, set_autostart,
    validate_bootstrap_ip, validate_custom_doh_url, SOCKS_HOST,
};
use crate::doh::{LiveDnsMonitor, LocalDohProxy};
use crate::models::{
    built_in_doh_presets, AppConfig, ConnectionStatus, DiagnosticEvent, DnsLogEntry, DpiProfile,
    EngineStateSnapshot, InitialAppData, LiveStatsSnapshot, ProbeTarget, ProfileEvaluation,
    TunnelMode,
};
use crate::prober::{default_targets, evaluate_profile, run_strategy_scan as execute_strategy_scan};
use crate::proxy_engine::ProxySession;
use crate::report::{build_bug_report, collect_system_info, save_bug_report_to_disk, BugReportResult};
use crate::system_proxy::detect_desktop_env;
use crate::tun_engine::{read_tun_bytes, TunSession};
use std::collections::VecDeque;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};
use tauri::{AppHandle, Emitter, Manager, State};
use tokio::sync::Mutex;

const EVENTS_MAX_ENTRIES: usize = 150;
const APP_VERSION: &str = "2.2.0";
pub const RELEASES_URL: &str = "https://github.com/ulgenzade/GoodTunnel/releases";

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

enum ActiveSession {
    Proxy(ProxySession),
    Tun(TunSession),
}

struct RuntimeInner {
    config: AppConfig,
    status: ConnectionStatus,
    active_mode: TunnelMode,
    active_profile_id: Option<String>,
    active_profile_name: Option<String>,
    socks_port: Option<u16>,
    doh_port: Option<u16>,
    connected_since_epoch_ms: Option<u64>,
    last_error: Option<String>,
    proxy_notice: Option<String>,
    session: Option<ActiveSession>,
    events: VecDeque<DiagnosticEvent>,
    last_evaluations: Vec<ProfileEvaluation>,
}

#[derive(Clone)]
pub struct AppState {
    inner: Arc<Mutex<RuntimeInner>>,
    pub doh: LocalDohProxy,
    pub dns_monitor: LiveDnsMonitor,
    pub stderr_log: Arc<Mutex<VecDeque<String>>>,
    scan_cancel: Arc<AtomicBool>,
    scan_running: Arc<AtomicBool>,
    scan_lock: Arc<Mutex<()>>,
}

impl AppState {
    pub fn new() -> Self {
        let config = load_config();
        let dns_monitor = LiveDnsMonitor::new();
        let doh = LocalDohProxy::new(&config, dns_monitor.clone());
        let active_mode = config.tunnel_mode;
        let mut events = VecDeque::with_capacity(EVENTS_MAX_ENTRIES);
        events.push_back(DiagnosticEvent {
            timestamp_ms: now_epoch_ms(),
            level: "INFO".to_string(),
            category: "SISTEM".to_string(),
            message: format!("GoodTunnel Masaüstü v{APP_VERSION} hazır."),
        });

        Self {
            inner: Arc::new(Mutex::new(RuntimeInner {
                config,
                status: ConnectionStatus::Disconnected,
                active_mode,
                active_profile_id: None,
                active_profile_name: None,
                socks_port: None,
                doh_port: None,
                connected_since_epoch_ms: None,
                last_error: None,
                proxy_notice: None,
                session: None,
                events,
                last_evaluations: Vec::new(),
            })),
            doh,
            dns_monitor,
            stderr_log: Arc::new(Mutex::new(VecDeque::with_capacity(40))),
            scan_cancel: Arc::new(AtomicBool::new(false)),
            scan_running: Arc::new(AtomicBool::new(false)),
            scan_lock: Arc::new(Mutex::new(())),
        }
    }

    pub async fn push_event(&self, level: &str, category: &str, message: impl Into<String>) {
        let mut guard = self.inner.lock().await;
        if guard.events.len() >= EVENTS_MAX_ENTRIES {
            guard.events.pop_front();
        }
        guard.events.push_back(DiagnosticEvent {
            timestamp_ms: now_epoch_ms(),
            level: level.to_string(),
            category: category.to_string(),
            message: message.into(),
        });
    }

    pub async fn snapshot(&self) -> EngineStateSnapshot {
        let mut guard = self.inner.lock().await;
        let (tx_bytes, rx_bytes) = match guard.session.as_mut() {
            Some(ActiveSession::Tun(tun)) => {
                if !tun.is_alive() {
                    guard.status = ConnectionStatus::Error;
                    guard.last_error = Some("TUN süreci beklenmedik şekilde sonlandı.".to_string());
                }
                read_tun_bytes()
            }
            Some(ActiveSession::Proxy(proxy)) => {
                if !proxy.is_alive() {
                    guard.status = ConnectionStatus::Error;
                    guard.last_error =
                        Some("ciadpi proxy süreci beklenmedik şekilde sonlandı.".to_string());
                }
                (0, 0)
            }
            None => (0, 0),
        };

        EngineStateSnapshot {
            status: guard.status,
            mode: guard.active_mode,
            active_profile_id: guard.active_profile_id.clone(),
            active_profile_name: guard.active_profile_name.clone(),
            socks_address: guard.socks_port.map(|p| format!("{SOCKS_HOST}:{p}")),
            doh_port: guard.doh_port,
            connected_since_epoch_ms: guard.connected_since_epoch_ms,
            tx_bytes,
            rx_bytes,
            last_error: guard.last_error.clone(),
            proxy_notice: guard.proxy_notice.clone(),
            desktop_env: detect_desktop_env(),
            version: APP_VERSION.to_string(),
        }
    }

    pub async fn disconnect_internal(&self) -> EngineStateSnapshot {
        let session = {
            let mut guard = self.inner.lock().await;
            guard.status = ConnectionStatus::Disconnected;
            guard.active_profile_id = None;
            guard.active_profile_name = None;
            guard.socks_port = None;
            guard.doh_port = None;
            guard.connected_since_epoch_ms = None;
            guard.proxy_notice = None;
            guard.session.take()
        };

        if let Some(active) = session {
            match active {
                ActiveSession::Proxy(p) => p.stop().await,
                ActiveSession::Tun(t) => t.stop(&self.doh).await,
            }
            self.push_event("INFO", "TUNEL", "Bağlantı kesildi ve sistem ayarları geri yüklendi.")
                .await;
        }
        self.snapshot().await
    }

    pub async fn connect_internal(
        &self,
        resource_dir: Option<PathBuf>,
        override_profile_id: Option<String>,
    ) -> Result<EngineStateSnapshot, String> {
        // Önce varsa eski oturumu güvenle kapat
        self.disconnect_internal().await;

        let (config, profile) = {
            let mut guard = self.inner.lock().await;
            if let Some(pid) = override_profile_id {
                guard.config.selected_profile_id = pid;
                let _ = save_config(&guard.config);
            }
            let profiles = load_all_profiles(&guard.config);
            let selected = profiles
                .iter()
                .find(|p| p.id == guard.config.selected_profile_id)
                .cloned()
                .or_else(|| profiles.first().cloned())
                .ok_or_else(|| "Kullanılabilir profil bulunamadı.".to_string())?;

            guard.status = ConnectionStatus::Connecting;
            guard.active_mode = guard.config.tunnel_mode;
            guard.active_profile_id = Some(selected.id.clone());
            guard.active_profile_name = Some(selected.name.clone());
            guard.last_error = None;
            guard.proxy_notice = None;
            (guard.config.clone(), selected)
        };

        self.doh.update_config(&config).await;
        let drop_quic = config.drop_quic_override.unwrap_or(profile.udp.drop_quic);
        let res_ref = resource_dir.as_deref();

        let result = match config.tunnel_mode {
            TunnelMode::Proxy => {
                ProxySession::start(
                    &profile,
                    config.routing_mode,
                    &config.bypass_domains,
                    res_ref,
                    self.stderr_log.clone(),
                )
                .await
                .map(|p| {
                    let port = p.socks_port;
                    let notice = p.notice.clone();
                    (ActiveSession::Proxy(p), port, None, notice)
                })
            }
            TunnelMode::Tun => TunSession::start(
                &profile,
                config.routing_mode,
                &config.bypass_domains,
                drop_quic,
                &self.doh,
                res_ref,
                self.stderr_log.clone(),
            )
            .await
            .map(|t| {
                let port = t.socks_port;
                let doh_port = Some(t.doh_port);
                (
                    ActiveSession::Tun(t),
                    port,
                    doh_port,
                    Some("Sistem geneli TUN tüneli ve şifreli DoH aktif.".to_string()),
                )
            }),
        };

        match result {
            Ok((session, socks_port, doh_port, notice)) => {
                {
                    let mut guard = self.inner.lock().await;
                    guard.status = ConnectionStatus::Connected;
                    guard.socks_port = Some(socks_port);
                    guard.doh_port = doh_port;
                    guard.connected_since_epoch_ms = Some(now_epoch_ms());
                    guard.proxy_notice = notice;
                    guard.session = Some(session);
                }
                let mode_label = match config.tunnel_mode {
                    TunnelMode::Proxy => "Root'suz Proxy",
                    TunnelMode::Tun => "Sistem Geneli TUN",
                };
                self.push_event(
                    "OK",
                    "TUNEL",
                    format!("{mode_label} bağlandı ({}) -> {SOCKS_HOST}:{socks_port}", profile.name),
                )
                .await;
                Ok(self.snapshot().await)
            }
            Err(err) => {
                {
                    let mut guard = self.inner.lock().await;
                    guard.status = ConnectionStatus::Error;
                    guard.last_error = Some(err.clone());
                    guard.socks_port = None;
                    guard.doh_port = None;
                    guard.connected_since_epoch_ms = None;
                }
                self.push_event("ERROR", "TUNEL", format!("Bağlantı hatası: {err}"))
                    .await;
                Err(err)
            }
        }
    }

    pub async fn is_connected(&self) -> bool {
        self.inner.lock().await.status == ConnectionStatus::Connected
    }
}

fn resource_dir_of(app: &AppHandle) -> Option<PathBuf> {
    app.path().resource_dir().ok()
}

#[tauri::command]
pub async fn get_app_state(state: State<'_, AppState>) -> Result<InitialAppData, String> {
    let config = state.inner.lock().await.config.clone();
    let profiles = load_all_profiles(&config);
    let targets = default_targets(&config.custom_test_domains);
    let snap = state.snapshot().await;
    let dns_logs = state.dns_monitor.snapshot().await;
    let events = state.inner.lock().await.events.iter().rev().cloned().collect();
    Ok(InitialAppData {
        config,
        state: snap,
        profiles,
        doh_presets: built_in_doh_presets(),
        default_targets: targets,
        dns_logs,
        events,
    })
}

#[tauri::command]
pub async fn get_config(state: State<'_, AppState>) -> Result<AppConfig, String> {
    Ok(state.inner.lock().await.config.clone())
}

#[tauri::command]
pub async fn save_config_cmd(
    state: State<'_, AppState>,
    mut config: AppConfig,
) -> Result<AppConfig, String> {
    if config.selected_dns_preset_id == "custom" && !config.custom_doh_url.trim().is_empty() {
        validate_custom_doh_url(&config.custom_doh_url)?;
        validate_bootstrap_ip(&config.custom_doh_bootstrap_ip)?;
    }
    config.bypass_domains = config
        .bypass_domains
        .iter()
        .filter_map(|d| normalize_domain(d))
        .collect();
    config.custom_test_domains = config
        .custom_test_domains
        .iter()
        .filter_map(|d| normalize_domain(d))
        .collect();
    config.ad_block_whitelist = config
        .ad_block_whitelist
        .iter()
        .filter_map(|d| normalize_domain(d))
        .collect();
    config.ad_block_custom_blocklist = config
        .ad_block_custom_blocklist
        .iter()
        .filter_map(|d| normalize_domain(d))
        .collect();

    let prev_autostart = state.inner.lock().await.config.autostart;
    if prev_autostart != config.autostart {
        set_autostart(config.autostart)?;
    }

    save_config(&config)?;
    state.doh.update_config(&config).await;
    {
        let mut guard = state.inner.lock().await;
        guard.config = config.clone();
        if guard.status != ConnectionStatus::Connected {
            guard.active_mode = config.tunnel_mode;
        }
    }
    state
        .push_event("INFO", "AYAR", "Yapılandırma kaydedildi.")
        .await;
    Ok(config)
}

#[tauri::command]
pub async fn list_profiles(state: State<'_, AppState>) -> Result<Vec<DpiProfile>, String> {
    let config = state.inner.lock().await.config.clone();
    Ok(load_all_profiles(&config))
}

#[tauri::command]
pub async fn save_custom_profile(
    state: State<'_, AppState>,
    mut profile: DpiProfile,
) -> Result<Vec<DpiProfile>, String> {
    if profile.name.trim().is_empty() {
        return Err("Profil adı boş olamaz.".to_string());
    }
    if profile.ciadpi_args.is_empty() {
        return Err("En az bir ciadpi argümanı girilmelidir.".to_string());
    }
    profile.is_custom = true;
    if profile.id.trim().is_empty() || profile.id.starts_with("tr-") {
        profile.id = format!("custom-{}", now_epoch_ms());
    }
    let updated_config = {
        let mut guard = state.inner.lock().await;
        if let Some(existing) = guard
            .config
            .custom_profiles
            .iter_mut()
            .find(|p| p.id == profile.id)
        {
            *existing = profile.clone();
        } else {
            guard.config.custom_profiles.push(profile.clone());
        }
        save_config(&guard.config)?;
        guard.config.clone()
    };
    state
        .push_event("INFO", "PROFIL", format!("Özel profil kaydedildi: {}", profile.name))
        .await;
    Ok(load_all_profiles(&updated_config))
}

#[tauri::command]
pub async fn delete_custom_profile(
    state: State<'_, AppState>,
    profile_id: String,
) -> Result<Vec<DpiProfile>, String> {
    if profile_id.starts_with("tr-") {
        return Err("Varsayılan profiller silinemez.".to_string());
    }
    let updated_config = {
        let mut guard = state.inner.lock().await;
        guard
            .config
            .custom_profiles
            .retain(|p| p.id != profile_id);
        if guard.config.selected_profile_id == profile_id {
            guard.config.selected_profile_id = "tr-genel-1".to_string();
        }
        save_config(&guard.config)?;
        guard.config.clone()
    };
    Ok(load_all_profiles(&updated_config))
}

#[tauri::command]
pub async fn connect(
    app: AppHandle,
    state: State<'_, AppState>,
    profile_id: Option<String>,
) -> Result<EngineStateSnapshot, String> {
    state
        .connect_internal(resource_dir_of(&app), profile_id)
        .await
}

#[tauri::command]
pub async fn disconnect(state: State<'_, AppState>) -> Result<EngineStateSnapshot, String> {
    Ok(state.disconnect_internal().await)
}

#[tauri::command]
pub async fn get_live_stats(state: State<'_, AppState>) -> Result<LiveStatsSnapshot, String> {
    let s = state.snapshot().await;
    Ok(LiveStatsSnapshot {
        status: s.status,
        connected_since_epoch_ms: s.connected_since_epoch_ms,
        tx_bytes: s.tx_bytes,
        rx_bytes: s.rx_bytes,
        socks_address: s.socks_address,
        last_error: s.last_error,
    })
}

#[tauri::command]
pub async fn get_default_test_targets(
    state: State<'_, AppState>,
) -> Result<Vec<ProbeTarget>, String> {
    let custom = state.inner.lock().await.config.custom_test_domains.clone();
    Ok(default_targets(&custom))
}

#[tauri::command]
pub async fn run_quick_test(
    app: AppHandle,
    state: State<'_, AppState>,
    profile_id: Option<String>,
) -> Result<ProfileEvaluation, String> {
    let _guard = state.scan_lock.lock().await;
    let config = state.inner.lock().await.config.clone();
    let profiles = load_all_profiles(&config);
    let target_id = profile_id.unwrap_or(config.selected_profile_id);
    let profile = profiles
        .into_iter()
        .find(|p| p.id == target_id)
        .ok_or_else(|| "Profil bulunamadı.".to_string())?;
    let targets = default_targets(&config.custom_test_domains);
    let eval = evaluate_profile(
        profile,
        targets,
        state.doh.clone(),
        resource_dir_of(&app).as_deref(),
    )
    .await?;
    state.inner.lock().await.last_evaluations = vec![eval.clone()];
    state
        .push_event(
            "INFO",
            "TEST",
            format!(
                "Hızlı test tamamlandı: {} -> {}/{} ({} ms)",
                eval.profile.name, eval.passed_count, eval.total_count, eval.average_latency_ms
            ),
        )
        .await;
    Ok(eval)
}

#[tauri::command]
pub async fn run_strategy_scan(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<Vec<ProfileEvaluation>, String> {
    if state.scan_running.swap(true, Ordering::SeqCst) {
        return Err("Zaten çalışan bir tarama var.".to_string());
    }
    state.scan_cancel.store(false, Ordering::SeqCst);
    let _guard = state.scan_lock.lock().await;

    let config = state.inner.lock().await.config.clone();
    let profiles = load_all_profiles(&config);
    let targets = default_targets(&config.custom_test_domains);
    let res_dir = resource_dir_of(&app);
    let app_emit = app.clone();

    let evals = execute_strategy_scan(
        profiles,
        targets,
        state.doh.clone(),
        res_dir.as_deref(),
        state.scan_cancel.clone(),
        move |evt| {
            let _ = app_emit.emit("scan-progress", evt);
        },
    )
    .await;

    state.scan_running.store(false, Ordering::SeqCst);
    state.inner.lock().await.last_evaluations = evals.clone();
    if let Some(best) = evals.first() {
        state
            .push_event(
                "OK",
                "TARAMA",
                format!(
                    "Strateji taraması bitti. En iyi: {} ({}/{} • {} ms)",
                    best.profile.name, best.passed_count, best.total_count, best.average_latency_ms
                ),
            )
            .await;
    }
    Ok(evals)
}

#[tauri::command]
pub async fn cancel_strategy_scan(state: State<'_, AppState>) -> Result<(), String> {
    state.scan_cancel.store(true, Ordering::SeqCst);
    Ok(())
}

#[tauri::command]
pub async fn get_dns_logs(state: State<'_, AppState>) -> Result<Vec<DnsLogEntry>, String> {
    Ok(state.dns_monitor.snapshot().await)
}

#[tauri::command]
pub async fn clear_dns_logs(state: State<'_, AppState>) -> Result<(), String> {
    state.dns_monitor.clear().await;
    Ok(())
}

#[tauri::command]
pub async fn get_diagnostic_events(
    state: State<'_, AppState>,
) -> Result<Vec<DiagnosticEvent>, String> {
    Ok(state
        .inner
        .lock()
        .await
        .events
        .iter()
        .rev()
        .cloned()
        .collect())
}

#[tauri::command]
pub async fn clear_diagnostic_events(state: State<'_, AppState>) -> Result<(), String> {
    state.inner.lock().await.events.clear();
    Ok(())
}

#[tauri::command]
pub async fn generate_bug_report(
    app: AppHandle,
    state: State<'_, AppState>,
) -> Result<BugReportResult, String> {
    let snap = state.snapshot().await;
    let (config, events, evaluations) = {
        let guard = state.inner.lock().await;
        (
            guard.config.clone(),
            guard.events.iter().rev().cloned().collect::<Vec<_>>(),
            guard.last_evaluations.clone(),
        )
    };
    let profiles = load_all_profiles(&config);
    let active_profile = profiles
        .iter()
        .find(|p| p.id == config.selected_profile_id);
    let dns_logs = state.dns_monitor.snapshot().await;
    let stderr_lines: Vec<String> = state.stderr_log.lock().await.iter().cloned().collect();
    let res_dir = resource_dir_of(&app);
    let (system_info, ciadpi_tail, hev_tail) = collect_system_info(res_dir.as_deref());

    let text = build_bug_report(
        &config,
        &snap,
        active_profile,
        &system_info,
        &evaluations,
        &dns_logs,
        &events,
        &stderr_lines,
        &ciadpi_tail,
        &hev_tail,
    );
    let saved_path = save_bug_report_to_disk(&text);
    Ok(BugReportResult { text, saved_path })
}

#[tauri::command]
pub async fn open_releases_page() -> Result<(), String> {
    #[cfg(target_os = "linux")]
    {
        std::process::Command::new("xdg-open")
            .arg(RELEASES_URL)
            .spawn()
            .map_err(|e| format!("Tarayıcı açılamadı: {e}"))?;
        Ok(())
    }
    #[cfg(target_os = "windows")]
    {
        std::process::Command::new("cmd")
            .args(["/C", "start", "", RELEASES_URL])
            .spawn()
            .map_err(|e| format!("Tarayıcı açılamadı: {e}"))?;
        Ok(())
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .arg(RELEASES_URL)
            .spawn()
            .map_err(|e| format!("Tarayıcı açılamadı: {e}"))?;
        Ok(())
    }
}

pub async fn should_minimize_to_tray(state: &AppState) -> bool {
    state.inner.lock().await.config.minimize_to_tray
}
