# Audit forensik menyeluruh — 16 Desember 2026

**Repository:** `rollinkxx/velum`
**Branch:** `main` (lokal = `origin/main`)
**Commit yang diaudit:** `e06f3091cfd03e2e1a0e7496b6ef5e7ffd075505`
(`feat(ui): interactive live traffic dashboard with byte units (#122)`, 2026-12-15T14:12:31Z)
**Versi sumber:** `versionName=1.0.4`, `versionCode=39`
**Sifat:** audit forensik read-only. Tidak ada kode produksi yang diubah.
**Environment auditor:** sandbox Linux tanpa JDK/Android SDK (`java` tidak ada), tanpa
`/dev/kvm`; jaringan keluar tersedia. Unit/instrumented test **tidak dijalankan lokal**;
bukti uji diambil dari GitHub Actions pada SHA di atas.

> **Verdict rilis (heuristik, `[asumsi]`): 55/100 — RISKY / belum layak rilis.**
> Empat temuan P1 harus diselesaikan lebih dulu (Always-on VPN tidak berfungsi, tidak ada
> jalur pemulihan in-app, APK v1.0.0 terbit tanpa gate VPN, dan klaim "aman" tidak
> didukung hasil uji). Skor ini penilaian prioritas, bukan pengganti daftar temuan.

> **Pembaruan remediasi (2026-12-16, sumber v1.0.5).** F-01 (Always-on), F-02
> (reset in-app + sanitasi state lama), F-04 (klaim/verifikasi egress), F-05
> (recovery pada DOWN yang diminta), F-06 (Keystore), F-09 (polling latar), F-10
> (filter path gate VPN), dan F-13 (baseline trace) diperbaiki. F-07 diperbaiki
> pada dokumen. F-08 diselesaikan lewat gate provenance komposisi
> (`WireGuard AAR provenance`): AAR vendored = AAR Maven upstream + tiga class
> `GoBackend` byte-identik. F-03 tetap catatan historis rilis v1.0.0.
> F-11, F-12, F-14 sebagian, F-15 sebagian, F-16 (kode mati), dan F-17 tetap
> risiko residual. Koreksi F-16: cold-start saat aplikasi dibuka memang dapat
> menyambung lewat `refreshState` → `onStateChange(DOWN)` → `recoverIfNeeded` bila
> `wasUp` true; yang tidak ada adalah auto-reconnect saat **boot** tanpa Always-on.
> Rilis remediasi: tag `v1.0.5` pada commit `c8b52e0` (`publish-release` run
> `49736035061`); gate pada SHA tag: infra `49734953115`, VPN integration
> `49734952550`, build bertanda tangan `49734952419`. Aset 3 APK + `SHA256SUMS.txt`
> terverifikasi `sha256sum -c`, sidik jari pembanding v1.0.0 sama. Always-on dan
> perilaku OEM/Doze/handover tetap **NOT VERIFIED** sampai ada uji perangkat.
> PR #123 ditutup pada 2026-12-16 sebagai superseded; pekerjaan AAR dipindahkan ke
> issue #126 dan branch `fix/forensic-findings-2026-12-15`.

---

## 1. Ringkasan eksekutif

HEAD adalah **aplikasi minimal satu tombol** hasil refaktor besar v1.0.0 (`68a309a`)
ditambah dashboard v1.0.2–1.0.4. Refaktor itu menghapus banyak komponen (ubin QS,
`AppExclusionActivity`, updater, `BootReceiver` dari manifest, dialog endpoint manual,
diagnostik) tetapi **menyisakan state persisten dan jalur kode lama yang tidak lagi punya
kontrol UI**. Akibatnya, selain beberapa cacat konkurensi baru, risiko terbesar bukan
"fitur hilang" melainkan **pengguna versi lama dapat terjebak pada konfigurasi yang tidak
bisa diperbaiki dari aplikasi**, dan **UI dapat mengklaim koneksi aman tanpa bukti egress
WARP**.

Yang terverifikasi baik: penyimpanan terenkripsi tanpa fallback polos, pinning TLS
dengan unit test dan gate rotasi, tidak ada cleartext/WebView/remote-exec, pembacaan
respons berbatas, penulisan registrasi atomik, gate rilis APK yang ketat, dan CI HEAD
hijau termasuk integrasi WARP nyata.

---

## 2. Bukti CI pada SHA yang diaudit

Query: `GET /repos/rollinkxx/velum/actions/runs?head_sha=e06f3091…` (API GitHub, 2026-12-16).

| Workflow | Run ID | Hasil |
|---|---|---|
| build | `49559937250` | success |
| Android tests (infrastructure) | `49559937931` | success |
| VPN integration (real Cloudflare) | `49559937295` | success |
| Android device compatibility matrix | `49559937557` | API 24, 29, 35 success |
| CodeQL | `49559937199` | success |
| dokumen | `49559937461` | success |

