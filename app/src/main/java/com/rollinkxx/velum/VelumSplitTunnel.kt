package com.rollinkxx.velum

/**
 * Split tunneling menyimpan paket yang dipilih pengguna. Daftar itu bisa bertahan
 * melewati pencopotan aplikasi; `VpnService.Builder.addDisallowedApplication` melempar
 * `NameNotFoundException` untuk paket yang tidak terpasang, sehingga tunnel gagal
 * dibangun. Filter ini menjaga hanya paket yang masih ada yang diteruskan ke backend.
 */
internal object VelumSplitTunnel {
    fun retained(packages: Set<String>, installed: (String) -> Boolean): Set<String> =
        packages.filterTo(LinkedHashSet()) { installed(it) }

    /**
     * Pengecualian yang benar-benar diterapkan ke tunnel.
     *
     * Saat flag OFF hasilnya selalu kosong: daftar tersimpan tidak boleh membuat
     * aplikasi melewati tunnel hanya karena data lama ikut termigrasi.
     */
    fun effective(
        enabled: Boolean,
        stored: Set<String>,
        installed: (String) -> Boolean
    ): Set<String> = if (!enabled) emptySet() else retained(stored, installed)

    /**
     * Daftar lama yang dikarantina: tersimpan tetapi pengguna belum pernah membuat
     * pilihan split tunnel eksplisit di UI baru. Dikembalikan untuk ditampilkan
     * sebagai catatan, bukan untuk diterapkan.
     */
    fun quarantined(hasChoice: Boolean, stored: Set<String>): Set<String> =
        if (!hasChoice) stored else emptySet()

    /**
     * Menggabungkan pilihan baru dengan paket tersimpan yang tidak terlihat oleh
     * PackageManager. Hanya paket yang tampil di daftar yang boleh diubah; pilihan
     * lama untuk paket tersembunyi tidak boleh hilang diam-diam.
     */
    fun mergeSelection(
        before: Set<String>,
        visible: Set<String>,
        checked: Set<String>
    ): Set<String> = (before - visible) + checked
}
