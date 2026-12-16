> **Status untuk kode saat ini (v1.0.0 dan sesudahnya):** bagian-bagian di bawah
> merupakan dokumentasi historis untuk versi sebelum refaktor v1.0.0. Workflow
> leak-emulator, leak-lab, dan leak-real telah dihapus pada perubahan v1.0.0;
> hasil PASS historisnya tidak boleh dianggap sebagai bukti untuk commit saat ini.
> Verifikasi VPN yang aktif sekarang adalah
> `.github/workflows/vpn-integration.yml` (**VPN integration (real Cloudflare)**).
> Workflow tersebut menguji registrasi WARP, handshake WireGuard baru, route
> IPv4/IPv6, DNS, trace WARP IPv4/IPv6, serta DNS canary dengan kontrol positif
> packet capture. Ia belum menguji kill switch/Always-on, seluruh jenis kebocoran
> DNS pada semua aplikasi, handover jaringan, atau perangkat OEM/fisik.
> Lihat [matriks pra-rilis](uji-prarilis.md) dan
> [kontrak endpoint](endpoint-connection-contract.md) untuk status terkini.
>
> Klaim lapisan SIMULATION 14/14 dan emulator dari versi lama hanya berlaku pada
> commit/run historis yang disebutkan di bawah; jangan menggunakannya untuk
> menandai pengujian pada SHA baru sebagai PASS.

