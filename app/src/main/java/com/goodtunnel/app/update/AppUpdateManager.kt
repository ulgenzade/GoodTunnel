package com.goodtunnel.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.goodtunnel.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class AppUpdateInfo(
    val latestVersion: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long
)

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FAILED
}

/**
 * Handles GitHub release checks, safe APK downloads, and system package installer launches.
 */
class AppUpdateManager(private val context: Context) {

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        try {
            val connection = openTrustedConnection(
                startUrl = GITHUB_LATEST_RELEASE_API,
                acceptHeader = "application/vnd.github+json"
            )
            try {
                val statusCode = connection.responseCode
                if (statusCode == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext Result.success(null)
                }
                if (statusCode !in 200..299) {
                    return@withContext Result.failure(
                        IOException("GitHub release check failed with HTTP $statusCode")
                    )
                }

                val declaredLength = connection.contentLengthLong
                if (declaredLength > MAX_API_RESPONSE_BYTES) {
                    return@withContext Result.failure(
                        IOException("GitHub API response exceeds max allowed size")
                    )
                }

                val responseBody = readLimitedUtf8(connection)
                val json = JSONObject(responseBody)
                if (json.optBoolean("draft", false)) {
                    return@withContext Result.success(null)
                }

                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isEmpty()) {
                    return@withContext Result.success(null)
                }

                val latestVersion = stripVersionPrefix(tagName)
                if (!isNewerVersion(latest = latestVersion, current = currentVersion)) {
                    return@withContext Result.success(null)
                }

                val releaseTitle = json.optString("name", "").trim().ifEmpty { tagName }
                val releaseNotes = json.optString("body", "")
                val rawHtmlUrl = json.optString("html_url", "").trim()
                val htmlUrl = if (isTrustedGithubUrl(rawHtmlUrl)) {
                    rawHtmlUrl
                } else {
                    GITHUB_RELEASES_WEB_URL
                }

                val assets = parseReleaseAssets(json.optJSONArray("assets"))
                val trustedApkAssets = assets.filter { isTrustedGithubUrl(it.downloadUrl) }
                val bestApk = pickBestApkAsset(
                    assets = trustedApkAssets,
                    supportedAbis = Build.SUPPORTED_ABIS.toList()
                )

                Result.success(
                    AppUpdateInfo(
                        latestVersion = latestVersion,
                        tagName = tagName,
                        releaseTitle = releaseTitle,
                        releaseNotes = releaseNotes,
                        htmlUrl = htmlUrl,
                        apkDownloadUrl = bestApk?.downloadUrl,
                        apkFileName = bestApk?.name,
                        apkSizeBytes = bestApk?.sizeBytes ?: 0L
                    )
                )
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val downloadUrl = info.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalArgumentException("No APK download URL available"))
        if (!isTrustedGithubUrl(downloadUrl)) {
            return@withContext Result.failure(SecurityException("Untrusted APK download URL"))
        }
        if (info.apkSizeBytes > MAX_APK_SIZE_BYTES) {
            return@withContext Result.failure(IOException("APK size exceeds max allowed limit"))
        }

        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            return@withContext Result.failure(IOException("Unable to create updates cache directory"))
        }
        updatesDir.listFiles()?.forEach { it.deleteRecursively() }

        val targetFile = resolveSafeUpdateFile(
            updatesDir = updatesDir,
            rawFileName = info.apkFileName,
            fallbackVersion = info.latestVersion
        )

        try {
            val connection = openTrustedConnection(startUrl = downloadUrl)
            try {
                val statusCode = connection.responseCode
                if (statusCode !in 200..299) {
                    return@withContext Result.failure(
                        IOException("APK download failed with HTTP $statusCode")
                    )
                }

                val declaredLength = connection.contentLengthLong
                if (declaredLength > MAX_APK_SIZE_BYTES) {
                    return@withContext Result.failure(
                        IOException("APK content length exceeds max allowed limit")
                    )
                }

                val totalBytes = when {
                    declaredLength > 0L -> declaredLength
                    info.apkSizeBytes > 0L -> info.apkSizeBytes
                    else -> -1L
                }

                var downloadedBytes = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                connection.inputStream.use { input ->
                    targetFile.outputStream().use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            downloadedBytes += read
                            if (downloadedBytes > MAX_APK_SIZE_BYTES) {
                                throw IOException("Downloaded APK exceeds max allowed limit")
                            }
                            output.write(buffer, 0, read)
                            if (totalBytes > 0L) {
                                onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(1f)
                Result.success(targetFile)
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            targetFile.delete()
            throw e
        } catch (t: Throwable) {
            targetFile.delete()
            Result.failure(t)
        }
    }

    fun launchApkInstaller(apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return InstallLaunchResult.FAILED
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return try {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settingsIntent)
                InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            } catch (_: Throwable) {
                InstallLaunchResult.FAILED
            }
        }

        return try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        } catch (_: Throwable) {
            InstallLaunchResult.FAILED
        }
    }

    fun openManualReleasePage(htmlUrl: String): Boolean {
        val safeUrl = if (isTrustedGithubUrl(htmlUrl)) htmlUrl else GITHUB_RELEASES_WEB_URL
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun openTrustedConnection(
        startUrl: String,
        acceptHeader: String? = null
    ): HttpURLConnection {
        if (!isTrustedGithubUrl(startUrl)) {
            throw SecurityException("Untrusted URL: $startUrl")
        }

        var currentUrl = startUrl
        var redirectCount = 0
        while (true) {
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "GoodTunnel-Android/${BuildConfig.VERSION_NAME}")
                if (acceptHeader != null) {
                    setRequestProperty("Accept", acceptHeader)
                }
            }

            val statusCode = connection.responseCode
            if (statusCode in REDIRECT_STATUS_CODES) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect response missing Location header (HTTP $statusCode)")
                }
                redirectCount++
                if (redirectCount > MAX_REDIRECTS) {
                    throw IOException("Too many redirects while connecting to GitHub")
                }
                val resolvedUrl = URI(currentUrl).resolve(location).toString()
                if (!isTrustedGithubUrl(resolvedUrl)) {
                    throw SecurityException("Untrusted redirect target: $resolvedUrl")
                }
                currentUrl = resolvedUrl
                continue
            }

            return connection
        }
    }

    private fun readLimitedUtf8(connection: HttpURLConnection): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var totalRead = 0L
        connection.inputStream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                totalRead += read
                if (totalRead > MAX_API_RESPONSE_BYTES) {
                    throw IOException("GitHub API response exceeds max allowed size")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun parseReleaseAssets(array: JSONArray?): List<ReleaseAsset> {
        if (array == null) return emptyList()
        val result = ArrayList<ReleaseAsset>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val name = item.optString("name", "").trim()
            val url = item.optString("browser_download_url", "").trim()
            val size = item.optLong("size", 0L).coerceAtLeast(0L)
            if (name.isNotEmpty() && url.isNotEmpty()) {
                result.add(ReleaseAsset(name = name, downloadUrl = url, sizeBytes = size))
            }
        }
        return result
    }

    private fun resolveSafeUpdateFile(
        updatesDir: File,
        rawFileName: String?,
        fallbackVersion: String
    ): File {
        val baseName = rawFileName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()
        val safeBase = baseName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
        val safeFallback = fallbackVersion
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
            .ifEmpty { "update" }
        val normalized = when {
            safeBase.isEmpty() -> "GoodTunnel-$safeFallback.apk"
            safeBase.endsWith(".apk", ignoreCase = true) -> safeBase
            else -> "$safeBase.apk"
        }
        val targetFile = File(updatesDir, normalized)
        val canonicalDir = updatesDir.canonicalPath
        val canonicalTarget = targetFile.canonicalPath
        if (!canonicalTarget.startsWith(canonicalDir + File.separator)) {
            throw SecurityException("Resolved update path escapes updates cache directory")
        }
        return targetFile
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_API =
            "https://api.github.com/repos/ulgenzade/GoodTunnel/releases/latest"
        const val GITHUB_RELEASES_WEB_URL =
            "https://github.com/ulgenzade/GoodTunnel/releases"
        const val GITHUB_CHANGELOG_WEB_URL =
            "https://github.com/ulgenzade/GoodTunnel/blob/main/CHANGELOG.md"

        private const val MAX_API_RESPONSE_BYTES = 1_048_576L
        private const val MAX_APK_SIZE_BYTES = 104_857_600L
        private const val MAX_REDIRECTS = 5
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val UPDATES_DIR_NAME = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val SUPPORTED_APK_ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        private val TRUSTED_GITHUB_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )

        fun isTrustedGithubUrl(rawUrl: String): Boolean {
            if (rawUrl.isBlank()) return false
            return try {
                val uri = URI(rawUrl)
                val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
                if (scheme != "https") return false
                if (uri.port != -1 && uri.port != 443) return false
                if (uri.userInfo != null) return false
                val host = uri.host?.lowercase(Locale.ROOT) ?: return false
                host in TRUSTED_GITHUB_HOSTS
            } catch (_: Throwable) {
                false
            }
        }

        fun isNewerVersion(latest: String, current: String): Boolean {
            val latestParts = parseNumericVersionParts(latest)
            val currentParts = parseNumericVersionParts(current)
            if (latestParts.isEmpty() || currentParts.isEmpty()) return false

            val maxLen = maxOf(latestParts.size, currentParts.size)
            for (index in 0 until maxLen) {
                val l = latestParts.getOrElse(index) { 0 }
                val c = currentParts.getOrElse(index) { 0 }
                if (l > c) return true
                if (l < c) return false
            }
            return false
        }

        fun pickBestApkAsset(
            assets: List<ReleaseAsset>,
            supportedAbis: List<String>
        ): ReleaseAsset? {
            val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
            if (apkAssets.isEmpty()) return null

            for (abi in supportedAbis) {
                val normalizedAbi = abi.lowercase(Locale.ROOT)
                if (normalizedAbi !in SUPPORTED_APK_ABIS) continue
                val abiRegex = Regex("(^|[^a-z0-9])${Regex.escape(normalizedAbi)}([^a-z0-9]|$)")
                val matched = apkAssets.firstOrNull { asset ->
                    abiRegex.containsMatchIn(asset.name.lowercase(Locale.ROOT))
                }
                if (matched != null) return matched
            }

            return apkAssets.firstOrNull {
                it.name.contains("universal", ignoreCase = true)
            } ?: apkAssets.firstOrNull()
        }

        private fun stripVersionPrefix(version: String): String {
            val trimmed = version.trim()
            return if (trimmed.startsWith("v", ignoreCase = true)) {
                trimmed.substring(1)
            } else {
                trimmed
            }
        }

        private fun parseNumericVersionParts(version: String): List<Int> {
            val clean = stripVersionPrefix(version)
            if (clean.isEmpty()) return emptyList()
            return clean.split('.', '-')
                .takeWhile { it.toIntOrNull() != null }
                .map { it.toInt() }
        }
    }
}
