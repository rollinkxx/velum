# Audit Forensik Menyeluruh — Velum (HEAD 2026-12-19, rilis v1.0.31)

- Tanggal audit: 2026-12-19
- Branch: `main`
- HEAD yang diperiksa: `2621f4e07e437c5759a6fefb36965be2358a249b`
- Sumber rilis terakhir: tag `v1.0.31` -> commit `82f0c024c6eaca8c81ae96da4aa2a6f5a45bf48a`
- Baseline audit terakhir (AGENTS.md): `1d0100e20697ce36af7f47145603e27bc7262ceb` (v1.0.6)
- Environment: sandbox agen tanpa JDK, Android SDK, atau emulator; jaringan keluar tersedia; `gh` terautentikasi dengan token sesi.
- Sifat: audit baca-saja. Tidak ada source produksi yang diubah. Deliverable: laporan ini (+ baris ledger baru).

## 1. Ringkasan satu paragraf

Production audit: 78/100, launchable with caveats. Rantai rilis v1.0.31 terbukti kuat: seluruh gate wajib (`Android tests (infrastructure)`, `VPN integration (real Cloudflare)`, `WireGuard AAR provenance`, `build`) sukses pada SHA tag yang sama, APK publik cocok checksum-nya, ditandatangani sertifikat rilis `651e09a6…` (bukan debug), memuat enam pin CA yang benar, dan chain pin live memverifikasi `YE2` pada 2026-12-19. Risiko utama yang tersisa bukan pada jalur rilis, melainkan pada ketahanan runtime jangka panjang: pemulihan otomatis setelah tunnel jatuh tanpa diminta (FA-01), claim recovery tanpa pemilik (F-11), baseline handshake berbasis jam dinding (F-12), plus jalur reconnect boot/process-death yang sudah mati (BootReceiver tidak terdaftar). Verifikasi perangkat fisik/OEM tetap NOT VERIFIED.

## 2. Metode dan bukti yang benar-benar dijalankan

Perintah/observasi yang saya jalankan pada sesi ini, beserta hasilnya:

| # | Aksi | Hasil |
|---|---|---|
| 1 | `git status --short`; `git rev-parse HEAD`; `git diff --stat 1d0100e..HEAD` | working tree bersih; HEAD `2621f4e` = `origin/main`; delta sejak baseline terakhir hanya UI/telemetri/layout/drawable/test/dokumen/`version.properties`, tidak menyentuh inti tunnel |
| 2 | `sha256sum --check third_party/wireguard-tunnel/SHA256SUMS` | `app/libs/tunnel-1.0.20260102-velum1.aar: OK` (`878e325e…`) |
| 3 | `bash tools/verify_pin_expiry.sh` | exit 0; "6 pin SHA-256 terpasang; tanpa expiration (fail-closed)" |
| 4 | `timeout 60 bash tools/verify_pin_chain.sh` | `pin chain: PASS (CN=YE2,O=Let's Encrypt,C=US)` |
| 5 | `bash tools/verify_release_identity.sh --tag v1.0.31` | exit 0; versionName `1.0.31`, versionCode `66`, cocok tag |
| 6 | `python3 .github/scripts/periksa-dokumen.py` | `BERSIH: kelima pemeriksaan lulus` |
| 7 | `gh api repos/rollinkxx/velum/actions/runs?head_sha=82f0c02…` | `build` 50472600355, `Android tests (infrastructure)` 50472600587, `VPN integration (real Cloudflare)` 50472600378, `WireGuard AAR provenance` 50472600347, `Android device compatibility matrix` 50472600351, `CodeQL` 50472600322, `dokumen` 50472600289, `publish-release` 50473087019 — semua `success` |
| 8 | `gh api …/runs/50473087019/jobs` | semua langkah gate (`Wajibkan …`, `Verifikasi versi & tanda tangan APK`, `Bandingkan sidik jari …`) `success` |
| 9 | `gh api …/runs/50472600587/jobs` | langkah `Emulator, install, launch and instrumented tests` `success` (gate infra bukan no-op) |
| 10 | `gh api …/runs/50472600378/jobs` | langkah `Verify DNS positive control and no VPN canary leak` `success` |
| 11 | Unduh `Velum-1.0.31-arm64-v8a.apk`; `sha256sum -c SHA256SUMS.txt` | checksum APK cocok |
| 12 | Parse APK Signing Block (v2/v3) + `openssl x509` | sertifikat penandatangan SHA-256 `651e09a6de933f9a37e349011415bd2e646152eaed46fd387cefab3ed15c6c2a`, subjek `CN=Velum Release 0.1.6`, sama dengan `SECURITY.md:74` |
| 13 | Pindai isi APK | keenam nilai pin ada di `res/*.xml`; `velum_vpn`, `com.rollinkxx.velum.MainActivity`, `api.cloudflareclient.com` ada di `classes.dex` |
| 14 | Inspeksi AAR (`zipfile`) | kelas `GoBackend`, `GoBackend$VpnService`, `GoBackend$AlwaysOnCallback` ada; penanda fork (`promoteToForeground`, `startForeground`, `velum_vpn`, `MainActivity`) ada; `.so` arm64/armeabi-v7a/x86/x86_64 utuh |