> **Catatan 2026-12-16:** §3b (`JalurLangsungTest`) juga sudah dihapus. Penggantinya
> adalah `VelumAarProvenanceTest` (checksum AAR) dan VPN integration nyata. Bagian 3,
> 4, dan 6 di bawah dipertahankan hanya sebagai arsip historis.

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
| **EMULATOR + REAL NETWORK** | `.github/workflows/leak-emulator.yml` (AVD API 31, KVM) + `VpnRouteContractTest` + `AlwaysOnLockdownTest` | Route IPv4/IPv6 dan resolver DNS WARP; egress WARP nyata; disconnect dan pemeriksaan route; pemulihan jalur `BootReceiver` dengan handshake WARP; Always-on/lockdown Android dengan probe dari UID androidTest terpisah. | **PASS** pada `5323ad4` (rilis `v0.1.25`) — run [`49097159140`](https://github.com/rollinkxx/velum/actions/runs/49097159140). Riwayat: PASS pada `40ba5ad` — run [`48973138274`](https://github.com/rollinkxx/velum/actions/runs/48973138274), setelah `VpnRouteContractTest`, `AlwaysOnLockdownTest`, dan `TestSupport` berubah. Klaim lama "kode tes tidak berubah setelah `8660ba5`" **dicabut** (temuan `AUD-WIN-001`). Bukti: `TEST-test(AVD) - 12.xml` dan `alwayson-results.xml` di artifact `leak-emulator-reports`. |
| **REAL DEVICE** | `.github/workflows/leak-real.yml` (self-hosted `android-device`) | Perangkat fisik/OEM: route, DNS, dan perilaku VPNService pada perangkat nyata. | **NOT VERIFIED** (template; butuh runner berlabel `android-device`). |

### KVM

Sandbox agen tidak menyediakan `/dev/kvm`; karena itu lapisan emulator tidak dijalankan
di sana. Runner GitHub `ubuntu-24.04` menyediakan `/dev/kvm`, dan workflow
`instrumented.yml`, `device-matrix.yml`, dan `vpn-integration.yml` memverifikasinya serta gagal keras bila tidak ada.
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

## 3. EMULATOR + REAL NETWORK (historis — workflow tidak ada di HEAD)

Workflow: `.github/workflows/leak-emulator.yml` (manual + harian 03:00 UTC + PR
yang menyentuh `app/src/androidTest/**`, workflow ini, atau skrip post-nya).
Tes: `app/src/androidTest/.../VpnRouteContractTest.kt` dan
`app/src/androidTest/.../AlwaysOnLockdownTest.kt`.

- Pada PR, `paths` GitHub menilai diff kumulatif PR. Job `changes` memeriksa
  diff push terbaru (`github.event.before..after`): push dokumen tidak
  menjalankan job emulator, sedangkan push yang menyentuh
  `app/src/androidTest/**`, workflow ini, atau `tools/leak-emulator-post.sh`
  tetap menjalankannya. Push ke `main` yang mengubah `version.properties`
  selalu menjalankan emulator agar gate `publish-release` pada commit tag
  terpenuhi; `workflow_dispatch` tetap tersedia untuk commit tag yang belum
  punya run. Concurrency dibatasi pada job emulator, sehingga push dokumen
  tidak membatalkan emulator yang sedang berjalan.

- Workflow ini menjalankan `AlwaysOnLockdownTest` lebih dulu dalam invocation
  instrumentasi terpisah, lalu `am force-stop` aplikasi, lalu
  `VpnRouteContractTest`. Pemisahan ini penting karena Android membaca secure
  setting Always-on saat `VpnService` dibuat.
- Workflow instrumentasi biasa mengecualikan `VpnRouteContractTest` lewat
  `notClass`; `AlwaysOnLockdownTest` di-skip oleh assumption `velumLeak=true`
  (XML mencatat assumption failure, bukan kegagalan tes). Keduanya tidak pernah
  muncul sebagai PASS di run biasa.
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
- **Sebelum perbaikan, pada head `ecabd409` (2026-12-11): NOT VERIFIED.** Run
  [`48690284475`](https://github.com/rollinkxx/velum/actions/runs/48690284475)
  menjalankan 3 tes dan **3 gagal**: handshake WireGuard timeout (dua tes) dan
  VpnService tidak mengamati Always-on/lockdown (satu tes). Kegagalan itu belum
  membuktikan kebocoran; ia membuktikan klaim PASS belum boleh ditulis. Status
  PASS setelah perbaikan ada di tabel atas (commit `8660ba5`).
- Run commit `d80c946` [`48811936449`](https://github.com/rollinkxx/velum/actions/runs/48811936449)
  juga **PASS pada percobaan pertama**: `VpnRouteContractTest` 2/2,
  `AlwaysOnLockdownTest` 1/1, 0 gagal, 0 skip. Commit setelahnya hanya mengubah
  dokumen/workflow, bukan kode tes.
- Run `main` [`48603649538`](https://github.com/rollinkxx/velum/actions/runs/48603649538)
  pada `7d1d7d0` mencatat `vpnRoutesAndRealWarpTrace` **PASS** (1 tes, 0 gagal)
  untuk versi tes sebelum perluasan IPv6/DNS/disconnect/lockdown.
- Run lama [`48231889724`](https://github.com/rollinkxx/velum/actions/runs/48231889724)
  adalah bukti historis untuk versi tes lama; ia **tidak** membuktikan klaim
  IPv6/DNS/disconnect/boot/lockdown yang ditambahkan kemudian.
- DNS leak dan kill switch **tidak** diklaim di lapisan ini; keduanya ada di
  lapisan SIMULATION.

Menjalankan: GitHub → Actions → `leak-emulator` → Run workflow. Laporan di
artifact `leak-emulator-reports`.

## 3b. STATIS (unit test, tanpa perangkat)

`app/src/test/java/com/rollinkxx/velum/JalurLangsungTest.kt` menjaga agar tidak
ada jalur jaringan langsung baru di luar tunnel. Tes memindai seluruh
`app/src/main` (semua subdirektori, berkas `.kt` dan `.java`), mengabaikan baris
`import` dan komentar, lalu gagal bila menemukan `java.net.Socket`,
`DatagramSocket`, `SocketChannel`, `HttpURLConnection`/`HttpsURLConnection`
(kecuali konstanta `HTTP_*`), `HttpClient`, `URL(`, `okhttp3.`, `WebView`,
`setJavaScriptEnabled`, atau `RTCPeerConnection` pada berkas yang tidak terdaftar.

Berkas yang diizinkan beserta alasannya:

| Berkas | Alasan |
|---|---|
| `UpdateDownloader.kt` | unduh APK pembaruan dari GitHub lewat HTTPS |
| `VelumApi.kt` | registrasi WARP harus terjadi sebelum tunnel aktif |
| `EndpointProbe.kt` | probe konektivitas sebelum tunnel dibentuk |
| `UpdateUrlPolicy.kt` | validasi URL dan kebijakan redirect unduhan pembaruan |

Tes kedua memastikan tidak ada `WebView` sama sekali di `app/src/main`. Ini
menutup lapisan "WebRTC/lokal" pada tingkat statis; pembuktian runtime tetap
`NOT RUN` sampai ada uji perangkat. Split tunneling (`VelumTunnel.kt:350`,
`excludeApplications`) adalah bypass yang disengaja oleh pengguna, bukan
kebocoran.

## 4. REAL DEVICE (historis — workflow tidak ada di HEAD)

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

## 6. Regresi (historis — jangan dipakai sebagai gate)

- `leak-lab.yml`: berjalan pada PR/push yang menyentuh `tools/leak-lab/**`;
  run terverifikasi: [`48225761384`](https://github.com/rollinkxx/velum/actions/runs/48225761384)
  (artifact `leak-lab-simulation-evidence`, 14/14 PASS).
- `leak-emulator.yml`: harian + manual + PR; bukan gate merge wajib karena
  bergantung pada Cloudflare, tetapi menjadi gate rilis (`publish-release`).
- `VpnRouteContractTest` **dikecualikan** dari instrumentasi biasa (`notClass`);
  `AlwaysOnLockdownTest` di-skip oleh assumption `velumLeak=true` (XML mencatat
  assumption failure, bukan kegagalan tes). Keduanya bukan PASS di run biasa;
  status PASS berasal dari run `leak-emulator` yang benar-benar menjalankannya.

## 7. Perbaikan kode aplikasi

Lab ini **tidak** menemukan kebocoran pada kode aplikasi karena ia menguji
konfigurasi referensi, bukan aplikasi. Bila lapisan emulator menemukan route
yang hilang, perbaikannya harus disertai bukti dari workflow tersebut; jangan
mengubah arsitektur aplikasi tanpa alasan teknis.


## Cakupan tambahan pada revisi PR #71

- Disconnect dijalankan melalui UI aplikasi. Tes menunggu keadaan tunnel DOWN, memo `wasUp=false`, monitor reconnect berhenti, default route IPv4/IPv6 tidak lagi menunjuk interface tunnel, dan active network tidak lagi bertipe VPN.
- Boot recovery mengirim broadcast `BOOT_COMPLETED` melalui `su 0 am broadcast` (root) setelah kredensial WARP tersimpan. Tes menunggu rekaman `BOOT_OK` dan handshake WARP. `BOOT_COMPLETED` adalah protected broadcast; skrip mengirimnya lewat `su 0` pada userdebug image. Jika image tidak menyediakan root, skenario ini di-skip dan tetap **NOT VERIFIED**, bukan PASS. Ini menguji penerima broadcast dan pemulihan koneksi, **bukan reboot fisik penuh**.
- `AlwaysOnLockdownTest` berjalan dalam invocation terpisah. APK debug aplikasi diprovisikan sebagai Device Owner pada emulator sekali pakai; receiver DPC debug mengatur Always-on + lockdown lewat `DevicePolicyManager.setAlwaysOnVpnPackage`. Probe TCP dijalankan dari receiver di APK androidTest yang UID-nya terpisah. Koneksi harus berhasil ketika VPN aktif lalu terblokir setelah komponen VpnService dinonaktifkan.
- Tidak ada komponen admin atau service pengujian di APK produksi; seluruh helper berada di source set `androidTest`.
- Handover jaringan Wi-Fi/seluler yang benar-benar berpindah, flapping berulang, Doze, reboot penuh, dan kompatibilitas OEM tetap **NOT VERIFIED**. Tes keputusan dan simulasi Linux tidak menggantikan pengujian itu.


Catatan implementasi UID: probe lockdown dijalankan oleh `VelumTestCommandReceiver` di APK androidTest. Receiver itu berjalan pada UID APK tes, terpisah dari aplikasi target, sehingga tidak memperoleh pengecualian paket VPN. Proses instrumentasi sendiri berjalan sebagai UID aplikasi target (Device Owner), jadi DPC dikerjakan oleh kode tes di UID aplikasi, bukan oleh probe.
