package com.rollinkxx.velum

import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdatePopupControllerTest {
    private fun release(version: String = "0.1.20") = UpdateResult.Available(
        version = version,
        apkName = "Velum-$version-arm64-v8a.apk",
        apkUrl = "https://example.test/Velum-$version-arm64-v8a.apk",
        checksumUrl = "https://example.test/SHA256SUMS.txt",
        apkSizeBytes = 12_000_000L,
        changelog = "Ringkasan"
    )

    @Test
    fun showsOncePerForegroundSessionAndNotDuringConnecting() {
        val controller = UpdatePopupController(UpdatePopupSession())
        controller.onForegroundStart(isRecreation = false)
        controller.setAvailable(release())

        controller.onTunnelState(Tunnel.State.DOWN, ConnectionUiState.CONNECTING)
        assertFalse(controller.canShow())

        controller.onTunnelState(Tunnel.State.DOWN, ConnectionUiState.IDLE)
        assertTrue(controller.canShow())

        controller.markShown()
        assertFalse(controller.canShow())

        // Rotasi: stop/start dengan isChangingConfigurations=true bukan sesi baru.
        controller.onForegroundStop(isChangingConfigurations = true)
        controller.onForegroundStart(isRecreation = true)
        assertFalse(controller.canShow())

        // Benar-benar keluar lalu buka lagi = sesi baru.
        controller.onForegroundStop(isChangingConfigurations = false)
        controller.onForegroundStart(isRecreation = false)
        assertTrue(controller.canShow())
    }

    @Test
    fun laterDismissesOnlyCurrentSessionAndDialogOpenQueues() {
        val controller = UpdatePopupController(UpdatePopupSession())
        controller.onForegroundStart(isRecreation = false)
        controller.setAvailable(release())
        controller.onTunnelState(Tunnel.State.DOWN, ConnectionUiState.IDLE)

        controller.setDialogOpen(true)
        assertFalse(controller.canShow())
        controller.setDialogOpen(false)
        assertTrue(controller.canShow())

        controller.markShown()
        controller.markLater()
        assertFalse(controller.canShow())

        controller.onForegroundStop(isChangingConfigurations = false)
        controller.onForegroundStart(isRecreation = false)
        assertTrue(controller.canShow())
    }

    @Test
    fun upTunnelAndMissingReleaseNeverShow() {
        val controller = UpdatePopupController(UpdatePopupSession())
        controller.onForegroundStart(isRecreation = false)
        controller.onTunnelState(Tunnel.State.DOWN, ConnectionUiState.IDLE)
        assertFalse(controller.canShow())

        controller.setAvailable(release())
        controller.onTunnelState(Tunnel.State.UP, ConnectionUiState.IDLE)
        assertFalse(controller.canShow())

        controller.onTunnelState(Tunnel.State.DOWN, ConnectionUiState.DISCONNECTING)
        assertFalse(controller.canShow())
    }
}