Tidak dijalankan (lihat §7): `testDebugUnitTest`, `assembleDebug/Preview/Release`, `lintDebug`, instrumentasi lokal, uji perangkat fisik.

## 3. Delta sejak audit terakhir

`git diff 1d0100e..HEAD` menyentuh: `activity_main.xml`, `layout-land` dihapus, drawable Prism, `values-h700dp/dimens.xml`, `strings.xml`, `colors.xml`, `themes.xml`, `VelumTrafficAccumulator.kt`, `MainActivity.kt` (jalur telemetri), beberapa test Robolectric/instrumentasi, dokumen, dan `version.properties` (1.0.6 -> 1.0.31). Tidak ada perubahan pada `VelumTunnel`, `VelumAsyncConnection`, `VelumConnectionContract`, `ReconnectMonitor`, `Prefs`, `VelumApi`, atau `network_security_config`. Karena itu temuan inti F-11/F-12/F-17 tetap berlaku dan diverifikasi ulang pada HEAD.

## 4. Temuan

Label status mengikuti `docs/audits/README.md`: `Fixed (...)`, `Documented (...)`, `Potential (...)`.

### 4.1 Baru

#### FA-01 — DOWN tak diminta saat sebelumnya UP membatalkan niat dan mematikan auto-reconnect (Medium, desain/availability)
- Bukti: `VelumTunnel.kt:213-231` memanggil `VelumRecoveryDecision.downAction(expected, previous == UP)`. `VelumRecoveryDecision.kt:33-37`: `previousUp -> CANCEL_INTENT`. Cabang `CANCEL_INTENT` menjalankan `cancelIntent(Prefs.of(ctx))` (menulis `wasUp=false`) lalu `ReconnectMonitor.stop(ctx)`.
- Efek: bila backend WireGuard jatuh tanpa diminta aplikasi (mis. layanan dihentikan sistem/OEM, kegagalan backend), aplikasi memperlakukan itu sebagai pencabutan niat pengguna, menghapus memo `wasUp`, dan menghentikan pemantau jaringan. Jalur `RECOVER` hanya tercapai ketika state sebelumnya bukan UP (praktis: saat proses lahir ulang). Akibatnya mode kegagalan paling penting — tunnel mati di tengah sesi — justru tidak dipulihkan otomatis.
- Catatan: perilaku ini dikunci test `VelumRecoveryDecisionTest.downEksternalSaatSebelumnyaUpMembatalkanNiat`, jadi kemungkinan disengaja untuk menghormati tombol Putuskan di Settings. Namun kode tidak dapat membedakan "pengguna mencabut" dari "sistem menghentikan layanan". Perlu keputusan maintainer: bedakan lewat `VpnService.onRevoke`/`isAlwaysOn`, atau pulihkan sekali dengan backoff lalu hormati niat.
- Status: Potential (not verified on device).

