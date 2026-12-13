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
          "tag_name": "v0.1.20",
          "body": "## Ringkasan\n- Perbaikan sambungan\n- Popup pembaruan\n- Lainnya",
          "assets": [
            {"name":"Velum-0.1.20-arm64-v8a.apk","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.20/Velum-0.1.20-arm64-v8a.apk","size":12345678},
            {"name":"Velum-0.1.20-x86_64.apk","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.20/Velum-0.1.20-x86_64.apk","size":12000000},
            {"name":"SHA256SUMS.txt","browser_download_url":"https://github.com/rollinkxx/velum/releases/download/v0.1.20/SHA256SUMS.txt","size":200}
          ]
        }
    """.trimIndent()

    @Test
    fun semverComparisonHandlesPrerelease() {
        assertTrue(UpdateChecker.isNewer("0.1.19", "v0.1.20"))
        assertFalse(UpdateChecker.isNewer("0.1.20", "v0.1.20"))
        assertFalse(UpdateChecker.isNewer("0.1.20", "v0.1.20-rc.1"))
        assertTrue(UpdateChecker.isNewer("0.1.20-rc.1", "v0.1.20"))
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
        assertEquals("Velum-0.1.20-arm64-v8a.apk", selected!!.apkName)
        assertEquals(
            "https://github.com/rollinkxx/velum/releases/download/v0.1.20/Velum-0.1.20-arm64-v8a.apk",
            selected.apkUrl
        )
        assertEquals(
            "https://github.com/rollinkxx/velum/releases/download/v0.1.20/SHA256SUMS.txt",
            selected.checksumUrl
        )
        assertEquals(12_345_678L, selected.apkSizeBytes)
    }

    @Test
    fun selectsX86AssetForX86Device() {
        val release = UpdateChecker.parseRelease(releaseJson)
        assertNotNull(release)
        val selected = UpdateChecker.selectAsset(release!!, "x86_64")
        assertNotNull(selected)
        assertTrue(selected!!.apkUrl.endsWith("Velum-0.1.20-x86_64.apk"))
    }

    @Test
    fun missingChecksumMakesUpdateUnavailable() {
        val json = """
            {"tag_name":"v0.1.20","assets":[
              {"name":"Velum-0.1.20-arm64-v8a.apk","browser_download_url":"https://example.test/apk"}
            ]}
        """.trimIndent()
        assertEquals(UpdateResult.Unavailable, UpdateChecker.check("0.1.19", "arm64-v8a") { json })
    }

    @Test
    fun missingAbiAssetIsUnavailable() {
        val result = UpdateChecker.check("0.1.19", "armeabi-v7a") { releaseJson }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun availableResultCarriesVersionSizeChecksumAndSummary() {
        val result = UpdateChecker.check("0.1.19", "arm64-v8a") { releaseJson }

        assertTrue(result is UpdateResult.Available)
        result as UpdateResult.Available
        assertEquals("0.1.20", result.version)
        assertEquals("Velum-0.1.20-arm64-v8a.apk", result.apkName)
        assertTrue(result.apkUrl.endsWith("Velum-0.1.20-arm64-v8a.apk"))
        assertNotNull(result.checksumUrl)
        assertEquals(12_345_678L, result.apkSizeBytes)
        assertEquals("Ringkasan\nPerbaikan sambungan\nPopup pembaruan", result.changelog)
    }

    @Test
    fun brokenJsonIsUnavailable() {
        val result = UpdateChecker.check("0.1.19", "arm64-v8a") { "{not-json" }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun httpErrorIsUnavailable() {
        val result = UpdateChecker.check("0.1.19", "arm64-v8a") {
            throw IOException("HTTP 404")
        }
        assertEquals(UpdateResult.Unavailable, result)
    }

    @Test
    fun nonHttpsAssetIsIgnored() {
        val release = UpdateChecker.parseRelease(
            """{"tag_name":"v0.1.20","assets":[{"name":"Velum-0.1.20-arm64-v8a.apk","browser_download_url":"http://example.test/apk"}]}"""
        )
        assertNotNull(release)
        assertNull(UpdateChecker.selectAsset(release!!, "arm64-v8a"))
    }

    @Test
    fun disallowedAssetHostIsIgnored() {
        val release = UpdateChecker.parseRelease(
            """{"tag_name":"v0.1.20","assets":[
              {"name":"Velum-0.1.20-arm64-v8a.apk","browser_download_url":"https://evil.example/apk"},
              {"name":"SHA256SUMS.txt","browser_download_url":"https://evil.example/SHA256SUMS.txt"}
            ]}"""
        )
        assertNotNull(release)
        assertNull(UpdateChecker.selectAsset(release!!, "arm64-v8a"))
    }

    @Test
    fun objectsHostAssetIsAccepted() {
        val release = UpdateChecker.parseRelease(
            """{"tag_name":"v0.1.20","assets":[
              {"name":"Velum-0.1.20-arm64-v8a.apk","browser_download_url":"https://objects.githubusercontent.com/apk"},
              {"name":"SHA256SUMS.txt","browser_download_url":"https://objects.githubusercontent.com/SHA256SUMS.txt"}
            ]}"""
        )
        assertNotNull(release)
        assertNotNull(UpdateChecker.selectAsset(release!!, "arm64-v8a"))
    }

    @Test
    fun changelogSummaryKeepsAtMostThreeLinesAndTruncates() {
        assertEquals(
            "A\nB\nC",
            UpdateChecker.summarizeChangelog("# A\n- B\n* C\n- D")
        )
        val long = "x".repeat(400)
        assertTrue(UpdateChecker.summarizeChangelog(long).endsWith("…"))
        assertTrue(UpdateChecker.summarizeChangelog(long).length <= 321)
    }

    @Test
    fun throttleUsesSixHourInterval() {
        val now = 1_000_000_000_000L
        val interval = UpdateChecker.CHECK_INTERVAL_MS

        assertEquals(6L * 60L * 60L * 1000L, interval)
        assertFalse(UpdateChecker.shouldCheck(now - interval + 1, now, manual = false))
        assertTrue(UpdateChecker.shouldCheck(now - interval, now, manual = false))
    }

    @Test
    fun backoffDoublesAndCapsAtTwentyFourHours() {
        val interval = UpdateChecker.CHECK_INTERVAL_MS
        val expected = listOf(6L, 12L, 24L, 24L, 24L, 24L)

        for ((streak, hours) in expected.withIndex()) {
            assertEquals(hours * 60L * 60L * 1000L, UpdateChecker.intervalForFailStreak(streak))
        }
        assertEquals(24L * 60L * 60L * 1000L, UpdateChecker.intervalForFailStreak(6))
        assertEquals(24L * 60L * 60L * 1000L, UpdateChecker.intervalForFailStreak(99))
        assertEquals(interval, UpdateChecker.intervalForFailStreak(-1))
    }

    @Test
    fun backoffGatesUntilIntervalElapsed() {
        val now = 1_000_000_000_000L
        val interval = UpdateChecker.intervalForFailStreak(2)

        assertEquals(24L * 60L * 60L * 1000L, interval)
        assertFalse(
            UpdateChecker.shouldCheck(
                now - interval + 1, now, manual = false, failStreak = 2
            )
        )
        assertTrue(
            UpdateChecker.shouldCheck(now - interval, now, manual = false, failStreak = 2)
        )
    }

    @Test
    fun manualAlwaysChecks() {
        val now = 1_000_000_000_000L

        assertTrue(UpdateChecker.shouldCheck(now, now, manual = true, failStreak = 5))
        assertTrue(UpdateChecker.shouldCheck(now - 1, now, manual = true, failStreak = 99))
    }

    @Test
    fun clockBackwardsChecks() {
        val now = 1_000_000_000_000L

        assertTrue(UpdateChecker.shouldCheck(now + 1, now, manual = false, failStreak = 5))
    }

    @Test
    fun zeroLastAttemptChecks() {
        assertTrue(
            UpdateChecker.shouldCheck(0L, 1_000_000_000_000L, manual = false, failStreak = 5)
        )
    }
}
