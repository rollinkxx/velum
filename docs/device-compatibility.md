# Kompatibilitas Android Velum

Workflow `.github/workflows/device-matrix.yml` menjalankan instrumented tests pada emulator API 24, 29, dan 35 dengan runner `ubuntu-24.04` dan KVM.

- Pemicu: push yang menyentuh `app/**`/`gradle/**`, PR ke `main`, manual, dan mingguan.
- Setiap API level berjalan dalam job terpisah.
- `VpnRouteContractTest` dikecualikan karena memakai jaringan WARP nyata; `AlwaysOnLockdownTest` di-skip oleh assumption `velumLeak=true` (XML mencatat assumption failure, bukan kegagalan tes). Keduanya dijalankan oleh `leak-emulator.yml`.
- Laporan setiap API disimpan sebagai artifact terpisah selama 14 hari.

Matriks emulator menguji perbedaan API level, bukan seluruh perangkat/vendor. Pengujian fisik/OEM tetap `NOT VERIFIED` sampai workflow `leak-real.yml` dijalankan pada runner yang terhubung ke perangkat nyata.


## Tes VPN tingkat sistem API 31

Workflow `leak-emulator.yml` menjalankan `AlwaysOnLockdownTest` lebih dulu dalam
proses instrumentasi terpisah, lalu `VpnRouteContractTest` setelah `am force-stop`
aplikasi. APK debug aplikasi diprovisikan sebagai Device Owner pada emulator sekali pakai;
receiver DPC debug mengatur Always-on/lockdown lewat
`DevicePolicyManager.setAlwaysOnVpnPackage`. Pengujian perilaku memakai probe
jaringan dari receiver di APK androidTest yang UID-nya terpisah dari aplikasi.
Status per 2026-12-13: **PASS** pada `5323ad4` (rilis `v0.1.25`), run
`49097159140`. PASS sebelumnya pada `40ba5ad`, run `48973138274`, setelah
`VpnRouteContractTest`, `AlwaysOnLockdownTest`, dan `TestSupport` berubah —
klaim "kode tes tidak berubah setelah `8660ba5`" dicabut (`AUD-WIN-001`).
Tes ini di-skip oleh assumption di matriks API 24/29/35 (XML mencatat
assumption failure, bukan kegagalan tes) dan hanya dijalankan oleh
`leak-emulator.yml` dengan runner argumen `velumLeak=true`; hasilnya tidak
mewakili seluruh OEM.
