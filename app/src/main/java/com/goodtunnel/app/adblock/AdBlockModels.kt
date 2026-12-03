package com.goodtunnel.app.adblock

import kotlinx.serialization.Serializable

/**
 * Kullanıcı dostu, tanınmış kaynaklara göre gruplanmış reklam engelleyici kategorileri.
 */
enum class AdBlockCategory(val label: String) {
    BUILT_IN("Yerleşik Koruma Modülleri"),
    ADGUARD("AdGuard Resmi Filtreleri"),
    UBLOCK("uBlock Origin Resmi Filtreleri"),
    EASYLIST("EasyList & EasyPrivacy"),
    CUSTOM("Özel Listelerim")
}

/**
 * Kullanıcının kendi eklediği özel HTTPS filtre listesi tanımı.
 */
@Serializable
data class CustomAdBlockListConfig(
    val id: String,
    val name: String,
    val url: String
)

/**
 * RAM üzerinde tutulan son engellenen DNS sorgusu kaydı.
 */
data class BlockedQueryEntry(
    val domain: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Seçilebilir DNS tabanlı reklam/izleyici filtre listesi veya yerleşik koruma modülü tanımı.
 */
data class AdBlockFilterList(
    val id: String,
    val name: String,
    val description: String,
    val category: AdBlockCategory,
    val sourceUrl: String,
    val homepageUrl: String = "",
    val isBuiltIn: Boolean = false,
    val isCustom: Boolean = false,
    val estimatedRulesLabel: String = ""
)

/**
 * Tek dokunuşla seçilebilir koruma seviyeleri.
 */
enum class AdBlockProtectionLevel(
    val id: String,
    val label: String,
    val shortDesc: String,
    val listIds: Set<String>
) {
    LIGHT(
        id = "light",
        label = "Hafif",
        shortDesc = "Sıfır kırılma · Yerleşik + Türkçe + Zararlı",
        listIds = setOf(
            "core_mobile_ads",
            "core_web_ads",
            "core_trackers",
            "core_social",
            "core_telemetry",
            "adguard_turkish",
            "ublock_badware"
        )
    ),
    BALANCED(
        id = "balanced",
        label = "Dengeli",
        shortDesc = "Önerilen · + AdGuard DNS & Mobil",
        listIds = setOf(
            "core_mobile_ads",
            "core_web_ads",
            "core_trackers",
            "core_social",
            "core_telemetry",
            "adguard_turkish",
            "ublock_badware",
            "adguard_dns",
            "adguard_mobile"
        )
    ),
    MAX(
        id = "max",
        label = "Maksimum",
        shortDesc = "Tam gizlilik · + EasyList, EasyPrivacy & uBlock",
        listIds = setOf(
            "core_mobile_ads",
            "core_web_ads",
            "core_trackers",
            "core_social",
            "core_telemetry",
            "adguard_turkish",
            "ublock_badware",
            "adguard_dns",
            "adguard_mobile",
            "easylist",
            "easyprivacy",
            "ublock_filters",
            "ublock_privacy"
        )
    );

    companion object {
        fun match(enabledIds: Set<String>): AdBlockProtectionLevel? {
            val builtInAndRemote = enabledIds.filterNot { it.startsWith("custom-") }.toSet()
            return entries.firstOrNull { it.listIds == builtInAndRemote }
        }
    }
}

data class AdBlockUpdateProgress(
    val currentListName: String,
    val completedCount: Int,
    val totalCount: Int
)

data class TopBlockedDomain(
    val domain: String,
    val count: Long
)

data class DomainCheckExplanation(
    val domain: String,
    val blocked: Boolean,
    val reason: String,
    val sourceName: String
)

@Serializable
internal data class PersistedAdBlockStats(
    val dayKey: String = "",
    val todayBlocked: Long = 0L,
    val lifetimeBlocked: Long = 0L,
    val topDomainCounts: Map<String, Long> = emptyMap()
)

/**
 * Dahili reklam engelleyicinin canlı çalışma durumu ve istatistikleri.
 */
data class AdBlockStats(
    val enabled: Boolean = false,
    val totalBlockedCount: Long = 0L,
    val totalDnsQueries: Long = 0L,
    val todayBlockedCount: Long = 0L,
    val lifetimeBlockedCount: Long = 0L,
    val pausedUntilMs: Long = 0L,
    val activeRuleCount: Int = 0,
    val lastBlockedDomain: String? = null,
    val lastUpdatedAtMs: Long = 0L,
    val loadedListCounts: Map<String, Int> = emptyMap(),
    val listUpdatedAtMs: Map<String, Long> = emptyMap(),
    val topBlockedDomains: List<TopBlockedDomain> = emptyList()
) {
    val isPaused: Boolean
        get() = pausedUntilMs > System.currentTimeMillis()

    val blockRatePercent: Int
        get() = if (totalDnsQueries <= 0L) 0
        else ((totalBlockedCount * 100L) / totalDnsQueries).toInt().coerceIn(0, 100)
}

data class AdBlockUpdateResult(
    val updatedCount: Int,
    val failedListNames: List<String>,
    val totalActiveRules: Int
)

object AdBlockFilterPresets {

    // ------------------------------------------------------------------------
    // 5 Yerleşik Çevrimdışı Koruma Modülü (Her biri anlaşılır & içi gezilebilir)
    // ------------------------------------------------------------------------

    val CORE_MOBILE_ADS = AdBlockFilterList(
        id = "core_mobile_ads",
        name = "Mobil Uygulama & Oyun Reklamları",
        description = "Uygulama ve oyun içi reklam ağlarını (AdMob, Unity Ads, AppLovin, IronSource, Vungle vb.) engeller.",
        category = AdBlockCategory.BUILT_IN,
        sourceUrl = "",
        homepageUrl = "",
        isBuiltIn = true,
        estimatedRulesLabel = "Yerleşik"
    )

    val CORE_WEB_ADS = AdBlockFilterList(
        id = "core_web_ads",
        name = "Web Reklam Ağları & Bannerlar",
        description = "Web sitelerindeki banner, açılır pencere ve reklam borsalarını (DoubleClick, Taboola, Outbrain, Criteo vb.) engeller.",
        category = AdBlockCategory.BUILT_IN,
        sourceUrl = "",
        homepageUrl = "",
        isBuiltIn = true,
        estimatedRulesLabel = "Yerleşik"
    )

    val CORE_TRACKERS = AdBlockFilterList(
        id = "core_trackers",
        name = "İzleyici & Analitik Koruması",
        description = "Davranış takibi yapan analitik ve reklam profilleme sunucularını (Google Analytics, Adjust, AppsFlyer, Mixpanel vb.) engeller.",
        category = AdBlockCategory.BUILT_IN,
        sourceUrl = "",
        homepageUrl = "",
        isBuiltIn = true,
        estimatedRulesLabel = "Yerleşik"
    )

    val CORE_SOCIAL = AdBlockFilterList(
        id = "core_social",
        name = "Sosyal Medya Takip Koruması",
        description = "Meta/Facebook Pixel, TikTok, X (Twitter), Snapchat ve LinkedIn takip ile reklam isteklerini engeller.",
        category = AdBlockCategory.BUILT_IN,
        sourceUrl = "",
        homepageUrl = "",
        isBuiltIn = true,
        estimatedRulesLabel = "Yerleşik"
    )

    val CORE_TELEMETRY = AdBlockFilterList(
        id = "core_telemetry",
        name = "Cihaz Telemetri & Sistem Reklamları",
        description = "Xiaomi/MIUI, Samsung, Huawei, Yandex ve arka plan sistem telemetri sunucularını engeller.",
        category = AdBlockCategory.BUILT_IN,
        sourceUrl = "",
        homepageUrl = "",
        isBuiltIn = true,
        estimatedRulesLabel = "Yerleşik"
    )

    val BUILT_IN_MODULES: List<AdBlockFilterList> = listOf(
        CORE_MOBILE_ADS,
        CORE_WEB_ADS,
        CORE_TRACKERS,
        CORE_SOCIAL,
        CORE_TELEMETRY
    )

    // ------------------------------------------------------------------------
    // Resmi Doğrulanmış Uzak Filtre Listeleri (AdGuard, uBlock Origin, EasyList)
    // ------------------------------------------------------------------------

    val ADGUARD_DNS = AdBlockFilterList(
        id = "adguard_dns",
        name = "AdGuard DNS Filter",
        description = "Tüm cihazda reklam, izleyici ve zararlı alan adlarını engelleyen ana AdGuard DNS listesi.",
        category = AdBlockCategory.ADGUARD,
        sourceUrl = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
        homepageUrl = "https://adguard-dns.io/kb/general/dns-filtering-syntax/",
        estimatedRulesLabel = "~198K kural"
    )

    val ADGUARD_MOBILE = AdBlockFilterList(
        id = "adguard_mobile",
        name = "AdGuard Mobil Reklamlar",
        description = "Mobil web ve uygulamalardaki reklam ağlarına odaklanan resmi AdGuard filtresi.",
        category = AdBlockCategory.ADGUARD,
        sourceUrl = "https://filters.adtidy.org/extension/ublock/filters/11.txt",
        homepageUrl = "https://adguard.com/kb/general/ad-filtering/adguard-filters/",
        estimatedRulesLabel = "~920 kural"
    )

    val ADGUARD_TURKISH = AdBlockFilterList(
        id = "adguard_turkish",
        name = "AdGuard Türkçe Filtre",
        description = "Türkiye'deki haber, içerik ve alışveriş sitelerindeki yerel reklam sunucularını engeller.",
        category = AdBlockCategory.ADGUARD,
        sourceUrl = "https://filters.adtidy.org/extension/ublock/filters/13.txt",
        homepageUrl = "https://adguard.com/kb/general/ad-filtering/adguard-filters/",
        estimatedRulesLabel = "~200 kural"
    )

    val UBLOCK_FILTERS = AdBlockFilterList(
        id = "ublock_filters",
        name = "uBlock Origin — Temel Filtreler",
        description = "uBlock Origin ekibinin resmi reklam engelleme ve site düzeltme filtresi.",
        category = AdBlockCategory.UBLOCK,
        sourceUrl = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
        homepageUrl = "https://github.com/uBlockOrigin/uAssets",
        estimatedRulesLabel = "~100 kural"
    )

    val UBLOCK_PRIVACY = AdBlockFilterList(
        id = "ublock_privacy",
        name = "uBlock Origin — Gizlilik (Privacy)",
        description = "uBlock Origin resmi takipçi ve gizlilik koruma filtresi.",
        category = AdBlockCategory.UBLOCK,
        sourceUrl = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt",
        homepageUrl = "https://github.com/uBlockOrigin/uAssets",
        estimatedRulesLabel = "~100 kural"
    )

    val UBLOCK_BADWARE = AdBlockFilterList(
        id = "ublock_badware",
        name = "uBlock Origin — Zararlı Yazılım",
        description = "Zararlı yazılım, dolandırıcılık ve sahte site alan adlarına erişimi engeller.",
        category = AdBlockCategory.UBLOCK,
        sourceUrl = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt",
        homepageUrl = "https://github.com/uBlockOrigin/uAssets",
        estimatedRulesLabel = "~1.1K kural"
    )

    val EASYLIST = AdBlockFilterList(
        id = "easylist",
        name = "EasyList",
        description = "Adblock Plus ve uBlock Origin'in dünyaca bilinen ana reklam engelleme listesi.",
        category = AdBlockCategory.EASYLIST,
        sourceUrl = "https://easylist.to/easylist/easylist.txt",
        homepageUrl = "https://easylist.to/",
        estimatedRulesLabel = "~47K kural"
    )

    val EASYPRIVACY = AdBlockFilterList(
        id = "easyprivacy",
        name = "EasyPrivacy",
        description = "Web sitelerindeki gizli takipçileri ve analitik isteklerini engelleyen resmi gizlilik listesi.",
        category = AdBlockCategory.EASYLIST,
        sourceUrl = "https://easylist.to/easylist/easyprivacy.txt",
        homepageUrl = "https://easylist.to/",
        estimatedRulesLabel = "~47K kural"
    )

    val REMOTE_LISTS: List<AdBlockFilterList> = listOf(
        ADGUARD_DNS,
        ADGUARD_MOBILE,
        ADGUARD_TURKISH,
        UBLOCK_FILTERS,
        UBLOCK_PRIVACY,
        UBLOCK_BADWARE,
        EASYLIST,
        EASYPRIVACY
    )

    val ALL: List<AdBlockFilterList> = BUILT_IN_MODULES + REMOTE_LISTS

    val DEFAULT_ENABLED_IDS: List<String> = listOf(
        CORE_MOBILE_ADS.id,
        CORE_WEB_ADS.id,
        CORE_TRACKERS.id,
        CORE_SOCIAL.id,
        CORE_TELEMETRY.id,
        ADGUARD_DNS.id,
        ADGUARD_TURKISH.id
    )

    fun findById(id: String): AdBlockFilterList? = ALL.firstOrNull { it.id == id }

    fun toFilterList(custom: CustomAdBlockListConfig): AdBlockFilterList {
        return AdBlockFilterList(
            id = custom.id,
            name = custom.name,
            description = custom.url,
            category = AdBlockCategory.CUSTOM,
            sourceUrl = custom.url,
            homepageUrl = "",
            isBuiltIn = false,
            isCustom = true,
            estimatedRulesLabel = "Özel Liste"
        )
    }

    /**
     * Önceki sürümden (`core`, `turkish_ads` vb.) kalan filtre ID'lerini yeni yapıya güvenle geçirir.
     */
    fun migrateLegacyEnabledIds(rawIds: Collection<String>): List<String> {
        val result = LinkedHashSet<String>()
        for (id in rawIds) {
            when (id) {
                "core" -> {
                    result.add(CORE_MOBILE_ADS.id)
                    result.add(CORE_WEB_ADS.id)
                    result.add(CORE_TRACKERS.id)
                    result.add(CORE_SOCIAL.id)
                    result.add(CORE_TELEMETRY.id)
                }
                "turkish_ads" -> result.add(ADGUARD_TURKISH.id)
                else -> {
                    if (findById(id) != null || id.startsWith("custom-")) {
                        result.add(id)
                    }
                }
            }
        }
        return if (result.isEmpty()) DEFAULT_ENABLED_IDS else result.toList()
    }

    // ------------------------------------------------------------------------
    // Yerleşik Modül Alan Adı Setleri (100% Çevrimdışı Hazır)
    // ------------------------------------------------------------------------

    val CORE_MOBILE_ADS_DOMAINS: Set<String> = setOf(
        "doubleclick.net",
        "adservice.google.com",
        "adservice.google.com.tr",
        "googleadservices.com",
        "applovin.com",
        "applvn.com",
        "d.applovin.com",
        "rt.applovin.com",
        "ms.applovin.com",
        "unityads.unity3d.com",
        "adserver.unityads.unity3d.com",
        "auction.unityads.unity3d.com",
        "config.unityads.unity3d.com",
        "webview.unityads.unity3d.com",
        "supersonicads.com",
        "ironsrc.com",
        "outcome-ssp.supersonicads.com",
        "init.supersonicads.com",
        "vungle.com",
        "ads.api.vungle.com",
        "events.api.vungle.com",
        "chartboost.com",
        "live.chartboost.com",
        "inmobi.com",
        "api.w.inmobi.com",
        "ads.mopub.com",
        "pangle.io",
        "pangleglobal.com",
        "adcolony.com",
        "ads30.adcolony.com",
        "events3alt.adcolony.com",
        "tapjoy.com",
        "tapjoyads.com",
        "mintegral.com",
        "rayjump.com",
        "smaato.net",
        "startappservice.com",
        "startappexchange.com",
        "liftoff.io",
        "ads.liftoff.io",
        "bidmachine.io"
    )

    val CORE_WEB_ADS_DOMAINS: Set<String> = setOf(
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "partnerad.l.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "stats.g.doubleclick.net",
        "cm.g.doubleclick.net",
        "ads.youtube.com",
        "s.youtube.com",
        "taboola.com",
        "trc.taboola.com",
        "cdn.taboola.com",
        "outbrain.com",
        "widgets.outbrain.com",
        "log.outbrain.com",
        "criteo.com",
        "criteo.net",
        "bidder.criteo.com",
        "static.criteo.net",
        "pubmatic.com",
        "ads.pubmatic.com",
        "hbopenbid.pubmatic.com",
        "rubiconproject.com",
        "fastlane.rubiconproject.com",
        "pixel.rubiconproject.com",
        "openx.net",
        "rtb.openx.net",
        "casalemedia.com",
        "adroll.com",
        "d.adroll.com",
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "s.amazon-adsystem.com",
        "mads.amazon-adsystem.com",
        "adnxs.com",
        "ib.adnxs.com",
        "acdn.adnxs.com",
        "adsrvr.org",
        "match.adsrvr.org",
        "insight.adsrvr.org",
        "smartadserver.com",
        "mediamath.com",
        "pixel.mathtag.com",
        "adform.net",
        "track.adform.net",
        "revcontent.com",
        "mgid.com",
        "servicer.mgid.com",
        "adskeeper.co.uk"
    )

    val CORE_TRACKERS_DOMAINS: Set<String> = setOf(
        "google-analytics.com",
        "ssl.google-analytics.com",
        "app-measurement.com",
        "adjust.com",
        "app.adjust.com",
        "s2s.adjust.com",
        "appsflyer.com",
        "t.appsflyer.com",
        "launches.appsflyer.com",
        "inapps.appsflyer.com",
        "conversions.appsflyer.com",
        "branch.io",
        "api.branch.io",
        "api2.branch.io",
        "kochava.com",
        "control.kochava.com",
        "singular.net",
        "sdk-api-v1.singular.net",
        "flurry.com",
        "data.flurry.com",
        "amplitude.com",
        "api.amplitude.com",
        "api2.amplitude.com",
        "mixpanel.com",
        "api.mixpanel.com",
        "api-js.mixpanel.com",
        "segment.io",
        "api.segment.io",
        "cdn.segment.com",
        "bugsnag.com",
        "notify.bugsnag.com",
        "sessions.bugsnag.com",
        "scorecardresearch.com",
        "sb.scorecardresearch.com",
        "quantserve.com",
        "pixel.quantserve.com",
        "moatads.com",
        "z.moatads.com",
        "doubleverify.com",
        "adsafeprotected.com"
    )

    val CORE_SOCIAL_DOMAINS: Set<String> = setOf(
        "an.facebook.com",
        "pixel.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "ads-api.tiktok.com",
        "business-api.tiktok.com",
        "log-va.tiktokv.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "static.ads-twitter.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "tr.snapchat.com",
        "sc-analytics.appspot.com",
        "ads.pinterest.com",
        "trk.pinterest.com"
    )

    val CORE_TELEMETRY_DOMAINS: Set<String> = setOf(
        "an.yandex.ru",
        "ads.yandex.ru",
        "mc.yandex.ru",
        "adfox.yandex.ru",
        "appmetrica.yandex.ru",
        "ad.xiaomi.com",
        "sdkconfig.ad.xiaomi.com",
        "sdkconfig.ad.intl.xiaomi.com",
        "api.ad.xiaomi.com",
        "tracking.miui.com",
        "tracking.intl.miui.com",
        "data.mistat.xiaomi.com",
        "data.mistat.intl.xiaomi.com",
        "samsungads.com",
        "smetrics.samsung.com",
        "nmetrics.samsung.com",
        "analytics-api.samsunghealthcn.com",
        "metrics.icloud.com",
        "iadsdk.apple.com",
        "metrics.data.hicloud.com",
        "grs.hicloud.com",
        "logservice.hicloud.com"
    )

    fun builtInDomainsFor(moduleId: String): Set<String> = when (moduleId) {
        CORE_MOBILE_ADS.id -> CORE_MOBILE_ADS_DOMAINS
        CORE_WEB_ADS.id -> CORE_WEB_ADS_DOMAINS
        CORE_TRACKERS.id -> CORE_TRACKERS_DOMAINS
        CORE_SOCIAL.id -> CORE_SOCIAL_DOMAINS
        CORE_TELEMETRY.id -> CORE_TELEMETRY_DOMAINS
        else -> emptySet()
    }
}
