package com.rollinkxx.velum

import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Uji [VelumEndpointFallback] — keputusan host mana yang boleh dicoba setelah handshake
 * endpoint utama gagal, dan kapan endpoint yang berhasil dicatat sebagai bukti.
 *
 * Sebelumnya kedua fungsi ini hanya dipalsukan (mock) di [VelumAsyncConnectionTest],
 * sehingga penyaringan host yang sedang gagal, pemadatan duplikat, dan batas
 * [VelumEndpointFallback.MAX_ENDPOINT_FALLBACKS] tidak pernah dieksekusi pengujian.
 */
class VelumEndpointFallbackTest {

    private val prefs = Prefs.forTest(FakeSharedPreferences())
    private lateinit var asalSink: (Int, String, String, Throwable?) -> Unit

    @Before
    fun setUp() {
        asalSink = VelumLog.sink
        VelumLog.sink = { _, _, _, _ -> }
        mockkObject(EndpointProbe)
    }

    @After
    fun tearDown() {
        unmockkAll()
        VelumLog.sink = asalSink
    }

    @Test
    fun manualEndpoint_mematikanSeluruhFallbackOtomatis() {
        prefs.manualEndpoint = "manual.example:2408"
        every { EndpointProbe.measureRanked(any(), any()) } returns listOf("162.159.192.2")

        assertTrue(VelumEndpointFallback.rankedEndpointCandidates(prefs).isEmpty())
        // Pilihan pengguna tidak boleh memicu pengukuran jaringan sama sekali.
        verify(exactly = 0) { EndpointProbe.measureRanked(any(), any()) }
    }

    @Test
    fun hostYangSedangGagalDisaring_duplikatDipadatkan_urutanDipertahankan() {
        prefs.speedEndpoint = "162.159.192.1:2408"
        every { EndpointProbe.measureRanked(any(), any()) } returns listOf(
            "162.159.192.1",
            "162.159.192.2",
            "162.159.192.2",
            "162.159.192.3"
        )

        assertEquals(
            listOf("162.159.192.2", "162.159.192.3"),
            VelumEndpointFallback.rankedEndpointCandidates(prefs)
        )
    }

    @Test
    fun kandidatDibatasiTigaPerRotasi() {
        every { EndpointProbe.measureRanked(any(), any()) } returns
            (1..6).map { "162.159.192.$it" }

        val kandidat = VelumEndpointFallback.rankedEndpointCandidates(prefs)

        assertEquals(VelumEndpointFallback.MAX_ENDPOINT_FALLBACKS, kandidat.size)
        assertEquals(
            listOf("162.159.192.1", "162.159.192.2", "162.159.192.3"),
            kandidat
        )
    }

    @Test
    fun pengukuranMenyertakanKandidatBelumTerukur() {
        // TCP:443 tertutup tidak membuktikan UDP WireGuard tertutup, jadi jalur fallback
        // harus tetap menawarkan kandidat yang belum berhasil diukur.
        every { EndpointProbe.measureRanked(any(), any()) } returns emptyList()

        VelumEndpointFallback.rankedEndpointCandidates(prefs)

        verify(exactly = 1) { EndpointProbe.measureRanked(prefs, includeUnprobed = true) }
    }

    @Test
    fun handshakeOtomatis_mencatatEndpointEfektifSebagaiBukti() {
        prefs.speedEndpoint = "162.159.192.2:2408"

        VelumEndpointFallback.rememberWorkingEndpoint(prefs)

        assertEquals("162.159.192.2:2408", prefs.workingEndpoint)
    }

    @Test
    fun handshakeSaatManual_tidakMencatatEndpointManualSebagaiBuktiOtomatis() {
        prefs.manualEndpoint = "manual.example:2408"

        VelumEndpointFallback.rememberWorkingEndpoint(prefs)

        // Bila nilai manual ikut tersimpan, ia akan tetap menang atas hasil proba
        // setelah pengguna menghapus endpoint manualnya.
        assertNull(prefs.workingEndpoint)
    }

    @Test
    fun handshakeKandidatPending_mempromosikanKandidatItu() {
        prefs.workingEndpoint = "162.159.192.9:2408"
        prefs.pendingEndpoint = "162.159.192.3:2408"

        VelumEndpointFallback.rememberWorkingEndpoint(prefs)

        assertEquals("162.159.192.3:2408", prefs.workingEndpoint)
    }

    @Test
    fun tanpaEndpointEfektif_tidakMenulisBukti() {
        VelumEndpointFallback.rememberWorkingEndpoint(prefs)

        assertNull(prefs.workingEndpoint)
    }
}
