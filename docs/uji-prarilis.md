# Matriks pengujian pra-rilis Velum

Matriks ini berlaku untuk aplikasi minimal Velum saat ini: satu layar Sambung/Putuskan
dan tunnel Cloudflare WARP/WireGuard. Baris yang tidak dijalankan harus dicatat sebagai
NOT RUN, bukan PASS. Bukti wajib terikat pada commit SHA yang akan dirilis.

## 1. Identitas dan artefak

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| versionName sama dengan tag vX.Y.Z | tools/verify_release_identity.sh --tag vX.Y.Z | ya | keluaran perintah |
| versionCode naik dari rilis sebelumnya | skrip identitas rilis | ya | keluaran perintah |
| Tag berada pada riwayat main | tools/verify_release_identity.sh | ya | commit SHA |
| APK rilis tersedia untuk ABI yang dikonfigurasi | build release | ya | daftar nama APK |
| APK lolos pemeriksaan tanda tangan | apksigner verify --print-certs | ya | run ID + fingerprint |
| Fingerprint sama dengan rilis publik sebelumnya | publish-release workflow | ya | run ID + fingerprint pembanding |
| SHA256SUMS cocok dengan aset APK | sha256sum -c SHA256SUMS.txt | ya | keluaran perintah |

## 2. Instalasi dan pembaruan aplikasi

Velum v1.0.0 menghapus updater dalam aplikasi. Pembaruan dilakukan melalui GitHub
Releases dan installer Android; pengujian dialog/unduh otomatis versi sebelumnya
tidak lagi berlaku.

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Fresh install APK bertanda tangan | pasang pada emulator/perangkat | sebagian | aplikasi terbuka, versi/package benar |
| Upgrade dari rilis Velum sebelumnya | pasang APK baru di atas versi lama | manual | instalasi berhasil dan kredensial masih terbaca |
| APK dengan signer berbeda ditolak sebagai update | coba pasang APK uji berbeda signer | manual | Android menolak update, aplikasi lama tetap ada |
| Downgrade versionCode ditolak | adb install -d | manual | instalasi ditolak |
| APK sesuai ABI tersedia | periksa artifact build | ya | APK arm64-v8a, armeabi-v7a, x86_64 |

## 3. VPN inti — jaringan Cloudflare nyata (pemblokir rilis)

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Registrasi konsumen WARP benar-benar diterima | VPN integration (real Cloudflare) | ya | run sukses pada SHA tag |
| Handshake WireGuard baru setelah awal sesi | VpnIntegrationTest | ya | latestHandshakeMs lebih baru dari waktu mulai |
| Default route IPv4 melalui interface VPN | inspeksi route emulator | ya | output ip route |
| Default route IPv6 melalui interface VPN | inspeksi route emulator | ya | output ip -6 route |
| Active network bertipe VPN dan DNS sesuai | ConnectivityManager/LinkProperties | ya | TRANSPORT_VPN + DNS 1.1.1.1/1.0.0.1 |
| Egress IPv4 aktif WARP | Cloudflare cdn-cgi/trace | ya | warp=on atau warp=plus |
| Egress IPv6 aktif WARP | trace melalui alamat IPv6 khusus | ya | warp=on atau warp=plus |
| DNS canary tidak keluar langsung via UDP/53 | packet capture host | ya | kontrol positif terlihat dan canary emulator tidak terlihat (DoH/TCP DNS belum dicakup) |

Rilis diblokir bila workflow VPN integration (real Cloudflare) tidak lulus pada
SHA tag yang sama. Registrasi ditolak, handshake gagal, route hilang, trace tidak
menunjukkan WARP, kontrol pcap tidak terlihat, atau canary ditemukan pada egress
langsung harus dilaporkan sebagai GAGAL. Tidak boleh di-skip menjadi PASS.

