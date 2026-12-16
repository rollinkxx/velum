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
}
