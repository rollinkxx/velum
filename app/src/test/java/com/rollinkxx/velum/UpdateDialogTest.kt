package com.rollinkxx.velum

import android.app.Activity
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateDialogTest {
    @Test
    fun downloadAndLaterButtonsInvokeListeners() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var downloads = 0
        var later = 0
        val dialog = UpdateDialog(
            activity,
            UpdateResult.Available(
                version = "0.1.20",
                apkName = "Velum-0.1.20-arm64-v8a.apk",
                apkUrl = "https://example.test/Velum-0.1.20-arm64-v8a.apk",
                checksumUrl = "https://example.test/SHA256SUMS.txt",
                apkSizeBytes = 12_000_000L,
                changelog = "Ringkasan rilis"
            ),
            object : UpdateDialog.Listener {
                override fun onDownload() {
                    downloads++
                }

                override fun onLater() {
                    later++
                }
            }
        )
        dialog.show()

        val downloadButton = dialog.findViewById(R.id.updateDownloadButton)
        val laterButton = dialog.findViewById(R.id.updateLaterButton)
        assertNotNull(downloadButton)
        assertNotNull(laterButton)

        downloadButton!!.performClick()
        laterButton!!.performClick()
        assertEquals(1, downloads)
        assertEquals(1, later)

        val metrics = activity.resources.displayMetrics
        val density = metrics.density * activity.resources.configuration.fontScale
        val title = dialog.findViewById(R.id.updateDialogTitle) as TextView
        val version = dialog.findViewById(R.id.updateDialogVersion) as TextView
        assertNotNull(title)
        assertNotNull(version)
        assertEquals(18f * density, title.textSize, 0.5f)
        assertEquals(14f * density, version.textSize, 0.5f)
        assertEquals(16f * density, (downloadButton as TextView).textSize, 0.5f)

        dialog.dismiss()
    }

    @Test
    fun progressTextUpdatesAtTenPercentBoundary() {
        val (_, dialog) = dialogBaru()
        val status = dialog.findViewById(R.id.updateDialogStatus) as TextView
        val progress = dialog.findViewById(R.id.updateProgress) as android.widget.ProgressBar
        val total = 1000L

        dialog.setDownloading()
        dialog.setProgress(0L, total)
        val awal = status.text.toString()
        assertTrue("persen awal harus tampil", awal.contains("0"))

        dialog.setProgress(90L, total)
        assertEquals("9% masih ditahan", awal, status.text.toString())
        assertEquals(9, progress.progress)

        dialog.setProgress(100L, total)
        assertNotEquals("tepat 10 poin harus memperbarui", awal, status.text.toString())
        assertEquals(10, progress.progress)

        dialog.dismiss()
    }

    @Test
    fun progressTextAlwaysShowsHundredAndResetsAfterNewDownload() {
        val (_, dialog) = dialogBaru()
        val status = dialog.findViewById(R.id.updateDialogStatus) as TextView
        val total = 1000L

        dialog.setDownloading()
        dialog.setProgress(990L, total)
        val sembilanPuluhSembilan = status.text.toString()

        dialog.setProgress(1000L, total)
        assertNotEquals("100% selalu diperbarui", sembilanPuluhSembilan, status.text.toString())
        assertTrue(status.text.toString().contains("100"))

        dialog.setDownloading()
        dialog.setProgress(50L, total)
        assertTrue("setelah reset, persen pertama tampil lagi", status.text.toString().contains("5"))

        dialog.dismiss()
    }

    @Test
    fun progressWithUnknownTotalStaysIndeterminate() {
        val (_, dialog) = dialogBaru()
        val progress = dialog.findViewById(R.id.updateProgress) as android.widget.ProgressBar

        dialog.setDownloading()
        dialog.setProgress(500L, 0L)
        assertTrue(progress.isIndeterminate)

        dialog.dismiss()
    }

    private fun dialogBaru(): Pair<Activity, UpdateDialog> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = UpdateDialog(
            activity,
            UpdateResult.Available(
                version = "0.1.25",
                apkName = "Velum-0.1.25-arm64-v8a.apk",
                apkUrl = "https://example.test/Velum-0.1.25-arm64-v8a.apk",
                checksumUrl = "https://example.test/SHA256SUMS.txt",
                apkSizeBytes = 4_300_000L,
                changelog = "Ringkasan rilis"
            ),
            object : UpdateDialog.Listener {
                override fun onDownload() = Unit

                override fun onLater() = Unit
            }
        )
        dialog.show()
        return activity to dialog
    }
}
