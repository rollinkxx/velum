# Cakupan pengujian Velum

Workflow `.github/workflows/coverage.yml` menghasilkan dua laporan JaCoCo terpisah:

1. **Unit/Robolectric coverage** dari `:app:createDebugUnitTestCoverageReport`.
2. **Android instrumented coverage** dari `:app:createDebugAndroidTestCoverageReport` pada emulator API 31.

Laporan HTML dan XML disimpan sebagai artifact GitHub Actions selama 14 hari:

- `velum-unit-coverage`
- `velum-android-coverage`

Coverage diaktifkan hanya pada build type `debug`; varian `release` dan `preview` tidak diinstrumentasi.

## Batas interpretasi

- Coverage menunjukkan baris/cabang yang dieksekusi, bukan bahwa perilaku atau assertion sudah benar.
- Unit dan instrumented coverage sengaja dilaporkan terpisah; jangan menjumlahkan persentasenya secara manual.
- `VpnRouteContractTest` dikecualikan dari instrumented coverage ini karena tes tersebut dijalankan terpisah terhadap jaringan WARP nyata oleh `leak-emulator.yml`.
- Belum ada ambang persentase yang memblokir merge. Ambang hanya boleh ditetapkan setelah baseline beberapa run stabil dan berkas yang dihasilkan ditinjau.
- Tes fisik/OEM tetap `NOT VERIFIED` sampai workflow `leak-real.yml` dijalankan pada runner yang memiliki perangkat.

Dokumentasi resmi AGP: https://developer.android.com/studio/test/coverage-report