Rincian dari log/artifact (bukan asumsi):

- **Unit test:** 39 suite, **295 tes, 0 gagal, 0 skip**
  (`testDebugUnitTest`; mis. `VelumTrafficAccumulatorTest` 9, `VelumProbePolicyTest` 18,
  `VelumFormatTest` 24, `VelumRegistrationTest` 17).
- **Instrumented (infra, API 35):** `TEST-test(AVD) - 15.xml` = **5 tes, 0 gagal, 0 skip**
  (VpnIntegrationTest dikecualikan lewat `notClass`).
- **VPN integration:** `BUILD SUCCESSFUL`; langkah DNS menulis
  `PASS: kontrol positif tertangkap dan DNS canary aplikasi tidak terlihat pada egress UDP/53.`
  Capture hanya `udp port 53`; ini bukan bukti untuk DoH/TCP DNS (catatan cakupan, lihat F-14).
- **Lint/security scan:** lint sukses, actionlint 10/10 file tanpa error, zizmor sukses,
  MobSFScan menghasilkan SARIF — tetapi dijalankan `--no-fail` (advisory; F-14).
- **Build warning yang terlihat di log:** `EncryptedSharedPreferences`/`MasterKey`
  deprecated (`Prefs.kt`), `scaledDensity` deprecated (`TrafficGraphView.kt:31`),
  `TrafficRateScale` mengekspos `copy()` dari constructor privat.

Verifikasi lokal read-only yang berhasil dijalankan:

- `tools/verify_pin_expiry.sh` → exit 0 ("6 pin SHA-256 terpasang", tanpa expiration).
- `tools/verify_pin_chain.sh` → `PASS (CN=YE1,O=Let's Encrypt,C=US)`.
- `sha256sum app/libs/tunnel-1.0.20260102-velum1.aar` =
  `878e325e…acf33ae4`, sama dengan `third_party/wireguard-tunnel/SHA256SUMS`.
- Pemeriksaan statis: semua `R.string/R.id/R.drawable/R.color` yang dirujuk `app/src/main`
  ada (0 missing); 17 ID layout ada di portrait **dan** landscape.

**NOT RUN di sandbox:** unit/instrumented lokal, emulator, perangkat fisik/OEM, Doze,
handover jaringan, kill switch/Always-on pada perangkat.

---

## 3. Temuan

Label: `[fakta]` = diverifikasi statis/output perintah; `[dugaan]` = inferensi kuat yang
butuh uji runtime; `[asumsi]` = penilaian; `[belum diverifikasi]` = tidak ada bukti.

### P1 — harus diperbaiki sebelum rilis

#### F-01 — Always-on VPN sistem tidak berfungsi, tetapi UI menyuruh mengaktifkannya

- `[fakta]` Velum **tidak pernah** memanggil `GoBackend.setAlwaysOnCallback(...)`:
  `grep -rn setAlwaysOnCallback app/src` → tidak ada.
- `[fakta]` Library yang di-vendor hanya memicu tunnel Always-on bila callback itu diisi.
  Upstream `1.0.20260102`, `GoBackend.java:415-423`:
  `onStartCommand` menulis “Service started by Always-on VPN feature” lalu
  `if (alwaysOnCallback != null) alwaysOnCallback.alwaysOnTriggered();`
  Callback default `null` (`GoBackend.java:45`). Bytecode AAR memuat string
  `alwaysOnTriggered` dan `(Service started by Always-on VPN feature` — sesuai.
- `[fakta]` Aplikasi justru menyarankan fitur itu saat layanan ditolak sistem:
  `app/src/main/res/values/strings.xml:109` — `err_connect_closed`:
  “Periksa "Always-on VPN" dan blokir koneksi tanpa VPN …”.
- `[fakta]` Uji yang dulu memverifikasi Always-on/lockdown sudah dihapus:
  `app/src/androidTest/.../AlwaysOnLockdownTest.kt` (deleted di `ad16961`) dan
  `.github/workflows/leak-emulator.yml` (dihapus).
- `[dugaan]` Dampak: dengan Always-on aktif, sistem memulai `VpnService` tetapi tidak ada
  tunnel yang dibangun. Tanpa Lockdown, trafik pengguna dapat keluar langsung sementara
  pengguna mengira terlindungi; dengan Lockdown, konektivitas diblokir total. Keduanya
  bertentangan dengan maksud fitur dan dengan saran di UI.

**Perbaikan:** daftarkan `AlwaysOnCallback` saat proses mulai (idempoten, dengan intent
generation guard yang sudah ada), bangun tunnel + verifikasi handshake di callback itu,
atau hapus saran Always-on dari UI/dokumen. Tambahkan uji Always-on/lockdown nyata.

