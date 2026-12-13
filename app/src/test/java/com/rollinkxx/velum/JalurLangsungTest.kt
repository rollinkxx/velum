package com.rollinkxx.velum

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Penjaga statis: jalur jaringan langsung hanya boleh ada di berkas yang terdaftar.
 * Menutup lapisan "WebRTC/lokal" pada `docs/uji-leak.md` yang tidak bisa diuji emulator.
 *
 * Baris `import` dan komentar diabaikan agar konstanta seperti
 * `HttpURLConnection.HTTP_OK` dan kelas seperti `SocketTimeoutException`
 * tidak dianggap sebagai jalur jaringan.
 */
class JalurLangsungTest {
    private val akar = File("src/main")

    private val diizinkan = mapOf(
        "UpdateDownloader.kt" to "unduh APK dari GitHub lewat HTTPS",
        "VelumApi.kt" to "registrasi WARP harus di luar tunnel",
        "EndpointProbe.kt" to "probe konektivitas sebelum tunnel aktif",
        "UpdateUrlPolicy.kt" to "validasi URL dan kebijakan redirect untuk unduhan pembaruan"
    )

    private val pola = listOf(
        Regex("""java\.net\.Socket\b(?!Timeout|Impl)"""),
        Regex("""\bDatagramSocket\b"""),
        Regex("""\bSocketChannel\b"""),
        Regex("""Https?URLConnection(?!\.HTTP_)"""),
        Regex("""\bHttpClient\b"""),
        Regex("""\bURL\s*\("""),
        Regex("""\bokhttp3\."""),
        Regex("""\bWebView\b"""),
        Regex("""setJavaScriptEnabled"""),
        Regex("""RTCPeerConnection""")
    )

    @Test
    fun hanyaBerkasYangDiizinkanMembukaJalurLangsung() {
        assertTrue("direktori sumber tidak ditemukan: ${akar.absolutePath}", akar.isDirectory)

        val pelanggaran = mutableListOf<String>()
        akar.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .forEach { berkas ->
                if (berkas.name in diizinkan) return@forEach
                val kode = barisKode(berkas.readText())
                pola.forEach { pola ->
                    pola.find(kode)?.let { cocok ->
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
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { Regex("""\bWebView\b""").containsMatchIn(barisKode(it.readText())) }
            .map { it.name }
            .toList()

        assertTrue("WebView ditemukan: $ditemukan", ditemukan.isEmpty())
    }

    private fun barisKode(isi: String): String = isi.lineSequence()
        .map { it.trim() }
        .filterNot { baris ->
            baris.startsWith("import ") ||
                baris.startsWith("//") ||
                baris.startsWith("*") ||
                baris.startsWith("/*")
        }
        .joinToString("\n")
}
