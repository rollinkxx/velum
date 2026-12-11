package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointProbeTest {
    private val storage = FakeSharedPreferences()
    private val prefs = Prefs.forTest(storage).apply {
        endpoint = "162.159.192.1:2408"
    }

    @Test
    fun applyCandidateMovesPendingEndpointToNewHost() {
        assertTrue(EndpointProbe.applyCandidate(prefs, "162.159.193.1", null))
        assertEquals("162.159.193.1:2408", prefs.pendingEndpoint)
    }

    @Test
    fun applyCandidateRejectsTheHostThatJustFailed() {
        assertFalse(EndpointProbe.applyCandidate(prefs, "162.159.192.1", "162.159.192.1"))
        assertNull(prefs.pendingEndpoint)
    }

    @Test
    fun applyCandidateBracketsIpv6Host() {
        assertTrue(EndpointProbe.applyCandidate(prefs, "2606:4700:100::1", null))
        assertTrue(prefs.pendingEndpoint!!.startsWith("["))
        assertTrue(prefs.pendingEndpoint!!.endsWith("]:2408"))
    }

    @Test
    fun applyPortCandidateRejectsDuplicateEndpoint() {
        assertTrue(EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 500))
        assertEquals("162.159.192.1:500", prefs.pendingEndpoint)
        assertFalse(EndpointProbe.applyPortCandidate(prefs, "162.159.192.1", 500))
    }

    @Test
    fun promotePendingCandidateRecordsVerifiedWorkingEndpoint() {
        prefs.pendingEndpoint = "162.159.193.1:2408"

        EndpointProbe.promotePendingCandidate(prefs)

        assertNull(prefs.pendingEndpoint)
        assertEquals("162.159.193.1:2408", prefs.workingEndpoint)
        assertEquals("162.159.193.1:2408", prefs.speedEndpoint)
        assertTrue(prefs.speedEndpointAt > 0L)
    }

    @Test
    fun promoteRegistrationEndpointDoesNotKeepSpeedCache() {
        prefs.pendingEndpoint = "162.159.192.1:2408"

        EndpointProbe.promotePendingCandidate(prefs)

        assertEquals("162.159.192.1:2408", prefs.workingEndpoint)
        assertNull(prefs.speedEndpoint)
    }

    @Test
    fun discardPendingCandidateInvalidatesMatchingSpeedCache() {
        prefs.pendingEndpoint = "162.159.193.1:2408"
        prefs.speedEndpoint = "162.159.193.1:2408"
        prefs.speedEndpointAt = 123L

        EndpointProbe.discardPendingCandidate(prefs)

        assertNull(prefs.pendingEndpoint)
        assertNull(prefs.speedEndpoint)
        assertEquals(0L, prefs.speedEndpointAt)
    }

    @Test
    fun invalidateFailedEndpointClearsSpeedAndWorkingCaches() {
        prefs.speedEndpoint = "162.159.193.1:2408"
        prefs.workingEndpoint = "162.159.193.1:2408"

        EndpointProbe.invalidateFailedEndpoint(prefs, "162.159.193.1:2408")

        assertNull(prefs.speedEndpoint)
        assertNull(prefs.workingEndpoint)
    }

    @Test
    fun applyRotationClearsPendingCandidateThatWouldMaskNewEndpoint() {
        prefs.pendingEndpoint = "162.159.193.1:4500"
        prefs.workingEndpoint = "162.159.193.1:2408"
        prefs.speedEndpoint = "162.159.193.1:2408"

        val decision = VelumEndpointChoice.rotate(
            ranked = listOf("162.159.192.1"),
            currentHost = "162.159.193.1",
            registrationHost = "162.159.192.1",
            wgPort = 2408
        )

        assertTrue(EndpointProbe.applyRotation(prefs, decision))
        assertNull(prefs.pendingEndpoint)
        assertNull(prefs.workingEndpoint)
        assertEquals("162.159.192.1:2408", prefs.effectiveEndpoint)
    }
}
