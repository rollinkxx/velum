package com.rollinkxx.velum

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Menjaga agar AAR WireGuard yang benar-benar dipakai build identik dengan artefak
 * yang checksum-nya dicatat di `third_party/`. Tanpa ini, mengganti berkas AAR di
 * `app/libs/` tidak terdeteksi oleh unit test, review, maupun lint.
 */
class VelumAarProvenanceTest {
    private val aarName = "tunnel-1.0.20260102-velum1.aar"

    private fun root(): File =
        listOf(File("."), File("..")).firstOrNull {
            File(it, "third_party/wireguard-tunnel/SHA256SUMS").isFile
        } ?: error("akar repo tidak ditemukan dari ${File(".").absolutePath}")

    @Test
    fun aarVendoredCocokDenganChecksumThirdParty() {
        val root = root()
        val aar = File(root, "app/libs/$aarName")
        assertTrue("AAR tidak ditemukan: $aar", aar.isFile)

        val expected = File(root, "third_party/wireguard-tunnel/SHA256SUMS")
            .readLines()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 2 && it.last().endsWith(aarName) }
            ?.first()
            ?: error("$aarName tidak tercatat di SHA256SUMS")

        val actual = MessageDigest.getInstance("SHA-256")
            .digest(aar.readBytes())
            .joinToString("") { "%02x".format(it) }
        assertEquals("checksum AAR berubah tanpa memperbarui third_party/SHA256SUMS", expected.lowercase(), actual)
    }
}
