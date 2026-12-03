<div align="center">

<img src="assets/logo.png" width="128" height="128" alt="GoodTunnel Logo" />

# GoodTunnel

**Root Gerektirmeyen, %100 Yerel, Modern Material 3 Android DPI Bypass & DoH Tüneli**

[![Sürüm](https://img.shields.io/badge/S%C3%BCr%C3%BCm-v2.0.0-e11d48?style=flat-square)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.0.0)
[![Android](https://img.shields.io/badge/Android-API%2026%2B-10b981?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-2563eb?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Motor](https://img.shields.io/badge/Motor-byedpi%20%2B%20hev--socks5--tunnel%20%2B%20Local%20DoH-475569?style=flat-square)](https://github.com/ulgenzade/GoodTunnel)
[![Lisans](https://img.shields.io/badge/Lisans-MIT-1d4ed8?style=flat-square)](LICENSE)

</div>

---

**GoodTunnel**, tamamen yerel (`on-device`) çalışan native C/JNI motoru, canlı **Şifreli DNS (DoH)** proxy'si, **UDP/443 (QUIC)** filtresi, çok akışlı hız testi ve operatörlere özel akıllı strateji tarayıcısıyla çalışan; **uzak VPN sunucusuna bağlanmayan**, sıfır telemetrili ve açık kaynaklı bir Android tünel uygulamasıdır.

---

## İndirme (APK Sürümleri)

En güncel sürümü **[GitHub Releases (v2.0.0)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.0.0)** sayfasından cihazınızın mimarisine göre indirebilirsiniz:

| APK Dosyası | Hedef Cihazlar | Yaklaşık Boyut |
|---|---|---|
| `GoodTunnel-v2.0.0-arm64-v8a.apk` | Modern 64-bit Android telefonlar *(Önerilen)* | ~2,20 MB |
| `GoodTunnel-v2.0.0-armeabi-v7a.apk` | Eski 32-bit ARM Android cihazlar | ~2,09 MB |
| `GoodTunnel-v2.0.0-x86_64.apk` | 64-bit x86 tablet, ChromeOS ve emülatörler | ~2,21 MB |
| `GoodTunnel-v2.0.0-x86.apk` | 32-bit x86 cihazlar ve emülatörler | ~2,24 MB |
| `GoodTunnel-v2.0.0-universal.apk` | Tüm mimarileri tek dosyada barındıran evrensel paket | ~3,36 MB |

---

## v2.0.0 ile Neler Yeni?

- **Baştan Sona Yenilenen Arayüz & Widget:** Tam koyu OLED tema, akıcı alt gezinme çubuğu, düzenli kategorilere ayrılmış Ayarlar ve yenilenmiş ana ekran widget'ı.
- **Yeni Çoklu Hız Testi:** Cloudflare, Ookla ve LibreSpeed arasında seçim yapma, canlı ibreli hız kadranı, aktif test sunucusunu görme ve Türkiye genelinde 32 şehir için tek dokunuşla Ookla sunucusu seçme.
- **Akıllı Ağ Geçişi & Kayıtlı Ağlar:** Kayıtlı ağlarınızı tek yerden görüntüleyip profilini değiştirme; isteğe bağlı izinle bağlı Wi-Fi adını ve mobil operatör adını otomatik algılama.
- **Tek Seferlik Sürüm Notları:** Güncelleme sonrası bir kez açılan özet yenilik ekranı ve Ayarlar altından istenen her an ulaşılabilen *Son Sürüm Notları* bölümü.
- **Daha Kararlı Bağlantı:** Harici VPN çakışma düzeltmesi, tek dokunuşla test sonuçlarını temizleme ve Canlı DNS üzerinden hızlı istisna ekleme.

> **[Güncellemeleri detaylıca görmek için tıklayınız (CHANGELOG.md)](CHANGELOG.md)**

---

## Öne Çıkan Özellikler

### Ağ, DPI Bypass & Gizlilik
- **Tamamen Yerel Native Motor:** `byedpi` (`ciadpi`) ve `hev-socks5-tunnel` C kütüphanelerinin JNI/NDK ile derlenmiş (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) yerel tünel mimarisi.
- **Canlı Şifreli DNS (DoH) Proxy:** Tüm UDP/53 sorguları native katmandan doğrudan yerel `LocalDohProxy`'ye yönlendirilerek şifreli HTTPS (Cloudflare, AdGuard, Quad9, Yandex veya özel profil DoH) üzerinden çözülür; 60 sn TTL'li RAM-only önbellek içerir.
- **Native C/lwIP UDP/443 (QUIC) Filtresi:** Sıfır hız kaybıyla tarayıcıların HTTP/3 (QUIC) trafiğini TCP/443 DPI bypass yoluna düşürür; oyunların kullandığı yüksek UDP portlarına ve DNS'e dokunmaz.
- **IPv6 Sızıntı Koruması:** TUN arayüzünde `::/0` rotası ve IPv6 DNS tanımlaması ile çift yığınlı ağlarda tünel dışı IPv6 sızıntılarını engeller.
- **Domain Bazlı DPI İstisnaları (Hostlist):** Banka ve e-Devlet gibi alan adlarını DPI ayrıştırmasından hariç tutma.
- **Always-On VPN, Lockdown & Açılışta Otomatik Başlatma:** Android "Her Zaman Açık VPN" ve cihaz açılışında (`BOOT_COMPLETED`) otomatik bağlanma desteği.

### Akıllı Tanılama & Hız Testi
- **Çok Sağlayıcılı Hız Testi (Speedtest):** **Cloudflare**, **Ookla** ve **LibreSpeed** altyapıları arasında seçim yapabilme; canlı ibreli hız kadranı, aktif sunucu gösterimi, 32 Türkiye şehri için anlık sunucu çekimi ve şehir/operatör araması (VPN açık veya kapalı).
- **Otomatik Strateji Tarayıcı:** Tüm Türkiye operatör profillerini geçici yerel proxy üzerinde paralel test edip en yüksek erişim ve en düşük gecikmeli profili seçer ve tek tıkla bağlanır.
- **DNS & IPv6 Sızıntı Testi:** DoH çözümleme, doğrudan IPv6 sızıntı yoklaması ve tünel çıkış bütünlüğü doğrulaması.
- **Canlı Şifreli DNS Monitörü (RAM-Only):** Çözümlenen domain'leri ve gecikmeleri yalnızca bellekte izleme (diske asla yazılmaz) ve tek dokunuşla istisna (bypass) ekleme.

### Kullanılabilirlik & Özelleştirme
- **Canlı Trafik Kartı:** Native `hev_socks5_tunnel_stats()` atomic sayaçlarıyla anlık indirme/yükleme hızı ve toplam veri (ekran kapalıyken pil tasarrufu moduna geçer).
- **Split Tunneling (Dışla / Yalnızca Seçilenler):** Gerçek uygulama ikonları ve kategori filtreleriyle (Tarayıcılar, Oyunlar, Banka & Finans, Sosyal) uygulama seçici.
- **Özel Profil Oluşturucu & Güvenli Paylaşım:** Hazır profilleri klonlama, düzenleme ve `goodtunnel://profile/v1?...` bağlantısıyla güvenli paylaşma/içe aktarma.
- **Quick Settings Tile & Ana Ekran Widget'ı:** Bildirim panelinden ve ana ekrandan tek dokunuşla aç/kapa.
- **Akıllı Ağ Geçişi & Kayıtlı Ağlar:** Wi-Fi adını ve mobil operatörü isteğe bağlı olarak otomatik tanıma, ağa özel profili görüntüleme/düzenleme ve ağ geçişlerinde otomatik uygulama.
- **Uygulama İçi Güncelleme & Sürüm Notları:** Yeni sürüme geçişte tek seferlik yenilik özeti ve Ayarlar üzerinden *Son Sürüm Notları* erişimi.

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
