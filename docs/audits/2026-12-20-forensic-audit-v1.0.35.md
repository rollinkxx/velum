# Audit Forensik Delta — Velum (HEAD 2026-12-20, rilis v1.0.35)

- Tanggal audit: 2026-12-20
- Branch: `main`
- HEAD yang diperiksa: `e5a68a2abfaabb72d1dee60110e5551e76ad9d77`
- Sumber rilis terakhir: tag `v1.0.35` -> commit `675d9b226a5b1599fe863a16f7a727f8484a42b9`
- Baseline audit terakhir: `2621f4e07e437c5759a6fefb36965be2358a249b` (laporan `2026-12-19-forensic-audit-v1.0.31.md`)
- Environment: sandbox agen tanpa JDK, Android SDK, `/dev/kvm`, atau emulator; jaringan keluar tersedia; `gh` terautentikasi dengan token sesi.
- Sifat: audit delta + verifikasi ulang remediation 1.0.32-1.0.35. Remediasi 1.0.36 dikerjakan di branch terpisah (lihat bagian 8).

## 1. Ringkasan satu paragraf

Inti tunnel, storage, registrasi, dan rantai rilis tetap kuat. Delta dokumen `675d9b2..e5a68a2` tidak menyentuh source produksi. Audit menyeluruh atas delta kode `2621f4e..HEAD` (remediasi 1.0.32-1.0.35) mengonfirmasi `F-11`, `F-12`, `FA-01`, `FA-02`, `FA-03`, `FA-04`, `FA-05`, `FA-07`, `AUD-BOOT-DEAD-001`, dan `MNT-DEAD-004` tetap benar dan tidak menimbulkan regresi baru pada jalur kritis. Tidak ditemukan temuan Critical/High baru yang dapat diperbaiki tanpa keputusan desain atau verifikasi perangkat. Tiga temuan Low-Medium baru (validasi respons registrasi yang terlalu longgar dan kegagalan cepat konfigurasi tunnel) diperbaiki di 1.0.36. Tiga baris ledger basi yang masih menunjuk kode yang sudah dihapus dikoreksi. Perangkat fisik/OEM, Doze, handover, Always-on/lockdown, kill switch, dan start `VpnService` bertipe `systemExempted` pada API 34/35 tetap **NOT RUN**.

## 2. Metode dan bukti yang benar-benar dijalankan

| # | Aksi | Hasil |
|---|---|---|
| 1 | `git status -sb`; `git log --oneline -15`; `git diff 675d9b2..HEAD` | working tree bersih; HEAD `e5a68a2` = `origin/main`; delta tag terakhir hanya commit dokumen `docs: record v1.0.35 ...` |
| 2 | `git diff --stat 2621f4e..HEAD -- app/src/main` | 22 berkas; termasuk penghapusan `BootReceiver`/`VelumDiagnostics`/`VelumRate` dan perubahan `ReconnectMonitor`, `VelumConnectionContract`, `Prefs`, `VelumTunnel`, `MainActivity`, `DashboardLayoutTuner` |
| 3 | `sha256sum --check third_party/wireguard-tunnel/SHA256SUMS` | `app/libs/tunnel-1.0.20260102-velum1.aar: OK` |
| 4 | `bash tools/verify_pin_expiry.sh` | exit 0; "6 pin SHA-256 terpasang; tanpa expiration (fail-closed)" |
| 5 | `bash tools/verify_release_identity.sh --tag v1.0.35` | exit 0; versionName `1.0.35`, versionCode `70` cocok tag |
| 6 | `python3 .github/scripts/periksa-dokumen.py` (sebelum bump) | `BERSIH: kelima pemeriksaan lulus` |
| 7 | `gh api actions/runs?head_sha=e5a68a2...` | `Android tests (infrastructure)` `50651402210`, `WireGuard AAR provenance` `50651401953`, `dokumen` `50651401885` sukses. `build`/`VPN integration`/`device matrix` tidak dipicu pada commit dokumen karena `paths`/`paths-ignore`. |
| 8 | `gh release view v1.0.35` | rilis publik (bukan draft), aset `Velum-1.0.35-{arm64-v8a,armeabi-v7a,x86_64}.apk` + `SHA256SUMS.txt` |
| 9 | Baca kode baris-per-baris | `VelumTunnel`, `VelumConnectionContract`, `VelumAsyncConnection`, `VelumAsync`, `VelumController`, `ReconnectMonitor`, `VelumHandshakeWatcher`, `VelumRecoveryClaim`/`Decision`, `VelumIntentPolicy`, `VelumStateGuards`, `EndpointProbe`, `VelumProbePolicy`, `VelumUpstream`, `VelumDoh`, `VelumPortFallback`, `VelumEndpointFallback`/`Choice`, `VelumApi`, `VelumRegistration`, `Prefs`, `PrefsMigration`, `VelumMigration`, `VelumAlwaysOn`, `VelumApp`, `VelumSplitTunnel`, `VelumAddress`/`Format`, `VelumIo`/`Log`, `MainActivity`, `PrismTrafficView`, `PremiumOrbView`, `DashboardLayoutTuner`, `VelumInsets`, semua workflow, `app/build.gradle.kts`, `libs.versions.toml`, `proguard-rules.pro`, manifest, `network_security_config.xml`, `backup_rules.xml`, `data_extraction_rules.xml` |
| 10 | Inspeksi AAR (`python3 zipfile`) | kelas `GoBackend`, `GoBackend$VpnService`, `GoBackend$AlwaysOnCallback` ada; `com.wireguard.crypto.KeyFormatException` tidak memuat nilai kunci di pesannya (tidak ada kebocoran kunci lewat `VelumLog.w/e`) |

