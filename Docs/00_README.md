# Android DPI Bypass — Antigravity Proje Paketi

Hazırlayan: Claude (Anthropic), 27 Kasım 2026. Üç bağımsız raporun (Claude, GPT, Gemini) sentezidir.

## Okuma sırası
1. `01_PROJECT_SPEC.md` — hedef, kapsam, gereksinimler
2. `02_ARCHITECTURE.md` — mimari ve teknoloji kararları
3. `03_PROFILES_AND_STRATEGY.md` — profil şeması, Türkiye profilleri, seçici
4. `04_ROADMAP.md` — kilometre taşları
5. `05_TEST_PLAN.md` — test matrisi
6. `06_VERIFICATION_TASKS.md` — M0: kodlamadan ÖNCE yapılacak doğrulamalar
7. `07_PROMPT.md` — ilk görev prompt'u

## Çalışma kuralları
- M0 (06 numaralı dosya) bitmeden uygulama kodu üretme.
- Doğrulanmamış hiçbir özelliği iddia etme. Her bulguyu kaynak + commit hash ile yaz.
- Bu pakette "DOĞRULANDI", "DOĞRULANMADI" ve "YORUM" etiketleri vardır. DOĞRULANMADI olanları M0'da kontrol et.
- Çelişki bulursan sessizce birini seçme; hangi kaynağın ne dediğini tabloya yaz.
- Kapsam yerel çalışmadır: uzak sunucu, tünel hizmeti, harici VPN yok.

## Ek girdiler (kullanıcıda)
- `Android_DPI_Bypass_Teknik_Arastirma_Raporu_v1_0.docx` (GPT)
- `Android_DPI_Bypass___Evrensel_Ağ_Tüneli_Teknik_Mimari_ve_Yol_Haritası.pdf` (Gemini)
- Claude raporları 1–4 (Claude Docs)
