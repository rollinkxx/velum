# Velum WireGuard tunnel fork

Velum mem-vendor `com.wireguard.android:tunnel:1.0.20260102` sebagai AAR lokal karena kelas `GoBackend.VpnService` pada upstream yang dipakai memanggil `Context.startService()` tetapi tidak memanggil `startForeground()`. Dokumentasi resmi Android menyatakan VPN service pada Android 8+ harus dipromosikan ke foreground agar tidak dihentikan sistem ketika aplikasi berada di background.

Fork ini **tidak mengubah implementasi WireGuard native**. AAR hanya mengganti kelas Java `com.wireguard.android.backend.GoBackend` dan nested `GoBackend$VpnService` untuk:

1. membuat notification channel berprioritas rendah;
2. memanggil `startForeground()` pada `onCreate()` service;
3. menggunakan `FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED` pada Android 10+;
4. memasang `PendingIntent` immutable yang membuka `MainActivity` saat notifikasi ditekan, dengan `SINGLE_TOP|CLEAR_TOP` agar tidak membuat task atau Activity duplikat. Target class memakai nama Java stabil `com.rollinkxx.velum.MainActivity`, bukan hasil gabungan `getPackageName()`, karena varian debug/preview memiliki `applicationId` suffix;
5. memakai tipe foreground `systemExempted` hanya pada Android 14+; Android 10–13 memakai overload `startForeground()` dua argumen karena konstanta tipe tersebut belum tersedia pada SDK lama.

`systemExempted` dipilih karena dokumentasi Android menyebut aplikasi VPN yang dikonfigurasi melalui Settings sebagai use case yang memenuhi syarat. Manifest aplikasi juga mendeklarasikan `FOREGROUND_SERVICE` dan `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`. Guard API 34 menjaga source tetap dapat dikompilasi terhadap API 33 dan mencegah referensi simbol baru pada Android 13.

## Provenance

- Upstream: `https://github.com/WireGuard/wireguard-android`
- Upstream tag: `1.0.20260102` (signed tag object `3831cab2da844319291459308a6e535d36dde4b3`)
- Resolved upstream commit: `09b75c2bd37f749e2a8c85876394854113c74be7`
- Patch source: [`foreground-service.patch`](foreground-service.patch)
- Artifact: `app/libs/tunnel-1.0.20260102-velum1.aar`
- Checksum: [`SHA256SUMS`](SHA256SUMS)

Setiap pembaruan dependency wajib mengulang inspeksi bytecode/source `GoBackend`, memastikan `setContentIntent` menunjuk ke `MainActivity`, menerapkan patch secara eksplisit, membangun ulang AAR, memperbarui checksum, lalu menjalankan `testDebugUnitTest`, `lintDebug`, dan `assemblePreview`.

## Rebuild and integrity verification

Run `bash tools/rebuild_wireguard_aar.sh` from the repository root on a machine with
Git, JDK 17, Android SDK/NDK, CMake, and the toolchain required by the pinned
upstream project. The script checks out the immutable upstream commit above,
initializes its submodules, applies the checked-in patch, builds
`:tunnel:assembleRelease`, and compares the result byte-for-byte with the
vendored AAR. It never overwrites the vendored binary.

The checked-in SHA-256 is an integrity check for the artifact currently in the
repository; by itself it is **not** proof that the AAR was produced from the
published source. A rebuild that differs must be investigated (especially
NDK/CMake/SDK versions and ZIP metadata) before updating the binary or checksum.
The original build environment's exact NDK revision is not currently recorded,
so bit-for-bit reproducibility remains unverified until the script succeeds in
a documented, pinned environment.
