package com.rollinkxx.velum

import android.app.Activity
import android.widget.TextView
import org.junit.Assert.assertEquals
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
}
