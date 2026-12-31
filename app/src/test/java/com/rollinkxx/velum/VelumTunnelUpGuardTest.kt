package com.rollinkxx.velum

import android.content.Context
import com.wireguard.android.backend.Tunnel
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * N-02: `VelumTunnel.up()` wajib mengevaluasi niat pengguna DI DALAM kuncinya.
 *
 * Tanpa guard itu, urutan berikut mungkin terjadi begitu pekerjaan shutdown dipisah dari
 * worker connect: operasi connect lolos pemeriksaan pembatalan, lalu `down()` pelaku lain
 * selesai lebih dulu, lalu `up()` yang sudah menunggu kunci menyalakan tunnel kembali.
 * Hasil akhirnya tunnel UP padahal pengguna meminta OFF, tanpa ada yang menurunkannya lagi.
 */
class VelumTunnelUpGuardTest {
    @Before
    fun setUp() {
        VelumLog.sink = { _, _, _, _ -> }
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun upDenganGuardPalsuTidakMenyentuhBackendMaupunState() {
        val context = mockk<Context>()
        val prefs = Prefs.forTest(FakeSharedPreferences())
        var guardDievaluasi = false

        // Context sengaja mock ketat: bila backend sampai disentuh, test gagal.
        VelumTunnel.up(context, prefs, shouldContinue = {
            guardDievaluasi = true
            false
        })

        assertTrue("guard harus dievaluasi", guardDievaluasi)
        assertEquals("state tidak boleh berubah", Tunnel.State.DOWN, VelumTunnel.state)
    }

    @Test
    fun pembatalanTepatSebelumUpTidakMeninggalkanTunnelUpDanMenutupOperasiSekali() {
        val worker = Executors.newSingleThreadExecutor()
        try {
            val watcher = mockk<VelumHandshakeWatcher>()
            val context = mockk<Context>()
            val prefs = mockk<Prefs>(relaxed = true)
            every { prefs.manualEndpoint } returns null
            every { prefs.effectiveEndpoint } returns "primary.example:2408"

            val masukTraffic = CountDownLatch(1)
            val lepasTraffic = CountDownLatch(1)
            val upDievaluasi = CountDownLatch(1)
            mockkObject(VelumTunnel, EndpointProbe)
            every { EndpointProbe.sanitizeStoredEndpoints(any()) } returns false
            every { VelumTunnel.traffic(any()) } answers {
                // Titik paling dekat sebelum `up()`: pembatalan terjadi di sini.
                masukTraffic.countDown()
                lepasTraffic.await(5, TimeUnit.SECONDS)
                null
            }
            val guardUp = AtomicReference<() -> Boolean>()
            every { VelumTunnel.up(any(), any(), any()) } answers {
                guardUp.set(arg<() -> Boolean>(2))
                upDievaluasi.countDown()
            }

            val selesai = CountDownLatch(1)
            val hasil = AtomicReference<Boolean>()
            val panggilan = AtomicInteger()
            val operasi = VelumAsyncConnection(worker, watcher).connect(context, prefs, 1_000L) {
                panggilan.incrementAndGet()
                hasil.set(it)
                selesai.countDown()
            }

            assertTrue("pekerjaan harus mencapai titik sebelum UP", masukTraffic.await(2, TimeUnit.SECONDS))
            operasi.cancel()
            lepasTraffic.countDown()

            assertTrue("guard UP harus dievaluasi", upDievaluasi.await(2, TimeUnit.SECONDS))
            assertFalse(
                "guard harus menolak setelah niat dibatalkan",
                guardUp.get().invoke()
            )
            assertTrue("operasi yang dibatalkan tetap harus ditutup", selesai.await(2, TimeUnit.SECONDS))
            assertFalse("hasil tidak boleh sukses", hasil.get())
            assertEquals("completion harus tepat sekali", 1, panggilan.get())
        } finally {
            worker.shutdownNow()
        }
    }
}
