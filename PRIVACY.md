# Privasi Velum

Velum adalah klien tunnel Cloudflare WARP. Halaman ini mendokumentasikan izin yang
diminta aplikasi, data apa yang disimpan/dikirim, dan mengapa — dalam Bahasa
Indonesia, sebagaimana seluruh dokumen repo ini.

## Izin Android

| Izin | Untuk apa | Catatan |
|---|---|---|
| `INTERNET` | Membangun tunnel WireGuard dan memanggil API registrasi | Wajib; inti aplikasi |
| `ACCESS_NETWORK_STATE` | Pemantau sambung ulang (`ReconnectMonitor`) tahu kapan jaringan berganti | Tidak dipakai untuk analitik |
| `RECEIVE_BOOT_COMPLETED` | Menyambung ulang tunnel setelah boot/perbaruan aplikasi, hanya bila terakhir memang tersambung | Dapat dicegah pengguna: putuskan sebelum mematikan perangkat |
| `POST_NOTIFICATIONS` | Notifikasi status "Tersambung" | Ditolak pun aplikasi tetap bekerja |
| `FOREGROUND_SERVICE` | Menjalankan layanan tunnel di latar depan | Wajib agar tunnel VPN tidak dihentikan sistem saat aplikasi tidak terlihat |
| `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Tipe layanan latar depan `systemExempted` untuk tunnel VPN | Tipe yang didokumentasikan Android untuk aplikasi VPN |
| `REQUEST_INSTALL_PACKAGES` | Memasang APK pembaruan yang diunduh dari GitHub Releases | Izin khusus "instal aplikasi tak dikenal"; dapat dicabut pengguna dan tidak dipakai untuk analitik |

**`QUERY_ALL_PACKAGES` tidak dipakai — dengan sengaja.** Layar "Kecualikan aplikasi"
(split tunneling) hanya perlu daftar aplikasi yang bisa diluncurkan pengguna, dan itu
dicapai dengan blok `<queries>` (intent `MAIN`/`LAUNCHER`) di manifest: sistem hanya
memperlihatkan aplikasi peluncur. Visibilitas penuh ke semua paket tidak pernah
diperlukan, sehingga tidak ada yang perlu diberi `maxSdkVersion` atau dibatasi —
izinnya memang tidak ada. Daftar paket yang dibaca dipakai langsung oleh
`Interface.Builder.excludeApplications` WireGuard (padanannya
`VpnService.Builder.addDisallowedApplication()`); pendekatan picker sistem
(`ACTION_PICK_ACTIVITY`) sengaja tidak dipakai karena `<queries>` sudah memberi batas
yang sama dengan pengalaman multi-pilih yang lebih baik.

## Data yang disimpan di perangkat

Disimpan di `EncryptedSharedPreferences` (AES256-GCM, kunci dari Android Keystore),
tanpa fallback polos (lihat `SECURITY.md`):

- kunci privat WireGuard perangkat, token registrasi, ID perangkat;
- konfigurasi terakhir (alamat tunnel, kunci publik peer, endpoint);
- preferensi pengguna: daftar aplikasi yang dikecualikan, endpoint manual, niat
  "terakhir tersambung", dan rekaman diagnostik ringkas (hasil uji terakhir, rekaman
  upaya sambung ulang saat boot).

Tidak ada akun, email, atau profil pengguna. Tidak ada analytics, telemetry, crash
reporting, SDK iklan, atau pelacak. Selain endpoint Cloudflare dan pemeriksaan/unduhan
rilis GitHub di bawah, tidak ada endpoint jaringan lain.

## Data yang keluar dari perangkat

| Tujuan | Kapan | Isi |
|---|---|---|
| `api.cloudflareclient.com` | Registrasi/penghapusan perangkat | Kunci PUBLIK WireGuard; `install_id` dan `fcm_token` kosong; `tos` timestamp; `model` = `Build.MODEL`; `type` = `"Android"`; `locale` = `id_ID`; `serial_number` = UUID acak sekali pakai (bukan identitas perangkat keras); `warp_enabled` = `true`; `os_version` = `Build.VERSION.RELEASE` bila tersedia; token bearer pada pemanggilan berikutnya. Host ini dipin sertifikatnya (`SECURITY.md`) |
| `www.cloudflare.com`, `one.one.one.one` (`/cdn-cgi/trace`) | Uji koneksi atas permintaan pengguna / otomatis setelah tersambung | Tidak ada yang dikirim selain permintaan GET standar; respons dipakai membaca status `warp=` |
| `cloudflare-dns.com` (DoH) | Maksimal 1×/24 jam saat menyambung | Kueri DNS `A` untuk `engage.cloudflareclient.com` via HTTPS — untuk menyegarkan kandidat endpoint |
| `api.github.com` | Cek rilis terbaru setiap aplikasi dibuka (jeda minimum 5 menit), atau saat pengguna meminta | GET tanpa token/kredensial; `Accept`, `User-Agent: Velum-Android`, dan `X-GitHub-Api-Version`; tidak ada ID perangkat, akun, atau data pengguna |
| `github.com`, `objects.githubusercontent.com` | Unduh APK/`SHA256SUMS.txt` saat pengguna menekan Unduh | GET tanpa kredensial; `User-Agent: Velum-Android`; hanya berkas rilis, tidak ada data akun/perangkat |
| PoP WARP (`162.159.x.x`, `188.114.x.x`) | Selama tunnel tersambung | Seluruh lalu lintas terenkapsulasi WireGuard — inilah layanan yang memang dipilih pengguna |

Pemeriksaan pembaruan otomatis berjalan setiap aplikasi dibuka, dengan jeda minimum 5 menit antar permintaan, dan tidak memakai penjadwal latar belakang (WorkManager/AlarmManager). Setelah pemeriksaan gagal, jeda naik bertahap 5 → 10 → 20 → 40 → 80 → 160 menit. Permintaan berupa GET ke `api.github.com` tanpa token maupun pengenal perangkat; seperti koneksi HTTPS lain, alamat IP publik perangkat terlihat oleh server tujuan.

Pembaruan aplikasi tidak mengirim kredensial apa pun ke GitHub. Sebelum installer
dibuka, Velum memeriksa checksum, nama package, `versionCode`, dan signer APK terhadap
aplikasi yang terpasang; APK yang tidak cocok dihapus.

## Ringkasan diagnostik ("Salin diagnostik")

Disusun agar aman ditempel ke laporan gangguan: **tanpa** kunci privat, token, ID
perangkat, dan alamat IP pengguna. Baris `Endpoint` memuat alamat IP PoP anycast
Cloudflare (dipakai bersama banyak pelanggan), ditambah keadaan internal teknis
(boolean/angka/durasi). Detailnya dijaga oleh `VelumDiagnosticsTest`.

Blok `Peristiwa terakhir` berasal dari ring **in-memory** di `VelumLog`: hilang
saat proses berakhir, tidak ditulis ke disk, dan tidak dikirim otomatis. Pada
build rilis/preview ring hanya menerima level `w`/`e`; level `d`/`i` yang boleh
memuat alamat endpoint tetap mati.

## Log

Pada build rilis/preview, log level sensitif (`d`/`i`) no-op total lewat gerbang
`BuildConfig.DEBUG` di `VelumLog`, dan R8 membuang `Log.d`/`Log.v` sebagai lapis
kedua. Log yang memuat alamat IP endpoint hanya ada di level sensitif itu.
