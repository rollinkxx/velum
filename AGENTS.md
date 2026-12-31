# Agent Instructions

## Repository

- Repository: `rollinkxx/velum` (GitHub; laporan audit lama menyebut `velum-tunnel/velum`, rujukan historis)
- Primary branch: `main`
- Application: Android client for a Cloudflare WARP/WireGuard tunnel.

## Required first steps

1. Read this file.
2. Read `README.md`.
3. Inspect `git status`, branch, and HEAD.
4. Read `docs/audits/README.md`.
5. Read the latest applicable report under `docs/audits/`.
6. Review the diff since the latest audited commit before repeating broad checks.
7. Treat historical audit claims as evidence to re-check, not as proof that the current HEAD is safe.

## Current audit baseline

- Latest forensic audit: `docs/audits/2026-12-20-forensic-audit-v1.0.35.md`
  (audited HEAD `e5a68a2`, sumber `v1.0.35`; remediasi `AA-01`/`AA-02`/`AA-03`
  dirilis sebagai `v1.0.36`; `AUD-EXCL-001` ditutup di `v1.0.37`;
  `AUD-EXCL-002` (jalur gagal restart split tunnel) ditutup di `v1.0.38`). Temuan
  terbuka: `F-17` (ingress hardcoded, risiko operasional), `FA-01` trade-off (DOWN
  eksternal di latar depan), `AUD-DEAD-001` (resource tak terpakai),
  `AUD-VERIFY-001` (verifikasi visual perangkat).
  `AA-01`, `AA-02`, `AA-03`, `MNT-DEAD-003`, `MNT-RESET-001`, dan `POT-BOOT-001`
  dinyatakan selesai/superseded dengan bukti CI. `UI-THEME-001` (tidak ada sistem
  tema/pemilih tema) ditutup di `v1.0.39` dan diperluas ke tiga tema di `v1.0.40`;
  `UI-THEME-002` (frame chip tema terlalu besar) ditutup di `v1.0.40`;
  `UI-THEME-003` (spasi kosong + teks tidak center) ditutup di `v1.0.41`;
  `UI-THEME-005` (bayangan elevation tipis) ditutup di `v1.0.43`; `UI-THEME-006`
  (opsi dialog Front Depth tidak terbaca) ditutup di `v1.0.44`. Verifikasi
  perangkat fisik/OEM untuk ganti tema, celah, pusat teks, bayangan, dialog, dan
  chip tetap **NOT RUN**.
- Audit forensik sebelumnya: `docs/audits/2026-12-19-forensic-audit-v1.0.31.md`
  (audited `main` @ `2621f4e`, sumber `v1.0.31`; remediasi dirilis sebagai
  `v1.0.32`, `v1.0.33`, dan `v1.0.34`). Temuan terbuka: `F-17` (ingress hardcoded,
  risiko operasional). `FA-01`, `FA-07`/`UI-J-003`, `UI-J-004`, `F-12` residual,
  `FA-02..FA-06`, `F-11`, `AUD-BOOT-DEAD-001`, dan `MNT-DEAD-004` diperbaiki.
- Audit forensik sebelumnya: `docs/audits/2026-12-16-v1.0.6-forensic-audit.md`
  (audit delta v1.0.6 pada kode `e1f587b651e4ec536ed39cb83551b0d31ae5ddd6`, HEAD
  `1d0100e20697ce36af7f47145603e27bc7262ceb`).
- Audit forensik menyeluruh sebelumnya: `docs/audits/2026-12-16-forensic-audit.md`
  (audited `main` @ `e06f3091cfd03e2e1a0e7496b6ef5e7ffd075505`, sumber `v1.0.4`;
  remediasi dirilis sebagai `v1.0.5`)
- Audited branch: `main`
- Audited commit terbaru: `e5a68a2abfaabb72d1dee60110e5551e76ad9d77` (audit delta v1.0.35)
- Current source version: `1.0.51` (`versionCode=86`); dirilis sebagai `v1.0.51`.
- Latest public release: `v1.0.51` (commit merge `5fc7703063e01f8b9c776e85cce906b91f51ce1d`,
  tag `v1.0.51`, publish run `52978820237`). Gate rilis pada SHA tag: build
  `52976915360`, infra `52976916089`, VPN integration `52976915412`, kondisi jaringan
  `52976915338`, provenance AAR `52976915383`, device matrix `52976915362`, CodeQL
  `52976915415`, dokumen `52976915470`. Merge PR #232 (`AUD-COND-001`, issue #231).
  APK ketiga ABI cocok dengan `SHA256SUMS.txt`, `versionCode=86`, signer `651e09a6…`.
  Rilis ini **tanpa perubahan perilaku aplikasi**: isinya perbaikan gate (shaping netem
  terverifikasi) + ambang RTT degradasi.
