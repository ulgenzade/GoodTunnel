# GoodTunnel — M0 Kaynak Doğrulama ve Teknik Araştırma Raporu

**Tarih:** 2026-11-27  
**Kapsam:** [06_VERIFICATION_TASKS.md](file:///D:/Git/GoodTunnel/docs/06_VERIFICATION_TASKS.md) ve [07_PROMPT.md](file:///D:/Git/GoodTunnel/docs/07_PROMPT.md) kapsamındaki tüm M0 görevleri.  
**Yöntem:** Tüm hedef GitHub depoları `git clone --depth 1` / `git ls-remote` / GitHub REST API ile doğrudan incelenmiş; `LICENSE` dosyaları, `.gitmodules` alt modül pinleri ve C/Kotlin kaynak kodları satır düzeyinde doğrulanmıştır. Uygulama kaynak kodu üretilmemiştir.

---

## 1. İncelenen Depolar ve Doğrulanmış Commit Hash Tablosu

| Depo / Proje | URL | Varsayılan Dal | Doğrulanmış HEAD Commit Hash | Commit Tarihi | Durum / Not |
| --- | --- | --- | --- | --- | --- |
| **hufrea/byedpi** (`ciadpi`) | https://github.com/hufrea/byedpi | `main` | `e2684772fbda45f2ff4fc220922a010370534216` | 2026-11-04 | Doğrulandı |
| **heiher/hev-socks5-tunnel** | https://github.com/heiher/hev-socks5-tunnel | `main` | `d8a32b2289276f56433eecebb03650344db0b6ed` | 2026-11-26 | Doğrulandı |
| **dovecoteescapee/ByeDPIAndroid** | https://github.com/dovecoteescapee/ByeDPIAndroid | `master` | `43db0955de687d43f9473374dc7c5548eaa55359` | 2024-09-05 | Doğrulandı |
| **romanvht/ByeByeDPI** | https://github.com/romanvht/ByeByeDPI | `master` | `e0061427e7d1fea14b4178c908c5f8c2d60d8b3f` | 2026-11-26 | Doğrulandı |
| **halilkhrmn/dpimech-android** (`io.github.halilkhrmn.dpimech`) | https://github.com/halilkhrmn/dpimech-android | `main` | `1f8cea187c9fc857fb02e2f35505b26acf8be02c` | 2026-11-27 | Doğrulandı (F-Droid paketi) |
| **halilkhrmn/dpimech** (masaüstü) | https://github.com/halilkhrmn/dpimech | `main` | `1965d0a1f13d4996b6fb312be3a15db6108b489d` | — | Doğrulandı (`domains.json` / `default.json` kaynağı) |
| **unsalable/goodbydpi** (ve `unsalable/goodbyedpi`) | https://github.com/unsalable/goodbydpi | — | — | — | **404 Not Found** (depo mevcut değil / silinmiş) |
| **denemeajsdlr-ui/dpi-asici** | https://github.com/denemeajsdlr-ui/dpi-asici | `main` | `2d892dc842ba62eb13e07265895f14de69128ee9` | 2026-10-24 | Doğrulandı (Claude PDF s.8'de anılan depo) |
| **cagritaskn/GoodbyeDPI-Turkey** | https://github.com/cagritaskn/GoodbyeDPI-Turkey | `master` | `cb83565af1edfc6d80f53d98ca32a41fa6bc0862` | 2026-09-19 | Doğrulandı (`macos/README.md` eşleme tablosu mevcut) |
| **MrHakan/gdpi-android** (GDPI for Android) | https://github.com/MrHakan/gdpi-android | `main` | `d3b1f745b8dc3f5ae2213c912db4f96a6740190d` | 2026-10-27 | Doğrulandı |
| **heiher/sockstun** (SocksTun) | https://github.com/heiher/sockstun | `main` | `df7b2a0342079b2abf3a7030f41e9b77a23def14` | 2026-11-01 | Doğrulandı |
| **ValdikSS/GoodbyeDPI** (referans) | https://github.com/ValdikSS/GoodbyeDPI | `master` | `f593a276f9ec753889f80208c6a7c5cf455df94a` | 2026-01-19 | Doğrulandı |

---

## 2. Lisans Tablosu (`LICENSE` Dosyalarından Doğrulandı)

| Bileşen | 06'daki Beklenti | Gerçek `LICENSE` Dosyası / SPDX | Telif Sahibi / Not | GoodTunnel (GPL-3.0) ile Uyumluluk |
| --- | --- | --- | --- | --- |
| **hufrea/byedpi** | MIT (Doğrulanmamıştı) | **MIT** | `Copyright (c) 2024 hufrea` | Uyumlu (alt modül olarak güvenle kullanılır) |
| **heiher/hev-socks5-tunnel** | MIT (Doğrulandı) | **MIT** | `Copyright (c) 2022 hev` | Uyumlu (alt modül olarak güvenle kullanılır) |
| **dovecoteescapee/ByeDPIAndroid** | GPL-3.0 (Doğrulanmamıştı) | **GPL-3.0** | GNU General Public License v3, 29 June 2007 | Uyumlu (GoodTunnel GPL-3.0 ise aynı lisans) |
| **romanvht/ByeByeDPI** | GPL-3.0 (Doğrulandı) | **GPL-3.0** | GNU General Public License v3, 29 June 2007 | Uyumlu |
| **halilkhrmn/dpimech-android** | GPL-3.0+ (F-Droid) | **GPL-3.0** (`LICENSE`), README'de **GPL-3.0-or-later** | F-Droid: `io.github.halilkhrmn.dpimech` | Uyumlu (`GPL-3.0-or-later` → GPL-3.0 uyumlu) |
| **MrHakan/gdpi-android** | AGPL-3.0 (Doğrulanmamıştı) | **AGPL-3.0** | GNU Affero General Public License v3, 19 November 2007 | **DİKKAT:** AGPL-3.0 kod kopyalanırsa tüm proje AGPL-3.0 yükümlülüğüne girer; kod alınmamalı |
| **heiher/sockstun** | ? (Doğrulanmamıştı) | **MIT** | `Copyright (c) 2023 hev` | Uyumlu |
| **cagritaskn/GoodbyeDPI-Turkey** | — | **Apache-2.0** | Apache License v2.0 | Yalnızca **GPL-3.0** ile uyumlu (GPL-2.0 ile uyumsuz) |
| **ValdikSS/GoodbyeDPI** | — | **Apache-2.0** | Apache License v2.0 | Yalnızca **GPL-3.0** ile uyumlu |
| **denemeajsdlr-ui/dpi-asici** | — | **Lisans dosyası yok** (`NOASSERTION`) | Repo kökünde `LICENSE` dosyası bulunmuyor | **KOD ALINMAMALI** (varsayılan: All Rights Reserved) |
| **unsalable/goodbydpi** | — | **Bulunamadı (404)** | Repo erişilemiyor | Referans dışı |

**Lisans Kararı Doğrulaması:** GoodTunnel için **GPL-3.0** (veya `GPL-3.0-or-later`) seçimi, `MIT` alt modüller (`byedpi`, `hev-socks5-tunnel`) ve `Apache-2.0` kaynak fikir/parametre eşlemeleri (`GoodbyeDPI-Turkey`) ile tamamen uyumludur. `gdpi-android` (AGPL-3.0) ve `dpi-asici` (lisanssız) repolarından kaynak kod kopyalanmamalıdır.

---

## 3. Bağımlılık Ağacı ve Referans Projelerin Alt Modül Pinleri

### 3.1 Planlanan GoodTunnel Çekirdek Bağımlılık Ağacı

```text
GoodTunnel (Kotlin + Jetpack Compose, GPL-3.0)
├── hufrea/byedpi (ciadpi, MIT) — Yerel SOCKS5 proxy + DPI desync motoru
│   └── Sadece standart POSIX/Linux/Android NDK C kütüphanesi (ek git alt modülü yok)
└── heiher/hev-socks5-tunnel (MIT) — TUN <-> SOCKS5 köprüsü (lwIP + hev-task)
    ├── src/core               -> heiher/hev-socks5-core   @ 73e43fdafc401dcedcb153dd1040a1259b45311c (MIT)
    ├── third-part/hev-task-system -> heiher/hev-task-system @ ded55c412b3951bc7decb5cb3b9135701e762998
    ├── third-part/lwip        -> heiher/lwip              @ 8115cd6150ab32500db3d4d8bd8ad7ec6648534c
    └── third-part/yaml        -> heiher/yaml              @ 0c82efd10dc67b9e7f159d2c7f5d1dc3c1b5bc11
```

### 3.2 Referans Android Projelerinde Pinlenmiş Alt Modül Commit'leri

| Proje | `byedpi` Alt Modül Commit'i | `hev-socks5-tunnel` Alt Modül Commit'i | `hev` UDP Yapılandırması |
| --- | --- | --- | --- |
| **ByeDPIAndroid** | `078842b084853bc30f33eaaec7acc510cf67e560` | `677bb4530cfc867cd44d88d298960c8d8d9fbfad` | `udp: udp` (`ByeDpiVpnService.kt:192`) |
| **ByeByeDPI** | `ba532298de7b28cfe854aea83d061369d13ca290` | `4d6c334dbfb68a79d1970c2744e62d09f71df12f` | `udp: udp` (`NativeSession.kt:219`) |
| **dpimech-android** | `7efde1b1296eaaa187b70e951894dde17527489c` | `d9dca26c7ad0e494492244f0309e80ee583e739e` | `udp: 'udp'` (`TunnelConfig.kt:45`) |
| **sockstun** | — (genel SOCKS5 istemcisi) | `1711a443d72d89679c0a2044f36085358a101bc4` | `prefs.getUdpInTcp() ? "tcp" : "udp"` (`TProxyService.java:145`) |
| **gdpi-android** | — (Kotlin `DesyncProxy.kt` kullanır) | `app/src/main/jni/` içinde gömülü | `udp: 'udp'` (`BypassVpnService.kt:213`) |

---

## 4. Kritik Teknik Doğrulama: `ciadpi` SOCKS5 UDP ASSOCIATE ve UDP Kararı

### 4.1 `hufrea/byedpi` Kaynak Kod İncelemesi (`e2684772...`)

1. **SOCKS5 `UDP ASSOCIATE` (`CMD=0x03`) Desteği: VAR (Varsayılan Açık)**
   - `proxy.h:64`: `#define S_CMD_AUDP 0x03` tanımlıdır.
   - `main.c:54`: `params.udp = 1` ile varsayılan olarak aktiftir (`-U, --no-udp` ile `params.udp = 0` yapılır: `main.c:79, 787`).
   - `proxy.c:941-948` (`handle_s5()`): `S_CMD_AUDP` komutu geldiğinde `params.udp` aktifse `udp_associate(pool, val, dst)` çağrılır.
   - `proxy.c:555-625` (`udp_associate()`): Uzak taraf için `remote_sock(&addr, SOCK_DGRAM)` (bkz. `proxy.c:447-483` — içinde `socket_mod()` aracılığıyla `protect(fd, params.protect_path)` da çağrılır!), istemci tarafı için `nb_socket(..., SOCK_DGRAM)` açar, `bind()` ile yerel port alır ve RFC 1928 uyumlu SOCKS5 yanıtını (`s5_set_addr`) istemciye döndürür.
   - `proxy.c:800-894` (`on_udp_tunnel()`): Çift yönlü UDP aktarımını (istemci → `udp_hook` → uzak sunucu ve uzak sunucu → `s5_set_addr` → istemci) yürütür.

2. **`--udp-fake` (`-a`) Gerçekte Ne Yapar?**
   - `desync.c:706-744` (`desync_udp()`) ve `extend.c:812-836` (`udp_hook()`): `ciadpi` UDP datagramlarını **bölmez veya sırasını değiştirmez (split/disorder yapmaz)**.
   - Yalnızca `-K udp` (`IS_UDP`) ve `--round` koşulu sağlanırsa (`dp->udp_fake_count != 0`), TTL'i `dp->ttl ? dp->ttl : DEFAULT_TTL` (varsayılan `8`, `desync.c:32`) değerine düşürüp `dp->udp_fake_count` adet sahte paket (`--fake-data` veya 64 baytlık `0x00` dizisi `packets.c:53`) gönderir, ardından TTL'i `params.def_ttl`'e döndürüp gerçek UDP paketini `send()` ile yollar.
   - **Etki alanı:** Yalnızca QUIC Initial veya ilk UDP/STUN el sıkışmasına imza (DPI) tabanlı müdahale eden filtrelere karşı geçerlidir; IP/port bazlı UDP blokajını aşamaz.

3. **`--drop-udp` Seçeneği: YOKTUR**
   - `hufrea/byedpi` `main.c:67-210` ve tüm `.c`/`.h` dosyalarında `--drop-udp` diye bir seçenek **bulunmamaktadır**.
   - Yalnızca `-U, --no-udp` (tüm UDP association isteklerini reddeder; bu açılırsa DNS UDP:53 ve oyun/ses UDP'si de kesilir) ve `-Y, --drop-sack` (Linux TCP SACK düşürme) vardır.
   - **Doğrulayıcı ek kanıt:** `dpimech-android/docs/DECISIONS.md` (#15 ve #23) da `ciadpi 0.17` gruplarıyla seçici olarak yalnızca `UDP/443` (QUIC) düşürülemediğini teyit eder ve bu işi TUN ile `hev-socks5-tunnel` arasına koyduğu `PacketFilter.kt` (`AF_UNIX SOCK_SEQPACKET`) ile çözer.

### 4.2 `hev-socks5-tunnel` + `ciadpi` Birlikteliğinde Kritik Mimari Kısıt (Fullcone vs 1-to-1 `connect()`)

Kaynak kod karşılaştırması önemli bir protokol/oturum farkı ortaya çıkarmıştır:

- **`hev-socks5-tunnel` tarafı (`heiher/lwip/src/core/udp.c:433-480`, `hev-socks5-tunnel.c:325-369`, `hev-socks5-session-udp.c:290-315`):**
  - `hev-socks5-tunnel`, **Fullcone NAT** mantığıyla çalışır: `udp_input()` bir uygulamadan gelen ilk pakette yalnızca `(src_ip, src_port)` bazlı yeni bir `udp_pcb` (`npcb`) ve buna karşılık bir `HevSocks5SessionUDP` oturumu oluşturur (`udp.c:470-480`).
  - Uygulama **aynı kaynak porttan** (`src_ip:src_port`) **farklı hedef IP/portlara** paket atarsa `hev-socks5-tunnel` yeni bir SOCKS5 UDP ASSOCIATE açmaz; mevcut oturum içinde her datagramın önüne güncel hedef `DST.ADDR:DST.PORT` başlığını koyarak gönderir.
- **`ciadpi` tarafı (`hufrea/byedpi/proxy.c:857-873`):**
  ```c
  if (!pair->addr.in.sin_port) {
      ...
      if (connect(pair->fd, &addr.sa, SA_SIZE(&addr)) < 0) ...
      pair->addr = addr;
  }
  ns = udp_hook(pair, data + offs, n - offs, &pair->addr);
  ```
  - `ciadpi`, bir `udp_associate` oturumundaki **ilk** datagramın hedef adresine `connect(pair->fd, ...)` yapar ve `pair->addr` alanını bu hedefe kilitler.
  - **Aynı `udp_associate` oturumu üzerinden sonraki paketlerde farklı bir hedef IP:port gelse bile `ciadpi` bu adresi görmezden gelir ve `send(pair->fd, ...)` ile paketi ilk hedefe yollar.**

### 4.3 Kesin UDP Kararı

- **Karar:** `hev-socks5-tunnel` yapılandırmasında **`udp: 'udp'` (standart SOCKS5 `UDP ASSOCIATE`)** kullanılmalıdır (`ByeDPIAndroid`, `ByeByeDPI`, `dpimech-android` ve `gdpi-android` projelerinin dördü de bu modu kullanmaktadır). `udp: 'tcp'` (`UDP-in-TCP`) özel `hev-socks5-core` uzantısıdır (`CMD=0x05`) ve `ciadpi` tarafından desteklenmez; zaten yerel süreçler arası bağlantıda gerekmez.
- **Kısıt ve Eylem Planı:** Her hedef için ayrı UDP soketi açan veya `connect()` kullanan uygulamalarda (ör. standart tek-sunuculu Discord ses akışı — `dpimech-android/docs/PLAN.md:166`'da da çalıştığı not edilmiştir) mevcut zincir ek yamasız çalışır. Ancak bir uygulama/oyun (ör. WebRTC ICE/STUN veya Roblox RakNet çoklu sunucu/relay yoklaması) **aynı yerel kaynak UDP portundan birden fazla uzak IP:port'a** paket gönderirse `ciadpi` 2. ve sonraki hedefleri kıracaktır. Bu durum M0b/M4 testlerinde (`R3`) gözlenirse `ciadpi` `proxy.c:on_udp_tunnel` üzerinde hedef değişiminde `sendto()` / soket eşlemesi yapan küçük bir yama (fork/patch) uygulanmalıdır.
- **QUIC (UDP/443) ve DNS (UDP/53) Kararı:** `ciadpi`'de `--drop-udp` olmadığı için, UDP/443 düşürme ve DoH yönlendirmesi TUN ↔ `hev-socks5-tunnel` arasında hafif bir paket filtresi (`PacketFilter`, `AF_UNIX SOCK_SEQPACKET` çifti) ile yapılmalıdır.

---

## 5. Çelişkiler ve Doğrulama Tablosu (Yan Yana Kaynaklar)

| Konu | Raporlardaki İddia | Doğrulanan Gerçek (Kaynak + Kanıt) |
| --- | --- | --- |
| **`ciadpi` UDP ASSOCIATE** | 06/07'de "DOĞRULANMADI"; 02'de `hev`'in `UDP-in-TCP` veya `ASSOCIATE` kullandığı yazıldı. | **Standart `UDP ASSOCIATE` (`0x03`) desteklenir** (`byedpi/proxy.c:555-625, 941-948`). Tek kısıt: 1-to-1 `connect(pair->fd)` (Fullcone değil). `hev-socks5-tunnel` Issue #17 ise GitHub API'de `410 Gone` döndü; buna karşın `hev-socks5-core/README.md` ve `hev-socks5-session-udp.c:480-483` iki modu (`udp` vs `tcp`) doğrudan doğruluyor. |
| **`--drop-udp 443`** | Claude PDF s.3: "`unsalable/goodbydpi` PR'ındaki `--drop-udp 443` UDP'nin kısmen ele alındığını düşündürüyor". | **Çelişki / Hatalı Varsayım:** `unsalable/goodbydpi` 404 (mevcut değil); `hufrea/byedpi` kaynak kodunda `--drop-udp` **yoktur**. UDP/443 (QUIC) düşürme `dpimech-android` (`PacketFilter.kt`) ve `gdpi-android` (`DesyncProxy.kt`) tarafından `ciadpi` dışında uygulanır. |
| **Roblox "Play için proxy desteği yok" & RakNet** | 06 B.3 (GPT): "Play için proxy desteği yok"; 06 B.4 (Gemini): "RakNet tabanlı UDP". | **Roblox Support (`en.help.roblox.com/hc/articles/203312880` ve eğitim/ağ rehberleri):** Oyun oturumları **UDP 49152–65535** portlarını dinamik kullanır; eğitim ağları rehberinde Experience Launch / **Play** akışının standart HTTP/HTTPS proxy'leri desteklemediği, proxy'lerin devre dışı bırakılması gerektiği belirtilir. **RakNet:** Resmi destek makalesi `203312880` protokol adını anmaz; ancak `wireshark-roblox`, `raknet-dissector` ve Roblox DevForum kaynakları ClientReplicator/ServerReplicator katmanının özelleştirilmiş **RakNet** UDP kullandığını doğrular. **TUN Etkisi:** Android `VpnService` şeffaf L3 TUN sağladığı için uygulama proxy ayarı gerekmez; ancak çoklu-hedef UDP soketi kullanılırsa `ciadpi` `connect()` sınırı tetiklenebilir. |
| **GDPI for Android & SocksTun** | 06 A: İkisi de "DOĞRULANMADI (GPT)". | **Doğrulandı:** `MrHakan/gdpi-android` (`d3b1f745...`) gerçekten **AGPL-3.0** ve Discord odaklıdır (`hev-socks5-tunnel` + Kotlin `DesyncProxy.kt`). `heiher/sockstun` (`df7b2a03...`) **MIT** lisanslıdır ve `hev-socks5-tunnel` referans uygulamasıdır. |
| **DPIMech neler yapıyor?** | 06 B.5: "Kurulum sihirbazıyla site testi + strateji seçimi (GPL-3.0+)". | **Doğrulanandan çok daha kapsamlı (`dpimech-android` `1f8cea18...`):** Sihirbaz + Strategy Lab, AS numarası (`ipwho.is`) ve MCC+MNC bazlı ağ başına bellek, `PacketFilter` ile DoH + QUIC (UDP/443) anahtarı, DNS reklam engelleyici (AdAway listeleri), uzak `default.json` + `domains.json` + `ByeDPIManager` strateji güncellemesi, watchdog, widget, QS tile, kısayollar, always-on VPN. |
| **GoodbyeDPI-Turkey → ciadpi eşlemesi** | 03'te macOS README tablosu aktarılmış. | `cagritaskn/GoodbyeDPI-Turkey` `macos/README.md:122-139` ile **satır satır doğrulandı** (`TR-Superonline`: `--disorder 3+s --tlsrec 3+s` vb.). Yalnız `macos/README.md:20-23`'ün *"byedpi'da TTL tabanlı sahte paket macOS/BSD için desteklenmez"* uyarısına dikkat: Android Linux çekirdeği olduğu için `ciadpi` `IP_TTL` / `--fake` / `--ttl` destekler (`byedpi/desync.c:215, 728`), ancak cihaz testine tabidir. |

---

## 6. Windows WinDivert vs Root'suz Android TUN Davranış Farkları

| Boyut | Windows (`ValdikSS/GoodbyeDPI` + WinDivert) | Root'suz Android (`VpnService` + `hev-socks5-tunnel` + `ciadpi`) | Kaynak Kanıt |
| --- | --- | --- | --- |
| **Çalışma Katmanı** | Çekirdek sürücüsü (WinDivert) ile ham L3/L4 paket yakalama ve enjeksiyon | Userspace `VpnService` L3 TUN → `hev-socks5-tunnel` (lwIP) TCP/UDP sonlandırma → yerel SOCKS5 `ciadpi` → `protect()` edilmiş yeni işletim sistemi soketleri | `GoodbyeDPI/README.md`, `hev-socks5-tunnel.c`, `byedpi/proxy.c` |
| **TCP Akış Semantiği** | İstemci–sunucu arasında tek uçtan uca TCP akışı korunur; paketler yerinde bölünür/değiştirilir | TCP akışı `hev` içinde **sonlandırılır (terminate)** ve `ciadpi` tarafından yeni bir OS TCP soketiyle **yeniden kurulur** | `hev-socks5-tunnel/src/hev-socks5-session-tcp.c`, `byedpi/proxy.c:486-515` |
| **Sahte Paket Hileleri** | `--wrong-chksum`, `--wrong-seq`, `--set-ttl`, `--auto-ttl`, `--fake-from-hex` | Ham TCP checksum/SEQ bozma **YOKTUR**. Yalnızca `setsockopt` üzerinden `--ttl` (`IP_TTL`), `--md5sig` (Linux çekirdeğinde açıksa; bazı Android'lerde kapalı olabilir), `--oob` (`MSG_OOB`) vardır | `GoodbyeDPI/README.md:50-71`, `byedpi/README.md:125-184` |
| **Gelen DPI Paketlerini Düşürme** | `-p` (passive DPI RST/302 drop) ve `--ip-id` ile gelen sahte cevapları düşürür | **YOKTUR**; userspace soket gelen IP/TCP başlığını görüp düşüremez | `GoodbyeDPI/README.md:26,38`, `byedpi/README.md` |
| **`--disorder` Mekanizması** | Ham paketleri ters sırada doğrudan hatta enjekte eder (`--reverse-frag`) | Linux'ta ilk parçayı `TTL=1` ile gönderip sunucu **SACK** retransmisyonuna dayanır; `-Y --drop-sack` Linux'a özeldir | `byedpi/README.md:197-216` |
| **QUIC / DNS Kontrolü** | WinDivert filtresi ile doğrudan `-q` (UDP/443 drop) ve `--dns-addr` (port 53 yönlendirme) | `ciadpi` UDP/443 seçici düşüremez; TUN ↔ `hev` arasında `PacketFilter` (veya VPN DNS yönlendirme) gerekir | `dpimech-android/DECISIONS.md` #13, #15, #23 |
| **Döngü Koruması** | Gerekmez (sürücü outbound arayüzü ayırır) | Zorunlu: `ciadpi` soketleri `VpnService.protect()` (`--protect-path`) ile veya uygulamanın kendi paketini `addDisallowedApplication` dışı bırakarak korunmalıdır | `byedpi/extend.c:192, 840`, `dpimech-android/DECISIONS.md` #9 |

---

## 7. Mimari Doğrulama, Ayrışma Stratejisi ve Riskler

### 7.1 Mimari Karar Değerlendirmesi (`Kotlin + Compose + ciadpi & hev-socks5-tunnel submodule`)

**Karar: DOĞRULANDI (3 Kritik Uyarlama ile).**  
`ByeDPIAndroid`, `ByeByeDPI` ve `dpimech-android` projelerinin tamamı aynı çekirdek ikiliyi (`hev-socks5-tunnel` + `ciadpi`) alt modül olarak başarıyla kullanmaktadır. Sıfırdan Rust/C paket motoru yazmamak MVP için kesinlikle doğru karardır. Ancak referans incelemesi sonucunda mimariye şu **3 zorunlu düzeltme/iyileştirme** eklenmelidir:

1. **`ciadpi` Çalıştırma Modeli — Child Process (`libciadpi.so`) vs JNI:**  
   `ciadpi`, tüm ayarlarını global `struct params` (`main.c:49`) içinde tutan bir CLI programıdır. Aynı Android sürecinde JNI ile birden fazla test (akıllı seçici / lab) veya hızlı yeniden başlatma çalıştırmak global durum kirliliği riski taşır. `dpimech-android`'deki gibi `ciadpi`'yi `BUILD_EXECUTABLE` olarak derleyip `libciadpi.so` adıyla `nativeLibraryDir`'e (`jniLibs.useLegacyPackaging = true`) koymak ve ayrı alt süreç (process) olarak başlatmak çökme izolasyonu ve paralel alan adı/profil testi için **üstün yöntemdir**.
2. **TUN ↔ `hev-socks5-tunnel` Arasında `PacketFilter` Katmanı:**  
   `ciadpi` `--drop-udp` desteklemediğinden ve sistem DoH'u Android Private DNS dışındaki düz UDP:53 sorgularını yakalamak gerektiğinden, DoH veya QUIC engellemesi açıkken TUN dosya tanımlayıcısı ile `hev-socks5-tunnel` arasına `AF_UNIX SOCK_SEQPACKET` üzerinden çalışan hafif bir `PacketFilter` eklenmelidir.
3. **Döngü Koruması (`protect()` + `addDisallowedApplication`):**  
   Hem "tüm cihaz" hem "seçili uygulamalar" modunda sorunsuz çalışmak için **yalnızca** `addDisallowedApplication` yetmez (`addAllowedApplication` ile birlikte kullanılamaz). Bu nedenle: (a) "all except" modunda kendi paketimizi hariç tutmak, (b) "only selected" modunda kendi paketimizi eklememek **ve ek güvence olarak** `ciadpi`'ye `--protect-path` Unix soketi vererek tüm giden TCP/UDP soketlerini `VpnService.protect()` ile korumak en sağlam yaklaşımdır.

### 7.2 GoodTunnel, DPIMech'ten Nasıl Ayrışacak? (Gerekçe ve Konumlandırma)

`dpimech-android` halihazırda olgunlaşmış çok güçlü bir referanstır. GoodTunnel'in yalnızca "bir başka ByeDPI sarmalayıcısı" olmaması için net ayrışma alanları:
1. **Oyun/Ses Odaklı 3 Aşamalı Tanılama (`R1/R2/R3` ve Discord Ses):** DPIMech yalnızca HTTPS açılış (`SiteCheck` / TCP+TLS) testi yapar; UDP oyun/ses yolunu otomatik ölçmez. GoodTunnel; web/API (`R1`), CDN/asset (`R2`) ve gerçek UDP/STUN/oyun oturumu (`R3` / Discord ses) yollarını birbirinden ayırıp kullanıcıya *"TCP açık ama UDP veya IP engelli olabilir"* teşhisini net sunabilir.
2. **Çoklu-Hedef UDP Güvenilirliği:** `ciadpi`'nin `connect(pair->fd)` kısıtının oyun/WebRTC UDP'sini bozduğu senaryolarda kontrollü bir UDP relay yaması (veya seçenek) ile DPIMech/ByeByeDPI'nin çözemediği UDP senaryolarını hedeflemek.
3. **Sıfır Harici IP Servisi / Sıfır Telemetri Varsayılanı:** DPIMech ağ kimliği için `ipwho.is`'e cihaz IP'sini gönderir (F-Droid incelemesinde tartışma konusu olmuştur: `DECISIONS.md` #27). GoodTunnel ağ anahtarını yerel olarak (`transport + MCC/MNC + ağ arayüzü/karma`) oluşturup harici API'ye hiç çıkmadan gizlilik-öncelikli çalışabilir.
4. **Türkiye ISS Eşleme Profilleri ve Topluluk Doğrulama Matrisi:** `GoodbyeDPI-Turkey` / operatör bazlı (`Superonline`, `Türk Telekom` mobil vb.) kanıtlı profiller ve yapılandırılmış topluluk test kayıtları (`verifiedOn`).

### 7.3 Doğrulanmış Riskler

1. **Windows Build Riski (`hev-socks5-tunnel`):** `ByeByeDPI/README-en.md:62` açıkça *"hev_socks5_tunnel cannot be built on Windows. You will need to use WSL."* uyarısını verir (`hev-socks5-tunnel` `Android.mk`/third-part make yapıları POSIX kabuk/araç beklentileri nedeniyle Windows'ta `ndk-build.cmd` ile sorun çıkarabilir). Aktif geliştirme ortamımız Windows olduğu için **WSL2 veya Linux GitHub Actions** üzerinden build hattı kurulmalıdır.
2. **16 KB Sayfa Boyutu (Android 15+):** `dpimech-android/native/Application.mk` ve `ByeByeDPI` `APP_LDFLAGS` ile `-Wl,-z,max-page-size=16384` ve `APP_SUPPORT_FLEXIBLE_PAGE_SIZES := true` kullanır; Android 15+ uyumluluğu için zorunludur.
3. **Android 14+ Foreground Service ve VPN Kısıtları:** `FOREGROUND_SERVICE_SPECIAL_USE` veya uygun servis tipi, `VpnService.prepare()`'ın yalnızca kullanıcı eyleminde çağrılması (aksini yapmanın başka VPN'i sessizce kapatması: `dpimech-android/DECISIONS.md` #32).
4. **Tek VPN Slotu:** WARP, AdGuard veya diğer VPN'lerle eşzamanlı çalışmaz; UI açıkça uyarmalıdır.
5. **IzzyOnDroid AI Politikası:** `dpimech-android/docs/DECISIONS.md` #20'de belgelendiği üzere IzzyOnDroid üretken yapay zeka ile üretilen kodları reddedebilmektedir; dağıtım için GitHub Releases + Obtainium birincil kanal planlanmalı, F-Droid/IzzyOnDroid politikaları yayın öncesi teyit edilmelidir.
6. **IP Bazlı Engelleme:** Yerel DPI desync, IP/subnet seviyesinde engellenmiş oyun veya ses sunucularını açamaz.

---

## 8. Doğrulanmış Build Adımları

Referans alınan iki sağlam yöntem (`dpimech-android` `ndk-build` Gradle task'ı ve `ByeByeDPI` hibrit `ndk-build` + `CMake` yapısı) ışığında önerilen temiz `ndk-build` hattı (`dpimech-android` modeli; çünkü `hev-socks5-tunnel` üst akışta `Android.mk` korur):

1. **Önkoşullar:**
   - JDK 17+
   - Android SDK (API 36/37) + Android NDK (örn. NDK r27/r29; 16 KB page size desteği için güncel NDK)
   - **Host OS:** Linux veya **Windows üzerinde WSL2** (`hev-socks5-tunnel` `ndk-build` kısıtı nedeniyle)
2. **Alt Modül Kurulumu:**
   ```bash
   git submodule add https://github.com/hufrea/byedpi.git native/byedpi
   git submodule add https://github.com/heiher/hev-socks5-tunnel.git native/hev-socks5-tunnel
   git submodule update --init --recursive
   ```
   (Pinlenecek başlangıç commit'leri: `byedpi` `e2684772fbda45f2ff4fc220922a010370534216`, `hev-socks5-tunnel` `d8a32b2289276f56433eecebb03650344db0b6ed`.)
3. **Native `Android.mk` & `Application.mk` (Özet Sözleşme):**
   - `Application.mk`: `APP_ABI := arm64-v8a armeabi-v7a x86_64 x86`, `APP_PLATFORM := android-26`, `APP_SUPPORT_FLEXIBLE_PAGE_SIZES := true`, `APP_CFLAGS := -DPKGNAME=<paket/yolu> -DCLSNAME=TProxy -ffile-prefix-map=...`, `APP_LDFLAGS := -Wl,--build-id=none -Wl,-z,max-page-size=16384`.
   - `Android.mk`: `hev-socks5-tunnel/Android.mk` dahil edilir (`libhev-socks5-tunnel.so`), `byedpi` ise `BUILD_EXECUTABLE` (`LOCAL_MODULE := ciadpi`, `win_service.c` hariç `.c` dosyaları) ile derlenip Gradle senkronunda `libciadpi.so` olarak `jniLibs` içine kopyalanır (`jniLibs.useLegacyPackaging = true`).
4. **Derleme Komutu (Linux / WSL2):**
   ```bash
   ./gradlew :app:assembleDebug
   # Release (reproducible + dependency metadata kapalı):
   ./gradlew :app:assembleRelease
   ```
   `build.gradle.kts` içinde `dependenciesInfo { includeInApk = false; includeInBundle = false }` ve `isCrunchPngs = false` etkinleştirilmelidir.

---

## 9. MVP Dosya Listesi (Öneri — Kod Üretmeden Mimari Plan)

```text
GoodTunnel/
├── .gitmodules
├── build.gradle.kts / settings.gradle.kts / gradle/libs.versions.toml
├── native/
│   ├── Android.mk                     # hev-socks5-tunnel + ciadpi executable tanımı
│   ├── Application.mk                 # ABI, API 26, PKGNAME/CLSNAME, 16KB page size, reproducible flags
│   ├── byedpi/                        # git submodule (hufrea/byedpi @ e2684772...)
│   └── hev-socks5-tunnel/             # git submodule (heiher/hev-socks5-tunnel @ d8a32b22...)
├── core/ (Saf Kotlin JVM modülü — Android bağımlılığı yok, hızlı unit test)
│   ├── model/Profile.kt               # Schema v1 JSON profili, argümanlar, UDP/DNS ayarları
│   ├── profile/ProfileRepository.kt   # JSON parse/validate, TR başlangıç profilleri
│   ├── net/IpPacket.kt                # IPv4/IPv6 + UDP başlık ayrıştırma/yanıt üretimi (DNS/QUIC filtresi)
│   ├── net/DnsMessage.kt              # DNS wire format parser/builder
│   ├── net/DohClient.kt               # DoH/DoT istemcisi (doğrudan IP endpoint, fallback)
│   ├── net/TunnelFilter.kt            # UDP:53 -> DNS, UDP:443 -> QUIC drop/pass kararı
│   └── selector/SmartSelector.kt      # R1/R2/R3 + alan adı/ağ bazlı yerel önbellek
├── engine/ (Android Library — VpnService ve native köprü)
│   ├── TProxy.kt                      # hev-socks5-tunnel JNI sarmalayıcı (start/stop/stats)
│   ├── CiadpiProcess.kt               # libciadpi.so alt süreç + --protect-path Unix socket sunucusu
│   ├── TunnelConfig.kt                # hev-socks5-tunnel YAML üretici (udp: 'udp')
│   ├── PacketFilter.kt                # AF_UNIX SOCK_SEQPACKET köprüsü (DoH + QUIC drop)
│   ├── GoodTunnelVpnService.kt        # VpnService yaşam döngüsü, foreground bildirim, split tunnel
│   └── NetworkWatcher.kt              # Wi-Fi/Mobil ağ değişim algılama (yerel ağ kimliği)
└── app/ (Jetpack Compose UI)
    ├── MainActivity.kt / NavGraph.kt
    ├── ui/HomeScreen.kt               # Bağlan/Kes, aktif profil, ağ durumu, tek VPN uyarısı
    ├── ui/DiagnosticsScreen.kt        # R1/R2/R3 + Discord testleri, DNS/IPv6 sızıntı, canlı hata türü
    ├── ui/ProfilesScreen.kt           # Profil seçimi, içe/dışa aktarma, uygulama dışlama (split tunnel)
    └── qs/QuickTileService.kt         # Hızlı Ayarlar kutucuğu
```

---

## 10. Test Planı Güncellemesi ([05_TEST_PLAN.md](file:///D:/Git/GoodTunnel/docs/05_TEST_PLAN.md) İçin Eklemeler)

M0 bulguları ışığında `05_TEST_PLAN.md` aşağıdaki somut test maddeleriyle güncellenmelidir:

1. **M0b Elle Operatör Matrisi (Kodlamadan Önce):** `ByeByeDPI` ve `dpimech-android` (F-Droid / GitHub Release) kullanılarak Superonline WiFi + Türk Telekom mobil üzerinde `R1`, `R2`, `R3` ve Discord ses testleri çalıştırılmalı; özellikle `dpimech-android` üzerindeki QUIC açık/kapalı ve DoH açık/kapalı farkı kaydedilmelidir.
2. **UDP Multi-Target Regresyon Testi (Yeni — `ciadpi` Kısıtı Nedeniyle):**
   - **Tek hedefli UDP:** Aynı hedefe bağlı UDP soketi (Discord ses / echo testi) ile çift yönlü akış doğrulanır.
   - **Çok hedefli (connected olmayan) UDP:** Aynı yerel kaynak porttan 2 farklı uzak IP:port'a paket atan test istemcisiyle `ciadpi` `connect(pair->fd)` davranışının 2. hedefi bozup bozmadığı ölçülür; `R3` (Roblox `49152–65535` RakNet) bu açıdan ayrıca gözlenir.
3. **QUIC (UDP/443) vs Oyun UDP Ayrımı:** `PacketFilter` ile UDP/443 düşürülürken UDP/53 (DoH/DNS) ve UDP 49152–65535 (Roblox) / 50000–65535 (Discord ses) trafiğinin kesilmediği doğrulanır.
4. **`VpnService.protect()` Döngü Testi:** Hem "Tüm Uygulamalar" (kendi paketi hariç) hem "Yalnızca Seçili Uygulamalar" modunda `ciadpi` soketlerinin VPN döngüsüne girmediği (`--protect-path` loglarıyla) doğrulanır.
5. **Reproducible / Windows-WSL2 Build Testi:** GitHub Actions Linux runner ve yerel WSL2 üzerinde `ndk-build` + `./gradlew assembleRelease` temiz çıktısı ve `16 KB` ELF alignment (`llvm-objdump` / `zipalign`) kontrolü eklenir.
