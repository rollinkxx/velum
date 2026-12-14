# Matriks pengujian pra-rilis

Wajib diselesaikan sebelum **setiap** rilis APK. Satu baris yang tidak dijalankan
dicatat sebagai `NOT RUN` — bukan `PASS`. Bukti harus berupa nama workflow + run ID,
keluaran perintah, atau tangkapan layar dengan versi aplikasi terlihat.

## 0. Jalur VPN inti — jaringan Cloudflare nyata (pemblokir rilis)

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Registrasi konsumen WARP benar-benar diterima | `VPN integration (real Cloudflare)` | ya | run sukses pada SHA tag |
| Handshake WireGuard baru setelah awal sesi | tes instrumentasi khusus | ya | latestHandshakeMs lebih baru dari waktu mulai |
| Default route IPv4 dan IPv6 melalui interface VPN | inspeksi route emulator | ya | output route di artifact |
| Active network bertipe VPN dan DNS resolver benar | ConnectivityManager/LinkProperties | ya | TRANSPORT_VPN + DNS 1.1.1.1/1.0.0.1 |
| Egress IPv4 dan IPv6 aktif WARP | Cloudflare cdn-cgi/trace | ya | warp=on atau warp=plus untuk keduanya |
| DNS canary tidak keluar langsung via UDP/53 | packet capture host | ya | kontrol positif terlihat dan canary emulator tidak terlihat |

Rilis diblokir bila workflow integrasi VPN tidak lulus pada SHA tag. Jika Cloudflare
menolak registrasi, handshake gagal, IPv6 tidak tersedia, atau kontrol pcap tidak
terlihat, laporkan GAGAL/NOT VERIFIED; jangan mengubahnya menjadi PASS atau skip.

## 1. Identitas dan artefak

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| `versionName` = tag rilis | `bash tools/verify_release_identity.sh --tag vX.Y.Z` | ya | keluaran perintah |
| `versionCode` naik dari rilis sebelumnya | skrip yang sama | ya | keluaran perintah |
| Tag menunjuk head `main` | `--require-main-head` | ya | keluaran perintah |
| APK untuk tiap ABI terbit | halaman rilis | ya (`publish-release`) | 3 nama aset |
| `SHA256SUMS.txt` cocok dengan APK | `sha256sum -c` | ya | keluaran perintah |
| APK bertanda tangan kunci rilis, bukan debug | langkah verifikasi `publish-release` | ya | run ID + langkah |
| Sidik jari sama dengan rilis sebelumnya | `python3 tools/cek_sidik_jari_apk.py --harap <anchor> app-release/*.apk` | ya | keluaran `OK` per APK |

## 2. Instalasi dan pembaruan di perangkat

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Pasang baru (fresh install) | perangkat/emulator | tidak | versi terbaca di Diagnostik |
| Perbarui dari rilis sebelumnya, data tetap | pasang menimpa | tidak | kredensial masih ada setelah update |
| Turun versi (downgrade) ditolak tanpa merusak data | `adb install -d` | tidak | pesan penolakan, aplikasi lama tetap jalan |
| Unduh dalam aplikasi lalu installer terbuka | alur "Unduh" | tidak | unduhan selesai + verifikasi lolos |
| Unduhan terputus | matikan jaringan saat unduh | tidak | unduhan batal, tidak ada APK parsial terpasang |
| Checksum salah | ganti `SHA256SUMS.txt` di cache | tidak | unduhan dibatalkan + pesan checksum |
| Penandatangan berbeda | APK uji dengan kunci lain | tidak | unduhan dibatalkan + pesan signer |
| `versionCode` APK tidak lebih tinggi | APK uji | tidak | unduhan dibatalkan |

## 3. Matriks perangkat

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| API 24, 29, 31, 35 | device-matrix `infra-test` | ya | run ID per API |
| `arm64-v8a`, `armeabi-v7a`, `x86_64` | build + pemasangan | sebagian | artifact + pemasangan |
| Proses dibunuh sistem lalu dipulihkan | uji manual | tidak | status tunnel dan UI pulih |
| RAM rendah / layar mati saat unduh | uji manual | tidak | unduhan batal atau lanjut tanpa crash |

## 4. Kondisi jaringan

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Wi-Fi dan data seluler | uji manual | tidak | cek pembaruan berhasil |
| Tanpa jaringan | mode pesawat | tidak | tidak ada crash; backoff naik |
| DNS gagal / captive portal | jaringan uji | tidak | gagal senyap, backoff naik |
| Di belakang VPN lain | VPN lain aktif saat aplikasi dibuka | tidak | cek tetap berjalan atau gagal senyap |
| GitHub membalas 403 (kuota) | simulasi respons | tidak | tidak ada crash; backoff naik |
| Jaringan lambat melewati timeout 5 detik | throttling | tidak | gagal senyap, tidak menggantung UI |
| IPv6-only | jaringan uji | tidak | cek berhasil atau gagal senyap |

## 5. Siklus hidup dan UI

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Rotasi layar tidak memicu permintaan baru | log jaringan / kode `createdFromState` | tidak | tidak ada request tambahan |
| Kembali dari layar lain | uji manual | tidak | tidak ada popup ganda |
| Popup saat tunnel DOWN dan IDLE | uji manual | tidak | popup tampil |
| Popup saat tunnel UP | uji manual | tidak | popup ditahan, muncul setelah putus |
| "Nanti" dihormati per sesi | uji manual | tidak | popup tidak muncul lagi di sesi itu |
| Dialog lain terbuka saat update tersedia | uji manual | tidak | popup diantrekan |
| Keystore tidak tersedia | perangkat tanpa keystore | tidak | dialog modal + aplikasi menutup |
| Pembaca layar (TalkBack) pada dialog pembaruan | uji manual bila ada waktu | tidak (opsional, **tidak memblokir**) | persen dibacakan tiap ~10% |

Baris bertanda **opsional** tidak memblokir rilis dan tidak dicatat sebagai risiko residual; nilainya untuk pengguna yang menjalankan pembaca layar, bukan untuk semua pengguna.

## 6. Keamanan dan kualitas otomatis

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Analisis kode | CodeQL | ya | run ID |
| Pemindaian sumber seluler | MobSFScan | ya | run ID |
| Keamanan workflow | actionlint + zizmor | ya | run ID |
| Dependensi berisiko tinggi | dependency review (**hanya event `pull_request`**; pada commit rilis berstatus `skipped` dan bukan bukti) | ya | run ID PR |
| Integrasi VPN/WARP nyata | `VPN integration (real Cloudflare)` pada SHA tag | ya | run ID + registrasi + handshake + route dual-stack + trace WARP IPv4/IPv6 + bukti DNS pcap |
| Konsistensi dokumen | `python3 .github/scripts/periksa-dokumen.py` | ya | `BERSIH` |
| Tes unit + instrumented | `infra-test` | ya | run ID + jumlah tes |
| Tidak ada kredensial di log/laporan | tinjauan manual | tidak | pernyataan SEC |

## 7. Aturan pelaporan

- Laporan rilis harus memuat tabel di atas dengan status `PASS`, `NOT RUN`, atau
  `GAGAL` beserta buktinya.
- `NOT RUN` pada baris **wajib** (bagian 1 dan 6) memblokir rilis.
- `NOT RUN` pada baris manual dicatat sebagai risiko residual di CHANGELOG.
