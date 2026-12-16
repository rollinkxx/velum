package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumAlwaysOnPolicyTest {
    private fun canStart(
        registered: Boolean = true,
        consentMissing: Boolean = false
    ) = VelumAlwaysOnPolicy.canStart(registered, consentMissing)

    @Test
    fun terdaftarDanAdaPersetujuanBolehMulai() {
        assertTrue(canStart())
    }

    @Test
    fun belumTerdaftarTidakBolehMulai() {
        assertFalse(canStart(registered = false))
    }

    @Test
    fun persetujuanVpnHilangTidakBolehMulai() {
        assertFalse(canStart(consentMissing = true))
    }
}
