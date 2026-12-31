package com.rollinkxx.velum

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * N-02: registrasi tidak boleh menahan UI tanpa batas dan harus dapat dibatalkan.
 *
 * `nowMs`/`sleepMs` diinjeksi sehingga waktu berjalan deterministik; yang diuji adalah
 * keputusan produksi yang sama (`VelumRegistrationRetry.run`).
 */
class VelumRegistrationRetryTest {
    private var nowMs = 0L
    private val tidur = mutableListOf<Long>()

    @Before
    fun setUp() {
        VelumLog.sink = { _, _, _, _ -> }
    }

    private fun jalankan(
        cancelled: () -> Boolean,
        register: (remainingMs: Long) -> Unit
    ) = VelumRegistrationRetry.run(
        cancelled = cancelled,
        register = register,
        nowMs = { nowMs },
        sleepMs = { ms ->
            tidur += ms
            nowMs += ms
        }
    )

    @Test
    fun pembatalanSebelumPercobaanPertamaTidakMenyentuhJaringan() {
        var panggilan = 0

        val error = runCatching {
            jalankan(cancelled = { true }, register = { panggilan++ })
        }.exceptionOrNull()

        assertTrue("harus berhenti sebagai pembatalan, bukan sukses", error is VelumApi.CancelledException)
        assertEquals("registrasi tidak boleh dicoba setelah niat dibatalkan", 0, panggilan)
    }

    @Test
    fun pembatalanSelamaJedaMenghentikanPercobaanKedua() {
        var batal = false
        var panggilan = 0

        val error = runCatching {
            jalankan(cancelled = { batal }, register = {
                panggilan++
                nowMs += 500
                batal = true
                throw SocketTimeoutException("jaringan blackhole")
            })
        }.exceptionOrNull()

        assertTrue("harus berhenti sebagai pembatalan", error is VelumApi.CancelledException)
        assertEquals("percobaan kedua tidak boleh berjalan setelah dibatalkan", 1, panggilan)
    }

    @Test
    fun anggaranTotalMembatasiWaktuRegistrasi() {
        var panggilan = 0

        val error = runCatching {
            jalankan(cancelled = { false }, register = {
                panggilan++
                // Satu percobaan menghabiskan hampir seluruh anggaran (blackhole).
                nowMs += 19_500
                throw SocketTimeoutException("jaringan blackhole")
            })
        }.exceptionOrNull()

        assertTrue("kegagalan harus dilaporkan", error is IOException)
        assertEquals("percobaan kedua tidak boleh dijalankan setelah anggaran habis", 1, panggilan)
        assertTrue(
            "total waktu ${nowMs}ms melewati anggaran ${VelumRegistrationRetry.BUDGET_MS}ms",
            nowMs <= VelumRegistrationRetry.BUDGET_MS
        )
    }

    @Test
    fun penolakanServerTidakDiulang() {
        var panggilan = 0

        val error = runCatching {
            jalankan(cancelled = { false }, register = {
                panggilan++
                throw VelumApi.HttpError(403, "HTTP 403")
            })
        }.exceptionOrNull()

        assertTrue(error is VelumApi.HttpError)
        assertEquals("penolakan server tidak layak diulang", 1, panggilan)
        assertTrue("tidak perlu jeda bila tidak mengulang", tidur.isEmpty())
    }

    @Test
    fun keberhasilanPertamaTidakMengulang() {
        var panggilan = 0

        jalankan(cancelled = { false }, register = { panggilan++ })

        assertEquals(1, panggilan)
        assertTrue(tidur.isEmpty())
    }
}