#### F-02 — Tidak ada jalur pemulihan in-app; state lama yang macet tidak bisa dibersihkan

Setelah v1.0.0, `AppExclusionActivity`, dialog endpoint manual, dan tombol “Daftar ulang”
hilang. Namun state berikut tetap dipersistensi dan **dipertahankan oleh `Prefs.clear()`**:

- `[fakta]` `manualEndpoint` (`Prefs.kt:63-65`, dipertahankan `Prefs.kt:275,280`) mengalahkan
  **seluruh** pemilihan otomatis: `Prefs.effectiveEndpoint` → `VelumProbePolicy.effectiveEndpoint`
  (`VelumProbePolicy.kt:314-317`) hanya melewati `forceWireGuardPort`, **tidak** memvalidasi
  ingress consumer. Proba dan fallback dilewati (`EndpointProbe.kt:48-52,92-95`;
  `VelumEndpointFallback.kt:81`). `[dugaan]` Pengguna yang dulu menyimpan endpoint manual
  `162.159.193.x` (Zero Trust) atau host yang kini mati akan gagal handshake terus-menerus
  tanpa cara mengosongkannya dari aplikasi.
- `[fakta]` `excludedApps` (`Prefs.kt:143-145`, dipertahankan `Prefs.kt:273,278`) masih
  dipakai membangun interface (`VelumTunnel.kt:357-358`). AAR memanggil
  `VpnService.Builder.addDisallowedApplication` (`GoBackend.class`), dan tidak ada
  penanganan `NameNotFoundException`. `[dugaan]` Bila paket yang dulu dikecualikan sudah
  di-uninstall, pembangunan tunnel gagal dan tidak bisa diperbaiki dari UI.
- `[fakta]` Registrasi lama yang dihapus server tidak pernah didaftarkan ulang otomatis:
  `ensureWarpEnabled` hanya mendaftar ulang bila `account.warp_enabled == false`
  (`VelumApi.kt:77-106`); 404/401 pada `GET /reg/{id}` ditelan dan tidak memicu registrasi
  baru. `finishConnectFailure` hanya membersihkan registrasi **baru** yang dibuat connect
  yang sama (`VelumController.kt:396-424`). Tidak ada aksi “Daftar ulang”.
- `[fakta]` `Prefs.clear()` sendiri mempertahankan `manualEndpoint` dan `excludedApps`,
  sehingga bahkan jalur reset (jika dipanggil) tidak menghapus pemicu di atas.

**Dampak:** pengguna upgrade dapat kehilangan kemampuan menyambung secara permanen; satu-
satunya jalan keluar adalah “Hapus data aplikasi”/reinstall — tidak didokumentasikan dan
tidak ditawarkan UI. Ini juga membuat dukungan sulit: tidak ada tombol untuk memulihkan.

**Perbaikan minimal:** tombol “Setel ulang koneksi” (hapus registrasi + `manualEndpoint` +
`excludedApps`, lalu daftar ulang), atau sanitasi `manualEndpoint` terhadap
`isWarpIngressHost` sebelum dipakai dan buang paket pengecualian yang tidak terpasang.

#### F-03 — APK publik v1.0.0 terbit tanpa bukti VPN integration pada SHA tag

`[fakta]` dari API runs/releases:

- Tag `v1.0.0` → `68a309a44986801a0409536bb1bff0b8431dc4ad`; release publik
  `v1.0.0` diterbitkan `2026-12-14T03:16:30Z` dengan 3 APK + `SHA256SUMS.txt`.
- Run `publish-release` pada `68a309a` = `49202786678`, **failure** pada step 7
  **“Wajibkan gate leak (emulator + simulation)”**; tidak ada run
  “VPN integration (real Cloudflare)” pada `68a309a` sama sekali.
- Dua run `publish-release` berikutnya sukses (`49203986576`, `49204118152`) berjalan dari
  **HEAD `c959f27`**, dan step gate-nya hanya
  **“Wajibkan gate Android tests (reusable workflow)”** — belum ada gate VPN. Workflow
  `vpn-integration.yml` baru ditambahkan setelahnya (`825003c`/`92e4cc1`).
- Artifact APK memang diambil dari run `build` pada `68a309a`, jadi APK-nya cocok dengan
  commit tag; yang tidak ada adalah **bukti integrasi WARP pada commit itu**.

**Dampak:** klaim “rilis diverifikasi VPN nyata pada SHA tag” tidak berlaku untuk rilis
publik pertama v1.0.0. Ini tidak bisa dibatalkan; harus dicatat dan diverifikasi ulang
(retro-run VPN integration pada `68a309a` jika masih diinginkan, atau nyatakan bahwa bukti
berlaku mulai v0.1.x tertentu/next release).

