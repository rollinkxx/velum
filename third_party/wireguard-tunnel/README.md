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

AAR vendored **bukan hasil build Gradle penuh**. Komposisinya:

- seluruh isi AAR resmi `com.wireguard.android:tunnel:1.0.20260102` dari Maven Central
  (SHA-256 `2b9c16db026496123e4db695d26d03d1958a201096c7c4c89b21077dc70f3119`);
- tiga class yang diganti: `GoBackend`, `GoBackend$VpnService`,
  `GoBackend$AlwaysOnCallback`;
- class pengganti dikompilasi dari source upstream commit
  `09b75c2bd37f749e2a8c85876394854113c74be7` + patch ini, memakai JDK 17:
  `javac -source 8 -target 8` (tanpa `-g`);
- `classes.jar` memuat `META-INF/MANIFEST.MF` tambahan hasil repack; seluruh class
  dan resource lain identik byte-for-byte dengan AAR upstream.

Gate provenance:

```sh
python3 tools/verify_wireguard_aar.py
```

Workflow: `.github/workflows/wireguard-aar-provenance.yml` (setiap push `main`, PR
yang menyentuh AAR/patch/gate, dan manual). Gate ini wajib sukses pada SHA tag
sebelum `publish-release` menerbitkan APK. Script memerlukan JDK 17 dan
`platforms;android-34`; tanpa SDK ia mengunduh arsip platform yang dipin. Gate tidak
memakai Gradle, NDK, atau CMake.

Yang diverifikasi gate:

1. checksum AAR vendored cocok dengan [`SHA256SUMS`](SHA256SUMS);
2. checksum AAR upstream, source upstream, dan patch cocok dengan pin;
3. daftar file AAR sama; semua payload selain `classes.jar` identik;
4. `classes.jar` hanya berbeda pada tiga class `GoBackend` (plus manifest repack);
5. hasil `javac` atas source+patch identik byte-for-byte dengan tiga class vendored.

Setiap pembaruan dependency wajib mengulang inspeksi bytecode/source `GoBackend`,
memastikan `setContentIntent` menunjuk ke `MainActivity`, memperbarui
`foreground-service.patch`, membangun ulang tiga class dengan prosedur di atas,
memperbarui AAR + `SHA256SUMS`, lalu menjalankan gate ini, `testDebugUnitTest`,
`lintDebug`, dan `assemblePreview`.
