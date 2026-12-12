package com.rollinkxx.velum

/** Fase tombol utama; CONNECTING masih boleh dibatalkan, DISCONNECTING tidak. */
enum class ConnectionUiState { IDLE, CONNECTING, DISCONNECTING }

/**
 * State kecil yang dipakai [VelumController] untuk membedakan "sedang menyambung"
 * dari "sedang memutus". Dipisah agar transisi batal dapat diuji JVM tanpa Android.
 */
internal class ConnectionUiStateMachine {
    @Volatile
    var state: ConnectionUiState = ConnectionUiState.IDLE
        private set

    val busy: Boolean get() = state != ConnectionUiState.IDLE

    fun beginConnecting() {
        state = ConnectionUiState.CONNECTING
    }

    fun beginDisconnecting() {
        state = ConnectionUiState.DISCONNECTING
    }

    fun finish() {
        state = ConnectionUiState.IDLE
    }

    /**
     * Bila sedang CONNECTING, panggil [cancelOperation] lalu masuk DISCONNECTING.
     * Mengembalikan false saat fase lain supaya tombol tidak bisa membatalkan
     * disconnect yang sudah berjalan.
     */
    fun cancelConnect(cancelOperation: () -> Unit): Boolean {
        if (state != ConnectionUiState.CONNECTING) return false
        // Set fase dulu: Operation.cancel() memanggil completion secara sinkron,
        // dan completion itu tidak boleh menyalakan kembali tombol.
        state = ConnectionUiState.DISCONNECTING
        cancelOperation()
        return true
    }
}
