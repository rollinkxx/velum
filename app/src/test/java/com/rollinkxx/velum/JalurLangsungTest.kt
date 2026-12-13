package com.rollinkxx.velum

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Penjaga statis: jalur jaringan langsung hanya boleh ada di berkas yang terdaftar.
 * Menutup lapisan "WebRTC/lokal" pada `docs/uji-leak.md` yang tidak bisa diuji emulator.
 */
class JalurLangsungTest {
    private val akar = File("src/main/java/com/rollinkxx/velum")

    private val diizinkan = mapOf(
        "UpdateDownloader.kt" to "unduh APK dari GitHub lewat HTTPS",
        "VelumApi.kt" to "registrasi WARP harus di luar tunnel",
        "EndpointProbe.kt" to "probe konektivitas sebelum tunnel aktif"
    )

    private val pola = listOf(
        Regex("""java\.net\.Socket"""),
        Regex("""DatagramSocket"""),
        Regex("""HttpURLConnection"""),
        Regex("""\bURL\("""),
        Regex("""WebView"""),
        Regex("""setJavaScriptEnabled""")
    )

    @Test
    fun hanyaBerkasYangDiizinkanMembukaJalurLangsung() {
        assertTrue("direktori sumber tidak ditemukan: ${akar.absolutePath}", akar.isDirectory)

        val pelanggaran = mutableListOf<String>()
        akar.listFiles { berkas -> berkas.extension == "kt" }?.forEach { berkas ->
            if (berkas.name in diizinkan) return@forEach
            val isi = berkas.readText()
            pola.forEach { pola ->
                pola.find(isi)?.let { cocok ->
                    pelanggaran += "${berkas.name}: ${cocok.value}"
                }
            }
        }

        assertTrue(
            "jalur jaringan langsung baru tanpa izin: $pelanggaran. " +
                "Tambahkan ke daftar izin JalurLangsungTest beserta alasannya, " +
                "atau salurkan lewat tunnel.",
            pelanggaran.isEmpty()
        )
    }

    @Test
    fun tidakAdaWebViewDiSeluruhSumber() {
        val ditemukan = akar.walkTopDown()
            .filter { it.extension == "kt" }
            .filter { it.readText().contains("WebView") }
            .map { it.name }
            .toList()

        assertTrue("WebView ditemukan: $ditemukan", ditemukan.isEmpty())
    }
}
