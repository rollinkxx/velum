package com.rollinkxx.velum

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Jalur Always-on dipanggil dari `GoBackend.setAlwaysOnCallback`, yang berjalan di main
 * thread `onStartCommand`. Pembukaan [Prefs] (dekripsi seluruh berkas) dan
 * `VpnService.prepare` (binder ke system_server) tidak boleh berjalan di sana (N-06b).
 *
 * Tes memakai seam [VelumAlwaysOn] sehingga tidak memerlukan VPN nyata: Prefs diganti
 * `FakeSharedPreferences`, persetujuan VPN dan penyambung tunnel diganti stub.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VelumAlwaysOnTest {

    private val storage = FakeSharedPreferences()
    private val prefs = Prefs.forTest(storage)
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dijalankan = mutableListOf<Runnable>()

    @Before
    fun setUp() {
        VelumLog.sink = { _, _, _, _ -> }
        VelumAlwaysOn.resetForTest()
        VelumAlwaysOn.prefsLoader = { prefs }
        VelumAlwaysOn.consentMissing = { false }
        // Executor yang menahan tugas sampai tes memintanya: membuktikan callback tidak
        // menjalankan kerja berat secara langsung.
        VelumAlwaysOn.executor = Executor { dijalankan += it }
    }

    @After
    fun tearDown() {
        VelumAlwaysOn.resetForTest()
    }

    private fun terdaftar() {
        prefs.privateKey = "kunci-privat"
        prefs.addressV4 = "172.16.0.2"
        prefs.peerPublicKey = "kunci-peer"
        prefs.endpoint = "engage.cloudflareclient.com:2408"
    }

    private fun jalankanAntrean() {
        while (dijalankan.isNotEmpty()) dijalankan.removeAt(0).run()
    }

    @Test
    fun bawaanMenyerahkanKerjaKeWorkerProses() {
        VelumAlwaysOn.resetForTest()
        assertSame(
            "kerja Always-on harus memakai worker proses, bukan executor sendiri",
            VelumAsync.worker,
            VelumAlwaysOn.executor
        )
    }

    @Test
    fun callbackKembaliSebelumKerjaBeratDijalankan() {
        terdaftar()
        var prefsDibuka = 0
        var disambung = 0
        VelumAlwaysOn.prefsLoader = {
            prefsDibuka++
            prefs
        }
        VelumAlwaysOn.connector = object : VelumAlwaysOnConnector {
            override fun connect(
                context: Context,
                prefs: Prefs,
                intentGen: Int,
                onResult: (Boolean) -> Unit
            ) {
                disambung++
                onResult(true)
            }
        }

        VelumAlwaysOn.startAsync(context)

        assertEquals("callback harus kembali tanpa membuka Prefs", 0, prefsDibuka)
        assertEquals("callback harus kembali tanpa menyambung", 0, disambung)
        assertEquals("kerja berat harus diantre ke worker", 1, dijalankan.size)

        jalankanAntrean()

        assertEquals(1, prefsDibuka)
        assertEquals(1, disambung)
    }

    @Test
    fun gerbangGagalTidakMenaikkanNiatDanTidakMenyambung() {
        // Belum terdaftar: gerbang Always-on harus menolak sebelum niat dinaikkan.
        var disambung = 0
        VelumAlwaysOn.connector = object : VelumAlwaysOnConnector {
            override fun connect(
                context: Context,
                prefs: Prefs,
                intentGen: Int,
                onResult: (Boolean) -> Unit
            ) {
                disambung++
                onResult(true)
            }
        }
        val niatAwal = VelumTunnel.currentIntent

        VelumAlwaysOn.startAsync(context)
        jalankanAntrean()

        assertEquals("gerbang gagal tidak boleh menyambung", 0, disambung)
        assertEquals(
            "gerbang gagal tidak boleh menaikkan niat",
            niatAwal,
            VelumTunnel.currentIntent
        )
    }

    @Test
    fun persetujuanVpnHilangTidakMenyambung() {
        terdaftar()
        var disambung = 0
        VelumAlwaysOn.consentMissing = { true }
        VelumAlwaysOn.connector = object : VelumAlwaysOnConnector {
            override fun connect(
                context: Context,
                prefs: Prefs,
                intentGen: Int,
                onResult: (Boolean) -> Unit
            ) {
                disambung++
                onResult(true)
            }
        }

        VelumAlwaysOn.startAsync(context)
        jalankanAntrean()

        assertEquals(0, disambung)
    }

    @Test
    fun gerbangLulusMenaikkanNiatLaluMenyambung() {
        terdaftar()
        var genDipakai = -1
        VelumAlwaysOn.connector = object : VelumAlwaysOnConnector {
            override fun connect(
                context: Context,
                prefs: Prefs,
                intentGen: Int,
                onResult: (Boolean) -> Unit
            ) {
                genDipakai = intentGen
                onResult(true)
            }
        }

        VelumAlwaysOn.startAsync(context)
        jalankanAntrean()

        assertTrue("niat harus dinaikkan sebelum menyambung", genDipakai > 0)
        assertEquals(
            "generasi yang dipegang penyambung harus generasi terbaru",
            VelumTunnel.currentIntent,
            genDipakai
        )
        assertTrue("Always-on adalah niat sambung", VelumTunnel.desiredUp)
        assertFalse("memo UP harus tersimpan setelah handshake terbukti", !prefs.wasUp)
    }

    @Test
    fun kerjaBerjalanDiThreadWorkerProses() {
        terdaftar()
        VelumAlwaysOn.executor = VelumAsync.worker
        val selesai = CountDownLatch(1)
        var threadKerja = ""
        VelumAlwaysOn.connector = object : VelumAlwaysOnConnector {
            override fun connect(
                context: Context,
                prefs: Prefs,
                intentGen: Int,
                onResult: (Boolean) -> Unit
            ) {
                threadKerja = Thread.currentThread().name
                onResult(true)
                selesai.countDown()
            }
        }

        VelumAlwaysOn.startAsync(context)

        assertTrue("kerja Always-on tidak selesai", selesai.await(5, TimeUnit.SECONDS))
        assertEquals("velum-async", threadKerja)
    }
}