Tidak dijalankan di sandbox: `testDebugUnitTest`, `assembleDebug/Preview/Release`, `lintDebug`, instrumentasi, emulator, perangkat. Bukti pengganti untuk kualitas kode adalah GitHub Actions pada PR/merge 1.0.36 (lihat bagian 8).

## 3. Delta sejak audit terakhir

- `675d9b2..e5a68a2` hanya commit dokumentasi; tidak ada perubahan source.
- `2621f4e..HEAD` (remediasi 1.0.32-1.0.35) mengubah:
  - `VelumRecoveryClaim` (token pemilik), `ReconnectMonitor` (token pada semua jalur release), `VelumRecoveryDecision` (DOWN foreground -> RECOVER), `VelumApp` (`isForeground`), `VelumTunnel` (RECOVER + `VpnService.prepare`), `VelumConnectionContract` (baseline handshake + toleransi jam mundur), `VelumHandshakeWatcher` (`nowEpochMs`), `EndpointProbe` (filter ingress saat simpan DoH), `Prefs` (pemetaan keystore vs storage; hapus kode mati), `VelumRegistration` (validasi v4/v6/peer key), `MainActivity` (sampel telemetri hanya saat UP; storage vs keystore), `DashboardLayoutTuner` dan `activity_main.xml` (kontrak layout v1.0.35).
  - Penghapusan subsistem mati: `BootReceiver`, `VelumDiagnostics`, `VelumRate`, `VelumTrafficDecision`, `resumeIfNeeded`, `reset`, `runStats`, `runAlwaysOnState`, `alwaysOnState`.

Verifikasi ulang tiap remediasi ada di bagian 5.

## 4. Temuan baru

### AA-01 — Validasi `public_key` registrasi menerima huruf/digit Unicode (Low-Medium, integritas data)

- Lokasi: `VelumRegistration.kt:95-108` (sebelum remediasi).
- Bukti: `isWireGuardKey` memakai `value.dropLast(1).all { it.isLetterOrDigit() || it == '+' || it == '/' }`. `Char.isLetterOrDigit()` mengembalikan `true` untuk huruf Unicode (mis. `é`), bukan hanya ASCII. Upstream dipin (`api.cloudflareclient.com`) sehingga risiko praktis rendah, tetapi respons cacat dapat tersimpan sebagai registrasi "sukses" dan gagal saat tunnel dibangun.
- Dampak: registrasi "sukses" yang tidak bisa dipakai; pengguna melihat kegagalan handshake tanpa sebab jelas.
- Remediasi 1.0.36: alfabet diperiksa eksplisit ASCII Base64; 43 karakter body + `=` wajib. Test `publicKeyUnicodeLetter_ditolak` dan `publicKeyTanpaPadding_ditolak`.
- Status: **Fixed (CI verification passed; PR HEAD `3541b8b` build `50656381450`, merge `700114d` build `50657123022`; dirilis v1.0.36)**.

