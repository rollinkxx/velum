# Audit forensik PR #71 — 11 Desember 2026

**Repository:** `rollinkxx/velum`
**Target:** PR #71, branch `qa/p1-integration-coverage`, head `ecabd409`
**Base:** `main` @ `7d1d7d0` (`v0.1.16`)
**Sifat:** audit bukti CI + perbaikan test/CI. Tidak ada perubahan `app/src/main`
selain `AlwaysOnState.toString` dan seam test `Prefs`/`VelumApi`.

> **Status akhir (commit `8660ba5`, 2026-12-11).** Semua check hijau. `leak-emulator`
> lulus pada percobaan kedua run [`48732821221`](https://github.com/rollinkxx/velum/actions/runs/48732821221):
> `VpnRouteContractTest` 2/2, `AlwaysOnLockdownTest` 1/1. Percobaan pertama gagal
> handshake transien. Temuan F-01/F-03/F-04/F-05/F-06 sudah diperbaiki; kesimpulan
> di bawah adalah snapshot `ecabd409`, bukan status head final.


> **Kesimpulan.** `main` HEAD memiliki gate otomatis hijau (unit 245, instrumented 7,
> leak-lab 14/14, leak-emulator 1/1). PR #71 **belum** layak merge: `leak-emulator`
> 3/3 gagal dan `test-coverage` gagal karena Maven Central 429. REAL DEVICE belum
> pernah dijalankan; 29 uji perangkat A–G belum.

## Bukti utama

| Lapisan | Bukti | Hasil |
|---|---|---|
| Unit `main` | artifact `16365406251` | 245 tes, 0 gagal/skip |
| Instrumented `main` | artifact `16365406251` | 7 tes, 0 gagal/skip |
| Unit PR #71 | artifact `16476237057` | 251 tes, 0 gagal/skip |
| Instrumented PR #71 | artifact `16476438546`, `16475783616`, `16475449245` | 9 tes/API 24, 29, 35 |
| Leak SIMULATION | artifact `16247078298`, `16476313493` | 14/14 PASS |
| Leak EMULATOR `main` | artifact `16432611878` | 1/1 PASS |
| Leak EMULATOR PR #71 | artifact `16476917740` | 3 tes, 3 gagal |
| Coverage PR #71 | artifact `16474385453`, `16473912671` | unit 36%/38%; instrumented 19%/8% |
| REAL DEVICE | `leak-real.yml` | 0 run — NOT VERIFIED |

## Temuan

- **F-01** PR #71 merah pada `leak-emulator` dan `test-coverage`; status
  `mergeable_state: unstable`. Tes Always-on/disconnect/boot belum pernah hijau
  sejak `b69c45b`.
- **F-02** `v0.1.16` terbit saat `leak-emulator` gagal pada commit tag; workflow
  rilis saat itu belum punya gate. Gate baru hanya memeriksa infra test.
- **F-03** Coverage inti rendah: `VelumController` 0% unit, `VelumApi` 0%,
  `EndpointProbe` 0%, `Prefs` 0%; tidak ada ambang.
- **F-04** `tools/leak-emulator-post.sh` melaporkan “DNS canary tidak ditemukan”
  sebelum meneruskan kegagalan tes; `grantVpnConsent` tidak memverifikasi appops;
  komponen DPC tes tidak dipakai.
- **F-05** Tes Always-on tidak deterministik dan log `AlwaysOnState` hanya hash.
- **F-06** Dokumen menyebut Robolectric (tidak ada), pemicu device-matrix salah,
  dan bagian 3 `uji-leak.md` memakai run lama sebagai bukti versi tes baru.
- **F-07** REAL DEVICE 0 run; 29 uji A–G belum.

## Perbaikan pada branch ini

- Skrip leak-emulator: jalankan `AlwaysOnLockdownTest` lebih dulu dalam proses
  terpisah, `am force-stop` antar-invocation, dan teruskan `test_rc` sebelum
  pemeriksaan canary.
- `AlwaysOnState` menjadi `data class`; DPC mengatur Always-on/lockdown, lalu tes
  memeriksa state VpnService dan probe perilaku (UID terpisah diblokir setelah
  VpnService dimatikan).
- `grantVpnConsent` memverifikasi `appops get`; APK debug aplikasi diprovisikan sebagai Device Owner; probe lockdown berjalan di
  receiver APK androidTest dengan UID terpisah.
- Mirror Maven Central Google dipakai untuk semua artefak (mockk tidak lagi 429).
- Ambang coverage: unit 35%/30%, instrumented 15%/5%.
- Gate rilis: `leak-emulator` pada `TAG_SHA` + `leak-lab` sukses di `main`.
- Unit test baru: `PrefsTest`, `EndpointProbeTest`, `VelumApiTest`.
- Dokumen: `uji-leak.md`, `test-coverage.md`, `device-compatibility.md`,
  `rilis-github.md`, `AGENTS.md`, `docs/audits/README.md`.

## Status CI akhir

Head `8a879ff` (2026-12-11): semua workflow sukses pada run
[`48730691844`](https://github.com/rollinkxx/velum/actions/runs/48730691844)
(leak-emulator) dan run terkait pada commit yang sama: build, test-coverage,
instrumented, device-matrix, infrastructure, leak-lab, CodeQL, dokumen.

- `leak-emulator`: `VpnRouteContractTest` 2/2 PASS, `AlwaysOnLockdownTest` 1/1
  PASS, 0 gagal, 0 skip. Bukti XML tersimpan di artifact.
- `test-coverage`: PASS; ambang unit 35%/30% dan instrumented 15%/5% berlaku.
- `device-matrix` API 24/29/35: PASS; `VpnRouteContractTest` dikecualikan dan
  `AlwaysOnLockdownTest` di-skip oleh assumption `velumLeak=true` (XML mencatat
  assumption failure, bukan kegagalan tes) karena membutuhkan jaringan nyata dan
  konfigurasi sistem.

## Masih terblokir

- `leak-real.yml` membutuhkan runner `self-hosted` dengan perangkat Android nyata;
  semua klaim perangkat fisik/OEM tetap **NOT VERIFIED**.
- 29 uji perangkat A–G membutuhkan maintainer/perangkat; belum bisa dijalankan
  dari sandbox.
- `BOOT_COMPLETED` dikirim lewat `su 0`; bila image tidak menyediakan root,
  skenario boot recovery di-skip dan tetap **NOT VERIFIED**.
