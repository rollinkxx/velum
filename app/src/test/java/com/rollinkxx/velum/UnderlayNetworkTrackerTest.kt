package com.rollinkxx.velum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnderlayNetworkTrackerTest {
    private val tracker = UnderlayNetworkTracker()

    @Test
    fun jaringanBawahPertamaMemicuPantulan() {
        assertTrue(tracker.onAvailable(validatedNow = true))
    }

    @Test
    fun kemunculanUlangTanpaPerubahanTidakMemicuPantulan() {
        tracker.onAvailable(validatedNow = true)
        assertFalse(tracker.onAvailable(validatedNow = true))
    }

    @Test
    fun perubahanValidasiMemicuPantulan() {
        tracker.onAvailable(validatedNow = true)
        assertFalse(tracker.onCapabilitiesChanged(validatedNow = true))
        assertTrue(tracker.onCapabilitiesChanged(validatedNow = false))
        assertTrue(tracker.onCapabilitiesChanged(validatedNow = true))
    }

    @Test
    fun hilangnyaJaringanDikenalMemicuSekali() {
        tracker.onAvailable(validatedNow = false)
        assertTrue(tracker.onLost())
        assertFalse(tracker.onLost())
    }

    @Test
    fun validasiSebelumJaringanDikenalTidakMemicuPantulan() {
        assertFalse(tracker.onCapabilitiesChanged(validatedNow = true))
    }

    @Test
    fun resetMelupakanKeadaanSebelumnya() {
        tracker.onAvailable(validatedNow = true)
        tracker.reset()
        assertTrue(tracker.onAvailable(validatedNow = true))
    }
}
