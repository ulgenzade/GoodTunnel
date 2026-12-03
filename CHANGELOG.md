# Güncelleme Geçmişi (Changelog)

Bu belgede GoodTunnel sürümlerinde eklenen yeni özellikler, iyileştirmeler ve hata düzeltmeleri sade ve şeffaf bir şekilde özetlenmektedir.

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