**Perbaikan proses:** gate saat ini (`publish-release.yml:93-102`) sudah benar untuk rilis
berikutnya (infra + VPN pada `TAG_SHA`); tambahkan pemeriksaan bahwa workflow VPN memang
ada untuk SHA tersebut, dan jangan menerbitkan tag dari commit yang belum punya run VPN.

#### F-04 — UI mengklaim “aktif dan aman” sebelum handshake, dan hasil trace `OFF` tidak pernah ditampilkan

- `[fakta]` `MainActivity.onConnectedVisual()` menulis
  `ui_hint_connected` — “Koneksi VPN aktif dan aman.” — saat `Tunnel.State.UP`
  (`MainActivity.kt:217-220`, `strings.xml:130`). `State.UP` dari `GoBackend` hanya berarti
  interface TUN dibuat; handshake baru belum tentu ada. Kode sendiri mengakui ini di
  `VelumTestDecision`/`test_no_data_hint`.
- `[fakta]` Auto-test tetap dijalankan dan hasilnya disimpan (`prefs.lastTest`), tetapi
  `MainActivity.showTest` dan `setTestTextRes` adalah **no-op**
  (`MainActivity.kt:177,179`). Satu-satunya hasil yang pernah surfaced ke pengguna adalah
  `NO_DATA` (`VelumController.kt:744`); `Kind.OFF` (trace membuktikan `warp=off`) dan
  `Kind.FAILED` dibuang tanpa pesan.
- `[fakta]` Kontrak dokumen sendiri mewajibkan: “UI hanya menampilkan status tersambung
  sesudah handshake yang sesuai sesi baru terbukti”
  (`docs/endpoint-connection-contract.md` §3 butir 9).

**Dampak:** untuk aplikasi VPN, ini adalah klaim keamanan yang bisa salah: pengguna dapat
melihat “aktif dan aman” padahal egress bukan WARP (captive portal, endpoint tidak
meneruskan data, atau hasil OFF). Minimal, pesan harus menyatakan “terhubung, memverifikasi
lalu lintas…” sampai trace positif, dan hasil OFF/FAILED harus terlihat.

### P2 — penting, perbaiki segera setelah P1

#### F-05 — Restart yang “diharapkan” memicu recovery kedua (race nyata pada rotasi endpoint)

- `[fakta]` `VelumTunnel.onStateChange` menganggap **semua** DOWN yang bukan revoke
  eksternal sebagai alasan memanggil `ReconnectMonitor.recoverIfNeeded(TUNNEL_DOWN)`
  (`VelumTunnel.kt:200-214`). `restart()` sengaja menandai DOWN sebagai “expected”
  (`VelumTunnel.kt:281-292`) — tetapi tetap masuk ke cabang `else` yang memanggil recovery.
- `[fakta]` Rotasi endpoint pengguna (`VelumController.rotateEndpointAndReconnect`,
  `VelumController.kt:775-792`) memanggil `VelumConnectionContract.reconnect` →
  `VelumTunnel.restart`. Saat itu `prefs.wasUp == true` dan claim recovery **tidak** dipegang,
  sehingga `shouldSchedule(TUNNEL_DOWN, wasUp=true, registered=true, tunnelUp=false)` bernilai
  true (`VelumRecoveryDecision.kt:27-40`).
- `[dugaan]` Hasilnya dua state machine berjalan bersamaan: rotasi (worker controller) dan
  recovery (`ReconnectMonitor.connection()`), keduanya memanggil `up()/restart()` dan
  memasang `VelumHandshakeWatcher` sendiri. Ini bisa mereset handshake yang sedang ditunggu,
  menambah latensi, dan mengulang fallback port/host tanpa perlu.
- `[fakta]` Tidak ada unit test untuk klasifikasi expected/unexpected DOWN
  (`VelumStateGuardsTest` hanya menguji token counter).

**Perbaikan:** jangan panggil `recoverIfNeeded` untuk DOWN yang `expected`; atau berikan
token pemilik ke recovery (lihat F-11) dan klaim `bouncing` sebelum `restart` pada jalur
rotasi.

#### F-06 — Kegagalan Keystore membuat aplikasi crash saat dibuka

- `[fakta]` `VelumController` membuka `Prefs.of(app)` di constructor
  (`VelumController.kt:64`), dan `Prefs.of` melempar `KeystoreUnavailableException`
  (`Prefs.kt:299-303,336-348`). Constructor dipanggil langsung di `MainActivity.onCreate`
  (`MainActivity.kt:93`) tanpa `try/catch`; tidak ada `Application`/uncaught handler.
- `[fakta]` UI pemulihan yang dirancang (`err_keystore_title`, `err_keystore_body`,
  `btn_close_app`) sekarang tidak dipakai (`grep` → 0 referensi).