#### FA-02 — `Prefs.open` memetakan SEMUA exception ke `KeystoreUnavailableException` (Low–Medium, robustness/UX)
- Bukti: `Prefs.kt:353-365` menangkap `Exception` apa pun dari `openEncrypted` dan `PrefsMigration.run`, lalu melempar `KeystoreUnavailableException`. `PrefsMigration.kt:42-52` membungkus kegagalan commit baca/tulis ke `IOException`.
- Efek: kegagalan migrasi, disk penuh, atau race sementara dilaporkan ke pengguna sebagai "Penyimpanan aman tidak tersedia. Daftar ulang diperlukan." (`err_keystore_body`). Satu-satunya jalan keluar yang disebut adalah mendaftar ulang — tindakan destruktif — padahal `SECURITY.md:88-97` menegaskan aplikasi sengaja tidak mereset data otomatis. Pengguna dapat terjebak tanpa diagnosis yang benar.
- Saran: bedakan kegagalan keystore dari kegagalan I/O/migrasi (mis. subclass terpisah), tampilkan pesan yang menyuruh mencoba lagi/nyalakan ulang tanpa menyarankan pendaftaran ulang untuk kasus I/O.
- Status: Potential (not verified on device).

#### FA-03 — Registrasi tidak memvalidasi format kunci/alamat sebelum disimpan (Low, data integrity)
- Bukti: `VelumRegistration.kt:63-86` hanya memeriksa field wajib tidak kosong (`wajib`) dan memvalidasi endpoint (`pickEndpoint`), tetapi tidak memvalidasi `addressV4`/`addressV6` dengan `VelumFormat` maupun `peerPublicKey` sebagai kunci WireGuard base64.
- Efek: respons upstream yang berbentuk benar tetapi berisi alamat/kunci rusak akan tersimpan sebagai "terdaftar" (`Prefs.isRegistered` hanya cek non-kosong), lalu gagal saat `VelumTunnel.buildConfig` dijalankan. Untuk registrasi yang sudah ada sebelumnya, kegagalan berulang tidak otomatis dibersihkan (butuh Setel ulang manual).
- Saran: validasi format di `parse` dan lempar `BadResponse` agar alur daftar-ulang otomatis bekerja.
- Status: Potential (not verified).

#### FA-04 — Ticker mengisi grafik dengan sampel nol saat terputus (Low, UX telemetri)
- Bukti: `MainActivity.kt:523-527` (cabang tidak-UP) memanggil `updateTrafficLabels(currentSession.reading, 0L, 0L)`; `updateTrafficLabels` di `MainActivity.kt:551` selalu memanggil `trafficView.addSample(downloadRate, uploadRate)`. `PrismTrafficView` menampilkan "MENUNGGU TELEMETRI" hanya ketika `samples.size < 2` (`PrismTrafficView.kt:188-205`).
- Efek: setelah `onDisconnectedVisual` membersihkan sampel, dua tick berikutnya menambahkan `(0,0)` sehingga grafik menampilkan garis datar nol, bukan keadaan kosong. Kosmetik, bukan kebocoran data.
- Saran: jangan `addSample` saat `controller.state != UP`, atau panggil `clearSamples()` setelah sesi berakhir.
- Status: Potential (not verified on device).

#### FA-05 — Kandidat DoH disimpan tanpa filter ingress (Low, hardening)
- Bukti: `EndpointProbe.kt:167-174` menyimpan `ips = fetchDohAddresses().filter(isIpLiteral)` — hanya `isGloballyRoutable` (di `VelumDoh.parseTypes`) dan literal IP, tanpa `isWarpIngressHost`. Filter ingress baru diterapkan saat dipakai di `VelumProbePolicy.sanitizeDohCandidates` (`VelumProbePolicy.kt:5-15`).
- Efek: `Prefs.dohCandidates` dapat menyimpan alamat publik di luar `162.159.192.0/24`/`2606:4700:d0::/64` hingga 24 jam. Tidak menjadi kandidat tunnel karena disaring saat dipakai, tetapi memperbesar permukaan data yang tidak perlu disimpan.
- Saran: terapkan `isWarpIngressHost` saat menyimpan agar invariant "yang tersimpan = yang sah dipakai".
- Status: Documented (hardening, not a defect).

