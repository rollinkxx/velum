package com.rollinkxx.velum

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** Parser dan verifier `SHA256SUMS.txt` dengan format `hash  nama-berkas`. */
object UpdateChecksum {
    private val HASH = Regex("^[0-9a-fA-F]{64}$")

    fun parse(text: String, fileName: String): String? {
        val wanted = fileName.trim()
        if (wanted.isEmpty()) return null
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"), limit = 2)
                if (parts.size != 2) return@mapNotNull null
                val hash = parts[0]
                val name = parts[1].trim().removePrefix("*")
                if (name == wanted && HASH.matches(hash)) hash.lowercase() else null
            }
            .firstOrNull()
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(actual: String, expected: String): Boolean = MessageDigest.isEqual(
        actual.lowercase().toByteArray(Charsets.US_ASCII),
        expected.lowercase().toByteArray(Charsets.US_ASCII)
    )
}
