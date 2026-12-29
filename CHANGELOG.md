# Güncelleme Geçmişi (Changelog)

Bu belgede GoodTunnel sürümlerinde eklenen yeni özellikler, iyileştirmeler ve hata düzeltmeleri sade ve şeffaf bir şekilde özetlenmektedir.

---

## [2.2.2] - 2026-12-28

### YouTube, Android 14/15 DDR DNS ve QUIC Kararlılık Düzeltmeleri
- **Android 14/15 DDR (`_dns.resolver.arpa`) Bypass Düzeltmesi:** Sistem DDR keşif sorgularına `LocalDohProxy` üzerinden yerel `NOERROR / NODATA` yanıtı verilerek Android'in otomatik DoT/DoH yükseltmesiyle yerel DNS proxy, Canlı DNS Monitörü, `AAAA`/`HTTPS` filtreleri ve Reklam Engelleyici'yi atlaması engellendi.
- **IPv4-Öncelikli Hızlı Yönlendirme (`params.ipv6 = 0`):** IPv4-ağırlıklı Wi-Fi/mobil ağlarda YouTube ve diğer uygulamaların IPv6 kara deliğine takılmasını önlemek için `ciadpi` dual-stack ayarı `params.ipv6 = 0` ve `AF_INET` değerine alındı.
- **Temiz Sessiz QUIC (`UDP/443`) Düşürme:** Cronet tabanlı uygulamalarda (YouTube) önbellekli QUIC oturumlarında kilitlenmeye yol açabilen sahte ICMP/ICMPv6 Port Unreachable yanıtları kaldırıldı; DDR + `HTTPS (65)` `NODATA` ile birlikte temiz sessiz düşürme kullanılıyor.
- **Daha Dengeli El Sıkışma & Dayanıklılık:** İlk el sıkışma zaman aşımı `-T 4:2048` olarak ayarlandı; Her Zaman Açık VPN (Lockdown) modunda `DohResolver` soketleri `protect()` çağrısından önce `bind(0)` ile garanti altına alındı ve `hev-socks5-session-udp.c` içinde oturum kapatma (`terminate`) zaman aşımı yarışı giderildi.
- **Roblox Mağaza/Kapak Resimleri & Temiz 2-Aşamalı Fallback:** TUN `MTU 8500` ve upstream TCP akışı ile büyük Post-Quantum TLS 1.3 ClientHello paketlerinin tek parçada iletilmesi sağlandı; CDN IP zehirlenmesine yol açan 3. aşama `--fake -1 --ttl 5` ve `-u 600` kaldırılarak temiz 2-aşamalı `torst,redirect` fallback'e geçildi.
- **Profil Bazlı QUIC Varsayılanı & Yerleşik YouTube Bypass:** `dropQuic` varsayılanı profil ayarına saygı duyacak şekilde düzeltildi (`TR Alt-4` hariç varsayılan kapalı); `ALL_EXCEPT_BYPASS` modunda YouTube medya domainleri (`youtube.com`, `youtu.be`, `googlevideo.com`, `youtubei.googleapis.com`, `ytimg.com`, `ggpht.com`) yerleşik bypass listesine eklendi.
- **Korunan Kazanımlar:** Zero-Hop Direct UDP (Roblox/Discord Ses) ve HTTP/2 `OkHttp` DoH altyapısı eksiksiz korunuyor.

---

## [2.2.1] - 2026-12-28

### Zero-Hop Direct UDP, MTU 1400 & PQ-TLS 1.3 İyileştirmesi
- **Oyunlara Özel Ekspres UDP Hattı (Zero-Hop Direct UDP):** Oyun ve ses UDP trafiği (Roblox RakNet, Discord Ses) artık `ciadpi` SOCKS5 TCP kontrol hattını ve tek-thread UDP relay kuyruğunu tamamen atlayarak dual-stack (`AF_INET6`/`IPV6_V6ONLY=0`) UDP soketleri ve 512 KB tamponla doğrudan yönlendirilir; ekstra ping ve rubberbanding sıfırlanır.
- **Fragmentasyonsuz MTU `1400` & `IP_PMTUDISC_DONT`:** 4G/5G mobil veri, Wi-Fi ve PPPoE ağlarında UDP paket kaybını önlemek için TUN `MTU 1400` değerine alındı; `IP_PMTUDISC_DONT` / `IPV6_PMTUDISC_DONT` ile düşük MTU'lu ağlarda `EMSGSIZE` paket düşmesi engellendi.
- **İlk-Uçuş PQ-TLS 1.3 ClientHello Birleştirme:** Büyük Post-Quantum TLS 1.3 (`X25519MLKEM768`) ClientHello paketleri tünel girişinde (40 ms üst sınır, HTTP/diğer TCP için 0 ms gecikme, ilk segmentte `TF_ACK_NOW`) tek parça halinde birleştirilerek `ciadpi`'ye eksiksiz iletilir.