#### FA-06 — Ledger findings memuat entri basi yang menunjuk kode yang sudah dihapus (Info, dokumentasi)
- Bukti: `SEC-PRIV-006` dan `SEC-DOC-001` di `docs/audits/findings.md` mengutip `MainActivity.kt:227/329-348` dan `UpdateChecker.kt:57/66-67`. Tidak ada `UpdateChecker` di `app/src/main` (grep hanya menemukan sisa key `Prefs` `update_*`); `PRIVACY.md:50-51` menyatakan updater dalam aplikasi sudah dihapus.
- Efek: pembaca ledger dapat mengira masih ada jalur update-check jaringan yang sebenarnya sudah tidak ada.
- Saran: tandai keduanya `Documented (superseded: updater removed)`.
- Status: Documented.

#### FA-07 — Layout tetap + inset edge-to-edge berpotensi memotong pada layar pendek (Low, UI potential)
- Bukti: root `activity_main.xml:2` adalah `LinearLayout` `match_parent` (bukan ScrollView) dengan tinggi tetap; `cardStack` memakai `layout_weight=1` dengan anak berk tinggi tetap (`prism_live_height` 128dp, `prism_ledger_height` 84dp). `VelumInsets.kt:23-48` MENAMBAHKAN inset `systemBars|displayCutout` ke padding root. Test Robolectric mengukur 360x640 **tanpa** inset (`MainActivityLayoutTest.kt:29-33`).
- Efek: pada perangkat pendek dengan status+nav bar, ruang efektif untuk `cardStack` dapat lebih kecil daripada tinggi minimum isinya, sehingga kartu dapat tumpang tindih dengan quick actions (cardStack `clipChildren=false`). Belum terbukti di perangkat.
- Status: Potential (not verified on device).

### 4.2 Diverifikasi ulang (masih berlaku, bukan baru)

- **F-11 (Potential, not verified)** — `VelumRecoveryClaim.release()` tidak memeriksa pemilik (`VelumRecoveryClaim.kt:8-10`); `ReconnectMonitor.stop()` memanggil `bouncing.release()` tanpa syarat (`ReconnectMonitor.kt:136`). `stop()` yang berjalan bersamaan dengan `recoverIfNeeded` milik pemilik baru dapat melepas claim pemilik baru, memungkinkan dua state machine recovery aktif. Saran: token/generation pemilik pada claim.
- **F-12 (Potential, not verified)** — `VelumConnectionContract.handshakeBaseline` memakai `System.currentTimeMillis()` sebagai lantai (`VelumConnectionContract.kt:129-130`); `VelumTunnel` menyimpan `upSinceEpochMs` dari jam dinding (`VelumTunnel.kt:199-200`). Jam yang mundur/maju dapat menolak handshake yang sah. Saran: basis monotonic (`elapsedRealtime`) untuk pagar utama, jam dinding hanya untuk tampilan.
- **F-17 (Documented, operational risk)** — ingress otomatis di-hardcode (`VelumUpstream.kt:159-166`, `VelumProbePolicy.kt:62-98`); perubahan ingress upstream butuh rilis.
- **MNT-DEAD-004 / AUD-DEAD-001** — diperluas: `BootReceiver.kt` tidak terdaftar di `AndroidManifest.xml` (tidak ada `<receiver>`), sehingga `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED` tidak pernah diterima; `VelumController.resumeIfNeeded()` (`:251`) tidak dipanggil siapa pun; `VelumDiagnostics` hanya dipakai `BootReceiver` yang mati; `VelumRate` (`VelumRate.kt`) tidak dipakai produksi; `VelumTrafficDecision` (`VelumStateGuards.kt:29`) tidak dipakai; `VelumController.reset()` (`:532`), `runStats()` (`:654`), `runAlwaysOnState()` (`:665`) tidak dipakai; `Prefs` masih menyimpan key `update_*`; banyak string `update_*`/`endpoint_*`/`sub_*`/`tile_label`/`diag_copied` tidak dipakai; entri katalog `wireguard-tunnel` tidak dipakai karena implementasi memakai AAR lokal.
- **AUD-EXCL-001** — engine split-tunnel masih aktif dari `Prefs.excludedApps` tanpa UI pemilih aplikasi di rilis ini (residual risk).
- **UI-J-003** — kartu live memakai tinggi tetap dengan baris 58dp berisi label 9/17/8/8sp (`activity_main.xml:74-90`); pada font scale 200% isi baris dapat terpotong. Test `dashboardFitsAtTwoHundredPercentFont` hanya memeriksa kontrol aksi bawah, bukan isi kartu live/ledger.

