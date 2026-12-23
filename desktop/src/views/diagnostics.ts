import {
  escapeHtml,
  formatTime,
  type AppConfig,
  type DiagnosticEvent,
  type DnsLogEntry,
  type ProbeTarget,
  type ProfileEvaluation,
  type ScanProgressEvent,
} from "../api";

export interface DiagnosticsViewState {
  scanning: boolean;
  quickTesting: boolean;
  scanProgress: ScanProgressEvent | null;
  evaluations: ProfileEvaluation[];
  showTargets: boolean;
  lastReportText: string | null;
  lastReportPath: string | null;
}

export interface DiagnosticsViewHandlers {
  onQuickTest: () => void;
  onStartScan: (autoConnect: boolean) => void;
  onCancelScan: () => void;
  onToggleTargets: () => void;
  onAddCustomTarget: (domain: string) => void;
  onRemoveCustomTarget: (domain: string) => void;
  onSelectProfile: (profileId: string) => void;
  onConnectProfile: (profileId: string) => void;
  onClearDnsLogs: () => void;
  onClearEvents: () => void;
  onCopyEvents: () => void;
  onGenerateBugReport: () => void;
}

export function renderDiagnosticsView(
  container: HTMLElement,
  config: AppConfig,
  targets: ProbeTarget[],
  dnsLogs: DnsLogEntry[],
  events: DiagnosticEvent[],
  viewState: DiagnosticsViewState,
  handlers: DiagnosticsViewHandlers
) {
  const defaultCount = targets.filter((t) => !t.isCustom).length;
  const customCount = targets.filter((t) => t.isCustom).length;
  const progressPct =
    viewState.scanProgress && viewState.scanProgress.totalProfiles > 0
      ? Math.round(
          (viewState.scanProgress.currentProfileIndex /
            viewState.scanProgress.totalProfiles) *
            100
        )
      : 0;

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">Tanılama &amp; Tarayıcı</h1>
        <p class="page-subtitle">Ağınızdaki en yüksek başarı oranına ve en düşük gecikmeye sahip profili bulun</p>
      </div>
    </div>

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">Strateji Tarayıcısı</div>
          <div class="card-desc">Her profili gerçek SOCKS5 + TLS el sıkışmasıyla izole port üzerinde test eder.</div>
        </div>
        <div class="row">
          <button id="btn-quick" class="btn" ${viewState.scanning || viewState.quickTesting ? "disabled" : ""}>
            ${viewState.quickTesting ? "Test ediliyor..." : "Hızlı Test"}
          </button>
          ${
            viewState.scanning
              ? `<button id="btn-cancel-scan" class="btn btn-danger">İptal Et</button>`
              : `<button id="btn-scan-all" class="btn">Tümünü Tara</button>
                 <button id="btn-scan-connect" class="btn btn-primary">Tara &amp; Bağlan</button>`
          }
        </div>
      </div>

      ${
        viewState.scanning && viewState.scanProgress
          ? `<div style="display:flex;flex-direction:column;gap:6px;">
               <div class="row-between">
                 <span class="muted">Test ediliyor: <strong>${escapeHtml(viewState.scanProgress.currentProfileName)}</strong></span>
                 <span class="mono muted">${viewState.scanProgress.currentProfileIndex}/${viewState.scanProgress.totalProfiles}</span>
               </div>
               <div class="progress-track">
                 <div class="progress-fill" style="width:${progressPct}%;"></div>
               </div>
             </div>`
          : ""
      }

      ${
        viewState.evaluations.length > 0
          ? `<div class="profile-list" style="margin-top:4px;">
               ${viewState.evaluations
                 .map((ev, idx) => {
                   const tone =
                     ev.successPercent >= 90
                       ? "green"
                       : ev.successPercent >= 60
                         ? "amber"
                         : "red";
                   return `
                     <div class="profile-card ${idx === 0 ? "selected" : ""}" style="padding:11px 14px;">
                       <div>
                         <div class="row" style="gap:8px;">
                           <span class="profile-name">${escapeHtml(ev.profile.name)}</span>
                           ${idx === 0 ? '<span class="badge green">ÖNERİLEN</span>' : ""}
                           <span class="badge ${tone}">%${ev.successPercent} • ${ev.passedCount}/${ev.totalCount}</span>
                           <span class="mono muted">${ev.averageLatencyMs} ms</span>
                         </div>
                         ${
                           ev.passedCount < ev.totalCount
                             ? `<div class="muted" style="margin-top:4px;">
                                  Hata: ${ev.targetResults
                                    .filter((r) => !r.reachable)
                                    .slice(0, 3)
                                    .map((r) => `${escapeHtml(r.target.host)} (${escapeHtml(r.errorCode ?? "ERR")})`)
                                    .join(", ")}
                                </div>`
                             : ""
                         }
                       </div>
                       <div class="row">
                         <button class="btn btn-sm" data-eval-select="${escapeHtml(ev.profile.id)}">Seç</button>
                         <button class="btn btn-sm btn-primary" data-eval-connect="${escapeHtml(ev.profile.id)}">Bağlan</button>
                       </div>
                     </div>
                   `;
                 })
                 .join("")}
             </div>`
          : ""
      }
    </div>

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">Test Siteleri (${defaultCount} varsayılan + ${customCount} özel)</div>
          <div class="card-desc">Tarama sırasında kontrol edilen hedef alan adları</div>
        </div>
        <button id="btn-toggle-targets" class="btn btn-sm">
          ${viewState.showTargets ? "Gizle" : `${targets.length} Siteyi Gör`}
        </button>
      </div>
      <div class="row">
        <input id="inp-custom-target" type="text" style="flex:1;min-width:200px;" placeholder="Özel domain ekle (ör. eksisozluk.com)" />
        <button id="btn-add-target" class="btn">Ekle</button>
      </div>
      ${
        viewState.showTargets
          ? `<div class="target-grid">
               ${targets
                 .map(
                   (t) => `
                     <div class="target-chip">
                       <div style="min-width:0;">
                         <div class="mono" style="overflow:hidden;text-overflow:ellipsis;">${escapeHtml(t.host)}</div>
                         <div class="muted" style="font-size:10.5px;">${escapeHtml(t.category)}</div>
                       </div>
                       ${
                         t.isCustom
                           ? `<button class="btn btn-sm btn-danger" data-del-target="${escapeHtml(t.host)}">×</button>`
                           : ""
                       }
                     </div>
                   `
                 )
                 .join("")}
             </div>`
          : ""
      }
    </div>

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">Canlı DNS Monitörü (Yalnızca RAM)</div>
          <div class="card-desc">Son 40 sorgu yalnızca bellekte tutulur, diske yazılmaz.</div>
        </div>
        <button id="btn-clear-dns" class="btn btn-sm">Temizle</button>
      </div>
      <div class="log-box">
        ${
          dnsLogs.length === 0
            ? `<div class="muted" style="padding:10px;">Henüz DNS sorgusu kaydedilmedi.</div>`
            : dnsLogs
                .map(
                  (l) => `
                    <div class="log-row">
                      <span class="muted">${formatTime(l.timestampMs)}</span>
                      <span style="overflow:hidden;text-overflow:ellipsis;">${escapeHtml(l.domain)}</span>
                      <span class="muted">${escapeHtml(l.qtype)}</span>
                      <span class="badge ${l.action === "ENGELLENDİ" ? "red" : l.action === "HATA" ? "amber" : "green"}">${escapeHtml(l.action)}</span>
                      <span class="muted" style="text-align:right;">${l.latencyMs} ms</span>
                    </div>
                  `
                )
                .join("")
        }
      </div>
    </div>

    <div class="card">
      <div class="row-between">
        <div>
          <div class="card-title">Sorun Bildir &amp; Hata Raporu</div>
          <div class="card-desc">
            Dağıtım, araç kontrolleri, son test sonuçları ve motor loglarını tek dosyada toplar (DNS site isimlerini eklemez).
          </div>
        </div>
        <button id="btn-gen-report" class="btn btn-primary">Raporu Kopyala &amp; Kaydet</button>
      </div>
      ${
        viewState.lastReportPath
          ? `<div class="banner ok">Masaüstüne kaydedildi &amp; panoya kopyalandı: <span class="mono">${escapeHtml(viewState.lastReportPath)}</span></div>`
          : ""
      }
      ${
        viewState.lastReportText
          ? `<textarea readonly style="min-height:150px;">${escapeHtml(viewState.lastReportText)}</textarea>`
          : ""
      }
    </div>

    <div class="card">
      <div class="row-between">
        <div class="card-title">Tanılama Olay Günlüğü (${events.length})</div>
        <div class="row">
          <button id="btn-copy-events" class="btn btn-sm">Kopyala</button>
          <button id="btn-clear-events" class="btn btn-sm">Temizle</button>
        </div>
      </div>
      <div class="log-box">
        ${
          events.length === 0
            ? `<div class="muted" style="padding:10px;">Olay kaydı boş.</div>`
            : events
                .map(
                  (e) => `
                    <div style="display:flex;gap:10px;padding:3px 4px;font-size:11.5px;" class="mono">
                      <span class="muted">${formatTime(e.timestampMs)}</span>
                      <span class="badge ${e.level === "ERROR" ? "red" : e.level === "OK" ? "green" : ""}">${escapeHtml(e.category)}</span>
                      <span style="flex:1;">${escapeHtml(e.message)}</span>
                    </div>
                  `
                )
                .join("")
        }
      </div>
    </div>
  `;

  void config;
  container.querySelector("#btn-quick")?.addEventListener("click", handlers.onQuickTest);
  container.querySelector("#btn-scan-all")?.addEventListener("click", () => handlers.onStartScan(false));
  container.querySelector("#btn-scan-connect")?.addEventListener("click", () => handlers.onStartScan(true));
  container.querySelector("#btn-cancel-scan")?.addEventListener("click", handlers.onCancelScan);
  container.querySelector("#btn-toggle-targets")?.addEventListener("click", handlers.onToggleTargets);

  container.querySelector("#btn-add-target")?.addEventListener("click", () => {
    const inp = container.querySelector("#inp-custom-target") as HTMLInputElement;
    if (inp.value.trim()) {
      handlers.onAddCustomTarget(inp.value.trim());
    }
  });

  container.querySelectorAll<HTMLButtonElement>("[data-del-target]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.delTarget) handlers.onRemoveCustomTarget(btn.dataset.delTarget);
    });
  });

  container.querySelectorAll<HTMLButtonElement>("[data-eval-select]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.evalSelect) handlers.onSelectProfile(btn.dataset.evalSelect);
    });
  });

  container.querySelectorAll<HTMLButtonElement>("[data-eval-connect]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.evalConnect) handlers.onConnectProfile(btn.dataset.evalConnect);
    });
  });

  container.querySelector("#btn-clear-dns")?.addEventListener("click", handlers.onClearDnsLogs);
  container.querySelector("#btn-clear-events")?.addEventListener("click", handlers.onClearEvents);
  container.querySelector("#btn-copy-events")?.addEventListener("click", handlers.onCopyEvents);
  container.querySelector("#btn-gen-report")?.addEventListener("click", handlers.onGenerateBugReport);
}