### 0.1 ms QUIC Fallback & HTTP/2 Şifreli DNS (DoH)
- **Anında ICMP / ICMPv6 Port Unreachable:** `UDP/443` (QUIC) paketleri sessizce düşürülmek yerine anında ICMP/ICMPv6 Port Unreachable ile yanıtlanarak tarayıcıların saniyelerce beklemeden ~0.1 ms'de TCP/TLS 1.3'e düşmesi sağlandı; tüm 9 varsayılan profilde `dropQuic: true` etkinleştirildi.
- **HTTP/2 Multiplexed DoH (`OkHttp 4.12.0`):** Tek paylaşımlı HTTP/2 bağlantı havuzu ve tünel açılışında arka plan `prewarm()` ile paralel DNS çözümleme hızlandırıldı.
- **Hedged Failover & Stale-While-Revalidate:** Birincil DoH `600 ms` içinde yanıt vermezse veya erken düşerse yedek DoH paralel yarışır; `2048` girdilik önbellek gerçek DNS TTL (`120–1800 sn`) değerini kullanır ve süresi dolan kayıtları `+600 sn` boyunca **0 ms'de** sunup arka planda sessizce yeniler.

### Dual-Stack IPv6, Kara Delik Kurtarma & 3-Katmanlı Fallback
- **Dual-Stack IPv6 (`params.ipv6 = 1`):** `ciadpi` üzerindeki IPv6 kısıtı kaldırılarak 5G/modern ağlardaki IPv6 bağlantıları tam desteklendi.
- **Blackhole Timeout Recovery & 3-Katmanlı Strateji:** İlk 2 KB el sıkışma için `-T 2.5:2048` zaman aşımı, `-u 600` (10 dk IP strateji önbelleği) ve 3 aşamalı `torst,redirect` fallback (`split+tlsrec` → `disorder+tlsrec` → `fake+ttl 5+split+tlsrec`) eklendi.
- **Yeni Test Hedefi:** `devforum.roblox.com` varsayılan strateji tarama listesine eklendi (toplam 16 hedef).

---

## [2.2.0] - 2026-12-28

### Android DPI, Tünel ve Post-Quantum TLS 1.3 Yenilemesi
- **Post-Quantum TLS 1.3 (`X25519MLKEM768`) Desteği:** Büyük `ClientHello` paketlerinin parçalanmasını önlemek için TUN `MTU 8500` olarak güncellendi; `ciadpi` tüm `ClientHello` paketini RAM'de eksiksiz alarak SNI alanını her bağlantıda yakalıyor.
- **Çift SNI Ayrıştırma:** `TR Genel-1`, `TR Alt-6` ve `TR Akıllı Desync (Auto-Torst)` profillerinde `--split 1 --split 1+s --tlsrec 1+s` düzenine geçildi; `TR Alt-5` ise `--split 1+s --tlsrec 1+s --mod-http h,d` olarak ayrıştırıldı.
- **5G & Mobil Kararlılık:** `goodtunnel_jni.c` içinde `-Wl,--wrap=setsockopt` ile `TCP_SYNCNT` en az `3` olarak sınırlandırıldı, `max_open` kapasitesi `2048`'e çıkarıldı ve `-Wl,--wrap=listen` ile en düşük backlog `128` yapıldı.
- **Dinamik Port & Temiz Fallback:** Rastgele yerel loopback portu (`20000..59999`), gerçek SOCKS5 el sıkışma doğrulaması (`awaitSocks5Ready`), temiz `-A torst` fallback ve kararsız `-L`/`-u` bayraklarının ayıklanması eklendi.

### Şifreli DNS (DoH) Performans ve Gizlilik İyileştirmeleri
- **Keep-Alive & Tek Uçuşlu (Single-Flight) Sorgular:** `LocalDohProxy` içinde HTTP Keep-Alive (+1x `Connection: close` yeniden deneme), eşzamanlı aynı sorgular için single-flight birleştirme ve `1024` girdilik TTL LRU önbellek eklendi.
- **0ms NODATA & Gizlilik Dostu Failover:** `AAAA` ve `HTTPS` kayıtlarında anlık boş yanıt (`NODATA`) ile gecikme azaltıldı; otomatik yedekleme yalnızca `Cloudflare ↔ Google` arasında çalışacak şekilde sınırlandırıldı (Quad9, Mullvad, AdGuard, Özel DoH başka sağlayıcıya gitmez).

