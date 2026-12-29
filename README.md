<div align="center">

<img src="assets/logo.png" width="128" height="128" alt="GoodTunnel Logo" />

# GoodTunnel

**Android & Linux İçin %100 Yerel DPI Bypass & Şifreli DNS (DoH) Tüneli**

[![Sürüm](https://img.shields.io/badge/S%C3%BCr%C3%BCm-v2.2.2-e11d48?style=flat-square)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.2)
[![Android](https://img.shields.io/badge/Android-API%2026%2B-10b981?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Linux](https://img.shields.io/badge/Linux-AppImage%20%7C%20deb%20%7C%20rpm-f59e0b?style=flat-square&logo=linux&logoColor=white)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.2)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Rust + Tauri](https://img.shields.io/badge/Desktop-Rust%20%2B%20Tauri%20v2-2563eb?style=flat-square&logo=rust&logoColor=white)](https://tauri.app/)
[![Motor](https://img.shields.io/badge/Motor-byedpi%20%2B%20hev--socks5--tunnel%20%2B%20Local%20DoH-475569?style=flat-square)](https://github.com/ulgenzade/GoodTunnel)
[![Lisans](https://img.shields.io/badge/Lisans-MIT-1d4ed8?style=flat-square)](LICENSE)

</div>

---

**GoodTunnel**, tamamen yerel (`on-device`) çalışan native C/JNI motoru, canlı **Şifreli DNS (DoH)** proxy'si, **UDP/443 (QUIC)** filtresi, çok akışlı hız testi ve operatörlere özel akıllı strateji tarayıcısıyla çalışan; **uzak VPN sunucusuna bağlanmayan**, sıfır telemetrili ve açık kaynaklı bir **Android & Linux masaüstü** tünel uygulamasıdır.

---

## İndirme (`v2.2.2`)

En güncel sürümü **[GitHub Releases (v2.2.2)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.2)** sayfasından indirebilirsiniz:

### Android (APK)

> **Not:** `v2.2.0+` ile gizlilik odaklı yeni imza sertifikasına (`CN=ulgenzade, O=GoodTunnel`) geçildiği için `v2.1.0` veya daha eski bir sürüm yüklüyse güncellemeden önce **eski uygulamayı kaldırmanız** gerekir.

| APK Dosyası | Hedef Cihazlar | Yaklaşık Boyut |
|---|---|---|
| `GoodTunnel-v2.2.2-arm64-v8a.apk` | Modern 64-bit Android telefonlar *(Önerilen)* | ~2,6 MB |
| `GoodTunnel-v2.2.2-armeabi-v7a.apk` | Eski 32-bit ARM Android cihazlar | ~2,4 MB |
| `GoodTunnel-v2.2.2-x86_64.apk` | 64-bit x86 tablet, ChromeOS ve emülatörler | ~2,6 MB |
| `GoodTunnel-v2.2.2-x86.apk` | 32-bit x86 cihazlar ve emülatörler | ~2,6 MB |
| `GoodTunnel-v2.2.2-universal.apk` | Tüm mimarileri tek dosyada barındıran evrensel paket | ~3,8 MB |

### Linux Masaüstü (`x86_64`, `glibc 2.35+`)

| Paket Dosyası | Hedef Dağıtımlar | Yaklaşık Boyut |
|---|---|---|
| `GoodTunnel_2.2.2_amd64.AppImage` | Evrensel — Ubuntu 22.04+, Mint, Pop!_OS, Debian 12+, Fedora, Arch, openSUSE | ~81 MB |
| `GoodTunnel_2.2.2_amd64.deb` | Debian, Ubuntu, Linux Mint, Pop!_OS, Pardus, Kali, Zorin | ~6,0 MB |
| `GoodTunnel-2.2.2-1.x86_64.rpm` | Fedora, Nobara, openSUSE, Rocky/AlmaLinux 9+ | ~6,0 MB |

**Hızlı Kurulum (Linux):**
```bash
# AppImage (kurulumsuz)
chmod +x GoodTunnel_2.2.2_amd64.AppImage
./GoodTunnel_2.2.2_amd64.AppImage

# Debian / Ubuntu (.deb)
sudo apt install ./GoodTunnel_2.2.2_amd64.deb

# Fedora / openSUSE (.rpm)
sudo dnf install ./GoodTunnel-2.2.2-1.x86_64.rpm
```

---

## v2.2.2 ile Neler Yeni?

- **YouTube & Android 14/15 DDR DNS Düzeltmesi:** `_dns.resolver.arpa` keşif sorgularına yerel `NODATA` yanıtı dönülerek sistemin yerel DoH proxy, Canlı DNS Monitörü, QUIC filtresi ve Reklam Engelleyici'yi atlaması engellendi.
- **Temiz QUIC Geçişi & IPv4-Öncelikli Hızlı Yönlendirme:** Cronet tabanlı uygulamalarda takılmaya yol açabilen IPv6 kara deliği (`params.ipv6 = 0` / `AF_INET`) ve sahte ICMP Port Unreachable çakışmaları giderildi; temiz sessiz UDP/443 düşürme ile kararlı TCP/TLS geçişi sağlandı.
- **Dengeli Zaman Aşımı, Lockdown DoH & UDP Yarış Düzeltmesi:** `-T 4:2048` el sıkışma zaman aşımı, Lockdown modunda `protect()` öncesi `bind(0)` garantisi ve UDP oturum kapatma yarışı düzeltmesi eklendi.
- **Zero-Hop Direct UDP, Profil Bazlı QUIC & Yerleşik YouTube Bypass:** Roblox/Discord Ses için doğrudan ekspres UDP hattı ve HTTP/2 `OkHttp` DoH altyapısı korunuyor; `MTU 8500` ve temiz 2-aşamalı fallback ile Roblox mağaza/kapak resimleri eksiksiz yükleniyor, `TR Alt-4` hariç QUIC varsayılan olarak açık ve YouTube medya domainleri yerleşik bypass listesinde tutuluyor.

> **[Güncellemeleri detaylıca görmek için tıklayınız (CHANGELOG.md)](CHANGELOG.md)**

---

## Öne Çıkan Özellikler

### Ağ, DPI Bypass & Gizlilik
- **Tamamen Yerel Native Motor:** `byedpi` (`ciadpi`) ve `hev-socks5-tunnel` C kütüphanelerinin Android JNI/NDK (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) ve Linux `x86_64` olarak derlenmiş yerel tünel mimarisi.
- **Canlı Şifreli DNS (DoH) Proxy:** Tüm UDP/53 sorguları doğrudan yerel DoH proxy'ye yönlendirilerek HTTPS (Cloudflare, Google, Quad9, AdGuard, Mullvad, Control D veya özel DoH) üzerinden çözülür.
- **Post-Quantum TLS 1.3 Uyumluluğu:** `MTU 8500` + çift SNI split ile büyük `ClientHello` paketleri parçalanmadan ayrıştırılır.
- **Native UDP/443 (QUIC) Filtresi:** DDR/HTTPS `NODATA` ve temiz sessiz `UDP/443` düşürme ile Cronet/YouTube uyumlu TCP/443 DPI bypass geçişi sağlar; oyunların yüksek UDP portlarına ve DNS'e dokunmaz.
- **IPv6 Sızıntı Koruması & Reklam Engelleyici:** Android'de `::/0` rotası, uBlock/AdGuard/EasyList filtreleri ve özel kurallar; Linux'ta dahili izleyici listesi ve özel kurallar.
- **Domain Bazlı DPI İstisnaları (Hostlist):** Banka ve e-Devlet gibi alan adlarını DPI ayrıştırmasından hariç tutma.
- **Always-On VPN, Lockdown & Açılışta Otomatik Başlatma:** Android "Her Zaman Açık VPN" ve cihaz/oturum açılışında otomatik başlatma desteği.

### Linux Masaüstü Özellikleri (`desktop/`)
- **Root'suz Proxy Modu:** Şifre istemeden `ciadpi` çalıştırır ve GNOME/Ubuntu/Mint (`gsettings`) ile KDE Plasma (`kwriteconfig6`/`kwriteconfig5`) vekilini yedekleyip otomatik ayarlar.
- **Sistem Geneli TUN Modu:** `pkexec` ile `/dev/net/tun` + `hev-socks5-tunnel` açar, `iptables` veya `nftables` üzerinden DNS ve QUIC yönlendirir, çıkış/çökme halinde `trap cleanup` ile ağı geri yükler.
- **Tek Tıkla Hata Raporu:** Dağıtım, araç kontrolleri, ağ/DNS durumu ve motor loglarını gizlilik korumalı (DNS alan adlarını yazmadan) tek `.txt` dosyasında toplar.

### Akıllı Tanılama & Hız Testi (Android)
- **Çok Sağlayıcılı Hız Testi:** **Cloudflare**, **Ookla** (32 Türkiye şehri) ve **LibreSpeed** altyapılarıyla canlı ibreli hız testi.
- **Otomatik Strateji Tarayıcı:** Tüm profilleri 16 varsayılan hedef (+ özel alan adları) üzerinde test edip en iyi profili seçer.
- **DNS & IPv6 Sızıntı Testi** ve **Canlı Şifreli DNS Monitörü (RAM-Only)**.

---

## Mimari Özet

```text
Android / Linux Uygulamaları
        │
        ▼ (Android tun0: MTU 1400 | Linux gtun0: MTU 8500)
hev-socks5-tunnel (Native C / lwIP)
   ├── UDP/443 (QUIC) ──► ICMP/ICMPv6 Port Unreachable (~0.1 ms TCP fallback)
   ├── UDP/53  (DNS)  ──► LocalDohProxy (127.0.0.1) ──► HTTP/2 DoH (OkHttp + Hedged Failover)
   ├── Diğer UDP (Oyun) ─► Zero-Hop Direct UDP (Dual-Stack, SOCKS5 kuyruksuz)
   └── TCP ─────────────► ciadpi (byedpi, 127.0.0.1:<rastgele-port>, PQ-TLS Coalesced) ──► İnternet
```

---

## Güvenlik ve Gizlilik

GoodTunnel, **OWASP MASVS** ilkelerine uygun olarak sertleştirilmiştir (ayrıntılar için [SECURITY.md](SECURITY.md)):
- **Sıfır Telemetri & Sıfır Uzak Sunucu:** Hiçbir kullanım verisi, trafik içeriği veya tam URL kaydedilmez/gönderilmez.
- **Şifreli Yerel Depolama:** Android'de Keystore **AES-256-GCM**; Linux'ta `0600` izinli yerel JSON yapılandırması.
- **Allowlist CLI Koruması:** `ciadpi` argümanları izin/yasak listesiyle doğrulanır; yerel ağa açma veya dosya/komut enjeksiyon bayrakları reddedilir.
- **SSRF Korumalı Özel DoH & Fail-Closed Soket Koruması:** Yalnızca genel `https://` DoH adreslerine izin verilir.

---

## Derleme (Build) Rehberi

### Android
- **Gereksinimler:** JDK 17+, Android SDK (API 35), NDK + CMake
```bash
git clone --recursive https://github.com/ulgenzade/GoodTunnel.git
cd GoodTunnel
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

### Linux Masaüstü (`desktop/`)
- **Gereksinimler:** Rust (`stable`), Node.js 20+, `libwebkit2gtk-4.1-dev`, `libayatana-appindicator3-dev`, `librsvg2-dev`, `patchelf`, `build-essential`, `rpm`
```bash
./desktop/scripts/build-linux.sh
```
*(Üretilen `.AppImage`, `.deb` ve `.rpm` dosyaları `desktop/src-tauri/target/release/bundle/` altında yer alır.)*

---

## Üçüncü Taraf Bileşenler ve Teşekkürler

- [hufrea/byedpi](https://github.com/hufrea/byedpi) — Yerel SOCKS5 DPI/TLS desync motoru (MIT)
- [heiher/hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel) — Yüksek performanslı lwIP tabanlı TUN → SOCKS5 tüneli (MIT)
- [Tauri](https://tauri.app/) — Hafif masaüstü uygulama çatısı (MIT / Apache-2.0)

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
