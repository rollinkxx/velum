package com.rollinkxx.velum

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Padding bilah sistem untuk tampilan edge-to-edge.
 *
 * Sejak `targetSdk` 36 (Android 16), aplikasi **wajib** menggambar sampai ke tepi
 * layar: isi jendela berada di bawah bilah status dan bilah navigasi. Tanpa
 * penyesuaian, judul dapat tertutup bilah status dan tombol "Simpan" tertutup
 * bilah navigasi gestur.
 *
 * Pada perangkat lama (atau jendela yang tidak edge-to-edge) sistem sudah
 * menyisihkan ruang itu dan insets yang diterima bernilai nol, sehingga padding
 * yang dipasang di sini tidak menggandakan jarak. Karena itu cara ini aman untuk
 * rentang minSdk 24 hingga versi terbaru — tanpa perlu memeriksa versi Android.
 */
object VelumInsets {

    /** Terapkan insets bilah sistem sebagai padding pada akar layout layar. */
    fun applySystemBars(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            // Padding XML adalah bagian desain; inset sistem harus DITAMBAHKAN, bukan
            // menggantikannya. Simpan padding awal agar callback berulang tidak menumpuk.
            val tag = view.tag
            val initial = if (tag is IntArray) {
                tag
            } else {
                intArrayOf(
                    view.paddingLeft,
                    view.paddingTop,
                    view.paddingRight,
                    view.paddingBottom
                ).also { view.tag = it }
            }
            // systemBars() TIDAK mencakup displayCutout: di lanskap/perangkat berponi
            // konten bisa masuk area cutout bila hanya systemBars yang dipakai.
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val p = VelumInsetsPolicy.padded(initial, bars.left, bars.top, bars.right, bars.bottom)
            view.setPadding(p[0], p[1], p[2], p[3])
            insets
        }
        // Minta insets dikirim ulang: saat onCreate, jendela belum tentu terpasang.
        ViewCompat.requestApplyInsets(root)
    }
}
