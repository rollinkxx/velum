package com.rollinkxx.velum

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.security.MessageDigest

/**
 * Membaca identitas APK hasil unduhan dan membandingkannya dengan aplikasi terpasang.
 *
 * Dipisah dari Activity karena aturan keamanan ini tidak bergantung pada UI: paket harus
 * sama, versi harus lebih baru, dan sidik jari penandatangan harus identik. Kegagalan
 * membaca berkas dipetakan ke [UpdateApkVerification.Unreadable], bukan dilempar.
 */
internal object UpdateInstallVerifier {

    fun verify(context: Context, file: File): UpdateApkVerification {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 28) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
                ?: return UpdateApkVerification.Unreadable
            val installed = pm.getPackageInfo(context.packageName, flags)
            val archiveVersion = if (Build.VERSION.SDK_INT >= 28) {
                archive.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archive.versionCode.toLong()
            }
            UpdateApkVerifier.verify(
                archive = ApkIdentity(
                    packageName = archive.packageName.orEmpty(),
                    versionCode = archiveVersion,
                    signerSha256 = signerSha256(archive)
                ),
                expectedPackage = BuildConfig.APPLICATION_ID,
                currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
                installedSignerSha256 = signerSha256(installed)
            )
        } catch (e: Exception) {
            VelumLog.w("Velum", "verifikasi APK tidak terbaca", e)
            UpdateApkVerification.Unreadable
        }
    }

    fun canInstallPackages(pm: PackageManager): Boolean =
        Build.VERSION.SDK_INT < 26 || pm.canRequestPackageInstalls()

    @Suppress("DEPRECATION")
    private fun signerSha256(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures.orEmpty().mapNotNull { signature ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }.getOrNull()
        }.toSet()
    }
}