## 4. Kompatibilitas dan kondisi jaringan

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| API 24, 29, 35 | device-matrix | ya | run ID dan hasil per API |
| ABI arm64-v8a, armeabi-v7a, x86_64 | build release | ya | artifact per ABI |
| Wi-Fi pada emulator | VPN integration | ya | registrasi, handshake, trace |
| Kondisi jaringan (airplane, Wi-Fi off/on, latensi netem terverifikasi) | VPN network conditions | ya | run sukses tanpa SKIP pada SHA tag |
| Doze emulator (deviceidle force-idle) | VPN network conditions | ya | tunnel tetap UP; run sukses tanpa SKIP |
| IPv4 dan IPv6 | VPN integration | ya | route dan trace dual-stack |
| Tanpa konektivitas internet | uji perangkat manual | tidak | UI tidak crash; tunnel gagal dengan pesan yang sesuai |
| UDP 2408 terblokir | jaringan/firewall uji | tidak | fallback port, handshake baru, atau gagal jelas |
| IPv6 tidak tersedia | jaringan IPv4-only | tidak | koneksi tidak menggantung; IPv4 tetap berfungsi |
| Pindah Wi-Fi ke data seluler | perangkat fisik | tidak | tunnel pulih atau status gagal jelas |
| Captive portal / DNS gagal | jaringan uji | tidak | tidak salah menyatakan WARP aktif |
| Doze, layar mati, proses dibunuh sistem | perangkat fisik | tidak | status dan pemulihan diverifikasi |
| OEM berbeda | perangkat fisik | tidak | model, versi Android, hasil dicatat |

Hasil emulator tidak membuktikan seluruh perilaku OEM atau kondisi radio seluler.
Semua skenario manual yang belum dijalankan tetap menjadi risiko residual.

## 5. Siklus hidup dan UI

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Layar awal menunjukkan status tidak tersambung | MainActivityLayoutTest | ya | hasil instrumentasi |
| Hanya ada satu tombol aksi | MainActivityLayoutTest | ya | hasil instrumentasi |
| Tap Sambung meminta izin VPN dan menjalankan koneksi | VPN integration | ya | run sukses |
| Tap Putuskan menurunkan tunnel dan menghapus route VPN | perangkat/emulator | sebagian | state DOWN dan route tidak lagi via VPN |
| Batal saat proses koneksi | perangkat/emulator | manual | tidak ada tunnel yang hidup setelah batal |
| Rotasi layar saat tersambung | perangkat/emulator | manual | koneksi tidak terputus/berubah tak sengaja |
| TalkBack membaca status dan tombol | perangkat fisik | manual | hasil aksesibilitas |
| Dashboard UI | MainActivityLayoutTest dan pemeriksaan perangkat | ya/sebagian | portrait tetap tanpa scroll, pill status non-klik, satu aksi lebar di bawah, kartu live/total, nilai kecepatan/total |
| Statistik sesi | VelumTrafficAccumulatorTest dan perangkat | ya/sebagian | total reset saat sesi baru; nilai tidak tersedia ditampilkan sebagai — |
| Setel ulang koneksi | manual (tombol di layar) | tidak | tunnel turun, registrasi/endpoint manual/pengecualian terhapus, daftar ulang berhasil |
| Always-on VPN sistem | manual (Settings + perangkat) | tidak | service dimulai sistem, handshake baru terjadi, tidak ada klaim aman sebelum verifikasi |

## 6. Keamanan dan kualitas otomatis

| Kondisi | Cara verifikasi | Otomatis | Bukti wajib |
|---|---|---|---|
| Unit test | build workflow | ya | run ID + jumlah tes |
| Build debug dan preview R8 | build workflow | ya | run ID |
| Lint | build workflow | ya | run ID |
| Android instrumentation umum | Android tests (infrastructure) | ya | run ID + jumlah tes |
| Integrasi WARP nyata | VPN integration (real Cloudflare) | ya | run ID pada SHA tag |
| Provenance AAR WireGuard | WireGuard AAR provenance | ya | run ID; tiga class patched identik byte-for-byte |
| Analisis kode | CodeQL | ya | run ID |
| Pemindaian sumber seluler | MobSFScan | ya | run ID |
| Keamanan workflow | actionlint + zizmor | ya | run ID |
| Tinjauan rahasia pada log/laporan | tinjauan manual | tidak | pernyataan reviewer |

## 7. Aturan pelaporan

- Setiap bukti harus mencantumkan commit SHA dan run ID.
- Keempat workflow wajib — Android tests (infrastructure), VPN integration
  (real Cloudflare), VPN network conditions, dan WireGuard AAR provenance — harus
  sukses pada SHA tag yang sama sebelum rilis.
- NOT RUN pada baris wajib bagian 1, 3, dan 6 memblokir rilis.
- NOT RUN pada baris manual bagian 2, 4, dan 5 dicatat sebagai risiko residual.
- Jangan menggunakan hasil leak-emulator/leak-lab versi sebelum v1.0.0 sebagai
  bukti untuk commit aplikasi saat ini; workflow tersebut sudah dihapus.
