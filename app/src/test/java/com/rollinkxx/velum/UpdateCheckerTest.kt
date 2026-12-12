package com.rollinkxx.velum

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val releaseJson = """
        {
          "tag_name": "v0.1.19",
          "assets": [
            {"name":"Velum-0.1.19-arm64-v8a.apk","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.19/Velum-0.1.19-arm64-v8a.apk"},
            {"name":"Velum-0.1.19-x86_64.apk","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.19/Velum-0.1.19-x86_64.apk"},
            {"name":"SHA256SUMS.txt","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.19/SHA256SUMS.txt"}
          ]
        }
    """.trimIndent()

    @Test
    fun semverComparisonHandlesPrerelease() {
        assertTrue(UpdateChecker.isNewer("0.1.18", "v0.1.19"))
        assertFalse(UpdateChecker.isNewer("0.1.18", "v0.1.18"))
        assertFalse(UpdateChecker.isNewer("0.1.18", "v0.1.18-rc.1"))
        assertTrue(UpdateChecker.isNewer("0.1.18-rc.1", "v0.1.18"))
        assertTrue(UpdateChecker.isNewer("1.0.0-alpha.2", "v1.0.0-alpha.10"))
        assertTrue(UpdateChecker.isNewer("1.0.0-alpha", "v1.0.0-alpha.1"))
        assertFalse(UpdateChecker.isNewer("1.0.0", "v1.0.0+build.2"))
    }

    @Test
    fun selectsApkForAbiAndChecksum() {
        val release = UpdateChecker.parseRelease(releaseJson)
        assertNotNull(release)
        val selected = UpdateChecker.selectAsset(release!!, "arm64-v8a")

        assertNotNull(selected)
        assertEquals(
            "https://github.com/rollinkxx/velum/releases/download/v0.1.19/Velum-0.1.19-arm64-v8a.apk",
            selected!!.apkUrl
        )
        assertEquals(
            "https://github.com/rollinkxx/velum/releases/download/v0.1.19/SHA256SUMS.txt",
            selected.checksumUrl
        )
    }

    @Test
    fun selectsX86AssetForX86Device() {
        val release = UpdateChecker.parseRelease(releaseJson)
        assertNotNull(release)
        val selected = UpdateChecker.selectAsset(release!!, "x86_64")
        assertNotNull(selected)
        assertTrue(selected!!.apkUrl.endsWith("Velum-0.1.19-x86_64.apk"))
    }

    @Test
    fun missingAbiAssetIsUnavailable() {
        val result = UpdateChecker.check("0.1.18", "armeabi-v7a") { releaseJson }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun availableResultCarriesVersionAndUrls() {
        val result = UpdateChecker.check("0.1.18", "arm64-v8a") { releaseJson }

        assertTrue(result is UpdateResult.Available)
        result as UpdateResult.Available
        assertEquals("0.1.19", result.version)
        assertTrue(result.apkUrl.endsWith("Velum-0.1.19-arm64-v8a.apk"))
        assertNotNull(result.checksumUrl)
    }

    @Test
    fun brokenJsonIsUnavailable() {
        val result = UpdateChecker.check("0.1.18", "arm64-v8a") { "{not-json" }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun httpErrorIsUnavailable() {
        val result = UpdateChecker.check("0.1.18", "arm64-v8a") {
            throw IOException("HTTP 404")
        }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun nonHttpsAssetIsIgnored() {
        val release = UpdateChecker.parseRelease(
            """{"tag_name":"v0.1.19","assets":[{"name":"Velum-0.1.19-arm64-v8a.apk","browser_download_url":"http://example.test/apk"}]}"""
        )
        assertNotNull(release)
        assertNull(UpdateChecker.selectAsset(release!!, "arm64-v8a"))
    }

    @Test
    fun throttleAllowsManualAndOncePerDay() {
        val now = 1_000_000_000_000L
        val day = UpdateChecker.CHECK_INTERVAL_MS

        assertTrue(UpdateChecker.shouldCheck(0L, now, manual = false))
        assertFalse(UpdateChecker.shouldCheck(now - day + 1, now, manual = false))
        assertTrue(UpdateChecker.shouldCheck(now - day, now, manual = false))
        assertTrue(UpdateChecker.shouldCheck(now - day + 1, now, manual = true))
        assertTrue(UpdateChecker.shouldCheck(now + 1, now, manual = false))
    }
}
