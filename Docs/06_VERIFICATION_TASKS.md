# 06 — M0: Kodlamadan Önce Doğrulama Görevleri

## A. Lisans ve kaynak (commit hash'leri kaydet)
| Bileşen | Beklenen | Durum | Görev |
| --- | --- | --- | --- |
| hev-socks5-tunnel | MIT | DOĞRULANDI (README) | LICENSE dosyasını commit'te teyit et |
| hufrea/byedpi (ciadpi) | MIT | DOĞRULANMADI (ikincil Rusça kaynak) | LICENSE'a bak |
| ByeDPIAndroid | GPL-3.0 | DOĞRULANMADI (GPT iddiası; fork'u GPL) | LICENSE'a bak |
| romanvht/ByeByeDPI | GPL-3.0 | DOĞRULANDI (ikincil) | LICENSE'a bak |
| DPIMech | GPL-3.0+ | DOĞRULANDI (F-Droid) | Kaynak kodunu incele |
| GDPI for Android | AGPL-3.0 | DOĞRULANMADI (GPT) | Repo ve lisansı bul |
| SocksTun | ? | DOĞRULANMADI (GPT) | Repo ve lisansı bul |

## B. Teknik sorular (cevapsız)
1. **ciadpi SOCKS5 UDP ASSOCIATE destekliyor mu?** hev-socks5-tunnel UDP için standart ASSOCIATE modunu veya hev-socks5-server isteyen UDP-in-TCP modunu kullanır. Kaynak koddan doğrula.
2. ciadpi UDP'de gerçekten ne yapıyor (--udp-fake, --drop-udp 443)? Hangi hedeflerde etkili?
3. Roblox "Play için proxy desteği yok" iddiası (GPT, Roblox rehberi): kaynağı doğrula; Android TUN'da etkisi var mı?
4. Roblox'un RakNet tabanlı UDP kullandığı iddiası (Gemini): kaynak ara.
5. DPIMech neyi yapıyor, neyi yapmıyor? Yeni proje onlardan nasıl ayrışacak (ağ başına profil, topluluk listesi, tanılama)?
6. Superonline için çıkan profil (--disorder 3+s --tlsrec 3+s) Android'de gerçekten çalışıyor mu? (cihaz testi)

## C. İki hipotez (hangisi doğru, deneyle belirle)
- **H1 (Gemini, DOĞRULANMADI):** Menüyü açan araç TCP parçalıyor ama UDP geçirmiyor; haritayı yükleyen araç TLS el sıkışmasını bozuyor.
- **H2 (Claude, DOĞRULANMADI):** Roblox'un farklı alan adları (web/API ile CDN/oyun) farklı biçimde engelleniyor; tek profil ikisini birden açamıyor.
- İkisi birlikte doğru olabilir. 05 numaralı dosyadaki R1/R2/R3 testleriyle ayır.

## D. Çıktı (kod yok)
Commit hash'leri, bağımlılık ağacı, lisans tablosu, build adımları, riskler, UDP kararı, MVP dosya listesi, test planı güncellemesi.