- `[dugaan]` Keystore tidak tersedia dapat terjadi setelah perubahan kunci layar,
  restore/perubahan kunci, atau korupsi Tink. Hasilnya crash loop sampai data aplikasi
  dihapus, padahal `Prefs` sengaja tidak pernah menghapus data otomatis.

**Perbaikan:** tangkap `KeystoreUnavailableException` di `onCreate`, tampilkan layar
pemulihan (string sudah ada), dan sediakan opsi “hapus registrasi lokal” eksplisit.

#### F-07 — Dokumen dan AGENTS.md menyesatkan (workflow uji & izin yang tidak ada)

- `[fakta]` `AGENTS.md:30` menyebut rilis terakhir `v0.1.24`; faktanya tag/release terakhir
  adalah `v1.0.0`, dan sumber sudah `1.0.4`. `AGENTS.md:57-59` menyatakan SIMULATION/EMULATOR/
  REAL DEVICE memakai `.github/workflows/leak-lab.yml`, `leak-emulator.yml`, `leak-real.yml`
  — ketiga file **tidak ada** (`ls .github/workflows`).
- `[fakta]` `docs/uji-leak.md` header (baris 3) sudah menyatakan ketiga workflow dihapus,
  tetapi tabel baris 33-34, §3 (baris 97-105), §3b (baris 168-171), dan §6 (baris 196-204)
  masih menyajikannya sebagai lapisan aktif; §3b juga merujuk
  `app/src/test/.../JalurLangsungTest.kt` yang sudah dihapus (`bb04f45`).
- `[fakta]` `PRIVACY.md` mencantumkan izin `RECEIVE_BOOT_COMPLETED` (baris 13) dan
  `REQUEST_INSTALL_PACKAGES` (baris 17), split tunneling (`<queries>`, baris 19-28),
  pemeriksaan pembaruan `api.github.com` (baris 52, 56), dan “Salin diagnostik”
  (baris 62-72) — semuanya tidak ada di manifest/kode HEAD. Manifest hanya memuat
  INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_SYSTEM_EXEMPTED.
- `[fakta]` `docs/adr/003-…md:15` dan `docs/specs/0.1.6-…` masih merujuk `VelumTileService`
  yang dihapus; `docs/uji-perangkat.md:31` mengandung literal `\n` yang merusak tabel dan
  M8 menyatakan “tanpa scroll” padahal layout memakai `ScrollView`; komentar
  `values/dimens.xml:9` juga menyatakan layar tidak menggulir.
- `[fakta]` `docs/uji-prarilis.md` bagian 4 mencantumkan API 31 pada device matrix, padahal
  `device-matrix.yml` menguji 24/29/35.

**Dampak:** audit berikutnya bisa memakai workflow yang tidak ada sebagai “gate”, dan
kebijakan privasi menyatakan izin/pengumpulan data yang tidak benar (over-disclosure).
AGENTS.md adalah memori repo; kesalahannya sistematis, bukan kosmetik.

**Perbaikan:** sinkronkan AGENTS.md ke HEAD (`v1.0.4`/`e06f309`), hapus bagian workflow yang
sudah tidak ada, perbarui PRIVACY.md ke izin/fitur aktual, dan perbaiki `uji-leak.md` agar
jelas historis (atau hapus bagian yang sudah tidak dapat dijalankan).

#### F-08 — AAR WireGuard tidak reproducible; build tidak memverifikasi checksum

- `[fakta]` `app/build.gradle.kts:160` memakai `implementation(files("libs/tunnel-…aar"))`;
  tidak ada verifikasi hash saat build. AAR 5,8 MB ini masuk git.
- `[fakta]` Inspeksi lokal: `classes.jar` berisi 38 kelas WireGuard yang diharapkan; string
  tambahan hanya notification/`startForeground`/`Velum VPN`/`com.rollinkxx.velum.MainActivity`;
  tidak ada `Runtime.exec`, `DexClassLoader`, telemetry, atau kelas asing. SHA256 AAR sama
  dengan `third_party/SHA256SUMS`.
- `[fakta]` PR #123 (saat audit masih terbuka; ditutup 2026-12-16, AAR → #126) melaporkan rebuild dari source+patch menghasilkan
  `Backend.class` yang **berbeda bytecode** dari AAR vendored. Akar masalahnya: AAR
  vendored bukan hasil `:tunnel:assembleRelease` penuh, melainkan AAR Maven upstream
  + tiga class `GoBackend` yang dikompilasi ulang dengan `javac -source 8 -target 8`.
  Perbandingan dengan build Gradle penuh karena itu tidak pernah bisa match.
- `[fakta]` Resolusi 2026-12-16: `tools/verify_wireguard_aar.py` memverifikasi
  komposisi itu byte-for-byte (gate run `49740633213` pada `2dc1130`), dan
  `publish-release` mewajibkan gate tersebut pada SHA tag.
