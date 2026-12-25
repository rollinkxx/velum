# Delta audit v1.0.46 — 2026-12-24

## Ruang lingkup

- Audit sebelumnya: `docs/audits/2026-12-20-forensic-audit-v1.0.35.md`, commit `e5a68a2abfaabb72d1dee60110e5551e76ad9d77`.
- Delta yang diperiksa: `e5a68a2..d3454bd37a8f558423688c6968daad26b5d622b4` (`main` setelah v1.0.46 dan Dependabot #155/#156).
- Versi saat audit: `1.0.46`, `versionCode=81`.
- Ukuran delta: 155 berkas, +8930/−501. Di antaranya 22 berkas produksi (+2119/−199) dan 10 berkas drawable/layout.
- Metode: review diff per-hunk pada berkas produksi berisiko (jaringan, lifecycle, penyimpanan, manifest), grep terarah untuk pola berbahaya, dan bukti CI pada commit yang sama. Bukan audit baris-per-baris atas seluruh 8930 baris.

## Bukti gate pada `d3454bd`

| Workflow | Hasil | Run |
|---|---|---|
| build | success | 51729288227 |
| Android tests (infrastructure) | success | 51729288657 |
| VPN integration (real Cloudflare) | success | 51729288238 |
| VPN network conditions | success | 51729288187 |
| Android device compatibility matrix | success | 51729288185 |
| WireGuard AAR provenance | success | 51729288170 |
| CodeQL | success | 51729288300 |

## Yang terverifikasi aman pada delta

- Manifest: `AppExclusionActivity` dan `SettingsActivity` `exported=false`; layanan VPN memakai `BIND_VPN_SERVICE`; `<queries>` dibatasi `MAIN`/`LAUNCHER`, tanpa `QUERY_ALL_PACKAGES` (`AndroidManifest.xml:13-18,52-68`). `[fakta]`
- Tidak ada log nilai sensitif: `grep` atas `token`, `deviceId`, `privateKey` pada panggilan `VelumLog` tidak menemukan pencatatan nilai (`app/src/main/java/com/rollinkxx/velum/*.kt`). `[fakta]`
- `Prefs.clear()` mempertahankan tema, pilihan split tunnel, daftar pengecualian, endpoint manual, dan `wasUp` (`Prefs.kt:230-246`), sehingga daftar ulang tidak mengubah pilihan tampilan pengguna. `[fakta]`
- Validasi registrasi diperketat: alfabet Base64 ASCII eksplisit dan `VelumAddress.isUsableTunnelAddress` untuk `v4` (`VelumRegistration.kt:76-105`, `VelumAddress.kt:17-24`). `[fakta]`
- Restart split tunnel berjalan serial di worker proses (`SplitTunnelRestart.kt:17,61-63`). `[fakta]`
- Watchdog T1 memakai kebijakan murni dan dipasang/dilepas pada transisi status (`VelumTunnel.kt:214-216`, `TunnelHealthPolicy.kt:15-16`). `[fakta]`

## Temuan baru

### D-01 — `scheduleSlowRetry` menimpa future tanpa membatalkan yang lama

`activeRetry` diisi ulang di dua tempat tanpa `cancel()` lebih dulu (`ReconnectMonitor.kt:368`, `:419`); satu-satunya penugasan `null` ada di `stop()` (`:153`). Bila dua jalur penjadwalan aktif bersamaan (mis. retry lambat yang menjadwalkan ulang saat bounce lain juga gagal), task lama tetap hidup dan ikut menjadwalkan ulang. Claim `VelumRecoveryClaim` mencegah dua operasi tunnel berjalan serentak, jadi ini bukan kegagalan korektness, tetapi jumlah wakeup 300 dtk dapat bertambah.

Status: **Potential (not verified)**. Perbaikan yang disarankan: `activeRetry?.cancel(false)` sebelum menugaskan future baru.

### D-02 — Trade-off FA-01 masih berlaku

DOWN eksternal saat aplikasi di latar depan memicu `RECOVER`, bukan `CANCEL_INTENT` (`VelumRecoveryDecision.kt:41-45`). Artinya bila pengguna menghentikan VPN dari Settings ketika aplikasi terbuka, aplikasi akan menyambung lagi. Ini keputusan yang sudah tercatat, bukan regresi.

Status: **Documented (deferred)**.

### D-03 — Ingress hardcoded (F-17) tidak berubah

`VelumUpstream` masih memakai host/port dan daftar anycast statis (`VelumUpstream.kt:133-159`). Risiko operasional: perubahan ingress Cloudflare memerlukan rilis baru.

Status: **Documented (open, operational risk)**.

### D-04 — Watchdog memakai jam dinding

`TunnelHealthMonitor` membandingkan `latestHandshakeMs` dengan `System.currentTimeMillis()`. Jam mundur membuat handshake tampak segar sehingga watchdog diam; jam maju memicu recovery tetapi dibatasi cooldown 120 dtk (`TunnelHealthPolicy.kt:15-16`). Dampak terbatas.

Status: **Documented (bounded by cooldown)**.

### D-05 — Watchdog membangunkan proses tiap 30 dtk saat tersambung

`TunnelHealthMonitor` menjadwalkan `tick()` tiap 30 dtk dan memanggil `VelumTunnel.traffic()` di thread daemon. Tanpa wakelock, tetapi biaya baterai belum diukur.

Status: **Documented (trade-off, battery NOT RUN)**.

### D-06 — Gate kondisi jaringan menambah waktu CI

`VPN network conditions` berjalan pada setiap push ke `main` (tanpa path filter) dan menambah sekitar 7 menit. Ini konsekuensi promosi gate; diterima.

Status: **Documented**.

### D-07 — Skenario kondisi hanya terbukti di emulator

`VpnNetworkConditionTest` dan `VpnDegradedNetworkTest` berjalan pada emulator API 35 dengan `@RealNetwork`. Perilaku perangkat fisik/OEM, Doze, dan handover seluler nyata belum diuji.

Status: **Potential (device NOT RUN)**.

## Status temuan terbuka sebelumnya

| ID | Status pada audit ini |
|---|---|
| `F-17` | Tetap terbuka (D-03), tidak berubah pada delta. |
| `FA-01` | Tetap sebagai trade-off (D-02). |
| `AUD-DEAD-001` | Belum diperiksa ulang pada delta ini; tidak ada perubahan pada berkas terkait. |
| `AUD-VERIFY-001` | Tetap terbuka; verifikasi perangkat fisik/OEM belum ada. |

## Tidak diperiksa

- Seluruh 8930 baris delta. Berkas UI murni (drawable, `SoftShadow`, `ShadowLinearLayout`, `PremiumOrbView`, `LedLadderView`, `DashboardLayoutTuner`) hanya diperiksa secara struktural.
- Perilaku runtime watchdog, retry lambat, dan validasi jaringan di perangkat.
- Konsumsi baterai dan Doze.
- Rotasi pin dan rantai TLS di perangkat.

## Rekomendasi

1. Tambahkan `activeRetry?.cancel(false)` sebelum penjadwalan baru (D-01), disertai unit test yang memastikan hanya satu task aktif.
2. Ukur dampak baterai watchdog pada perangkat sebelum menaikkan frekuensi atau menambah probe aktif.
3. Tetapkan pemilik operasional untuk F-17 (D-03) dan rotasi pin.