### Play Protect Uyumluluğu, Yeni İmza & Arayüz
- **Play Protect Düzeltmesi:** `REQUEST_INSTALL_PACKAGES` izni ve kullanılmayan `FileProvider` kaldırıldı; uygulama içi güncelleme doğrudan resmi GitHub Releases sayfasına yönlendiriliyor.
- **Gizlilik Odaklı Yeni İmza Sertifikası:** Konum bilgisi içermeyen 4096-bit RSA sertifikaya (`CN=ulgenzade, O=GoodTunnel`) geçildi. *(Eski imza ile kurulu sürüm üzerine güncellenmez; önce eski sürümün kaldırılması gerekir.)*
- **Test Siteleri & Okunabilir Profiller:** Tanılama ve Ayarlar üzerinden 15 varsayılan test sitesini görüntüleme, özel test alan adı ekleme/kaldırma ve kesilmeden 3 satır okunan profil açıklamaları eklendi.

### Yeni: GoodTunnel Linux Masaüstü Uygulaması
- **Hafif Native Uygulama (`Rust + Tauri v2`):** Sıfır JVM bağımlılığı, `rustls` tabanlı TLS ve Obsidian Minimal masaüstü arayüzü ile **evrenselleştirilmiş `.AppImage`**, **`.deb`** ve **`.rpm`** paketleri.
- **Çift Çalışma Modu:** Root gerektirmeyen **Proxy modu** (GNOME/KDE otomatik sistem vekili) ve tüm uygulama/oyunları kapsayan **Sistem Geneli TUN modu** (`pkexec` + `hev-socks5-tunnel` + `iptables` / `nftables` desteği ve otomatik `trap cleanup`).
- **Ortak Profiller, Tarayıcı & Hata Raporu:** Android ile birebir aynı 9 profil, 15 hedefli strateji tarayıcı, RAM-only Canlı DNS Monitörü ve tek tıkla gizlilik korumalı **Hata Raporu Al** toplayıcısı.

---

## [2.1.0] - 2026-12-03

### Baştan Yenilenen Reklam Engelleyici
- **Doğrulanmış Filtre Listeleri ve Modüller:** uBlock Origin, AdGuard ve EasyList/EasyPrivacy filtre listeleri, 5 çevrimdışı yerleşik koruma modülü ve özel HTTPS liste desteği.
- **Tek Dokunuşla Koruma Seviyeleri:** Hafif, Dengeli ve Maksimum Gizlilik hazır profilleri ile hızlı yapılandırma.
- **Geçici Duraklatma ve Tam Ekran Yönetim:** 5 veya 15 dakikalık otomatik geri sayımlı duraklatma kısayolları ve tam ekran 4 sekmeli yönetim arayüzü.

### İstatistikler, Alan Adı Testi ve Hızlı Kurallar
- **Kalıcı Engelleme İstatistikleri:** Oturumlar arası saklanan engelleme sayacı, engelleme oranı (%) ve en çok engellenen 5 alan adı özeti.
- **Anlık Alan Adı Testi ve Günlükte Arama:** Bir alan adının hangi liste veya kural tarafından engellendiğini anında sorgulama ve Canlı DNS günlüğünde arama.
- **Otomatik İlk İndirme ve Toplu Kurallar:** İlk açılışta aktif listelerin ilerleme çubuğuyla otomatik indirilmesi, toplu kural ekleme ve panoya kopyala/yapıştır yedekleme.

### Özel Şifreli DNS (DoH) ve Akıllı Uyarılar
- **Elle Özel DoH ve Google DNS Desteği:** Özel DoH uç noktası doğrulaması ve Google DNS seçeneği; sızıntı testi ve profil tarayıcısına tam Özel DoH aktarımı.
- **Android Özel DNS (Private DNS) Uyarısı:** Sistem Özel DNS (DoT) açıkken dahili AdBlock ve canlı monitörün neden devre dışı kaldığını algılayıp kullanıcıyı uyaran akıllı kontrol.
- **Canlı Durum Senkronizasyonu ve `ciadpi` Rehberi:** VPN açıkken DNS ve QUIC değişikliklerinin ekrana ve bildirime anında yansıması; uygulama içi `ciadpi` parametre rehberi.

### Güvenlik Sıkılaştırmaları ve Performans
- **Ağ ve Bileşen Güvenliği:** SSRF ve HTTP yönlendirme (`instanceFollowRedirects = false`) koruması, widget işleminin `exported="false"` bileşene taşınması ve güçlendirilmiş yerel şifreleme.
- **Anlık Kural Güncellemesi:** Whitelist, blacklist ve liste aç/kapa işlemlerinde disk yeniden okunmadan RAM anlık görüntüsünün güncellenmesi.

---

## [2.0.0] - 2026-12-03