### AA-02 — `addresses.v4` registrasi tidak menolak alamat interface yang tidak layak (Low-Medium, integritas data)

- Lokasi: `VelumRegistration.kt:75-77`.
- Bukti: `parse` hanya memanggil `VelumFormat.isIpv4(v4)`; `0.0.0.0`, `127.0.0.1`, dan `255.255.255.255` lolos. `isRegistered` hanya memeriksa non-kosong, sehingga nilai itu dipakai `VelumTunnel.buildConfig`.
- Dampak: tunnel dibangun dengan alamat interface yang tidak bisa dipakai; handshake gagal berulang dan pengguna harus "Setel ulang" manual.
- Remediasi 1.0.36: `VelumAddress.isUsableTunnelAddress` (menolak unspecified/loopback/broadcast terbatas, tetap menerima alamat privat WARP seperti `172.16.0.2`). Test `alamatV4Loopback_ditolak`, `alamatV4TidakTentu_ditolak`, `alamatInterfaceTunnel_yangLayak`.
- Status: **Fixed (CI verification passed; PR HEAD `3541b8b`, merge `700114d`, rilis v1.0.36)**.

### AA-03 — `buildConfig` menulis `null/32` bila alamat kosong (Low, robustness)

- Lokasi: `VelumTunnel.kt:356-363`.
- Bukti: `append(prefs.addressV4)` menerima `null` dan menulis literal `null`, lalu `parseAddresses` gagal dengan pesan WireGuard yang tidak menunjuk penyebabnya.
- Dampak: pesan kegagalan menyesatkan; tidak ada kebocoran atau bypass.
- Remediasi 1.0.36: `requireNotNull(prefs.addressV4)` dengan pesan jelas. Semua pemanggil sudah di balik `isRegistered`, jadi tidak ada perubahan perilaku normal.
- Status: **Fixed (CI verification passed; PR HEAD `3541b8b`, merge `700114d`, rilis v1.0.36)**.

## 5. Diverifikasi ulang (tetap berlaku)

- **F-11 (claim recovery)** — `VelumRecoveryClaim` memakai token; `release(token)` hanya melepas bila token masih pemilik; `ReconnectMonitor.stop` melepas token snapshot saja. `VelumConnectionContractTest.claimAtomik...` dan `claimRecoveryTetapEksklusif...` ada. Status: Fixed (CI v1.0.32).
- **F-12 (baseline handshake)** — `handshakeBaseline` memakai timestamp backend apa adanya, bukan `max(latest, now)`; `isFreshHandshake` menerima handshake setelah jam mundur bila berbeda dari baseline dan dalam toleransi 5 menit. Residual: jam perangkat salah lebih dari 5 menit tetap dapat menolak handshake sah (sama seperti batas backend). Status: Fixed (CI v1.0.32/1.0.33; residual terbatas).
- **FA-01 (DOWN eksternal)** — `downAction(expected, previousUp, appForeground)`: DOWN tak diminta saat sebelumnya UP dan aplikasi terlihat -> RECOVER sekali dengan backoff; DOWN saat latar -> CANCEL_INTENT. Izin VPN dicabut (`VpnService.prepare != null`) -> cancel. Trade-off yang tersisa: saat aplikasi terlihat, mematikan VPN lewat Settings dapat dilawan reconnect. Ini keputusan desain 1.0.33, bukan cacat baru. Status: Fixed (device pending).
- **FA-02 (keystore vs storage)** — `Prefs.open` memetakan hanya kegagalan `openEncrypted` ke `KeystoreUnavailableException`; migrasi/IO -> `StorageException`; UI menampilkan pesan terpisah. Status: Fixed (CI v1.0.32).
- **FA-03 (validasi registrasi)** — v4/v6/peer key divalidasi; 1.0.36 memperketat charset dan alamat interface (AA-01/AA-02). Status: Fixed (CI v1.0.32; CI pending 1.0.36).
- **FA-04 (sampel nol)** — `updateTrafficLabels(..., recordSample)` hanya menambah sampel saat UP. Status: Fixed (CI v1.0.32).
- **FA-05 (filter DoH saat simpan)** — `refreshCandidates` memfilter `isWarpIngressHost` sebelum menyimpan. Status: Fixed (CI v1.0.32).
- **FA-06 / SEC-PRIV-006 / SEC-DOC-001** — updater sudah dihapus; entri superseded. Status: Documented (superseded).
- **FA-07 / UI-J-003** — ScrollView adaptif + `DashboardLayoutTuner`; 12/12 `DashboardLayoutContractTest` lulus di v1.0.35 (build `50648060822`). Piksel/clipping perangkat tetap NOT RUN. Status: Fixed (CI; device pending).
- **F-17 (ingress hardcoded)** — `VelumUpstream.CANDIDATES` + `VelumProbePolicy` membatasi ke consumer WARP `162.159.192.0/24` dan IPv6 turunannya; perubahan ingress upstream butuh rilis. Status: Documented (operational risk).
- **AUD-EXCL-001** — mesin split-tunnel masih aktif dari `Prefs.excludedApps` meski UI pemilih aplikasi tidak ada. Residual risk diterima maintainer. Status: Documented (deferred UI).
- **AUD-DEAD-001** — resource tak terpakai (lint `UnusedResources`) belum dibersihkan. `lint.abortOnError=true`; 0 error. Status: Documented (deferred).
- **AUD-VERIFY-001** — status bar edge-to-edge dan tampilan perangkat fisik/OEM belum diverifikasi visual. Status: Potential (not verified).

