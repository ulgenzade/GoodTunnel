# 02 — Mimari

## Akış
```
Uygulamalar
  → Android VpnService (TUN)
  → hev-socks5-tunnel   (TCP + UDP; MIT)
  → ciadpi              (yerel SOCKS5, 127.0.0.1; DPI desync)
  → VpnService.protect() ile korunmuş soketler
  → internet
```
Yan bileşenler (Kotlin): DNS çözümleyici (DoH/DoT), profil yöneticisi, akıllı seçici, tanılama paneli.

## Teknoloji kararları
| Katman | Seçim | Durum |
| --- | --- | --- |
| UI, servis, profil, seçici | Kotlin + Jetpack Compose | GPT, Gemini ve Claude hemfikir |
| Paket işleme motoru | ciadpi (hufrea/byedpi) + hev-socks5-tunnel, git submodule, NDK/CMake ile .so | GPT + Claude. Gemini özel Rust/C motor önerdi → MVP'de REDDEDİLDİ |
| Kotlin↔native köprü | JNI (ByeDPIAndroid'in yaklaşımı referans) | YORUM |
| Rust | Yalnızca ölçülmüş darboğaz varsa | GPT + Claude |

## Neden özel motor yok (YORUM)
- ciadpi, TTL'li sahte paket, OOB, disorder, tlsrec gibi soket seviyesi numaraları zaten uyguluyor.
- Veri yolu native (C) kalacağı için Kotlin GC'si gecikme sıçraması yaratmaz (Gemini'nin gerekçesi bu mimaride belirleyici değil).
- Gemini'nin 8 günlük planındaki "ham IP paket ayrıştırıcı + kural yönlendirici" 3 günde gerçekçi değil.

## Bilinen mimari riskler
1. **TUN→proxy semantiği (GPT):** Windows'ta WinDivert paketi doğrudan değiştirir; Android'de TCP akışı yerel proxy ile sonlandırılıp yeniden kurulur. Bazı desync davranışları farklı olabilir. Deneyle ölç.
2. **UDP zinciri:** hev-socks5-tunnel UDP'yi iki modda taşır: standart UDP ASSOCIATE (SOCKS5 sunucusu desteklemeli) veya UDP-in-TCP (hev-socks5-server gerektirir). ciadpi'nin UDP ASSOCIATE desteği DOĞRULANMADI. Desteklemiyorsa UDP için alternatif gerekir (karar M0'da).
3. **Tek VPN slotu:** Başka VPN/AdGuard ile birlikte çalışmaz; UI uyarmalı.
4. **DNS/IPv6 sızıntısı:** IPv4/IPv6 rota ve DNS politikası testi şart.
5. **Roblox Play proxy desteği (GPT iddiası, DOĞRULANMADI):** TUN şeffaf olduğu için proxy ayarı gerekmemeli; test et.

## Referans projeler
- ByeDPIAndroid (dovecoteescapee), ByeByeDPI (romanvht, GPL-3.0): aynı mimari
- DPIMech (F-Droid, GPL-3.0+): sihirbaz ile site testi + strateji seçimi — rakip/referans
- unsalable/goodbydpi (Android PR #6), dpi-asici: aynı zincir
- GDPI for Android (GPT; DOĞRULANMADI), SocksTun (GPT; DOĞRULANMADI)
