package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTunnelRestartTest {

    private fun effective(enabled: Boolean, stored: Set<String>): Set<String> =
        VelumSplitTunnel.effective(enabled, stored) { true }

    @Test
    fun menyalakanSaatDaftarKosongTidakMemerlukanRestart() {
        val before = effective(false, emptySet())
        val after = effective(true, emptySet())

        assertFalse(SplitTunnelRestart.requiresRestart(true, before, after))
    }

    @Test
    fun menyalakanDenganPengecualianMemerlukanRestartSaatTunnelUp() {
        val before = effective(false, setOf("a"))
        val after = effective(true, setOf("a"))

        assertTrue(SplitTunnelRestart.requiresRestart(true, before, after))
    }

    @Test
    fun tunnelDownTidakMemerlukanRestart() {
        assertFalse(
            SplitTunnelRestart.requiresRestart(
                tunnelUp = false,
                before = emptySet(),
                after = setOf("a")
            )
        )
    }

    @Test
    fun applyMemanggilRestartLaluRekonsiliasi() {
        var restarted = false
        var reconciled = false

        val outcome = SplitTunnelRestart.apply(
            tunnelUp = true,
            before = emptySet(),
            after = setOf("a"),
            restart = { restarted = true },
            reconcile = { reconciled = true }
        )

        assertEquals(SplitTunnelRestart.Status.APPLIED, outcome.status)
        assertFalse(outcome.failed)
        assertTrue(restarted)
        assertTrue(reconciled)
    }

    @Test
    fun applyMelewatiRestartSaatTidakAdaPerubahanEfektif() {
        var restarted = false
        var reconciled = false

        val outcome = SplitTunnelRestart.apply(
            tunnelUp = true,
            before = emptySet(),
            after = emptySet(),
            restart = { restarted = true },
            reconcile = { reconciled = true }
        )

        assertEquals(SplitTunnelRestart.Status.SKIPPED_UNCHANGED, outcome.status)
        assertFalse(restarted)
        assertFalse(reconciled)
    }

    @Test
    fun applyMelewatiRestartSaatTunnelDown() {
        var restarted = false

        val outcome = SplitTunnelRestart.apply(
            tunnelUp = false,
            before = emptySet(),
            after = setOf("a"),
            restart = { restarted = true },
            reconcile = {}
        )

        assertEquals(SplitTunnelRestart.Status.SKIPPED_TUNNEL_DOWN, outcome.status)
        assertFalse(restarted)
    }

    @Test
    fun kegagalanTetapMerekonsiliasiDanMemberiPesan() {
        val boom = IllegalStateException("boom")
        var restarted = false
        var reconciled = false

        val outcome = SplitTunnelRestart.apply(
            tunnelUp = true,
            before = emptySet(),
            after = setOf("a"),
            restart = {
                restarted = true
                throw boom
            },
            reconcile = { reconciled = true }
        )

        assertEquals(SplitTunnelRestart.Status.FAILED, outcome.status)
        assertTrue(outcome.failed)
        assertTrue(restarted)
        assertTrue("state harus diselaraskan walau restart gagal", reconciled)
        assertEquals(boom, outcome.error)
        assertEquals(R.string.split_tunnel_restart_failed, SplitTunnelRestart.messageRes(outcome))
    }

    @Test
    fun suksesTidakMemberiPesan() {
        val outcome = SplitTunnelRestart.Outcome(SplitTunnelRestart.Status.APPLIED)

        assertNull(SplitTunnelRestart.messageRes(outcome))
    }
}
