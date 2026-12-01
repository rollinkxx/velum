package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VelumProbePolicyTest {
    @Test
    fun effectiveEndpoint_manualMenangAtasSemua() {
        assertEquals(
            "manual:1",
            VelumProbePolicy.effectiveEndpoint("manual:1", "pending:2", "working:3", "speed:4", "reg:5")
        )
    }

    @Test
    fun effectiveEndpoint_mengikutiUrutanPendingWorkingSpeedRegistrasi() {
        assertEquals(
            "pending:2",
            VelumProbePolicy.effectiveEndpoint(null, "pending:2", "working:3", "speed:4", "reg:5")
        )
        assertEquals(
            "working:3",
            VelumProbePolicy.effectiveEndpoint(null, null, "working:3", "speed:4", "reg:5")
        )
        assertEquals(
            "speed:4",
            VelumProbePolicy.effectiveEndpoint(null, null, null, "speed:4", "reg:5")
        )
        assertEquals(
            "reg:5",
            VelumProbePolicy.effectiveEndpoint(null, null, null, null, "reg:5")
        )
        assertNull(VelumProbePolicy.effectiveEndpoint(null, null, null, null, null))
    }

    @Test
    fun handshakeSaatManualAktif_tidakMenimpaWorkingOtomatis() {
        assertEquals(
            "working-lama:3",
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "manual:1",
                manualEndpoint = "manual:1",
                existingWorking = "working-lama:3"
            )
        )
        assertNull(
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "manual:1",
                manualEndpoint = "manual:1",
                existingWorking = null
            )
        )
    }

    @Test
    fun handshakeSaatOtomatis_mencatatEndpointEfektif() {
        assertEquals(
            "speed:4",
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "speed:4",
                manualEndpoint = null,
                existingWorking = "working-lama:3"
            )
        )
    }

    @Test
    fun ubahManual_membuangWorkingYangBerasalDariManualLama() {
        assertNull(
            VelumProbePolicy.workingEndpointAfterManualChange(
                oldManual = "manual:1",
                workingEndpoint = "manual:1"
            )
        )
    }

    @Test
    fun ubahManual_mempertahankanWorkingOtomatisYangBerbeda() {
        assertEquals(
            "working-otomatis:3",
            VelumProbePolicy.workingEndpointAfterManualChange(
                oldManual = "manual:1",
                workingEndpoint = "working-otomatis:3"
            )
        )
    }

    @Test
    fun sanitizeDoh_menerimaIpv4DanIpv6() {
        assertEquals(
            listOf("1.2.3.4", "2606:4700:100::1"),
            VelumProbePolicy.sanitizeDohCandidates("1.2.3.4, 2606:4700:100::1, bukan-ip")
        )
    }

    @Test
    fun gantiManualAKeB_membuangWorkingA() {
        assertNull(
            VelumProbePolicy.workingEndpointAfterManualChange(
                oldManual = "manual-a:1",
                workingEndpoint = "manual-a:1"
            )
        )
    }
}