- `[dugaan]` Perbedaan dapat berasal dari toolchain/debug info, bukan perubahan berbahaya,
  tetapi tanpa build reproducible klaim “hanya patch foreground” tidak dapat diaudit ulang
  oleh pihak lain.

**Perbaikan:** pin commit upstream + toolchain, verifikasi komposisi AAR di CI
(sekarang: `WireGuard AAR provenance`), simpan `SHA256SUMS`, dan wajibkan gate itu
pada rilis. Jangan merilis ulang AAR baru tanpa audit bytecode.

#### F-09 — Polling statistik terus berjalan saat aplikasi di latar

- `[fakta]` `MainActivity.onPause` hanya menyetel `dashboardVisible=false`
  (`MainActivity.kt:110-114`); `dashboardActive` tetap `true` sampai `onDestroy`
  (`MainActivity.kt:116-123`). Ticker memanggil `VelumTunnel.traffic()` setiap 3 detik saat
  tidak terlihat (`MainActivity.kt:48-67, 62-65`).
- `[fakta]` Total sesi disimpan di level proses (`VelumTrafficSession`), sehingga polling di
  latar **tidak diperlukan** untuk menjaga total; begitu pula sampel pertama saat resume
  sudah ditekan (`suppressNextRateSample`).
- `[dugaan]` Dampak: I/O JNI/binder + wakeup periodik selama aplikasi di latar, bertentangan
  dengan klaim “ringan”.

**Perbaikan:** hentikan ticker di `onStop` (atau saat `!dashboardVisible` dan layar mati),
lanjutkan di `onStart` dengan satu sampel penekan laju.

#### F-10 — Gate rilis bisa terblokir/terlewati karena filter path

- `[fakta]` `vpn-integration.yml:9-22` tidak memicu untuk `version.properties` (atau
  `settings.gradle.kts`/`build.gradle.kts` root). Commit rilis yang hanya menaikkan versi
  tidak akan punya run VPN pada SHA tag, sehingga `publish-release.yml:93-102` menolak
  rilis (atau mendorong orang menjalankan workflow manual/melewati gate).
- `[fakta]` `publish-release` mengambil artifact dari run `build` dengan `event=push`,
  `branch=main`; jika rilis ditandai dari commit dokumen/versi, run build tetap ada, tetapi
  run VPN tidak.

**Perbaikan:** tambahkan `version.properties`, `build.gradle.kts`, `settings.gradle.kts` ke
`paths`, atau jalankan kedua gate lewat `workflow_dispatch` otomatis pada tag.

### P3 — perbaikan lanjutan / risiko residual

#### F-11 — Claim recovery tidak memiliki pemilik

`[fakta]` `VelumRecoveryClaim` hanya `AtomicBoolean`; `release()` tidak memeriksa pemilik
(`VelumRecoveryClaim.kt:6-11`). `ReconnectMonitor.stop()` memanggil `bouncing.release()`
tanpa syarat (`ReconnectMonitor.kt:100-137`). `[dugaan]` Completion basi atau `stop()`
yang berjalan bersamaan dengan `recoverIfNeeded` baru dapat melepas claim milik pemilik
baru, memungkinkan dua recovery berjalan bersamaan. Gunakan token/generation pemilik.

#### F-12 — Baseline handshake memakai jam dinding

`[fakta]` `handshakeBaseline = max(latestHandshakeMs, nowEpochMs)`
(`VelumConnectionContract.kt:124-130`), dengan `latestHandshakeEpochMillis` dan
`System.currentTimeMillis()`. `[dugaan]` Jika pengguna memundurkan jam saat connect,
handshake baru (timestamp lebih kecil) tidak akan pernah `> baseline` → connect dinyatakan
gagal padahal handshake berhasil. Gunakan `elapsedRealtime` untuk batas sesi dan epoch
hanya untuk data backend, atau catat offset.

#### F-13 — Uji trace memakai baseline 0

`[fakta]` `runTraceTest` memanggil `awaitHandshake(HANDSHAKE_WAIT_MS)` tanpa
`baselineHandshakeMs` (`VelumController.kt:632-636`; default 0 di
`VelumConnectionContract.kt:96-101`), sehingga handshake sesi sebelumnya dapat meloloskan
pemeriksaan dan `rememberWorkingEndpoint()` mencatat endpoint yang belum diverifikasi sesi
ini. PR #123 sudah memperbaiki bagian ini; PR ditutup dan perbaikannya sudah masuk `v1.0.5`.

#### F-14 — Kualitas gate keamanan dan cakupan uji

