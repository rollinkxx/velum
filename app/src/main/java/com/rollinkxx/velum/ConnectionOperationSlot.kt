package com.rollinkxx.velum

import java.util.concurrent.atomic.AtomicReference

/**
 * Slot operasi connect dengan ownership check.
 *
 * Completion operasi lama tidak boleh menghapus operasi baru; karena itu clear
 * dilakukan dengan `compareAndSet` terhadap referensi operasi pemilik callback.
 */
internal class ConnectionOperationSlot<T : Any> {
    private val current = AtomicReference<T?>(null)

    fun set(operation: T) {
        current.set(operation)
    }

    fun get(): T? = current.get()

    fun take(): T? = current.getAndSet(null)

    fun complete(operation: T): Boolean = current.compareAndSet(operation, null)
}
