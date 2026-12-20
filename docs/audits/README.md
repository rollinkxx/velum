# Audit Archive

Direktori ini menyimpan laporan audit yang terikat pada commit tertentu. Laporan historis menjadi baseline dan knowledge base; audit berikutnya tetap harus memverifikasi perubahan terhadap HEAD terbaru.

## Current baseline

| Tanggal | Commit yang diaudit | Scope | Temuan utama | Status |
|---|---|---|---|---|
| 2026-09-21 | `45e72840eec5019b5fe0e0a20ed2946a8628929e` | Comprehensive repository audit | `BUG-CI-001`; runtime/device testing gap; residual network and lifecycle risks | `BUG-CI-001` telah diverifikasi di GitHub Actions pada commit remediation `f72669a`; verifikasi device masih pending |
| 2026-12-08 | `39069706cf02adbdd808fc61be2d5f4401ccf974` | Delta + audit forensik, diskusi multi-model | `BUG-IPV6-001`, `BUG-ENDPOINT-001`, `MNT-DEAD-001..003`, `MNT-REDUNDANT-001`; risiko `POT-BOOT-001` | Perbaikan di commit `7dea6a6` (branch `fix/audit-forensik-0.1.14`); verifikasi CI PR dan perangkat masih pending |
| 2026-12-09 | `5bc456474129abc6968e31bbb45ac555288913d8` | Audit UI/UX menyeluruh, diskusi multi-model | `UI-UX-001..010`, `UI-UX-018`; `UI-UX-012` sebagian; `UI-UX-011/013..017` ditunda | Perbaikan di branch `fix/ui-ux-audit-0.1.16`; CI/visual perangkat pending |
| 2026-12-11 | PR #71 `ecabd409` → commit `8660ba5` (base `7d1d7d0`) | Audit forensik bukti CI + perbaikan test/CI | Snapshot `ecabd409`: leak-emulator 3/3 gagal, coverage 429; REAL DEVICE 0 run; 29 uji perangkat A–G belum | Diperbaiki di PR #71; commit `8660ba5` semua check hijau (leak-emulator attempt 2); perangkat fisik tetap NOT VERIFIED |
| 2026-12-16 | `e06f3091cfd03e2e1a0e7496b6ef5e7ffd075505` (`v1.0.4` source) | Audit forensik menyeluruh pasca-refaktor v1.0.0 (kode, manifest, storage, jaringan, konkurensi, CI/rilis, dokumen) | F-01 Always-on tidak berfungsi; F-02 tidak ada jalur reset in-app; F-03 APK v1.0.0 tanpa gate VPN pada SHA tag; F-04 klaim “aman”/hasil OFF tak terlihat; F-05 recovery ganda saat rotasi; F-06 crash Keystore; F-07 dokumen/AGENTS menyesatkan; F-08 AAR tidak reproducible | Remediasi dirilis `v1.0.5` (tag `v1.0.5`, commit `c8b52e0`, publish run `49736035061`; gate infra `49734953115` + VPN `49734952550` + build `49734952419`). F-03 historis; F-08 diselesaikan lewat gate provenance AAR (`2dc1130`, run `49740633213`) dan wajib di `publish-release` (`805daf3`, run `49742521451`). Perangkat/OEM tetap NOT VERIFIED |
| 2026-12-16 | `e1f587b651e4ec536ed39cb83551b0d31ae5ddd6` (`v1.0.6`) / HEAD `1d0100e` | Delta audit forensik v1.0.6: dashboard konsep J, stats live/total, layout portrait/landscape, serta re-verifikasi temuan residual | `UI-J-001` bilah rate tertutup kartu total; `UI-J-002` pesan panjang terpotong `maxLines=2`; `UI-J-003` label kecil/font besar; `F-11`/`F-12`/`F-17` residual; dead code | v1.0.6 terbit (tag `e1f587b`, publish run `49770405631`); `UI-J-001`/`002` diperbaiki dan terverifikasi CI di v1.0.7 (perangkat fisik pending); perangkat fisik/OEM **NOT VERIFIED** |
| 2026-12-19 | `2621f4e07e437c5759a6fefb36965be2358a249b` (HEAD) / tag `v1.0.31` `82f0c02` | Audit forensik menyeluruh delta v1.0.7–v1.0.31 (UI/telemetri) + verifikasi ulang inti tunnel, storage, jaringan, CI/rilis, artefak | Kekuatan gate rilis terverifikasi (infra/VPN/AAR/build sukses pada SHA tag; APK checksum + signer `651e09a6…` + 6 pin cocok; pin chain live YE2). Residual/baru: `FA-01` DOWN eksternal mematikan auto-recovery; `F-11` claim tanpa pemilik; `F-12` baseline jam dinding; `AUD-BOOT-DEAD-001` BootReceiver/resumeIfNeeded mati; `FA-02`/`FA-03`/`FA-04`/`FA-05`/`FA-07`; `UI-J-003` font scale; dead code | Laporan: `2026-12-19-forensic-audit-v1.0.31.md`. Remediasi 1.0.32 (F-11, F-12 jam maju, FA-02..FA-06, AUD-BOOT-DEAD-001, MNT-DEAD-004) dan 1.0.33 (FA-01, FA-07/UI-J-003, F-12 jam mundur) dirilis; tag `v1.0.33` commit `96a5a32`, publish run `50595437795`; gate build `50594754667`, infra `50594754818`, VPN `50594754629`, AAR `50594754682`, device matrix `50594754625`. F-17 tetap risiko operasional. Perangkat fisik/OEM, Doze, handover, lockdown, kill switch **NOT RUN** |
| 2026-12-20 | `9c3710c601c4d19bddc938a186a13b6c6b385f36` (tag `v1.0.34`) | Remediasi `UI-J-004` pada kartu LIVE TELEMETRY + rilis v1.0.34 | Override `prism_live_height=288dp` di `values-h700dp` tertinggal setelah v1.0.33 mengunci grafik ke 24dp; di layar >=700dp kartu berisi ~129dp menyisakan ~159dp ruang kosong | Fixed di v1.0.34 (PR #187; gate build `50634893985`, infra `50634894430`, VPN `50634894013`, AAR `50634894057`, device matrix `50634893997`, publish `50635982639`; APK checksum cocok, signer `651e09a6…`). Verifikasi perangkat fisik/OEM tetap **NOT RUN** |
| 2026-12-20 | `675d9b226a5b1599fe863a16f7a727f8484a42b9` (tag `v1.0.35`) | Kontrak layout (`docs/layout-contract.md`) + remediasi `UI-J-005` | v1.0.34 memindahkan ruang kosong kartu ke celah antara `totalCard` dan `quickActions`; struktur menyimpang dari baseline v1.0.32 (`cardStack` tidak fleksibel, grafik tidak mengisi kartu) | Fixed di v1.0.35 (PR #189; `DashboardLayoutContractTest` 12/12 pada build `50648060822`; gate main build `50649267426`, infra `50649267753`, VPN `50649267415`, AAR `50649267537`, device matrix `50649267429`; publish `50650242716`; checksum APK cocok). Perangkat fisik/OEM tetap **NOT RUN** |
| 2026-12-20 | `e5a68a2abfaabb72d1dee60110e5551e76ad9d77` (HEAD, sumber `v1.0.35`) | Audit forensik delta 1.0.32-1.0.35 + verifikasi ulang inti tunnel/registrasi/CI + remediasi 1.0.36 | Tidak ada Critical/High baru. Baru: `AA-01` kunci peer Unicode lolos validasi, `AA-02` alamat v4 interface tidak layak lolos, `AA-03` `buildConfig` menulis `null/32`; ledger basi `MNT-DEAD-003`/`MNT-RESET-001`/`POT-BOOT-001` dikoreksi. `F-17`, trade-off `FA-01`, `AUD-EXCL-001`, `AUD-DEAD-001` tetap risiko operasional/desain | Laporan: `2026-12-20-forensic-audit-v1.0.35.md`. Remediasi `AA-01..AA-03` dirilis sebagai `v1.0.36` (tag `700114d`): gate PR build `50656381450`, infra `50656381978`, VPN `50656381381`, device matrix `50656381353`, CodeQL `50656381494`, dokumen `50656381426`, coverage `50656381395`, instrumented `50656381472`; gate merge build `50657123022`, infra `50657123467`, VPN `50657123221`, AAR `50657123010`, device matrix `50657123089`, CodeQL `50657123135`, dokumen `50657123031`; publish `50657741914`; checksum + signer `651e09a6...` + 6 pin cocok. Perangkat fisik/OEM, Doze, handover, lockdown, kill switch, start `systemExempted` pada API 34/35 **NOT RUN** |
| 2026-12-20 | `386bd31c817cb8b1202b89e6347158bd29241bd9` (tag `v1.0.37`) | Penutupan `AUD-EXCL-001`: UI split-tunnel dalam aplikasi + gate default OFF | Engine split tunnel aktif tanpa pemilih aplikasi; data lama bisa membuat aplikasi melewati tunnel tanpa kontrol pengguna | Fixed di v1.0.37 (PR #193; gate PR build `50665026779`, infra `50665027144`, VPN `50665026757`, AAR `50665023525`, device matrix `50665026909`, CodeQL `50665026762`, coverage `50665026905`, dokumen `50665026767`, instrumented `50665026756`; gate merge build `50665664267`, infra `50665664541`, VPN `50665664258`, AAR `50665664224`, device matrix `50665664253`; publish `50666318717`; checksum APK cocok, signer `651e09a6…`, 6 pin cocok + pin chain live PASS). Split-tunnel pada perangkat fisik/OEM **NOT RUN** |

## Laporan dan ledger

- [Audit forensik v1.0.31 2026-12-19](2026-12-19-forensic-audit-v1.0.31.md)
- [Audit forensik delta v1.0.35 2026-12-20](2026-12-20-forensic-audit-v1.0.35.md)
- [Audit forensik v1.0.6 2026-12-16](2026-12-16-v1.0.6-forensic-audit.md)
- [Audit forensik menyeluruh 2026-12-16](2026-12-16-forensic-audit.md)
- [Audit forensik PR #71 2026-12-11](2026-12-11-pr71-forensic-audit.md)
- [Audit UI/UX 2026-12-09](2026-12-09-ui-ux-audit.md)
- [Audit forensik delta 2026-12-08](2026-12-08-forensic-audit.md)
- [Comprehensive audit 2026-09-21](2026-09-21-comprehensive-audit.md)
- [Audit findings ledger](findings.md)

## Delta-audit workflow

Agen berikutnya harus membaca `AGENTS.md`, indeks ini, laporan terbaru, dan ledger temuan. Setelah itu, inspeksi perubahan sejak commit audit terakhir dan fokuskan pekerjaan pada temuan terbuka, remediation yang belum diverifikasi, serta area yang tersentuh diff baru. Audit penuh ulang hanya diperlukan bila perubahan baru memengaruhi area yang luas atau baseline tidak lagi dapat dipercaya.

## Aturan pemeliharaan

Setiap laporan harus mencatat branch, commit, tanggal, environment, scope, evidence yang benar-benar dijalankan, confirmed findings, potential findings, blocked/not-verified areas, residual risks, dan verification matrix. Jangan mengubah laporan historis untuk menghapus temuan. Jika remediasi dilakukan setelah audit, catat commit perbaikannya dan hasil verifikasi sebagai status terpisah di ledger.

## Status temuan

Sumber kebenaran status adalah [`findings.md`](findings.md). Ringkasan pada tabel `Current baseline` adalah snapshot historis; status terkini selalu ada di ledger. Status memakai tiga kategori:

- `Fixed (...)` — remediasi ada; qualifier menyebut bukti (`CI verification passed`, `CI verification pending`, `device verification pending`, `static verification`, atau commit perbaikan).
- `Documented (...)` — temuan sudah diselidiki/diterima (`not a defect`, `removal deferred`, `deferred`, atau `superseded by ...`).
- `Potential (...)` — indikasi kredibel tanpa bukti runtime (`not verified` atau skenario yang sudah diuji dengan matrix perangkat pending).
