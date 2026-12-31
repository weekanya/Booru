package com.booru.app.feature.update

import com.booru.app.core.network.NetworkClient
import com.booru.app.core.network.await
import com.booru.app.feature.shell.BooruApp
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject

data class AppUpdateInfo(
    val latestVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?
)

object UpdateChecker {
    private const val GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/weekanya/Booru/releases/latest"
    private const val DEFAULT_RELEASES_URL = "https://github.com/weekanya/Booru/releases"
    private val UNSAFE_VERSION_CHARS = Regex("[^a-zA-Z0-9._-]")

    private val client = NetworkClient.baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (response.isRedirect) {
                val location = response.header("Location")
                val target = location?.let { response.request.url.resolve(it) }
                if (target == null || !target.isHttps || target.host.lowercase() != "api.github.com") {
                    response.close()
                    throw IOException("Untrusted update check redirect")
                }
            }
            response
        }
        .build()

    fun sanitizeVersionFileName(version: String): String =
        version.trim().replace(UNSAFE_VERSION_CHARS, "_").trim('.').ifBlank { "latest" }

    fun isTrustedReleaseUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.isHttps &&
            parsed.host.equals("github.com", ignoreCase = true) &&
            parsed.encodedPath.startsWith("/weekanya/Booru/releases", ignoreCase = true)
    }

    fun isTrustedApkUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        return (host == "github.com" && parsed.encodedPath.startsWith("/weekanya/Booru/releases/download/", ignoreCase = true)) ||
            host == "objects.githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    fun selectReleaseApk(candidates: List<Pair<String, String>>): String? {
        if (candidates.isEmpty()) return null
        val nonDebug = candidates.filterNot { it.first.contains("debug", ignoreCase = true) }
        if (nonDebug.isEmpty()) return null

        val exactMatches = nonDebug.filter {
            it.first.equals("app-release.apk", ignoreCase = true) ||
            it.first.equals("booru-release.apk", ignoreCase = true)
        }
        if (exactMatches.size == 1) return exactMatches.first().second

        val endsWithRelease = nonDebug.filter {
            it.first.endsWith("-release.apk", ignoreCase = true) ||
            it.first.endsWith("_release.apk", ignoreCase = true)
        }
        if (endsWithRelease.size == 1) return endsWithRelease.first().second

        val containsRelease = nonDebug.filter { it.first.contains("release", ignoreCase = true) }
        if (containsRelease.size == 1) return containsRelease.first().second

        if (nonDebug.size == 1) {
            return nonDebug.first().second
        }

        return null
    }

    suspend fun fetchLatestRelease(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_URL)
                .header("User-Agent", "BooruApp")
                .header("Accept", "application/vnd.github.v3+json")
                .build()

            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val bodyStr = response.body.string()
                val json = JSONObject(bodyStr)

                if (json.optBoolean("draft", false)) return@runCatching null
                val tagName = if (json.isNull("tag_name")) "" else json.optString("tag_name", "").trim()
                val name = json.optString("name").takeUnless { json.isNull("name") || it.isBlank() } ?: "Booru $tagName"
                val body = json.optString("body").takeUnless { json.isNull("body") } ?: ""
                val rawHtmlUrl = json.optString("html_url").takeUnless { json.isNull("html_url") || it.isBlank() }
                val htmlUrl = rawHtmlUrl?.takeIf { isTrustedReleaseUrl(it) } ?: DEFAULT_RELEASES_URL

                var apkDownloadUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    val apkCandidates = mutableListOf<Pair<String, String>>()
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val assetName = if (asset.isNull("name")) "" else asset.optString("name", "")
                        val downloadUrl = if (asset.isNull("browser_download_url")) "" else asset.optString("browser_download_url").trim()
                        if (assetName.endsWith(".apk", ignoreCase = true) && isTrustedApkUrl(downloadUrl)) {
                            apkCandidates.add(assetName to downloadUrl)
                        }
                    }
                    apkDownloadUrl = selectReleaseApk(apkCandidates)
                }

                if (tagName.isNotEmpty()) {
                    AppUpdateInfo(
                        latestVersion = tagName,
                        releaseName = name,
                        releaseNotes = body,
                        releaseUrl = htmlUrl,
                        apkDownloadUrl = apkDownloadUrl
                    )
                } else {
                    null
                }
            }
        }.getOrElse {
            if (it is CancellationException) throw it
            null
        }
    }

    data class SemVer(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val preRelease: String? = null,
        val extra: List<Int> = emptyList()
    ) : Comparable<SemVer> {
        override fun compareTo(other: SemVer): Int {
            if (major != other.major) return major.compareTo(other.major)
            if (minor != other.minor) return minor.compareTo(other.minor)
            if (patch != other.patch) return patch.compareTo(other.patch)
            val maxExtra = maxOf(extra.size, other.extra.size)
            for (i in 0 until maxExtra) {
                val a = extra.getOrElse(i) { 0 }
                val b = other.extra.getOrElse(i) { 0 }
                if (a != b) return a.compareTo(b)
            }

            if (preRelease == null && other.preRelease != null) return 1
            if (preRelease != null && other.preRelease == null) return -1
            if (preRelease != null && other.preRelease != null) {
                return comparePreRelease(preRelease, other.preRelease)
            }
            return 0
        }

        private fun comparePreRelease(a: String, b: String): Int {
            val aParts = a.split(".")
            val bParts = b.split(".")
            val len = minOf(aParts.size, bParts.size)
            for (i in 0 until len) {
                val aPart = aParts[i]
                val bPart = bParts[i]
                if (aPart == bPart) continue
                val aNum = if (aPart.isNotEmpty() && aPart.all(Char::isDigit)) aPart.toLongOrNull() else null
                val bNum = if (bPart.isNotEmpty() && bPart.all(Char::isDigit)) bPart.toLongOrNull() else null
                return when {
                    aNum != null && bNum != null -> aNum.compareTo(bNum)
                    aNum != null -> -1
                    bNum != null -> 1
                    else -> compareNaturalToken(aPart, bPart)
                }
            }
            return aParts.size.compareTo(bParts.size)
        }

        private fun compareNaturalToken(a: String, b: String): Int {
            val aPrefix = a.takeWhile { !it.isDigit() }
            val bPrefix = b.takeWhile { !it.isDigit() }
            val prefixCmp = aPrefix.compareTo(bPrefix)
            if (prefixCmp != 0) return prefixCmp
            val aRest = a.substring(aPrefix.length)
            val bRest = b.substring(bPrefix.length)
            val aNum = if (aRest.isNotEmpty() && aRest.all(Char::isDigit)) aRest.toLongOrNull() else null
            val bNum = if (bRest.isNotEmpty() && bRest.all(Char::isDigit)) bRest.toLongOrNull() else null
            return if (aNum != null && bNum != null) aNum.compareTo(bNum) else a.compareTo(b)
        }

        companion object {
            fun parse(raw: String): SemVer {
                val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("+")
                val hasHyphen = clean.contains("-")
                val rawVersionPart = if (hasHyphen) clean.substringBefore("-") else clean
                var prePart = if (hasHyphen) clean.substringAfter("-").takeIf { it.isNotBlank() } else null

                val rawSegments = rawVersionPart.split(".")
                val numbers = mutableListOf<Int>()
                for ((idx, seg) in rawSegments.withIndex()) {
                    val digits = seg.takeWhile { it.isDigit() }
                    val tail = seg.substring(digits.length)
                    numbers.add(digits.toIntOrNull() ?: 0)
                    if (tail.isNotBlank() && prePart == null && idx == rawSegments.lastIndex) {
                        prePart = tail
                    }
                }
                val major = numbers.getOrElse(0) { 0 }
                val minor = numbers.getOrElse(1) { 0 }
                val patch = numbers.getOrElse(2) { 0 }
                val extra = if (numbers.size > 3) numbers.subList(3, numbers.size) else emptyList()

                return SemVer(major, minor, patch, prePart, extra)
            }
        }
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        return try {
            val remote = SemVer.parse(remoteTag)
            val local = SemVer.parse(currentVersion)
            remote > local
        } catch (_: Exception) {
            false
        }
    }
}