- Rilis `v1.0.46` (merge `ebacac7b3adaf41a68df563298a502a443f01bd7`, publish run
  `51655569445`): gate build `51654482750`, infra `51654483140`, VPN `51654482689`,
  kondisi jaringan `51655785057`, AAR `51654482650`, device matrix `51654482682`,
  CodeQL `51654482740`, dokumen `51654482726`. Isi: faset Obsidian, watchdog handshake,
  recovery jaringan tervalidasi, backoff panjang, DNS fallback.
- Rilis `v1.0.45` (riwayat): commit merge `e60c3c4bc00903a12a84e29762aa421c2691adb3`,
  tag `v1.0.45`, publish run `51471000926`. Gate rilis pada SHA tag: build
  `51469967504`, infra `51469967972`, VPN integration `51469967508`, provenance AAR
  `51469967396`, device matrix `51469967522`, CodeQL `51469967410`, dokumen
  `51469967416`. Merge PR #212 (tombol power 3D V3-B tiga tema, label "Aktifkan").
  Gate PR #212 pada `a66793f`: build `51468509693`, infra `51468510237`, VPN
  `51468509674`, device matrix `51468509639`, CodeQL `51468509651`, coverage
  `51468509680`, instrumented `51468509776`, dokumen `51468509638`. APK ketiga ABI
  cocok dengan `SHA256SUMS.txt`, signer `651e09a6…`, 6 pin.
  Gate PR #210 pada `da04e27`: build `51242597803`, infra `51242598269`, VPN
  `51242597857`, AAR `51243430842` (dispatch), device matrix `51242597791`,
  CodeQL `51242597770`, coverage `51242597785`, instrumented `51242597767`,
  dokumen `51242597759`. APK ketiga ABI cocok dengan `SHA256SUMS.txt`, signer
  `651e09a6…`, 6 pin + pin chain live PASS. Rilis sebelumnya `v1.0.43` memakai commit
  `a3b038ef2c8432250981bf8362f7de734214bf86` (publish run `51236553363`);
  `v1.0.42` memakai commit `d1267ff774e41b5ae74dd562ca345e7440726fb4` (publish
  run `51120530852`); `v1.0.41` memakai commit
  `16581675af44800091ea7d2503be32d20bac0040` (publish run `51098597419`);
  `v1.0.40` memakai commit `05ab42f3594ca5025492ce06e540ae675631dcbd`
  (publish run `51082708353`); `v1.0.39` memakai commit
  `2872b4ee19c2ffbf2eb985614a0b9cfa5b67d8b6` (publish run `50797864551`); `v1.0.38` memakai commit
  `063b90a8359412b2da281b218ba6dfade241a6b4` (publish run `50670752986`); `v1.0.37` memakai commit
  `386bd31c817cb8b1202b89e6347158bd29241bd9`; `v1.0.36` memakai
  commit `700114df771e0804155940c49500eec527e00ae8`; `v1.0.35` memakai
  commit `675d9b226a5b1599fe863a16f7a727f8484a42b9`; `v1.0.34` memakai
  commit `9c3710c601c4d19bddc938a186a13b6c6b385f36`; `v1.0.33` memakai
  commit `96a5a32ce981bf1e50050c6480f39abf0343030f`; `v1.0.32` memakai
  commit `26ca2c0fac74cfb27aa2ef726d8586f2ded26637`; `v1.0.31` memakai
  commit `82f0c024c6eaca8c81ae96da4aa2a6f5a45bf48a`; `v1.0.30` memakai
  commit `ca1e9c3e271d6399a7e33f1177eb7d85b01b3447`; `v1.0.29` memakai
  commit `9ddc258661c7d8efccb14717022f21ea1850a505`; `v1.0.28` memakai
  commit `306180a1cdb6fed0243adb025454021fa2fc2aae`; `v1.0.27` memakai
  commit `9df5e016ee8f5100c060ae341e282b5e7be5ccd9`; `v1.0.26` memakai
  commit `9a0a5f10373e67f1db64484e67a0bca5e46f9d25`; `v1.0.25` memakai
  commit `b2767272b9ae695094b6f3b02c5d5cab30736782`; `v1.0.24` memakai
  commit `51e4bf68bebfa4ff6b869b8577e09bc94c075bbb`; `v1.0.23` memakai
  commit `e0ccb451cc548228613a0d8d52f668e2f934cf16`; `v1.0.22` memakai
  commit `8a70f5abc53c2fc97d15d385d2fd4bf6df7e1ebb`; `v1.0.21` memakai
  commit `505555ab6f7ae9196eebdca537fff8b4e5364641`; `v1.0.20` memakai
  commit `e2dbe4ed4550576a508d94e1ae76367f35f103a7`; `v1.0.19` memakai
  commit `51ffedfcab12c34d7d40e9d51c6f856e42b8817a`; `v1.0.18` memakai
  commit `8798d9c9591e9dd801dd741d78bbab62c65e4300`; `v1.0.17` memakai
  commit `f761120e12afb8f856872a9da02c8b6708a78993`; `v1.0.16` memakai commit
  `cd3255682b6620a867744665be8d7fc372b201a1`; `v1.0.15` memakai commit
  `02fe250`; `v1.0.14` memakai commit
  `592d338d98c8a651dd1285f5749a48418b8c6855`; `v1.0.0` diterbitkan **tanpa** gate
  VPN pada SHA tag (F-03 laporan 2026-12-16); sejak `v1.0.5` `publish-release`
  mewajibkan infra + VPN integration + provenance AAR pada SHA tag.
