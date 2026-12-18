package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficAxisScaleTest {

    @Test
    fun scaleUsesThreeNiceStepsAbovePeak() {
        val scale = trafficAxisScale(2_400_000)

        assertEquals(1_000_000, scale.step)
        assertEquals(3_000_000, scale.max)
        assertEquals("1 Mbps", trafficAxisLabel(scale.step))
        assertEquals("3 Mbps", trafficAxisLabel(scale.max))
    }

    @Test
    fun scaleSwitchesUnitForKilobits() {
        val scale = trafficAxisScale(37_800)

        assertEquals(20_000, scale.step)
        assertEquals(60_000, scale.max)
        assertTrue(trafficAxisLabel(scale.step).endsWith(" Kbps"))
    }

    @Test
    fun zeroPeakStillProducesAUsableScale() {
        val scale = trafficAxisScale(0)

        assertTrue(scale.step > 0)
        assertTrue(scale.max >= scale.step)
        assertEquals("0", trafficAxisLabel(0))
    }
}
