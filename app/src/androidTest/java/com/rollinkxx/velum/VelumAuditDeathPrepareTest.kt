package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fase 1 uji kematian proses: tinggalkan sesi hidup dengan memo niat tersimpan.
 * Workflow kemudian menjalankan `am force-stop` + peluncuran ulang, lalu fase 2.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditDeathPrepareTest : VelumAuditScenario("death") {

    override fun pertahankanSesi(): Boolean = true

    @Test
    fun preparePersistentSessionForProcessDeath() {
        harness.resetState()
        sambung()

        val prefs = Prefs.of(context)
        assertTrue("memo niat (wasUp) harus true sebelum proses dibunuh", prefs.wasUp)
        assertTrue("endpoint harus tersimpan sebelum proses dibunuh", prefs.effectiveEndpoint != null)
        harness.log("death", "siap", "wasUp" to prefs.wasUp, "endpoint" to prefs.effectiveEndpoint)
    }
}
