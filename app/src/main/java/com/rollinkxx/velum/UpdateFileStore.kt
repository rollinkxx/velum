package com.rollinkxx.velum

import java.io.File

/**
 * Satu tempat untuk berkas unduhan pembaruan: direktori, pembersihan, dan penghapusan.
 *
 * Dipisah dari Activity supaya aturan "di mana berkas disimpan" dan "kapan dibersihkan"
 * tidak tersebar di antara callback lifecycle.
 */
internal object UpdateFileStore {

    /** Direktori unduhan; dibuat bila belum ada. */
    fun dir(cacheDir: File): File = File(cacheDir, "updates").apply { mkdirs() }

    /** Menghapus seluruh berkas unduhan lama. Aman dipanggil berulang. */
    fun clear(cacheDir: File) {
        dir(cacheDir).listFiles()?.forEach { it.delete() }
    }

    /** Menghapus satu berkas unduhan; tidak melempar bila berkas sudah hilang. */
    fun delete(file: File) {
        file.delete()
    }
}
