package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateApkVerifierTest {
    private val signer = setOf("aa".repeat(32))
    private val otherSigner = setOf("bb".repeat(32))

    private fun identity(
        packageName: String = "com.rollinkxx.velum",
        versionCode: Long = 22L,
        signers: Set<String> = signer
    ) = ApkIdentity(packageName, versionCode, signers)

    @Test
    fun acceptsNewerPackageWithMatchingSigner() {
        assertEquals(
            UpdateApkVerification.Valid,
            UpdateApkVerifier.verify(identity(), "com.rollinkxx.velum", 21L, signer)
        )
    }

    @Test
    fun rejectsUnreadableOrWrongPackage() {
        assertEquals(
            UpdateApkVerification.Unreadable,
            UpdateApkVerifier.verify(null, "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.Unreadable,
            UpdateApkVerifier.verify(identity(packageName = ""), "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.WrongPackage,
            UpdateApkVerifier.verify(identity(packageName = "com.evil"), "com.rollinkxx.velum", 21L, signer)
        )
    }

    @Test
    fun rejectsSameOrOlderVersion() {
        assertEquals(
            UpdateApkVerification.NotNewer,
            UpdateApkVerifier.verify(identity(versionCode = 21L), "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.NotNewer,
            UpdateApkVerifier.verify(identity(versionCode = 20L), "com.rollinkxx.velum", 21L, signer)
        )
    }

    @Test
    fun rejectsSignerMismatchAndEmptySigner() {
        assertEquals(
            UpdateApkVerification.SignerMismatch,
            UpdateApkVerifier.verify(identity(signers = otherSigner), "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.SignerMismatch,
            UpdateApkVerifier.verify(identity(signers = emptySet()), "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.SignerMismatch,
            UpdateApkVerifier.verify(identity(), "com.rollinkxx.velum", 21L, emptySet())
        )
    }

    @Test
    fun requiresExactSignerSet() {
        val two = setOf("aa".repeat(32), "cc".repeat(32))
        assertEquals(
            UpdateApkVerification.SignerMismatch,
            UpdateApkVerifier.verify(identity(signers = two), "com.rollinkxx.velum", 21L, signer)
        )
        assertEquals(
            UpdateApkVerification.Valid,
            UpdateApkVerifier.verify(identity(signers = two), "com.rollinkxx.velum", 21L, two)
        )
    }
}