`[fakta]` MobSFScan memakai `--no-fail` (log run `49559937931`), dependency-review
di-skip pada push, dan `JalurLangsungTest` (gate statis “tidak ada jalur jaringan langsung”)
telah dihapus. Unit test 295 tetapi `VelumController` (888 baris), `VelumTunnel`, dan
`ReconnectMonitor` hanya teruji sebagian (tidak ada tes untuk `onStateChange` expected-down,
`stop()`/claim, atau jalur registrasi ulang). Instrumented hanya 5 tes.

#### F-15 — Aksesibilitas & UI kecil

`[fakta]` Teks 8sp/9sp untuk versi/perangkat/label grafik
(`layout/activity_main.xml:440,449` dan beberapa 9sp), label sumbu grafik memakai lebar
tetap `60dp` (`TrafficGraphView.kt:32`) sehingga terpotong pada font besar; `ui_hint_connected`
(prematur, F-04); rotasi layar menghapus pesan karena `prevState` dimulai dari state aktual
(`VelumController.kt:77-82`) sehingga `onConnectedVisual/onDisconnectedVisual` tidak dipanggil;
`POST_NOTIFICATIONS` tidak pernah diminta saat runtime.

#### F-16 — Sisa kode/mati dan aset lama

`[fakta]` Setelah refaktor: `BootReceiver` **tidak terdaftar** di manifest mana pun dan
`RECEIVE_BOOT_COMPLETED` tidak diminta (`AndroidManifest.xml:5-9`), sehingga auto-reconnect
saat boot hilang meski `PRIVACY.md:13` mengklaimnya. `resumeIfNeeded()` tidak pernah
dipanggil (`VelumController.kt:251`), meskipun cold-start dapat pulih lewat
`refreshState`/`recoverIfNeeded`; `runTest`, `runStats`, `runAlwaysOnState`,
`VelumDiagnostics`, `VelumRate`, `VelumTrafficDecision` tidak dipakai produksi; setter
`update*`/`excludedApps`/`manualEndpoint` tidak pernah ditulis; proguard masih meng-keep
`VelumTileService` yang dihapus (`proguard-rules.pro`); puluhan string
(`update_*`, `reset_*`, `endpoint_*`, `excluded_*`, `tile_*`, `diag_*`, `test_*`) tidak
dipakai. Resource shrinker membuang sebagian pada release, tetapi kode/tesnya tetap menjadi
beban perawatan dan menyesatkan pembaca.

#### F-17 — Endpoint otomatis di-hardcode ke satu /24 consumer

`[fakta]` `VelumProbePolicy.isWarpIngressHost` hanya menerima `162.159.192.0/24` (+IPv6
pemetaan) dan `avoidEngageDns` memetakan host lain ke `162.159.192.1:2408`
(`VelumProbePolicy.kt:236-243,324-332`). `[dugaan]` Bila Cloudflare memperluas/menggeser
rentang ingress consumer, aplikasi akan tetap memakai 3 kandidat IPv4 tetap. Ini asumsi
operasional yang harus dipantau; jangan menganggapnya kontrak stabil.

---

## 4. Kekuatan yang terverifikasi (jangan dirusak saat remediasi)

- **Penyimpanan:** `EncryptedSharedPreferences` (AES256-SIV/GCM) + `MasterKey`; tidak ada
  fallback polos; transaksi `commit()` atomik untuk registrasi dan `clear()`; migrasi
  plaintext → terenkripsi dengan urutan aman (`Prefs.kt`, `PrefsMigration.kt`).
- **TLS/privasi jaringan:** pin SPKI 6 CA untuk `api.cloudflareclient.com`, tanpa
  `expiration` (fail-closed), diuji `VelumPinConfigTest`; cleartext mati; redirect API/DoH
  tidak diikuti; `Connection: close` menghindari soket pra-VPN; hanya 4 host HTTPS
  (`api.cloudflareclient.com`, `cloudflare-dns.com`, `www.cloudflare.com`,
  `one.one.one.one`).
- **Input/parsing:** `readUtf8Bounded` (64/256 KiB), parser IPv4/IPv6 ketat
  (`VelumFormatTest` 21 tes), DoH difilter `isGloballyRoutable` + ingress consumer,
  registrasi memvalidasi field wajib (`VelumRegistrationTest` 17 tes).
- **Konkurensi inti:** intent generation proses (`VelumTunnel`), `ConnectionOperationSlot`
  CAS, single-thread coordinator (`VelumAsync`), watcher handshake satu proses (tidak ada
  thread leak per koneksi).
