# Pengujian kebocoran VPN (tiga lapisan)

Dokumen ini menjelaskan cara menjalankan pengujian kebocoran Velum **tanpa**
mengandalkan HP maintainer, dan membedakan dengan tegas apa yang benar-benar
dijalankan dari apa yang belum.

> **Aturan status.** `PASS` hanya ditulis bila tes benar-benar dijalankan dan
> lolos. Tes yang belum dijalankan ditulis `NOT VERIFIED`, bukan `PASS`.
> Mock tidak pernah dihitung sebagai bukti jaringan nyata.

## 1. Lapisan

| Lapisan | Di mana | Apa yang dibuktikan | Status |
|---|---|---|---|
| **SIMULATION** | `tools/leak-lab/run.sh` (Linux netns, WireGuard kernel, nftables, tcpdump) | Konfigurasi WireGuard referensi (default route, DNS, kill switch) tidak bocor pada skenario IPv4/IPv6/DNS/kill switch/reconnect/pindah ISP. | **PASS 14/14** — lokal 2026-12-09 (kernel `6.8.0-1055-gke`) dan CI [`48225761384`](https://github.com/rollinkxx/velum/actions/runs/48225761384) (kernel `7.0.0-1020-azure`). |
| **EMULATOR + REAL NETWORK** | `.github/workflows/leak-emulator.yml` (GMD `atd31`, KVM) + `VpnRouteContractTest` | Aplikasi Android memasang default route IPv4+IPv6, resolver VPN sesuai konfigurasi WARP, IPv4 trace WARP, dan koneksi HTTPS yang dipaksa melalui alamat IPv6 Cloudflare juga menunjukkan WARP. | **NOT VERIFIED untuk revisi saat ini** — run [`48548944439`](https://github.com/rollinkxx/velum/actions/runs/48548944439) berakhir **cancelled** pada commit `e1d80672`; tidak ada hasil akhir yang dapat dipakai sebagai PASS. Run [`48231889724`](https://github.com/rollinkxx/velum/actions/runs/48231889724) adalah bukti historis untuk versi tes sebelumnya, sebelum pemeriksaan DNS canary dan IPv6 yang sekarang. Run main [`48229378375`](https://github.com/rollinkxx/velum/actions/runs/48229378375) sebelumnya **FAIL** (`ConnectException` ke `1.1.1.1:443`) karena tes tidak menunggu handshake; perbaikannya sudah ada, tetapi perlu dijalankan ulang pada HEAD PR. Instrumentasi biasa [`48225761446`](https://github.com/rollinkxx/velum/actions/runs/48225761446) 5 tes/0 gagal dengan kelas ini dikecualikan. |
| **REAL DEVICE** | `.github/workflows/leak-real.yml` (self-hosted `android-device`) | Perangkat fisik/OEM: route, DNS, dan perilaku VPNService pada perangkat nyata. | **NOT VERIFIED** (template; butuh runner berlabel `android-device`). |

### KVM

Sandbox agen tidak menyediakan `/dev/kvm`; karena itu lapisan emulator tidak dijalankan
di sana. Runner GitHub `ubuntu-24.04` menyediakan `/dev/kvm`, dan workflow
`instrumented.yml`/`leak-emulator.yml` memverifikasinya serta gagal keras bila tidak ada.
Lapisan SIMULATION tidak membutuhkan KVM.

## 2. SIMULATION — lab namespace

Topologi:

```
ns-client --c1-- ns-isp1 --i1v-- ns-vpn --vn-- ns-inet
     \--c2-- ns-isp2 --i2v--/
```

Semua memakai kernel nyata: WireGuard kernel, `nft`, `tcpdump`, server HTTP/DNS
IPv4+IPv6. Tidak ada mock.

### Tes dan artinya

| Tes | Arti |
|---|---|
| `control-ipv4-direct`, `control-dns-direct`, `control-ipv6-direct` | **Kontrol negatif**: tanpa VPN, kebocoran harus terlihat di pcap. Ini membuktikan detektor bisa gagal; tanpa kontrol, "0 kebocoran" tidak bermakna. |
| `vpn-ipv4-no-leak`, `vpn-ipv6-no-leak` | Dengan VPN: 0 paket data langsung di ISP; paket terlihat di sisi VPN dengan sumber `10.100.0.2`/`fd00:100::2`. |
| `vpn-dns-no-leak` | DNS lewat tunnel; 0 UDP 53 langsung di ISP. |
| `vpn-integrity` | 1 MiB melalui tunnel identik byte-per-byte. |
| `vpn-ping-ipv4`, `vpn-ping-ipv6` | Routing ICMP dual-stack melalui tunnel. |
| `killswitch-blocks` | Tunnel mati + kill switch: HTTP gagal dan 0 paket data keluar ISP. |
| `reconnect-restores` | Tunnel hidup lagi: handshake baru + HTTP 200. |
| `network-switch` | Pindah ISP (Wi-Fi → seluler): endpoint baru, trafik lewat ISP2, 0 kebocoran. |
| `wireguard-config` | AllowedIPs `0.0.0.0/0, ::/0`, keepalive 5 dtk, default IPv4+IPv6 via `wg0`. |

### Menjalankan lokal

```sh
sudo tools/leak-lab/run.sh
```

Kebutuhan: `ip`, `wg`, `nft`, `tcpdump`, `curl`, `python3`, `ping`, `flock`.
Hasil di `build/leak-lab/`:

- `summary.md` — tabel PASS/FAIL.
- `results.json` — mesin-baca.
- `pcap/*.pcap` — bukti paket (lihat daftar di akhir ringkasan).
- `inet.log` — alamat klien yang dilihat server HTTP/DNS.
- `routes-*.txt`, `wg-*.txt`, `ping4.log`, `ping6.log`.

Diagnosis: `sudo KEEP=1 tools/leak-lab/run.sh` mempertahankan namespace.
Lab memakai lock `/tmp/velum-leak-lab.lock`; dua run paralel dilarang karena
keduanya menghapus namespace yang sama.

### Batas lapisan ini

Lab membuktikan **konfigurasi WireGuard referensi** (bentuk yang sama dengan
yang diharapkan dari aplikasi: AllowedIPs penuh, DNS melalui tunnel, kill
switch). Lab **tidak** menjalankan aplikasi Android dan tidak membuktikan
VpnService/OEM. Itu tugas lapisan emulator/perangkat.

## 3. EMULATOR + REAL NETWORK

Workflow: `.github/workflows/leak-emulator.yml` (manual + harian 03:00 UTC).
Tes: `app/src/androidTest/.../VpnRouteContractTest.kt`.

- Workflow ini menjalankan **hanya kelas** `VpnRouteContractTest`
  (`class=...`); workflow instrumentasi biasa mengecualikannya (`notClass=...`),
  jadi tes tidak pernah muncul sebagai PASS di run biasa.
- Tes menyalakan VPN lewat UI, menunggu `Tunnel.State.UP` (90 dtk), lalu:
  - `ip route show table all` harus memuat default IPv4 via `tun*`/`wg*`;
  - `ip -6 route show table all` harus memuat default IPv6 via `tun*`/`wg*`;
  - active network harus bertipe VPN dan `LinkProperties` harus memuat DNS WARP `1.1.1.1` serta `1.0.0.1`;
  - kueri DNS canary UDP ke `1.1.1.1:53` harus menerima respons dan nama canary tidak boleh terlihat sebagai cleartext UDP/53 pada egress host runner (pcap);
  - `VelumApi.fetchTrace()` melalui IPv4 harus `warp=on`/`plus`;
  - nama Cloudflare di-resolve, kemudian koneksi TLS dibuat ke AAAA IPv6 tertentu (bukan Happy Eyeballs); trace IPv6 juga harus `warp=on`/`plus`.
- **Batas bukti DNS:** packet capture ini menguji satu kueri canary unik yang dibuat oleh aplikasi ke resolver `1.1.1.1:53`; nama itu tidak boleh muncul pada paket DNS cleartext yang keluar dari runner. Ini bukti untuk kueri canary pada emulator/runner tersebut, bukan jaminan universal untuk semua aplikasi, semua resolver, atau semua perangkat fisik/OEM.
- Ini memakai Cloudflare WARP **nyata**; bila registrasi/jaringan gagal, tes
  gagal (tidak dipalsukan menjadi PASS).
- Tes menunggu handshake WireGuard (`latestHandshakeMs > 0`) sebelum trace, lalu
  mencoba trace hingga 5 kali; `Tunnel.State.UP` saja tidak cukup.
- Bukti run: [`48231889724`](https://github.com/rollinkxx/velum/actions/runs/48231889724),
  artifact `leak-emulator-reports`; XML `TEST-atd31.xml` mencatat
  `VpnRouteContractTest.vpnRoutesAndRealWarpTrace` **PASS** (1 tes, 0 gagal).
  Run instrumentasi biasa [`48225761446`](https://github.com/rollinkxx/velum/actions/runs/48225761446)
  menjalankan 5 tes dan **tidak** memuat kelas ini.
- Run [`48229378375`](https://github.com/rollinkxx/velum/actions/runs/48229378375) di
  `main` gagal karena tes melakukan trace sebelum handshake; perbaikan menunggu
  `latestHandshakeMs > 0` dan retry trace. Kegagalan itu bukan kebocoran aplikasi.
- DNS leak dan kill switch **tidak** diklaim di lapisan ini; keduanya ada di
  lapisan SIMULATION.

Menjalankan: GitHub → Actions → `leak-emulator` → Run workflow. Laporan di
artifact `leak-emulator-reports`.

## 4. REAL DEVICE

Workflow: `.github/workflows/leak-real.yml` (manual, `runs-on: [self-hosted,
android-device]`). Workflow ini merekam model/versi Android, `ip route`,
`ip -6 route`, dan `dumpsys connectivity` dari perangkat. Statusnya
**NOT VERIFIED** karena tidak ada runner berlabel itu di repo ini. Jangan
mengklaim lulus sebelum dijalankan.

## 5. Biaya

Semua lapisan memakai **GitHub-hosted runner gratis untuk repo publik**
(`ubuntu-24.04`) dan perangkat/emulator yang sudah ada. Tidak ada layanan cloud
berbayar yang dipakai. Bila suatu saat butuh VM dengan nested virtualization
di luar GitHub Actions, biayanya harus dilaporkan dan disetujui lebih dulu.

## 6. Regresi

- `leak-lab.yml`: berjalan pada PR/push yang menyentuh `tools/leak-lab/**`;
  run terverifikasi: [`48225761384`](https://github.com/rollinkxx/velum/actions/runs/48225761384)
  (artifact `leak-lab-simulation-evidence`, 14/14 PASS).
- `leak-emulator.yml`: harian + manual; bukan gate PR karena bergantung pada
  Cloudflare.
- `VpnRouteContractTest` **dikecualikan** dari instrumentasi biasa (`notClass`),
  bukan di-skip dan bukan PASS. Status PASS berasal dari run `leak-emulator`
  yang benar-benar menjalankannya.

## 7. Perbaikan kode aplikasi

Lab ini **tidak** menemukan kebocoran pada kode aplikasi karena ia menguji
konfigurasi referensi, bukan aplikasi. Bila lapisan emulator menemukan route
yang hilang, perbaikannya harus disertai bukti dari workflow tersebut; jangan
mengubah arsitektur aplikasi tanpa alasan teknis.
