import "./styles.css";
import {
  api,
  escapeHtml,
  formatBytes,
  formatDuration,
  type AppConfig,
  type DiagnosticEvent,
  type DnsLogEntry,
  type DohPresetInfo,
  type DpiProfile,
  type EngineStateSnapshot,
  type ProbeTarget,
} from "./api";
import { renderConnectView } from "./views/connect";
import { renderProfilesView } from "./views/profiles";
import { renderDiagnosticsView, type DiagnosticsViewState } from "./views/diagnostics";
import { renderSettingsView } from "./views/settings";

type TabId = "connect" | "profiles" | "diagnostics" | "settings";

let activeTab: TabId = "connect";
let config: AppConfig;
let state: EngineStateSnapshot;
let profiles: DpiProfile[] = [];
let dohPresets: DohPresetInfo[] = [];
let targets: ProbeTarget[] = [];
let dnsLogs: DnsLogEntry[] = [];
let events: DiagnosticEvent[] = [];

const diagState: DiagnosticsViewState = {
  scanning: false,
  quickTesting: false,
  scanProgress: null,
  evaluations: [],
  showTargets: false,
  lastReportText: null,
  lastReportPath: null,
};

let autoConnectAfterScan = false;
let toastTimer: number | null = null;

function showToast(message: string) {
  document.querySelector(".toast")?.remove();
  const el = document.createElement("div");
  el.className = "toast";
  el.textContent = message;
  document.body.appendChild(el);
  if (toastTimer) window.clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => el.remove(), 2600);
}

async function copyText(text: string, label: string) {
  try {
    await navigator.clipboard.writeText(text);
    showToast(label);
  } catch {
    showToast("Panoya kopyalanamadı");
  }
}

async function handleGenerateBugReport() {
  try {
    const res = await api.generateBugReport();
    diagState.lastReportText = res.text;
    diagState.lastReportPath = res.savedPath;
    try {
      await navigator.clipboard.writeText(res.text);
      showToast(
        res.savedPath
          ? "Hata raporu kopyalandı ve masaüstüne kaydedildi"
          : "Hata raporu panoya kopyalandı"
      );
    } catch {
      showToast(
        res.savedPath
          ? "Hata raporu masaüstüne kaydedildi"
          : "Hata raporu oluşturuldu"
      );
    }
    render();
  } catch (err) {
    showToast(`Rapor hatası: ${String(err)}`);
  }
}

async function persistConfig(patch: Partial<AppConfig>, toastMsg?: string) {
  try {
    const next = { ...config, ...patch };
    config = await api.saveConfig(next);
    targets = await api.getDefaultTestTargets();
    if (toastMsg) showToast(toastMsg);
    render();
  } catch (err) {
    showToast(`Hata: ${String(err)}`);
  }
}

async function handleToggleConnect() {
  if (state.status === "connected") {
    state = await api.disconnect();
    showToast("Bağlantı kesildi");
    render();
    return;
  }
  state = { ...state, status: "connecting", lastError: null };
  render();
  try {
    state = await api.connect(config.selectedProfileId);
    showToast("Bağlandı");
  } catch (err) {
    state = { ...state, status: "error", lastError: String(err) };
    showToast("Bağlantı kurulamadı");
  }
  events = await api.getDiagnosticEvents();
  render();
}

async function connectSpecificProfile(profileId: string) {
  config = await api.saveConfig({ ...config, selectedProfileId: profileId });
  activeTab = "connect";
  state = { ...state, status: "connecting", lastError: null };
  render();
  try {
    state = await api.connect(profileId);
    showToast("Profil ile bağlandı");
  } catch (err) {
    state = { ...state, status: "error", lastError: String(err) };
  }
  events = await api.getDiagnosticEvents();
  render();
}

function renderSidebarStatus(): string {
  const cls =
    state.status === "connected"
      ? "connected"
      : state.status === "connecting"
        ? "connecting"
        : state.status === "error"
          ? "error"
          : "";
  const txt =
    state.status === "connected"
      ? state.mode === "tun"
        ? "TUN Bağlı"
        : "Proxy Bağlı"
      : state.status === "connecting"
        ? "Bağlanıyor"
        : state.status === "error"
          ? "Hata"
          : "Hazır";
  return `<span class="status-pill ${cls}"><span class="status-dot"></span>${txt}</span>`;
}

