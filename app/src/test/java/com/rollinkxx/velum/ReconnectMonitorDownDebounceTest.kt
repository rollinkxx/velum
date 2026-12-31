package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * POT-NET-002 / N-03: saat tunnel DOWN, kejadian jaringan beruntun tidak boleh memicu
 * recovery lebih sering daripada [ReconnectMonitor.DOWN_RECOVERY_MIN_MS]. Perilaku
 * debounce saat tunnel UP tidak boleh berubah.
 */
class ReconnectMonitorDownDebounceTest {
    private fun gate() = BounceGate(
        debounceMs = ReconnectMonitor.DEBOUNCE_MS,
        downRecoveryMinMs = ReconnectMonitor.DOWN_RECOVERY_MIN_MS
    )

    /** Meniru `bounce()`: kejadian yang diizinkan dihitung sebagai satu recovery. */
    private fun hitungRecovery(
        gate: BounceGate,
        tunnelUp: Boolean,
        waktuMs: List<Long>
    ): Int {
        var recovery = 0
        for (now in waktuMs) {
            if (gate.allow(nowMs = now, tunnelUp = tunnelUp, respectDebounce = true)) {
                recovery++
                // Produksi mencatat waktu UP setelah claim dimenangkan.
                if (tunnelUp) gate.markUp(now)
            }
        }
        return recovery
    }

    @Test
    fun nCallbackSaatTunnelDownDalamJendelaHanyaSatuRecovery() {
        val recovery = hitungRecovery(
            gate(),
            tunnelUp = false,
            waktuMs = listOf(0L, 500L, 1_000L, 1_500L, 2_000L)
        )

        assertEquals("badai callback tidak boleh menjadi badai recovery", 1, recovery)
    }

    @Test
    fun callbackSetelahJendelaLewatMemicuRecoveryBaru() {
        val minimum = ReconnectMonitor.DOWN_RECOVERY_MIN_MS
        val recovery = hitungRecovery(
            gate(),
            tunnelUp = false,
            waktuMs = listOf(0L, 1_000L, minimum - 1L, minimum, minimum * 2L)
        )

        assertEquals("kejadian setelah jendela harus diproses", 3, recovery)
    }

    @Test
    fun kejadianPertamaSaatTunnelDownLangsungDiprosesTanpaLatensi() {
        val gate = gate()

        assertTrue(
            "kejadian pertama setelah jeda tenang tidak boleh tertunda",
            gate.allow(nowMs = 0L, tunnelUp = false, respectDebounce = true)
        )
    }

    @Test
    fun debounceSaatTunnelUpTidakBerubah() {
        // DEBOUNCE_MS = 3000: kejadian pada 0/1000/2999 ditahan, 3000 lolos, 4000 ditahan.
        val recovery = hitungRecovery(
            gate(),
            tunnelUp = true,
            waktuMs = listOf(0L, 1_000L, 2_999L, 3_000L, 4_000L)
        )

        assertEquals("perilaku debounce tunnel UP lama harus tetap", 1, recovery)
    }

    @Test
    fun recoveryWatchdogMelewatiDebounce() {
        val gate = gate()

        assertTrue(gate.allow(nowMs = 0L, tunnelUp = false, respectDebounce = false))
        assertTrue(gate.allow(nowMs = 1L, tunnelUp = false, respectDebounce = false))
        assertTrue(gate.allow(nowMs = 2L, tunnelUp = true, respectDebounce = false))
    }
}
