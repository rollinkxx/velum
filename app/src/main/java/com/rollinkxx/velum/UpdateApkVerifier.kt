package com.rollinkxx.velum

/** Metadata minimum yang dibaca dari APK pembaruan sebelum installer dibuka. */
internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val signerSha256: Set<String>
)

internal sealed class UpdateApkVerification {
    object Valid : UpdateApkVerification()
    object Unreadable : UpdateApkVerification()
    object WrongPackage : UpdateApkVerification()
    object NotNewer : UpdateApkVerification()
    object SignerMismatch : UpdateApkVerification()
}

/**
 * Verifikasi murni sebelum `ACTION_VIEW`.
 *
 * Checksum dari release yang sama hanya membuktikan integritas transfer; fungsi ini
 * mengikat APK ke package, versi, dan signer aplikasi yang sudah terpasang.
 */
internal object UpdateApkVerifier {
    fun verify(
        archive: ApkIdentity?,
        expectedPackage: String,
        currentVersionCode: Long,
        installedSignerSha256: Set<String>
    ): UpdateApkVerification {
        if (archive == null || archive.packageName.isBlank()) return UpdateApkVerification.Unreadable
        if (archive.packageName != expectedPackage) return UpdateApkVerification.WrongPackage
        if (archive.versionCode <= currentVersionCode) return UpdateApkVerification.NotNewer
        if (archive.signerSha256.isEmpty() || installedSignerSha256.isEmpty()) {
            return UpdateApkVerification.SignerMismatch
        }
        if (archive.signerSha256 != installedSignerSha256) return UpdateApkVerification.SignerMismatch
        return UpdateApkVerification.Valid
    }
}