- UI v1.0.41: perbaikan spasi kosong dan pusat teks. Mode baseline memberi
  `cardStack` dan `liveCard` `0dp + weight=1` pada ketiga tema; baris aksi tetap
  `wrap_content` (tanpa weight) sehingga tombol Putuskan kompak. Hardware mengisi
  `telemetryConsole` + VU ladder, Front Depth/Obsidian mengisi grafik. Kontrol
  ber-ekstrusi mendapat `paddingEnd`/`paddingBottom` sebesar ekstrusi lewat atribut
  `velumActionInset*`/`velumQuickInset*`/`velumResetInset*`/`velumArusInset*` agar
  teks center terhadap muka objek. Celah antar blok utama <=12dp pada 360x800
  font 1.0; screenshot ketiga tema di 360x800@1.0, 360x640@1.0, dan 360x800@1.3
  ada di artifact `ui-screenshots`. Ganti tema pada perangkat fisik/OEM tetap
  **NOT RUN**.
- UI v1.0.40: tiga tema + kedalaman ala C. `Front Depth (C)` baru: slab kertas
  bertumpuk tanpa kemiringan, palet `#EFE8DC`/`#F7F2E9`, tinta `#1B2449`, aksen
  `#2F4CEB`, ekstrusi 13dp bawah + 7dp kanan, bevel/AO/cast shadow; orb besar
  disembunyikan (status dot), telemetri memakai grafik garis + kecepatan + Puncak,
  kartu PEMAKAIAN DATA dua chip UNDUH/UNGGAH tanpa STATUS. `Hardware Console 3D`
  dan `Obsidian Protocol` mendapat kedalaman ekstrusi 13dp/7dp dan 14dp/8dp tanpa
  mengubah palet/layout. Chip tema diringkas: tinggi visual 34dp, padding 7dp/3dp,
  teks 10sp, border 1dp, corner 6dp, touch target 48dp lewat wrapper `themeChipHit`;
  dialog tiga pilihan (Obsidian Protocol, Hardware Console 3D, Front Depth (C)).
  Metrik Rata-rata dihapus dari semua tema (view, `PrismTrafficView.Stats`, string);
  telemetri hanya kecepatan saat ini + Puncak. Screenshot tiga tema + dialog ada di
  artifact `ui-screenshots`.
