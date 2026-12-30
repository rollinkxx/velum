# Audit Stabilitas Koneksi Velum — 2026-12-30

Audit forensik terfokus pada **stabilitas koneksi**, dijalankan pada emulator Android
di GitHub Actions. Semua angka di bawah berasal dari logcat yang dipancarkan tes
(`VelumAudit`), bukan dari pembacaan kode saja.

- Komit yang diuji: `b111b5d` (branch `audit/stabilitas-2026-12-30`).
- Workflow: `.github/workflows/vpn-stability-audit.yml` (bukan gate rilis).
- Run final: [`52671879261`](https://github.com/rollinkxx/velum/actions/runs/52671879261).
- Artefak: `stabilitas-<kelas>` (logcat JSON, `TEST-*.xml`, `am-instrument-fase*.txt`).

## Ringkasan hasil

| Kondisi | Metode | Hasil | Angka |
|---|---|---|---|
| 8× Wi-Fi off/on cepat | `VelumAuditFlapTest` | PASS | jalur data tidak pernah putus; pulih 9 ms |
| Airplane mode on→off | `VelumAuditFlapTest` | PASS | pulih 3,5 dtk (3,5 / 3,5 / 60,6 dtk pada tiga run) |
| Delay 1000 ms + 10 kbps | `VelumAuditSevereDegradationTest` | **tidak pernah tersambung** | 300 dtk habis, tunnel tetap DOWN |
| Kematian proses (force-stop + buka ulang) | `VelumAuditDeathPrepareTest` + `…ObserveTest` | **tidak pulih otomatis** | 90 dtk observasi, `autoReconnectMs=-1`, `wasUp=true` |
| Packet loss 60% | `VelumAuditLossTest` | **tidak dapat dipasang** di image ini | `iptables` guest tidak berfungsi (lihat batasan) |
| Blackhole ingress WARP | `VelumAuditEndpointTest` | **tidak dapat dipasang** | aturan "terpasang" tetapi lalu lintas tidak terpengaruh |
| DNS diblokir | `VelumAuditDnsTest` | **tidak dapat dipasang** | canary tetap sukses selama "blokir" |

Waktu sambung normal (jaringan sehat) pada run final: 3,0–4,0 dtk; satu run 13,5 dtk.

## Temuan

### AUD-STAB-001 — Setelah proses mati, VPN tidak pulih sendiri (TINGGI)

Bukti runtime (run `52671879261`, job `death`):

```
death | siap             | tunnel=UP   | {'wasUp': True, 'endpoint': '162.159.192.1:2408'}
death | mulai_observasi  | tunnel=DOWN | {'wasUp': True}
death | selesai_observasi| tunnel=DOWN | {'autoReconnectMs': -1, 'wasUp': True}
```

Proses dibunuh `am force-stop`, Activity dibuka ulang, 90 detik diamati: tunnel tetap
DOWN meskipun memo niat `wasUp=true` masih tersimpan.

Akar masalah (statis): satu-satunya pemanggil `ReconnectMonitor.ensure()` adalah jalur
sambung yang berhasil (`VelumController.finishConnect`, `VelumAlwaysOn.start`).
Tidak ada pemulihan saat proses/Activity dimulai; `BootReceiver` sudah dihapus di
v1.0.32; Always-on hanya menolong bila pengguna mengaktifkannya di Settings sistem.

Dampak: setelah crash, LMK, atau pembaruan aplikasi, pengguna tetap melihat status
"terlindungi" di benaknya padahal trafik keluar tanpa tunnel sampai ia membuka
aplikasi dan menekan tombol.

### AUD-STAB-002 — Registrasi gagal total pada tautan berlatensi tinggi (DICABUT: bukan cacat)

Bukti runtime (run `52671879261`, job `VelumAuditSevereDegradationTest`):

```
degradasi | mulai        | tunnel=DOWN | {'delayArg': '1000'}
degradasi | tersambung   | tunnel=DOWN | {'connectMs': -1}
degradasi | gagal_sambung| tunnel=DOWN | {'durasiMs': 300121}
```

**Koreksi 2026-12-30:** angka `connectMs=-1` berasal dari tes yang tidak pernah menekan
tombol sambung, bukan dari aplikasi. Setelah tes diperbaiki (run
[`52693497587`](https://github.com/rollinkxx/velum/actions/runs/52693497587)) profil yang
sama tersambung dalam **8,1 dtk** dengan 8/8 canary DNS sukses. Temuan ini dicabut dan
perubahan batas waktu adaptif 1.0.48 dikembalikan di 1.0.49. Akar masalah yang paling mungkin: `VelumApi.requestOnce` memakai
`connectTimeout = 15000` dan `readTimeout = 15000` tetap, sedangkan
`VelumController.registerWithRetry` hanya mengulang **satu kali** dengan jeda 1,5 dtk.
Pada tautan seperti ini handshake TLS + body JSON mudah melewati 15 dtk, dan seluruh
rantai profil/percobaan menghabiskan anggaran sebelum jaringan sempat menstabilkan
TCP. Perlu dicatat: 10 kbps memang ekstrem; angka ini menunjukkan batas, bukan
kegagalan pada jaringan 3G normal.

### AUD-STAB-003 — Perubahan jaringan di bawah VPN tidak terdeteksi (SEDANG)

`ReconnectMonitor` hanya memakai `registerDefaultNetworkCallback`
(`ReconnectMonitor.kt:139`). Saat tunnel UP, jaringan default adalah VPN itu sendiri,
sehingga callback untuk Wi-Fi/seluler di bawahnya tidak lagi dikirim; peristiwa
`onCapabilitiesChanged` untuk jaringan VPN justru dibuang oleh `fromOwnTunnel`.

Konsekuensi: handover Wi-Fi→seluler hanya pulih karena keepalive WireGuard 25 dtk
(`VelumTunnel.buildConfig`) dan roaming WireGuard. Bila jalur baru memblokir UDP ke
ingress WARP, deteksi bergantung pada watchdog handshake: ambang basi 300 dtk
(`TunnelHealthPolicy.STALE_HANDSHAKE_MS`) + cooldown 120 dtk, jadi pemulihan dapat
mencapai ±7 menit. Tidak ada `NetworkRequest` dengan `NET_CAPABILITY_NOT_VPN` yang
akan membuat perubahan jaringan bawah terlihat segera.

Data pendukung: pada badai 8× Wi-Fi off/on jalur data tidak pernah putus (pulih 9 ms),
sedangkan pada airplane (jalur benar-benar hilang) pemulihan 3,5–60,6 dtk — rentang
lebar yang konsisten dengan pemulihan yang bergantung pada callback `onLost` jaringan
VPN, bukan pada deteksi perubahan jaringan bawah.

### AUD-STAB-004 — Batasan harness: `iptables` guest tidak berfungsi (informasional)

Ketiga kondisi berbasis filter paket (loss, blackhole, DNS) tidak dapat dipasang:
`iptables -C` melaporkan aturan ada, tetapi `iptables -L OUTPUT -n -v` mengembalikan
keluaran kosong dan canary tetap sukses. Artinya image emulator ini tidak menjalankan
`iptables` (netd memakai jalur lain), sehingga packet loss/blackhole **tidak diuji**.
Harness mencatatnya sebagai `capability=false`/`tidak_berpengaruh`, bukan sebagai
PASS. Jalur yang terbukti dapat dipakai di repo ini tetap emulator console
(`adb emu network delay/speed`) seperti pada `vpn-conditions.yml`.

## Yang tidak diuji

- Packet loss, blackhole endpoint, dan gangguan DNS (lihat AUD-STAB-004).
- Perangkat fisik/OEM, handover seluler nyata, Doze (Doze sudah punya kelas sendiri
  di `vpn-conditions.yml`), Always-on/Lockdown VPN.
- Perilaku setelah pembaruan aplikasi (hanya force-stop yang diuji).

## Rekomendasi

1. Pulihkan sesi saat proses mulai bila `wasUp=true` dan izin VPN masih ada
   (satu jalur `ReconnectMonitor.ensure` + `recoverIfNeeded(BOOT_OR_UPDATE)` dari
   `VelumApp`/`MainActivity.onStart`), dengan gerbang yang sama seperti Always-on.
2. Daftarkan `NetworkRequest` dengan `NET_CAPABILITY_NOT_VPN` agar perubahan jaringan
   bawah terlihat saat tunnel UP, dan picu pantulan dari sana.
3. Naikkan `connectTimeout`/`readTimeout` API secara adaptif (mis. 15 dtk → 45 dtk
   untuk registrasi) dan tambah percobaan berjeda untuk kelas kegagalan timeout.
4. Bila kondisi loss/blackhole ingin menjadi bukti, jalankan di runner dengan
   `tc netem` pada interface host atau image yang `iptables`-nya berfungsi; jangan
   menandai PASS bila kondisi tidak terpasang.

## Remediasi v1.0.49

| Temuan | Perubahan | Bukti |
|---|---|---|
| AUD-STAB-001 | `VelumResume.resumeIfNeeded` dari `VelumApp.onCreate` (worker proses) + `VelumResumePolicy` | `VelumResumePolicyTest` (6 kasus); `VelumAuditDeathObserveTest` menuntut `autoReconnectMs >= 0` |
| AUD-STAB-002 | **Dicabut**: bukti berasal dari tes yang tidak menyambung. Perubahan 1.0.48 dikembalikan di 1.0.49. | Run [`52693497587`](https://github.com/rollinkxx/velum/actions/runs/52693497587): `connectMs=8101`, canary 8/8 |
| AUD-STAB-003 | `ReconnectMonitor.registerUnderlayCallback` (`NET_CAPABILITY_NOT_VPN`) + `UnderlayNetworkTracker` | `UnderlayNetworkTrackerTest` (6 kasus) |

Pelajaran metodologis: kegagalan yang tidak meninggalkan satu baris log pun harus
dicurigai sebagai kegagalan observabilitas atau kegagalan harness. Di sini keduanya:
`fail()` tidak mencatat apa pun, dan tes degradasi tidak pernah menekan tombol sambung.
1.0.49 menambahkan jejak log dan memperbaiki tesnya.

AUD-STAB-004 tetap batas harness: kondisi berbasis `iptables` tidak dapat dipasang di
image emulator ini, sehingga loss/blackhole/DNS tetap belum diuji.

## Bukti rilis v1.0.49

- Tag: `v1.0.49` pada commit `40249a3`.
- Gate pada commit rilis: build `52686221102`, infra `52686221644`, VPN conditions
  `52686221070`, VPN integration `52686221046`, device matrix `52686221045`,
  CodeQL `52686221074`, dokumen `52686221232`, AAR provenance `52686221127` — semua sukses.
- Publish: run [`52687566377`](https://github.com/rollinkxx/velum/actions/runs/52687566377);
  aset `Velum-1.0.49-arm64-v8a.apk`, `-armeabi-v7a.apk`, `-x86_64.apk`, `SHA256SUMS.txt`.
- Regresi AUD-STAB-001 diukur ulang pada commit perbaikan: run audit
  [`52681652414`](https://github.com/rollinkxx/velum/actions/runs/52681652414),
  `autoReconnectMs=512` (sebelumnya `-1`).

## Bukti rilis v1.0.49

- Tag `v1.0.49` pada commit `2b33d6d`; publish run
  [`52698507819`](https://github.com/rollinkxx/velum/actions/runs/52698507819) —
  `versionName=1.0.49 versionCode=84`, verifikasi versi & tanda tangan APK lulus.
- Matriks audit lengkap pada commit perbaikan (run
  [`52694570988`](https://github.com/rollinkxx/velum/actions/runs/52694570988)): keenam
  skenario sukses. Angka kunci: degradasi `connectMs=34540` dengan 8/8 canary; death
  `autoReconnectMs=513`; flap `recoveryMs=10` setelah 8 siklus dan 4110 ms setelah
  airplane.
- Gate `VPN network conditions` gagal sekali pada `2b33d6d`
  ([`52695870051`](https://github.com/rollinkxx/velum/actions/runs/52695870051)) karena
  canary DNS tes timeout; rerun job yang sama sukses tanpa perubahan kode. Dicatat
  sebagai `AUD-STAB-005`.

## Kondisi jaringan nyata (harness, tanpa perubahan kode produk)

Probe `52751021629` membuktikan `adb shell su 0 iptables` bekerja pada image
`target: default` api 35 (tambah/verifikasi/hapus OK, `tc` ada, SELinux Enforcing),
sedangkan `executeShellCommand` dari proses tes tidak bisa memakai `su` maupun membaca
logcat karena berjalan di domain SELinux aplikasi.

Perbaikan harness: tes menulis permintaan kondisi ke `filesDir`, script host membacanya
lewat `run-as`, memasang aturan, memverifikasi dengan `iptables -C`, lalu menulis
jawaban. Hasil run [`52753827843`](https://github.com/rollinkxx/velum/actions/runs/52753827843):

| Kondisi | Perilaku terukur |
|---|---|
| Packet loss 60% (12 sampel) | tunnel tetap UP, 2/12 canary sukses, pulih 10 ms setelah dilepas |
| Blackhole UDP WARP 90 dtk | tunnel tetap UP, pulih 11 ms setelah dilepas |
| DNS diblokir 30 dtk | tunnel tetap UP, pulih 10 ms setelah dilepas |

Catatan desain: deteksi jalur data yang mati **berkelanjutan** tetap bergantung pada
watchdog handshake 300 dtk + cooldown 120 dtk, jadi outage 90 dtk memang tidak memicu
pantulan. Itu perilaku sesuai desain, bukan cacat; bila ingin lebih cepat, ambang
`TunnelHealthPolicy` perlu ditinjau terpisah.
