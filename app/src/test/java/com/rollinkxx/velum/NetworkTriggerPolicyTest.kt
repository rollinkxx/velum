package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkTriggerPolicyTest {
    @Test
    fun bouncesOnValidatedToUnvalidated() {
        assertTrue(NetworkTriggerPolicy.shouldBounce(prevValidated = true, nowValidated = false, fromOwnTunnel = false))
    }

    @Test
    fun bouncesOnUnvalidatedToValidated() {
        assertTrue(NetworkTriggerPolicy.shouldBounce(prevValidated = false, nowValidated = true, fromOwnTunnel = false))
    }

    @Test
    fun ignoresUnchangedValidation() {
        assertFalse(NetworkTriggerPolicy.shouldBounce(prevValidated = true, nowValidated = true, fromOwnTunnel = false))
        assertFalse(NetworkTriggerPolicy.shouldBounce(prevValidated = false, nowValidated = false, fromOwnTunnel = false))
    }

    @Test
    fun ignoresOwnTunnelNetwork() {
        assertFalse(NetworkTriggerPolicy.shouldBounce(prevValidated = true, nowValidated = false, fromOwnTunnel = true))
        assertFalse(NetworkTriggerPolicy.shouldBounce(prevValidated = false, nowValidated = true, fromOwnTunnel = true))
    }
}