- UI v1.0.39: sistem dua tema. `Hardware Console 3D` (default untuk instalasi baru
  dan instalasi lama tanpa pilihan) mengikuti varian C2
  `design/hardware-console-adjustments/variant-c2-seimbang.html`: panel plastik gelap
  dengan bevel, tombol tactile, amber `#FFB020` + LED `#5BE08A`, label condensed dan
  nilai monospace, LIVE TELEMETRY berupa VU ladder + LCD, serta kartu PEMAKAIAN DATA
  tanpa baris STATUS dan dengan dua chip ARUS DATA sejajar (UNDUH/UNGGAH) satu baris
  di bawah DOWNLOAD/UPLOAD (celah 9dp, kartu ~104dp, quick 54dp, reset 50dp).
  `Obsidian Protocol` mempertahankan tampilan 1.0.38 (grafik garis, ARUS DATA +
  STATUS). Tema dipilih dengan mengetuk chip kanan atas (`themeChip`, min 48dp,
  `cd_theme_chip`) yang membuka dialog single-choice; pilihan disimpan di
  `Prefs.K_THEME` (`clear()` mempertahankan, `clearAll()` mengembalikan default) lalu
  Activity dibuat ulang. Warna/drawable/tipografi mengalir dari atribut `velum*` di
  `values/themes.xml` (`Theme.Velum.Obsidian`, `Theme.Velum.Hardware`) sehingga layout
  tidak diduplikasi. Screenshot kedua tema + dialog ada di artifact `ui-screenshots`.
- UI v1.0.38: kegagalan restart split tunnel tidak lagi senyap. Bila
  `VelumTunnel.restart` gagal pada langkah UP, `SettingsActivity` dan
  `AppExclusionActivity` menampilkan `split_tunnel_restart_failed`, lalu
  `VelumTunnel.refreshState` menyelaraskan state (pemulihan aman tetap berjalan;
  izin VPN dicabut membatalkan niat). Restart berjalan di `VelumAsync.worker`
  (serial, proses-scoped) dan dilewati bila pengecualian efektif tidak berubah
  (`SplitTunnelRestart.requiresRestart`). Default split tunnel tetap OFF; layout
  v1.0.35 dan perilaku karantina v1.0.37 tidak berubah.
- UI v1.0.37: kontrak layout dashboard v1.0.35 dipertahankan tanpa tombol baru;
  tombol "Pengaturan" yang ada membuka `SettingsActivity`. Layar itu memuat
  pintasan pengaturan VPN sistem, sakelar split tunnel (default OFF), indikator
  jumlah aplikasi, dan pemilih `AppExclusionActivity` berbasis `<queries>`
  MAIN/LAUNCHER (tanpa `QUERY_ALL_PACKAGES`). Daftar `excludedApps` lama
  dikarantina sampai pengguna menyalakan sakelar.
- UI v1.0.36: tidak ada perubahan UI; kontrak layout v1.0.35 dipertahankan
  (ScrollView adaptif + `DashboardLayoutTuner`). Perubahan 1.0.36 hanya validasi
  respons registrasi dan kegagalan cepat konfigurasi tunnel.
- UI v1.0.35: `docs/layout-contract.md` menjadi kontrak layout (baseline visual
  v1.0.32). `DashboardLayoutTuner` memilih mode baseline (screen >=780dp, font
  <=1.15: `cardStack` 0dp+weight=1, `liveCard` 288dp, grafik 0dp+weight=1) atau
  mode kompak + ScrollView. `DashboardLayoutContractTest` menguji 12 kombinasi
  ukuran/font dan mencegah ruang kosong berpindah.
- UI v1.0.31: **Obsidian Prism** — orb kaca 3D (`PremiumOrbView`), panel kaca
  obsidian, aksen champagne/jade/ice, telemetri `PrismTrafficView` dengan
  current/puncak/rata-rata 60 detik, quick action Uji/Pengaturan, dan animasi yang
  berhenti saat tidak terlihat atau reduced-motion. Layout fixed portrait tanpa
  scroll; tinggi LIVE TELEMETRY dibatasi dan SESSION LEDGER 84dp agar nilai tidak
  terpotong.
