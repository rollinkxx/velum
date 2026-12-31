# Shaping netem terverifikasi — v1.0.51 (2026-12-31)

Laporan ini menutup `AUD-COND-001` (issue #231): gate `VPN network conditions`
mengklaim skenario degradasi yang **tidak terbukti dipasang**, dan kini
membuktikannya.

## 1. Temuan

Gate memakai `adb emu network delay 300` + `adb emu network speed 50:50`. Emulator
membalas `OK`, tetapi canary DNS di dalam tunnel WARP mengukur `rtt=13..25 ms`
(run `52961511545`, artifact `vpn-conditions-evidence`). RTT ~20 ms tidak konsisten
dengan profil 300 ms, sehingga gate berisiko **menguji tautan normal dua kali**.

Temuan tambahan saat riset: `VpnNetworkConditionTest` memuat `sendDnsCanary`/
`exchangeDns` yang **tidak pernah dipanggil** (salinan tertinggal saat canary
dipindah ke `VpnDegradedNetworkTest`).

## 2. Akar masalah (terbukti, bukan dugaan)

Tiga putaran diagnostik di emulator API 35 (`target: default`):

| Putaran | Run | Hasil |
|---|---|---|
| 1 | `52967667715` | `ip route show default` kosong (Android memakai policy routing); `ip route get 1.1.1.1` → `dev wlan0`; `distribution normal` gagal karena `/usr/lib/tc` tidak ada di Android |
| 2 | `52968779014` | Semua `tc` tampak `rc=2` — ternyata **artefak diagnostik** (redirection ditulis di host, perintah tidak pernah jalan) |
| 3 | `52969931293` | `tc qdisc add dev wlan0 root netem delay 300ms` → `rc=0`, `qdisc netem ... delay 300.0ms`; `tbf` juga `rc=0`; `su 0` = root, SELinux `Enforcing` tidak menghalangi |

Kesimpulan: netem **didukung** kernel emulator (built-in; `/sys/module/sch_netem`
tidak ada tetapi tidak relevan), dan `distribution normal` adalah satu-satunya
penyebab kegagalan nyata pada putaran 1.

## 3. Perbaikan

- `adb emu network delay/speed` → `tc netem delay 300ms 50ms` pada interface egress
  yang dibaca `ip route get 1.1.1.1` (fallback: `ip route show table all`,
  `/proc/net/route`, interface UP ber-IPv4), diverifikasi `tc qdisc show` **sebelum**
  tes degradasi berjalan.
- `.github/scripts/pasang-shaping.sh` (`iface`/`probe`/`pasang`/`verifikasi`/`hapus`);
  gate gagal keras bila netem tidak terpasang atau tidak terbaca.
- `VelumDnsCanary`: helper canary bersama, validasi ID transaksi + bit QR, log
  `rtt=`/`rcode=` per percobaan, ambang RTT minimum.
- Ambang degradasi **200 ms**, bukan 400 ms: `tc netem` menunda egress satu
  interface sehingga RTT naik ~300 ms sekali. Ambang 400 ms akan **merah palsu**
  pada RTT terukur 310–324 ms (koreksi W7 atas model awal orkestrator).
- `VpnNetworkConditionTest` mencatat canary baseline tanpa asersi besaran.
- Kegagalan "shaping tidak terpasang" berlabel `HARNESS-SHAPING:` agar tidak dikira
  bug produk.
- Kode mati `sendDnsCanary`/`exchangeDns` di `VpnNetworkConditionTest` dihapus.

## 4. Bukti CI

Run `52971699973` (`VPN network conditions`, branch `release/v1.0.51`), artifact
`vpn-conditions-evidence`:

```
# build/vpn-conditions/qdisc-degraded.txt
qdisc netem 8002: dev wlan0 root refcnt 2 limit 1000 delay 300.0ms  50.0ms

# logcat-conditions.txt (baseline, tanpa shaping)
DNS canary percobaan 1/3 sukses: rtt=16ms rcode=3
DNS canary percobaan 1/3 sukses: rtt=13ms rcode=3

# logcat-degraded.txt (dengan shaping)
DNS canary percobaan 1/3 sukses: rtt=310ms rcode=3
DNS canary percobaan 1/3 sukses: rtt=323ms rcode=3
DNS canary percobaan 1/3 sukses: rtt=324ms rcode=3
```

Gate hijau tanpa SKIP; tunnel tetap UP sepanjang skenario.

## 5. Batasan

- Rate/bandwidth **tidak** di-shape dan tidak diklaim (`tbf rate 50Kbit` terbukti
  bisa dipasang, tetapi kombinasi dengan netem belum diuji).
- Packet loss tidak disimulasikan.
- Verifikasi perangkat fisik/OEM untuk kondisi jaringan tetap **NOT RUN**.
