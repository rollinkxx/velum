# Antipola yang sudah menghasilkan bukti palsu

Tiga kegagalan di bawah pernah benar-benar terjadi pada repo ini. Semuanya berakhir
dengan angka yang terlihat seperti temuan produk, padahal artefak harness.

## 1. Tes menunggu keadaan tanpa memicunya

**Gejala:** `connectMs=-1` dan `durasiMs=300121` pada setiap run, tunnel tetap DOWN
selama 300 dtk, dan **tidak ada satu baris log aplikasi**.

**Sebab:** kelas tes punya blok "tunggu tunnel UP" sendiri dan tidak pernah menekan
tombol sambung. Tidak ada yang menyambung, jadi tidak ada yang bisa gagal.

**Cara mendeteksi:** ketiadaan log produksi adalah sinyal. Bila aplikasi benar-benar
mencoba, ia meninggalkan jejak; bila tidak ada jejak sama sekali, curigai pemicu.

**Perbaikan:** tekan tombol di dalam tes dan asersi nilai baliknya; ukur ulang.
Hasil setelah diperbaiki: `connectMs=8101` pada profil delay 1000 ms + 10 kbps
(run `52693497587`), lalu `connectMs=34540` pada matriks penuh (run `52694570988`).

**Pelajaran:** temuan yang tidak bisa diulang pada konfigurasi berbeda adalah temuan
yang belum sah.

## 2. `capability=false` yang menyamarkan kondisi tidak terpasang

**Gejala:** skenario loss/blackhole/DNS "lulus" dengan catatan
`metode: TIDAK_TERSEDIA`, `terpasang: False`, `output: ''`.

**Sebab:** iptables dipasang dari dalam proses tes. `executeShellCommand` berjalan di
domain SELinux aplikasi sehingga `su` ditolak, dan kegagalan itu ditelan menjadi
"modul tidak tersedia".

**Cara mendeteksi:** bandingkan hasil dari host dan dari tes untuk perintah yang sama
(lihat `domain-selinux.md`). Bila host berhasil dan tes gagal, masalahnya domain, bukan
ketersediaan modul.

**Perbaikan:** pemasangan dipindah ke host dan diverifikasi `iptables -C`; kegagalan
pemasangan menggagalkan job. Hasil: loss 60% (`sampel 2/12`, pulih 10 ms), blackhole
90 dtk (pulih 11 ms), DNS mati 30 dtk (pulih 10 ms) pada run `52753827843`.

**Pelajaran:** jalur "lewati bila tidak tersedia" mengubah tes menjadi dekorasi. Bila
kondisi tidak bisa dipasang, job harus merah atau skenario harus ditandai eksplisit
sebagai tidak diuji.

## 3. Logcat sebagai jalur komunikasi

**Gejala:** host menulis penanda "kondisi dipasang", tetapi tes melaporkan
`aktif: false` dan gagal pada asersi.

**Sebab:** tes membaca penanda itu dengan `logcat -d`, yang juga ditolak di domain
aplikasi. Penanda ada di buffer, tetapi tidak terlihat oleh pembacanya.

**Cara mendeteksi:** minta tes mencatat keluaran mentah perintah pembacanya. Kosong
padahal host menulis = masalah izin baca, bukan masalah protokol.

**Perbaikan:** jalur komunikasi dipindah ke berkas `filesDir` + `run-as`
(lihat `protokol-kondisi.md`). Run `52753827843` sukses untuk keenam skenario.

**Pelajaran:** jalur komunikasi antar-lapisan harus memakai kanal yang izinnya sudah
terbukti, bukan kanal yang paling mudah ditulis.

## Aturan umum yang lahir dari ketiganya

1. Setiap angka yang dilaporkan harus bisa ditelusuri ke satu baris bukti.
2. Kegagalan yang tidak meninggalkan jejak log adalah kegagalan observabilitas atau
   harness sampai terbukti sebaliknya.
3. Jalur "lewati" tidak boleh menghasilkan status lulus.
4. Bila hasil berubah drastis antar-run tanpa perubahan kode, periksa harness lebih dulu
   sebelum menyalahkan produk.