- UI v1.0.10: dashboard portrait 3D premium black-gold. Orb status kustom
  (`StatusOrbView`) menggambar glow/bezel/kaca dan hanya beranimasi pada state
  menyambung; durasi/endpoint terpisah dan terpusat; kontrol bawah berupa orb ikon
  plus pill aksi; kartu memakai lapisan highlight metalik. Screenshot tiga state
  dihasilkan oleh `DashboardScreenshotRobolectricTest` dan diunggah sebagai artifact
  `ui-screenshots` pada run build. Verifikasi perangkat fisik/OEM tetap
  **NOT VERIFIED**.
- Verification layers aktif: `build`, `Android tests (infrastructure)`,
  `VPN integration (real Cloudflare)`, `VPN network conditions` (airplane/Wi-Fi/
  delay-throttle, tanpa SKIP; dipromosikan 2026-12-24 setelah 5 run hijau),
  `Android device compatibility matrix` (API 24/29/35), CodeQL, `dokumen`,
  `VelumAarProvenanceTest` (checksum AAR), dan `WireGuard AAR provenance`
  (komposisi AAR vs upstream + patch).
- Workflow `leak-lab.yml`, `leak-emulator.yml`, dan `leak-real.yml` **dihapus**
  pada v1.0.0. `tools/leak-lab` dan skrip leak-emulator/real adalah arsip historis,
  bukan gate aktif.
- Emulator runtime diverifikasi di GitHub Actions; perangkat fisik/OEM tetap
  **NOT VERIFIED**.
- Do not claim OEM, physical-device, signed-release, or real-device VPN verification
  without new evidence. Emulator evidence must name the run and artifact.

## KVM dan emulator

- Sandbox agen **tidak** menyediakan `/dev/kvm`; uji emulator tidak dijalankan di sandbox.
- GitHub Actions `ubuntu-24.04` **menyediakan** `/dev/kvm`. Workflow `instrumented.yml`,
  `device-matrix.yml`, dan `vpn-integration.yml` memverifikasinya dan gagal keras
  bila tidak ada.
- Jangan menyatakan "tes emulator tidak bisa dijalankan di CI"; yang benar: tidak bisa
  dijalankan di sandbox agen, tetapi bisa di GitHub Actions.
- `tools/leak-lab` (SIMULATION) adalah arsip historis dan tidak berjalan di CI.

## Verifikasi jaringan dan artefak

- **VPN nyata** — `.github/workflows/vpn-integration.yml`
  (**VPN integration (real Cloudflare)**): `VpnIntegrationTest` melakukan
  registrasi WARP nyata, menuntut handshake sesi baru, memeriksa route IPv4/IPv6,
  transport VPN, resolver DNS, trace egress dual-stack, dan DNS canary dengan
  kontrol positif pcap. Capture hanya `udp port 53`; DoH/TCP DNS belum dicakup.
- **Device matrix** — `.github/workflows/device-matrix.yml` (API 24/29/35).
- **Artefak AAR** — `VelumAarProvenanceTest` membandingkan SHA-256
  `app/libs/tunnel-*.aar` dengan `third_party/wireguard-tunnel/SHA256SUMS`.
  `tools/verify_wireguard_aar.py` + workflow `WireGuard AAR provenance`
  memverifikasi komposisi sebenarnya: AAR Maven upstream + tiga class `GoBackend`
  yang dikompilasi dari source+patch dan identik byte-for-byte. Rebuild Gradle penuh
  tidak dipakai; lihat `third_party/wireguard-tunnel/README.md`.
- **Always-on** — `VelumAlwaysOn` memasang `GoBackend.setAlwaysOnCallback` dari
  `VelumApp.onCreate`; perilaku perangkat/OEM tetap **NOT VERIFIED**.
- Jangan menulis PASS untuk lapisan yang tidak dijalankan; lihat `docs/uji-leak.md`
  dan `docs/uji-prarilis.md`.

## Gate pengujian sebelum merge dan rilis

- Wajib menjalankan reusable workflow
  `rollinkxx/android-testing-infrastructure/.github/workflows/android-test.yml`
  (dipanggil `.github/workflows/infra-test.yml`) dan memastikan job
  `android / Build, lint, unit and instrumented tests` **sukses** pada commit
  yang akan di-merge/dirilis.
- Workflow ini berjalan pada PR ke `main`, push ke `main`, dan manual.
  `publish-release.yml` menolak rilis bila tidak ada run gate sukses untuk
  commit tag.
