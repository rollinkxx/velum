package com.rollinkxx.velum

import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * Skala sumbu grafik yang menjaga data dalam byte/detik.
 *
 * Satu skala dipakai bersama oleh Download dan Upload. Ambang unit memakai 1024,
 * sama dengan VelumFormat.formatBytes(), dan pembulatan memilih jarak tick yang
 * mudah dibaca agar sumbu tidak sering menampilkan angka empat digit.
 */
internal data class TrafficRateScale private constructor(
    private val unitPower: Int,
    val step: Double,
    val maxBytesPerSecond: Double
) {
    val unit: String
        get() = UNITS[unitPower]

    fun labelAt(tick: Int): String {
        val value = step * tick.coerceIn(0, TICK_COUNT)
        val number = if (unitPower == 0 || value >= 10.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
        }.replace('.', ',')
        return "$number ${UNITS[unitPower]}/s"
    }

    companion object {
        private const val TICK_COUNT = 3
        private const val KIB = 1024.0
        private const val MIB = KIB * 1024.0
        private const val GIB = MIB * 1024.0
        private val UNITS = arrayOf("B", "KB", "MB", "GB")

        fun fromPeakBytesPerSecond(peak: Long): TrafficRateScale {
            val safePeak = peak.coerceAtLeast(1L).toDouble()
            var unitPower = when {
                safePeak >= GIB -> 3
                safePeak >= MIB -> 2
                safePeak >= KIB -> 1
                else -> 0
            }

            while (true) {
                val multiplier = 1024.0.pow(unitPower)
                val peakInUnit = safePeak / multiplier
                val rawStep = (peakInUnit / TICK_COUNT).coerceAtLeast(0.0001)
                val magnitude = 10.0.pow(floor(log10(rawStep)))
                val normalized = rawStep / magnitude
                val niceStep = when {
                    normalized <= 1.0 -> 1.0
                    normalized <= 2.0 -> 2.0
                    normalized <= 2.5 -> 2.5
                    normalized <= 5.0 -> 5.0
                    else -> 10.0
                } * magnitude

                val step = if (unitPower == 0) {
                    niceStep.coerceAtLeast(1.0)
                } else {
                    niceStep.coerceAtLeast(1.0 / 1024.0)
                }
                val axisMaximum = step * TICK_COUNT * multiplier

                // Naikkan unit bila pembulatan sumbu melewati batas 1024,
                // misalnya agar 800 B/s tidak menghasilkan sumbu sampai 1.500 B/s.
                if (axisMaximum >= multiplier * 1024.0 && unitPower < 3) {
                    unitPower++
                } else {
                    return TrafficRateScale(unitPower, step, axisMaximum)
                }
            }
        }
    }
}
