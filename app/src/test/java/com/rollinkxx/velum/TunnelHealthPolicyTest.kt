package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelHealthPolicyTest {
    private val now = 1_000_000_000L

    /** Umur sesi yang sudah jauh melewati ambang; dipakai tes yang tidak menguji umur sesi. */
    private val sesiLama = TunnelHealthPolicy.STALE_HANDSHAKE_MS * 2

    private fun recover(
        staleBy: Long = 300_001L,
        cooldownBy: Long = 120_001L,
        tunnelUp: Boolean = true,
        validated: Boolean = true,
        idle: Boolean = false,
        latestHandshakeMs: Long = now - staleBy,
        sessionAgeMs: Long = sesiLama
    ): Boolean = TunnelHealthPolicy.shouldRecover(
        nowMs = now,
        latestHandshakeMs = latestHandshakeMs,
        sessionAgeMs = sessionAgeMs,
        tunnelUp = tunnelUp,
        networkValidated = validated,
        deviceIdle = idle,
        lastRecoveryMs = now - cooldownBy
    )

    @Test
    fun staleHandshakeBoundary() {
        assertFalse("299_999ms belum basi", recover(staleBy = 299_999L))
        assertFalse("300_000ms belum melewati ambang", recover(staleBy = 300_000L))
        assertTrue("300_001ms basi", recover(staleBy = 300_001L))
    }

    @Test
    fun recoveryCooldownBoundary() {
        assertFalse("cooldown 120_000ms belum lewat", recover(cooldownBy = 120_000L))
        assertTrue("cooldown 120_001ms lewat", recover(cooldownBy = 120_001L))
    }

    @Test
    fun requiresTunnelUp() {
        assertFalse(recover(tunnelUp = false))
    }

    @Test
    fun requiresValidatedNetwork() {
        assertFalse(recover(validated = false))
    }

    @Test
    fun skipsWhileDeviceIdle() {
        assertFalse(recover(idle = true))
    }

    @Test
    fun sesiUpBaruTanpaHandshakeTidakDipulihkan() {
        // Sesi muda dibiarkan: recovery tepat setelah sambung akan memutus koneksi yang sehat.
        for (umurSesi in listOf(0L, 1L, 1_000L, 299_999L, 300_000L)) {
            assertFalse(
                "umur sesi ${umurSesi}ms belum boleh dipulihkan",
                recover(latestHandshakeMs = 0L, sessionAgeMs = umurSesi)
            )
        }
    }

    @Test
    fun sesiUpLamaTanpaHandshakeDipulihkan() {
        // Handshake normal terjadi dalam hitungan detik setelah UP; sesi yang sudah
        // lama berjalan tanpa satu pun handshake berarti jalur data mati.
        assertTrue(
            "sesi > 300_000ms tanpa handshake harus dipulihkan",
            recover(latestHandshakeMs = 0L, sessionAgeMs = 300_001L)
        )
    }

    @Test
    fun handshakeTuaTetapDipulihkanTanpaMemandangUmurSesi() {
        // Perilaku lama (handshake basi) tidak boleh bergantung pada umur sesi.
        assertTrue(
            "handshake basi tetap memicu recovery meski umur sesi 0",
            recover(staleBy = 300_001L, sessionAgeMs = 0L)
        )
        assertFalse(
            "handshake belum basi tidak memicu recovery meski sesi lama",
            recover(staleBy = 300_000L, sessionAgeMs = sesiLama)
        )
    }

    @Test
    fun sesiLamaTanpaHandshakeTidakDipulihkanBilaPrasyaratGagal() {
        val tanpaHandshake = 0L
        assertFalse(
            "tunnel DOWN",
            recover(latestHandshakeMs = tanpaHandshake, sessionAgeMs = 300_001L, tunnelUp = false)
        )
        assertFalse(
            "jaringan tidak tervalidasi",
            recover(latestHandshakeMs = tanpaHandshake, sessionAgeMs = 300_001L, validated = false)
        )
        assertFalse(
            "perangkat Doze",
            recover(latestHandshakeMs = tanpaHandshake, sessionAgeMs = 300_001L, idle = true)
        )
    }

    @Test
    fun cooldownMenahanPemulihanSesiTanpaHandshake() {
        assertFalse(
            "cooldown 120_000ms belum lewat",
            recover(latestHandshakeMs = 0L, sessionAgeMs = 300_001L, cooldownBy = 120_000L)
        )
        assertTrue(
            "cooldown 120_001ms lewat",
            recover(latestHandshakeMs = 0L, sessionAgeMs = 300_001L, cooldownBy = 120_001L)
        )
    }

    @Test
    fun recoversWhenAllConditionsHold() {
        assertTrue(recover())
    }

    @Test
    fun clockJumpNormalIsNotDetected() {
        // epoch dan elapsed maju sama-sama 30 detik.
        assertFalse(
            TunnelHealthPolicy.clockJumped(
                prevEpochMs = 1_000_000L,
                prevElapsedMs = 500_000L,
                epochMs = 1_030_000L,
                elapsedMs = 530_000L
            )
        )
    }

    @Test
    fun clockJumpForwardOneHourIsDetected() {
        assertTrue(
            TunnelHealthPolicy.clockJumped(
                prevEpochMs = 1_000_000L,
                prevElapsedMs = 500_000L,
                epochMs = 1_000_000L + 3_600_000L,
                elapsedMs = 530_000L
            )
        )
    }

    @Test
    fun clockJumpBackwardOneHourIsDetected() {
        assertTrue(
            TunnelHealthPolicy.clockJumped(
                prevEpochMs = 1_000_000L,
                prevElapsedMs = 500_000L,
                epochMs = 1_000_000L - 3_600_000L,
                elapsedMs = 530_000L
            )
        )
    }

    @Test
    fun clockJumpBoundaryAtTolerance() {
        // Selisih delta tepat 300_000 ms: belum dianggap lompatan (harus > toleransi).
        assertFalse(
            TunnelHealthPolicy.clockJumped(
                prevEpochMs = 0L,
                prevElapsedMs = 0L,
                epochMs = 300_000L,
                elapsedMs = 0L
            )
        )
        assertTrue(
            TunnelHealthPolicy.clockJumped(
                prevEpochMs = 0L,
                prevElapsedMs = 0L,
                epochMs = 300_001L,
                elapsedMs = 0L
            )
        )
    }

    private fun evaluate(
        nowEpochMs: Long = now,
        nowElapsedMs: Long = 500_000L,
        prevEpochMs: Long = now - 30_000L,
        prevElapsedMs: Long = 500_000L - 30_000L,
        latestHandshakeMs: Long = now - 300_001L,
        sessionAgeMs: Long = sesiLama,
        tunnelUp: Boolean = true,
        networkValidated: Boolean = true,
        deviceIdle: Boolean = false,
        lastRecoveryMs: Long = now - 120_001L
    ) = TunnelHealthPolicy.evaluate(
        nowEpochMs = nowEpochMs,
        nowElapsedMs = nowElapsedMs,
        prevEpochMs = prevEpochMs,
        prevElapsedMs = prevElapsedMs,
        latestHandshakeMs = latestHandshakeMs,
        sessionAgeMs = sessionAgeMs,
        tunnelUp = tunnelUp,
        networkValidated = networkValidated,
        deviceIdle = deviceIdle,
        lastRecoveryMs = lastRecoveryMs
    )

    @Test
    fun evaluateRecoversWhenAllConditionsHold() {
        assertEquals(TunnelHealthPolicy.HealthAction.RECOVER, evaluate())
    }

    @Test
    fun evaluateSkipsOnForwardClockJump() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.SKIP_CLOCK_JUMP,
            evaluate(nowEpochMs = now + 3_600_000L)
        )
    }

    @Test
    fun evaluateSkipsOnBackwardClockJump() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.SKIP_CLOCK_JUMP,
            evaluate(nowEpochMs = now - 3_600_000L)
        )
    }

    @Test
    fun evaluateNoneWhenTunnelDown() {
        assertEquals(TunnelHealthPolicy.HealthAction.NONE, evaluate(tunnelUp = false))
    }

    @Test
    fun evaluateNoneWhenNotValidated() {
        assertEquals(TunnelHealthPolicy.HealthAction.NONE, evaluate(networkValidated = false))
    }

    @Test
    fun evaluateNoneWhenIdle() {
        assertEquals(TunnelHealthPolicy.HealthAction.NONE, evaluate(deviceIdle = true))
    }

    @Test
    fun evaluateRecoversWhenNoHandshakeOnOldSession() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.RECOVER,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 300_001L)
        )
    }

    @Test
    fun evaluateNoneWhenNoHandshakeButSessionFresh() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 0L)
        )
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 299_999L)
        )
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 300_000L)
        )
    }

    @Test
    fun evaluateNoneWhenNoHandshakeAndPrerequisitesFail() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 300_001L, tunnelUp = false)
        )
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 300_001L, networkValidated = false)
        )
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = 0L, sessionAgeMs = 300_001L, deviceIdle = true)
        )
    }

    @Test
    fun evaluateNoneWhenNoHandshakeAndCooldownActive() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(
                latestHandshakeMs = 0L,
                sessionAgeMs = 300_001L,
                lastRecoveryMs = now - 120_000L
            )
        )
    }

    @Test
    fun evaluateNoneWhenHandshakeFresh() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(latestHandshakeMs = now - 100_000L)
        )
    }

    @Test
    fun evaluateNoneWhenCooldownActive() {
        assertEquals(
            TunnelHealthPolicy.HealthAction.NONE,
            evaluate(lastRecoveryMs = now - 60_000L)
        )
    }
}
