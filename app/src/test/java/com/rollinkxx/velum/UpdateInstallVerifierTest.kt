package com.rollinkxx.velum

import android.content.pm.PackageManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateInstallVerifierTest {

    @Test
    fun berkasTidakAdaDianggapUnreadable() {
        val ctx = RuntimeEnvironment.getApplication()
        val hasil = UpdateInstallVerifier.verify(ctx, File(ctx.cacheDir, "tidak-ada.apk"))
        assertEquals(UpdateApkVerification.Unreadable, hasil)
    }

    @Test
    fun izinInstalMengikutiPackageManager() {
        val pm = mockk<PackageManager>()
        every { pm.canRequestPackageInstalls() } returns false
        assertFalse(UpdateInstallVerifier.canInstallPackages(pm))

        every { pm.canRequestPackageInstalls() } returns true
        assertTrue(UpdateInstallVerifier.canInstallPackages(pm))
    }

    @Test
    @Config(sdk = [24])
    fun sdkLamaSelaluBolehInstal() {
        val pm = mockk<PackageManager>(relaxed = true)
        assertTrue(UpdateInstallVerifier.canInstallPackages(pm))
    }
}
