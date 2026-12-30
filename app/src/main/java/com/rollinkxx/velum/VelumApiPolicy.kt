package com.rollinkxx.velum

/**
 * Kebijakan waktu tunggu dan ulangan API (AUD-STAB-002).
 *
 * Batas 15 dtk yang seragam menganggap semua jaringan sama. Pada tautan dengan RTT
 * beberapa detik, handshake TLS saja bisa melewati batas itu, sehingga registrasi
 * gagal total meski jaringan masih bisa dipakai. Setiap percobaan berikutnya memakai
 * batas yang lebih longgar, dan hanya kegagalan jaringan yang diulang — penolakan
 * server tidak akan berubah karena diulang.
 */
object VelumApiPolicy {
    private val TIMEOUTS_MS = intArrayOf(15_000, 30_000, 45_000)
    private const val BASE_BACKOFF_MS = 1_500L
    private const val MAX_BACKOFF_SHIFT = 3

    val maxAttempts: Int get() = TIMEOUTS_MS.size

    fun timeoutMs(attempt: Int): Int = TIMEOUTS_MS[attempt.coerceIn(0, TIMEOUTS_MS.lastIndex)]

    fun backoffMs(attempt: Int): Long = BASE_BACKOFF_MS shl attempt.coerceIn(0, MAX_BACKOFF_SHIFT)

    fun shouldRetry(kind: VelumError.Kind): Boolean = kind == VelumError.Kind.NETWORK

    fun shouldRetry(attempt: Int, kind: VelumError.Kind): Boolean =
        attempt + 1 < maxAttempts && shouldRetry(kind)
}
