# Remediasi audit forensik — 15 Desember 2026

**Baseline:** `main` @ `e06f3091cfd03e2e1a0e7496b6ef5e7ffd075505`  
**Branch:** `fix/forensic-findings-2026-12-15`  
**Status:** `CI_PENDING`; tidak ada APK yang dirilis.

## Ringkasan per temuan

| ID | Hasil | Bukti / tindak lanjut |
|---|---|---|
| F-01 — waktu hidup `BootReceiver.goAsync()` | **NOT APPLICABLE pada runtime saat ini** | Pemeriksaan `app/src/main/AndroidManifest.xml` di baseline menunjukkan tidak ada deklarasi `BootReceiver` maupun intent filter BOOT_COMPLETED/MY_PACKAGE_REPLACED. Kelas tersebut tidak didaftarkan sebagai receiver sistem; karenanya skenario 117 detik bukan jalur runtime yang dapat dicapai dari manifest saat ini. Jangan mendaftarkan receiver tanpa memindahkan pekerjaan panjang ke JobScheduler/WorkManager terlebih dahulu. Jika receiver diaktifkan kelak, batas waktu broadcast harus ditangani sebelum aktivasi. |
| F-02 — cakupan DNS leak test | **DOKUMENTASI DIPERJELAS** | `docs/uji-prarilis.md` kini menyatakan eksplisit bahwa pcap hanya menguji DNS klasik UDP/53; TCP/53, DoT/853, DoH/443, dan resolver aplikasi khusus tetap NOT RUN. Tidak ada klaim luas bahwa seluruh bentuk DNS leak telah diuji. |
| F-03 — provenance AAR WireGuard | **PARTIAL / VERIFICATION PENDING** | `third_party/wireguard-tunnel/README.md` kini memuat upstream tag bertanda tangan, object tag, commit sumber tetap `09b75c2bd37f749e2a8c85876394854113c74be7`, dan batas checksum. Ditambahkan `tools/rebuild_wireguard_aar.sh` untuk checkout sumber, init submodule, apply patch, build AAR, dan membandingkan byte/checksum tanpa menimpa artefak. Script belum dijalankan di lingkungan build; versi NDK asal belum dicatat, sehingga reproduksibilitas bit-for-bit belum terverifikasi. |
| F-04 — handshake lama pada uji trace | **IMPLEMENTED / TEST PENDING** | `VelumController.awaitHandshake` sekarang memakai waktu mulai sesi tunnel yang dihitung dari `upSinceElapsedMs` (monotonic) sebagai baseline epoch, bukan baseline default `0L`. Helper murni dan regression tests mencakup handshake sebelum sesi dan timestamp sesi yang tidak valid. |
| F-05 — Throwable mentah pada log release | **IMPLEMENTED / TEST PENDING** | `VelumLog.w/e` tidak lagi meneruskan objek Throwable ke sink/logcat ketika `errorDetailsEnabled=false` (default build non-debug). Debug tetap mempertahankan stack trace. Regression tests mencakup kedua mode. |

## File yang berubah

- `app/src/main/java/com/rollinkxx/velum/VelumConnectionContract.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumController.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumLog.kt`
- `app/src/test/java/com/rollinkxx/velum/VelumConnectionContractTest.kt`
- `app/src/test/java/com/rollinkxx/velum/VelumLogTest.kt`
- `docs/uji-prarilis.md`
- `third_party/wireguard-tunnel/README.md`
- `tools/rebuild_wireguard_aar.sh`

## Validasi dan batas

- GitHub API menerima seluruh perubahan pada branch ini; tidak ada perubahan pada `main`.
- Clone lokal gagal karena sandbox tidak dapat resolve `github.com`; build Gradle lokal dan eksekusi script rebuild AAR belum dilakukan.
- Unit test, lint, build debug/preview/release, Android infrastructure, VPN integration, CodeQL, dan verifikasi tanda tangan masih menunggu CI pada commit branch.
- Matriks pra-rilis juga memuat pemeriksaan manual perangkat/upgrade yang tidak dapat dibuktikan hanya dengan unit test.
- Karena F-03 belum berhasil direproduksi dan gate CI/pra-rilis belum lulus, **rilis APK ditahan**. Tidak ada artefak APK baru yang dibuat atau dipublikasikan.

## Kriteria lanjut

1. Seluruh workflow wajib pada commit kandidat harus sukses; hasil pada commit lain tidak dihitung.
2. Jalankan `bash tools/rebuild_wireguard_aar.sh` dalam environment yang mencatat JDK, Gradle, Android SDK/NDK, CMake, dan Go.
3. Jika AAR tidak identik, jangan memperbarui checksum secara otomatis; investigasi perbedaan toolchain dan metadata ZIP.
4. Lengkapi baris wajib matriks pra-rilis pada SHA yang sama sebelum membuat tag.
