package com.rollinkxx.velum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateChecksumTest {
    private val hash = "a".repeat(64)

    @Test
    fun parsesTwoSpaceFormatAndStarPrefix() {
        assertEquals(hash, UpdateChecksum.parse("$hash  Velum.apk", "Velum.apk"))
        assertEquals(hash, UpdateChecksum.parse("$hash *Velum.apk", "Velum.apk"))
        assertEquals(hash, UpdateChecksum.parse("other  x\n$hash  Velum.apk", "Velum.apk"))
    }

    @Test
    fun rejectsWrongNameMalformedHashAndEmptyInput() {
        assertNull(UpdateChecksum.parse("$hash  Other.apk", "Velum.apk"))
        assertNull(UpdateChecksum.parse("not-a-hash  Velum.apk", "Velum.apk"))
        assertNull(UpdateChecksum.parse("", "Velum.apk"))
    }

    @Test
    fun parsesCrLfAndDuplicateEntriesDeterministically() {
        val crlf = "$hash  Velum.apk\r\n"
        assertEquals(hash, UpdateChecksum.parse(crlf, "Velum.apk"))

        val duplicate = "b".repeat(64) + "  Velum.apk\n" + hash + "  Velum.apk\n"
        assertEquals("b".repeat(64), UpdateChecksum.parse(duplicate, "Velum.apk"))
    }

    @Test
    fun computesKnownSha256AndMatches() {
        val file = File.createTempFile("velum-checksum", ".txt")
        try {
            file.writeText("abc")
            val actual = UpdateChecksum.sha256(file)
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                actual
            )
            assertTrue(UpdateChecksum.matches(actual, actual.uppercase()))
            assertFalse(UpdateChecksum.matches(actual, "b".repeat(64)))
        } finally {
            file.delete()
        }
    }
}
