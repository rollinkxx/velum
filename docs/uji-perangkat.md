# Uji Perangkat Velum 1.0.1

Panduan ini untuk pemeriksaan manual pada perangkat Android tanpa ADB.
Cakupan aplikasi saat ini sengaja minimal: satu layar yang menampilkan status,
endpoint, satu tombol Sambung/Putuskan, serta pesan tindakan. Fitur diagnostik,
ubin Quick Settings, boot reconnect, daftar pengecualian, dan updater dalam
aplikasi bukan bagian dari antarmuka rilis 1.0.1.

## Sebelum memasang

- Pilih APK release sesuai ABI perangkat. Untuk hampir semua ponsel Android modern
  gunakan `Velum-1.0.1-arm64-v8a.apk`; perangkat 32-bit gunakan `armeabi-v7a`.
- Pastikan APK berasal dari GitHub Release Velum 1.0.1 dan cocok dengan checksum
  `SHA256SUMS.txt` yang diterbitkan bersama APK.
- Pasang sebagai pembaruan di atas Velum yang sudah ada. Jangan hapus data aplikasi
  untuk mengatasi kegagalan koneksi; penghapusan data akan menghilangkan registrasi
  lokal dan membuat aplikasi perlu mendaftar kembali.
- Periksa versi aplikasi pada halaman Info aplikasi Android setelah pemasangan.

## Pemeriksaan manual

| ID | Langkah | Hasil yang diharapkan | Status |
|---|---|---|---|
| M1 | Buka Velum setelah pemasangan/pembaruan. | Aplikasi terbuka tanpa crash; status awal sesuai keadaan tunnel; layar hanya memuat status, endpoint, tombol aksi, dan pesan. | NOT RUN |
| M2 | Tekan Sambung untuk pertama kali. Berikan izin VPN ketika diminta. | Android menampilkan persetujuan VPN; setelah disetujui, status berpindah ke proses menyambung. | NOT RUN |
| M3 | Tunggu koneksi WARP berhasil. | Status hanya berubah menjadi Tersambung setelah handshake WireGuard baru terverifikasi; endpoint yang ditampilkan terisi dan berasal dari ingress WARP. | NOT RUN |
| M4 | Saat tersambung, buka aplikasi lain atau browser dan periksa akses internet. | Lalu lintas aplikasi tetap dapat diakses melalui tunnel; hasil jaringan nyata dibuktikan lebih kuat oleh workflow integrasi otomatis. | NOT RUN |
| M5 | Tekan Putuskan. | Status kembali Tidak tersambung dan tunnel berhenti; aplikasi tidak mengaku tersambung setelah tindakan selesai. | NOT RUN |
| M6 | Matikan internet sebelum menekan Sambung, lalu pulihkan jaringan dan coba lagi. | Kegagalan awal ditampilkan dengan pesan yang sesuai, aplikasi tidak crash, dan percobaan ulang dapat dilakukan setelah jaringan pulih. | NOT RUN |
| M7 | Rotasikan layar atau tutup/buka kembali Activity ketika sedang menyambung/tersambung. | Aplikasi tetap responsif; pembuatan ulang layar tidak dengan sendirinya memutus niat koneksi atau menampilkan status yang bertentangan dengan tunnel. | NOT RUN |
| M8 | Uji pada Wi-Fi dan data seluler secara terpisah. | Koneksi berhasil pada jaringan yang mengizinkan transport WARP; bila jaringan memblokir UDP, aplikasi gagal dengan status jelas dan tidak menampilkan keberhasilan palsu. | NOT RUN |

## Batas bukti dan pelaporan

- Checklist ini adalah lapisan manual dan tidak dapat digantikan oleh hasil emulator.
  Isi status setiap baris dengan PASS, FAIL, atau NOT RUN setelah pemeriksaan
  benar-benar dilakukan.
- Jangan menyimpulkan tidak ada kebocoran hanya dari status Tersambung atau dari
  halaman pemeriksa IP. Gate DNS canary, route dual-stack, handshake baru, dan trace
  egress pada workflow `VPN integration (real Cloudflare)` merupakan bukti otomatis
  yang terpisah.
- Catat model perangkat, versi Android, jenis jaringan (Wi-Fi/data seluler), hasil
  tiap ID, dan teks pesan kesalahan. Jangan membagikan kunci privat, token, atau
  identitas registrasi.
- Pengujian OEM, Doze, perpindahan jaringan, dan radio seluler yang belum dilakukan
  tetap menjadi risiko residual; jangan menandainya PASS berdasarkan pengujian emulator.
