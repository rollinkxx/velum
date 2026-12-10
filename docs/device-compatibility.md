# Kompatibilitas Android Velum

Workflow `.github/workflows/device-matrix.yml` menjalankan instrumented tests pada emulator API 24, 29, dan 35 dengan runner `ubuntu-24.04` dan KVM.

- Pemicu: manual atau mingguan.
- Setiap API level berjalan dalam job terpisah.
- `VpnRouteContractTest` dikecualikan karena memakai jaringan WARP nyata; tes tersebut tetap dijalankan oleh `leak-emulator.yml`.
- Laporan setiap API disimpan sebagai artifact terpisah selama 14 hari.

Matriks emulator menguji perbedaan API level, bukan seluruh perangkat/vendor. Pengujian fisik/OEM tetap `NOT VERIFIED` sampai workflow `leak-real.yml` dijalankan pada runner yang terhubung ke perangkat nyata.


## Tes VPN tingkat sistem API 31

Workflow `leak-emulator.yml` menjalankan tes khusus API 31 yang memprovisikan Device Owner dari APK androidTest pada AVD sementara. Tes menguji konfigurasi Always-on/lockdown dan pemblokiran UID uji terpisah saat VpnService tidak tersedia. Tes ini tidak dijalankan pada matriks API 24/29/35 dan tidak mewakili seluruh OEM.
