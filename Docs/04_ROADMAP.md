# 04 — Yol Haritası

Süre vaadi yoktur. Gemini'nin 8 günlük planı yalnızca M1–M3 iskeleti için makul olabilir (YORUM).

| Aşama | İş | Çıkış ölçütü |
| --- | --- | --- |
| M0 | Kaynak doğrulama (06 numaralı dosya) | Commit listesi, lisans tablosu, ciadpi UDP kararı, build tekrarlanabilir |
| M0b | Elle operatör testi (ByeByeDPI/DPIMech ile): Superonline WiFi + TT mobil; 3 test: API/web, CDN/asset, UDP oyun | Profil × test sonuç matrisi |
| M1 | VPN iskeleti: Kotlin servis, izin akışı, TUN, foreground bildirimi | Aç/kapat, sızıntı yok |
| M2 | Sistem geneli yönlendirme, IPv4/IPv6, protect, DoH/DoT | Temel web ve uygulamalar çalışır |
| M3 | ciadpi profil motoru, log, unit testler | Seçili alan adlarında ölçülebilir başarı |
| M4 | UDP/QUIC: oturum, QUIC modu, oyun/ses testleri | Roblox ve Discord UDP senaryoları |
| M5 | Akıllı seçici, ağ başına profil, profil JSON şeması | WiFi/mobil için ayrı profil |
| M6 | Compose arayüz, tanılama, içe/dışa aktarma | Hata kullanıcıya anlaşılır |
| M7 | Stabilite: pil, ısı, ağ geçişi, uzun test, crash/ANR | Regresyon raporu |
| M8 | Yayın: imzalı APK, lisans bildirimi, gizlilik, Obtainium/IzzyOnDroid | GitHub sürümü |
