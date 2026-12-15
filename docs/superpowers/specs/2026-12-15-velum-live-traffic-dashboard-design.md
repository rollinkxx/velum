# Desain Dashboard Grafik Koneksi Velum

Tanggal: 15 Desember 2026
Repositori: `rollinkxx/velum`
Branch kerja: `ui/live-traffic-dashboard-byte-units`

## Tujuan

Menyelaraskan dashboard utama Velum dengan konsep visual yang disetujui: tema gelap dengan aksen hijau neon, status koneksi yang menonjol, kartu durasi/endpoint, kartu kecepatan Download/Upload dengan sparkline, dan grafik koneksi besar yang bergerak otomatis.

## Aturan perilaku yang dikunci

- Grafik hanya memantau lalu lintas VPN; bukan grafik trading.
- Tidak ada filter waktu, slider, tooltip, zoom, drag, atau interaksi sentuh pada grafik.
- Grafik menerima penghitung byte/detik dari `VelumTrafficSession`/WireGuard apa adanya. Tidak ada konversi byte menjadi bit.
- Satuan ditampilkan adaptif dalam basis 1024: B/s, KB/s, MB/s, dan GB/s. Kartu kecepatan dan label sumbu menggunakan aturan satuan byte yang konsisten.
- Download selalu hijau dan Upload selalu biru. Keduanya menggunakan skala sumbu Y yang sama agar perbandingan tidak menyesatkan.
- Riwayat grafik utama dibatasi pada 36 sampel; sparkline pada kartu dibatasi 12 sampel.
- Grafik hanya menambah sampel ketika tunnel VPN aktif dan statistik tersedia. Saat statistik belum tersedia, tampilkan MENUNGGU; setelah tunnel tidak aktif, tampilkan JEDA. Jangan menambahkan sampel nol palsu saat terputus.
- Status LIVE berarti sampel statistik tersedia saat tunnel aktif; status ini bukan klaim tentang kualitas/latensi jaringan.
- Teks bawah grafik menjelaskan pembaruan otomatis, bukan menyatakan koneksi stabil/optimal tanpa pengukuran.

## Ruang lingkup visual

- Header identitas Velum.
- Tombol power di atas aksen gelombang koneksi.
- Status dan pesan koneksi.
- Kartu Durasi dan Endpoint berdampingan.
- Kartu Download dan Upload dengan grafik mini.
- Kartu Grafik Koneksi dengan legenda Download/Upload, indikator LIVE/MENUNGGU/JEDA, area grafik berwarna, grid, dan label satuan byte adaptif.
- Layout portrait dan landscape mempertahankan komponen serta ID yang dibutuhkan Activity.

## Batasan teknis

- Pertahankan Android Views/XML; jangan menambahkan Jetpack Compose.
- Jangan menambahkan library grafik eksternal; gambar grafik menggunakan Canvas/View agar tetap ringan.
- Jangan mengubah logika koneksi WireGuard atau kontrak endpoint.
- Tidak ada klaim visual/perangkat fisik yang lulus tanpa bukti dari tes yang benar-benar dijalankan.
