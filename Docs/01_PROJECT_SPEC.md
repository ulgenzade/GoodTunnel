# 01 — Proje Spesifikasyonu

## Hedef
Root gerektirmeyen, tamamen yerel çalışan, GoodbyeDPI benzeri bir Android uygulaması. Roblox ve Discord ilk kullanım örnekleri; hedef sistem geneli (tarayıcı, YouTube, diğer uygulamalar) DPI/DNS tabanlı engelleri aşmak.

## Kapsam dışı
- Uzak sunucuya/tünele bağımlı çözümler (WARP, WireGuard sunucusu vb.)
- IP bazlı engelleri aşma garantisi (yerel yöntemle mümkün değil; uygulama bunu tanılamada dürüstçe göstermeli)
- Kendi DPI motorunu sıfırdan yazmak (MVP'de)

## Kullanıcı bağlamı (test için)
- Ev: Superonline WiFi. Mobil: Türk Telekom.
- Gözlenen sorun: ByeDPI tabanlı iki uygulamadan biri haritaları yüklüyor ama ana menü açılmıyor; diğeri ana menüyü gösteriyor ama oyunda harita/içerik yüklenmiyor. Nedeni bilinmiyor (iki hipotez: bkz. 06).
- Proje GitHub'da herkese açık yayınlanacak; birden çok operatöre hitap etmeli.

## Gereksinimler
| Öncelik | Gereksinim | Kabul ölçütü |
| --- | --- | --- |
| P0 | VpnService + TUN, root yok | İzinle başlar/durur, sızıntı yok |
| P0 | Sistem geneli IPv4/IPv6 | Uygulama seçmeden tüm trafik işlenir |
| P0 | TCP/TLS desync | Profil bazlı, test edilebilir |
| P0 | UDP aktarımı | Çift yönlü, oturum eşleşmeli (M0'da ciadpi desteği doğrulanacak) |
| P0 | DNS (DoH/DoT) | Sızıntı testi geçer |
| P1 | Ağ başına profil (WiFi / mobil) | Ağ değişince profil değişir |
| P1 | Alan adı bazlı akıllı seçici | Çalışan profil önbelleğe alınır |
| P1 | QUIC (UDP 443) seçeneği | Aç/kapat veya fallback |
| P1 | Tanılama paneli | Aktif kural, DNS, hata türü; içerik loglanmaz |
| P1 | Uygulama bazlı dışlama (split tunneling) | addAllowed/DisallowedApplication |
| P2 | Topluluk profil listesi (uzaktan JSON) | İmzalı/doğrulanmış güncelleme, geri alma |

## Gizlilik ve güven
- Telemetri yok. Tüm veri cihazda.
- Loglarda trafik içeriği veya tam URL saklanmaz.
- Bağımlılıklar sürüm/commit pinli. Reproducible build hedefi.

## Dağıtım
GitHub Releases, IzzyOnDroid, Obtainium. Play Store'a güvenilmez.

## Lisans
Karar verilecek (öneri: GPL-3.0). Rakip/referans projeler GPL; MIT bileşenler (hev-socks5-tunnel doğrulandı, byedpi M0'da doğrulanacak) submodule olarak kullanılır.
