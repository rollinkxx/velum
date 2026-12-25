package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    private val storage = FakeSharedPreferences()
    private val prefs = Prefs.forTest(storage)

    private fun registration(
        id: String = "dev-1",
        v6: String? = "fd00::1"
    ) = VelumRegistration.Result(
        id = id,
        token = "token-1",
        addressV4 = "172.16.0.2",
        addressV6 = v6,
        peerPublicKey = "peer-1",
        endpoint = "162.159.192.1:2408"
    )

    @Test
    fun isRegisteredRequiresEveryCoreField() {
        assertFalse(prefs.isRegistered)
        prefs.privateKey = "key"
        prefs.addressV4 = "172.16.0.2"
        prefs.peerPublicKey = "peer"
        assertFalse("endpoint masih kosong", prefs.isRegistered)
        prefs.endpoint = "162.159.192.1:2408"
        assertTrue(prefs.isRegistered)
    }

    @Test
    fun saveRegistrationWritesAllFieldsAndEnablesWarp() {
        prefs.saveRegistration(registration(), "private-key")

        assertEquals("private-key", prefs.privateKey)
        assertEquals("dev-1", prefs.deviceId)
        assertEquals("token-1", prefs.token)
        assertEquals("172.16.0.2", prefs.addressV4)
        assertEquals("fd00::1", prefs.addressV6)
        assertEquals("peer-1", prefs.peerPublicKey)
        assertEquals("162.159.192.1:2408", prefs.endpoint)
        assertTrue(prefs.warpEnabled)
        assertTrue(prefs.isRegistered)
    }

    @Test
    fun saveRegistrationRemovesStaleIpv6WhenResponseHasNone() {
        prefs.saveRegistration(registration(v6 = "fd00::1"), "private-key")
        prefs.saveRegistration(registration(id = "dev-2", v6 = null), "private-key-2")

        assertNull(prefs.addressV6)
        assertEquals("dev-2", prefs.deviceId)
    }

    @Test
    fun saveRegistrationLeavesPreviousValuesWhenCommitFails() {
        prefs.saveRegistration(registration(), "private-key")
        storage.failCommit = true

        assertThrows(StorageException::class.java) {
            prefs.saveRegistration(registration(id = "dev-2", v6 = null), "private-key-2")
        }

        assertEquals("dev-1", prefs.deviceId)
        assertEquals("private-key", prefs.privateKey)
        assertEquals("fd00::1", prefs.addressV6)
    }

    @Test
    fun saveRegistrationRejectsIpv6ReadBackMismatch() {
        storage.stringReadOverrides = mapOf("addr_v6" to "fd00::corrupt")

        assertThrows(StorageException::class.java) {
            prefs.saveRegistration(registration(v6 = "fd00::1"), "private-key")
        }
    }

    @Test
    fun clearPreservesUserOwnedFieldsAndRemovesRegistration() {
        prefs.saveRegistration(registration(), "private-key")
        prefs.wasUp = true
        prefs.excludedApps = setOf("com.example.one", "com.example.two")
        prefs.manualEndpoint = "162.159.193.1:2408"

        prefs.clear()

        assertNull(prefs.privateKey)
        assertNull(prefs.deviceId)
        assertNull(prefs.token)
        assertNull(prefs.addressV4)
        assertNull(prefs.addressV6)
        assertNull(prefs.peerPublicKey)
        assertNull(prefs.endpoint)
        assertFalse(prefs.warpEnabled)
        assertTrue(prefs.wasUp)
        assertEquals(setOf("com.example.one", "com.example.two"), prefs.excludedApps)
        assertEquals("162.159.193.1:2408", prefs.manualEndpoint)
    }

    @Test
    fun clearLeavesPreviousValuesWhenCommitFails() {
        prefs.saveRegistration(registration(), "private-key")
        storage.failCommit = true

        assertThrows(StorageException::class.java) { prefs.clear() }

        assertEquals("dev-1", prefs.deviceId)
        assertEquals("private-key", prefs.privateKey)
    }

    @Test
    fun effectiveEndpointFollowsDocumentedPriority() {
        prefs.endpoint = "162.159.192.1:2408"
        assertEquals("162.159.192.1:2408", prefs.effectiveEndpoint)

        prefs.speedEndpoint = "162.159.192.2:2408"
        assertEquals("162.159.192.2:2408", prefs.effectiveEndpoint)

        prefs.workingEndpoint = "162.159.192.3:2408"
        assertEquals("162.159.192.3:2408", prefs.effectiveEndpoint)

        prefs.pendingEndpoint = "162.159.192.4:2408"
        assertEquals("162.159.192.4:2408", prefs.effectiveEndpoint)

        prefs.manualEndpoint = "manual:2408"
        assertEquals("manual:2408", prefs.effectiveEndpoint)
    }

    @Test
    fun lastTestRoundTripsThroughStorage() {
        val result = VelumTestResult(
            kind = VelumTestResult.Kind.ACTIVE,
            atEpochMs = 1_700_000_000_000,
            colo = "SIN",
            detail = "warp=on"
        )
        prefs.lastTest = result
        assertEquals(result, prefs.lastTest)

        prefs.lastTest = null
        assertNull(prefs.lastTest)
    }

    @Test
    fun durableWritesReportCommitFailure() {
        storage.failCommit = true

        assertFalse(prefs.setWasUpDurable(true))
    }

    @Test
    fun splitTunnelIsOffByDefaultAndOldListIsQuarantined() {
        prefs.excludedApps = setOf("com.example.one")

        assertFalse(prefs.splitTunnelEnabled)
        assertFalse("flag belum pernah diset", prefs.hasSplitTunnelChoice)
        assertEquals(
            setOf("com.example.one"),
            VelumSplitTunnel.quarantined(prefs.hasSplitTunnelChoice, prefs.excludedApps)
        )
    }

    @Test
    fun enablingSplitTunnelRecordsExplicitChoice() {
        prefs.splitTunnelEnabled = true

        assertTrue(prefs.splitTunnelEnabled)
        assertTrue(prefs.hasSplitTunnelChoice)
        assertEquals(emptySet<String>(), VelumSplitTunnel.quarantined(prefs.hasSplitTunnelChoice, prefs.excludedApps))
    }

    @Test
    fun clearPreservesConfirmedSplitTunnelChoice() {
        prefs.saveRegistration(registration(), "private-key")
        prefs.excludedApps = setOf("com.example.one")
        prefs.splitTunnelEnabled = true

        prefs.clear()

        assertTrue(prefs.splitTunnelEnabled)
        assertTrue(prefs.hasSplitTunnelChoice)
        assertEquals(setOf("com.example.one"), prefs.excludedApps)
    }

    @Test
    fun clearLeavesQuarantinedListUnconfigured() {
        prefs.saveRegistration(registration(), "private-key")
        prefs.excludedApps = setOf("com.example.one")

        prefs.clear()

        assertFalse(prefs.splitTunnelEnabled)
        assertFalse(prefs.hasSplitTunnelChoice)
        assertEquals(setOf("com.example.one"), prefs.excludedApps)
    }

    @Test
    fun clearAllRemovesSplitTunnelChoice() {
        prefs.excludedApps = setOf("com.example.one")
        prefs.splitTunnelEnabled = true

        prefs.clearAll()

        assertFalse(prefs.splitTunnelEnabled)
        assertFalse(prefs.hasSplitTunnelChoice)
        assertTrue(prefs.excludedApps.isEmpty())
    }

    @Test
    fun clearAllRemovesRegistrationAndUserOwnedFields() {
        prefs.saveRegistration(registration(), "private-key")
        prefs.wasUp = true
        prefs.manualEndpoint = "162.159.192.1:2408"
        prefs.excludedApps = setOf("com.example")
        prefs.lastTest = VelumTestResult(VelumTestResult.Kind.OFF, 1L)

        prefs.clearAll()

        assertFalse(prefs.isRegistered)
        assertFalse(prefs.wasUp)
        assertNull(prefs.manualEndpoint)
        assertTrue(prefs.excludedApps.isEmpty())
        assertNull(prefs.lastTest)
    }

    @Test
    fun clearAllLeavesValuesWhenCommitFails() {
        prefs.privateKey = "key"
        storage.failCommit = true
        assertThrows(StorageException::class.java) { prefs.clearAll() }
        assertEquals("key", prefs.privateKey)
    }
}