function render() {
  const root = document.getElementById("app");
  if (!root || !config || !state) return;

  root.innerHTML = `
    <div class="app-shell">
      <aside class="sidebar">
        <div class="brand">
          <div class="brand-mark">GT</div>
          <div>
            <div class="brand-name">GoodTunnel</div>
            <div class="brand-sub">Linux Masaüstü</div>
          </div>
        </div>

        <nav class="nav-list">
          <button class="nav-item ${activeTab === "connect" ? "active" : ""}" data-tab="connect">
            <span class="nav-icon">⛨</span> Bağlan
          </button>
          <button class="nav-item ${activeTab === "profiles" ? "active" : ""}" data-tab="profiles">
            <span class="nav-icon">≡</span> Profiller
          </button>
          <button class="nav-item ${activeTab === "diagnostics" ? "active" : ""}" data-tab="diagnostics">
            <span class="nav-icon">∿</span> Tanılama
          </button>
          <button class="nav-item ${activeTab === "settings" ? "active" : ""}" data-tab="settings">
            <span class="nav-icon">⚙</span> Ayarlar
          </button>
        </nav>

        <div class="sidebar-footer">
          <div id="sidebar-status">${renderSidebarStatus()}</div>
          <div class="meta-line">v${escapeHtml(state.version)} • ${state.mode === "tun" ? "TUN" : "PROXY"}</div>
          <button id="btn-sidebar-report" class="btn btn-sm" style="margin-top:4px;width:100%;">Hata Raporu Al</button>
        </div>
      </aside>

      <main class="main-area" id="main-view"></main>
    </div>
  `;

  root.querySelectorAll<HTMLButtonElement>("[data-tab]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      activeTab = btn.dataset.tab as TabId;
      if (activeTab === "diagnostics") {
        dnsLogs = await api.getDnsLogs();
        events = await api.getDiagnosticEvents();
      }
      render();
    });
  });

  root.querySelector("#btn-sidebar-report")?.addEventListener("click", () => {
    void handleGenerateBugReport();
  });

  const main = root.querySelector("#main-view") as HTMLElement;
  if (activeTab === "connect") {
    renderConnectView(main, config, state, profiles, dohPresets, {
      onToggleConnect: handleToggleConnect,
      onModeChange: (mode) => {
        if (state.status === "connected") {
          showToast("Mod değiştirmek için önce bağlantıyı kesin");
          return;
        }
        state = { ...state, mode };
        void persistConfig({ tunnelMode: mode });
      },
      onProfileChange: (selectedProfileId) => void persistConfig({ selectedProfileId }),
      onDnsChange: (selectedDnsPresetId) =>
        void persistConfig({ selectedDnsPresetId }, "DNS sağlayıcısı güncellendi"),
      onDropQuicChange: (val) =>
        void persistConfig({ dropQuicOverride: val }, "QUIC ayarı güncellendi"),
      onCopyText: copyText,
      onGenerateBugReport: () => void handleGenerateBugReport(),
    });
  } else if (activeTab === "profiles") {
    renderProfilesView(main, config, profiles, {
      onSelectProfile: (id) => void persistConfig({ selectedProfileId: id }, "Profil seçildi"),
      onSelectAndConnect: (id) => void connectSpecificProfile(id),
      onSaveCustomProfile: async (profile) => {
        try {
          profiles = await api.saveCustomProfile(profile);
          showToast("Özel profil kaydedildi");
          render();
        } catch (err) {
          showToast(`Hata: ${String(err)}`);
        }
      },
      onDeleteCustomProfile: async (profileId) => {
        try {
          profiles = await api.deleteCustomProfile(profileId);
          showToast("Özel profil silindi");
          render();
        } catch (err) {
          showToast(`Hata: ${String(err)}`);
        }
      },
      onRoutingSave: (routingMode, bypassDomains) =>
        void persistConfig({ routingMode, bypassDomains }, "Yönlendirme kuralları kaydedildi"),
    });
  } else if (activeTab === "diagnostics") {
    renderDiagnosticsView(main, config, targets, dnsLogs, events, diagState, {
      onQuickTest: async () => {
        diagState.quickTesting = true;
        render();
        try {
          const evalRes = await api.runQuickTest(config.selectedProfileId);
          diagState.evaluations = [evalRes];
          showToast(`Test bitti: ${evalRes.passedCount}/${evalRes.totalCount}`);
        } catch (err) {
          showToast(`Test hatası: ${String(err)}`);
        } finally {
          diagState.quickTesting = false;
          events = await api.getDiagnosticEvents();
          dnsLogs = await api.getDnsLogs();
          render();
        }
      },
      onStartScan: async (autoConnect) => {
        autoConnectAfterScan = autoConnect;
        diagState.scanning = true;
        diagState.evaluations = [];
        diagState.scanProgress = null;
        render();
        try {
          const results = await api.runStrategyScan();
          diagState.evaluations = results;
          if (autoConnectAfterScan && results.length > 0 && results[0].passedCount > 0) {
            diagState.scanning = false;
            await connectSpecificProfile(results[0].profile.id);
            return;
          }
        } catch (err) {
          showToast(`Tarama hatası: ${String(err)}`);
        } finally {
          diagState.scanning = false;
          autoConnectAfterScan = false;
          events = await api.getDiagnosticEvents();
          dnsLogs = await api.getDnsLogs();
          render();
        }
      },
      onCancelScan: () => void api.cancelStrategyScan(),
      onToggleTargets: () => {
        diagState.showTargets = !diagState.showTargets;
        render();
      },
      onAddCustomTarget: (domain) => {
        const next = Array.from(new Set([...config.customTestDomains, domain]));
        void persistConfig({ customTestDomains: next }, "Test sitesi eklendi");
      },
      onRemoveCustomTarget: (domain) => {
        const next = config.customTestDomains.filter((d) => d !== domain);
        void persistConfig({ customTestDomains: next }, "Test sitesi kaldırıldı");
      },
      onSelectProfile: (id) => void persistConfig({ selectedProfileId: id }, "Profil seçildi"),
      onConnectProfile: (id) => void connectSpecificProfile(id),
      onClearDnsLogs: async () => {
        await api.clearDnsLogs();
        dnsLogs = [];
        render();
      },
      onClearEvents: async () => {
        await api.clearDiagnosticEvents();
        events = [];
        render();
      },
      onCopyEvents: () => {
        const txt = events
          .map((e) => `[${e.level}] ${e.category}: ${e.message}`)
          .join("\n");
        void copyText(txt, "Olay günlüğü kopyalandı");
      },
      onGenerateBugReport: () => void handleGenerateBugReport(),
    });
  } else {
    renderSettingsView(main, config, dohPresets, state.version, {
      onSaveSettings: (patch) => void persistConfig(patch, "Ayarlar kaydedildi"),
      onOpenReleases: () => void api.openReleasesPage(),
    });
  }
}