## 5. Matriks verifikasi

| Lapisan | Status | Bukti |
|---|---|---|
| Build, unit, lint, instrumentasi (gate infra) | PASS (CI, SHA tag) | run 50472600587; langkah emulator/instrumentasi `success` |
| VPN nyata (WARP) + dual-stack + DNS canary | PASS (CI, SHA tag) | run 50472600378; langkah "Verify DNS positive control and no VPN canary leak" `success` |
| Provenance AAR | PASS (CI, SHA tag) | run 50472600347 |
| Checksum AAR lokal | PASS (lokal) | `sha256sum --check` OK |
| Pin policy offline | PASS (lokal) | `verify_pin_expiry.sh` exit 0 |
| Pin chain live | PASS (lokal, 2026-12-19) | `verify_pin_chain.sh` -> YE2 |
| Identitas rilis/tag | PASS (lokal) | `verify_release_identity.sh --tag v1.0.31` exit 0 |
| Konsistensi dokumen | PASS (lokal) | `periksa-dokumen.py` BERSIH |
| APK publik: checksum + signer + pin + fork | PASS (lokal) | SHA256SUMS OK; signer `651e09a6…`; 6 pin ada; `velum_vpn`/`MainActivity` ada |
| Device matrix API 24/29/35 | PASS (CI, SHA tag) | run 50472600351 (emulator, bukan perangkat fisik) |
| Perangkat fisik/OEM | NOT RUN | tidak ada perangkat |
| Doze, handover jaringan, Always-on/lockdown, kill switch | NOT RUN | tidak diuji |
| Font scale 200% isi kartu, inset edge-to-edge layar pendek | NOT RUN | hanya Robolectric tanpa inset/isi kartu |

## 6. Kekuatan yang terverifikasi

- Tidak ada secret hardcoded; kredensial hanya di `EncryptedSharedPreferences` tanpa fallback polos (`Prefs.kt:353-378`), backup dikecualikan (`backup_rules.xml`, `data_extraction_rules.xml`, `allowBackup=false`).
- Pinning CA (bukan daun) untuk satu host sensitif, fail-closed tanpa `expiration`, dengan gate mingguan live — terbukti cocok pada 2026-12-19.
- Rilis mengambil artifact build yang sudah lolos gate, bukan membangun ulang; menolak APK debug, sidik jari berubah, versi tidak cocok, dan menuntut tiga run sukses pada SHA tag.
- AAR WireGuard reproducible: hanya tiga kelas `GoBackend` yang dipatch, sisa payload identik, gate provenance wajib.
- Log level sensitif mati di rilis (gerbang `BuildConfig.DEBUG` + R8), tanpa mencetak kunci/token.
- Perbaikan telemetri TELEMETRY-006 dan UI terakhir tercakup test unit (321+ tes) dan CI hijau.

## 7. Tidak dijalankan dan alasan

- `./gradlew testDebugUnitTest`, `assembleDebug/Preview/Release`, `lintDebug`: sandbox tidak punya JDK/Android SDK. Bukti pengganti: gate CI sukses pada SHA tag yang sama.
- Uji instrumentasi/emulator lokal: tidak ada `/dev/kvm` dan tidak ada emulator di sandbox; bukti pengganti: run GitHub Actions infra + VPN integration.
- Perangkat fisik/OEM, Doze, network handover, Always-on/lockdown, kill switch, font scale pada perangkat: tidak tersedia; tetap NOT VERIFIED.

## 8. Rekomendasi berurutan

