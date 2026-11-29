# 03 — Profiller ve Strateji

## Profil JSON şeması (öneri)
```json
{
  "schemaVersion": 1,
  "id": "tr-superonline",
  "name": "TR Superonline",
  "ciadpiArgs": ["--disorder", "3+s", "--tlsrec", "3+s"],
  "udp": { "mode": "default", "dropQuic": false },
  "dns": { "type": "doh", "server": "to-be-decided" },
  "tags": ["TR", "Superonline"],
  "verifiedOn": []
}
```
`verifiedOn`: topluluk testleri (operatör, bağlantı türü, tarih, sonuç). Bu alan topluluk PR'larıyla dolar.

## Başlangıç profilleri (GoodbyeDPI-Turkey → ciadpi, DOĞRULANDI: macOS README; Android'de cihaz testi şart)
| Profil | ciadpi argümanları | Windows karşılığı |
| --- | --- | --- |
| TR-Superonline | --disorder 3+s --tlsrec 3+s | alternative_superonline (--set-ttl 3) |
| TR-Genel-1 | --split 1+s --disorder 3+s --tlsrec 3+s --mod-http h,d | turkey_dnsredir (-5 --set-ttl 5) |
| TR-Alt-2 | --split 1+s --disorder 3+s --mod-http h,d | alternative2 |
| TR-Alt-3 | --disorder 1+s --tlsrec 1+s | alternative3 |
| TR-Alt-4 | --split 1+s --disorder 3+s --mod-http h,d | alternative4 |
| TR-Alt-5 | --split 1+s --tlsrec 1+s --mod-http h,d | alternative5 (-9) |
| TR-Alt-6 | --split 1+s --tlsrec 1+s | alternative6 (-9) |

Ek aday (SplitWire-Turkey macOS presetleri): `-s 1 --tlsrec 1+s`, `-s 2 --tlsrec 1+s`, `--disorder 1 --auto=torst --tlsrec 1+s`, `-d 1+s --tlsrec 1+s`, `-o 1 --auto=torst`, `-o 1+s --tlsrec 1+s`.

Düşük gecikme profili (Gemini fikri): minimum manipülasyon; parametreler M0b sonuçlarıyla belirlenecek.

## Akıllı seçici tasarımı (YORUM; projenin asıl değeri)
1. Hedef alan adı listesi: Roblox (web/API, CDN/asset), Discord (web/API, CDN, ses), genel test siteleri.
2. Her profil için alan adı başına TCP/TLS bağlantı testi; UDP için ayrı test (M0 sonucuna bağlı).
3. Sonuç (ağ kimliği + alan adı → çalışan profil) yerelde önbelleklenir. Ağ kimliği: WiFi/mobil + SSID hash'i (SSID düz saklanmaz).
4. `--auto` ve `--hosts` grupları ile alan adı bazlı profil ataması.
5. Başarısız olursa kullanıcıya dürüstçe: "Bu alan adı IP/UDP seviyesinde engelli olabilir."
6. Otomatik deneme sınırlı ve geri alınabilir olmalı (GPT: aşırı karmaşıklık riski).

## Topluluk profil listesi
Repoda `profiles/*.json`. PR ile eklenir; her PR operatör, bağlantı türü, il, tarih, test sonucu içerir. Uzaktan güncelleme imzalı veya hash doğrulamalı olmalı.
