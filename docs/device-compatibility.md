# Kompatibilitas Android Velum

Workflow `.github/workflows/device-matrix.yml` menjalankan instrumented tests pada emulator API 24, 29, dan 35 dengan runner `ubuntu-24.04` dan KVM.

- Pemicu: push yang menyentuh `app/**`/`gradle/**`, PR ke `main`, manual, dan mingguan.
- Setiap API level berjalan dalam job terpisah.
- `VpnRouteContractTest` dan `AlwaysOnLockdownTest` dikecualikan karena memakai jaringan WARP nyata/konfigurasi VPN tingkat sistem; keduanya dijalankan oleh `leak-emulator.yml`.
- Laporan setiap API disimpan sebagai artifact terpisah selama 14 hari.

Matriks emulator menguji perbedaan API level, bukan seluruh perangkat/vendor. Pengujian fisik/OEM tetap `NOT VERIFIED` sampai workflow `leak-real.yml` dijalankan pada runner yang terhubung ke perangkat nyata.


## Tes VPN tingkat sistem API 31

Workflow `leak-emulator.yml` menjalankan `AlwaysOnLockdownTest` lebih dulu dalam
proses instrumentasi terpisah, lalu `VpnRouteContractTest` setelah `am force-stop`
aplikasi. Always-on/lockdown dikonfigurasi lewat secure settings
(`WRITE_SECURE_SETTINGS` dari shell), bukan Device Owner. Pengujian perilaku memakai
probe jaringan dari UID androidTest yang terpisah dari aplikasi. Tes ini tidak
dijalankan pada matriks API 24/29/35 dan tidak mewakili seluruh OEM.
