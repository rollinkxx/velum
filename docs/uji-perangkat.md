# Uji Perangkat Velum 1.0.4

Panduan ini untuk pemeriksaan manual pada perangkat Android tanpa ADB.
UI 1.0.4 menggunakan dashboard satu layar: logo Velum, status, durasi, endpoint,
satu tombol power, kecepatan download/upload, total transfer per sesi, dan grafik
trafik. Pengaturan lanjutan tidak ditampilkan pada layar utama.

## Sebelum memasang

- Pilih APK release sesuai ABI perangkat. Untuk hampir semua ponsel Android modern
  gunakan Velum-1.0.4-arm64-v8a.apk; perangkat 32-bit gunakan armeabi-v7a.
- Pastikan APK berasal dari GitHub Release Velum 1.0.4 dan cocok dengan checksum
  SHA256SUMS.txt yang diterbitkan bersama APK.
- Pasang sebagai pembaruan di atas Velum yang sudah ada. Jangan hapus data aplikasi
  untuk mengatasi kegagalan koneksi; penghapusan data akan menghilangkan registrasi
  lokal dan membuat aplikasi perlu mendaftar kembali.
- Periksa versi aplikasi pada halaman Info aplikasi Android setelah pemasangan.

## Pemeriksaan manual

| ID | Langkah | Hasil yang diharapkan | Status |
|---|---|---|---|
| M1 | Buka Velum. | Dashboard terbuka tanpa crash; logo dan status tampil; hanya ada satu tombol power. | NOT RUN |
| M2 | Saat VPN terputus, amati tombol. | Tombol berwarna netral/abu-abu dan memiliki deskripsi aksesibilitas Sambungkan. | NOT RUN |
| M3 | Sambungkan VPN. | Selama proses tombol berwarna emas; setelah UP tombol/status menjadi hijau dan durasi mulai bertambah. | NOT RUN |
| M4 | Amati kecepatan dan grafik saat ada lalu lintas. | Download/upload diperbarui; grafik bergerak; jika statistik TUN tidak didukung, UI menampilkan —. | NOT RUN |
| M5 | Amati total transfer. | Total download/upload bertambah selama sesi dan tidak memakai total trafik perangkat. | NOT RUN |
| M6 | Putuskan lalu sambungkan kembali. Saat memutus, tombol memberi indikator merah. | Durasi mulai dari sesi baru dan total transfer direset. | NOT RUN |
| M7 | Putar layar atau tinggalkan lalu kembali ke aplikasi. | Status dan durasi mengikuti tunnel; Activity tidak mereset sesi yang masih aktif. | NOT RUN |
| M8 | Gunakan ukuran font besar/layar pendek. | dashboard tetap dalam satu layar tanpa scroll; grafik tetap tampak dan tidak ada komponen yang terpotong. | NOT RUN |
| M9 | Amati percobaan koneksi saat UDP 2408 tidak menghasilkan handshake. | Velum mencoba UDP 500, 1701, dan 4500 pada host consumer sebelum berpindah host; status tidak boleh menjadi tersambung tanpa handshake. | NOT RUN |\n| M10 | Aktifkan TalkBack dan fokuskan tombol power. | TalkBack mengumumkan aksi Sambungkan/Putuskan sesuai keadaan. | NOT RUN |

## Batas verifikasi

- Hasil CI/emulator tidak menggantikan pemeriksaan tampilan pada perangkat OEM nyata.
- Statistik trafik dibaca dari penghitung byte peer WireGuard melalui GoBackend. Jika backend
  belum siap atau gagal membaca penghitung, angka ditampilkan sebagai —,
  bukan diganti dengan estimasi atau statistik seluruh perangkat.
- Uji manual pada perangkat fisik/OEM, perubahan jaringan, Doze, dan layar mati tetap
  harus dicatat terpisah; status awal dokumen ini adalah NOT RUN.