## 6. Koreksi ledger basi

Tiga baris di `docs/audits/findings.md` masih menunjuk kode yang sudah dihapus pada 1.0.32. Diverifikasi dengan `grep` (0 referensi di `app/src/main`):

- `MNT-DEAD-003` menunjuk `VelumConnectionContract.connect/connectWithFallback`, `VelumEndpointFallback.tryPortFallback/tryValidatedEndpointFallback`, `EndpointProbe.invalidateFailedEndpoint`; semuanya tidak ada lagi. Status baru: **Fixed (removed in 1.0.32)**.
- `MNT-RESET-001` menunjuk `VelumController.reset()`; tidak ada lagi. Status baru: **Fixed (removed in 1.0.32)**.
- `POT-BOOT-001` menunjuk `BootReceiver`; tidak ada lagi. Status baru: **Documented (superseded: BootReceiver removed)**.

## 7. Tidak dijalankan dan alasan

- `./gradlew testDebugUnitTest`, `assembleDebug/Preview/Release`, `lintDebug`: sandbox tidak punya JDK/Android SDK. Bukti pengganti: gate CI pada PR/merge 1.0.36.
- Instrumentasi/emulator lokal: tidak ada `/dev/kvm`/emulator. Bukti pengganti: `Android tests (infrastructure)`, `VPN integration (real Cloudflare)`, `Android device compatibility matrix` di GitHub Actions.
- Start `VpnService` nyata pada API 34/35 dengan `foregroundServiceType="systemExempted"`: `VpnIntegrationTest` hanya berjalan pada API 31; device matrix API 24/29/35 menjalankan tes umum (bukan VPN nyata). Status: **NOT RUN**.
- Perangkat fisik/OEM, Doze, handover Wi-Fi<->seluler, Always-on/lockdown, kill switch, font scale perangkat, inset edge-to-edge: **NOT RUN**.

## 8. Remediasi 1.0.36

Dirilis sebagai `v1.0.36` (versionCode 71). Branch `fix/forensic-audit-2026-12-20`.

| Temuan | Perubahan | Status |
|---|---|---|
| AA-01 | `VelumRegistration.isWireGuardKey` ASCII Base64 eksplisit + panjang 44/`=`. | Implemented + unit test; CI verified |
| AA-02 | `VelumAddress.isUsableTunnelAddress` dipakai `VelumRegistration.parse`. | Implemented + unit test; CI verified |
| AA-03 | `VelumTunnel.buildConfig` `requireNotNull(addressV4)`. | Implemented; CI verified |
| Ledger | `MNT-DEAD-003`, `MNT-RESET-001`, `POT-BOOT-001` dikoreksi. | Docs |
| F-17, FA-01 trade-off, AUD-EXCL-001, AUD-DEAD-001 | Tidak diubah; risiko operasional/desain diterima. | Documented |

