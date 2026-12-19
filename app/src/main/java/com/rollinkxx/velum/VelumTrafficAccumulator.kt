package com.rollinkxx.velum

/**
 * Akumulator trafik satu sesi tunnel. Nilai dihitung dari delta statistik byte peer
 * WireGuard, bukan total trafik perangkat atau perkiraan berdasarkan trafik aplikasi.
 */
internal data class VelumTrafficReading(
    val rxTotalBytes: Long,
    val txTotalBytes: Long,
    val rxBytesPerSecond: Long,
    val txBytesPerSecond: Long,
    val peakRxBytesPerSecond: Long = 0L,
    val peakTxBytesPerSecond: Long = 0L,
    val averageRxBytesPerSecond: Long = 0L,
    val averageTxBytesPerSecond: Long = 0L
)

internal class VelumTrafficAccumulator {
    private var active = false
    private var lastRx = -1L
    private var lastTx = -1L
    private var lastAtMs = 0L
    private var totalRx = 0L
    private var totalTx = 0L
    private var peakRx = 0L
    private var peakTx = 0L
    private var activeRxMs = 0L
    private var activeTxMs = 0L

    fun begin(rxBytes: Long, txBytes: Long, nowMs: Long) {
        active = true
        totalRx = 0L
        totalTx = 0L
        peakRx = 0L
        peakTx = 0L
        activeRxMs = 0L
        activeTxMs = 0L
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

        // suppressRate hanya menahan spike pada rate sesaat. Statistik tetap memakai
        // delta/elapsed agar byte suppressed juga punya durasi aktif yang sepadan.
        val statsRxRate = bytesPerSecond(rxDelta, elapsed)
        val statsTxRate = bytesPerSecond(txDelta, elapsed)
        val rxRate = if (suppressRate) 0L else statsRxRate
        val txRate = if (suppressRate) 0L else statsTxRate
        peakRx = maxOf(peakRx, statsRxRate)
        peakTx = maxOf(peakTx, statsTxRate)
        if (rxDelta > 0L) activeRxMs = saturatingAdd(activeRxMs, elapsed)
        if (txDelta > 0L) activeTxMs = saturatingAdd(activeTxMs, elapsed)
        return VelumTrafficReading(
            totalRx,
            totalTx,
            rxRate,
            txRate,
            peakRx,
            peakTx,
            activeAverage(totalRx, activeRxMs),
            activeAverage(totalTx, activeTxMs)
        )
    }

    fun snapshot(): VelumTrafficReading = VelumTrafficReading(
        totalRx,
        totalTx,
        0L,
        0L,
        peakRx,
        peakTx,
        activeAverage(totalRx, activeRxMs),
        activeAverage(totalTx, activeTxMs)
    )

    fun end() {
        active = false
    }

    private fun bytesPerSecond(bytes: Long, elapsedMs: Long): Long =
        (bytes.toDouble() * 1_000.0 / elapsedMs.toDouble())
            .coerceAtMost(Long.MAX_VALUE.toDouble())
            .toLong()

    private fun activeAverage(bytes: Long, activeMs: Long): Long =
        if (activeMs > 0L) bytesPerSecond(bytes, activeMs) else 0L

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

    /** Tutup sesi hanya bila permintaan shutdown tunnel berhasil. */
    @Synchronized
    fun finishDisconnect(success: Boolean) {
        if (success) end()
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