async function bootstrap() {
  const data = await api.getAppState();
  config = data.config;
  state = data.state;
  profiles = data.profiles;
  dohPresets = data.dohPresets;
  targets = data.defaultTargets;
  dnsLogs = data.dnsLogs;
  events = data.events;

  await api.onScanProgress((evt) => {
    diagState.scanProgress = evt;
    diagState.evaluations = evt.completedEvaluations;
    if (evt.finished) {
      diagState.scanning = false;
    }
    if (activeTab === "diagnostics") {
      render();
    }
  });

  window.setInterval(async () => {
    if (!state) return;
    if (state.status === "connected") {
      try {
        const live = await api.getLiveStats();
        state.txBytes = live.txBytes;
        state.rxBytes = live.rxBytes;
        state.connectedSinceEpochMs = live.connectedSinceEpochMs;
        if (live.status !== state.status) {
          state.status = live.status;
          state.lastError = live.lastError;
          render();
          return;
        }
        const timerEl = document.getElementById("live-timer");
        if (timerEl) timerEl.textContent = formatDuration(state.connectedSinceEpochMs);
        const txEl = document.getElementById("live-tx");
        if (txEl) txEl.textContent = formatBytes(state.txBytes);
        const rxEl = document.getElementById("live-rx");
        if (rxEl) rxEl.textContent = formatBytes(state.rxBytes);
      } catch {
        // ignore transient poll error
      }
    }
  }, 1000);

  render();
}

void bootstrap();