- **Rilis:** APK ditandatangani kunci rilis (menolak debug/unsigned), sidik jari dibandingkan
  dengan rilis sebelumnya, `SHA256SUMS`, tag harus di `main`, gate infra + VPN + (PR #123)
  rebuild AAR; `verify_pin_chain` dan `verify_pin_expiry` berjalan.
- **Keamanan statis:** tidak ada WebView, `Runtime.exec`, `DexClassLoader`, atau endpoint
  HTTP; tidak ada kredensial hardcoded di `app/src/main`.
- **Uji:** 295 unit test hijau, device matrix API 24/29/35 hijau, dan VpnIntegrationTest
  nyata memverifikasi registrasi, handshake sesi baru, route IPv4/IPv6, transport VPN,
  DNS 1.1.1.1/1.0.0.1, trace WARP dual-stack, dan canary DNS.

---

## 5. Matriks verifikasi

| Area | Bukti | Status |
|---|---|---|
| Unit test HEAD | run `49559937931` (295/295) | **PASS (CI)** |
| Instrumented HEAD API 35 | run `49559937931` (5/5) | **PASS (CI)** |
| Device matrix API 24/29/35 | run `49559937557` | **PASS (CI)** |
| VPN integration nyata | run `49559937295` (BUILD SUCCESSFUL, canary PASS) | **PASS (CI, hanya UDP/53)** |
| Lint / actionlint / zizmor | run `49559937931` | **PASS (MobSF advisory)** |
| Pin chain & pin policy | lokal | **PASS (statis)** |
| Unit/instrumented lokal | sandbox tanpa JDK/SDK | **NOT RUN** |
| Always-on / lockdown | kode tidak mendaftarkan callback; uji dihapus | **FAIL (statis) / NOT VERIFIED (runtime)** |
| Boot auto-reconnect | `BootReceiver` tidak terdaftar | **NOT AVAILABLE** |
| Perangkat fisik/OEM, Doze, handover, kill switch | tidak ada runner | **NOT VERIFIED** |
| Provenance AAR | gate komposisi run `49740633213` | **PASS (CI)** |
| Keamanan runtime APK rilis | tidak ada APK HEAD; v1.0.0 tanpa gate VPN | **NOT VERIFIED** |

---

## 6. Hubungan dengan laporan/PR yang ada

- PR #123 (`0bdbb054`, ditutup; AAR → #126) sudah menangani: baseline trace sesi (F-13), log
  `Throwable` pada build non-debug, dan menambahkan gate rebuild AAR (F-08). Laporan ini
  **mengonfirmasi** temuan F-01/F-02/F-03-nya secara independen.
- PR #123 menyatakan F-03 (`BootReceiver`) “NOT APPLICABLE pada runtime saat ini”; audit ini
  setuju untuk runtime, tetapi menambahkan bahwa `PRIVACY.md` masih **mengklaim** fitur itu
  dan sisa kode/tesnya menyesatkan (F-07/F-16), jadi tetap perlu dibereskan.
- Temuan baru di luar PR #123: Always-on tidak berfungsi (F-01), jebakan state lama tanpa
  reset (F-02), klaim “aman”/OFF tak terlihat (F-04), recovery ganda pada rotasi (F-05),
  crash Keystore (F-06), polling latar (F-09), filter path gate VPN (F-10), dan
  ketidaksesuaian dokumen (F-07).

---

## 7. Urutan remediasi yang disarankan

1. **F-01** Always-on: daftarkan callback + verifikasi handshake, atau cabut saran fitur.
2. **F-02** Tambahkan aksi reset in-app (registrasi + manualEndpoint + excludedApps) dan
   sanitasi `manualEndpoint`/paket pengecualian.
3. **F-04** Ubah pesan menjadi “menghubungkan/memverifikasi” sampai handshake+trace positif;
   tampilkan OFF/FAILED.
4. **F-03** Catat bahwa v1.0.0 tidak punya bukti VPN pada SHA tag; jalankan VPN integration
   retro pada `68a309a` atau nyatakan cakupan bukti mulai rilis berikutnya.
5. **F-05/F-06/F-09** Perbaikan konkurensi/lifecycle; uji regresi untuk masing-masing.
6. **F-07/F-16** Sinkronkan AGENTS/PRIVACY/uji docs, hapus kode/string mati.
7. **F-08/F-10** Selesaikan reproducibility AAR dan rapikan filter gate rilis.
8. **F-14** Naikkan cakupan uji orkestrasi dan jadikan MobSF/dependency-review tegas.

---

## 8. Batas audit

- Tidak ada perubahan kode; laporan ini tidak memperbaiki temuan.
- Tidak ada uji lokal atau perangkat; semua klaim runtime yang tidak didukung bukti CI
  diberi label `[dugaan]`/`[belum diverifikasi]`.
- Temuan F-02 tentang `addDisallowedApplication` bergantung pada perilaku library yang
  di-vendor; AAR memanggil API itu dan tidak menangani `NameNotFoundException`, tetapi
  reproduksi pada perangkat belum dilakukan.
- Pemeriksaan AAR hanya statis (daftar kelas + string + SHA). Bukti bytecode penuh ada di
  PR #123 dan masih BLOCKED.
