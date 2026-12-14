> **Kebijakan Velum 1.0.3:** koneksi WireGuard hanya menggunakan UDP 2408.
> Tidak ada fallback ke port alternatif. Bila handshake ke host utama gagal, Velum
> masih dapat mencoba host ingress Cloudflare lain yang tervalidasi, tetapi endpoint
> kandidat tetap menggunakan UDP 2408. Endpoint tersimpan dari versi lama dinormalisasi
> sebelum tunnel dibangun; kegagalan pada 2408 ditampilkan sebagai kegagalan koneksi.

# Kontrak endpoint dan alur koneksi Velum

Tanggal pemeriksaan: 14 Desember 2026

## Ringkasan

Velum adalah klien konsumen WARP yang membangun tunnel WireGuard melalui Android VpnService. Dua jalur yang harus dibedakan:

1. Jalur HTTPS untuk registrasi perangkat dan penerimaan konfigurasi peer.
2. Jalur UDP WireGuard untuk membangun tunnel dan membawa trafik pengguna.

Keduanya mempunyai endpoint dan bukti keberhasilan yang berbeda. HTTP 200 pada registrasi bukan bukti tunnel bekerja, dan status Tunnel.State.UP bukan bukti handshake baru berhasil.

## 1. API registrasi konsumen

Kode Velum menggunakan host api.cloudflareclient.com dengan pola path versi klien seperti /v0a3837/reg dan operasi /reg/{device-id}. Profil yang dicoba dikumpulkan di VelumUpstream; setiap profil memasangkan versi path, header CF-Client-Version, dan User-Agent. Percobaan ulang profil hanya dilakukan untuk respons penolakan klien yang dipilih, bukan untuk kegagalan jaringan, HTTP 429, atau kesalahan server umum.

PENTING: endpoint /v0a.../reg merupakan jalur registrasi konsumen yang diamati dari implementasi klien WARP, bukan API developer publik yang didokumentasikan dengan jaminan kompatibilitas. Dokumentasi Cloudflare Zero Trust menyediakan API registrasi/perangkat administratif yang berbeda. Karena itu, angka versi/header tidak boleh dianggap selalu benar hanya berdasarkan komentar atau unit test. Registrasi dan handshake pada jaringan nyata harus diuji kembali sebelum setiap rilis.

Rujukan resmi:
- Cloudflare API Zero Trust: https://developers.cloudflare.com/api/resources/zero_trust/
- Cloudflare One Client firewall: https://developers.cloudflare.com/cloudflare-one/team-and-resources/devices/cloudflare-one-client/deployment/firewall/

## 1A. Perbedaan API konsumen dan API Cloudflare One resmi

Dokumentasi firewall Cloudflare One yang diperbarui 28 Oktober 2026 menerangkan
jalur orchestration HTTPS untuk **Cloudflare One Client yang dikelola organisasi**:
IP API IPv4 `162.159.137.105` dan `162.159.138.105`, IPv6
`2606:4700:7::a29f:8969` dan `2606:4700:7::a29f:8a69`; SNI
`api.devices.cloudflare.com` untuk versi client 2026.6.0 ke atas, sedangkan versi
lebih lama memakai `zero-trust-client.cloudflareclient.com` dan
`notifications.cloudflareclient.com`. Ini adalah jalur orchestration untuk
produk Cloudflare One; **jangan menggantinya secara otomatis** dengan API
registrasi konsumen `/v0a.../reg` yang dipakai Velum. Keduanya bukan endpoint
yang dapat dipertukarkan tanpa perubahan protokol autentikasi/registrasi.

Dokumentasi resmi yang sama membedakan ingress WireGuard organisasi
(`162.159.193.0/24`, `2606:4700:100::/48`) dan port UDP 2408 dengan fallback
500/1701/4500, dari alamat konsumen `162.159.192.0/24` yang dapat terlihat
sebelum pengguna masuk ke organisasi Zero Trust. Karena Velum adalah klien
konsumen WARP, rentang `162.159.192.0/24` relevan bagi jalur konsumen; jangan
menyimpulkan bahwa seluruh rentang konsumen adalah endpoint Cloudflare One
untuk perangkat organisasi. Sumber: Cloudflare, *Cloudflare One Client with
firewall*, diperbarui 28 Oktober 2026:
https://developers.cloudflare.com/cloudflare-one/team-and-resources/devices/cloudflare-one-client/deployment/firewall/

## 2. Konfigurasi peer dan endpoint WireGuard

Pada registrasi, Velum mengirim public key dari keypair yang dibuat lokal. Respons yang dipakai harus berisi identitas perangkat, bearer token, alamat interface, public key peer, dan endpoint peer yang valid. Private key tetap berada di perangkat dan disimpan melalui penyimpanan terenkripsi Android.

