# Audit Forensik Delta — 8 Desember 2026

**Repository:** `rollinkxx/velum`
**Branch yang diaudit:** `main`
**Commit yang diaudit:** `39069706cf02adbdd808fc61be2d5f4401ccf974` (tag `v0.1.13`)
**Branch perbaikan:** `fix/audit-forensik-0.1.14`
**Commit perbaikan:** `7dea6a64002fca1a6a3826e52b6f8201ef1daf04` (kode) + `9cb24354` (dokumen)
**Pull request:** [#64](https://github.com/rollinkxx/velum/pull/64)
**Tanggal:** 2026-12-08
**Sifat:** delta-audit + audit forensik area yang berubah + diskusi multi-model.

> **Kesimpulan.** Tidak ditemukan kerentanan keamanan baru yang terkonfirmasi pada HEAD.
> Enam temuan kualitas/kor­ekt­ness terkonfirmasi (F1–F5, F7), satu risiko operasional
> terkonfirmasi yang sengaja ditunda (F6), dan dua temuan yang diajukan model ditolak
> sebagai false positive setelah verifikasi sumber. Perbaikan F2, F3, F4, F5, F7 serta
> penandaan/dokumentasi F1 sudah diterapkan pada commit di atas. Verifikasi perangkat
> tetap **tidak tersedia** (tidak ada `/dev/kvm`, emulator, atau `adb`); verifikasi
> instrumentasi hanya dapat dilakukan di GitHub Actions.

## 1. Lingkungan

- Debian GNU/Linux 13 (trixie) x86_64, 4 vCPU, RAM 15 GiB.
- OpenJDK 21.0.13.1, Gradle Wrapper 9.6.0, AGP 9.4.0, Kotlin 2.3.21.
- Android SDK platform `android-37.2` (alias `android-37`), build-tools 36.0.0.
- Tidak ada `/dev/kvm`, emulator, maupun `adb`. Semua klaim runtime perangkat tetap
  **NOT VERIFIED**.

## 2. Ruang lingkup dan metode

1. Baseline audit terakhir: `docs/audits/2026-09-21-comprehensive-audit.md`
   (commit `45e72840eec5019b5fe0e0a20ed2946a8628929e`).
2. Delta: 54 commit sejak baseline, mencakup refactor koneksi async (PR #54),
   workflow `publish-release`, fallback endpoint, DoH filtering, dan perubahan UI 0.1.13.
3. Seluruh 34 berkas Kotlin produksi (±9.300 baris), manifest, `network_security_config.xml`,
   aturan R8, backup rules, `app/build.gradle.kts`, `libs.versions.toml`, dan enam workflow
   GitHub Actions dibaca ulang; klaim laporan lama tidak diterima sebagai bukti.
4. Verifikasi lokal: unit test JVM, lint, build preview R8, checksum AAR, gate pin,
   gate identitas rilis, `git diff --check`.
5. Diskusi multi-model (ronde 1 kritik per temuan, ronde 2 keputusan):
   - Groq `openai/gpt-oss-120b`
   - Cloudflare Workers AI `@cf/meta/llama-3.3-70b-instruct-fp8-fast`
   - Cloudflare Workers AI `@cf/openai/gpt-oss-120b`
   - NVIDIA NIM `nvidia/nemotron-3.5-lightning-30b-a3b` (mode non-thinking)
   - Model NVIDIA yang lebih besar (`moonshotai/kimi-k3.1-pro`, `mistralai/mistral-large-4-1t-a52b`)
     tidak menghasilkan jawaban dalam batas waktu; dicatat sebagai keterbatasan, bukan bukti.

## 3. Temuan terkonfirmasi dan tindakan

| ID | Temuan | Bukti | Tindakan | Status |
|---|---|---|---|---|
| `BUG-IPV6-001` (F2) | Port fallback async memotong host dengan `substringBeforeLast(':')`. Untuk kandidat `[2606:4700:100::1]:500` hasilnya `[2606:4700:100::1]`; `VelumFormat.isIpv6` menolak `[`/`]`, `VelumEndpointChoice.endpointFor` mengembalikan `null`, sehingga kandidat IPv6 dilewati tanpa suara. | `VelumAsyncConnection.kt` (Stage.PORT, sebelum perbaikan); `VelumFormat.kt:isIpv6`; `VelumEndpointChoice.kt:endpointFor`. Terpicu hanya bila `VelumPortFallback.hostFor` tidak menemukan anycast IPv4. | Host diambil lewat `VelumFormat.hostPart`. Unit test regresi `portCandidateWithBracketedIpv6HostIsAppliedWithoutBrackets`. | **Fixed** (lokal; CI/device pending) |
| `BUG-ENDPOINT-001` (F7) | Sukses tahap PRIMARY tidak memanggil `rememberWorkingEndpoint`; hanya fallback yang mencatat bukti endpoint. Sambung lewat boot/ubin tidak menyimpan endpoint yang terbukti handshake. | `VelumAsyncConnection.watch`; `VelumController.finishConnect` (memanggil), `BootReceiver`/`VelumTileService` (tidak). | `rememberWorkingEndpoint` dipanggil pada semua sukses (idempoten). Unit test `primarySuccessRecordsVerifiedWorkingEndpoint`. | **Fixed** (lokal; CI/device pending) |
| `MNT-DEAD-002` (F3) | `VelumController.tryPortFallback`, `tryValidatedEndpointFallback`, dan konstanta `VERIFIED_HANDSHAKE_WAIT_MS`/`MAX_ENDPOINT_FALLBACKS`/`MAX_PORT_FALLBACKS` tidak dipanggil siapa pun (grep 0 pemanggil). Salinannya sudah menyimpang dari `VelumEndpointFallback` (tanpa substitusi host IPv6, tanpa `includeUnprobed`). | `grep -rn` seluruh `app/src`; tidak ada referensi. | 113 baris + 3 konstanta dihapus. | **Fixed** (lokal) |
| `MNT-DEAD-001` (F4) | `ConnectedSubtitle` tidak direferensikan; `RotatingTextPicker` hanya dipakai `ConnectedSubtitle` + test; `VelumRecoveryDecision.requiresTunnelDown()` tidak dipakai. Empat string `status_connected_variant_*` hanya dipakai `ConnectedSubtitle`. | `grep -rn`; sudah tercatat sebagai `VELUM-DEAD-001` di `arsip/AUDIT_REPORT_AUTONOMOUS.md`. | Tiga berkas dihapus (2 main + 1 test), 4 string dihapus, helper dihapus. | **Fixed** (lokal) |
| `MNT-DEAD-003` (F1/F8) | Jalur sambung sinkron `VelumConnectionContract.connect()`/`connectWithFallback()` beserta `VelumEndpointFallback.tryPortFallback()`/`tryValidatedEndpointFallback()` dan `EndpointProbe.invalidateFailedEndpoint()` tidak dipakai produksi (0 pemanggil). KDoc masih mengklaim jalur itu "satu-satunya pintu masuk". | `grep -rn "VelumConnectionContract.connect("` = 0; pemanggil produksi hanya `reconnect`, `HANDSHAKE_WAIT_MS`, `handshakeBaseline`, `awaitHandshake`. | Ditandai `@Deprecated` + KDoc diperbaiki; penghapusan total ditunda karena akan mencabut `VelumVerifiedChoice` (kelas keputusan murni) dan test-nya sekaligus (±350 baris). | **Documented; removal deferred** |
| `MNT-REDUNDANT-001` (F5) | `VelumHandshakeWatcher.Operation.cancel()` memiliki dua cabang if/else yang identik. | `VelumHandshakeWatcher.kt` sebelum perbaikan. | Disatukan menjadi satu blok; semantik (`completed` lebih dulu) dipertahankan. | **Fixed** (lokal) |

## 4. Risiko terkonfirmasi yang sengaja ditunda

### `POT-BOOT-001` (F6) — `BootReceiver` menahan `goAsync()` melewati anggaran broadcast

`BootReceiver` mempertahankan `PendingResult` selama seluruh rantai `VelumAsyncConnection`:
handshake utama 8 dtk + hingga 3×7 dtk port fallback + 3×7 dtk host fallback + proba
DoH/RTT (hingga ±14 dtk). Dokumentasi Android menyatakan batas eksekusi tetap berlaku
antara `goAsync()` dan `finish()`, dan broadcast non-foreground diberi waktu sekitar
30 detik ("30 seconds or even a bit more").

**Bukti pengukuran yang ada:** `TODO.md` #77 mencatat pengukuran perangkat 0,8 detik pada
kasus normal; kasus terburuk (semua fallback gagal) belum pernah diukur.

**Keputusan:** tidak diubah pada rilis ini. Alternatif yang diusulkan model (memanggil
`finish()` lebih awal lalu mengandalkan `ReconnectMonitor`) memindahkan risiko proses
dibunuh sebelum tunnel naik — persis trade-off yang sudah ditolak maintainer di TODO 77.
Keduanya memerlukan pengukuran perangkat. Rekaman durasi boot tetap tersedia di layar
Diagnostik (`Prefs.bootRecord`, `VelumDiagnostics.decodeBoot`).

**Cara menutup temuan:** ukur `Boot` pada perangkat untuk skenario (a) jaringan normal,
(b) UDP 2408 diblokir, (c) DNS/DoH gagal; bila durasi melewati ±20 detik, ubah desain
dengan data tersebut.

## 5. Temuan potensial lain (tidak diubah)

| ID | Temuan | Alasan tidak diubah |
|---|---|---|
| `POT-NET-001` | Batas handshake kandidat fallback 7 dtk (naik dari 3 dtk) | Sudah dinaikkan pada 0.1.13; perilaku jaringan lambat tetap perlu network shaping di perangkat. |
| `POT-NET-002` | `ReconnectMonitor` memanggil `recoverIfNeeded` pada setiap callback jaringan saat DOWN sebelum cek debounce | Klaim `bouncing` mencegah tumpang tindih; reproduksi flapping memerlukan perangkat. |
| `POT-PERF-001` | `EndpointProbe.refresh()` pada jalur sambung dapat memakan ±14 dtk (DoH 2×4 dtk + RTT 6 dtk) sebelum percobaan handshake pertama, pada kondisi cache DoH basi | Optimisasi memerlukan pengukuran latensi nyata; bukan regresi rilis ini. |
| `MNT-RES-001` | Lint `UnusedResources`: 3 warna `title_*`, 6 warna palet ikon, string `notif_channel`/`notif_connected` | Kosmetik; `ic_launcher_colors.xml` didokumentasikan sebagai palet referensi. Dicatat, tidak dihapus. |

## 6. False positive yang ditolak setelah verifikasi

1. **`requireNotNull(candidate)` di `Stage.PORT` bisa crash** (diajukan model C). Tidak
   berlaku: `candidate` berasal dari `portCandidates: List<String>` (elemen non-null) dan
   dipanggil sebagai `attempt(Stage.PORT, portCandidates[i])`; tidak ada jalur `null`.
2. **`TileService.startActivityAndCollapse(PendingIntent)` dipanggil dari worker thread**
   (kekhawatiran awal auditor). Sumber AOSP `TileService.java` (branch `main`) menunjukkan
   method itu hanya memanggil binder `mService.startActivity(mTileToken, pendingIntent)`
   tanpa anotasi `@MainThread`/`@UiThread` dan tanpa pemeriksaan `Looper`. Tidak diubah.
3. **`onStateChange(DOWN)` pada `restart()` memicu recovery ganda.** `restart()` memegang
   kunci objek `VelumTunnel`; `ReconnectMonitor` memanggil `refreshState()` yang
   `@Synchronized` pada objek yang sama, sehingga menunggu `restart()` selesai dan melihat
   state `UP` → `shouldSchedule` false. Tidak terbukti sebagai bug.
4. **`attemptedEndpoint` tidak terpakai** (diajukan model A). Tidak benar: variabel dipakai
   untuk `VelumEndpointFallback.portCandidates(attemptedEndpoint, prefs)`.
5. **`cancel()` pada `ScheduledFuture` yang sudah selesai** (model A/C). Tidak berbahaya;
   `ScheduledFuture.cancel` pada future selesai adalah no-op.

## 7. Verifikasi yang dijalankan

| Aktivitas | Perintah | Hasil |
|---|---|---|
| Unit test JVM | `./gradlew testDebugUnitTest` | **245 tes, 0 gagal, 0 error, 0 skipped** |
| Lint | `./gradlew lintDebug` | **0 error, 38 warning** |
| Build preview (R8 + shrink) | `./gradlew assemblePreview` | **BUILD SUCCESSFUL** |
| Checksum AAR WireGuard | `sha256sum --check third_party/wireguard-tunnel/SHA256SUMS` | `app/libs/tunnel-1.0.20260102-velum1.aar: OK` |
| Gate kedaluwarsa pin | `tools/verify_pin_expiry.sh` | `2027-03-31 (sisa 113 hari; warn<=120, fail<=90)` → warning, exit 0 |
| Gate identitas rilis | `tools/verify_release_identity.sh --tag v0.1.14` | `versionName=0.1.14 versionCode=15` |
| Whitespace diff | `git diff --check` | bersih |
| CI GitHub Actions (HEAD audit) | run `47358882685` | `verifikasi` dan `assembleRelease (bertanda tangan)` sukses |
| Instrumentasi (HEAD audit) | run `47847706192` | sukses |
| CI PR #64 — build/tes/lint | run [`48098888690`](https://github.com/rollinkxx/velum/actions/runs/48098888690) | **sukses** |
| CI PR #64 — instrumentasi (GMD atd31, API 31) | run [`48098888578`](https://github.com/rollinkxx/velum/actions/runs/48098888578) | **sukses: 5 tes, 0 gagal** (`BootReceiverTest` 1, `MainActivityLifecycleTest` 3, `TileServiceTest` 1) |
| CI PR #64 — CodeQL | run [`48098888570`](https://github.com/rollinkxx/velum/actions/runs/48098888570) | **sukses** |
| CI PR #64 — dokumen | run [`48098888585`](https://github.com/rollinkxx/velum/actions/runs/48098888585) | **sukses** |
| Perangkat/emulator | — | **BLOCKED** (tidak ada `/dev/kvm`/`adb`) |

## 8. Matriks verifikasi

| Area | Status | Bukti | Keyakinan |
|---|---|---|---|
| Identitas repository/HEAD | PASS | `main` @ `39069706…`, tag `v0.1.13` | Tinggi |
| Delta review (54 commit) | PASS | Diff dan seluruh source produksi dibaca | Tinggi |
| Unit test JVM | PASS | 245 tes, 0 gagal | Tinggi |
| Lint | PASS dengan warning | 0 error, 38 warning | Tinggi |
| Build R8 preview | PASS | `assemblePreview` sukses | Tinggi |
| Integritas AAR | PASS | SHA-256 OK | Tinggi |
| Gerbang pin | PASS (warning 113 hari) | `verify_pin_expiry.sh` | Tinggi |
| Kriptografi/penyimpanan | PASS statis | `EncryptedSharedPreferences`, backup exclusion, tanpa fallback plaintext | Sedang |
| API/TLS | PASS statis | HTTPS, redirect dimatikan, respons dibatasi, pin CA | Sedang |
| Fallback endpoint | PASS statis + unit test | `VelumAsyncConnectionTest`, `VelumVerifiedChoiceTest` | Sedang |
| Lifecycle/concurrency | NOT VERIFIED | Tanpa perangkat/stress test | Rendah |
| `BootReceiver` budget | **Risiko terkonfirmasi** | Dokumentasi Android + TODO 77 | Sedang |
| Perangkat/OEM/Doze/Always-on | BLOCKED | Tidak ada perangkat | Rendah |
| Rilis bertanda tangan lokal | NOT VERIFIED | Keystore rilis hanya di Secrets CI | Rendah |

## 9. Risiko residual

1. Perilaku runtime VPN, transisi jaringan, Doze, Always-on/Lockdown, dan OEM belum berubah
   statusnya: tetap **tidak terverifikasi** tanpa perangkat.
2. Pin-set kedaluwarsa 2027-03-31 (113 hari); rotasi wajib sebelum tanggal itu (gate aktif).
3. `BootReceiver` dapat melewati anggaran broadcast pada kasus semua-fallback-gagal.
4. APK bertanda tangan hanya dapat dibangun di CI; sidik jari penandatangan harus tetap
   sama dengan rilis sebelumnya (dijaga `publish-release.yml`).

## 10. Berkas yang berubah pada commit perbaikan

- `app/src/main/java/com/rollinkxx/velum/VelumAsyncConnection.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumController.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumHandshakeWatcher.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumConnectionContract.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumEndpointFallback.kt`
- `app/src/main/java/com/rollinkxx/velum/EndpointProbe.kt`
- `app/src/main/java/com/rollinkxx/velum/VelumRecoveryDecision.kt`
- `app/src/main/java/com/rollinkxx/velum/ConnectedSubtitle.kt` (dihapus)
- `app/src/main/java/com/rollinkxx/velum/RotatingTextPicker.kt` (dihapus)
- `app/src/test/java/com/rollinkxx/velum/RotatingTextPickerTest.kt` (dihapus)
- `app/src/test/java/com/rollinkxx/velum/VelumAsyncConnectionTest.kt`
- `app/src/test/java/com/rollinkxx/velum/VelumConnectionContractTest.kt`
- `app/src/main/res/values/strings.xml`
- `version.properties`, `CHANGELOG.md`, `docs/uji-perangkat.md`, `docs/rilis-github.md`

Tidak ada perubahan pada logika registrasi, kriptografi, pinning, atau manifest.

## Referensi

[1]: https://github.com/rollinkxx/velum/tree/39069706cf02adbdd808fc61be2d5f4401ccf974 "HEAD yang diaudit"
[2]: https://developer.android.com/reference/android/content/BroadcastReceiver#goAsync() "BroadcastReceiver.goAsync — batas eksekusi broadcast"
[3]: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/service/quicksettings/TileService.java "AOSP TileService (startActivityAndCollapse)"
[4]: https://developer.android.com/develop/connectivity/vpn "Android VPN developer guide"
[5]: https://docs.github.com/en/actions/writing-workflows/workflow-syntax-for-github-actions "GitHub Actions workflow syntax"

## Addendum — 2026-12-08: pin expiration dihapus (PR #65)

Atas keputusan maintainer setelah laporan ini, atribut `expiration="2027-03-31"` pada
`<pin-set>` **dihapus** (PR #65, `v0.1.15`). Pin kini berlaku tanpa batas (fail-closed);
risiko residual butir 2 di atas berubah dari "tanggal kedaluwarsa" menjadi "perubahan CA
sebelum APK baru terpasang". Gate `tools/verify_pin_expiry.sh` menjadi pemeriksa bentuk
pin, dan `pin-rotation.yml` tetap memverifikasi chain live setiap Senin. Detail ada di
`SECURITY.md` dan `docs/audits/findings.md` (`RISK-PIN-002`).
