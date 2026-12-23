pub mod config;
pub mod doh;
pub mod engine;
pub mod models;
pub mod prober;
pub mod proxy_engine;
pub mod report;
pub mod sidecar;
pub mod system_proxy;
pub mod tray;
pub mod tun_engine;

use engine::AppState;
use tauri::{Manager, RunEvent, WindowEvent};

pub fn run() {
    #[allow(deprecated)]
    let _ = rustls::crypto::ring::default_provider().install_default();
    let state = AppState::new();

    let app = tauri::Builder::default()
        .manage(state)
        .setup(|app| {
            let _ = tray::setup_tray(app.handle());
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                let state = window.app_handle().state::<AppState>();
                let minimize = tauri::async_runtime::block_on(engine::should_minimize_to_tray(&state));
                if minimize {
                    api.prevent_close();
                    let _ = window.hide();
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            engine::get_app_state,
            engine::get_config,
            engine::save_config_cmd,
            engine::list_profiles,
            engine::save_custom_profile,
            engine::delete_custom_profile,
            engine::connect,
            engine::disconnect,
            engine::get_live_stats,
            engine::get_default_test_targets,
            engine::run_quick_test,
            engine::run_strategy_scan,
            engine::cancel_strategy_scan,
            engine::get_dns_logs,
            engine::clear_dns_logs,
            engine::get_diagnostic_events,
            engine::clear_diagnostic_events,
            engine::generate_bug_report,
            engine::open_releases_page,
        ])
        .build(tauri::generate_context!())
        .expect("GoodTunnel masaüstü uygulaması başlatılamadı");

    app.run(|app_handle, event| {
        if let RunEvent::Exit = event {
            let state = app_handle.state::<AppState>();
            tauri::async_runtime::block_on(state.disconnect_internal());
        }
    });
}
