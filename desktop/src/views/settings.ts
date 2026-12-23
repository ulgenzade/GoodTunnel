import { escapeHtml, type AppConfig, type DohPresetInfo } from "../api";

export interface SettingsViewHandlers {
  onSaveSettings: (patch: Partial<AppConfig>) => void;
  onOpenReleases: () => void;
}

export function renderSettingsView(
  container: HTMLElement,
  config: AppConfig,
  dohPresets: DohPresetInfo[],
  version: string,
  handlers: SettingsViewHandlers
) {
  const isCustomDoh = config.selectedDnsPresetId === "custom";

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">Ayarlar</h1>
        <p class="page-subtitle">Şifreli DNS, reklam engelleme ve masaüstü entegrasyonu</p>
      </div>
    </div>

    <div class="card">
      <div class="card-title">Şifreli DNS (DoH) Yapılandırması</div>
      <div class="field">
        <label for="set-dns-preset">DNS Sağlayıcısı</label>
        <select id="set-dns-preset">
          ${dohPresets
            .map(
              (d) =>
                `<option value="${escapeHtml(d.id)}" ${d.id === config.selectedDnsPresetId ? "selected" : ""}>${escapeHtml(d.name)}</option>`
            )
            .join("")}
        </select>
      </div>
      <div id="custom-doh-fields" style="display:${isCustomDoh ? "grid" : "none"};" class="grid-2">
        <div class="field">
          <label for="set-doh-url">Özel DoH URL (yalnızca https://)</label>
          <input id="set-doh-url" type="url" placeholder="https://dns.ornek.org/dns-query" value="${escapeHtml(config.customDohUrl)}" />
        </div>
        <div class="field">
          <label for="set-doh-ip">Bootstrap IP (isteğe bağlı)</label>
          <input id="set-doh-ip" type="text" class="mono" placeholder="1.1.1.1" value="${escapeHtml(config.customDohBootstrapIp)}" />
        </div>
      </div>
      <div class="muted">
        Gizlilik kuralı: Otomatik yedek (failover) yalnızca Cloudflare ve Google arasında çalışır. Quad9, Mullvad, AdGuard, Control D ve Özel DoH seçiliyken sorgular başka sağlayıcıya gönderilmez.
      </div>
      <div>
        <button id="btn-save-dns" class="btn btn-primary">DNS Ayarlarını Kaydet</button>
      </div>
    </div>

    <div class="card">
      <div class="switch-row">
        <div>
          <div class="card-title">Reklam &amp; İzleyici Engelleme (DNS)</div>
          <div class="card-desc">TUN modunda dahili izleyici listesi ve özel kurallar ile reklam alan adlarını engeller.</div>
        </div>
        <input id="chk-adblock" class="toggle" type="checkbox" ${config.adBlockEnabled ? "checked" : ""} />
      </div>
      <div class="grid-2">
        <div class="field">
          <label for="txt-ad-whitelist">İzin Listesi (Whitelist)</label>
          <textarea id="txt-ad-whitelist" placeholder="ornek.com">${escapeHtml(config.adBlockWhitelist.join("\n"))}</textarea>
        </div>
        <div class="field">
          <label for="txt-ad-blocklist">Özel Engel Listesi</label>
          <textarea id="txt-ad-blocklist" placeholder="izleyici.ornek">${escapeHtml(config.adBlockCustomBlocklist.join("\n"))}</textarea>
        </div>
      </div>
      <div>
        <button id="btn-save-adblock" class="btn">Engelleme Listelerini Kaydet</button>
      </div>
    </div>

    <div class="card">
      <div class="card-title">Sistem Entegrasyonu</div>
      <div class="switch-row">
        <div>
          <div style="font-size:13px;font-weight:500;">Pencereyi kapatınca sistem tepsisine küçült</div>
          <div class="muted">Tünel arka planda çalışmaya devam eder; tepsi menüsünden çıkış yapabilirsiniz.</div>
        </div>
        <input id="chk-tray" class="toggle" type="checkbox" ${config.minimizeToTray ? "checked" : ""} />
      </div>
      <div class="switch-row">
        <div>
          <div style="font-size:13px;font-weight:500;">Oturum açılışında otomatik başlat</div>
          <div class="muted">~/.config/autostart/goodtunnel.desktop dosyası oluşturur.</div>
        </div>
        <input id="chk-autostart" class="toggle" type="checkbox" ${config.autostart ? "checked" : ""} />
      </div>
    </div>

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">GoodTunnel Masaüstü v${escapeHtml(version)}</div>
          <div class="card-desc">Açık kaynaklı yerel DPI aşım aracı. Telemetri veya veri toplama yoktur.</div>
        </div>
        <button id="btn-releases" class="btn">GitHub Sürümleri</button>
      </div>
    </div>
  `;

  const presetSel = container.querySelector("#set-dns-preset") as HTMLSelectElement;
  const customWrap = container.querySelector("#custom-doh-fields") as HTMLElement;
  presetSel.addEventListener("change", () => {
    customWrap.style.display = presetSel.value === "custom" ? "grid" : "none";
  });

  container.querySelector("#btn-save-dns")?.addEventListener("click", () => {
    handlers.onSaveSettings({
      selectedDnsPresetId: presetSel.value,
      customDohUrl: (container.querySelector("#set-doh-url") as HTMLInputElement).value.trim(),
      customDohBootstrapIp: (container.querySelector("#set-doh-ip") as HTMLInputElement).value.trim(),
    });
  });

  container.querySelector("#chk-adblock")?.addEventListener("change", (e) => {
    handlers.onSaveSettings({ adBlockEnabled: (e.target as HTMLInputElement).checked });
  });

  container.querySelector("#btn-save-adblock")?.addEventListener("click", () => {
    const parseLines = (id: string) =>
      (container.querySelector(id) as HTMLTextAreaElement).value
        .split(/[\n,;]+/)
        .map((s) => s.trim())
        .filter(Boolean);
    handlers.onSaveSettings({
      adBlockWhitelist: parseLines("#txt-ad-whitelist"),
      adBlockCustomBlocklist: parseLines("#txt-ad-blocklist"),
    });
  });

  container.querySelector("#chk-tray")?.addEventListener("change", (e) => {
    handlers.onSaveSettings({ minimizeToTray: (e.target as HTMLInputElement).checked });
  });

  container.querySelector("#chk-autostart")?.addEventListener("change", (e) => {
    handlers.onSaveSettings({ autostart: (e.target as HTMLInputElement).checked });
  });

  container.querySelector("#btn-releases")?.addEventListener("click", handlers.onOpenReleases);
}