1. Putuskan dan perbaiki FA-01: jangan hapus `wasUp` untuk DOWN eksternal yang bukan pencabutan pengguna; minimal pulihkan sekali dengan backoff saat `wasUp` masih true.
2. Perbaiki F-11: beri `VelumRecoveryClaim` token pemilik; `stop()` hanya melepas claim miliknya.
3. Perbaiki F-12: pakai `SystemClock.elapsedRealtime`/monotonic untuk baseline handshake; batasi pemakaian jam dinding.
4. Hapus atau daftarkan ulang subsistem boot (`BootReceiver`) dan `resumeIfNeeded`; jangan biarkan kode dan dokumen menjanjikan reconnect boot yang tidak berjalan.
5. Perbaiki FA-02 (bedakan keystore vs I/O) dan FA-03 (validasi format registrasi).
6. Perbaiki FA-04 (jangan suapkan sampel nol saat terputus) dan FA-05 (filter saat menyimpan DoH).
7. Tambah uji font-scale untuk isi kartu live/ledger dan uji layout dengan inset sistem; lalu verifikasi perangkat fisik.
8. Rapikan ledger (FA-06) dan dead code (MNT-DEAD-004 perluasan).

## 9. Pernyataan perubahan

Audit ini tidak mengubah source produksi. Perubahan repository hanya pada dokumentasi audit: laporan ini dan baris ledger baru di `docs/audits/findings.md` serta indeks `docs/audits/README.md`. Tidak ada commit atau push yang dilakukan.

## 10. Remediasi 1.0.32

Dirilis sebagai `v1.0.32` (tag `v1.0.32`, commit `26ca2c0fac74cfb27aa2ef726d8586f2ded26637`, versionCode 67). PR #183.

| Temuan | Perubahan | Status |
|---|---|---|
| F-11 | `VelumRecoveryClaim` memakai token pemilik; `release(token)` hanya melepas claim miliknya. | Fixed (CI) |
| F-12 | Baseline handshake = timestamp backend terakhir bila > 0, selain itu waktu mulai; tidak lagi `max(latest, now)`. | Fixed (CI; backward-jump residual) |
| FA-02 | Keystore vs storage/migrasi dipisah; `StorageException` + pesan UI khusus. | Fixed (CI) |
| FA-03 | Validasi IPv4/IPv6 dan kunci WireGuard 44 karakter; `BadResponse`. | Fixed (CI + VPN nyata) |
| FA-04 | Sampel telemetri hanya saat UP. | Fixed (CI) |
| FA-05 | Filter ingress WARP saat menyimpan kandidat DoH. | Fixed (CI) |
| FA-06 | Key `update_*` dihapus; temuan lama superseded. | Fixed |
| AUD-BOOT-DEAD-001 | `BootReceiver`, `VelumDiagnostics`, `resumeIfNeeded`, `bootRecord` dihapus. | Fixed (CI) |
| MNT-DEAD-004 / AUD-DEAD-RESET | `VelumRate`, `VelumTrafficDecision`, `reset`, `runStats`, `runAlwaysOnState`, `alwaysOnState` dihapus. | Fixed (CI) |
| FA-01 | Tidak diubah; perilaku disengaja (tanpa Always-on VPN tidak ada reconnect latar). | Documented (design) |
| FA-07 / UI-J-003 | Tidak diubah; perlu keputusan desain scroll vs fixed dan verifikasi perangkat. | Deferred |
| F-17 | Tidak diubah; risiko operasional ingress hardcoded. | Documented (operational) |

Gate pada commit tag `26ca2c0`:

- build [`50588896794`](https://github.com/rollinkxx/velum/actions/runs/50588896794) (termasuk `assembleRelease` bertanda tangan)
- Android tests (infrastructure) [`50588897178`](https://github.com/rollinkxx/velum/actions/runs/50588897178)
- VPN integration (real Cloudflare) [`50588896753`](https://github.com/rollinkxx/velum/actions/runs/50588896753)
- WireGuard AAR provenance [`50588896849`](https://github.com/rollinkxx/velum/actions/runs/50588896849)
- publish-release [`50589449004`](https://github.com/rollinkxx/velum/actions/runs/50589449004)

Aset rilis: `Velum-1.0.32-arm64-v8a.apk`, `Velum-1.0.32-armeabi-v7a.apk`, `Velum-1.0.32-x86_64.apk`, `SHA256SUMS.txt`. Checksum ketiga APK diverifikasi ulang di sandbox (`sha256sum -c` OK). Sidik jari penandatangan diverifikasi workflow dan cocok dengan rilis sebelumnya.

Tidak dijalankan: perangkat fisik/OEM, Doze, network handover, Always-on/lockdown, kill switch, font scale perangkat, dan uji inset pada layar pendek. Status tetap NOT VERIFIED.
