# Uji Perangkat Velum 1.0.2

Panduan ini untuk pemeriksaan manual pada perangkat Android tanpa ADB.
UI 1.0.2 menggunakan dashboard satu layar: logo Velum, status, durasi, endpoint,
satu tombol power, kecepatan download/upload, total transfer per sesi, dan grafik
trafik. Pengaturan lanjutan tidak ditampilkan pada layar utama.

## Sebelum memasang

- Pilih APK release sesuai ABI perangkat. Untuk hampir semua ponsel Android modern
  gunakan Velum-1.0.2-arm64-v8a.apk; perangkat 32-bit gunakan armeabi-v7a.
- Pastikan APK berasal dari GitHub Release Velum 1.0.2 dan cocok dengan checksum
  SHA256SUMS.txt yang diterbitkan bersama APK.
- Pasang sebagai pembaruan di atas Velum yang sudah ada. Jangan hapus data aplikasi
  untuk mengatasi kegagalan koneksi; penghapusan data akan menghilangkan registrasi
  lokal dan membuat aplikasi perlu mendaftar kembali.
- Periksa versi aplikasi pada halaman Info aplikasi Android setelah pemasangan.

## Pemeriksaan manual

| ID | Langkah | Hasil yang diharapkan | Status |
|---|---|---|---|
| M1 | Buka Velum. | Dashboard terbuka tanpa crash; logo dan status tampil; hanya ada satu tombol power. | NOT RUN |
| M2 | Saat VPN terputus, amati tombol. | Tombol memiliki deskripsi aksesibilitas Sambungkan dan petunjuk menyambungkan. | NOT RUN |
| M3 | Sambungkan VPN. | Status berubah mengikuti state tunnel; durasi mulai bertambah setelah tunnel UP. | NOT RUN |
| M4 | Amati kecepatan dan grafik saat ada lalu lintas. | Download/upload diperbarui; grafik bergerak; jika statistik TUN tidak didukung, UI menampilkan —. | NOT RUN |
| M5 | Amati total transfer. | Total download/upload bertambah selama sesi dan tidak memakai total trafik perangkat. | NOT RUN |
| M6 | Putuskan lalu sambungkan kembali. | Durasi mulai dari sesi baru dan total transfer direset. | NOT RUN |
| M7 | Putar layar atau tinggalkan lalu kembali ke aplikasi. | Status dan durasi mengikuti tunnel; Activity tidak mereset sesi yang masih aktif. | NOT RUN |
| M8 | Gunakan ukuran font besar/layar pendek. | ScrollView memungkinkan seluruh dashboard dijangkau; tidak ada kontrol tertutup. | NOT RUN |
| M9 | Aktifkan TalkBack dan fokuskan tombol power. | TalkBack mengumumkan aksi Sambungkan/Putuskan sesuai keadaan. | NOT RUN |

## Batas verifikasi

- Hasil CI/emulator tidak menggantikan pemeriksaan tampilan pada perangkat OEM nyata.
- Statistik trafik dibaca dari penghitung byte peer WireGuard melalui GoBackend. Sebagian ROM dapat
  tidak mengekspos penghitung tersebut; dalam kondisi itu angka ditampilkan sebagai —,
  bukan diganti dengan estimasi atau statistik seluruh perangkat.
- Uji manual pada perangkat fisik/OEM, perubahan jaringan, Doze, dan layar mati tetap
  harus dicatat terpisah; status awal dokumen ini adalah NOT RUN.

