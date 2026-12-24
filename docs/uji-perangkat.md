# Uji Perangkat Velum 1.0.46

Panduan ini untuk pemeriksaan manual pada perangkat Android tanpa ADB.
UI 1.0.46 memakai tiga tema: **Hardware Console 3D** (default, panel plastik gelap
dengan aksen amber/LED hijau, VU ladder + LCD, kartu PEMAKAIAN DATA varian C2,
kedalaman ekstrusi 13dp/7dp), **Obsidian Protocol** (orb kaca, grafik garis, kartu
ARUS DATA + STATUS, kedalaman 14dp/8dp), dan **Front Depth (C)** (slab kertas
bertumpuk tanpa kemiringan, ekstrusi 13dp/7dp, VU ladder + LCD, dua chip UNDUH/
UNGGAH tanpa STATUS). Tema dipilih lewat chip nama tema di kanan atas dashboard;
pilihan tersimpan setelah restart. Metrik Rata-rata tidak ada di semua tema.
Ketiga tema memakai dashboard portrait dengan `ScrollView` adaptif:
saat konten muat tampilan tetap, dan pada font besar atau layar pendek konten dapat
digulir tanpa terpotong. Isinya: orb status kaca 3D, status, endpoint/durasi, tombol
aksi utama, grafik telemetri live, session ledger, serta quick action Uji koneksi dan
Pengaturan. Tombol Pengaturan membuka layar Pengaturan Velum (pintasan pengaturan VPN
sistem dan sakelar split tunnel). Animasi orb/grafik hanya aktif saat view terlihat dan
menghormati pengaturan reduced-motion.

## Sebelum memasang

- Pilih APK release sesuai ABI perangkat. Untuk hampir semua ponsel Android modern
  gunakan Velum-1.0.46-arm64-v8a.apk; perangkat 32-bit gunakan armeabi-v7a.
- Pastikan APK berasal dari GitHub Release Velum 1.0.46 dan cocok dengan checksum
  SHA256SUMS.txt yang diterbitkan bersama APK.
- Pasang sebagai pembaruan di atas Velum yang sudah ada. Jangan hapus data aplikasi
  untuk mengatasi kegagalan koneksi; penghapusan data akan menghilangkan registrasi
  lokal dan membuat aplikasi perlu mendaftar kembali.
- Periksa versi aplikasi pada halaman Info aplikasi Android setelah pemasangan.

## Pemeriksaan manual

