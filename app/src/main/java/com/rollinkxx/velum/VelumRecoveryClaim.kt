package com.rollinkxx.velum

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pemilik tunggal claim recovery.
 *
 * Setiap perolehan mengembalikan token kepemilikan. Pelepasan hanya berlaku bila token
 * itu masih menjadi pemilik saat ini, sehingga operasi lama tidak dapat melepas claim
 * milik operasi yang lebih baru (temuan F-11).
 */
class VelumRecoveryClaim {
    private val claimed = AtomicBoolean(false)
    private val owner = AtomicLong(0L)

    /** Token pemilik (> 0), atau 0 bila claim sedang dipegang pihak lain. */
    fun tryClaim(): Long {
        if (!claimed.compareAndSet(false, true)) return 0L
        return owner.incrementAndGet()
    }

    /** Melepas claim hanya bila [token] masih menjadi pemilik; token basi diabaikan. */
    fun release(token: Long) {
        if (token != 0L && owner.get() == token) claimed.set(false)
    }

    /** Token pemilik saat ini, atau 0 bila tidak ada. Dipakai pembersihan yang tidak memiliki token. */
    fun currentToken(): Long = if (claimed.get()) owner.get() else 0L
}