- `VPN network conditions` (`.github/workflows/vpn-conditions.yml`) wajib sukses
  pada SHA tag yang sama: airplane mode, Wi-Fi off/on, dan degradasi delay/throttle
  harus hijau tanpa SKIP. Dipromosikan 2026-12-24 setelah 5 run hijau berturut-turut.
- Jangan memakai pengujian lokal sebagai bukti merge/rilis; gunakan runner
  GitHub Actions.
- **Matriks pra-rilis wajib**: sebelum setiap rilis APK, jalankan
  `docs/uji-prarilis.md` secara utuh (identitas artefak, instalasi/pembaruan,
  matriks perangkat, kondisi jaringan, siklus hidup/UI, keamanan otomatis).
  Baris wajib yang `NOT RUN` memblokir rilis; baris manual yang `NOT RUN`
  dicatat sebagai risiko residual. Delegasikan ke tim: QAG (tes + matriks
  perangkat), SEC (keamanan + privasi), AUD (audit delta), OPS (jalur rilis),
  UIX (regresi UI).

## Known findings and risks

- `BUG-CI-001`: lint errors were previously suppressed by `continue-on-error: true` in `.github/workflows/build.yml`. The local remediation removes that suppression; verify the remediation in CI before marking it fully verified.
- Lifecycle, network-transition, OEM, Doze, Always-on VPN, Lockdown VPN, and device-specific behavior remain test gaps unless a later report changes their status.
- Certificate pin rotation is an operational requirement; consult the latest audit and `SECURITY.md` before release work.
- `POT-BOOT-001` (historis): `BootReceiver` tidak lagi terdaftar di manifest sejak
  v1.0.0, jadi temuan ini tidak berlaku pada runtime saat ini. Lihat laporan
  2026-12-16 F-16 sebelum mendaftarkannya kembali.
- `UI-THEME-001` ditutup di `v1.0.39` dan diperluas di `v1.0.40`: tiga tema
  (default Hardware Console 3D), pemilih di chip kanan atas. `UI-THEME-002`
  ditutup di `v1.0.40`: chip visual 34dp dengan touch target 48dp. Bukti CI ada di
  ledger (`docs/audits/findings.md`); ganti tema pada perangkat fisik/OEM tetap
  **NOT RUN** (instrumented di Actions).
- `AUD-EXCL-002` ditutup di `v1.0.38`: kegagalan restart split tunnel kini
  menampilkan pesan dan menyelaraskan state; restart berjalan di `VelumAsync.worker`
  dan dilewati bila pengecualian efektif tidak berubah. Bukti CI ada di ledger;
  split tunnel pada perangkat fisik/OEM tetap **NOT RUN**.
- Use `docs/audits/findings.md` as the status ledger. Update status only with evidence and record the relevant commit.

## Change policy

- Inspect the relevant configuration and current diff before editing.
- Prefer minimal, focused changes.
- Do not modify production source code unless explicitly requested.
- Do not fix unrelated findings discovered incidentally.
- Run only validations relevant to the requested change; avoid full-suite runs when they are not necessary.
- Do not commit or push unless explicitly requested by the user.
- Before stopping, show the diff, validation results, and changed-file list.

## Reporting requirements

Every maintenance task should state:

- root cause;
- files changed;
- exact change;
- validations run;
- validation results;
- remaining limitations;
- confirmation that unrelated files were not changed.

## Audit handoff prompt

For a follow-up audit, use a delta-audit approach:

> Read `AGENTS.md`, `docs/audits/README.md`, the latest report, and `docs/audits/findings.md`. Inspect changes since the latest audited commit. Re-verify open or recently fixed findings and test only affected areas. Do not repeat a full audit of unchanged areas unless the new diff affects them. Do not modify production source code unless explicitly requested.

## Tim spesialis (struktur Manager → Tim)

Sejak 2026-12-12 workspace memakai 5 tim spesialis, satu conversation per tim, semuanya berbagi workspace `/workspace/project`. Manager memberi instruksi; tim tidak saling memberi instruksi dan tidak membuat tim baru.

