package com.rollinkxx.velum

import android.content.Context
import com.wireguard.android.backend.Tunnel
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkAll
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * N-02: pekerjaan shutdown (`down`/reset) tidak boleh mengantre di belakang pekerjaan
 * connect yang bisa berjalan puluhan detik (registrasi HTTP + proba endpoint).
 *
 * Bukti yang diuji bukan detail implementasi, melainkan sifat yang terlihat pengguna:
 * saat worker connect macet, menekan "Putuskan" tetap menurunkan tunnel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VelumControllerShutdownTest {
    private lateinit var context: Context
    private lateinit var prefs: Prefs
    private lateinit var ui: RecordingUi

    private class RecordingUi : VelumController.Ui {
        val beforeDisconnect = CountDownLatch(1)
        val afterDisconnect = CountDownLatch(1)

        override fun setBusy(state: ConnectionUiState) {}
        override fun setStatusText(resId: Int) {}
        override fun setMessageRes(resId: Int) {}
        override fun setMessage(text: String) {}
        override fun setTestTextRes(resId: Int) {}
        override fun showTest(result: VelumTestResult?) {}
        override fun render(state: Tunnel.State) {}
        override fun onConnectedVisual() {}
        override fun onDisconnectedVisual() {}
        override fun refreshStaticInfo() {}

        override fun onBeforeDisconnect() {
            beforeDisconnect.countDown()
        }

        override fun onAfterDisconnect(success: Boolean) {
            afterDisconnect.countDown()
        }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        // Prefs.forTest dipanggil SEBELUM Prefs di-mock: mockkObject mengganti seluruh
        // anggota companion, termasuk factory ini.
        prefs = Prefs.forTest(FakeSharedPreferences())
        ui = RecordingUi()
        VelumLog.sink = { _, _, _, _ -> }

        mockkObject(Prefs)
        every { Prefs.of(any()) } returns prefs

        mockkObject(VelumTunnel)
        every { VelumTunnel.setListener(any()) } just runs
        every { VelumTunnel.clearListenerIf(any()) } just runs
        every { VelumTunnel.state } returns Tunnel.State.DOWN
        every { VelumTunnel.bumpIntent(any<Boolean>()) } returns 1
        every { VelumTunnel.intentStale(any()) } returns false
        every { VelumTunnel.clearUpIfCurrent(any(), any()) } returns true
        every { VelumTunnel.down(any()) } just runs
        every { VelumTunnel.refreshState(any()) } returns Tunnel.State.DOWN

        mockkObject(ReconnectMonitor)
        every { ReconnectMonitor.stop(any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun putuskanTetapBerjalanSaatWorkerConnectMacet() {
        val workerSibuk = CountDownLatch(1)
        val lepaskanWorker = CountDownLatch(1)
        every { VelumTunnel.refreshState(any()) } answers {
            workerSibuk.countDown()
            lepaskanWorker.await(10, TimeUnit.SECONDS)
            Tunnel.State.DOWN
        }

        val controller = VelumController(context, ui)
        controller.refreshStateAsync { }
        assertTrue("worker connect harus benar-benar sibuk", workerSibuk.await(2, TimeUnit.SECONDS))

        controller.disconnect()

        assertTrue(
            "down harus berjalan walau worker connect macet",
            ui.beforeDisconnect.await(3, TimeUnit.SECONDS)
        )
        lepaskanWorker.countDown()
        controller.destroy()
    }
}
