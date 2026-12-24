package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelHealthPolicyTest {
    private val now = 1_000_000_000L

    private fun recover(
        staleBy: Long = 300_001L,
        cooldownBy: Long = 120_001L,
        tunnelUp: Boolean = true,
        validated: Boolean = true,
        idle: Boolean = false,
        latestHandshakeMs: Long = now - staleBy
    ): Boolean = TunnelHealthPolicy.shouldRecover(
        nowMs = now,
        latestHandshakeMs = latestHandshakeMs,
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
    fun requiresPositiveHandshake() {
        assertFalse(recover(latestHandshakeMs = 0L))
    }

    @Test
    fun recoversWhenAllConditionsHold() {
        assertTrue(recover())
    }
}