| Kode | Tim | Conversation ID | Skill org yang disuntikkan |
|---|---|---|---|
| SEC | Keamanan & Kriptografi | `2f3696c2-055a-4249-a751-cca132e0b77f` | `security-review`, `coding-standards`, `error-handling`, `api-design`, `verification-loop` |
| UIX | UI/UX & Aksesibilitas | `20c8d0f1-62be-48ac-bf5a-e5c65323fe9d` | `android-clean-architecture`, `coding-standards`, `verification-loop` |
| AUD | Audit Forensik | `016f7aeb-6d64-4406-8903-1bf09a625f9b` | `production-audit`, `codebase-onboarding`, `architecture-decision-records`, `verification-loop` |
| QAG | Kualitas & Uji | `d250ee0a-d940-4b1f-aa80-1074c53a37a6` | `kotlin-testing`, `kotlin-patterns`, `verification-loop`, `e2e-testing`, `tdd-workflow`, `systematic-debugging` |
| OPS | Runtime, CI & Rilis | `e84c308b-5853-4a7c-b3a1-7516b52fd0af` | `coding-standards`, `architecture-decision-records`, `api-design`, `verification-loop` |

Setiap tim menerima **76 skill publik + subset org skill** di atas, disuntikkan sebagai `agent_context.skills` saat pembuatan. Skill yang bisa di-resolve saat runtime adalah katalog publik, katalog akun (repositori `rollinkxx/.agents`, tempat `verification-loop` dan skill gate lainnya berada sejak 2026-12-30), dan skill project di `.agents/skills/` bila repo memilikinya — repo ini tidak lagi punya direktori itu karena skill duplikat dihapus pada PR #224.

Dua skill gate Manager tersedia dari katalog akun dan wajib dipakai tim sebelum melapor selesai (lihat `team-charters/_KONTRAK-UMUM.md` §3 di deployment tim; direktori itu tidak ada di repo ini):

- `verification-before-completion` — tidak ada klaim selesai tanpa bukti segar.
- `definition-of-done` — status resmi `IMPLEMENTED`/`REVIEW_PENDING`/`CI_PENDING`/`MERGED`/`RELEASED`/`VERIFIED`/`PARTIAL`/`BLOCKED`; verdict pada commit A tidak berlaku untuk commit B.

Jumlah skill per percakapan mengikuti katalog akun dan skill project yang aktif, jadi angka pasti tidak dicatat di sini karena berubah setiap kali katalog diperbarui.

Fakta teknis yang memengaruhi charter: UI Velum berbasis **Android Views/XML** (`res/layout/*.xml`, `AppCompatActivity`), bukan Jetpack Compose — 0 referensi `androidx.compose` di `app/src` dan file build (diverifikasi 2026-12-12).

Manager (parent dari semua tim): conversation `91e8a29b-748d-424e-9db0-b02dd22eca51`.

Sumber kebenaran instruksi:

- Kontrak umum: `/workspace/project/team-charters/_KONTRAK-UMUM.md`
- Charter per tim: `/workspace/project/team-charters/<KODE>.md`
- Board koordinasi + lease tulis: `/workspace/project/team-reports/BOARD.md`
- Laporan tim: `/workspace/project/team-reports/<KODE>/`

Aturan delegasi wajib:

1. Setiap tugas harus self-contained: konteks, path, batasan, bukti yang diminta, format laporan. Tim tidak mewarisi konteks percakapan Manager.
2. Default READ-ONLY terhadap repo. Menulis ke repo hanya bila pesan tugas memuat `WRITE-LEASE: <KODE>`; satu lease aktif pada satu waktu, akhiri dengan `LEASE SELESAI: <KODE>`.
3. Tim wajib menulis satu baris `Skill: <nama>` lalu memanggil `invoke_skill` di awal setiap tugas; daftar skill wajib ada di charter. Skill yang terlewat = pelanggaran kontrak.
4. Klaim teknis wajib berlabel `[fakta]`/`[dugaan]`/`[asumsi]`/`[belum diverifikasi]` dengan bukti `path:baris`, perintah, atau output.
5. Layer uji yang tidak dijalankan berstatus NOT RUN, bukan PASS. Klaim "gate hijau" wajib menyebut run ID dan commit SHA.
6. Tim tidak commit, push, atau membuat PR. Manager yang mengeksekusi setelah review.
7. Laporan ditulis ke `team-reports/<KODE>/<YYYY-MM-DD>-<slug>.md`; ringkasan chat maksimal 15 baris.

Cara membuat tim baru:

