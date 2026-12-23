import { invoke } from "@tauri-apps/api/core";
import { listen, type UnlistenFn } from "@tauri-apps/api/event";

export type TunnelMode = "proxy" | "tun";
export type DpiRoutingMode = "allExceptBypass" | "onlyTargetDomains";
export type ConnectionStatus = "disconnected" | "connecting" | "connected" | "error";

export interface UdpConfig {
  mode: string;
  dropQuic: boolean;
}

export interface DnsConfig {
  type: string;
  server: string;
  endpoint: string;
  bootstrapIp: string;
}

export interface DpiProfile {
  schemaVersion: number;
  id: string;
  name: string;
  description: string;
  ciadpiArgs: string[];
  udp: UdpConfig;
  dns: DnsConfig;
  tags: string[];
  verifiedOn: string[];
  isCustom: boolean;
}

export interface DohPresetInfo {
  id: string;
  name: string;
  endpoint: string;
  bootstrapIp: string;
  failoverId: string | null;
}

export interface AppConfig {
  selectedProfileId: string;
  tunnelMode: TunnelMode;
  selectedDnsPresetId: string;
  customDohUrl: string;
  customDohBootstrapIp: string;
  dropQuicOverride: boolean | null;
  routingMode: DpiRoutingMode;
  bypassDomains: string[];
  customProfiles: DpiProfile[];
  customTestDomains: string[];
  adBlockEnabled: boolean;
  adBlockWhitelist: string[];
  adBlockCustomBlocklist: string[];
  minimizeToTray: boolean;
  autostart: boolean;
}

export interface EngineStateSnapshot {
  status: ConnectionStatus;
  mode: TunnelMode;
  activeProfileId: string | null;
  activeProfileName: string | null;
  socksAddress: string | null;
  dohPort: number | null;
  connectedSinceEpochMs: number | null;
  txBytes: number;
  rxBytes: number;
  lastError: string | null;
  proxyNotice: string | null;
  desktopEnv: string;
  version: string;
}

export interface ProbeTarget {
  host: string;
  port: number;
  category: string;
  requiresUdp: boolean;
  isCustom: boolean;
}

export interface TargetProbeResult {
  target: ProbeTarget;
  reachable: boolean;
  latencyMs: number;
  httpStatusCode: number | null;
  errorSummary: string | null;
  errorCode: string | null;
}

export interface ProfileEvaluation {
  profile: DpiProfile;
  passedCount: number;
  totalCount: number;
  successPercent: number;
  averageLatencyMs: number;
  targetResults: TargetProbeResult[];
}

export interface ScanProgressEvent {
  currentProfileIndex: number;
  totalProfiles: number;
  currentProfileName: string;
  completedEvaluations: ProfileEvaluation[];
  finished: boolean;
  cancelled: boolean;
}

export interface DnsLogEntry {
  timestampMs: number;
  domain: string;
  qtype: string;
  action: string;
  latencyMs: number;
}

export interface DiagnosticEvent {
  timestampMs: number;
  level: string;
  category: string;
  message: string;
}

export interface LiveStatsSnapshot {
  status: ConnectionStatus;
  connectedSinceEpochMs: number | null;
  txBytes: number;
  rxBytes: number;
  socksAddress: string | null;
  lastError: string | null;
}

export interface BugReportResult {
  text: string;
  savedPath: string | null;
}

export interface InitialAppData {
  config: AppConfig;
  state: EngineStateSnapshot;
  profiles: DpiProfile[];
  dohPresets: DohPresetInfo[];
  defaultTargets: ProbeTarget[];
  dnsLogs: DnsLogEntry[];
  events: DiagnosticEvent[];
}

export const api = {
  getAppState: () => invoke<InitialAppData>("get_app_state"),
  saveConfig: (config: AppConfig) => invoke<AppConfig>("save_config_cmd", { config }),
  listProfiles: () => invoke<DpiProfile[]>("list_profiles"),
  saveCustomProfile: (profile: DpiProfile) =>
    invoke<DpiProfile[]>("save_custom_profile", { profile }),
  deleteCustomProfile: (profileId: string) =>
    invoke<DpiProfile[]>("delete_custom_profile", { profileId }),
  connect: (profileId?: string) =>
    invoke<EngineStateSnapshot>("connect", { profileId: profileId ?? null }),
  disconnect: () => invoke<EngineStateSnapshot>("disconnect"),
  getLiveStats: () => invoke<LiveStatsSnapshot>("get_live_stats"),
  getDefaultTestTargets: () => invoke<ProbeTarget[]>("get_default_test_targets"),
  runQuickTest: (profileId?: string) =>
    invoke<ProfileEvaluation>("run_quick_test", { profileId: profileId ?? null }),
  runStrategyScan: () => invoke<ProfileEvaluation[]>("run_strategy_scan"),
  cancelStrategyScan: () => invoke<void>("cancel_strategy_scan"),
  getDnsLogs: () => invoke<DnsLogEntry[]>("get_dns_logs"),
  clearDnsLogs: () => invoke<void>("clear_dns_logs"),
  getDiagnosticEvents: () => invoke<DiagnosticEvent[]>("get_diagnostic_events"),
  clearDiagnosticEvents: () => invoke<void>("clear_diagnostic_events"),
  generateBugReport: () => invoke<BugReportResult>("generate_bug_report"),
  openReleasesPage: () => invoke<void>("open_releases_page"),
  onScanProgress: (handler: (evt: ScanProgressEvent) => void): Promise<UnlistenFn> =>
    listen<ScanProgressEvent>("scan-progress", (event) => handler(event.payload)),
};

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

export function formatDuration(startMs: number | null): string {
  if (!startMs) return "00:00:00";
  const totalSec = Math.max(0, Math.floor((Date.now() - startMs) / 1000));
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  return [h, m, s].map((v) => String(v).padStart(2, "0")).join(":");
}

export function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function formatTime(ms: number): string {
  const d = new Date(ms);
  return d.toLocaleTimeString("tr-TR", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
}
