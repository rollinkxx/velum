package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun candidatesFor_dohIpv6Only_tetapMenyertakanIpv4Statis() {
        val hasil = VelumProbePolicy.candidatesFor(
            dohRaw = "2606:4700:100::1",
            static = listOf("162.159.192.1", "162.159.193.1")
        )
        assertTrue(hasil.contains("2606:4700:100::1"))
        assertTrue(hasil.contains("162.159.192.1"))
        assertTrue(hasil.contains("162.159.193.1"))
    }

    @Test
    fun candidatesFor_dohKosong_memakaiDaftarStatis() {
        val statis = listOf("162.159.192.1", "162.159.193.1")
        assertEquals(statis, VelumProbePolicy.candidatesFor(null, statis))
        assertEquals(statis, VelumProbePolicy.candidatesFor("bukan-ip", statis))
    }

    @Test
    fun candidatesFor_dohBanyak_tetapMenyisakanSlotStatis() {
        val doh = (1..12).joinToString(",") { "2606:4700:100::$it" }
        val statis = listOf("162.159.192.1", "162.159.193.1")
        val hasil = VelumProbePolicy.candidatesFor(doh, statis)
        assertTrue(hasil.size <= VelumDoh.MAX_STORED)
        assertTrue(hasil.contains("162.159.192.1"))
        assertTrue(hasil.contains("162.159.193.1"))
        assertEquals(hasil.size, hasil.distinct().size)
    }

    @Test
    fun candidatesFor_dohBanyak_mempertahankanSeluruhDaftarStatis() {
        val doh = (1..12).joinToString(",") { "2606:4700:100::$it" }
        val statis = VelumUpstream.CANDIDATES
        val hasil = VelumProbePolicy.candidatesFor(doh, statis)
        assertEquals(statis, hasil.take(statis.size))
        assertTrue(hasil.size <= VelumDoh.MAX_STORED)
        assertTrue(hasil.containsAll(statis))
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

    @Test
    fun failingHostToExclude_tetapMenghindariEndpointYangBaruDiinvalidasi() {
        assertEquals(
            "162.159.195.1",
            VelumProbePolicy.failingHostToExclude(
                attemptedEndpoint = "162.159.195.1:2408",
                currentEndpoint = "engage.cloudflareclient.com:2408"
            )
        )
    }

    @Test
    fun failingHostToExclude_memakaiEndpointSaatIniBilaPercobaanAwalTidakAda() {
        assertEquals(
            "162.159.193.1",
            VelumProbePolicy.failingHostToExclude(
                attemptedEndpoint = null,
                currentEndpoint = "162.159.193.1:2408"
            )
        )
    }

    @Test
    fun failingHostToExclude_mengabaikanEndpointKosong() {
        assertNull(VelumProbePolicy.failingHostToExclude("", ""))
        assertNull(VelumProbePolicy.failingHostToExclude(null, null))
    }

}
