use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UdpConfig {
    #[serde(default = "default_udp_mode")]
    pub mode: String,
    #[serde(default)]
    pub drop_quic: bool,
}

fn default_udp_mode() -> String {
    "udp".to_string()
}

impl Default for UdpConfig {
    fn default() -> Self {
        Self {
            mode: default_udp_mode(),
            drop_quic: false,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DnsConfig {
    #[serde(rename = "type", default = "default_dns_type")]
    pub dns_type: String,
    #[serde(default = "default_dns_server")]
    pub server: String,
    #[serde(default = "default_dns_endpoint")]
    pub endpoint: String,
    #[serde(default = "default_dns_bootstrap")]
    pub bootstrap_ip: String,
}

fn default_dns_type() -> String {
    "doh".to_string()
}

fn default_dns_server() -> String {
    "cloudflare".to_string()
}

fn default_dns_endpoint() -> String {
    "https://1.1.1.1/dns-query".to_string()
}

fn default_dns_bootstrap() -> String {
    "1.1.1.1".to_string()
}

impl Default for DnsConfig {
    fn default() -> Self {
        Self {
            dns_type: default_dns_type(),
            server: default_dns_server(),
            endpoint: default_dns_endpoint(),
            bootstrap_ip: default_dns_bootstrap(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DpiProfile {
    #[serde(default = "default_schema_version")]
    pub schema_version: u32,
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub ciadpi_args: Vec<String>,
    #[serde(default)]
    pub udp: UdpConfig,
    #[serde(default)]
    pub dns: DnsConfig,
    #[serde(default)]
    pub tags: Vec<String>,
    #[serde(default)]
    pub verified_on: Vec<String>,
    #[serde(default)]
    pub is_custom: bool,
}

fn default_schema_version() -> u32 {
    1
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub enum TunnelMode {
    #[default]
    Proxy,
    Tun,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub enum DpiRoutingMode {
    #[default]
    AllExceptBypass,
    OnlyTargetDomains,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "camelCase")]
pub enum ConnectionStatus {
    #[default]
    Disconnected,
    Connecting,
    Connected,
    Error,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct DohPresetInfo {
    pub id: String,
    pub name: String,
    pub endpoint: String,
    pub bootstrap_ip: String,
    pub failover_id: Option<String>,
}

pub fn built_in_doh_presets() -> Vec<DohPresetInfo> {
    vec![
        DohPresetInfo {
            id: "cloudflare".to_string(),
            name: "Cloudflare (1.1.1.1)".to_string(),
            endpoint: "https://cloudflare-dns.com/dns-query".to_string(),
            bootstrap_ip: "1.1.1.1".to_string(),
            failover_id: Some("google".to_string()),
        },
        DohPresetInfo {
            id: "google".to_string(),
            name: "Google DNS (8.8.8.8)".to_string(),
            endpoint: "https://dns.google/dns-query".to_string(),
            bootstrap_ip: "8.8.8.8".to_string(),
            failover_id: Some("cloudflare".to_string()),
        },
        DohPresetInfo {
            id: "quad9".to_string(),
            name: "Quad9 (9.9.9.9)".to_string(),
            endpoint: "https://dns.quad9.net/dns-query".to_string(),
            bootstrap_ip: "9.9.9.9".to_string(),
            failover_id: None,
        },
        DohPresetInfo {
            id: "adguard".to_string(),
            name: "AdGuard DNS".to_string(),
            endpoint: "https://dns.adguard-dns.com/dns-query".to_string(),
            bootstrap_ip: "94.140.14.14".to_string(),
            failover_id: None,
        },
        DohPresetInfo {
            id: "mullvad".to_string(),
            name: "Mullvad DNS".to_string(),
            endpoint: "https://dns.mullvad.net/dns-query".to_string(),
            bootstrap_ip: "194.242.2.2".to_string(),
            failover_id: None,
        },
        DohPresetInfo {
            id: "controld".to_string(),
            name: "Control D".to_string(),
            endpoint: "https://freedns.controld.com/p0".to_string(),
            bootstrap_ip: "76.76.2.0".to_string(),
            failover_id: None,
        },
        DohPresetInfo {
            id: "custom".to_string(),
            name: "Özel DoH".to_string(),
            endpoint: String::new(),
            bootstrap_ip: String::new(),
            failover_id: None,
        },
    ]
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct AppConfig {
    pub selected_profile_id: String,
    pub tunnel_mode: TunnelMode,
    pub selected_dns_preset_id: String,
    pub custom_doh_url: String,
    pub custom_doh_bootstrap_ip: String,
    pub drop_quic_override: Option<bool>,
    pub routing_mode: DpiRoutingMode,
    pub bypass_domains: Vec<String>,
    pub custom_profiles: Vec<DpiProfile>,
    pub custom_test_domains: Vec<String>,
    pub ad_block_enabled: bool,
    pub ad_block_whitelist: Vec<String>,
    pub ad_block_custom_blocklist: Vec<String>,
    pub minimize_to_tray: bool,
    pub autostart: bool,
}

impl Default for AppConfig {
    fn default() -> Self {
        Self {
            selected_profile_id: "tr-genel-1".to_string(),
            tunnel_mode: TunnelMode::Proxy,
            selected_dns_preset_id: "cloudflare".to_string(),
            custom_doh_url: String::new(),
            custom_doh_bootstrap_ip: String::new(),
            drop_quic_override: None,
            routing_mode: DpiRoutingMode::AllExceptBypass,
            bypass_domains: Vec::new(),
            custom_profiles: Vec::new(),
            custom_test_domains: Vec::new(),
            ad_block_enabled: false,
            ad_block_whitelist: Vec::new(),
            ad_block_custom_blocklist: Vec::new(),
            minimize_to_tray: true,
            autostart: false,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EngineStateSnapshot {
    pub status: ConnectionStatus,
    pub mode: TunnelMode,
    pub active_profile_id: Option<String>,
    pub active_profile_name: Option<String>,
    pub socks_address: Option<String>,
    pub doh_port: Option<u16>,
    pub connected_since_epoch_ms: Option<u64>,
    pub tx_bytes: u64,
    pub rx_bytes: u64,
    pub last_error: Option<String>,
    pub proxy_notice: Option<String>,
    pub desktop_env: String,
    pub version: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProbeTarget {
    pub host: String,
    pub port: u16,
    pub category: String,
    pub requires_udp: bool,
    pub is_custom: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TargetProbeResult {
    pub target: ProbeTarget,
    pub reachable: bool,
    pub latency_ms: u64,
    pub http_status_code: Option<u16>,
    pub error_summary: Option<String>,
    pub error_code: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfileEvaluation {
    pub profile: DpiProfile,
    pub passed_count: usize,
    pub total_count: usize,
    pub success_percent: u8,
    pub average_latency_ms: u64,
    pub target_results: Vec<TargetProbeResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ScanProgressEvent {
    pub current_profile_index: usize,
    pub total_profiles: usize,
    pub current_profile_name: String,
    pub completed_evaluations: Vec<ProfileEvaluation>,
    pub finished: bool,
    pub cancelled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DnsLogEntry {
    pub timestamp_ms: u64,
    pub domain: String,
    pub qtype: String,
    pub action: String,
    pub latency_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DiagnosticEvent {
    pub timestamp_ms: u64,
    pub level: String,
    pub category: String,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LiveStatsSnapshot {
    pub status: ConnectionStatus,
    pub connected_since_epoch_ms: Option<u64>,
    pub tx_bytes: u64,
    pub rx_bytes: u64,
    pub socks_address: Option<String>,
    pub last_error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InitialAppData {
    pub config: AppConfig,
    pub state: EngineStateSnapshot,
    pub profiles: Vec<DpiProfile>,
    pub doh_presets: Vec<DohPresetInfo>,
    pub default_targets: Vec<ProbeTarget>,
    pub dns_logs: Vec<DnsLogEntry>,
    pub events: Vec<DiagnosticEvent>,
}
