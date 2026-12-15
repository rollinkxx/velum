package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VelumProbePolicyTest {
    @Test
    fun effectiveEndpoint_manualMenangAtasSemua() {
        assertEquals(
            "manual:2408",
            VelumProbePolicy.effectiveEndpoint("manual:1", "pending:2", "working:3", "speed:4", "reg:5")
        )
    }

    @Test
    fun effectiveEndpoint_mengikutiUrutanPendingWorkingSpeedRegistrasi() {
        assertEquals(
            "162.159.192.2:2408",
            VelumProbePolicy.effectiveEndpoint(null, "162.159.192.2:2", "162.159.192.3:3", "162.159.192.4:4", "162.159.192.5:5")
        )
        assertEquals(
            "162.159.192.3:2408",
            VelumProbePolicy.effectiveEndpoint(null, null, "162.159.192.3:3", "162.159.192.4:4", "162.159.192.5:5")
        )
        assertEquals(
            "162.159.192.4:2408",
            VelumProbePolicy.effectiveEndpoint(null, null, null, "162.159.192.4:4", "162.159.192.5:5")
        )
        assertEquals(
            "162.159.192.5:2408",
            VelumProbePolicy.effectiveEndpoint(null, null, null, null, "162.159.192.5:5")
        )
        assertEquals(
            "162.159.192.1:2408",
            VelumProbePolicy.effectiveEndpoint(null, null, null, null, "162.159.193.1:2408")
        )
        assertNull(VelumProbePolicy.effectiveEndpoint(null, null, null, null, null))
    }

    @Test
    fun handshakeSaatManualAktif_tidakMenimpaWorkingOtomatis() {
        assertEquals(
            "working-lama:3",
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "manual:2408",
                manualEndpoint = "manual:2408",
                existingWorking = "working-lama:3"
            )
        )
        assertNull(
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "manual:2408",
                manualEndpoint = "manual:2408",
                existingWorking = null
            )
        )
    }

    @Test
    fun handshakeSaatOtomatis_mencatatEndpointEfektif() {
        assertEquals(
            "speed:2408",
            VelumProbePolicy.workingEndpointAfterHandshake(
                effective = "speed:2408",
                manualEndpoint = null,
                existingWorking = "working-lama:3"
            )
        )
    }

    @Test
    fun ubahManual_membuangWorkingYangBerasalDariManualLama() {
        assertNull(
            VelumProbePolicy.workingEndpointAfterManualChange(
                oldManual = "manual:2408",
                workingEndpoint = "manual:2408"
            )
        )
    }

    @Test
    fun ubahManual_mempertahankanWorkingOtomatisYangBerbeda() {
        assertEquals(
            "working-otomatis:3",
            VelumProbePolicy.workingEndpointAfterManualChange(
                oldManual = "manual:2408",
                workingEndpoint = "working-otomatis:3"
            )
        )
    }

    @Test
    fun candidatesFor_dohIpv6Only_tetapMenyertakanIpv4Statis() {
        val hasil = VelumProbePolicy.candidatesFor(
            dohRaw = "2606:4700:d0::a29f:c001,2606:4700:100::1,162.159.193.1",
            static = listOf("162.159.192.1", "162.159.192.2", "162.159.193.1")
        )
        assertTrue(hasil.contains("2606:4700:d0::a29f:c001"))
        assertTrue(hasil.contains("162.159.192.1"))
        assertTrue(hasil.contains("162.159.192.2"))
        assertTrue(hasil.none { it.startsWith("162.159.193.") || it.startsWith("2606:4700:100:") })
    }

    @Test
    fun candidatesFor_dohKosong_memakaiDaftarStatis() {
        val statis = listOf("162.159.192.1", "162.159.192.2")
        assertEquals(statis, VelumProbePolicy.candidatesFor(null, statis))
        assertEquals(statis, VelumProbePolicy.candidatesFor("bukan-ip", statis))
    }

    @Test
    fun candidatesFor_dohBanyak_tetapMenyisakanSlotStatis() {
        val doh = (4..15).joinToString(",") { "162.159.192.$it" }
        val statis = listOf("162.159.192.1", "162.159.192.2")
        val hasil = VelumProbePolicy.candidatesFor(doh, statis)
        assertTrue(hasil.size <= VelumDoh.MAX_STORED)
        assertTrue(hasil.contains("162.159.192.1"))
        assertTrue(hasil.contains("162.159.192.2"))
        assertEquals(hasil.size, hasil.distinct().size)
    }

    @Test
    fun candidatesFor_dohBanyak_mempertahankanSeluruhDaftarStatis() {
        val doh = (4..15).joinToString(",") { "162.159.192.$it" }
        val statis = VelumUpstream.CANDIDATES
        val hasil = VelumProbePolicy.candidatesFor(doh, statis)
        assertEquals(statis, hasil.take(statis.size))
        assertTrue(hasil.size <= VelumDoh.MAX_STORED)
        assertTrue(hasil.containsAll(statis))
    }

    @Test
    fun sanitizeDoh_menerimaIpv4DanIpv6() {
        assertEquals(
            listOf("162.159.192.7", "2606:4700:d0::a29f:c007"),
            VelumProbePolicy.sanitizeDohCandidates("162.159.192.7, 162.159.193.7, 2606:4700:100::1, 2606:4700:d0::a29f:c007, bukan-ip")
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
    fun preferIpv4_ipv6Terakhir_urutanRelatifTetap() {
        val ranked = listOf("2606:4700:d0::a29f:c003", "162.159.192.2", "2606:4700:d0::a29f:c001", "162.159.192.1")
        assertEquals(
            listOf("162.159.192.2", "162.159.192.1", "2606:4700:d0::a29f:c003", "2606:4700:d0::a29f:c001"),
            VelumProbePolicy.preferIpv4(ranked)
        )
    }

    @Test
    fun primaryChoice_melewatiIpv6_nullBilaHanyaIpv6() {
        assertEquals("162.159.192.2", VelumProbePolicy.primaryChoice(listOf("2606:4700:d0::a29f:c003", "162.159.192.2")))
        assertNull(VelumProbePolicy.primaryChoice(listOf("2606:4700:d0::a29f:c003", "2606:4700:d0::a29f:c001")))
        assertNull(VelumProbePolicy.primaryChoice(emptyList()))
    }

    @Test
    fun effectiveEndpoint_domainEngageDigantiIpv4Statis() {
        val ip = VelumUpstream.CANDIDATES.first(VelumFormat::isIpv4)
        assertEquals(
            "$ip:2408",
            VelumProbePolicy.effectiveEndpoint(null, null, null, null, "engage.cloudflareclient.com:2408")
        )
        assertEquals(
            "$ip:2408",
            VelumProbePolicy.avoidEngageDns("engage.cloudflareclient.com:500")
        )
    }

    @Test
    fun endpointCacheMempertahankanPortWireGuardResmiDanMenormalkanPortAsing() {
        // Port 500/1701/4500 kini merupakan fallback resmi; nilai itu harus bertahan
        // setelah restart. Hanya port nonstandar dari cache yang dinormalisasi ke 2408.
        assertEquals("162.159.192.1:500",
            VelumProbePolicy.allowedStoredEndpoint("162.159.192.1:500"))
        assertEquals("[2606:4700:d0::a29f:c001]:4500",
            VelumProbePolicy.allowedStoredEndpoint("[2606:4700:d0::a29f:c001]:4500"))
        assertEquals("162.159.192.1:2408",
            VelumProbePolicy.allowedStoredEndpoint("162.159.192.1:444"))
    }

    @Test
    fun effectiveEndpoint_manualDomainEngageTidakDisentuh() {
        assertEquals(
            "engage.cloudflareclient.com:2408",
            VelumProbePolicy.effectiveEndpoint("engage.cloudflareclient.com:2408", null, null, null, "reg:2408")
        )
    }

    @Test
    fun avoidEngageDns_endpointLainDibiarkan() {
        assertEquals("162.159.192.2:2408", VelumProbePolicy.avoidEngageDns("162.159.192.2:2408"))
        assertEquals("162.159.192.1:2408", VelumProbePolicy.avoidEngageDns("162.159.193.1:2408"))
        assertEquals("162.159.192.1:2408", VelumProbePolicy.avoidEngageDns("engage.cloudflareclient.com:2408"))
        assertNull(VelumProbePolicy.avoidEngageDns(null))
    }
}