### Yeni Arayüz ve Görsel Tasarım
- **OLED Uyumlu Koyu Tema:** Tam siyah odaklı, kontrastı iyileştirilmiş modern Material 3 arayüzü.
- **Akıcı Alt Gezinme Çubuğu:** Bağlan, Profiller, Tanılama ve Ayarlar sekmeleri arasında animasyonlu kapsül geçişi.
- **Yenilenen Bağlantı Ekranı:** Durum odaklı bağlan/kes alanı, canlı indirme ve yükleme hız akışı, hızlı profil seçim alt sayfası ve profil türü ayrımı.
- **Kategorize Edilmiş Ayarlar:** Tüm ayarlar *Ağ & DNS*, *Yönlendirme & İstisnalar*, *Otomasyon & Ağ Hafızası* ve *Sistem & Bakım* başlıkları altında düzenlendi.
- **Yenilenmiş Ana Ekran Widget'ı ve Özel İkon:** Uygulama bildirim alanı ve Hızlı Ayarlar (Quick Settings) için özel ikon ile modern görünümlü ana ekran widget'ı.

### Gelişmiş Hız Testi (Speedtest)
- **Çoklu Sağlayıcı Desteği:** **Cloudflare**, **Ookla** ve **LibreSpeed** altyapıları arasında seçim yapabilme ve istenen sağlayıcıyı **Varsayılan** olarak sabitleyebilme.
- **Canlı İbreli Hız Göstergesi:** İndirme ve yükleme fazlarında akıcı şekilde hareket eden yarım daire hız kadranı ve tek dokunuşla sonuç temizleme.
- **Aktif Sunucu Gösterimi:** Test sırasında otomatik seçilen veya belirlenen sunucunun konum ve adını (örneğin yönlendirilen Cloudflare veri merkezi veya seçili Ookla sunucusu) ekranda anlık gösterme.
- **Yenilenen Sunucu Seçim Ekranı:** Açılır alt sayfa (`BottomSheet`) üzerinden arama kutusuyla şehir veya operatör filtreleme.
- **32 Şehir için Anlık Ookla Sunucu Çekimi:** Türkiye genelinde 32 şehir için hızlı şehir çipleri; seçilen şehirde bulunan tüm operatör sunucularını anlık olarak çekme ve içinde operatör arama.

### Akıllı Ağ Geçişi (Smart Roaming) ve Kayıtlı Ağlar
- **Kayıtlı Ağlar Yönetimi:** Daha önce bağlanılan ve profil kaydedilen ağları listeleme, her ağ için atanmış profili görüntüleme/değiştirme, ağ adını düzenleme ve kayıt silme.
- **Otomatik Wi-Fi ve Operatör Adı Tespiti:** İsteğe bağlı konum izni verildiğinde bağlı olunan Wi-Fi ağının adını (SSID) ve mobil veride aktif operatör adını otomatik algılama (izin verilmezse gizlilik korunarak genel etiketle çalışmaya devam eder).
- **Ağ Değişiminde Otomatik Geçiş:** Wi-Fi ve mobil veri arasında geçiş yapıldığında o ağ için kaydedilmiş profile otomatik geçiş.

### Uygulama İçi Sürüm Notları ve Güncelleme Deneyimi
- **Tek Seferlik "Neler Yeni?" Ekranı:** Uygulama yeni bir sürüme güncellendiğinde ilk açılışta yalnızca bir kez açılan özet yenilik penceresi ve detaylı sürüm notlarına yönlendiren doğrudan bağlantı.
- **Ayarlar Üzerinden Tekrar Erişim:** Pencere bir kez görüldükten sonra tekrar otomatik açılmaz; istendiğinde *Ayarlar → Uygulama Güncellemesi → Son Sürüm Notları* üzerinden her zaman yeniden görüntülenebilir.
- **Uygulama İçi Güncelleme Kontrolü:** Cihaz mimarisine uygun sürümü GitHub Releases üzerinden denetleme, indirme ve kurulum ekranını başlatma akışı iyileştirildi.

### Kararlılık ve İyileştirmeler
- **Harici VPN Çakışma Düzeltmesi:** Başka bir VPN uygulaması devredeyken veya VPN yetkisi gerektiren durumlarda yaşanan bağlantı çakışmaları giderildi.
- **Tanılama Ekranı Kolaylıkları:** Tek dokunuşla BTK/strateji tarama, sızıntı testi ve hız testi sonuçlarını temizleme; Canlı DNS görünümünden alan adlarını tek adımda istisna (bypass) listesine ekleme.
- **Gizlilik ve Güvenilirlik:** Yerel tercih şifreleme düzeni korundu ve çoklu doğrulama testleriyle doğrulandı.

---

## [1.1.1] - 2026-12-01

- Türkiye operatör profilleri ve akıllı strateji tarayıcısı iyileştirildi.
- Yerel Şifreli DNS (DoH) ve native UDP/443 (QUIC) filtresi kararlılık güncellemeleri eklendi.
- Split Tunneling (Dışla / Yalnızca Seçilenler), Android Quick Settings Tile ve ana ekran widget'ı eklendi.
- Uygulama içi güncelleme kontrolü ve çoklu mimari APK paketlemesi yayınlandı.