Gate yang wajib hijau pada HEAD PR dan SHA merge dicatat di laporan akhir / komentar PR.

## 9. Pernyataan perubahan

Tidak ada laporan audit historis yang diubah. Perubahan repository: tiga berkas source (`VelumAddress`, `VelumRegistration`, `VelumTunnel`), dua berkas test, `version.properties`, `CHANGELOG.md`, dokumen versi (`endpoint-connection-contract.md`, `uji-perangkat.md`, `rilis-github.md`), laporan ini, `docs/audits/findings.md`, dan `docs/audits/README.md`.


## 10. Verification matrix (executed) dan evidence rilis v1.0.36

### 10.1 PR HEAD `3541b8bb6384d1f8c4afed340dde20ea1f870457` (PR #191)

| Gate | Run | Hasil |
|---|---|---|
| build (`verifikasi (build, tes, lint)`) | `50656381450` | success |
| Android tests (infrastructure) | `50656381978` | success |
| VPN integration (real Cloudflare) | `50656381381` | success |
| Android device compatibility matrix (API 24/29/35) | `50656381353` | success |
| CodeQL | `50656381494` | success |
| dokumen | `50656381426` | success |
| test-coverage | `50656381395` | success |
| instrumented | `50656381472` | success |

`WireGuard AAR provenance` tidak dipicu pada PR karena `paths` filter; PR tidak menyentuh `app/libs/**`, `third_party/**`, atau `tools/verify_wireguard_aar.py`.

### 10.2 Merge SHA `700114df771e0804155940c49500eec527e00ae8` (push ke `main`)

| Gate | Run | Hasil |
|---|---|---|
| build | `50657123022` | success (job `assembleRelease (bertanda tangan)` sukses; artifact `app-release` 6.290.881 byte) |
| Android tests (infrastructure) | `50657123467` | success |
| VPN integration (real Cloudflare) | `50657123221` | success |
| WireGuard AAR provenance | `50657123010` | success |
| Android device compatibility matrix | `50657123089` | success |
| CodeQL | `50657123135` | success |
| dokumen | `50657123031` | success |

### 10.3 Publikasi `v1.0.36`

- Run `publish-release`: `50657741914` (success). Semua langkah sukses: validasi tag, `Siapkan tag`, verifikasi identitas tag, wajibkan infra/VPN/AAR pada commit tag, verifikasi versi & tanda tangan APK, bandingkan sidik jari dengan rilis sebelumnya, checksum, lampirkan, terbitkan.
- Tag: `v1.0.36` -> `700114df771e0804155940c49500eec527e00ae8`.
- Release: publik (bukan draft/prerelease), `publishedAt=2026-12-20T17:37:26Z`.
- Aset: `SHA256SUMS.txt`, `Velum-1.0.36-{arm64-v8a,armeabi-v7a,x86_64}.apk`.
- `sha256sum -c SHA256SUMS.txt`: ketiga APK `OK`.
- Signer APK (v2 cert SHA-256): `651e09a6de933f9a37e349011415bd2e646152eaed46fd387cefab3ed15c6c2a` (sama dengan rilis sebelumnya; subject memuat `Velum Release 0.1.6`, bukan `Android Debug`).
- Pin: 6 nilai SHA-256 ditemukan di `res/8G.xml` (nama terobfuskasi dari `res/xml/network_security_config.xml`).
- `versionName=1.0.36` ditemukan di `AndroidManifest.xml` (UTF-16LE); langkah "Verifikasi versi & tanda tangan APK" juga memvalidasi `versionCode=71` terhadap tag.

### 10.4 Lokal (sandbox tanpa JDK/SDK)

`sha256sum --check third_party/wireguard-tunnel/SHA256SUMS` OK; `tools/verify_pin_expiry.sh` exit 0; `tools/verify_release_identity.sh --tag v1.0.36` exit 0; `periksa-dokumen.py` BERSIH.

### 10.5 Tetap NOT RUN

Perangkat fisik/OEM, Doze, handover Wi-Fi<->seluler, Always-on/lockdown, kill switch, start `VpnService` bertipe `systemExempted` pada API 34/35, dan verifikasi piksel/inset pada perangkat. Ini bukan PASS.
