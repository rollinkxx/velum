package com.rollinkxx.velum

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

data class UpdateAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long?
)

data class GitHubRelease(
    val tagName: String,
    val body: String,
    val assets: List<UpdateAsset>
)

data class SelectedUpdate(
    val apkName: String,
    val apkUrl: String,
    val checksumUrl: String,
    val apkSizeBytes: Long?
)

sealed class UpdateResult {
    data class Available(
        val version: String,
        val apkName: String,
        val apkUrl: String,
        val checksumUrl: String,
        val apkSizeBytes: Long?,
        val changelog: String
    ) : UpdateResult()

    object UpToDate : UpdateResult()
    object Unavailable : UpdateResult()
}

/**
 * Pemeriksa rilis GitHub yang bisa diuji JVM. Tidak memakai token dan hanya
 * menerima URL HTTPS; kegagalan jaringan/JSON selalu menjadi [UpdateResult.Unavailable]
 * agar pemanggil tidak perlu menampilkan error yang mengganggu.
 */
object UpdateChecker {
    const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/rollinkxx/velum/releases/latest"
    const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    fun shouldCheck(lastCheckMs: Long, nowMs: Long, manual: Boolean): Boolean =
        manual || lastCheckMs <= 0L || nowMs < lastCheckMs ||
            nowMs - lastCheckMs >= CHECK_INTERVAL_MS

    fun isNewer(currentVersion: String, latestTag: String): Boolean {
        val current = parseSemVer(currentVersion) ?: return false
        val latest = parseSemVer(latestTag) ?: return false
        return compare(latest, current) > 0
    }

    fun parseRelease(json: String): GitHubRelease? = runCatching {
        val root = JSONObject(json)
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val body = root.optString("body").trim()
        val assets = mutableListOf<UpdateAsset>()
        val array: JSONArray = root.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            val url = item.optString("browser_download_url").trim()
            val size = item.optLong("size", -1L).takeIf { it >= 0L }
            if (name.isNotEmpty() && url.startsWith("https://")) {
                assets += UpdateAsset(name, url, size)
            }
        }
        GitHubRelease(tag, body, assets)
    }.getOrNull()

    fun selectAsset(release: GitHubRelease, abi: String): SelectedUpdate? {
        val version = release.tagName.removePrefix("v")
        if (version.isEmpty() || abi.isEmpty()) return null
        val apk = release.assets.firstOrNull { it.name == "Velum-$version-$abi.apk" }
            ?: return null
        val checksum = release.assets.firstOrNull { it.name == "SHA256SUMS.txt" }
            ?: return null
        return SelectedUpdate(apk.name, apk.downloadUrl, checksum.downloadUrl, apk.sizeBytes)
    }

    fun check(
        currentVersion: String,
        abi: String,
        fetch: (String) -> String = ::fetch
    ): UpdateResult = runCatching {
        val release = parseRelease(fetch(LATEST_RELEASE_URL)) ?: return UpdateResult.Unavailable
        if (!isNewer(currentVersion, release.tagName)) return UpdateResult.UpToDate
        val selected = selectAsset(release, abi) ?: return UpdateResult.Unavailable
        UpdateResult.Available(
            version = release.tagName.removePrefix("v"),
            apkName = selected.apkName,
            apkUrl = selected.apkUrl,
            checksumUrl = selected.checksumUrl,
            apkSizeBytes = selected.apkSizeBytes,
            changelog = summarizeChangelog(release.body)
        )
    }.getOrDefault(UpdateResult.Unavailable)

    /** Ringkasan rilis untuk dialog: maksimal tiga baris teks biasa. */
    fun summarizeChangelog(body: String, maxLines: Int = 3, maxChars: Int = 320): String {
        val lines = body.lineSequence()
            .map { it.trim().trimStart('#', '-', '*').trim() }
            .filter { it.isNotEmpty() }
            .take(maxLines)
            .toList()
        val text = lines.joinToString("\n")
        return if (text.length > maxChars) text.take(maxChars).trimEnd() + "…" else text
    }

    internal fun fetch(url: String): String {
        val parsed = URL(url)
        if (parsed.protocol != "https") throw IOException("hanya HTTPS yang diizinkan")
        val connection = parsed.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Velum-Android")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private data class SemVer(
        val major: Long,
        val minor: Long,
        val patch: Long,
        val preRelease: List<String>
    )

    private val SEMVER = Regex(
        """^v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$"""
    )

    private fun parseSemVer(value: String): SemVer? {
        val match = SEMVER.matchEntire(value.trim()) ?: return null
        val pre = match.groupValues[4]
            .takeIf { it.isNotEmpty() }
            ?.split('.')
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        return SemVer(
            major = match.groupValues[1].toLongOrNull() ?: return null,
            minor = match.groupValues[2].toLongOrNull() ?: return null,
            patch = match.groupValues[3].toLongOrNull() ?: return null,
            preRelease = pre
        )
    }

    private fun compare(a: SemVer, b: SemVer): Int {
        val core = compareValuesBy(a, b, { it.major }, { it.minor }, { it.patch })
        if (core != 0) return core
        return comparePreRelease(a.preRelease, b.preRelease)
    }

    private fun comparePreRelease(a: List<String>, b: List<String>): Int {
        if (a.isEmpty() && b.isEmpty()) return 0
        if (a.isEmpty()) return 1
        if (b.isEmpty()) return -1
        for (i in 0 until minOf(a.size, b.size)) {
            val x = a[i]
            val y = b[i]
            val xn = x.toLongOrNull()
            val yn = y.toLongOrNull()
            val cmp = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (cmp != 0) return cmp
        }
        return a.size.compareTo(b.size)
    }
}
