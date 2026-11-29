package com.goodtunnel.app.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

enum class AppCategory(val label: String) {
    ALL("Tümü"),
    BROWSERS("Tarayıcılar"),
    GAMES("Oyunlar"),
    BANKING("Banka & Finans"),
    SOCIAL("Sosyal")
}

object AppListLoader {

    private val BROWSER_KEYWORDS = listOf(
        "chrome",
        "emmx",
        "firefox",
        "opera",
        "brave",
        "browser",
        "samsung.sbrowser"
    )

    private val GAME_KEYWORDS = listOf(
        "roblox",
        "supercell",
        "pubg",
        "riot",
        "valorant",
        "minecraft",
        "steam"
    )

    private val BANKING_KEYWORDS = listOf(
        "garanti",
        "isbank",
        "yapikredi",
        "akbank",
        "ziraat",
        "vakifbank",
        "halkbank",
        "qnb",
        "enpara",
        "papara",
        "tosla",
        "turkiye.gov"
    )

    private val SOCIAL_KEYWORDS = listOf(
        "discord",
        "whatsapp",
        "telegram",
        "instagram",
        "twitter",
        "reddit",
        "tiktok",
        "youtube"
    )

    fun loadInstalledApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val ownPackage = context.packageName

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        val launcherResolveByPkg = resolveInfos
            .mapNotNull { ri ->
                ri.activityInfo?.packageName
                    ?.takeIf { it.isNotBlank() }
                    ?.let { pkg -> pkg to ri }
            }
            .toMap()
        val launcherPackages: Set<String> = launcherResolveByPkg.keys

        val appInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }

        val installedMap = appInfos
            .asSequence()
            .filter { it.packageName.isNotBlank() && it.packageName != ownPackage }
            .associateBy { it.packageName }

        val fromInstalled = installedMap.values.map { info ->
            val label = runCatching { pm.getApplicationLabel(info).toString() }
                .getOrDefault(info.packageName)
                .trim()
                .ifEmpty { info.packageName }
            val isSystem = ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) &&
                !launcherPackages.contains(info.packageName)
            InstalledAppInfo(
                packageName = info.packageName,
                label = label,
                isSystemApp = isSystem,
                category = guessCategory(info.packageName, info)
            )
        }

        val extraLauncherApps = launcherPackages
            .asSequence()
            .filter { pkg -> pkg != ownPackage && !installedMap.containsKey(pkg) }
            .map { pkg ->
                val appInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                }.getOrNull()

                val label = if (appInfo != null) {
                    runCatching { pm.getApplicationLabel(appInfo).toString() }
                        .getOrNull()
                } else {
                    null
                } ?: runCatching { launcherResolveByPkg[pkg]?.loadLabel(pm)?.toString() }
                    .getOrNull()
                ?: pkg

                InstalledAppInfo(
                    packageName = pkg,
                    label = label.trim().ifEmpty { pkg },
                    isSystemApp = false,
                    category = guessCategory(pkg, appInfo)
                )
            }

        return (fromInstalled + extraLauncherApps)
            .distinctBy { it.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .toList()
    }

    private fun guessCategory(packageName: String, appInfo: ApplicationInfo?): AppCategory {
        val pkg = packageName.lowercase(Locale.ROOT)
        return when {
            BROWSER_KEYWORDS.any { pkg.contains(it) } -> AppCategory.BROWSERS
            BANKING_KEYWORDS.any { pkg.contains(it) } -> AppCategory.BANKING
            SOCIAL_KEYWORDS.any { pkg.contains(it) } -> AppCategory.SOCIAL
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                appInfo?.category == ApplicationInfo.CATEGORY_GAME) ||
                GAME_KEYWORDS.any { pkg.contains(it) } -> AppCategory.GAMES
            else -> AppCategory.ALL
        }
    }
}