```bash
cd /workspace/project/team-charters
python3 spawn_team.py --code <KODE> --title "<judul tim>" --charter <KODE>.md \
  --org-skills "skill-a,skill-b"
```

`--org-skills` mengambil objek skill dari `base_state.json` percakapan Manager (76 publik selalu ikut + skill org yang disebut). Alokasi per tim ada di tabel di atas; jangan menyuntik skill yang tidak relevan ke repo Android/Kotlin.

Catatan operasional (terverifikasi 2026-12-12 di runtime ini):

- Agent-server lokal: `http://localhost:60000`; auth `X-Session-API-Key` (nilai `SESSION_API_KEY` pada proses `openhands-agent-server`). Jangan cetak nilainya.
- Menghapus percakapan butuh **dua lapis**: `DELETE /api/v1/app-conversations/{id}` (app-server Cloud, record yang tampil di UI) **lalu** `DELETE /api/conversations/{id}` (agent-server, runtime + event). Urutan ini dipakai agar UI langsung bersih tanpa jendela entri hantu. Endpoint app-server tidak menghentikan sandbox selama masih ada percakapan lain yang memakainya.
- Percakapan sementara/probe wajib diberi `tags` yang menandai dirinya (mis. `kind: probe`) dan tidak boleh memakai judul default `Conversation <uuid>`. `spawn_team.py` menyediakan `--kind probe` untuk itu.
- Kebijakan push: **jangan push ke `main`**. Buat branch dulu (`git switch -c <nama-branch>`), commit di sana, baru push branch itu; PR dibuat dari branch tersebut. `main` lokal boleh berbeda dari `origin/main` selama belum dipush.
- `team-charters/` dan `team-reports/` sengaja disimpan **di luar repo** (`/workspace/project/`), bukan di dalam `velum/`. Kalau ingin diveRSIkan, buat repo terpisah; jangan dicampur dengan kode aplikasi.
- `POST /api/conversations` menolak `tags` berupa list (HTTP 500, `'list' object has no attribute 'items'`); gunakan objek `{"key": "value"}`.
- `initial_message.run: false` tidak menahan eksekusi pada versi ini; conversation tetap berjalan.
- Judul conversation tidak tersimpan saat create; set lewat `PATCH /api/conversations/{id}` dengan `{"title": "..."}`.


## Verifikasi VPN nyata — wajib sebelum rilis

- Jalur inti Velum wajib diuji oleh `.github/workflows/vpn-integration.yml`
  (workflow bernama **VPN integration (real Cloudflare)**). Tes
  `VpnIntegrationTest` membuat registrasi WARP nyata, menunggu handshake
  WireGuard yang lebih baru daripada awal sesi, memeriksa route IPv4/IPv6,
  transport VPN Android, resolver DNS, trace egress IPv4/IPv6, dan DNS canary.
- DNS leak hanya boleh dinyatakan terverifikasi bila packet capture memuat
  kontrol positif yang dikirim sebelum VPN dan tidak memuat nama canary dari
  aplikasi. Pcap kosong atau tes yang tidak menghasilkan canary adalah
  **NOT VERIFIED**, bukan PASS.
- Workflow instrumentasi umum mengecualikan `VpnIntegrationTest` dengan
  `android.testInstrumentationRunnerArguments.notClass`; integrasi jaringan
  dijalankan satu kali pada workflow khusus agar tidak terjadi registrasi
  Cloudflare ganda dalam run yang sama.
- `publish-release.yml` wajib menemukan run sukses
  `Android tests (infrastructure)` DAN
  `VPN integration (real Cloudflare)` pada SHA tag yang sama. Hasil dari
  commit lain tidak berlaku.
- API `api.cloudflareclient.com/v0a.../reg` adalah jalur konsumen yang tidak
  dipublikasikan sebagai API developer stabil. Setiap perubahan versi path,
  header, atau bentuk respons wajib diikuti pengujian registrasi dan handshake
  jaringan nyata.
- Emulator tidak membuktikan kompatibilitas seluruh perangkat fisik/OEM.
  Jangan menyatakan pengujian fisik, Doze, network handover, atau seluruh
  skenario DNS leak lulus kecuali ada run/bukti khusus. Catat sisanya sebagai
  NOT RUN / risiko residual.
- Kontrak dan alur endpoint dijelaskan di
  `docs/endpoint-connection-contract.md`.
