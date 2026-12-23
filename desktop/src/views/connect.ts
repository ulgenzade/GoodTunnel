import {
  escapeHtml,
  formatBytes,
  formatDuration,
  type AppConfig,
  type DohPresetInfo,
  type DpiProfile,
  type EngineStateSnapshot,
  type TunnelMode,
} from "../api";

export interface ConnectViewHandlers {
  onToggleConnect: () => void;
  onModeChange: (mode: TunnelMode) => void;
  onProfileChange: (profileId: string) => void;
  onDnsChange: (presetId: string) => void;
  onDropQuicChange: (val: boolean) => void;
  onCopyText: (text: string, label: string) => void;
  onGenerateBugReport: () => void;
}

export function renderConnectView(
  container: HTMLElement,
  config: AppConfig,
  state: EngineStateSnapshot,
  profiles: DpiProfile[],
  dohPresets: DohPresetInfo[],
  handlers: ConnectViewHandlers
) {
  const isConnected = state.status === "connected";
  const isConnecting = state.status === "connecting";
  const activeProfile =
    profiles.find((p) => p.id === config.selectedProfileId) ?? profiles[0];
  const dropQuic =
    config.dropQuicOverride !== null
      ? config.dropQuicOverride
      : activeProfile?.udp.dropQuic ?? false;

  const statusText = isConnected
    ? state.mode === "tun"
      ? "TUN Tüneli Aktif"
      : "Yerel Proxy Aktif"
    : isConnecting
      ? "Bağlanıyor..."
      : state.status === "error"
        ? "Bağlantı Hatası"
        : "Bağlı Değil";

  const btnLabel = isConnected ? "KES" : isConnecting ? "BEKLE" : "BAĞLAN";
  const socksUri = state.socksAddress ? `socks5h://${state.socksAddress}` : null;

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">Bağlantı</h1>
        <p class="page-subtitle">Yerel DPI aşım ve şifreli DNS kontrol merkezi</p>
      </div>
      <span class="badge">${escapeHtml(state.desktopEnv)}</span>
    </div>

    ${
      state.lastError
        ? `<div class="banner error row-between">
             <span>${escapeHtml(state.lastError)}</span>
             <button id="btn-error-report" class="btn btn-sm btn-danger">Hata Raporu Al</button>
           </div>`
        : ""
    }

    <div class="connect-hero">
      <button id="btn-power" class="power-btn ${isConnected ? "connected" : isConnecting ? "connecting" : ""}" ${isConnecting ? "disabled" : ""}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>
          ${isConnected ? '<path d="m9 12 2 2 4-4"/>' : '<path d="M12 8v4"/><path d="M12 16h.01"/>'}
        </svg>
        <span class="power-label">${btnLabel}</span>
      </button>

      <div style="text-align:center;">
        <div class="hero-status-text">${escapeHtml(statusText)}</div>
        ${
          isConnected
            ? `<div id="live-timer" class="hero-timer">${formatDuration(state.connectedSinceEpochMs)}</div>`
            : `<div class="muted" style="margin-top:4px;">${escapeHtml(activeProfile?.name ?? "Profil seçin")}</div>`
        }
      </div>

      ${
        isConnected && socksUri
          ? `<button id="btn-copy-socks" class="copy-pill" title="Panoya kopyala">
               <span>SOCKS5:</span>
               <strong>${escapeHtml(socksUri)}</strong>
               <span class="muted">Kopyala</span>
             </button>`
          : ""
      }

      ${
        isConnected && state.mode === "tun"
          ? `<div class="stats-row">
               <div class="stat-box">
                 <div class="stat-label">Yükleme (TX)</div>
                 <div id="live-tx" class="stat-value">${formatBytes(state.txBytes)}</div>
               </div>
               <div class="stat-box">
                 <div class="stat-label">İndirme (RX)</div>
                 <div id="live-rx" class="stat-value">${formatBytes(state.rxBytes)}</div>
               </div>
               <div class="stat-box">
                 <div class="stat-label">Yerel DoH</div>
                 <div class="stat-value">:${state.dohPort ?? "-"}</div>
               </div>
             </div>`
          : ""
      }
    </div>

    ${
      state.proxyNotice && isConnected
        ? `<div class="banner ok">${escapeHtml(state.proxyNotice)}</div>`
        : ""
    }

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">Trafik Yönlendirme Modu</div>
          <div class="card-desc">
            ${
              config.tunnelMode === "tun"
                ? "Tüm uygulama ve oyunları yakalar. Başlangıçta polkit (pkexec) şifresi ister."
                : "Root/şifre gerektirmez. Masaüstü sistem SOCKS5 vekilini otomatik ayarlar."
            }
          </div>
        </div>
      </div>
      <div class="segmented">
        <button id="mode-proxy" class="seg-btn ${config.tunnelMode === "proxy" ? "active" : ""}">
          Root'suz Proxy
        </button>
        <button id="mode-tun" class="seg-btn ${config.tunnelMode === "tun" ? "active" : ""}">
          Sistem Geneli TUN
        </button>
      </div>
    </div>

    <div class="grid-2">
      <div class="card">
        <div class="field">
          <label for="sel-profile">Aktif DPI Profili</label>
          <select id="sel-profile">
            ${profiles
              .map(
                (p) =>
                  `<option value="${escapeHtml(p.id)}" ${p.id === config.selectedProfileId ? "selected" : ""}>${escapeHtml(p.name)}</option>`
              )
              .join("")}
          </select>
        </div>
        <div class="card-desc">${escapeHtml(activeProfile?.description ?? "")}</div>
      </div>

      <div class="card">
        <div class="field">
          <label for="sel-dns">Şifreli DNS (DoH)</label>
          <select id="sel-dns">
            ${dohPresets
              .map(
                (d) =>
                  `<option value="${escapeHtml(d.id)}" ${d.id === config.selectedDnsPresetId ? "selected" : ""}>${escapeHtml(d.name)}</option>`
              )
              .join("")}
          </select>
        </div>
        <div class="switch-row">
          <div>
            <div style="font-size:12.5px;font-weight:500;">QUIC (UDP/443) Engelle</div>
            <div class="muted">TUN modunda bazı sitelerin hızlı HTTP/2 bağlantısına düşmesini sağlar</div>
          </div>
          <input id="chk-quic" class="toggle" type="checkbox" ${dropQuic ? "checked" : ""} />
        </div>
      </div>
    </div>
  `;

  container.querySelector("#btn-power")?.addEventListener("click", handlers.onToggleConnect);
  container.querySelector("#btn-error-report")?.addEventListener("click", handlers.onGenerateBugReport);
  container.querySelector("#mode-proxy")?.addEventListener("click", () => handlers.onModeChange("proxy"));
  container.querySelector("#mode-tun")?.addEventListener("click", () => handlers.onModeChange("tun"));
  container.querySelector("#sel-profile")?.addEventListener("change", (e) => {
    handlers.onProfileChange((e.target as HTMLSelectElement).value);
  });
  container.querySelector("#sel-dns")?.addEventListener("change", (e) => {
    handlers.onDnsChange((e.target as HTMLSelectElement).value);
  });
  container.querySelector("#chk-quic")?.addEventListener("change", (e) => {
    handlers.onDropQuicChange((e.target as HTMLInputElement).checked);
  });
  if (socksUri) {
    container.querySelector("#btn-copy-socks")?.addEventListener("click", () => {
      handlers.onCopyText(socksUri, "SOCKS5 adresi kopyalandı");
    });
  }
}
