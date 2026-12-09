# Checklist Ringkas Uji Perangkat A–G (V1)

Satu lembar untuk 30 uji A–G dari [`uji-perangkat.md`](uji-perangkat.md). Semua uji
**V1**: hanya butuh layar perangkat, tanpa adb, tanpa root, tanpa router. Kelompok H
sudah lulus dan tidak diulang di sini; F6–F7 (blokir UDP) sengaja tidak dimasukkan karena
butuh admin router.

## Cara pakai

1. Jalankan pada APK rilis `0.1.15` varian `arm64-v8a` (jangan berpindah arsitektur).
2. Satu baris per uji. Isi **Hasil** dengan salinan baris diagnostik apa adanya
   (`Status`, `Niat`, `Pemantau`, `Proses`, `Boot`, `Endpoint`, `Durasi`) — bukan
   ringkasan seperti "lancar".
3. **Vonis** hanya salah satu: `LULUS`, `GAGAL`, `TIDAK SESUAI HARAPAN`.
4. Uji yang belum dijalankan ditulis `tidak diuji`, jangan dikosongkan.
5. Bila `GAGAL`/`TIDAK SESUAI HARAPAN`, buka item TODO dan lampirkan salinan diagnostik.

**Perkiraan waktu:** A ±40 menit (A4 butuh 30 menit menganggur), B ±25 menit, C ±15 menit,
D ±10 menit, E ±10 menit, F ±15 menit (2 reboot + 1 pasang ulang), G ±10 menit.
Bisa dibagi: hari 1 = A, B, C, E; hari 2 = D, F, G.

**Urutan disarankan:** A → B → C → E → F → D → G. G2 menghapus data aplikasi (registrasi
hilang), jadi paling akhir.

---

## A — status & durasi (5 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| A1 | Sambungkan; putar layar 2×; kunci lalu buka layar. | `Durasi` terus bertambah (tidak reset `00:00`); `Trafik` langsung berisi angka wajar, bukan `0 B/s` selama ±5 dtk. |  |  |
| A2 | Putuskan; tekan **ubin** panel cepat untuk menyambung **tanpa** membuka aplikasi; buka panel notifikasi. | Notifikasi "Tersambung" muncul walau aplikasi tidak pernah dibuka. |  |  |
| A3 | Sambungkan; matikan VPN dari **Pengaturan sistem → Jaringan → VPN**; buka aplikasi. | `Status: Terputus`, notifikasi hilang, `Durasi` kosong, **`Niat: Mati`**. |  |  |
| A4 | Sambungkan; biarkan **30 menit** layar mati tanpa membuka aplikasi; buka lagi. | `Status: Tersambung`, **`Proses: hidup 30:xx`** (sesuai lama ditinggalkan). |  |  |
| A5 | Sambungkan; biarkan 5 menit; buka diagnostik 2× berjarak 1 menit. | `Proses` dan `Durasi` sama-sama bertambah, selisihnya konsisten. |  |  |

## B — niat pengguna lintas pelaku (6 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| B1 | Tekan **Putuskan**, lalu **segera** tekan ubin untuk menyambung; buka diagnostik. | `Status` dan `Niat` sepadan (sama-sama hidup atau sama-sama mati). |  |  |
| B2 | Tekan ubin untuk menyambung, lalu secepatnya buka aplikasi dan tekan **Putuskan** sebelum selesai; tunggu 15 dtk. | `Status: Terputus`, **`Niat: Mati`**, `Pemantau: mati`; tunnel tidak menyambung sendiri. |  |  |
| B3 | Sambungkan; matikan Wi-Fi **dan** data 10 dtk, hidupkan; ulangi 3× cepat; cek tiap kali. | `Status: Tersambung` kembali; `aksi ke-N` naik wajar (tidak belasan). |  |  |
| B4 | **Putuskan manual**; matikan-hidupkan jaringan; cek. | Tetap `Terputus`, `Niat: Mati`, `Pemantau: mati`. |  |  |
| B5 | Sambungkan; matikan jaringan **2 menit**; hidupkan; tunggu 1 menit. | `Status: Tersambung` pulih sendiri tanpa menyentuh aplikasi. |  |  |
| B6 | Sambungkan; **swipe** Velum dari Recent Apps (tanpa Putuskan); tunggu 1 menit; buka lagi. | VPN tetap tersambung atau pulih; `Niat: Hidup`, `Pemantau: aktif`. |  |  |

## C — pengecualian aplikasi (4 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| C1 | Saat tersambung: buka Pengecualian, centang **browser**, Simpan. | Toast "…menyambungkan ulang…"; tunnel putus-sambung **sekali** (±1–3 dtk), lalu tersambung lagi. |  |  |
| C2 | Sebelum C1, buka `cloudflare.com/cdn-cgi/trace` di browser dan catat `ip=` + `loc=`; sesudah C1, buka lagi. | `ip=` dan `loc=` berubah ke IP/lokasi asli (bukan Cloudflare); aplikasi lain yang tidak dicentang tetap lewat tunnel. |  |  |
| C3 | Buka Pengecualian, **tanpa mengubah apa pun**, tekan Simpan. | Toast "Daftar pengecualian disimpan." **tanpa** "menyambungkan ulang…"; tunnel tidak putus. |  |  |
| C4 | Saat **putus**: ubah daftar, Simpan, buka diagnostik. | Hanya tersimpan; `Status: Terputus`, `Niat: Mati`. |  |  |

