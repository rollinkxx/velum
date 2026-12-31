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
    val peakTxBytesPerSecond: Long = 0L
)

internal class VelumTrafficAccumulator {
    private var active = false
    // Baseline total: diperbarui setiap sampel agar byte tidak pernah hilang.
    private var lastRx = -1L
    private var lastTx = -1L
    // Baseline laju: hanya diperbarui sampel yang layak untuk laju, sehingga byte
    // sampel pendek/tersupresi ikut terhitung pada laju sampel berikutnya.
    private var lastRateRx = -1L
    private var lastRateTx = -1L
    private var lastRateAtMs = 0L
    private var totalRx = 0L
    private var totalTx = 0L
    private var peakRx = 0L
    private var peakTx = 0L

    fun begin(rxBytes: Long, txBytes: Long, nowMs: Long) {
        active = true
        totalRx = 0L
        totalTx = 0L
        peakRx = 0L
        peakTx = 0L
        lastRx = rxBytes.takeIf { it >= 0L } ?: -1L
        lastTx = txBytes.takeIf { it >= 0L } ?: -1L
        lastRateRx = lastRx
        lastRateTx = lastTx
        lastRateAtMs = nowMs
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
            lastRateRx = rxBytes
            lastRateTx = txBytes
            lastRateAtMs = nowMs
            return snapshot()
        }

        // Penghitung dapat kembali ke nol bila interface dibuat ulang. Delta negatif
        // tidak boleh mengurangi total sesi atau menghasilkan kecepatan negatif.
        val rxDelta = if (rxBytes >= lastRx) rxBytes - lastRx else 0L
        val txDelta = if (txBytes >= lastTx) txBytes - lastTx else 0L
        totalRx = saturatingAdd(totalRx, rxDelta)
        totalTx = saturatingAdd(totalTx, txDelta)
        lastRx = rxBytes
        lastTx = txBytes

        // Jendela di bawah ambang (mis. sampel susulan 1 ms) atau yang ditandai
        // pemanggil tidak layak dipercaya: byte tetap masuk total, tetapi tidak
        // menghasilkan laju maupun Puncak.
        val rateWindowMs = nowMs - lastRateAtMs
        if (suppressRate || rateWindowMs < MIN_RATE_WINDOW_MS) {
            return VelumTrafficReading(totalRx, totalTx, 0L, 0L, peakRx, peakTx)
        }

        val rateRxDelta = if (rxBytes >= lastRateRx) rxBytes - lastRateRx else 0L
        val rateTxDelta = if (txBytes >= lastRateTx) txBytes - lastRateTx else 0L
        val rxRate = bytesPerSecond(rateRxDelta, rateWindowMs)
        val txRate = bytesPerSecond(rateTxDelta, rateWindowMs)
        peakRx = maxOf(peakRx, rxRate)
        peakTx = maxOf(peakTx, txRate)
        lastRateRx = rxBytes
        lastRateTx = txBytes
        lastRateAtMs = nowMs
        return VelumTrafficReading(
            totalRx,
            totalTx,
            rxRate,
            txRate,
            peakRx,
            peakTx
        )
    }

    fun snapshot(): VelumTrafficReading = VelumTrafficReading(
        totalRx,
        totalTx,
        0L,
        0L,
        peakRx,
        peakTx
    )

    fun end() {
        active = false
    }

    private fun bytesPerSecond(bytes: Long, elapsedMs: Long): Long =
        (bytes.toDouble() * 1_000.0 / elapsedMs.toDouble())
            .coerceAtMost(Long.MAX_VALUE.toDouble())
            .toLong()

    private fun saturatingAdd(left: Long, right: Long): Long =
        if (Long.MAX_VALUE - left < right) Long.MAX_VALUE else left + right

    companion object {
        /** Jendela minimum agar laju/Puncak tidak dihitung dari selisih waktu yang terlalu rapat. */
        internal const val MIN_RATE_WINDOW_MS = 250L
    }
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
