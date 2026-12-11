package com.rollinkxx.velum

import java.io.IOException

/**
 * Penyimpanan lokal (SharedPreferences) gagal menulis atau membaca kembali data.
 *
 * Turunan [IOException] agar pemanggil yang sudah menangani kegagalan I/O tetap
 * berjalan, tetapi [VelumError.kindOf] mengenalinya lebih dulu sebagai
 * [VelumError.Kind.STORAGE]. Tanpa tipe khusus, kegagalan disk ini dilaporkan
 * sebagai "Kesalahan jaringan" dan menyuruh pengguna memeriksa Wi-Fi.
 */
class StorageException(message: String, cause: Throwable? = null) : IOException(message, cause)
