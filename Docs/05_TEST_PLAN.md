# 05 — Test Planı

Her test kaydı: uygulama sürümü, Android sürümü, ağ türü (WiFi/mobil), operatör, DNS durumu, profil, zaman damgası. Testler yalnızca kullanıcının erişim yetkisi olduğu ağlarda ve hizmetlerin kullanım koşullarına uygun yapılır.

## Üç ayrı Roblox testi (menü/harita sorununu ayırmak için)
| Test | Ne ölçer | Beklenen sinyal |
| --- | --- | --- |
| R1 Giriş + ana menü + oyun listesi | TCP/TLS, web/API alan adları | Menü yüklenir mi |
| R2 Avatar, simge, kapak görselleri | TCP/TLS, CDN/asset alan adları (GoodbyeDPI-Turkey'de bilinen sorun) | Görseller yüklenir mi |
| R3 Oyuna giriş + 10+ dk bağlantı | UDP 49152–65535 (Roblox resmi sayfası: DOĞRULANDI) | Oyun içi bağlantı kararlılığı |

Yorum tablosu:
- R1 geçiyor, R3 başarısız → UDP veya IP seviyesi (Gemini hipotezi güçlenir)
- R1 başarısız, R2 geçiyor (veya tersi) → alan adı bazlı farklı engel (Claude hipotezi güçlenir)
- Hiçbir profil R3'ü geçemiyorsa → IP/UDP engeli olasılığı; yerel DPI atlatma yetmez

## Discord
- Web/API, mesajlar, medya/CDN, ses kanalı (UDP), QUIC/UDP 443, arka planda yeniden bağlanma.

## Genel
- WiFi → mobil geçiş, IPv4/IPv6, VPN kapatınca normale dönüş, DNS/IPv6 sızıntısı, pil/RAM/ısı, uzun süreli test, başka VPN ile çakışma uyarısı.

## Operatör matrisi
Superonline WiFi ve Türk Telekom mobil ile başla (kullanıcının hatları). Topluluk PR'larıyla genişlet.
