# Güvenlik Politikası (Security Policy)

## Güvenlik ve Gizlilik Modeli

GoodTunnel, tamamen cihaz üzerinde (on-device) çalışan yerel bir ağ tünelidir ve **OWASP MASVS** güvenlik ilkelerini temel alır:

- **Sıfır Telemetri:** Uygulama hiçbir analitik, çökme raporu veya kullanım verisi toplamaz.
- **Trafik İçeriği Kaydedilmez:** Tanılama kayıtları yalnızca durum kodları ve maskelenmiş özetler içerir; tam URL, `Authorization`, `Cookie`, token, şifre veya düz SSID bilgisi asla saklanmaz.
- **Şifreli Yerel Depolama:** Tercihler, özel profiller ve test alan adları Android Keystore (`AES/GCM/NoPadding`, 256-bit) ile şifrelenir.
- **Yedekleme ve Veri Çıkarımı Koruması:** `android:allowBackup="false"`, `data_extraction_rules.xml` (Android 12+ Cloud/D2D hariç tutma) ve `network_security_config.xml` (`cleartextTrafficPermitted="false"`) aktiftir.
- **Sıkı Allowlist Argüman Doğrulaması:** İçe aktarılan JSON veya `goodtunnel://profile/v1?...` profil bağlantıları sıkı izin listesi (allowlist) ile filtrelenir; dosya erişimi, süreç çatallama (`-D`) veya yerel ağa bağlama (`-i 0.0.0.0`) bayrakları reddedilir.
- **Fail-Closed Native Koruma:** `VpnService.protect(fd)` başarısız olduğunda soket kapatılır (`EACCES`), korumasız soket döndürülmez.
- **RAM-Only Canlı DNS Monitörü:** Canlı DoH çözümleme listesi yalnızca bellekte tutulur ve uygulama/tünel kapandığında silinir.

## Güvenlik Açığı Bildirimi

Bir güvenlik açığı, DNS/IPv6 sızıntısı veya veri ihlali riski tespit ederseniz:
1. Lütfen açığı herkese açık bir Issue olarak paylaşmayın.
2. GitHub üzerinden **Security Advisories (Private Vulnerability Reporting)** aracılığıyla veya depo sahibiyle doğrudan iletişime geçerek yeniden üretme adımlarını paylaşın.
3. Bildirilen güvenlik açıkları öncelikli olarak incelenir ve birim güvenlik testleriyle (`SecurityHardeningTest`) birlikte yamalanır.
