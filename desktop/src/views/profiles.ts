import { escapeHtml, type AppConfig, type DpiProfile, type DpiRoutingMode } from "../api";

export interface ProfilesViewHandlers {
  onSelectProfile: (profileId: string) => void;
  onSelectAndConnect: (profileId: string) => void;
  onSaveCustomProfile: (profile: DpiProfile) => void;
  onDeleteCustomProfile: (profileId: string) => void;
  onRoutingSave: (mode: DpiRoutingMode, domains: string[]) => void;
}

export function renderProfilesView(
  container: HTMLElement,
  config: AppConfig,
  profiles: DpiProfile[],
  handlers: ProfilesViewHandlers
) {
  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">Profiller</h1>
        <p class="page-subtitle">Android sürümüyle birebir paylaşılan ${profiles.length} DPI aşım stratejisi</p>
      </div>
    </div>

    <div class="profile-list">
      ${profiles
        .map((p) => {
          const selected = p.id === config.selectedProfileId;
          return `
            <div class="profile-card ${selected ? "selected" : ""}">
              <div style="flex:1;min-width:0;">
                <div class="row" style="gap:8px;">
                  <span class="profile-name">${escapeHtml(p.name)}</span>
                  ${selected ? '<span class="badge green">Aktif</span>' : ""}
                  ${p.isCustom ? '<span class="badge amber">Özel</span>' : ""}
                  ${p.tags.map((t) => `<span class="badge">${escapeHtml(t)}</span>`).join("")}
                </div>
                <div class="profile-desc">${escapeHtml(p.description)}</div>
                <div class="profile-args">${escapeHtml(p.ciadpiArgs.join(" "))}</div>
              </div>
              <div class="row" style="flex-shrink:0;">
                ${
                  !selected
                    ? `<button class="btn btn-sm" data-select="${escapeHtml(p.id)}">Seç</button>`
                    : ""
                }
                <button class="btn btn-sm btn-primary" data-connect="${escapeHtml(p.id)}">Bağlan</button>
                ${
                  p.isCustom
                    ? `<button class="btn btn-sm btn-danger" data-delete="${escapeHtml(p.id)}">Sil</button>`
                    : ""
                }
              </div>
            </div>
          `;
        })
        .join("")}
    </div>

    <div class="grid-2">
      <div class="card">
        <div class="card-title">Özel Profil Ekle</div>
        <div class="field">
          <label for="cp-name">Profil Adı</label>
          <input id="cp-name" type="text" placeholder="Örn. ISP Özel Strateji" />
        </div>
        <div class="field">
          <label for="cp-desc">Açıklama</label>
          <input id="cp-desc" type="text" placeholder="Kısa açıklama" />
        </div>
        <div class="field">
          <label for="cp-args">ciadpi Argümanları (boşlukla ayrılmış)</label>
          <input id="cp-args" type="text" class="mono" placeholder="--split 1 --tlsrec 1+s --mod-http h,d" />
        </div>
        <div>
          <button id="btn-add-profile" class="btn btn-primary">Profili Kaydet</button>
        </div>
      </div>

      <div class="card">
        <div class="card-title">Domain Yönlendirme Kuralları</div>
        <div class="field">
          <label for="sel-routing">Uygulama Modu</label>
          <select id="sel-routing">
            <option value="allExceptBypass" ${config.routingMode === "allExceptBypass" ? "selected" : ""}>
              Hariç tutulanlar dışında tüm siteler
            </option>
            <option value="onlyTargetDomains" ${config.routingMode === "onlyTargetDomains" ? "selected" : ""}>
              Yalnızca listedeki hedef siteler
            </option>
          </select>
        </div>
        <div class="field">
          <label for="txt-bypass">Alan Adları (her satıra bir tane)</label>
          <textarea id="txt-bypass" placeholder="ornek.com&#10;banka.com.tr">${escapeHtml(config.bypassDomains.join("\n"))}</textarea>
        </div>
        <div>
          <button id="btn-save-routing" class="btn">Kuralları Kaydet</button>
        </div>
      </div>
    </div>
  `;

  container.querySelectorAll<HTMLButtonElement>("[data-select]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.select) handlers.onSelectProfile(btn.dataset.select);
    });
  });

  container.querySelectorAll<HTMLButtonElement>("[data-connect]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.connect) handlers.onSelectAndConnect(btn.dataset.connect);
    });
  });

  container.querySelectorAll<HTMLButtonElement>("[data-delete]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.delete) handlers.onDeleteCustomProfile(btn.dataset.delete);
    });
  });

  container.querySelector("#btn-add-profile")?.addEventListener("click", () => {
    const name = (container.querySelector("#cp-name") as HTMLInputElement).value.trim();
    const desc = (container.querySelector("#cp-desc") as HTMLInputElement).value.trim();
    const argsRaw = (container.querySelector("#cp-args") as HTMLInputElement).value.trim();
    const ciadpiArgs = argsRaw.split(/\s+/).filter(Boolean);
    if (!name || ciadpiArgs.length === 0) return;

    handlers.onSaveCustomProfile({
      schemaVersion: 1,
      id: "",
      name,
      description: desc || "Kullanıcı tanımlı özel DPI stratejisi.",
      ciadpiArgs,
      udp: { mode: "udp", dropQuic: false },
      dns: {
        type: "doh",
        server: "cloudflare",
        endpoint: "https://1.1.1.1/dns-query",
        bootstrapIp: "1.1.1.1",
      },
      tags: ["Özel"],
      verifiedOn: [],
      isCustom: true,
    });
  });

  container.querySelector("#btn-save-routing")?.addEventListener("click", () => {
    const mode = (container.querySelector("#sel-routing") as HTMLSelectElement)
      .value as DpiRoutingMode;
    const raw = (container.querySelector("#txt-bypass") as HTMLTextAreaElement).value;
    const domains = raw
      .split(/[\n,;]+/)
      .map((s) => s.trim())
      .filter(Boolean);
    handlers.onRoutingSave(mode, domains);
  });
}
