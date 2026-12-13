package com.rollinkxx.velum

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.IOException

/**
 * Migrasi sekali jalan dari prefs polos era lama (`warp`) ke penyimpanan terenkripsi.
 *
 * Aturan yang dijaga: tujuan ditulis dan di-commit lebih dulu, sumber hanya dihapus
 * untuk key yang benar-benar dipindah, dan kegagalan dilempar agar dicoba lagi pada
 * startup berikutnya — bukan ditelan.
 */
internal object PrefsMigration {

    private const val TAG = Prefs.TAG
    private const val LEGACY_FILE = Prefs.LEGACY_FILE

    @SuppressLint("ApplySharedPref")
    fun run(ctx: Context, dst: SharedPreferences) {
        if (!legacyFileExists(ctx)) return
        val legacy = ctx.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE)
        val rencana = VelumMigration.plan(legacy.all)
        if (rencana.isEmpty()) return
        try {
            val ed = dst.edit()
            for ((k, v) in rencana) {
                when (v) {
                    is String -> ed.putString(k, v)
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v)
                    is Float -> ed.putFloat(k, v)
                    is Set<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        ed.putStringSet(k, v as Set<String>)
                    }
                }
            }
            if (!ed.commit()) throw IOException("tujuan migrasi tidak dapat disimpan")

            val sourceEdit = legacy.edit()
            rencana.keys.forEach(sourceEdit::remove)
            if (!sourceEdit.commit()) throw IOException("source migrasi tidak dapat dibersihkan")
            if (rencana.keys.any { legacy.contains(it) }) {
                throw IOException("source migrasi masih memuat key yang dipindah")
            }
            VelumLog.i(TAG, "migrasi prefs lama selesai (${rencana.size} key)")
        } catch (e: Exception) {
            throw IOException("migrasi prefs lama belum selesai", e)
        }
    }

    private fun legacyFileExists(ctx: Context): Boolean = try {
        File(File(ctx.applicationInfo.dataDir, "shared_prefs"), "$LEGACY_FILE.xml").exists()
    } catch (e: Exception) {
        VelumLog.d(TAG, "berkas prefs lama tidak terbaca", e)
        false
    }
}
