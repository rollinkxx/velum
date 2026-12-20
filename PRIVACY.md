# Privasi Velum

Velum adalah klien tunnel Cloudflare WARP. Halaman ini mendokumentasikan izin yang
diminta aplikasi, data apa yang disimpan/dikirim, dan mengapa — dalam Bahasa
Indonesia, sebagaimana seluruh dokumen repo ini.

## Izin Android

| Izin | Untuk apa | Catatan |
|---|---|---|
| `INTERNET` | Membangun tunnel WireGuard dan memanggil API registrasi | Wajib; inti aplikasi |
| `ACCESS_NETWORK_STATE` | Pemantau sambung ulang (`ReconnectMonitor`) tahu kapan jaringan berganti | Tidak dipakai untuk analitik |
| `POST_NOTIFICATIONS` | Notifikasi layanan tunnel di Android 13+ | Ditolak pun tunnel tetap berjalan |
| `FOREGROUND_SERVICE` | Menjalankan layanan tunnel di latar depan | Wajib agar tunnel VPN tidak dihentikan sistem saat aplikasi tidak terlihat |
| `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Tipe layanan latar depan `systemExempted` untuk tunnel VPN | Tipe yang didokumentasikan Android untuk aplikasi VPN |

Tidak ada `RECEIVE_BOOT_COMPLETED`, `REQUEST_INSTALL_PACKAGES`, atau
`QUERY_ALL_PACKAGES`. Velum v1.0.0 menghapus penerima boot dan updater dalam
aplikasi; pembaruan dipasang dari GitHub Releases melalui installer Android.
**Always-on VPN** didukung melalui layanan VPN sistem: bila pengguna
mengaktifkannya di Settings, Android memulai `VpnService` dan Velum menyambung
dengan registrasi yang tersimpan. Tanpa Always-on, Velum tidak menyambung sendiri
setelah perangkat di-boot. Selama aplikasi terlihat, Velum boleh mencoba
memulihkan tunnel sekali bila koneksi terputus tak terduga; pemulihan ini tidak
berjalan saat aplikasi di latar.

## Data yang disimpan di perangkat

Disimpan di `EncryptedSharedPreferences` (AES256-GCM, kunci dari Android Keystore),
tanpa fallback polos (lihat `SECURITY.md`):

- kunci privat WireGuard perangkat, token registrasi, ID perangkat;
- konfigurasi terakhir (alamat tunnel, kunci publik peer, endpoint);
- preferensi teknis: niat "terakhir tersambung", endpoint hasil proba/uji,
  kandidat DoH, dan hasil uji trace terakhir;
- data lama yang mungkin tersisa dari versi sebelumnya: endpoint manual dan daftar
  aplikasi yang dikecualikan. Keduanya tidak lagi memiliki layar pengaturan; aksi
  "Setel ulang koneksi" menghapusnya.

Tidak ada akun, email, atau profil pengguna. Tidak ada analytics, telemetry, crash
reporting, SDK iklan, atau pelacak.

## Data yang keluar dari perangkat

| Tujuan | Kapan | Isi |
|---|---|---|
| `api.cloudflareclient.com` | Registrasi/penghapusan perangkat | Kunci PUBLIK WireGuard; `install_id` dan `fcm_token` kosong; `tos` timestamp; `model` = `Build.MODEL`; `type` = `"Android"`; `locale` = `id_ID`; `serial_number` = UUID acak sekali pakai (bukan identitas perangkat keras); `warp_enabled` = `true`; `os_version` = `Build.VERSION.RELEASE` bila tersedia; token bearer pada pemanggilan berikutnya. Host ini dipin sertifikatnya (`SECURITY.md`) |
| `www.cloudflare.com`, `one.one.one.one` (`/cdn-cgi/trace`) | Uji koneksi otomatis setelah tunnel tersambung | Tidak ada yang dikirim selain permintaan GET standar; respons dipakai membaca status `warp=` |
| `cloudflare-dns.com` (DoH) | Maksimal 1×/24 jam saat menyambung | Kueri DNS `A`/`AAAA` untuk `engage.cloudflareclient.com` via HTTPS — untuk menyegarkan kandidat endpoint |
| PoP WARP (`162.159.192.x`, IPv6 consumer terkait) | Selama tunnel tersambung | Seluruh lalu lintas terenkapsulasi WireGuard — inilah layanan yang memang dipilih pengguna |

Tidak ada permintaan ke `api.github.com` atau `github.com`; pemeriksaan/unduhan
pembaruan dalam aplikasi sudah dihapus.

## Log dan diagnostik

Pada build rilis/preview, log level sensitif (`d`/`i`) no-op total lewat gerbang
`BuildConfig.DEBUG` di `VelumLog`, dan R8 membuang `Log.d`/`Log.v` sebagai lapis
kedua. Log level `w`/`e` menyala untuk kegagalan tanpa kunci privat, token, atau
identitas perangkat. Ring peristiwa in-memory (bila aktif) hilang saat proses
berakhir dan tidak dikirim otomatis. Tidak ada tombol "Salin diagnostik" pada UI
sejak v1.0.0.

## Izin VPN

Velum meminta persetujuan Android `VpnService` saat pengguna pertama kali menekan
Sambungkan. Persetujuan itu dapat dicabut kapan saja di Settings; Velum tidak
memiliki jalur lain untuk mengaktifkan VPN.
