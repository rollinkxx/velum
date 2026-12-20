package com.rollinkxx.velum

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Membuktikan pemilih split tunnel benar-benar dapat melihat aplikasi ber-launcher
 * tanpa `QUERY_ALL_PACKAGES`: manifest hanya mendeklarasikan `<queries>` untuk
 * intent MAIN/LAUNCHER.
 */
@RunWith(AndroidJUnit4::class)
class AppExclusionInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun launcherQueryReturnsLaunchableApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val resolved = context.packageManager.queryIntentActivities(intent, 0)

        assertFalse("query MAIN/LAUNCHER tidak boleh kosong", resolved.isEmpty())
        val packages = resolved.map { it.activityInfo.packageName }.distinct()
        assertTrue("Velum sendiri harus terlihat sebagai aplikasi ber-launcher", context.packageName in packages)

        // Package visibility mulai ditegakkan pada API 30. Pada API 35 (emulator default
        // dengan launcher sistem) aplikasi lain wajib terlihat; ATD minimal boleh hanya
        // menampilkan Velum sendiri.
        if (Build.VERSION.SDK_INT >= 35) {
            assertTrue(
                "queries MAIN/LAUNCHER harus membuka aplikasi lain di API 35, ditemukan=$packages",
                packages.any { it != context.packageName }
            )
        }
    }

    @Test
    fun splitTunnelOffNeverAppliesStoredPackages() {
        assertEquals(
            emptySet<String>(),
            VelumSplitTunnel.effective(
                enabled = false,
                stored = setOf("com.example.one", "com.example.two")
            ) { true }
        )
    }
}