| ID | Langkah | Hasil yang diharapkan | Status |
|---|---|---|---|
| M1 | Buka Velum. | Dashboard terbuka tanpa crash; logo dan status tampil; hanya ada satu tombol power. | NOT RUN |
| M2 | Saat VPN terputus, amati tombol. | Tombol bergaris emas bertuliskan Sambungkan dan memiliki deskripsi aksesibilitas Sambungkan. | NOT RUN |
| M3 | Sambungkan VPN. | Selama proses tombol berwarna emas; setelah UP tombol/status menjadi hijau dan durasi mulai bertambah. | NOT RUN |
| M4 | Amati kartu live saat ada lalu lintas. | Kecepatan download/upload diperbarui; bilah komposisi mengikuti laju; jika statistik TUN tidak didukung, UI menampilkan —. | NOT RUN |
| M5 | Amati total transfer. | Total download/upload bertambah selama sesi dan tidak memakai total trafik perangkat. | NOT RUN |
| M6 | Putuskan lalu sambungkan kembali. Saat memutus, tombol memberi indikator merah. | Durasi mulai dari sesi baru dan total transfer direset. | NOT RUN |
| M7 | Tinggalkan lalu kembali ke aplikasi. | Status dan durasi mengikuti tunnel; Activity tidak mereset sesi yang masih aktif; layout tetap portrait. | NOT RUN |
| M8 | Buka pada layar portrait referensi dan amati tepi bawah. | Semua komponen, termasuk tombol aksi dan footer, berada dalam viewport tanpa scroll; jika font sangat besar memotong konten, catat sebagai temuan. | NOT RUN |
| M9 | Amati percobaan koneksi saat UDP 2408 tidak menghasilkan handshake. | Velum mencoba UDP 500, 1701, dan 4500 pada host consumer sebelum berpindah host; status tidak boleh menjadi tersambung tanpa handshake. | NOT RUN |
| M10 | Aktifkan TalkBack dan fokuskan tombol power. | TalkBack mengumumkan aksi Sambungkan/Putuskan sesuai keadaan. | NOT RUN |
| M11 | Tekan "Setel ulang koneksi" di bawah layar (atau tahan tombol power), lalu konfirmasi. | Tunnel berhenti; registrasi, endpoint manual, dan daftar pengecualian terhapus; pesan reset tampil; Sambungkan berikutnya mendaftar ulang. | NOT RUN |
| M12 | Aktifkan Always-on VPN untuk Velum di Settings, lalu buka aplikasi. | Sistem memulai layanan dan Velum menyambung dengan handshake; status tidak boleh mengklaim "aman" sebelum verifikasi selesai. | NOT RUN |
| M13 | Buka tombol "Pengaturan" di dashboard. | Layar Pengaturan Velum terbuka (bukan langsung pengaturan VPN sistem); baris "Pengaturan VPN sistem" tetap membuka Always-on/Setelan VPN Android. | NOT RUN |
| M14 | Amati sakelar "Izinkan aplikasi melewati VPN" saat pertama kali dibuka. | Sakelar OFF. Bila perangkat pernah punya daftar pengecualian lama, catatan karantina tampil dan daftar itu belum diterapkan. | NOT RUN |
| M15 | Nyalakan sakelar, buka "Kelola aplikasi", pilih satu aplikasi ber-launcher, simpan, lalu sambungkan VPN. | Aplikasi terpilih melewati tunnel (memakai IP publik langsung) dan status Pengaturan menampilkan jumlah aplikasi yang dikecualikan; peringatan tetap terlihat. | NOT RUN |
| M16 | Matikan sakelar lalu sambungkan ulang VPN. | Tidak ada aplikasi yang dikecualikan; daftar tersimpan tetap ada dan status menjadi "Nonaktif · N aplikasi tersimpan". | NOT RUN |
| M20 | Buka Velum pada instalasi baru atau data lama tanpa pilihan tema. | Chip kanan atas bertuliskan HARDWARE 3D dan dashboard tampil dengan tema Hardware Console 3D (panel plastik gelap, aksen amber, VU ladder + LCD, kedalaman ekstrusi terlihat). | NOT RUN |
| M21 | Ketuk chip nama tema di kanan atas. | Dialog "Tema aplikasi" terbuka dengan tiga pilihan (Obsidian Protocol, Hardware Console 3D, Front Depth (C)); tema aktif bertanda pilihan; TalkBack mengumumkan "Ganti tema". | NOT RUN |
| M22 | Pilih Obsidian Protocol, lalu amati dashboard. | Layar langsung berganti ke tampilan Obsidian (orb kaca, grafik garis, baris ARUS DATA + STATUS, panel berkedalaman) tanpa crash dan tanpa memutus tunnel. | NOT RUN |
| M23 | Pilih Front Depth (C), lalu tutup dan buka lagi aplikasi (force stop). | Front Depth tampil (kertas terang, slab bertumpuk, tanpa orb besar, grafik garis + kecepatan + Puncak, dua chip UNDUH/UNGGAH tanpa STATUS); pilihan tersimpan setelah restart. | NOT RUN |
| M24 | Setel ukuran font sistem 1.3x pada ketiga tema. | Ketiga tema tidak terpotong; dua chip ARUS DATA tetap satu baris dan tidak meluber; chip tema tidak terlipat; kartu PEMAKAIAN DATA tetap rapi. | NOT RUN |
| M25 | Pada tema Hardware, sambungkan VPN dan amati kartu PEMAKAIAN DATA. | Baris STATUS hilang; dua chip UNDUH/UNGGAH menampilkan persentase nyata dari sesi; VU ladder dan LCD mengikuti laju; baris Puncak satu baris. | NOT RUN |
| M26 | Amati chip tema di kanan atas pada 360dp. | Frame visual ringkas (tinggi <=32dp, padding 5/2, teks 10sp, border 1dp) dan tidak terpotong; area sentuh tetap >=48dp (ketuk tepat di luar frame masih membuka dialog). | NOT RUN |
| M27 | Sambungkan VPN pada ketiga tema lalu amati telemetri. | Tidak ada teks Rata-rata/Rata² di mana pun; hanya kecepatan saat ini (DOWNLOAD/UPLOAD) dan Puncak. | NOT RUN |
| M28 | Pada tema Hardware dan Obsidian, amati panel/tombol/chip. | Kedalaman ekstrusi terlihat (bukan bayangan tipis); teks tidak tertutup bayangan; layout dan palet tetap seperti 1.0.39. | NOT RUN |
| M29 | Pada tema Front Depth, amati kartu LIVE TELEMETRY dan PEMAKAIAN DATA. | Slab bertumpuk tanpa kemiringan layar; ekstrusi bawah/kanan, bevel, dan cast shadow terlihat; teks tidak tertutup bayangan; orb besar tidak ada (dot status di kartu); grafik garis + kecepatan + Puncak tampil; dua chip UNDUH/UNGGAH satu baris tanpa STATUS. | NOT RUN |
| M30 | Buka dashboard ketiga tema pada 360x800 font 1.0. | Urutan status -> telemetri -> PEMAKAIAN DATA -> tombol Putuskan -> quick actions -> reset; tidak ada celah >12dp antar blok; tombol Putuskan full width dan kompak; konten tidak menggulir. | NOT RUN |
| M31 | Amati teks pada tombol/chip ber-ekstrusi di ketiga tema. | Label Putuskan, Uji koneksi, Pengaturan, Setel ulang, UNDUH/UNGGAH, status, message, pill TERLINDUNGI, dan footer tampak center secara visual terhadap muka objek (bukan bergeser ke kiri/atas). | NOT RUN |
| M32 | Ulangi pada 360x640 font 1.0 dan 360x800 font 1.3. | Tidak ada kontrol/teks terpotong; layout boleh menggulir; chip dan dua chip ARUS tetap rapi. | NOT RUN |
| M33 | Amati urutan tombol pada ketiga tema. | Tombol Putuskan berada tepat setelah kartu PEMAKAIAN DATA dan di atas Uji koneksi/Pengaturan; tidak mengambang; teks center; quick actions menempel di bawahnya. | NOT RUN |
| M34 | Amati bayangan panel, tombol, chip, pill, LCD, dan orb. | Terlihat tiga lapis: rim light tipis atas/kiri, sisi objek berwarna turunan muka (hijau tua/amber tua/jade tua/netral gelap), dan cast shadow lembut terpisah; tidak ada slab netral di bawah tombol berwarna; teks tidak tertutup bayangan. | NOT RUN |
| M35 | Amati offset bayangan kartu, tombol, chip, chip tema, dan orb pada ketiga tema. | Arah kanan-bawah jelas; kartu +24/+25dp, tombol +15/+23dp, chip +8/+12dp, chip tema/orb +4/+6dp; FRONT_DEPTH +2dp dan lebih gelap; blur tetap; teks/kontrol tidak tertutup bayangan; layout tidak bergeser. | NOT RUN |
| M36 | Buka dialog tema pada Front Depth. | Opsi "Obsidian Protocol", "Hardware Console 3D", dan "Front Depth (C)" terbaca gelap di panel krem; kontras >=4.5:1; judul, tombol Batal, background, dan radio accent tidak berubah. | NOT RUN |
| M37 | Amati chip tema pada 360x640 dan 360x800 font 1.3. | Label OBSIDIAN/HARDWARE 3D/FRONT DEPTH tidak terpotong dan tidak wrapping; tinggi visual <=32dp; area sentuh 48dp. | NOT RUN |
| M38 | Biarkan tunnel tersambung >5 menit tanpa lalu lintas pada jaringan tervalidasi (perangkat tidak Doze). | Watchdog handshake memicu recovery sekali; handshake baru muncul; tidak ada loop recovery lebih cepat dari cooldown 120 dtk; tidak memicu saat Doze. | NOT RUN |
| M39 | Putuskan/sambungkan Wi-Fi atau aktifkan airplane mode saat tunnel UP; uji captive portal (jaringan belum tervalidasi). | Tunnel memantul dan pulih; jaringan belum tervalidasi tidak memicu pantulan sampai tervalidasi; network VPN sendiri tidak memicu pantulan; backoff memakai jitter dan berlanjut ke retry lambat 300 dtk. | NOT RUN |

## Batas verifikasi

- Hasil CI/emulator tidak menggantikan pemeriksaan tampilan pada perangkat OEM nyata.
- Statistik trafik dibaca dari penghitung byte peer WireGuard melalui GoBackend. Jika backend
  belum siap atau gagal membaca penghitung, angka ditampilkan sebagai —,
  bukan diganti dengan estimasi atau statistik seluruh perangkat.
- Always-on VPN, kill switch, Doze, handover jaringan, dan perilaku OEM belum diverifikasi
  pada perangkat fisik; uji DNS leak di CI hanya mencakup DNS UDP/53 (bukan DoH/TCP).
- Split tunnel (paket benar-benar melewati tunnel) dan pemilih aplikasi belum diverifikasi
  pada perangkat fisik/OEM; CI hanya memverifikasi query MAIN/LAUNCHER, unit test
  keputusan enable/disable, dan Robolectric layar Pengaturan. Status: **NOT RUN**.
- Uji manual pada perangkat fisik/OEM, perubahan jaringan, Doze, dan layar mati tetap
  harus dicatat terpisah; status awal dokumen ini adalah NOT RUN.
