package com.rollinkxx.velum

/**
 * Akumulator trafik satu sesi tunnel. Nilai dihitung dari delta penghitung interface,
 * bukan total trafik perangkat atau perkiraan berdasarkan trafik aplikasi.
 */
internal data class VelumTrafficReading(
    val rxTotalBytes: Long,
    val txTotalBytes: Long,
    val rxBytesPerSecond: Long,
    val txBytesPerSecond: Long
)

internal class VelumTrafficAccumulator {
    private var active = false
    private var lastRx = -1L
    private var lastTx = -1L
    private var lastAtMs = 0L
    private var totalRx = 0L
    private var totalTx = 0L

    fun begin(rxBytes: Long, txBytes: Long, nowMs: Long) {
        active = true
        totalRx = 0L
        totalTx = 0L
        lastRx = rxBytes.takeIf { it >= 0L } ?: -1L
        lastTx = txBytes.takeIf { it >= 0L } ?: -1L
        lastAtMs = nowMs
    }

    /** Pindahkan titik awal saat interface berubah tanpa menghapus total sesi. */
    fun rebase(rxBytes: Long, txBytes: Long, nowMs: Long) {
        if (!active) return
        lastRx = rxBytes.takeIf { it >= 0L } ?: -1L
        lastTx = txBytes.takeIf { it >= 0L } ?: -1L
        lastAtMs = nowMs
    }

    fun sample(
        rxBytes: Long,
        txBytes: Long,
        nowMs: Long,
        suppressRate: Boolean = false
    ): VelumTrafficReading? {
        if (!active || rxBytes < 0L || txBytes < 0L) return null
        if (lastRx < 0L || lastTx < 0L) {
            lastRx = rxBytes
            lastTx = txBytes
            lastAtMs = nowMs
            return snapshot()
        }

        val elapsed = (nowMs - lastAtMs).coerceAtLeast(1L)
        // Penghitung dapat kembali ke nol bila interface dibuat ulang. Delta negatif
        // tidak boleh mengurangi total sesi atau menghasilkan kecepatan negatif.
        val rxDelta = if (rxBytes >= lastRx) rxBytes - lastRx else 0L
        val txDelta = if (txBytes >= lastTx) txBytes - lastTx else 0L
        totalRx = saturatingAdd(totalRx, rxDelta)
        totalTx = saturatingAdd(totalTx, txDelta)
        lastRx = rxBytes
        lastTx = txBytes
        lastAtMs = nowMs

        return VelumTrafficReading(
            totalRx,
            totalTx,
            if (suppressRate) 0L else bytesPerSecond(rxDelta, elapsed),
            if (suppressRate) 0L else bytesPerSecond(txDelta, elapsed)
        )
    }

    fun snapshot(): VelumTrafficReading = VelumTrafficReading(totalRx, totalTx, 0L, 0L)

    fun end() {
        active = false
    }

    private fun bytesPerSecond(bytes: Long, elapsedMs: Long): Long =
        (bytes.toDouble() * 1_000.0 / elapsedMs.toDouble())
            .coerceAtMost(Long.MAX_VALUE.toDouble())
            .toLong()

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right
}

/** State sesi berada di level proses agar rotasi/recreation Activity tidak menghapus total. */
internal data class VelumTrafficSessionSnapshot(
    val active: Boolean,
    val available: Boolean,
    val reading: VelumTrafficReading
)

internal object VelumTrafficSession {
    private val accumulator = VelumTrafficAccumulator()
    private var active = false
    private var available = false
    private var reading = accumulator.snapshot()

    @Synchronized
    fun begin(rxBytes: Long, txBytes: Long, nowMs: Long) {
        if (active) return
        active = true
        available = rxBytes >= 0L && txBytes >= 0L
        accumulator.begin(rxBytes, txBytes, nowMs)
        reading = accumulator.snapshot()
    }

    @Synchronized
    fun update(rxBytes: Long, txBytes: Long, nowMs: Long, suppressRate: Boolean = false) {
        if (!active) return
        val next = accumulator.sample(
            rxBytes,
            txBytes,
            nowMs,
            suppressRate = suppressRate || !available
        )
        if (next != null) {
            reading = next
            available = true
        } else {
            available = false
        }
    }

    @Synchronized
    fun unavailable() {
        if (active) available = false
    }

    @Synchronized
    fun end() {
        if (!active) return
        active = false
        accumulator.end()
        reading = accumulator.snapshot()
    }

    @Synchronized
    fun snapshot(): VelumTrafficSessionSnapshot =
        VelumTrafficSessionSnapshot(active, available, reading)
}
