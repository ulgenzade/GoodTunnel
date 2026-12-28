<div align="center">

<img src="assets/logo.png" width="128" height="128" alt="GoodTunnel Logo" />

# GoodTunnel

**Android & Linux İçin %100 Yerel DPI Bypass & Şifreli DNS (DoH) Tüneli**

[![Sürüm](https://img.shields.io/badge/S%C3%BCr%C3%BCm-v2.2.1-e11d48?style=flat-square)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.1)
[![Android](https://img.shields.io/badge/Android-API%2026%2B-10b981?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Linux](https://img.shields.io/badge/Linux-AppImage%20%7C%20deb%20%7C%20rpm-f59e0b?style=flat-square&logo=linux&logoColor=white)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.1)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Rust + Tauri](https://img.shields.io/badge/Desktop-Rust%20%2B%20Tauri%20v2-2563eb?style=flat-square&logo=rust&logoColor=white)](https://tauri.app/)
[![Motor](https://img.shields.io/badge/Motor-byedpi%20%2B%20hev--socks5--tunnel%20%2B%20Local%20DoH-475569?style=flat-square)](https://github.com/ulgenzade/GoodTunnel)
[![Lisans](https://img.shields.io/badge/Lisans-MIT-1d4ed8?style=flat-square)](LICENSE)

</div>

---

**GoodTunnel**, tamamen yerel (`on-device`) çalışan native C/JNI motoru, canlı **Şifreli DNS (DoH)** proxy'si, **UDP/443 (QUIC)** filtresi, çok akışlı hız testi ve operatörlere özel akıllı strateji tarayıcısıyla çalışan; **uzak VPN sunucusuna bağlanmayan**, sıfır telemetrili ve açık kaynaklı bir **Android & Linux masaüstü** tünel uygulamasıdır.

---

## İndirme (`v2.2.1`)

En güncel sürümü **[GitHub Releases (v2.2.1)](https://github.com/ulgenzade/GoodTunnel/releases/tag/v2.2.1)** sayfasından indirebilirsiniz:

### Android (APK)

> **Not:** `v2.2.0+` ile gizlilik odaklı yeni imza sertifikasına (`CN=ulgenzade, O=GoodTunnel`) geçildiği için `v2.1.0` veya daha eski bir sürüm yüklüyse güncellemeden önce **eski uygulamayı kaldırmanız** gerekir.

| APK Dosyası | Hedef Cihazlar | Yaklaşık Boyut |
|---|---|---|
| `GoodTunnel-v2.2.1-arm64-v8a.apk` | Modern 64-bit Android telefonlar *(Önerilen)* | ~2,6 MB |
| `GoodTunnel-v2.2.1-armeabi-v7a.apk` | Eski 32-bit ARM Android cihazlar | ~2,4 MB |
| `GoodTunnel-v2.2.1-x86_64.apk` | 64-bit x86 tablet, ChromeOS ve emülatörler | ~2,6 MB |
| `GoodTunnel-v2.2.1-x86.apk` | 32-bit x86 cihazlar ve emülatörler | ~2,6 MB |
| `GoodTunnel-v2.2.1-universal.apk` | Tüm mimarileri tek dosyada barındıran evrensel paket | ~3,8 MB |

### Linux Masaüstü (`x86_64`, `glibc 2.35+`)

| Paket Dosyası | Hedef Dağıtımlar | Yaklaşık Boyut |
|---|---|---|
| `GoodTunnel_2.2.1_amd64.AppImage` | Evrensel — Ubuntu 22.04+, Mint, Pop!_OS, Debian 12+, Fedora, Arch, openSUSE | ~81 MB |
| `GoodTunnel_2.2.1_amd64.deb` | Debian, Ubuntu, Linux Mint, Pop!_OS, Pardus, Kali, Zorin | ~6,0 MB |
| `GoodTunnel-2.2.1-1.x86_64.rpm` | Fedora, Nobara, openSUSE, Rocky/AlmaLinux 9+ | ~6,0 MB |

**Hızlı Kurulum (Linux):**
```bash
# AppImage (kurulumsuz)
chmod +x GoodTunnel_2.2.1_amd64.AppImage
./GoodTunnel_2.2.1_amd64.AppImage

# Debian / Ubuntu (.deb)
sudo apt install ./GoodTunnel_2.2.1_amd64.deb

# Fedora / openSUSE (.rpm)
sudo dnf install ./GoodTunnel-2.2.1-1.x86_64.rpm
```

---

## v2.2.1 ile Neler Yeni?

- **Oyunlara Özel Ekspres UDP Hattı (Zero-Hop Direct UDP):** Oyun ve ses UDP trafiği (Roblox, Discord Ses) artık SOCKS5 proxy kuyruğunu atlayarak dual-stack UDP soketleriyle doğrudan yönlendirilir; ekstra ping ve takılma sıfırlanır.
- **Mobil Veriye Uygun MTU `1400` & PQ-TLS Birleştirme:** 4G/5G ve PPPoE ağlarında paket kaybını önleyen `MTU 1400` + `IP_PMTUDISC_DONT` koruması ve büyük TLS 1.3 (`X25519MLKEM768`) ClientHello paketlerinin tünel girişinde eksiksiz birleştirilmesi.
- **0.1 ms QUIC Fallback & HTTP/2 Şifreli DNS (DoH):** `UDP/443` engellemesinde anında ICMP/ICMPv6 Port Unreachable ile ~0.1 ms TCP geçişi; `OkHttp 4.12.0` HTTP/2 çoklu DNS sorguları, `600 ms` hedged failover ve Stale-While-Revalidate (`2048` kayıt, gerçek DNS TTL).
- **Dual-Stack IPv6, Kara Delik Kurtarma & 3-Katmanlı Fallback:** `params.ipv6 = 1` ile IPv6 desteği, sessiz engellerde `2.5 sn` el sıkışma zaman aşımı (`-T 2.5:2048`), `-u 600` IP strateji önbelleği, 3 aşamalı `torst,redirect` fallback ve `devforum.roblox.com` dahil **16 test hedefi**.

> **[Güncellemeleri detaylıca görmek için tıklayınız (CHANGELOG.md)](CHANGELOG.md)**

---

## Öne Çıkan Özellikler

### Ağ, DPI Bypass & Gizlilik
- **Tamamen Yerel Native Motor:** `byedpi` (`ciadpi`) ve `hev-socks5-tunnel` C kütüphanelerinin Android JNI/NDK (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) ve Linux `x86_64` olarak derlenmiş yerel tünel mimarisi.
- **Canlı Şifreli DNS (DoH) Proxy:** Tüm UDP/53 sorguları doğrudan yerel DoH proxy'ye yönlendirilerek HTTPS (Cloudflare, Google, Quad9, AdGuard, Mullvad, Control D veya özel DoH) üzerinden çözülür.
- **Post-Quantum TLS 1.3 Uyumluluğu:** `MTU 1400` + ilk-uçuş `ClientHello` birleştirme ve çift SNI split ile büyük paketler parçalanmadan ayrıştırılır.
- **Native UDP/443 (QUIC) Filtresi:** Sıfır hız kaybıyla HTTP/3 (QUIC) trafiğini anında ICMP/ICMPv6 Port Unreachable ile TCP/443 DPI bypass yoluna düşürür; oyunların yüksek UDP portlarına ve DNS'e dokunmaz.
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
