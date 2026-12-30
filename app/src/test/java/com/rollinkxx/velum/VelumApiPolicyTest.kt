package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumApiPolicyTest {

    @Test
    fun batasWaktuNaikPerPercobaan() {
        assertEquals(15_000, VelumApiPolicy.timeoutMs(0))
        assertEquals(30_000, VelumApiPolicy.timeoutMs(1))
        assertEquals(45_000, VelumApiPolicy.timeoutMs(2))
    }

    @Test
    fun percobaanDiLuarRentangMemakaiBatasTerdekat() {
        assertEquals(45_000, VelumApiPolicy.timeoutMs(9))
        assertEquals(15_000, VelumApiPolicy.timeoutMs(-3))
    }

    @Test
    fun jedaUlanganBertambahDuaKaliLipat() {
        assertEquals(1_500L, VelumApiPolicy.backoffMs(0))
        assertEquals(3_000L, VelumApiPolicy.backoffMs(1))
        assertEquals(6_000L, VelumApiPolicy.backoffMs(2))
    }

    @Test
    fun hanyaKegagalanJaringanYangDiulang() {
        assertTrue(VelumApiPolicy.shouldRetry(VelumError.Kind.NETWORK))
        assertFalse(VelumApiPolicy.shouldRetry(VelumError.Kind.SERVER_REJECT))
        assertFalse(VelumApiPolicy.shouldRetry(VelumError.Kind.STORAGE))
        assertFalse(VelumApiPolicy.shouldRetry(VelumError.Kind.KEYSTORE))
    }

    @Test
    fun percobaanTerakhirTidakMengulang() {
        assertTrue(VelumApiPolicy.shouldRetry(1, VelumError.Kind.NETWORK))
        assertFalse(VelumApiPolicy.shouldRetry(VelumApiPolicy.maxAttempts - 1, VelumError.Kind.NETWORK))
    }
}