Velum memprioritaskan endpoint IPv4 dari respons peer bila alamat tersebut valid dan routable; bila tidak tersedia, aplikasi menormalisasi endpoint host. Endpoint yang dikembalikan layanan menjadi sumber konfigurasi awal. Daftar anycast, DNS-over-HTTPS, dan pengukuran RTT hanya berperan sebagai fallback atau pemeringkatan kandidat, bukan pengganti validasi kriptografis peer.

Cloudflare mendokumentasikan UDP 2408 sebagai port ingress WireGuard utama, serta UDP 500, 1701, dan 4500 sebagai port alternatif Cloudflare One Client. **Velum 1.0.3 hanya menggunakan UDP 2408**: daftar dan percobaan port alternatif tidak menjadi bagian dari state machine aplikasi. Bila handshake ke host saat ini gagal, Velum dapat memeriksa host ingress lain yang diizinkan, tetapi seluruh endpoint pengganti tetap dipasang pada UDP 2408. Dokumentasi yang sama membedakan rentang ingress Cloudflare One IPv4 162.159.193.0/24 dan IPv6 2606:4700:100::/48. Untuk pengguna yang belum masuk ke organisasi Cloudflare One, dokumen itu mencatat rentang IPv4 konsumen 162.159.192.0/24. Rentang tersebut tidak boleh dicampuradukkan sebagai satu kumpulan universal untuk semua tipe akun WARP.

Alamat engage.cloudflareclient.com merupakan endpoint konektivitas yang juga didokumentasikan Cloudflare. Namun, keputusan endpoint aktual tetap harus mengikuti konfigurasi peer dan handshake yang berhasil, bukan semata-mata hasil DNS atau probe TCP.

## 3. Alur koneksi yang harus terjadi

1. Pengguna menekan Sambung dan memberikan izin Android VpnService bila diminta.
2. Bila belum ada registrasi, Velum membuat keypair WireGuard lokal dan mendaftarkan public key melalui API konsumen WARP.
3. Respons registrasi divalidasi. Data yang tidak lengkap atau endpoint tidak valid harus menyebabkan operasi berhenti dengan error yang jelas.
4. Kredensial dan konfigurasi disimpan secara atomik di penyimpanan terenkripsi Android.
5. Endpoint probe boleh mengurutkan kandidat berdasarkan RTT TCP, tetapi probe TCP 443 tidak membuktikan UDP WireGuard dapat lewat.
6. GoBackend membangun interface VPN, default route IPv4 dan IPv6, resolver DNS, dan peer dengan public key hasil registrasi.
7. Velum menunggu handshake WireGuard baru. Handshake yang lama tidak boleh mengesahkan sesi baru; status UP saja juga tidak cukup.
8. Bila handshake gagal, state machine dapat mencoba fallback port/host yang dibatasi dan harus memverifikasi handshake untuk setiap kandidat.
9. UI hanya menampilkan status tersambung sesudah handshake yang sesuai sesi baru terbukti.

## 4. Bukti integrasi yang diwajibkan

Workflow VPN integration (real Cloudflare) menguji aplikasi Android pada emulator GitHub Actions dengan jaringan Cloudflare nyata. PASS hanya diberikan jika semua kondisi berikut terpenuhi:

- Registrasi WARP benar-benar berhasil dan kredensial perangkat tersimpan.
- Handshake WireGuard terjadi sesudah waktu mulai sesi.
- Default route IPv4 dan IPv6 mengarah melalui interface VPN.
- Active network Android bertipe TRANSPORT_VPN dan resolver DNS VPN sesuai konfigurasi.
- Trace Cloudflare IPv4 dan IPv6 masing-masing menunjukkan warp=on atau warp=plus.
- Query DNS canary dari aplikasi memperoleh respons.
- Packet capture host melihat query kontrol DNS yang sengaja dikirim sebelum uji VPN, dan tidak melihat nama canary dari emulator pada egress UDP/53 langsung.

Kontrol positif DNS adalah syarat penting: pcap kosong tanpa query kontrol yang terlihat bukan bukti tidak ada kebocoran. Pengujian ini tetap bukan pengganti pengujian perangkat fisik dan OEM; status tersebut harus dicatat terpisah sampai perangkat nyata diuji.

## 5. Batasan klaim

- API registrasi konsumen WARP bukan kontrak developer publik yang dijamin stabil.
- Pengukuran TCP RTT bukan verifikasi konektivitas WireGuard UDP.
- Trace WARP membuktikan egress aplikasi penguji pada sesi dan jaringan yang diuji, bukan jaminan semua aplikasi, semua resolver, semua kondisi jaringan, atau semua perangkat.
- Hasil emulator tidak membuktikan perilaku semua OEM, Doze, perpindahan Wi-Fi/seluler, maupun perangkat fisik.
- Pengujian yang tidak dijalankan, ter-skip, atau gagal tidak boleh dilaporkan sebagai PASS.
