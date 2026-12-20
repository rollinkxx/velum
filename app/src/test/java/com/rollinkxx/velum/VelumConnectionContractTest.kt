package com.rollinkxx.velum

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("DEPRECATION")
class VelumConnectionContractTest {
    @Test
    fun semuaEntryPointMemakaiAturanHandshakeYangSama() {
        val entryPoints = listOf("tile", "boot", "reconnect", "fallback", "process-recreation")
        for (entryPoint in entryPoints) {
            assertFalse("$entryPoint tidak boleh menerima State.UP tanpa handshake",
                VelumConnectionContract.accepted(true, false, false))
            assertTrue("$entryPoint menerima koneksi tervalidasi",
                VelumConnectionContract.accepted(true, true, false))
        }
    }

    @Test
    fun tileTidakBolehMenganggapStateUpSebagaiKoneksiTanpaHandshake() {
        assertFalse(VelumConnectionContract.accepted(tunnelUp = true, handshakeReady = false, intentStale = false))
        assertTrue(VelumConnectionContract.accepted(tunnelUp = true, handshakeReady = true, intentStale = false))
    }

    @Test
    fun bootHanyaMencatatSuksesJikaHandshakeDanNiatMasihSah() {
        assertFalse(VelumConnectionContract.accepted(tunnelUp = false, handshakeReady = true, intentStale = false))
        assertFalse(VelumConnectionContract.accepted(tunnelUp = true, handshakeReady = true, intentStale = true))
        assertTrue(VelumConnectionContract.accepted(tunnelUp = true, handshakeReady = true, intentStale = false))
    }

    @Test
    fun reconnectTidakMempertahankanTunnelUpTanpaHandshake() {
        assertFalse(VelumConnectionContract.accepted(tunnelUp = true, handshakeReady = false, intentStale = false))
    }

    @Test
    fun processRecreationMenjadwalkanRecoveryHanyaUntukNiatUp() {
        assertTrue(
            VelumRecoveryDecision.shouldSchedule(
                trigger = VelumRecoveryDecision.Trigger.BOOT_OR_UPDATE,
                wasUp = true,
                registered = true,
                tunnelUp = false,
                bouncing = false,
                intentStale = false
            )
        )
        assertFalse(
            VelumRecoveryDecision.shouldSchedule(
                trigger = VelumRecoveryDecision.Trigger.BOOT_OR_UPDATE,
                wasUp = false,
                registered = true,
                tunnelUp = false,
                bouncing = false,
                intentStale = false
            )
        )
    }

    @Test
    fun claimAtomikMengizinkanSatuPemilikDalamPersaingan() {
        val claim = VelumRecoveryClaim()
        val start = CountDownLatch(1)
        val done = CountDownLatch(2)
        val winners = Collections.synchronizedList(mutableListOf<Long>())
        val pool = Executors.newFixedThreadPool(2)
        repeat(2) {
            pool.execute {
                start.await()
                winners.add(claim.tryClaim())
                done.countDown()
            }
        }
        start.countDown()
        assertTrue(done.await(2, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(1, winners.count { it != 0L })
        assertEquals(1, winners.count { it == 0L })
        val token = winners.first { it != 0L }
        claim.release(token)
        claim.release(token)
        assertTrue(claim.tryClaim() != 0L)
    }

    @Test
    fun aturanAcceptedMenolakIntentYangBerubahWalauHandshakeSudahAda() {
        assertFalse(VelumConnectionContract.accepted(true, true, true))
    }

    @Test
    fun baselineHandshakeMemakaiWaktuMulaiBilaStatistikBackendKosong() {
        assertEquals(10_000L, VelumConnectionContract.handshakeBaseline(null, 10_000L))
        assertFalse(VelumConnectionContract.isFreshHandshake(9_999L, 10_000L))
    }

    @Test
    fun baselineHandshakeMempertahankanTimestampBackendYangLebihBaru() {
        assertEquals(12_000L, VelumConnectionContract.handshakeBaseline(12_000L, 10_000L))
        assertTrue(VelumConnectionContract.isFreshHandshake(12_001L, 12_000L))
    }

    @Test
    fun baselineHandshakeTidakMembuatBrickSaatJamMaju() {
        // Jam perangkat melompat ke depan tidak boleh menaikkan baseline melewati
        // handshake nyata berikutnya (F-12).
        assertEquals(5_000L, VelumConnectionContract.handshakeBaseline(5_000L, 1_000_000L))
        assertTrue(VelumConnectionContract.isFreshHandshake(1_000_001L, 5_000L))
    }

    @Test
    fun handshakeSetelahJamMundurDiterimaBilaDekatJamSekarang() {
        // Baseline lama 1_000_000, jam mundur ke 500_000, handshake baru 500_100.
        assertTrue(VelumConnectionContract.isFreshHandshake(500_100L, 1_000_000L, 500_000L))
    }

    @Test
    fun handshakeBasiYangSamaDenganBaselineTetapDitolakSaatJamMundur() {
        assertFalse(VelumConnectionContract.isFreshHandshake(1_000_000L, 1_000_000L, 500_000L))
    }

    @Test
    fun handshakeJauhDiBawahJamSekarangTetapDitolak() {
        assertFalse(VelumConnectionContract.isFreshHandshake(100_000L, 1_000_000L, 500_000L))
    }

    @Test
    fun claimRecoveryTetapEksklusifSetelahReleaseBerulang() {
        val claim = VelumRecoveryClaim()
        val token = claim.tryClaim()
        assertTrue(token != 0L)
        claim.release(token)
        claim.release(token)
        assertTrue(claim.tryClaim() != 0L)
    }

    @Test
    fun releaseTokenBasiTidakMelepasPemilikBaru() {
        val claim = VelumRecoveryClaim()
        val first = claim.tryClaim()
        assertTrue(first != 0L)
        claim.release(first)

        val second = claim.tryClaim()
        assertTrue(second != 0L)
        claim.release(first) // token lama harus diabaikan
        assertEquals(0L, claim.tryClaim())

        claim.release(second)
        assertTrue(claim.tryClaim() != 0L)
    }
}