## D — penyimpanan & registrasi (3 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| D1 | Susun 2 pengecualian; sambungkan; tekan **Daftar ulang**; buka Pengecualian lagi. | Kedua aplikasi masih tercentang; tunnel diputus selama pendaftaran ulang. |  |  |
| D2 | Buka aplikasi seperti biasa. | Terbuka normal **tanpa** dialog "Penyimpanan aman tidak tersedia. Daftar ulang diperlukan." |  |  |
| D3 | **Paksa berhenti** tepat saat menekan Sambungkan/Daftar ulang; buka lagi. | Keadaan utuh: tersambung penuh **atau** kembali ke keadaan sebelumnya, tidak campuran. |  |  |

## E — rotasi endpoint (3 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| E1 | Saat tersambung, putar endpoint dari layar utama. | Notifikasi hilang-muncul sebentar, `Durasi` kembali `00:00`, `Endpoint` berubah, lalu tersambung lagi. |  |  |
| E2 | Putar endpoint **5× berturut-turut**, tunggu selesai tiap kali. | Semua selesai, aplikasi tetap responsif, tidak ada "tidak merespons". |  |  |
| E3 | Putar endpoint saat tunnel **putus**; buka diagnostik. | `Status: Terputus`, tidak ada klaim berhasil berpindah. |  |  |

## F — boot & pembaruan (5 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| F1 | Saat tersambung, **reboot**; jangan buka aplikasi 2 menit; buka diagnostik. | `Status: Tersambung`; baris `Boot` berisi durasi + `berhasil` + umur beberapa menit. |  |  |
| F2 | Catat **durasi** pada baris `Boot` dari F1. | Kurang dari **`10,0 detik`**. |  |  |
| F3 | Saat **putus**, reboot; tunggu 2 menit; buka diagnostik. | `Status: Terputus`, `Niat: Mati`, baris `Boot` **tidak** berubah menjadi percobaan baru. |  |  |
| F4 | Saat tersambung, pasang APK baru menimpa yang lama; tunggu 2 menit; buka diagnostik. | `Status: Tersambung` kembali tanpa membuka aplikasi; `Boot` terisi percobaan baru. |  |  |
| F5 | Setelah F1/F4, amati layar 1 menit: jeda panjang, "Aplikasi tidak merespons", atau notifikasi baterai? | Tidak ada. |  |  |

## G — izin & kegagalan (4 uji)

| # | Lakukan | Lulus bila | Hasil | Vonis |
|---|---|---|---|---|
| G1 | Cabut izin notifikasi (Pengaturan → Aplikasi → Velum → Izin → Notifikasi: mati); sambungkan. | Tunnel tetap tersambung; aplikasi tidak menutup sendiri. |  |  |
| G2 | Hapus data/pasang ulang; tekan Sambungkan; **tolak** dialog persetujuan VPN. | Pesan jelas, `Status: Terputus`, tidak ada notifikasi "Tersambung" palsu. |  |  |
| G3 | Nyalakan **mode pesawat**, lalu tekan Sambungkan. | Kegagalan dijelaskan dengan kalimat yang bisa dimengerti; tombol tidak macet di "Menyambungkan…". |  |  |
| G4 | Masih mode pesawat, tunggu 30 dtk, matikan mode pesawat; jangan sentuh aplikasi; tunggu 1 menit; cek. | `Status: Tersambung` pulih sendiri. |  |  |

---

## Lembar isian (30 baris)

| # | Tanggal | Hasil (salinan diagnostik / pengamatan) | Vonis | Catatan |
|---|---|---|---|---|
| A1 |  |  |  |  |
| A2 |  |  |  |  |
| A3 |  |  |  |  |
| A4 |  |  |  |  |
| A5 |  |  |  |  |
| B1 |  |  |  |  |
| B2 |  |  |  |  |
| B3 |  |  |  |  |
| B4 |  |  |  |  |
| B5 |  |  |  |  |
| B6 |  |  |  |  |
| C1 |  |  |  |  |
| C2 |  |  |  |  |
| C3 |  |  |  |  |
| C4 |  |  |  |  |
| D1 |  |  |  |  |
| D2 |  |  |  |  |
| D3 |  |  |  |  |
| E1 |  |  |  |  |
| E2 |  |  |  |  |
| E3 |  |  |  |  |
| F1 |  |  |  |  |
| F2 |  |  |  |  |
| F3 |  |  |  |  |
| F4 |  |  |  |  |
| F5 |  |  |  |  |
| G1 |  |  |  |  |
| G2 |  |  |  |  |
| G3 |  |  |  |  |
| G4 |  |  |  |  |

## Setelah selesai

- Pindahkan hasil ke [`verifikasi-perangkat.md`](verifikasi-perangkat.md) (satu baris per
  uji, vonis tiga nilai, tanggal `YYYY-MM-DD`).
- Bila ada `GAGAL`, buka item TODO dengan gejala + salinan diagnostik; jangan menulis
  "lancar" atau "OK" sebagai hasil.
- F2 yang ≥ `10,0 detik` adalah angka keputusan TODO 77, bukan sekadar catatan.
