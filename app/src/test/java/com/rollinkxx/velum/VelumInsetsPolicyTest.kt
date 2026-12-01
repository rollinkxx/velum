package com.rollinkxx.velum

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class VelumInsetsPolicyTest {
    private val initial = intArrayOf(20, 4, 20, 8)

    @Test
    fun insetDitambahkanKePaddingDesain() {
        assertArrayEquals(
            intArrayOf(20, 28, 20, 56),
            VelumInsetsPolicy.padded(initial, left = 0, top = 24, right = 0, bottom = 48)
        )
    }

    @Test
    fun insetNolMempertahankanPaddingDesain() {
        assertArrayEquals(
            initial,
            VelumInsetsPolicy.padded(initial, left = 0, top = 0, right = 0, bottom = 0)
        )
    }

    @Test
    fun perhitunganBerulangDariPaddingAwalTidakMenumpuk() {
        val bars = intArrayOf(0, 24, 0, 48)
        val first = VelumInsetsPolicy.padded(initial, bars[0], bars[1], bars[2], bars[3])
        val second = VelumInsetsPolicy.padded(initial, bars[0], bars[1], bars[2], bars[3])
        assertArrayEquals(first, second)
    }
}
