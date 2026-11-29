# GoodTunnel

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Language](https://img.shields.io/badge/Language-Kotlin%20%2B%20C%20(JNI%2FNDK)-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**GoodTunnel**, Android cihazlar için **root gerektirmeyen**, tamamen **yerel (on-device)** çalışan, açık kaynaklı bir **DPI / TLS Desync ve Şifreli DNS (DoH)** tünel uygulamasıdır.

> Uzak bir VPN sunucusuna bağlanmaz; trafiğinizi üçüncü taraf sunuculara yönlendirmez. Tüm paket ayrıştırma, QUIC filtreleme ve şifreli DNS çözümleme işlemleri doğrudan cihazınız üzerinde gerçekleşir.

---

## Öne Çıkan Özellikler

### Ağ, DPI Bypass & Gizlilik
- **Tamamen Yerel Native Motor:** `byedpi` (`ciadpi`) ve `hev-socks5-tunnel` C kütüphanelerinin JNI/NDK ile derlenmiş (`arm64-v8a`, `armeabi-v7a`, `x86_64`) yerel tünel mimarisi.
- **Canlı Şifreli DNS (DoH) Proxy:** Tüm UDP/53 sorguları native katmandan doğrudan yerel `LocalDohProxy`'ye yönlendirilerek şifreli HTTPS (Cloudflare, AdGuard, Quad9, Yandex veya özel profil DoH) üzerinden çözülür; 60 sn TTL'li RAM-only önbellek içerir.
- **Native C/lwIP UDP/443 (QUIC) Filtresi:** Sıfır hız kaybıyla tarayıcıların HTTP/3 (QUIC) trafiğini TCP/443 DPI bypass yoluna düşürür; oyunların kullandığı yüksek UDP portlarına ve DNS'e dokunmaz.
- **IPv6 Sızıntı Koruması:** TUN arayüzünde `::/0` rotası ve IPv6 DNS tanımlaması ile çift yığınlı ağlarda tünel dışı IPv6 sızıntılarını engeller.
- **Domain Bazlı DPI İstisnaları (Hostlist):** Banka ve e-Devlet gibi alan adlarını DPI ayrıştırmasından hariç tutma.
- **Always-On VPN, Lockdown & Açılışta Otomatik Başlatma:** Android "Her Zaman Açık VPN" ve cihaz açılışında (`BOOT_COMPLETED`) otomatik bağlanma desteği.

### Akıllı Tanılama & Hız Testi
- **Çok Akışlı Hız Testi (Speedtest):** Cloudflare Edge üzerinde Keep-Alive ping/jitter, 6 paralel indirme ve 4 paralel yükleme akışı ile gerçek hat hızına yakın ölçüm (VPN açık veya kapalı).
- **Otomatik Strateji Tarayıcı:** Tüm Türkiye operatör profillerini geçici yerel proxy üzerinde paralel test edip en yüksek erişim ve en düşük gecikmeli profili seçer ve tek tıkla bağlanır.
- **DNS & IPv6 Sızıntı Testi:** DoH çözümleme, doğrudan IPv6 sızıntı yoklaması ve tünel çıkış bütünlüğü doğrulaması.
- **Canlı Şifreli DNS Monitörü (RAM-Only):** Çözümlenen domain'leri ve gecikmeleri yalnızca bellekte izleme (diske asla yazılmaz).

### Kullanılabilirlik & Özelleştirme
- **Canlı Trafik Kartı:** Native `hev_socks5_tunnel_stats()` atomic sayaçlarıyla anlık indirme/yükleme hızı ve toplam veri (ekran kapalıyken pil tasarrufu moduna geçer).
- **Split Tunneling (Dışla / Yalnızca Seçilenler):** Gerçek uygulama ikonları ve kategori filtreleriyle (Tarayıcılar, Oyunlar, Banka & Finans, Sosyal) uygulama seçici.
- **Özel Profil Oluşturucu & Güvenli Paylaşım:** Hazır profilleri klonlama, düzenleme ve `goodtunnel://profile/v1?...` bağlantısıyla güvenli paylaşma/içe aktarma.
- **Quick Settings Tile & Ana Ekran Widget'ı:** Bildirim panelinden ve ana ekrandan tek dokunuşla aç/kapa.
- **Akıllı Ağ Geçişi (Smart Roaming):** Wi-Fi ↔ Mobil geçişlerinde o ağ için doğrulanmış profile otomatik geçiş.

---

## Mimari Özet

```text
Android Uygulamaları
        │
        ▼ (tun0 — IPv4 10.0.0.2/32, IPv6 fd00:10:0:2::2/128)
hev-socks5-tunnel (Native C / lwIP)
   ├── UDP/443 (QUIC) ──► Drop (varsayılan açık, anlık değiştirilebilir)
   ├── UDP/53  (DNS)  ──► LocalDohProxy (127.0.0.1) ──► HTTPS DoH (1.1.1.1 / AdGuard / Quad9)
   └── TCP / Diğer UDP ─► ciadpi (byedpi, 127.0.0.1:1080, protect() fail-closed) ──► İnternet
```

---

## Güvenlik ve Gizlilik

GoodTunnel, **OWASP MASVS** ilkelerine uygun olarak sertleştirilmiştir (ayrıntılar için [SECURITY.md](SECURITY.md)):
- **Sıfır Telemetri & Sıfır Uzak Sunucu:** Hiçbir kullanım verisi, trafik içeriği veya tam URL kaydedilmez/gönderilmez.
- **Şifreli Yerel Depolama:** Tercihler ve özel profiller Android Keystore **AES-256-GCM** ile şifrelenir; `allowBackup="false"` ve `dataExtractionRules` ile bulut/D2D veri aktarımı kapalıdır.
- **Allowlist CLI Koruması:** İçe aktarılan veya paylaşılan profillerdeki `ciadpi` argümanları sıkı izin listesiyle (allowlist) doğrulanır; dosya okuma/yazma, daemon veya yerel ağa açma (`-i 0.0.0.0`) bayrakları reddedilir.
- **Fail-Closed Soket Koruması:** `VpnService.protect(fd)` başarısız olursa soket kapatılıp `EACCES` döner.

---

## Derleme (Build) Rehberi

### Gereksinimler
- **JDK 17+**
- **Android SDK (API 35)** ve **Android NDK + CMake**

### Adımlar
1. Depoyu alt modüllerle (submodules) birlikte klonlayın:
   ```bash
   git clone --recursive https://github.com/ulgenzade/GoodTunnel.git
   cd GoodTunnel
   ```
2. `hev-socks5-tunnel` için GoodTunnel native yamasını (UDP/443 QUIC filtresi, UDP/53 → DoH yönlendirmesi ve atomic sayaçlar) uygulayın:
   ```bash
   git -C native/hev-socks5-tunnel apply ../../patches/hev-socks5-tunnel-goodtunnel.patch
   ```
3. Birim ve güvenlik testlerini çalıştırıp Debug APK derleyin:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
   *(Windows PowerShell için `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`)*

---

## Üçüncü Taraf Bileşenler ve Teşekkürler

- [hufrea/byedpi](https://github.com/hufrea/byedpi) — Yerel SOCKS5 DPI/TLS desync motoru (MIT)
- [heiher/hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel) — Yüksek performanslı lwIP tabanlı TUN → SOCKS5 tüneli (MIT)

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
