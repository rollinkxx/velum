# AUDIT REPORT AUTONOMOUS — Velum

**Tanggal audit:** 2026-12-01
**Repository:** `velum-tunnel/velum`
**Branch:** `main`
**HEAD diaudit:** `02016e739bb89704f3a4c829cb8bc0c47c6a741c`
**Baseline audit terakhir:** `docs/audits/2026-09-21-comprehensive-audit.md` pada `45e72840eec5019b5fe0e0a20ed2946a8628929e`
**Pendekatan:** delta audit terhadap 7 commit sejak baseline, lalu pembacaan ulang seluruh source, manifest, resource, Gradle, R8, workflow CI, AAR lokal, dan unit test. Setelah toolchain resmi dipasang, seluruh verifikasi build/test/lint/contract/checksum/docs dijalankan. Verifikasi runtime perangkat tetap tidak dapat dijalankan karena environment tidak memiliki perangkat/emulator dan `/dev/kvm` tidak tersedia; `adb` 37.0.3 tersedia tetapi tidak ada device yang terhubung.

> **Kesimpulan singkat.** Tidak ada P0/P1 yang dapat dibuktikan pada environment ini. Audit statis menemukan **beberapa defect logika P2/P3** pada kepemilikan niat (intent), pembersihan operasi basi, padding layout, pemilihan endpoint manual, dan jalur pesan kegagalan. Delapan P2 sudah ditangani lokal dengan regression test: **VELUM-ENDP-001**, **VELUM-UI-001**, **VELUM-STATE-001/002/003**, **VELUM-ANR-001**, **VELUM-NET-001**, dan **VELUM-NET-002**. Build, **199 unit test**, lint, notification contract, checksum, docs gate, pin chain live, dan CI base `02016e7` **PASS**; verifikasi perangkat tetap **BLOCKED / NOT VERIFIED**, sehingga aplikasi **tidak boleh dinyatakan 100% bebas bug** dan belum dapat dinyatakan lulus verifikasi runtime.

---

## A. Executive Summary

Audit ini memakai pendekatan delta: seluruh perubahan sejak `45e7284` dibaca lebih dulu, lalu area yang tersentuh ditelusuri ke seluruh jalur pemanggilnya. Tujuh commit delta menyentuh workflow CI, `EndpointProbe`, `MainActivity`, `VelumController`, `VelumFormat`, `VelumStateGuards`, `VelumTunnel`, string, ikon, dan test. Perubahan tersebut tidak mengubah arsitektur besar, tetapi beberapa di antaranya menambah risiko baru pada state machine dan layout.

Hasil utama:

1. **BUG-CI-001 sudah diremediasi dan diverifikasi di CI pada HEAD ini.** `continue-on-error: true` sudah hilang dari step `Lint debug`; `abortOnError = true` tetap ada di Gradle. GitHub Actions run `35584579019` pada `02016e7` mencatat step `Lint debug` **success**.
2. **Tidak ditemukan secret hardcoded** di source, workflow, atau resource. Tidak ditemukan `BEGIN PRIVATE KEY`, token, atau password literal.
3. **AAR WireGuard lokal lolos checksum** (`878e325e...f33ae4`) dan `tools/verify_notification_contract.sh` **PASS**. Constant pool juga memuat `PendingIntent.getActivity`, `setContentIntent`, `setClassName`, target `com.rollinkxx.velum.MainActivity`, serta dua overload `startForeground`.
4. **Defect P2 kepemilikan niat (ditangani lokal):** `down()`/`unregister()` sekarang memeriksa generasi, `cancelIntent()` melaporkan kegagalan tulis durabel, dan operasi `up()` basi hanya mematikan tunnel bila niat terbaru OFF. Regression test PASS; stress test perangkat belum dijalankan.
5. **Defect UI P2 (ditangani lokal):** `VelumInsets.applySystemBars()` memanggil `setPadding()` dengan nilai inset saja, sehingga padding akar layout 20dp dari XML hilang. Sekarang padding awal disimpan dan inset ditambahkan; regression test PASS. Visual perangkat belum diverifikasi.
6. **Defect fungsional P2 (ditangani lokal):** menghapus endpoint manual tidak benar-benar kembali ke pemilihan otomatis karena `rememberWorkingEndpoint()` menyimpan endpoint manual ke `workingEndpoint`. Sekarang endpoint manual tidak ditulis sebagai `workingEndpoint`, dan nilai lama dibersihkan saat manual dihapus; regression test PASS. Runtime perangkat belum diverifikasi.
7. **Verifikasi otomatis berhasil setelah toolchain dipasang.** Temurin JDK 17.0.21.1+2, Android SDK platform 37.2/37.0, build-tools 36.0.0, platform-tools 37.0.3, dan Gradle 9.6.0 dipasang. Hasil: **199 unit test lulus (0 gagal/error/skip)**, `assembleDebug` PASS, `assemblePreview` (R8) PASS, `lintDebug` PASS dengan **0 error / 37 warning**, checksum PASS, notification contract PASS, docs gate PASS, dan `tools/verify_pin_chain.sh` PASS (chain live cocok dengan pin YE1). CI base `02016e7` PASS (build, verifikasi, CodeQL, signed release); perubahan lokal belum masuk CI.
8. **Cross-check dokumentasi resmi Cloudflare** (lihat F.7): parameter inti (port default 2408, MTU interface 1280, DNS 1.1.1.1, AllowedIPs full tunnel, virtual interface, `warp=on`, DoH) selaras. Dua gap P2 — **fallback port UDP 500/1701/4500** dan **kandidat ingress IPv6 `2606:4700:100::/48`** — sudah ditangani lokal dengan unit test; runtime/network-shaping belum diverifikasi. API registrasi consumer, header, body, dan bentuk respons **tidak dipublikasikan** di dokumentasi resmi yang dibaca, jadi tidak bisa dinyatakan “sesuai dokumentasi”; implementasi mengikuti perilaku klien/wgcf dan berstatus `[belum diverifikasi]`.
9. **Delapan P2 ditangani lokal dengan regression test:** VELUM-ENDP-001, VELUM-UI-001, VELUM-STATE-001/002/003, VELUM-ANR-001, VELUM-NET-001, dan VELUM-NET-002. Test baru: `VelumProbePolicyTest` (8), `VelumInsetsPolicyTest` (3), `VelumPinConfigTest` (3), `VelumIntentPolicyTest` (5), `VelumIntentStateTest` (4), `VelumPortFallbackTest` (4), plus perluasan `VelumDohTest`/`VelumUpstreamTest`/`VelumEndpointChoiceTest`. Sisa P2: rotasi pin.

Source produksi yang diubah hanya untuk delapan fix P2: `VelumProbePolicy.kt`, `Prefs.kt`, `VelumController.kt`, `MainActivity.kt`, `VelumInsets.kt`, `VelumTunnel.kt`, `VelumApi.kt`, `VelumConnectionContract.kt`, `BootReceiver.kt`, `ReconnectMonitor.kt`, `VelumTileService.kt`, `EndpointProbe.kt`, `VelumDoh.kt`, `VelumEndpointChoice.kt`, `VelumRegistration.kt`, `VelumUpstream.kt`, dan file baru `VelumInsetsPolicy.kt`/`VelumIntentPolicy.kt`/`VelumPortFallback.kt`. Selebihnya adalah regression test, `tools/verify_pin_chain.sh`, dan laporan ini. Tidak ada commit/push.

---

## B. Repository Information

| Item | Nilai |
|---|---|
| Repository | `velum-tunnel/velum` |
| Branch | `main` |
| HEAD | `02016e739bb89704f3a4c829cb8bc0c47c6a741c` |
| Baseline audit | `45e72840eec5019b5fe0e0a20ed2946a8628929e` (2026-09-21) |
| Tanggal audit | 2026-12-01 |
| Working tree awal | bersih (`git status --porcelain` kosong) |
| Working tree akhir | 34 file dimodifikasi + 20 entri untracked (termasuk `PLAN.md`, androidTest, skrip baru, laporan); **belum di-commit/push** |
| Remote | `https://github.com/velum-tunnel/velum.git` |
| Aplikasi | Klien Android Cloudflare WARP/WireGuard |
| Package/namespace | `com.rollinkxx.velum` |
| Versi | `version.properties`: `versionName=0.1.0`, `versionCode=1` |
| compileSdk / targetSdk / minSdk | 37 / 36 / 24 |
| AGP / Gradle | 9.4.0 / 9.6.0 |
| JDK uji | Temurin 17.0.21.1+2 |
| Android SDK uji | platform-tools 37.0.3; platforms android-37.2 dan android-37.0; build-tools 36.0.0 |
| Lokasi SDK | `/workspace/toolchain/android-sdk` (via `local.properties`, gitignored) |

### Delta commit sejak baseline

```text
02016e7 test: remove valid expanded IPv6 fixture
7cdea47 test: correct invalid IPv6 fixture
a4c783e fix: prevent background pulse and DNS lookup in IPv6 parser
b1736f3 Merge pull request #26 from velum-tunnel/fix/audit-state-and-error-handling
9847947 fix: close audit state and error handling gaps
9bb0db5 fix: clean up CI icon lint warnings
f72669a ci/docs: preserve audit handoff and enforce lint errors
```

### Berkas source yang berubah pada delta

| Berkas | Perubahan pokok |
|---|---|
| `.github/workflows/build.yml` | Pin runner `ubuntu-24.04`; hapus `continue-on-error` dari lint; label lint masih "advisori" di ringkasan |
| `.github/workflows/codeql.yml` | Pin runner |
| `.github/workflows/dokumen.yml` | Pin runner |
| `EndpointProbe.kt` | `tcpRttMs()` menolak host non-IP literal |
| `MainActivity.kt` | Guard pulse saat tidak terlihat/DOWN; keputusan trafik dipindah ke `VelumTrafficDecision` |
| `VelumController.kt` | `disconnect()`/`reset()` memakai `try/catch`; string error baru; pemanggilan `setWasUpDurable` |
| `VelumFormat.kt` | Parser IPv6 murni tanpa `InetAddress` |
| `VelumStateGuards.kt` | `ExpectedDownTransitions` dan `VelumTrafficDecision` |
| `VelumTunnel.kt` | Memakai `ExpectedDownTransitions`; `expectIfUp(state == UP)` |
| `strings.xml` | `err_disconnect`, `err_reset` |
| `VelumFormatTest.kt` | Test parser IPv6 |
| `VelumStateGuardsTest.kt` | Test guard transisi |
| `AGENTS.md`, `docs/audits/*` | Handoff dan baseline audit |

---

## C. Audit Coverage

Diperiksa:

- 34 berkas Kotlin `app/src/main/java/com/rollinkxx/velum/`.
- 18 berkas unit test `app/src/test/java/com/rollinkxx/velum/`.
- `AndroidManifest.xml`.
- Seluruh layout (`activity_main.xml`, `activity_app_exclusion.xml`).
- Seluruh `res/values/`, `res/xml/`, `res/drawable/`, `res/mipmap-*`.
- `app/build.gradle.kts`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, wrapper.
- `app/proguard-rules.pro`.
- `.github/workflows/build.yml`, `codeql.yml`, `dokumen.yml`, `.github/dependabot.yml`, skrip anotasi dan gerbang dokumen.
- `app/libs/tunnel-1.0.20260102-velum1.aar`, `third_party/wireguard-tunnel/` (README, SHA256SUMS, patch), `tools/verify_notification_contract.sh`.
- `SECURITY.md`, `PRIVACY.md`, `docs/confirmation-boundaries.md`, `docs/uji-perangkat.md`, `docs/verifikasi-perangkat.md`, ADR 001–003, `TODO.md`, `CHANGELOG.md`, laporan audit historis.

Perintah yang benar-benar dijalankan:

```text
git status / git branch / git rev-parse HEAD / git diff 45e7284..HEAD
sha256sum --check third_party/wireguard-tunnel/SHA256SUMS
python3 .github/scripts/periksa-dokumen.py
git diff --check
python3 (pembacaan AAR: daftar native lib, parsing constant pool kelas VpnService)
python3 (replika logika isIpv6 vs modul ipaddress)
python3 (model state: effectiveEndpoint, busy/render, stale up)
grep / sed / wc / find untuk inventaris dan verifikasi simbol
```

---

## D. Architecture Review

Arsitektur inti tetap sama dan secara umum sehat:

- `VelumTunnel` adalah pemilik tunggal status tunnel, `upSinceElapsedMs`, dan generasi niat.
- `VelumController` adalah orkestrator per-Activity; status koneksi tidak disimpan di Activity.
- `VelumConnectionContract` memusatkan aturan “State.UP bukan bukti koneksi” dan mensyaratkan handshake baru.
- `ReconnectMonitor`, `BootReceiver`, `VelumTileService`, dan `MainActivity` adalah pelaku yang dapat mengubah tunnel; generasi niat lintas pelaku adalah mekanisme yang benar secara konsep.
- `Prefs` memakai `EncryptedSharedPreferences` tanpa fallback plaintext; registrasi dan `clear()` memakai `commit()`.
- `EndpointProbe` memisahkan pengukuran RTT dari bukti handshake; `VelumEndpointChoice` dan `VelumVerifiedChoice` adalah keputusan murni yang teruji JVM.

Namun, ada ketidakkonsistenan implementasi pada klaim “pelaku terbaru selalu menang”:

1. `VelumConnectionContract.cleanupIfStillOwned()` sengaja **tidak** memanggil `down()` bila operasi dianggap basi, dengan asumsi pemilik niat baru akan membersihkan. Asumsi ini tidak selalu benar bila pemilik baru sudah selesai lebih dulu (mis. `disconnect()` yang sudah menjalankan `down()` sebelum `up()` basi selesai).
2. Sebaliknya, `BootReceiver` dan `ReconnectMonitor` memanggil `down()` **tanpa syarat** setelah `connect()` gagal. Bila kegagalan itu disebabkan `intentStale`, `down()` justru dapat mematikan tunnel yang baru saja dibangun oleh niat yang lebih baru.
3. `VelumController.disconnect()`, `VelumController.reset()`, dan `VelumTileService` memanggil `down()`/`unregister()` tanpa memeriksa generasi niat.
4. `VelumTunnel.cancelIntent()` memakai monitor objek yang sama dengan `up()`/`down()`/`restart()`, dan dipanggil dari main thread oleh `disconnect()`/`reset()`. Ini menciptakan kemungkinan main thread menunggu transisi tunnel yang lambat, serta `commit()` disk di main thread.

Temuan arsitektural lain:

- `ConnectedSubtitle`, `RotatingTextPicker`, `VelumRecoveryDecision.requiresTunnelDown()`, dan `ExpectedDownTransitions.pendingCount()` (di luar test) adalah dead code.
- `StatusNotifier` hanya menyisakan `hide()`; ADR 003 masih menyebut `StatusNotifier.show/hide` sebagai pemilik notifikasi, padahal notifikasi foreground kini dibuat oleh AAR.
- `metadata.json` adalah metadata bergaya web (`MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API`) yang tidak relevan dengan aplikasi Android dan tidak dipakai build.

---

## E. Android Compatibility

### E.1 Lifecycle Activity

| Area | Status | Catatan |
|---|---|---|
| Rotasi / recreation | PARTIAL | Status tunnel hidup di `VelumTunnel`; durasi tidak reset. Namun `AppExclusionActivity` tidak menyimpan pilihan checkbox yang belum disimpan. |
| Process death | PARTIAL | `wasUp`/registrasi persisten; `resumeIfNeeded()` memulihkan. Namun kegagalan tulis durabel `cancelIntent()` dapat membuat niat “putus” tidak tersimpan (lihat VELUM-STATE-001). |
| Listener cleanup | PASS (statis) | `VelumController.destroy()` memakai `clearListenerIf` compare-and-clear; `onUi` diblokir setelah `dead`. |
| Ticker/pulse | PASS (statis) | Tiker 1 Hz dan animasi hanya saat `visible` dan `UP`; `stopTicker`/`stopPulse` di `onStop`/`onDestroy`. |
| UI thread | PARTIAL | `onUi` memusatkan sentuhan UI. Namun `disconnect()`/`reset()` memanggil `cancelIntent()` di main thread; lihat VELUM-ANR-001. |

### E.2 Service dan VpnService

- Manifest mendeklarasikan `com.wireguard.android.backend.GoBackend$VpnService` dengan `exported="false"`, `permission="android.permission.BIND_VPN_SERVICE"`, dan `foregroundServiceType="systemExempted"`.
- AAR fork memanggil `startForeground()` di `onCreate()`, membuat channel `velum_vpn`, memakai overload 3-arg pada API 34+ dan 2-arg pada API lama. Kontrak bytecode terverifikasi lewat constant pool.
- `FOREGROUND_SERVICE` dan `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` dideklarasikan.
- Runtime FGS pada Android 8–16, OEM, Doze, Always-on, dan Lockdown **NOT VERIFIED**.

### E.3 Permission dan exported surface

| Komponen | exported | Permission | Catatan |
|---|---|---|---|
| `MainActivity` | true | — | Launcher; wajib |
| `AppExclusionActivity` | false | — | Hanya internal |
| `VelumTileService` | true | `BIND_QUICK_SETTINGS_TILE` | Wajib untuk tile |
| `BootReceiver` | false | — | Menerima broadcast sistem |
| `GoBackend$VpnService` | false | `BIND_VPN_SERVICE` | Standar WireGuard |

Permission yang diminta: `INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`. Tidak ada `QUERY_ALL_PACKAGES`. `<queries>` hanya untuk launcher dan `VPN_SETTINGS`.

### E.4 API level

Pemakaian API yang diperiksa dan tidak melanggar minSdk 24:

- `Process.getStartElapsedRealtime()` — API 24.
- `ConnectivityManager.registerDefaultNetworkCallback()` — API 24.
- `VpnService.isAlwaysOn()`/`isLockdownEnabled()` — API 29, dijaga `Build.VERSION.SDK_INT < 29`.
- `TileService.startActivityAndCollapse(PendingIntent)` — API 34, dijaga.
- `startForeground(id, notification, type)` — API 29; konstanta `systemExempted` dijaga API 34.
- `WindowInsetsCompat` — AndroidX.
- `dataExtractionRules` — atribut API 31; diabaikan versi lama.

### E.5 Temuan Android

- **VELUM-UI-001 (P2, fixed locally):** `VelumInsets.applySystemBars()` sebelumnya menimpa padding akar layout. `activity_main.xml` memiliki `paddingStart/End=20dp`, `paddingTop=4dp`, `paddingBottom=8dp`; `setPadding(bars...)` mengganti seluruh padding itu. Sekarang padding awal disimpan dan inset ditambahkan; `VelumInsetsPolicyTest` PASS. Visual aktual pada perangkat belum diverifikasi.
- **VELUM-ACCESS-001 (P3):** `activity_main.xml` sengaja tanpa ScrollView; pada layar pendek atau font scale besar, konten dapat terpotong. Ini sudah didokumentasikan sebagai konsekuensi sadar, tetapi tetap risiko aksesibilitas.
- **VELUM-UI-005 (P3):** `AppExclusionActivity` tidak menyimpan state checkbox yang belum disimpan; rotasi layar membuang pilihan sementara.
- **VELUM-PERF-001 (P3):** `AppExclusionActivity.launcherApps()` memanggil `queryIntentActivities` dan `loadLabel` di main thread; dapat jank pada perangkat dengan banyak aplikasi (TODO 72 sudah mencatat ini).

---

## F. VPN & WireGuard

### F.1 Registrasi

- `VelumApi.register()` membuat `KeyPair`, mengirim public key, meminta `warp_enabled: true`, lalu `VelumRegistration.parse()` memvalidasi `id`, `token`, `addresses.v4`, `peer.public_key`, dan `endpoint`.
- `Prefs.saveRegistration()` menulis seluruh field dalam satu `commit()` dan melakukan read-back untuk `privateKey`, `deviceId`, `token`, `addressV4`, `peerPublicKey`, dan `endpoint`. **`addressV6` tidak ikut diverifikasi read-back** (P3, VELUM-API-002).
- `VelumRegistration.parse()` tidak memvalidasi sintaks `addressV4`, `addressV6`, atau `peerPublicKey`; nilai yang tidak sah dapat tersimpan dan baru gagal saat `VelumTunnel.buildConfig()` (P3, VELUM-API-001).
- `VelumApi.register()` dapat meninggalkan registrasi server yatim bila `saveRegistration()` gagal setelah server menerima registrasi; percobaan berikutnya membuat keypair baru (P3, VELUM-API-004).
- Tidak ditemukan private key/token di log, diagnostik, atau pesan error. Tidak ada fallback plaintext.

### F.2 Pembentukan tunnel

- `VelumTunnel.buildConfig()` memakai `addressV4/32`, `addressV6/128` (bila ada), DNS `1.1.1.1, 1.0.0.1`, MTU 1280, `AllowedIPs 0.0.0.0/0, ::/0`, `persistentKeepalive 25`, dan endpoint efektif.
- `VelumConnectionContract.connect()` mengambil baseline handshake sebelum `up()`, lalu mensyaratkan handshake baru (`latestHandshakeMs > 0` dan `> baseline`). Ini menutup celah “State.UP dianggap koneksi”.
- `VelumTunnel.state == UP` saja tidak pernah dianggap cukup oleh kontrak koneksi.
- `VelumTunnel.restart()` melakukan down+up sebagai satu operasi `@Synchronized` dan membaca ulang niat pengguna setelah down.

### F.3 Pemutusan tunnel

- `VelumTunnel.down()` memakai token `ExpectedDownTransitions` agar DOWN yang diminta aplikasi tidak dianggap pencabutan eksternal.
- `VelumController.disconnect()` memanggil `cancelIntent()`, `cancelPendingTest()`, `ReconnectMonitor.stop()`, lalu `down()`.
- `VelumController.reset()` memanggil `cancelIntent()`, `down()`, lalu `VelumApi.unregister()`.
- **Masalah:** jalur `down()`/`unregister()` tidak memeriksa generasi niat. Aksi lama dapat mematikan tunnel atau menghapus kredensial setelah aksi baru yang lebih valid. Lihat VELUM-STATE-002.
- **Masalah:** `cancelIntent()` mengabaikan hasil `setWasUpDurable(false)`. Bila commit gagal, niat “putus” tidak tersimpan dan boot dapat menyambung ulang. Lihat VELUM-STATE-001.

### F.4 AAR, native, dan supply chain

| Pemeriksaan | Hasil |
|---|---|
| SHA-256 AAR | PASS — `878e325e3bf07de1cb08007a51ddaad8512063154650a99cad781093acf33ae4` |
| `sha256sum --check` | PASS — `app/libs/tunnel-1.0.20260102-velum1.aar: OK` |
| Native ABI di AAR | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`; masing-masing `libwg-go.so`, `libwg.so`, `libwg-quick.so` |
| ABI split APK | Hanya `arm64-v8a` dan `armeabi-v7a`; `isUniversalApk = false` |
| Bytecode `GoBackend$VpnService` | Memuat `PendingIntent.getActivity`, `Notification$Builder.setContentIntent`, `Intent.setClassName`, string `com.rollinkxx.velum.MainActivity`, `startForeground(I,Notification,I)`, dan `startForeground(I,Notification)` |
| `FLAG_MUTABLE` | PASS pada `tools/verify_notification_contract.sh` (tidak ditemukan); bukan bukti semantik penuh |
| `setContentIntent(null)` | Tidak ditemukan |
| AAR manifest | `exported=false`, `permission=BIND_VPN_SERVICE`, intent-filter `android.net.VpnService`; sesuai upstream |
| AAR checksum di CI | Dijalankan sebelum Gradle; PASS secara statis |

Catatan: `docs/uji-perangkat.md` masih mengklaim empat APK (tiga ABI + universal) dan `versionCode` per ABI, sedangkan `app/build.gradle.kts` hanya menghasilkan dua ABI tanpa universal dan tanpa `versionCodeOverride`. Ini adalah mismatch dokumentasi (VELUM-DOC-001).

### F.5 Endpoint dan port

- Endpoint efektif dipilih berurutan: `manualEndpoint` → `pendingEndpoint` → `workingEndpoint` → `speedEndpoint` → endpoint registrasi.
- Kandidat anycast statis mencakup IPv4 dan IPv6 (`2606:4700:100::/48`). DoH mengambil rekaman A dan AAAA.
- `EndpointProbe` mengukur RTT TCP:443; IPv6 yang gagal TCP tetap disertakan di urutan terakhir agar verifikasi handshake UDP dapat mencobanya.
- **VELUM-NET-001 (P2, fixed locally):** port fallback resmi UDP 500/1701/4500 dicoba setelah handshake 2408 gagal (`VelumPortFallback` + `VelumController.tryPortFallback`). Endpoint manual tidak diubah portnya. Runtime/network-shaping belum diuji.
- **VELUM-NET-002 (P2, fixed locally):** kandidat IPv6 resmi, DoH AAAA, dan format `[addr]:port` sudah ditambahkan. IPv6-only runtime belum diuji.
- **VELUM-ENDP-001 (P2):** menghapus endpoint manual tidak kembali ke pemilihan otomatis. Lihat detail di bagian N.
- **POT-NET-001 (masih terbuka):** batas handshake fallback 3 detik per kandidat dapat terlalu agresif pada jaringan lambat. Tidak diubah.

### F.6 Sertifikat

- `network_security_config.xml` memin SPKI SHA-256 enam CA penerbit untuk `api.cloudflareclient.com` dan menetapkan `expiration="2027-03-31"`.
- `cleartextTrafficPermitted=false` pada base dan domain.
- **RISK-PIN-001 (P2, residual operational risk):** dari tanggal audit 2026-12-01, expiration tersisa sekitar 120 hari. Rotasi pin wajib dilakukan sebelum 2027-03-31. Pin belum diverifikasi ulang ke log Certificate Transparency pada audit ini; verifikasi TLS perangkat juga belum dilakukan.

### F.7 Cross-check dokumentasi resmi Cloudflare (2026-12-01)

Sumber resmi yang dibaca:

- [Cloudflare One Client with firewall](https://developers.cloudflare.com/cloudflare-one/team-and-resources/devices/cloudflare-one-client/deployment/firewall) — ingress IP/port WireGuard dan MASQUE, connectivity check, API orchestration.
- [Client architecture](https://developers.cloudflare.com/cloudflare-one/team-and-resources/devices/cloudflare-one-client/configure/route-traffic/client-architecture) — WireGuard/MASQUE, virtual interface, DoH, orchestration.
- [WARP modes](https://developers.cloudflare.com/warp-client/warp-modes) — mode consumer WARP, MASQUE, WARP+.
- [Linux get-started](https://developers.cloudflare.com/warp-client/get-started/linux) — `warp-cli`, WireGuard vs MASQUE, `warp=on`.
- [Android get-started](https://developers.cloudflare.com/warp-client/get-started/android) — mode WARP/DNS-only pada aplikasi consumer.

| Parameter | Dokumentasi resmi Cloudflare | Implementasi Velum | Status |
|---|---|---|---|
| WireGuard ingress IPv4 | `162.159.193.0/24` (Cloudflare One); consumer WARP memakai `162.159.192.0/24` | Kandidat `162.159.192.1`, `162.159.193.1`, `162.159.195.1`, `188.114.96-99.1` | **PARTIAL** — 195/188 tidak tercantum di halaman resmi yang dibaca; `[belum diverifikasi]` |
| WireGuard ingress IPv6 | `2606:4700:100::/48` | Kandidat `2606:4700:100::1..3` (dalam /48 resmi; reachability belum diverifikasi) + cadangan; DoH AAAA | **SESUAI (implemented locally; runtime NOT VERIFIED)** |
| Port default WireGuard | UDP `2408` | `2408` | **SESUAI** |
| Port fallback WireGuard | UDP `500`, `1701`, `4500` | `VelumPortFallback` + `tryPortFallback` | **SESUAI (implemented locally; runtime NOT VERIFIED)** |
| Virtual interface IPv4 | `172.16.0.2` untuk WireGuard | Alamat dari respons registrasi (biasanya `172.16.0.2`) | **SESUAI/ASUMSI** |
| MTU virtual interface | Contoh resmi menunjukkan `mtu 1280` | `MTU = 1280` | **SESUAI** — angka 1381 di halaman requirement adalah MTU jaringan, bukan interface |
| DNS | Resolver `1.1.1.1` | `1.1.1.1, 1.0.0.1` | **SESUAI** |
| AllowedIPs | Full tunnel WARP | `0.0.0.0/0, ::/0` | **SESUAI** |
| Protokol tunnel | Consumer WARP default MASQUE; WireGuard tersedia sebagai opsi | WireGuard saja | **SCOPE DIFFERENCE** — lihat VELUM-WARP-002 |
| `engage.cloudflareclient.com` | Connectivity check; client mengganti IP hasil resolve dengan ingress IP | Dipakai sebagai endpoint WireGuard default | **BELUM DIVERIFIKASI** — lihat VELUM-WARP-004 |
| API registrasi consumer | Tidak dipublikasikan di dokumentasi resmi yang dibaca | `https://api.cloudflareclient.com/v0a2158` | **BELUM DIVERIFIKASI** — lihat VELUM-WARP-001 |
| Header/body/response registrasi | Tidak dipublikasikan | `CF-Client-Version`, `User-Agent`, `warp_enabled`, `config.interface.addresses`, `peers[0]` | **BELUM DIVERIFIKASI** — mengikuti perilaku klien/wgcf |
| `warp=on` | Disebut di Linux get-started | Dipakai di `VelumFormat.isWarpActive` | **SESUAI** |
| DoH | `1.1.1.1` DoH | `cloudflare-dns.com/dns-query` | **SESUAI** |
| Certificate pinning | Tidak diatur di dokumentasi WARP | Pin SPKI CA dari CT log | **OPERASIONAL** — lihat RISK-PIN-001 |

Catatan penting: dokumentasi Cloudflare One menyebut orchestration API `api.devices.cloudflare.com` (2026.6+) atau `zero-trust-client.cloudflareclient.com`/`notifications.cloudflareclient.com` (versi lebih lama). Velum memakai `api.cloudflareclient.com/v0a2158` — jalur consumer WARP, bukan API Cloudflare One yang sama. Karena itu, kecocokan dengan dokumentasi Cloudflare One **tidak** otomatis berarti kecocokan dengan API yang dipakai Velum.

Kesimpulan cross-check: parameter tunnel inti (port default, MTU interface, DNS, AllowedIPs, virtual interface, `warp=on`, DoH) **selaras** dengan dokumentasi resmi. Dua gap fungsional — **fallback port UDP 500/1701/4500** dan **kandidat ingress IPv6** — sudah ditangani lokal dengan unit test; runtime/network-shaping belum diverifikasi. API registrasi consumer, header, body, dan bentuk respons **tidak dipublikasikan** di dokumentasi resmi yang dibaca, sehingga tidak bisa dinyatakan “sesuai dokumentasi”; implementasi mengikuti perilaku klien/wgcf dan harus diperlakukan sebagai `[belum diverifikasi]`.

---

## G. State & Concurrency

### G.1 Model yang ada

- Generasi niat global: `VelumTunnel.bumpIntent()`, `currentIntent`, `intentStale(gen)`.
- Penulisan niat durabel: `markUpIfCurrent(prefs, gen)` dan `clearUpIfCurrent(prefs, gen)` memeriksa generasi lalu `commit()`.
- Pembatalan niat: `cancelIntent(prefs)` menaikkan generasi dan menulis `wasUp=false`.
- Transisi tunnel: `up()`, `down()`, `restart()`, `refreshState()` memakai monitor objek yang sama.
- Klaim recovery: `VelumRecoveryClaim` atomik.
- Executor: controller `worker`/`testWorker`, tile worker, boot thread, recovery worker; semuanya di-shutdown pada lifecycle masing-masing.

### G.2 Skenario yang diminta dan status statis

| # | Skenario | Status statis | Catatan |
|---|---|---|---|
| 1 | Sambungkan | PASS (statis) | `connect()` memvalidasi handshake |
| 2 | Putuskan saat connect belum selesai | PARTIAL | `busy` memblokir tombol utama; tile/Boot/monitor tetap bisa. Ada risiko stale `up` (VELUM-STATE-003) dan ANR pada jalur `cancelIntent` (VELUM-ANR-001). |
| 3 | Sambungkan berkali-kali | PARTIAL | `busy` + `activeConnectGen` mencegah double start dari UI; tile tetap aktor terpisah. |
| 4 | Putuskan berkali-kali | PARTIAL | `busy` memblokir; jalur tile/Boot tidak memeriksa generasi. |
| 5 | Connect/disconnect cepat | PARTIAL | Generasi niat menutup banyak interleaving, tetapi `down()` tidak selalu dijaga generasi. |
| 6 | Sambung via Quick Settings Tile | PARTIAL | Tile memakai `bumpIntent` dan memeriksa stale sebelum `up`; race setelah `connect` mengembalikan true tetap ada. |
| 7 | Putus via aplikasi saat tile connect berjalan | PARTIAL | `cancelIntent` + `down`; stale `up` dapat meninggalkan tunnel hidup (VELUM-STATE-003). |
| 8 | BootReceiver saat sebelumnya terhubung | PARTIAL | Boot memakai `bumpIntent`; tetapi `down()` tanpa syarat setelah connect gagal dapat mematikan niat baru (VELUM-STATE-002). |
| 9 | ReconnectMonitor bersamaan aksi pengguna | PARTIAL | Guard generasi ada, tetapi `down()` tanpa syarat setelah connect gagal (VELUM-STATE-002). |
| 10 | Activity dihancurkan saat connect | PARTIAL | `destroy()` tidak membatalkan `connect` yang sedang berjalan; operasi dapat selesai dan menulis state global. Belum ada stress test. |
| 11 | Activity dibuat ulang saat tunnel aktif | PASS (statis) | `prevState` diawali dari state sebenarnya; durasi dari `VelumTunnel`. |
| 12 | Callback lama datang setelah operasi baru | PARTIAL | Listener compare-and-clear; job test memakai `testJobId`; tetapi operasi tunnel lama dapat menulis state (VELUM-STATE-002/003). |
| 13 | Handshake selesai setelah pengguna membatalkan | PARTIAL | `awaitHandshake` memeriksa `cancelled()` tiap 250 ms; `cleanupIfStillOwned` tidak menurunkan tunnel bila stale. |
| 14 | Rotasi endpoint saat pengguna memutus | PARTIAL | `restart()` membaca ulang niat di dalam kunci; tetapi `down()` dari pelaku lain tidak dijaga generasi. |

### G.3 Temuan state

- **VELUM-STATE-001 (P2):** `cancelIntent()` mengabaikan kegagalan `setWasUpDurable(false)`.
- **VELUM-STATE-002 (P2):** `down()`/`unregister()` tidak dijaga generasi niat; `reset()` dapat menghapus kredensial setelah connect yang lebih baru.
- **VELUM-STATE-003 (P2):** `cleanupIfStillOwned()` melewati `down()` saat stale; bila pemilik baru sudah selesai, tunnel dapat tetap UP.
- **VELUM-ANR-001 (P2):** `cancelIntent()` di main thread dapat menunggu monitor `up()`/`down()`/`restart()` dan melakukan `commit()` disk.
- **VELUM-TEST-001 (P3):** `runTraceTest()` memakai baseline handshake 0; handshake lama dapat dianggap bukti sesi baru setelah restart.
- **VELUM-UI-002 (P3):** `render()` di-skip saat `busy`; `setBusy(false)` tidak memicu render ulang, sehingga status/tombol dapat tertinggal.

### G.4 Status temuan baseline yang diminta diperiksa ulang

| ID | Status pada audit ini | Bukti/Catatan |
|---|---|---|
| `BUG-CI-001` | **Fixed; CI PASS pada HEAD `02016e7`** | `.github/workflows/build.yml:114-118` tidak lagi memakai `continue-on-error`; `app/build.gradle.kts:90` `abortOnError=true`; GitHub Actions run `35584579019` step `Lint debug` success |
| `POT-STATE-001` | **Mitigated locally; runtime stress NOT VERIFIED** | VELUM-STATE-002/003 diperbaiki dengan `desiredUp` + guard generasi; `VelumIntentPolicyTest`/`VelumIntentStateTest` PASS; belum ada stress test perangkat |
| `POT-NET-001` | **Masih potential; belum diubah** | Batas 3 detik per kandidat tetap; tidak ada network shaping/device test |
| `RISK-PIN-001` | **Masih terbuka (operational)** | Expiration `2027-03-31`; rotasi belum dilakukan; verifikasi TLS perangkat belum ada |

---

## H. Security

### H.1 Yang terverifikasi baik

- Tidak ada secret hardcoded; pencarian `password|secret|token|api_key|private_key` dengan nilai literal tidak menemukan hasil.
- Tidak ada `BEGIN ... PRIVATE KEY` di repository.
- `EncryptedSharedPreferences` dengan `MasterKey` AES256_GCM; tidak ada fallback plaintext.
- `Prefs.open()` tidak menghapus data pada exception tak terklasifikasi; melempar `KeystoreUnavailableException`.
- `allowBackup="false"`, `backup_rules.xml` dan `data_extraction_rules.xml` mengecualikan seluruh root.
- `VelumApi` memakai HTTPS, menolak redirect untuk API, memakai timeout, membaca respons dengan batas ukuran, dan tidak meneruskan `Authorization` ke redirect.
- `VelumDiagnostics` tidak memuat private key, token, device ID, atau IP pengguna; hanya IP PoP Cloudflare dan keadaan internal boolean/angka.
- `VelumLog.d/i` mati pada build non-debug; R8 membuang `Log.d/v` dan `VelumLog.d/i`.
- `PendingIntent` notifikasi immutable dan menunjuk ke `MainActivity` yang stabil.
- `exported` surface minimal; tidak ada `QUERY_ALL_PACKAGES`.

### H.2 Temuan keamanan/privasi

- **VELUM-LOG-001 (P3):** `VelumLog.w()` aktif di semua build dan beberapa call site meneruskan exception yang pesannya dapat memuat host/IP endpoint (mis. `Socket.connect` gagal, `UnknownHostException`, endpoint manual). Ini bertentangan dengan klaim PRIVACY bahwa log yang memuat alamat IP endpoint hanya ada di level d/i. Endpoint IP Cloudflare bukan IP pengguna, tetapi endpoint manual pengguna bisa berupa server pribadi.
- **VELUM-PRIV-001 (P3):** ringkasan diagnostik memuat `effectiveEndpoint`; bila pengguna memakai endpoint manual berupa server pribadi, alamat itu ikut tersalin ke clipboard. Ini adalah pilihan pengguna, tetapi perlu disebut dalam PRIVACY.
- **RISK-PIN-001 (P2):** expiration pin 2027-03-31; rotasi operasional wajib.
- Tidak ada bukti kebocoran private key/token pada audit statis ini. Verifikasi runtime Keystore/TLS **NOT VERIFIED**.

---

## I. Networking

| Area | Status | Bukti/Catatan |
|---|---|---|
| HTTPS API | PASS (statis) | `https://api.cloudflareclient.com/v0a2158` |
| Header API | PASS (statis) | `User-Agent`, `CF-Client-Version`, `Accept`; dijaga `VelumUpstreamTest` |
| Redirect API | PASS (statis) | `instanceFollowRedirects=false` |
| Batas respons | PASS (statis) | API 256 KB, trace 64 KB, DoH 64 KB |
| Timeout API | PASS (statis) | connect/read 15 s |
| Timeout trace | PASS (statis) | total 7 s, per-stage dibagi |
| DoH | PASS (statis) | hanya A/type 1, validasi IPv4, dedup, max 12 |
| Captive portal | PASS (statis) | `isUsable()` menolak HTML |
| Endpoint manual | PARTIAL | Validasi IPv4/domain/IPv6 berkurung; parser IPv6 menerima bentuk tidak sah (VELUM-FMT-001) |
| RTT vs handshake | PASS (statis) | RTT hanya prioritas; handshake menentukan pemenang |
| Port fallback | TIDAK ADA | Hardcode 2408 (VELUM-NET-001) |
| DNS gagal | NOT VERIFIED | Tidak ada device/network shaping |
| DoH gagal | PARTIAL | Fallback ke daftar lama/statis; tidak diuji runtime |
| UDP diblokir | NOT VERIFIED | Docs resmi: fallback UDP 500/1701/4500; aplikasi tidak memakainya |
| Wi-Fi ↔ seluler | NOT VERIFIED | ReconnectMonitor ada; tidak diuji |
| Airplane mode | NOT VERIFIED | — |
| Latency tinggi | NOT VERIFIED | POT-NET-001 |
| Packet loss | NOT VERIFIED | — |

### I.1 Temuan networking

- **VELUM-FMT-001 (P3):** parser `isIpv6()` menerima bentuk tidak sah dengan grup bertitik di posisi bukan-tail. Bukti: replika logika Kotlin di Python dibandingkan dengan `ipaddress.IPv6Address` menghasilkan mismatch untuk:
  - `1.2.3.4:5:6:7:8::10.11.12.13` → replika `true`, `ipaddress` `false`.
  - `1.2.3.4::5.6.7.8` → `true` / `false`.
  - `1:2:3:4:5:6:1.2.3.4:9.9.9.9` → `true` / `false`.
  - `1:2:3:4:5:6:1.2.3.4:7.8.9.10` → `true` / `false`.

  Dampak: input manual/registrasi yang tidak sah lolos validasi awal dan baru gagal di `Peer.Builder.parseEndpoint` dengan pesan yang kurang jelas; `isUsable()` juga dapat menerima `ip=` yang tidak sah. Severity rendah karena tidak melewati parser WireGuard.
- **VELUM-NET-001 (P2):** tidak ada fallback port UDP 500/1701/4500; lihat F.5 dan F.7.
- **VELUM-NET-002 (P2):** tidak ada kandidat ingress IPv6; lihat F.5 dan F.7.
- **VELUM-TEST-001 (P3):** baseline handshake test trace 0; lihat G.3.
- **POT-NET-001 (masih terbuka):** 3 detik per kandidat fallback; tidak diubah.

---

## J. Performance

### J.1 Analisis statis

- Tiker UI 1 Hz hanya saat `visible` dan `UP`; pulse hanya saat `visible` dan `UP`.
- `EndpointProbe` memakai executor daemon, timeout total 6 s, dan `shutdownNow()`.
- `VelumIo` membatasi ukuran respons; DoH dibatasi 24 jam.
- `ReconnectMonitor` memakai backoff 2/5/10/30/60 s dan berhenti setelah 5 percobaan; tidak ada loop tak terbatas.
- Semua executor utama di-shutdown pada lifecycle masing-masing.
- `VelumLog.d/i` mati di build non-debug; R8 membuang `Log.d/v`.

### J.2 Risiko

- **VELUM-ANR-001 (P2):** `cancelIntent()` di main thread dapat menunggu lock tunnel dan melakukan `commit()` disk.
- **VELUM-PERF-001 (P3):** `AppExclusionActivity` memuat daftar aplikasi di main thread.
- **VELUM-PERF-002 (P3):** `disconnect()` berada di executor yang sama dengan `connect()`; bila connect sedang menunggu HTTP (hingga ~30 s) atau probe (6 s), permintaan putus dari UI menunggu di belakangnya. `cancelIntent()` sudah membatalkan niat, tetapi UI/status dan `down()` baru berjalan setelah pekerjaan connect selesai.
- **VELUM-UI-002 (P3):** render tertunda saat busy; bukan beban CPU, tetapi UI tidak akurat.

Tidak ada profiler, `dumpsys`, atau pengukuran baterai/wakeup. Semua klaim performance runtime **NOT VERIFIED**.

---

## K. UI & Features

| Fitur | Status statis | Catatan |
|---|---|---|
| Tombol Sambungkan/Putuskan | PARTIAL | `busy` dan `render` dapat meninggalkan teks tombol lama (VELUM-UI-002) |
| Status VPN | PARTIAL | Sumber status benar (`VelumTunnel`), tetapi render dapat terlewat |
| Durasi | PASS (statis) | Dibaca dari `upSinceElapsedMs`, bukan jam Activity |
| Trafik total/laju | PASS (statis) | `VelumRate` jendela 5 s; reset per sesi |
| Endpoint info | PASS (statis) | `effectiveEndpoint` |
| Endpoint manual | PARTIAL | VELUM-ENDP-001 fixed locally + test PASS; runtime belum |
| Rotasi endpoint | PARTIAL | Handshake terverifikasi; race state (VELUM-STATE-002/003) |
| Pengecualian aplikasi | PARTIAL | Restart setelah simpan; state checkbox hilang saat rotasi |
| Always-on status | PARTIAL | Hanya API 29+ dan saat UP; fallback netral |
| Quick Settings Tile | PARTIAL | `worker.execute` tanpa guard; `openApp` dari worker |
| Notifikasi status | PARTIAL | AAR FGS notification; ikon memakai `getApplicationInfo().icon` |
| Notification tap | PASS (statis) | `PendingIntent` immutable ke `MainActivity` |
| Salin diagnostik | PASS (statis) | Tanpa private key/token/device ID |
| Daftar ulang | PARTIAL | Race dengan connect baru (VELUM-STATE-002); pesan error dapat salah |
| Dialog error | PARTIAL | `err_disconnect`/`err_reset` tidak selalu tampil (VELUM-MSG-001) |
| Loading state | PARTIAL | Status sementara dapat tertinggal (VELUM-UI-002) |
| Permission dialog | PASS (statis) | VPN consent via Activity Result; notifikasi API 33+ |

### K.1 Temuan UI

- **VELUM-UI-001 (P2):** padding akar hilang — fixed locally, test PASS; visual belum.
- **VELUM-UI-002 (P3):** status/tombol dapat tertinggal saat busy.
- **VELUM-MSG-001 (P3):** pesan “VPN mungkin masih aktif”/“registrasi tidak dihapus” tidak tampil untuk `NETWORK`/`SERVICE_BLOCKED`.
- **VELUM-MSG-002 (P3):** detail kegagalan uji tombol tidak ditampilkan; `renderTest(FAILED)` hanya “Gagal menguji”.
- **VELUM-UI-003 (P3):** uji tombol yang digantikan uji otomatis dapat meninggalkan status “Menguji…”.
- **VELUM-UI-004 (P3):** `reset()` tidak menulis status “Memutus…”, sehingga status dapat tetap “Tersambung” selama reset.
- **VELUM-UI-005 (P3):** pilihan checkbox `AppExclusionActivity` hilang saat rotasi sebelum Simpan.
- **VELUM-UI-006 (P3):** `setStatusText()` tidak mengubah warna; teks “Menyambung…” dapat mewarisi warna hijau dari status sebelumnya.
- **VELUM-ACCESS-001 (P3):** layar utama tanpa ScrollView; risiko terpotong pada font besar/layar pendek.
- **VELUM-NOTIF-001 (P3):** ikon kecil notifikasi memakai `getApplicationInfo().icon` (adaptive icon), bukan `ic_launcher_tile`/`logo_velum_mark_notification`; teks channel/notifikasi hardcoded. Tampilan aktual belum diverifikasi.
- **VELUM-TILE-001 (P3):** `worker.execute` di `VelumTileService` tidak menangkap `RejectedExecutionException` setelah `onDestroy`.
- **VELUM-TILE-002 (P3):** `openApp()` dipanggil dari worker thread; `startActivityAndCollapse`/`startActivity` adalah operasi UI.

---

## L. Automated Tests

### L.1 Toolchain yang dipasang

| Komponen | Versi | Sumber |
|---|---|---|
| JDK | Temurin 17.0.21.1+2 | Adoptium API resmi |
| Android command-line tools | 19.0 | `dl.google.com` |
| platform-tools | 37.0.3 | sdkmanager |
| platforms | android-37.2 (dipasang eksplisit) dan android-37.0 (diunduh otomatis oleh AGP) | sdkmanager |
| build-tools | 36.0.0 | sdkmanager |
| Gradle | 9.6.0 (wrapper) | services.gradle.org |
| AGP | 9.4.0 | Google Maven |

`local.properties` berisi `sdk.dir=/workspace/toolchain/android-sdk` dan **gitignored**, jadi tidak masuk perubahan repository. Build output juga gitignored.

### L.2 Perintah wajib dan hasil

| Perintah | Status | Bukti |
|---|---|---|
| `sha256sum --check third_party/wireguard-tunnel/SHA256SUMS` | **PASS** | `app/libs/tunnel-1.0.20260102-velum1.aar: OK` |
| `tools/verify_notification_contract.sh` | **PASS** | `notification contract: PASS` |
| `tools/verify_pin_chain.sh` | **PASS** | `pin chain: PASS (CN=YE1,O=Let's Encrypt,C=US)` |
| `./gradlew --no-daemon --stacktrace testDebugUnitTest` | **PASS** | 199 test, 0 failure, 0 error, 0 skipped |
| `./gradlew --no-daemon --stacktrace assembleDebug` | **PASS** | 2 APK ABI dibuat |
| `./gradlew --no-daemon --stacktrace assemblePreview` | **PASS** | 2 APK ABI R8 dibuat + `mapping.txt` |
| `./gradlew --no-daemon --stacktrace lintDebug` | **PASS** | 0 error, 37 warning; `abortOnError=true` |
| `python3 .github/scripts/periksa-dokumen.py` | **PASS** | 91 berkas, 0 pelanggaran aksara; 124 item TODO, 0 pelanggaran; 3 ADR terindeks; `BERSIH` |
| `git diff --check` | **PASS** | exit 0 |
| Signed release lokal | **PASS (new keystore; device install NOT VERIFIED)** | `assembleRelease` PASS; APK ditandatangani `CN=Velum Release` SHA-256 `07:B1:...:6C:56`; keystore di luar repo |
| Signed release CI | **PASS** | Run `35584579019`, job `assembleRelease`, step 7 build dan step 8 verifikasi tanda tangan success |
| GitHub Actions base `02016e7` | **PASS** | Run `35584579019`: `build` success, `CodeQL` success, `assembleRelease` success; local changes NOT VERIFIED |
| Perangkat/emulator | **BLOCKED** | `adb` 37.0.3 ada; tidak ada device/emulator; `/dev/kvm` tidak tersedia |

### L.3 Unit test

25 suite, **199 test**, **0 failure**, **0 error**, **0 skipped**. Rincian:

| Suite | Test | Hasil |
|---|---:|---|
| `RotatingTextPickerTest` | 3 | PASS |
| `VelumConnectionContractTest` | 11 | PASS |
| `VelumDiagnosticsTest` | 21 | PASS |
| `VelumDohTest` | 9 | PASS |
| `VelumEndpointChoiceTest` | 14 | PASS |
| `VelumErrorTest` | 9 | PASS |
| `VelumFormatTest` | 22 | PASS |
| `VelumInsetsPolicyTest` | 3 | PASS (baru) |
| `VelumIntentPolicyTest` | 5 | PASS (baru) |
| `VelumIntentStateTest` | 4 | PASS (baru) |
| `VelumIoTest` | 3 | PASS |
| `VelumLogTest` | 4 | PASS |
| `VelumLogRingTest` | 5 | PASS (baru) |
| `VelumMigrationTest` | 5 | PASS |
| `VelumPinConfigTest` | 3 | PASS (baru) |
| `VelumPortFallbackTest` | 4 | PASS (baru) |
| `VelumProbePolicyTest` | 8 | PASS (baru) |
| `VelumRateTest` | 7 | PASS |
| `VelumRecoveryDecisionTest` | 8 | PASS |
| `VelumRegistrationTest` | 12 | PASS |
| `VelumStateGuardsTest` | 4 | PASS |
| `VelumTestDecisionTest` | 12 | PASS |
| `VelumTestResultTest` | 7 | PASS |
| `VelumUpstreamTest` | 9 | PASS |
| `VelumVerifiedChoiceTest` | 7 | PASS |

### L.4 Build artifact

| Artifact | Ukuran |
|---|---|
| `app-arm64-v8a-debug.apk` | 8,678,690 bytes (±8.67 MB) |
| `app-armeabi-v7a-debug.apk` | 8,447,460 bytes (±8.44 MB) |
| `app-arm64-v8a-preview.apk` | 4,725,497 bytes (±4.73 MB) |
| `app-armeabi-v7a-preview.apk` | 4,494,267 bytes (±4.50 MB) |
| `app-arm64-v8a-release.apk` | 4,725,481 bytes (±4.73 MB) |
| `app-armeabi-v7a-release.apk` | 4,494,251 bytes (±4.49 MB) |
| `mapping-preview/mapping.txt` | ±7.5 MB |

Release APK ditandatangani dengan keystore baru di luar repo:
`CN=Velum Release, OU=Android, O=Velum, C=ID`,
SHA-256 `07:B1:14:8A:EE:59:F8:12:B8:9E:14:AC:1A:5D:8D:0E:91:92:45:44:C3:97:7C:C4:BC:CE:B1:06:08:86:6C:56`.
Install/upgrade di perangkat **belum diuji**; APK lama dengan kunci berbeda harus di-uninstall dulu.

Catatan: `stripDebugDebugSymbols`/`stripPreviewDebugSymbols` melaporkan `Unable to strip ... libwg-go.so, libwg-quick.so, libwg.so`; library tetap dikemas apa adanya. Ini bukan kegagalan build, tetapi berarti symbol native tidak dipisah.

### L.5 Lint

`lintDebug` selesai dengan **0 error, 37 warning**. Rincian issue:

| Issue | Jumlah | Catatan |
|---|---:|---|
| `UseKtx` | 20 | Saran `SharedPreferences.edit {}`; kosmetik |
| `UnusedResources` | 11 | `title_start`, `title_glow`, `title_shadow`, `icon_*`, `notif_channel`, `notif_connected`; tidak ada pemakaian di source/resource |
| `OldTargetApi` | 2 | `targetSdk 36` vs platform 37; sesuai keputusan repo |
| `AndroidGradlePluginVersion` | 2 | Gradle 9.9.3 / AGP 9.5.3 tersedia; bukan defect |
| `GradleDependency` | 1 | `androidx.core:core` 1.19.1 tersedia |
| `StaticFieldLeak` | 1 | `VelumTunnel.kt:42` `GoBackend` static; GoBackend memakai application context, jadi ini **belum terbukti leak**, tetapi perlu ditinjau |

### L.6 AAR notification contract & pin chain

`tools/verify_notification_contract.sh` **PASS**. Constant pool juga memuat:

- `android/app/PendingIntent`
- `getActivity`
- `setContentIntent`
- `setClassName`
- `com.rollinkxx.velum.MainActivity`
- `startForeground`
- `(ILandroid/app/Notification;I)V`
- `(ILandroid/app/Notification;)V`
- `velum_vpn`, `Velum VPN`, `VPN aktif`

Native lib: `jni/arm64-v8a/libwg-go.so`, `libwg.so`, `libwg-quick.so`; sama untuk `armeabi-v7a`, `x86`, `x86_64`.

Pin:

- `VelumPinConfigTest` **PASS**: 6 pin SHA-256 (32 byte), domain `api.cloudflareclient.com`, `cleartextTrafficPermitted=false`, expiration `2027-03-31`.
- `tools/verify_pin_chain.sh` **PASS**: chain live `api.cloudflareclient.com` (2026-12-01) memuat issuer `CN=YE1, O=Let's Encrypt`; SPKI SHA-256-nya cocok dengan pin `brzvtCELCIZUo4sD/qPX0ccRtPsd3DY6RfmxpOU9oB4=`. Artinya pin set saat ini tidak brick.
- Catatan: leaf certificate `notAfter` 2027-01-16; pin adalah CA YE1 (valid sampai 2028-09-02). Expiration pin-set tetap `2027-03-31` dan wajib dirotasi.

### L.7 CI base

GitHub Actions run `35584579019` pada **base** `02016e7`:

| Job/step | Hasil |
|---|---|
| `verifikasi (build, tes, lint)` | success |
| `Verifikasi checksum tunnel WireGuard` | success |
| `Verifikasi kontrak notifikasi VPN` | success |
| `Pengujian unit` | success |
| `Build debug APK` | success |
| `Build preview APK (R8 aktif)` | success |
| `Lint debug` | success (step 14) |
| `assembleRelease (bertanda tangan)` | success |
| `Verifikasi tanda tangan APK rilis` | success |
| `Analisis CodeQL (java-kotlin)` | success |

CI memakai runner `ubuntu-24.04` dan toolchain CI sendiri; hasil lokal di atas adalah bukti tambahan, bukan pengganti CI. **Perubahan lokal (delapan fix + test baru) belum di-commit dan belum diverifikasi CI.**

---

## M. Device Tests

Pengujian perangkat **terbatas**: pada 2026-12-01 APK release baru dipasang di perangkat pengguna, lalu `https://cloudflare.com/cdn-cgi/trace` menunjukkan `warp=on`, `gateway=off`, egress IPv6 `2a09:bac5:39e5:18d2::279:90`, `loc=SG`, `colo=SIN`, `http/3`, `tls=TLSv1.3`. Ini membuktikan tunnel aktif dan jalur IPv6 bekerja untuk satu request, tetapi **bukan** matriks lengkap; model perangkat dan versi Android tidak dicatat. `adb` 37.0.3 tersedia, tetapi `adb devices` kosong dan `/dev/kvm` tidak tersedia. Item berikut tetap **NOT VERIFIED / BLOCKED**:

- Fresh install, first registration, connect, disconnect, reconnect.
- Screen off, background, Recent Apps swipe, process death, reboot, app update.
- Android 13, 14, 15, 16 dan OEM berbeda.
- Permission revoked, notification permission denied.
- Always-on VPN, Lockdown VPN.
- Wi-Fi ↔ mobile handover, airplane mode, captive portal.
- Endpoint failure, high latency, packet loss, UDP blocked.
- Battery Saver, Doze.
- Notification tap, FGS survival, tile behavior, rotation.
- Keystore failure, backup/restore exclusion.
- Signed release upgrade continuity (kunci baru; install bersih sudah dilakukan).

`docs/uji-perangkat.md` dan `docs/verifikasi-perangkat.md` tidak diubah. Status perangkat tetap seperti sebelumnya: hanya kelompok H yang pernah diuji maintainer pada build lama; kelompok A–G masih menunggu.

---

## N. Confirmed Findings (bukti statis)

Tidak ada P0/P1 yang dapat dibuktikan pada environment ini. Berikut defect P2 (dan beberapa P3 terkait) yang dapat dibuktikan secara statis dari source/state model. Semuanya **belum direproduksi pada perangkat**; status verifikasi runtime tetap NOT VERIFIED.

### VELUM-STATE-001 — `cancelIntent()` mengabaikan kegagalan tulis durabel

- **ID:** VELUM-STATE-001
- **Severity:** P2 (High)
- **File/baris:** `VelumTunnel.kt:156-171`; `Prefs.kt:138-139`; `VelumController.kt:422-462`; `VelumTileService.kt:74-82`
- **Kategori:** Confirmed static defect (security/intent) — fixed locally
- **Deskripsi:** `cancelIntent()` menaikkan `intentGen` lalu memanggil `prefs.setWasUpDurable(false)` tetapi tidak memeriksa nilai `Boolean` yang dikembalikan. `setWasUpDurable()` mengembalikan hasil `commit()`.
- **Root cause:** Jalur “batalkan niat” tidak memperlakukan kegagalan commit sebagai kegagalan; berbeda dengan `markUpIfCurrent()`/`clearUpIfCurrent()` yang memeriksa hasil.
- **Kondisi:** `disconnect()`, `reset()`, atau `onStateChange()` unexpected DOWN memanggil `cancelIntent()` saat penyimpanan gagal menulis (disk penuh, I/O error, keystore bermasalah).
- **Expected:** Niat `wasUp=false` tersimpan durabel; setelah proses mati/reboot, VPN tidak menyambung ulang.
- **Actual:** `wasUp` di disk dapat tetap `true`; `BootReceiver`/`ReconnectMonitor` dapat menyambung ulang setelah reboot/proses mati meskipun pengguna memilih Putuskan.
- **Reproduksi (konseptual):** isi penyimpanan sampai `commit()` gagal; tekan Putuskan; matikan proses; reboot; amati `BootReceiver`.
- **Dampak pengguna:** VPN aktif kembali tanpa niat pengguna; risiko privasi.
- **Bukti teknis:** `cancelIntent` tidak memakai hasil `setWasUpDurable`; `setWasUpDurable` adalah satu-satunya jalur durabel. `BootReceiver.kt:40-41` membaca `prefs.wasUp`.
- **Perbaikan diterapkan:** `cancelIntent()` mengembalikan `CancelResult(gen, persisted)`; `disconnect()` menampilkan pesan bila commit gagal; tile dan `onStateChange()` mencatat kegagalan; `VelumIntentPolicy.shouldReportCancelFailure()` menjadi aturan murni.
- **Regression test:** `VelumIntentStateTest` (4 test) dan `VelumIntentPolicyTest` (5 test) PASS.
- **Status:** **Fixed locally; regression test PASS; runtime/storage-failure NOT VERIFIED.**

### VELUM-ANR-001 — `cancelIntent()` di main thread dapat memblokir dan menulis disk

- **ID:** VELUM-ANR-001
- **Severity:** P2 (High)
- **File/baris:** `VelumController.kt:422-462` (`disconnect`), `469-487` (`reset`); `VelumTunnel.kt:123-137`; `Prefs.kt:138-139`
- **Kategori:** Confirmed static defect (lifecycle/performance) — fixed locally
- **Deskripsi:** `disconnect()`/`reset()` dipanggil dari main thread dan memanggil `VelumTunnel.cancelIntent()`. `cancelIntent()` adalah `@Synchronized` pada objek yang sama dengan `up()`/`down()`/`restart()`, lalu melakukan `SharedPreferences.commit()`.
- **Root cause:** Pekerjaan niat (yang seharusnya cepat) ditempatkan di monitor transisi tunnel yang dapat ditahan `up()`/`restart()` selama beberapa detik; commit disk juga berjalan di main thread.
- **Kondisi:** Pengguna menekan Putuskan/Daftar ulang saat `VelumTunnel.up()`/`restart()` berjalan dari pelaku lain (tile, monitor, atau restart endpoint), atau saat storage lambat.
- **Expected:** Main thread tidak pernah menunggu transisi tunnel atau I/O disk; UI tetap responsif.
- **Actual:** Main thread dapat tertahan hingga `up()` selesai (2 s + retry DNS hingga ~10 s) dan/atau commit selesai; berpotensi ANR/jank.
- **Reproduksi (konseptual):** mulai restart endpoint dari layar pengecualian; segera tekan Putuskan; ukur respons main thread.
- **Dampak pengguna:** UI freeze/ANR; aksi putus tidak segera terlihat.
- **Bukti teknis:** `@Synchronized` pada `cancelIntent`; `up`/`restart` juga `@Synchronized`; `setWasUpDurable` memakai `commit()`; `disconnect`/`reset` dipanggil dari listener klik main thread.
- **Perbaikan diterapkan:** `disconnect()`/`reset()` di main thread hanya memanggil `bumpIntent(false)` (atomic, tanpa disk/lock); `clearUpIfCurrent()` (commit + lock) dijalankan di worker. Tile dan `onStateChange()` sudah berada di worker/backend.
- **Regression test:** `VelumIntentStateTest` memverifikasi generasi/arah niat dan hasil commit; **StrictMode/main-thread watchdog di perangkat belum dijalankan**.
- **Status:** **Fixed locally (structural); unit test PASS; ANR runtime NOT VERIFIED.**

### VELUM-STATE-002 — `down()`/`unregister()` tidak dijaga generasi niat; reset dapat menghapus kredensial setelah connect baru

- **ID:** VELUM-STATE-002
- **Severity:** P2 (High)
- **File/baris:** `VelumController.kt:422-487`; `BootReceiver.kt:99-110`; `ReconnectMonitor.kt:252-262`, `297-303`; `VelumTileService.kt:74-82`; `VelumApi.kt:98-116`
- **Kategori:** Confirmed static defect (state machine) — fixed locally
- **Deskripsi:** Beberapa jalur memanggil `VelumTunnel.down()`/`VelumApi.unregister()` tanpa memeriksa apakah generasi niat pemanggil masih yang terbaru. `VelumConnectionContract.cleanupIfStillOwned()` justru tidak menurunkan tunnel saat stale, sehingga dua strategi yang bertentangan dipakai.
- **Root cause:** Kepemilikan niat hanya diperiksa sebelum operasi dimulai, bukan tepat sebelum efek samping `down()`/`unregister()`.
- **Kondisi:** Aksi lama (disconnect/reset/boot/recovery/tile) masih berjalan saat aksi baru (connect) menaikkan generasi.
- **Expected:** Operasi yang lebih baru selalu menang; operasi lama berhenti tanpa menulis state.
- **Actual:** `down()` lama dapat mematikan tunnel baru; `reset()` lama dapat menghapus kredensial setelah connect baru; `reset()` juga memanggil `applyState(Tunnel.State.DOWN)` hardcoded sehingga UI dapat menampilkan “Terputus” padahal tunnel UP.
- **Reproduksi (konseptual):** tekan Daftar ulang; saat worker menunggu DELETE, tekan tile untuk menyambung; setelah connect UP, `prefs.clear()` menghapus kredensial; UI reset menampilkan DOWN.
- **Dampak pengguna:** Tunnel mati/putus tak terduga; registrasi hilang; UI tidak sesuai kenyataan.
- **Bukti teknis:** `cancelIntent`/`bumpIntent` ada, tetapi `down()`/`unregister()` tidak menerima/memeriksa `gen`. `reset()` memakai `applyState(Tunnel.State.DOWN)`.
- **Perbaikan diterapkan:** `disconnect()`/`reset()` memegang `gen` dan memeriksa `intentStale` sebelum `down()`; reset memeriksa stale sebelum `unregister()`; `VelumApi.unregister(shouldContinue)` memeriksa sebelum DELETE dan sebelum `clear()`; tile memeriksa `cancel.gen` sebelum `down()`.
- **Regression test:** `VelumIntentPolicyTest` (5 test) dan `VelumIntentStateTest` (4 test) PASS.
- **Status:** **Mitigated locally; regression test PASS; residual check-to-effect window; race runtime NOT VERIFIED.**

### VELUM-STATE-003 — `cleanupIfStillOwned()` dapat meninggalkan tunnel UP setelah pengguna memutus

- **ID:** VELUM-STATE-003
- **Severity:** P2 (High)
- **File/baris:** `VelumConnectionContract.kt:112-120`; `VelumController.kt:312-321`; `BootReceiver.kt:99-110`; `ReconnectMonitor.kt:252-262`, `297-303`; `VelumTunnel.kt:108-140`
- **Kategori:** Confirmed static defect (race) — fixed locally
- **Deskripsi:** Bila `connect()`/`reconnect()` menjadi stale setelah `up()` berhasil, `cleanupIfStillOwned()` sengaja tidak memanggil `down()` karena berasumsi pemilik niat baru akan membersihkan. Bila pemilik baru adalah `disconnect()` yang sudah selesai lebih dulu, tidak ada yang menurunkan tunnel.
- **Root cause:** Asumsi “pemilik baru selalu menangani cleanup” tidak selalu benar; urutan `down()` pemilik baru dapat terjadi sebelum `up()` operasi lama.
- **Kondisi:** `connect`/`reconnect` basi menyelesaikan `up()` setelah `disconnect` selesai; `markUpIfCurrent` gagal karena stale; controller/tile tidak menurunkan tunnel.
- **Expected:** Tunnel DOWN bila niat terbaru OFF.
- **Actual:** Tunnel UP dengan `wasUp=false`; UI/diagnostik dapat menunjukkan `Status: Tersambung` + `Niat: Mati`.
- **Reproduksi (konseptual):** model urutan pada bagian G; pada perangkat, picu dengan tile connect dan Putuskan dalam jendela sempit.
- **Dampak pengguna:** VPN tetap aktif setelah pengguna memutus; risiko privasi.
- **Bukti teknis:** `cleanupIfStillOwned` hanya `down` bila `!cancelled()`; `markUpIfCurrent` false tidak diikuti `down`; model Python menunjukkan state UP/wasUp false.
- **Perbaikan diterapkan:** `VelumTunnel.desiredUp` menyimpan arah niat terbaru; `VelumIntentPolicy.shouldDownAfterFailedConnect()` memutuskan teardown; `cleanupIfStillOwned()`, controller, boot, dan reconnect memakai policy yang sama.
- **Regression test:** `VelumIntentPolicyTest` (5 test) dan `VelumIntentStateTest` (4 test) PASS.
- **Status:** **Mitigated locally; regression test PASS; residual check-to-effect window; race runtime NOT VERIFIED.**

### VELUM-UI-001 — `VelumInsets` menghapus padding akar layout

- **ID:** VELUM-UI-001
- **Severity:** P2 (Medium)
- **File/baris:** `VelumInsets.kt:23-45`; `VelumInsetsPolicy.kt`; `activity_main.xml:21-24`
- **Kategori:** Confirmed static defect (UI/layout) — fixed locally
- **Deskripsi:** `applySystemBars()` memanggil `view.setPadding(bars.left, bars.top, bars.right, bars.bottom)`. Ini mengganti padding yang sudah ada, bukan menambahkannya.
- **Root cause:** `setPadding()` bersifat absolut; padding XML 20dp/4dp/8dp tidak digabungkan dengan inset.
- **Kondisi:** Semua perangkat; pada portrait, inset kiri/kanan biasanya 0 sehingga padding horizontal 20dp hilang.
- **Expected:** Padding desain (20dp horizontal) dipertahankan dan inset sistem ditambahkan.
- **Actual:** Sebelum fix, konten dapat menempel ke tepi layar; padding atas/bawah XML juga hilang.
- **Reproduksi:** buka layar utama pada perangkat portrait; ukur jarak kartu ke tepi.
- **Dampak pengguna:** Tampilan tidak sesuai desain; pada layar dengan cutout/gesture dapat terlihat sesak.
- **Bukti teknis:** `setPadding` di listener; XML `paddingStart/End=20dp`.
- **Perbaikan diterapkan:** padding awal disimpan di tag view, lalu `VelumInsetsPolicy.padded()` menambahkan inset; callback berulang tidak menumpuk.
- **Regression test:** `VelumInsetsPolicyTest` (3 test) PASS.
- **Status:** **Fixed locally; regression test PASS; visual runtime NOT VERIFIED.**

### VELUM-ENDP-001 — Menghapus endpoint manual tidak kembali ke pemilihan otomatis

- **ID:** VELUM-ENDP-001
- **Severity:** P2 (Medium)
- **File/baris:** `VelumController.kt:553-564` (`rememberWorkingEndpoint`), call sites `VelumController.kt:302`, `527`, `406`; `VelumProbePolicy.kt:24-48`; `Prefs.kt:108-115`; `MainActivity.kt:300-319`
- **Kategori:** Confirmed static defect (functional) — fixed locally
- **Deskripsi:** Saat endpoint manual aktif dan connect/test berhasil, `rememberWorkingEndpoint()` menulis `prefs.workingEndpoint = prefs.effectiveEndpoint` (yaitu endpoint manual). Setelah pengguna menghapus manual, `effectiveEndpoint` jatuh ke `workingEndpoint` (nilai manual lama) sebelum `speedEndpoint`/endpoint registrasi.
- **Root cause:** `workingEndpoint` tidak dibedakan dari endpoint manual; `effectiveEndpoint` memprioritaskan `workingEndpoint` di atas hasil proba.
- **Kondisi:** Pengguna menyetel manual endpoint, berhasil connect (atau auto-test), lalu memilih Hapus pada dialog endpoint.
- **Expected:** Setelah Hapus, pemilihan otomatis (working/speed/registration) dipakai.
- **Actual:** Sebelum fix, endpoint manual lama tetap dipakai; UI menampilkan “Pemilihan otomatis · proba tiap jam” tetapi tunnel tetap ke endpoint manual lama.
- **Reproduksi:** set manual `1.2.3.4:2408`; sambungkan; Hapus manual; sambungkan lagi; amati `Endpoint` di diagnostik tetap `1.2.3.4:2408`.
- **Dampak pengguna:** Tidak bisa kembali ke otomatis; koneksi bisa gagal terus.
- **Bukti teknis:** model Python: setelah `working=manual`, `manual=None` → `effective` tetap manual. `rememberWorkingEndpoint` tidak memeriksa `manualEndpoint`.
- **Perbaikan diterapkan:** `VelumProbePolicy.workingEndpointAfterHandshake()` tidak menulis manual ke `workingEndpoint`; `workingEndpointAfterManualClear()` membersihkan nilai manual lama; `Prefs.effectiveEndpoint` memakai satu fungsi prioritas.
- **Regression test:** `VelumProbePolicyTest` (7 test) PASS.
- **Status:** **Fixed locally; regression test PASS; runtime NOT VERIFIED.**

### VELUM-UI-002 — Status/tombol dapat tertinggal setelah `busy` selesai

- **ID:** VELUM-UI-002
- **Severity:** P3 (Medium/Low)
- **File/baris:** `MainActivity.kt:529-550` (`render`), `VelumController.kt:190-206` (`applyState`), `710-713` (`setBusy`), `241-330` (`connect`)
- **Kategori:** Potential/confirmed logic risk (race)
- **Deskripsi:** `render()` kembali lebih awal bila `controller.busy` true. `setBusy(false)` hanya mengaktifkan tombol; tidak memanggil render. Pada connect sukses, `applyState` dan `ui.setBusy(false)` diposting terpisah; bila `applyState` diproses sebelum `busy` menjadi false, status tetap “Menyambung…” dan tombol tetap “Sambungkan”.
- **Root cause:** Tidak ada render ulang setelah busy dilepas; urutan posting tidak menjamin render melihat `busy=false`.
- **Kondisi:** Main thread memproses `applyState` sementara `controller.busy` masih true; tidak ada `applyState` berikutnya (mis. `refreshState` monitor) setelah `busy=false`.
- **Expected:** Setelah busy selesai, UI selalu menampilkan state sebenarnya.
- **Actual:** UI dapat menampilkan status/tombol lama sampai event berikutnya (mis. onStart/onStop).
- **Reproduksi (konseptual):** model Python pada bagian G; pada perangkat perlu timing.
- **Dampak pengguna:** Menekan “Sambungkan” yang tampil bisa justru memutus tunnel; informasi status salah.
- **Bukti teknis:** `render` early return; `setBusy` tidak render; `applyState`/`setBusy` posting terpisah.
- **Solusi yang direkomendasikan:** panggil `applyState(VelumTunnel.state)` (atau `ui.render`) setelah `busy=false`, dengan penjagaan agar tidak menimpa status sementara yang memang masih aktif.
- **Regression test:** UI/instrumentation test dengan urutan main-thread yang dikontrol.
- **Status:** **Potential/race; runtime NOT VERIFIED; belum diperbaiki.**

### VELUM-MSG-001 — Pesan “VPN mungkin masih aktif” tidak tampil untuk error jaringan/layanan

- **ID:** VELUM-MSG-001
- **Severity:** P3 (Medium/Low)
- **File/baris:** `VelumController.kt:415-433`, `440-455`, `724-736`
- **Kategori:** Confirmed static defect (UX/communication)
- **Deskripsi:** `messageFor(resId, e)` mengabaikan `resId` untuk `NETWORK`, `SERVER_REJECT`, `SERVICE_BLOCKED`, dan `KEYSTORE`; hanya `UNKNOWN` yang memakai `resId`. `err_disconnect` dan `err_reset` (yang berisi peringatan “VPN mungkin masih aktif”/“registrasi tidak dihapus”) hanya muncul untuk `UNKNOWN`.
- **Root cause:** Klasifikasi error diprioritaskan di atas konteks aksi.
- **Kondisi:** `VelumTunnel.down()` gagal dengan `IOException`/`SecurityException` yang diklasifikasikan NETWORK/SERVICE_BLOCKED.
- **Expected:** Pengguna melihat konteks aksi (“Gagal memutuskan VPN; VPN mungkin masih aktif”) plus detail.
- **Actual:** Pengguna melihat “Kesalahan jaringan: …” atau pesan layanan umum, tanpa peringatan bahwa VPN masih aktif.
- **Reproduksi:** picu kegagalan `down()` dengan exception jaringan; amati pesan.
- **Dampak pengguna:** Tidak tahu VPN masih aktif; risiko privasi.
- **Bukti teknis:** branch `when` di `messageFor`; string baru hanya dipakai untuk UNKNOWN.
- **Solusi yang direkomendasikan:** tambahkan parameter konteks aksi; tampilkan peringatan disconnect/reset untuk semua jenis error, dengan detail sebagai tambahan.
- **Regression test:** unit test mapping `(resId, exception)` untuk setiap Kind.
- **Status:** **Confirmed static; runtime NOT VERIFIED; belum diperbaiki.**

### VELUM-NET-001 — Tidak ada fallback port UDP WireGuard

- **ID:** VELUM-NET-001
- **Severity:** P2 (confirmed mismatch)
- **File/baris:** `VelumUpstream.kt:53-58`; `VelumPortFallback.kt`; `EndpointProbe.kt:208-214`; `VelumController.kt:360-407`
- **Kategori:** Confirmed mismatch with official Cloudflare docs — fixed locally
- **Deskripsi:** Port WireGuard di-hardcode 2408 di seluruh jalur; `VelumRegistration.parse()` hanya membaca `endpoint.host` dan tidak memakai daftar port alternatif dari respons registrasi.
- **Root cause:** Implementasi mengasumsikan UDP 2408 selalu tersedia.
- **Kondisi:** Dokumentasi resmi Cloudflare (`Cloudflare One Client with firewall`) menyebut fallback ports WireGuard **UDP 500, 1701, 4500**. Aplikasi tidak mencoba port tersebut ketika 2408 diblokir.
- **Expected:** Fallback ke port resmi 500/1701/4500 bila 2408 gagal.
- **Actual:** Semua kandidat memakai port 2408; connect gagal pada jaringan yang memblokir 2408.
- **Reproduksi:** blokir UDP 2408 pada jaringan uji; coba connect; amati tidak ada percobaan ke 500/1701/4500.
- **Dampak pengguna:** VPN tidak bisa dipakai di jaringan tertentu meskipun port fallback resmi tersedia.
- **Bukti teknis:** konstanta 2408 di `VelumUpstream`/`EndpointProbe`/`VelumRegistration`; `VelumRegistration.Result` hanya `endpoint`; tidak ada daftar port.
- **Perbaikan diterapkan:** `VelumUpstream.WG_FALLBACK_PORTS` (500/1701/4500); `VelumPortFallback` menyusun kandidat; `VelumController.tryPortFallback()` mencoba port fallback setelah handshake 2408 gagal, memverifikasi handshake, dan tidak mengubah endpoint manual.
- **Regression test:** `VelumPortFallbackTest` (4), `VelumUpstreamTest` (port), `VelumEndpointChoiceTest` (`endpointFor`) PASS.
- **Status:** **Fixed locally; unit test PASS; network-shaping/device test dengan UDP 2408 diblokir NOT VERIFIED.**

### VELUM-NET-002 — Tidak ada kandidat ingress IPv6

- **ID:** VELUM-NET-002
- **Severity:** P2 (confirmed gap)
- **File/baris:** `VelumUpstream.kt:60-77`; `VelumDoh.kt:21-45`; `EndpointProbe.kt:32-38`, `145-177`, `269-280`; `VelumEndpointChoice.kt:75-80`
- **Kategori:** Confirmed gap vs official Cloudflare docs — fixed locally
- **Deskripsi:** Dokumentasi resmi menyebut ingress IPv6 WireGuard `2606:4700:100::/48`. Velum tidak memiliki kandidat IPv6; DoH hanya meminta rekaman A; `EndpointProbe` hanya memprobe IPv4.
- **Root cause:** Seluruh pemilihan endpoint dirancang IPv4-only.
- **Kondisi:** Perangkat/jaringan IPv6-only, atau IPv4 path diblokir.
- **Expected:** Kandidat ingress IPv6 dan fallback AAAA bila IPv4 tidak tersedia.
- **Actual:** Tidak ada kandidat IPv6; connect dapat gagal total pada jaringan IPv6-only.
- **Reproduksi:** jalankan pada jaringan IPv6-only; amati tidak ada percobaan ke `2606:4700:100::/48`.
- **Dampak pengguna:** VPN tidak bisa dipakai pada sebagian jaringan.
- **Bukti teknis:** `VelumUpstream.CANDIDATES` hanya IPv4; `VelumDoh.parseARecords` hanya type 1; `EndpointProbe` memakai `isIpv4`.
- **Perbaikan diterapkan:** kandidat IPv6 dalam `2606:4700:100::/48` + cadangan komunitas; DoH A dan AAAA (`parseAddresses`); `sanitizeDohCandidates` menerima IPv6; probe IPv6 tetap disertakan walau TCP:443 gagal; endpoint IPv6 dibungkus `[addr]:port`. Alamat spesifik dalam /48 belum diverifikasi reachability-nya.
- **Regression test:** `VelumDohTest` (9), `VelumUpstreamTest` (9), `VelumEndpointChoiceTest` (14), `VelumProbePolicyTest` (8) PASS.
- **Status:** **Fixed locally; unit test PASS; IPv6-only/device runtime NOT VERIFIED.**

### RISK-PIN-001 — Rotasi certificate pin sebelum 2027-03-31

- **ID:** RISK-PIN-001
- **Severity:** P2 (operational)
- **File/baris:** `app/src/main/res/xml/network_security_config.xml:56` (`pin-set expiration="2027-03-31"`)
- **Kategori:** Residual operational risk
- **Deskripsi:** Pin set memiliki expiration 2027-03-31. Setelah tanggal itu platform mengabaikan pin (fail-open). Sebelum tanggal itu, CA baru yang tidak ada di set akan membuat TLS gagal (fail-closed).
- **Root cause:** Rotasi pin adalah proses manual; tidak ada otomatisasi.
- **Kondisi:** Cloudflare mengganti CA sebelum rotasi, atau tanggal expiration terlewat.
- **Expected:** Pin disegarkan setiap rilis; minimal satu pin CA valid dipertahankan.
- **Actual:** Pin masih pada set 2026-09-14; belum diverifikasi ulang pada 2026-12-01.
- **Reproduksi:** periksa CT log dan sertifikat yang disajikan; bandingkan SPKI.
- **Dampak pengguna:** Registrasi gagal (`SSLHandshakeException`) atau pin fail-open setelah expiration.
- **Bukti teknis:** expiration + prosedur di `SECURITY.md`.
- **Solusi yang direkomendasikan:** jalankan prosedur rotasi sebelum rilis berikutnya; verifikasi di perangkat.
- **Regression test:** device TLS test; CI tidak bisa memvalidasi pin.
- **Status:** **Residual risk; belum dirotasi pada audit ini.**

---

## O. Potential & Low-Severity Findings

| ID | Severity | File/baris | Temuan | Dampak | Status |
|---|---|---|---|---|---|
| VELUM-FMT-001 | P3 | `VelumFormat.kt:154-184` | Parser IPv6 menerima grup bertitik di posisi non-tail | Validasi input lemah; gagal lebih lambat | Confirmed static (replika vs `ipaddress`); belum diperbaiki |
| VELUM-NET-002 | P2 | `VelumUpstream.kt:54-62`; `VelumDoh.kt:25-40`; `EndpointProbe.kt:175-178` | Tidak ada kandidat ingress IPv6; DoH hanya A | Jaringan IPv6-only berisiko tidak bisa connect | Confirmed static + docs resmi; belum diperbaiki |
| VELUM-WARP-001 | P3 | `VelumUpstream.kt:15-48`; `VelumApi.kt:39-58`; `VelumRegistration.kt:35-53` | API registrasi consumer, header, body, dan bentuk respons tidak dipublikasikan di dokumentasi resmi | Tidak bisa divalidasi terhadap docs; risiko perubahan upstream | `[belum diverifikasi]`; mengikuti perilaku klien/wgcf |
| VELUM-WARP-002 | P3 | `VelumTunnel.kt`; `VelumUpstream.kt` | WireGuard-only; consumer WARP default MASQUE | Risiko kompatibilitas bila WireGuard dihentikan | Scope difference; belum diperbaiki |
| VELUM-WARP-003 | P3 | `VelumUpstream.kt:54-62` | Kandidat `162.159.195.1` dan `188.114.96-99.1` tidak tercantum di halaman resmi yang dibaca | Kandidat bisa usang/tidak valid | `[belum diverifikasi]`; belum diperbaiki |
| VELUM-WARP-004 | P3 | `VelumUpstream.kt:51` | `engage.cloudflareclient.com` didokumentasikan sebagai connectivity check, bukan endpoint WireGuard eksplisit | Endpoint default bisa berubah perilaku | `[belum diverifikasi]`; belum diperbaiki |
| VELUM-TEST-001 | P3 | `VelumController.kt:509-551`; `VelumConnectionContract.kt:80-106` | Test trace memakai baseline 0 | Handshake lama dapat dianggap bukti sesi baru setelah restart | Potential; belum diperbaiki |
| VELUM-LOG-001 | P3 | `VelumLog.w` call sites (grep) | Exception message dapat memuat host/IP endpoint di log rilis | Privasi/logcat | Confirmed static; belum diperbaiki |
| VELUM-PRIV-001 | P3 | `MainActivity.kt:337-370`; `VelumDiagnostics.kt:131-173` | Diagnostik memuat endpoint manual pengguna | Endpoint pribadi tersalin ke clipboard | Design/privacy; belum diperbaiki |
| VELUM-UI-003 | P3 | `VelumController.kt:509-540`, `693-708` | Uji tombol digantikan uji otomatis; flag status tidak direset | Status “Menguji…” dapat tertinggal | Potential; belum diperbaiki |
| VELUM-UI-004 | P3 | `VelumController.kt:440-455` | `reset()` tidak menulis status “Memutus…” | Status lama tampil selama reset | Confirmed static; belum diperbaiki |
| VELUM-UI-005 | P3 | `AppExclusionActivity.kt:37-81` | Checkbox belum disimpan hilang saat rotasi | UX | Confirmed static; belum diperbaiki |
| VELUM-UI-006 | P3 | `MainActivity.kt:430-432`, `529-550` | `setStatusText` tidak mengubah warna | Teks status dapat berwarna lama | Confirmed static; belum diperbaiki |
| VELUM-MSG-002 | P3 | `VelumController.kt:562-643`; `MainActivity.kt:466-479` | Detail FAILED/NO_DATA tidak ditampilkan untuk uji tombol | Diagnosis pengguna buruk | Confirmed static; belum diperbaiki |
| VELUM-PERF-001 | P3 | `AppExclusionActivity.kt:175-185` | Query package + label di main thread | Jank | Known TODO 72; belum diperbaiki |
| VELUM-PERF-002 | P3 | `VelumController.kt:56`, `241-330`, `415-433` | Disconnect menunggu connect di worker yang sama | UI lambat merespons Putuskan | Potential; belum diperbaiki |
| VELUM-ACCESS-001 | P3 | `activity_main.xml:1-24` | Layar utama tanpa ScrollView | Konten terpotong pada font besar | Accepted design; belum diperbaiki |
| VELUM-TILE-001 | P3 | `VelumTileService.kt:46`, `117` | `worker.execute` tidak menangkap `RejectedExecutionException` | Crash setelah `onDestroy` (jarang) | Potential; belum diperbaiki |
| VELUM-TILE-002 | P3 | `VelumTileService.kt:46-66`, `128-139` | `openApp()` dari worker thread | API UI dari thread latar | Potential; belum diverifikasi |
| VELUM-NOTIF-001 | P3 | `third_party/.../foreground-service.patch:66`; `ic_launcher_tile.xml` | Ikon notifikasi memakai adaptive launcher icon | Ikon kecil dapat tampil buruk | Potential visual; belum diverifikasi |
| VELUM-API-001 | P3 | `VelumRegistration.kt:46-53` | Tidak memvalidasi sintaks v4/v6/public key | Registrasi tidak sah tersimpan | Confirmed static; belum diperbaiki |
| VELUM-API-002 | P3 | `Prefs.kt:194-212` | Read-back `saveRegistration` tidak memeriksa `addressV6` | Verifikasi transaksi tidak lengkap | Confirmed static; belum diperbaiki |
| VELUM-API-003 | P3 | `VelumApi.kt:99-110`; `VelumController.kt:440-455` | Kegagalan `prefs.clear()` setelah DELETE adalah `IOException` sehingga diklasifikasikan NETWORK dan menampilkan “Kesalahan jaringan”, bukan kegagalan penyimpanan; `err_reset` tidak tampil | Pesan menyesatkan; pengguna tidak tahu penyebab sebenarnya | Confirmed static; belum diperbaiki |
| VELUM-API-004 | P3 | `VelumApi.kt:39-58` | Registrasi server yatim bila `saveRegistration` gagal | Sampah akun server | Confirmed static; belum diperbaiki |
| VELUM-BOOT-001 | P3 | `BootReceiver.kt:30-47` | `Prefs.of`/`VpnService.prepare` di main thread | Jank/ANR di broadcast | Confirmed static; belum diperbaiki |
| VELUM-CI-002 | P3 | `.github/workflows/build.yml:180-188`, `298-303` | `mapping.txt` hanya diunggah untuk preview, bukan release | Stack trace rilis tidak terbaca | Confirmed static; belum diperbaiki |
| VELUM-DEP-001 | P3 | `gradle/wrapper/gradle-wrapper.properties`; tidak ada lockfile/verification metadata | Tidak ada checksum distribusi Gradle/dependency verification | Supply-chain/reproducibility | Confirmed static; belum diperbaiki |
| VELUM-DOC-001 | P3 | lihat R | Banyak mismatch dokumentasi/implementasi | Kebingungan operator | Confirmed static; belum diperbaiki |
| VELUM-DEAD-001 | P3 | `ConnectedSubtitle.kt`, `RotatingTextPicker.kt`, `VelumRecoveryDecision.kt:32`, `VelumController.kt:8`; lint `UnusedResources` | Dead code, unused import, unused catalog entry, dan 11 resource tidak terpakai (`title_*`, `icon_*`, `notif_channel`, `notif_connected`) | Perawatan/ukuran APK | Confirmed static + lint; belum diperbaiki |
| VELUM-TEST-002 | P3 | `VelumConnectionContractTest.kt:13-22` | Test “semua entry point” hanya menguji `accepted()` | Coverage semu | Confirmed static; belum diperbaiki |
| VELUM-TEST-003 | P3 | `VelumFormatTest.kt:123-128` | Fixture expanded 8-grup tidak lagi diuji sebagai valid: commit `7cdea47` mengubahnya menjadi 7-grup (tidak sah), lalu `02016e7` menghapus baris itu; bug parser IPv6 juga tidak diuji | Regresi tidak tertangkap | Confirmed static; belum diperbaiki |

---

## P. Fixed Issues

Dua fix P2 diterapkan **lokal** (belum di-commit/push), masing-masing dengan regression test JVM:

### P.1 VELUM-ENDP-001 — endpoint manual tidak kembali ke otomatis

- **Root cause:** `rememberWorkingEndpoint()` menyimpan `prefs.effectiveEndpoint` (termasuk manual) ke `workingEndpoint`, yang diprioritaskan di atas `speedEndpoint`.
- **Perubahan:**
  - `VelumProbePolicy.effectiveEndpoint()` menjadi satu sumber urutan prioritas; `Prefs.effectiveEndpoint` memakainya.
  - `VelumProbePolicy.workingEndpointAfterHandshake()` tidak menulis manual ke `workingEndpoint`.
  - `VelumProbePolicy.workingEndpointAfterManualClear()` membersihkan `workingEndpoint` yang berasal dari manual lama.
  - `MainActivity.applyManualEndpoint()` memanggil pembersihan tersebut saat manual dihapus.
- **Test:** `VelumProbePolicyTest` — 7 test PASS.
- **Validasi:** `testDebugUnitTest`, `assembleDebug`, `assemblePreview`, `lintDebug` PASS.
- **Batas:** runtime perangkat belum diuji.

### P.2 VELUM-UI-001 — padding akar layout hilang

- **Root cause:** `setPadding()` absolut mengganti padding XML.
- **Perubahan:**
  - `VelumInsetsPolicy.padded()` menghitung padding awal + inset.
  - `VelumInsets.applySystemBars()` menyimpan padding awal di tag view dan memakai policy; callback berulang tidak menumpuk.
- **Test:** `VelumInsetsPolicyTest` — 3 test PASS.
- **Validasi:** `testDebugUnitTest`, `assembleDebug`, `assemblePreview`, `lintDebug` PASS.
- **Batas:** visual perangkat/screenshot test belum dijalankan.

### P.3 Pin chain live

- **Test baru:** `VelumPinConfigTest` (3 test) PASS — 6 pin SHA-256, domain, cleartext false, expiration.
- **Script baru:** `tools/verify_pin_chain.sh` PASS — chain live `api.cloudflareclient.com` (2026-12-01) memuat issuer `YE1` yang SPKI-nya cocok dengan pin.
- **Batas:** expiration `2027-03-31` tetap wajib dirotasi; device TLS belum diuji.

### P.4 VELUM-STATE-001 — kegagalan commit niat putus

- **Perubahan:** `VelumTunnel.cancelIntent()` mengembalikan `CancelResult(gen, persisted)`; `disconnect()` menampilkan pesan bila commit gagal; tile/`onStateChange()` mencatat kegagalan; `VelumIntentPolicy.shouldReportCancelFailure()` menjadi aturan murni.
- **Test:** `VelumIntentStateTest` (4) + `VelumIntentPolicyTest` (5) PASS.
- **Batas:** injeksi kegagalan storage nyata belum diuji di perangkat.

### P.5 VELUM-ANR-001 — commit/lock di main thread

- **Perubahan:** `disconnect()`/`reset()` di main thread hanya `bumpIntent(false)` (atomic); `clearUpIfCurrent()` (lock + commit) di worker. Tile/`onStateChange()` sudah di worker/backend.
- **Test:** `VelumIntentStateTest` memverifikasi generasi/arah niat dan hasil commit.
- **Batas:** StrictMode/main-thread watchdog di perangkat belum dijalankan.

### P.6 VELUM-STATE-002 — down/unregister tanpa guard generasi

- **Perubahan:** `disconnect()`/`reset()` memeriksa `intentStale` sebelum `down()`; reset memeriksa stale sebelum `unregister()`; `VelumApi.unregister(shouldContinue)` memeriksa sebelum DELETE dan `clear()`; tile memeriksa `cancel.gen`.
- **Test:** `VelumIntentPolicyTest` (5) + `VelumIntentStateTest` (4) PASS.
- **Batas:** race runtime dengan latch belum dijalankan.

### P.7 VELUM-STATE-003 — cleanup stale meninggalkan tunnel UP

- **Perubahan:** `VelumTunnel.desiredUp` menyimpan arah niat; `VelumIntentPolicy.shouldDownAfterFailedConnect()` dipakai di `cleanupIfStillOwned()`, controller, boot, dan reconnect.
- **Test:** `VelumIntentPolicyTest` (5) + `VelumIntentStateTest` (4) PASS.
- **Batas:** race runtime dengan latch belum dijalankan.

### P.8 VELUM-NET-001 — fallback port UDP

- **Perubahan:** `VelumUpstream.WG_FALLBACK_PORTS` (500/1701/4500); `VelumPortFallback`; `EndpointProbe.applyPortCandidate()`; `VelumController.tryPortFallback()` setelah handshake 2408 gagal. Endpoint manual tidak diubah portnya.
- **Test:** `VelumPortFallbackTest` (4), `VelumUpstreamTest` (port), `VelumEndpointChoiceTest` (`endpointFor`) PASS.
- **Batas:** network shaping UDP 2408 diblokir dan device test belum dijalankan.

### P.9 VELUM-NET-002 — ingress IPv6

- **Perubahan:** kandidat IPv6 `2606:4700:100::/48`; DoH A+AAAA; `VelumDoh.parseAddresses`; `sanitizeDohCandidates` menerima IPv6; probe IPv6 tetap disertakan walau TCP:443 gagal; endpoint `[addr]:port`.
- **Test:** `VelumDohTest` (9), `VelumUpstreamTest` (9), `VelumEndpointChoiceTest` (14), `VelumProbePolicyTest` (8) PASS.
- **Batas:** IPv6-only/device runtime belum dijalankan.

Tidak ada perubahan source lain di luar fix P.1–P.9. Perubahan state machine dan jaringan dilakukan setelah persetujuan eksplisit; tetap perlu stress test perangkat.

Status `BUG-CI-001`:

- **Remediasi ada:** `.github/workflows/build.yml:114-118` tidak lagi memakai `continue-on-error`; `app/build.gradle.kts:90` `abortOnError = true`.
- **Verifikasi statis:** PASS.
- **Verifikasi CI base:** PASS — run `35584579019` pada `02016e7`, step `Lint debug` success.
- **Catatan:** `.github/workflows/build.yml:141` masih menulis “Lint (advisori)” di ringkasan; kosmetik.

`docs/audits/findings.md` **tidak diubah** karena perubahan lokal belum di-commit/diverifikasi CI/perangkat. Rekomendasi: catat VELUM-ENDP-001 dan VELUM-UI-001 sebagai fixed setelah commit + CI, dan tetap buka VELUM-STATE-001/002/003, VELUM-ANR-001, VELUM-NET-001/002, serta RISK-PIN-001.

---

## Q. Remaining Risks

1. **Runtime/device evidence minimal.** Satu trace perangkat menunjukkan `warp=on` dan egress IPv6; model/versi Android tidak dicatat. FGS, Doze, OEM, Always-on, Lockdown, reboot, tile, dan network handover tetap NOT VERIFIED; `adb` tidak terhubung dan `/dev/kvm` tidak tersedia.
2. **State machine/ANR P2** (VELUM-STATE-001/002/003, VELUM-ANR-001) sudah ditangani lokal + unit test PASS; stress test/instrumentation perangkat belum dijalankan.
3. **Layout P2** (VELUM-UI-001) sudah diperbaiki lokal + regression test PASS; visual perangkat belum diverifikasi.
4. **Endpoint manual P2** (VELUM-ENDP-001) sudah diperbaiki lokal + regression test PASS; runtime perangkat belum diverifikasi.
5. **Certificate pin expiration** 2027-03-31; rotasi wajib. Chain live 2026-12-01 cocok dengan pin YE1 (`tools/verify_pin_chain.sh` PASS), jadi pin set saat ini tidak brick.
6. **Port fallback** sudah ditangani lokal (UDP 500/1701/4500); network shaping/device test dengan UDP 2408 diblokir belum dijalankan.
7. **Instrumentation test sudah ditambahkan tetapi belum dijalankan.** 199 unit test lulus; `assembleDebugAndroidTest` PASS. Runtime instrumentasi BLOCKED karena `/dev/kvm` tidak tersedia. Lifecycle, FGS, tile, boot, dan network-transition di perangkat tetap NOT VERIFIED.
8. **Signed release lokal** sudah dibuat dengan keystore baru di luar repo dan `apksigner` PASS; install/upgrade di perangkat belum diuji. APK lama dengan kunci berbeda harus di-uninstall. CI signed release PASS pada base run `35584579019`, tetapi perubahan lokal belum masuk CI; mapping rilis juga tidak diunggah (hanya preview).
9. **Dependency verification/lock** belum ada; Gradle wrapper tidak memakai `distributionSha256Sum`.
10. **R8 runtime** (terutama Tink/EncryptedSharedPreferences) belum diuji pada perangkat. Build preview R8 PASS, tetapi runtime belum.
11. **16 KB page size** belum diverifikasi dengan `zipalign -c -P 16`.
12. **Notification icon** adaptive; tampilan belum diverifikasi.
13. **Log rilis** dapat memuat endpoint host/IP dari exception message (VELUM-LOG-001).
14. **`StaticFieldLeak` lint warning** pada `VelumTunnel.kt:42` belum dianalisis dengan profiler; kemungkinan false positive karena application context, tetapi belum terbukti.
15. **Jaringan IPv6-only** sudah memiliki kandidat ingress IPv6 dan DoH AAAA; runtime IPv6-only belum diuji (VELUM-NET-002).
16. **API registrasi consumer** (`api.cloudflareclient.com/v0a2158`), header, body, dan bentuk respons tidak dipublikasikan di dokumentasi resmi; perubahan upstream tidak bisa diprediksi dari docs (VELUM-WARP-001).
17. **WireGuard-only**: consumer WARP resmi memakai MASQUE sebagai default, dengan WireGuard sebagai opsi. Velum tidak memiliki fallback MASQUE (VELUM-WARP-002).

---

## R. Changed Files

| Berkas | Status | Alasan |
|---|---|---|
| `app/src/main/java/com/rollinkxx/velum/BootReceiver.kt` | **modified** | Guard down setelah kegagalan boot |
| `app/src/main/java/com/rollinkxx/velum/EndpointProbe.kt` | **modified** | DoH A+AAAA, IPv6 probe, port fallback |
| `app/src/main/java/com/rollinkxx/velum/MainActivity.kt` | **modified** | Bersihkan working lama saat manual berubah |
| `app/src/main/java/com/rollinkxx/velum/Prefs.kt` | **modified** | `effectiveEndpoint` memakai policy |
| `app/src/main/java/com/rollinkxx/velum/ReconnectMonitor.kt` | **modified** | Guard down setelah kegagalan recovery |
| `app/src/main/java/com/rollinkxx/velum/VelumApi.kt` | **modified** | `unregister(shouldContinue)` |
| `app/src/main/java/com/rollinkxx/velum/VelumConnectionContract.kt` | **modified** | Cleanup stale memakai `desiredUp` |
| `app/src/main/java/com/rollinkxx/velum/VelumController.kt` | **modified** | Guard generasi + commit off-main + port fallback |
| `app/src/main/java/com/rollinkxx/velum/VelumDoh.kt` | **modified** | Parse A + AAAA |
| `app/src/main/java/com/rollinkxx/velum/VelumEndpointChoice.kt` | **modified** | `endpointFor` IPv4/IPv6/domain |
| `app/src/main/java/com/rollinkxx/velum/VelumInsets.kt` | **modified** | Tambahkan inset ke padding awal |
| `app/src/main/java/com/rollinkxx/velum/VelumProbePolicy.kt` | **modified** | Policy endpoint + IPv6 DoH |
| `app/src/main/java/com/rollinkxx/velum/VelumRegistration.kt` | **modified** | Port default dari konstanta upstream |
| `app/src/main/java/com/rollinkxx/velum/VelumTileService.kt` | **modified** | Guard cancel/down ubin |
| `app/src/main/java/com/rollinkxx/velum/VelumTunnel.kt` | **modified** | `desiredUp`, `CancelResult`, guard generasi |
| `app/src/main/java/com/rollinkxx/velum/VelumUpstream.kt` | **modified** | Port fallback + kandidat IPv6 |
| `app/src/main/java/com/rollinkxx/velum/VelumInsetsPolicy.kt` | **baru** | Perhitungan padding murni |
| `app/src/main/java/com/rollinkxx/velum/VelumIntentPolicy.kt` | **baru** | Keputusan cleanup niat murni |
| `app/src/main/java/com/rollinkxx/velum/VelumPortFallback.kt` | **baru** | Kandidat port fallback |
| `app/src/test/java/com/rollinkxx/velum/VelumProbePolicyTest.kt` | **baru** | 8 regression test endpoint |
| `app/src/test/java/com/rollinkxx/velum/VelumInsetsPolicyTest.kt` | **baru** | 3 regression test padding |
| `app/src/test/java/com/rollinkxx/velum/VelumPinConfigTest.kt` | **baru** | 3 test integritas pin config |
| `app/src/test/java/com/rollinkxx/velum/VelumIntentPolicyTest.kt` | **baru** | 5 test policy niat |
| `app/src/test/java/com/rollinkxx/velum/VelumIntentStateTest.kt` | **baru** | 4 test state niat |
| `app/src/test/java/com/rollinkxx/velum/VelumPortFallbackTest.kt` | **baru** | 4 test port fallback |
| `app/src/test/java/com/rollinkxx/velum/VelumDohTest.kt` | **modified** | 9 test A/AAAA |
| `app/src/test/java/com/rollinkxx/velum/VelumEndpointChoiceTest.kt` | **modified** | 14 test endpoint |
| `app/src/test/java/com/rollinkxx/velum/VelumIoTest.kt` | **modified** | Ekspektasi sanitize IPv6 |
| `app/src/test/java/com/rollinkxx/velum/VelumUpstreamTest.kt` | **modified** | 9 test upstream |
| `tools/verify_pin_chain.sh` | **baru** | Verifikasi chain live vs pin |
| `arsip/AUDIT_REPORT_AUTONOMOUS.md` | **baru** | Laporan audit ini |

Working tree sebelum audit bersih. Tidak ada commit/push.

Selain laporan, environment memiliki artefak **di luar repository/gitignored**:

- `/workspace/toolchain/` — JDK, Android SDK, command-line tools (di luar repo).
- `local.properties` — `sdk.dir` (gitignored).
- `app/build/`, `.gradle/`, `~/.gradle/` — output build/cache (gitignored).

Tidak satu pun artefak tersebut masuk version control.

### R.1 Mismatch dokumentasi/implementasi (VELUM-DOC-001)

| Dokumen | Klaim | Implementasi |
|---|---|---|
| `docs/uji-perangkat.md:55-66` | `isUniversalApk = true`, empat APK, `versionCode` per ABI (`abiCode * 1000 + ...`) | `app/build.gradle.kts:74-75`: hanya `arm64-v8a`/`armeabi-v7a`, `isUniversalApk = false`, `versionCode = 1` |
| `docs/uji-perangkat.md:92` | Repo `rollinkxx/velum`, run ID lama | Repo `velum-tunnel/velum`; run ID historis |
| `.github/workflows/build.yml:141` | “Lint (advisori)” | Lint sekarang blocking untuk error |
| `.github/workflows/build.yml:296` | “Beberapa APK per ABI + satu universal” | Tidak ada universal |
| `docs/verifikasi-perangkat.md:64-66` | “deklarasi foreground service dihapus dari manifest” | Manifest mendeklarasikan `systemExempted` |
| `third_party/wireguard-tunnel/README.md:9` | `systemExempted` pada Android 10+ | Patch memakai type hanya API 34+; API 29–33 memakai 2-arg |
| `TODO.md` item 74 | “hapus deklarasi foreground service” | Manifest sekarang mendeklarasikan FGS |
| `arsip/.audit-fixes.md:55` | Laporan `.audit-*.md` tersimpan | Berkas tersebut tidak ada di repository |
| `metadata.json` | `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` | Tidak relevan dengan aplikasi Android |

---

## S. Final Verification Matrix

| Area | Status | Evidence | Confidence |
|---|---|---|---|
| Repository/HEAD identity | **PASS** | Branch `main`, base HEAD `02016e7`, remote main same; local fix/test belum di-commit | HIGH |
| Delta audit | **PASS** | 7 commit, diff source dibaca | HIGH |
| Static source review | **PASS with findings** | 34 file main + 24 test + manifest + resources + Gradle + CI | MEDIUM |
| AAR integrity | **PASS** | `sha256sum --check` OK | HIGH |
| AAR notification contract | **PASS** | `tools/verify_notification_contract.sh` PASS + constant pool | HIGH |
| Documentation gate | **PASS** | `periksa-dokumen.py` BERSIH (91 berkas) | HIGH |
| `git diff --check` | **PASS** | exit 0 | HIGH |
| JVM unit tests | **PASS** | 199 test, 0 failure/error/skip | HIGH |
| Debug build | **PASS** | 2 APK ABI (8.67 MB / 8.44 MB) | HIGH |
| Preview R8 build | **PASS** | 2 APK ABI (4.73 MB / 4.50 MB) + mapping | HIGH |
| Lint | **PASS with warnings** | 0 error, 37 warning; `abortOnError=true` | HIGH |
| CI lint gate remediation | **PASS** | Run `35584579019` step `Lint debug` success (base commit) | HIGH |
| CI base commit `02016e7` | **PASS** | Run `35584579019`: build, CodeQL, signed release success | HIGH |
| CI for local changes | **NOT VERIFIED** | Fix/test baru belum di-commit/push | — |
| Signed release | **PASS local + device install; upgrade continuity NOT VERIFIED** | Local `assembleRelease` + apksigner PASS; APK installed on device; CI base PASS | HIGH |
| Pin chain live | **PASS** | `tools/verify_pin_chain.sh`: issuer YE1 cocok dengan pin | HIGH |
| Lifecycle/concurrency | **PARTIAL** | STATE-001/002/003 + ANR-001 mitigated/fixed locally; unit tests PASS; device stress NOT VERIFIED | MEDIUM |
| Runtime/device behavior | **PARTIAL** | One device trace: `warp=on`, IPv6 egress, SG/SIN; full matrix NOT VERIFIED | MEDIUM |
| Security static controls | **PASS with findings** | Keystore/no plaintext/TLS/pin/manifest/logging reviewed | MEDIUM |
| Certificate pin rotation | **FAIL (operational)** | Expiration 2027-03-31 not rotated | HIGH |
| Networking static controls | **PASS** | HTTPS, bounds, timeouts, redirects, DoH A/AAAA, port fallback, IPv6 reviewed | MEDIUM |
| Cloudflare WARP docs alignment | **PASS (runtime NOT VERIFIED)** | Core tunnel params + fallback ports + IPv6 ingress implemented locally; registration API undocumented | MEDIUM |
| Networking runtime | **NOT VERIFIED** | No network shaping/device | — |
| Performance | **NOT VERIFIED** | No profiler; static only | LOW |
| UI features | **PARTIAL** | ENDP-001/UI-001 fixed locally + tests; state/ANR mitigated locally; visual/runtime NOT VERIFIED | MEDIUM |
| Test coverage | **PARTIAL** | 199 unit test PASS; instrumentation compiled; KVM/device run BLOCKED | MEDIUM |

---

## T. Final Conclusion

Berdasarkan bukti yang berhasil dikumpulkan:

- **Tidak ada P0/P1 yang dapat dibuktikan** pada environment ini.
- **Delapan defect P2 sudah ditangani lokal dengan regression test:** VELUM-UI-001, VELUM-ENDP-001, VELUM-STATE-001/002/003, VELUM-ANR-001, VELUM-NET-001, dan VELUM-NET-002 (**199 unit test PASS**).
- **Sisa P2 yang belum diperbaiki:** RISK-PIN-001 (operational).
- **Verifikasi otomatis PASS:** checksum, notification contract, **199 unit test**, `assembleDebug`, `assemblePreview` (R8), `assembleRelease` bertanda tangan, `lintDebug` (0 error, 37 warning), docs gate, `git diff --check`, `tools/verify_pin_chain.sh`, dan CI base `02016e7` (run `35584579019`: build, CodeQL, signed release).
- **Release APK lokal PASS:** dua APK ABI ditandatangani `CN=Velum Release` (SHA-256 `07:B1:...:6C:56`); APK baru sudah dipasang di perangkat. Upgrade continuity dengan kunci lama **NOT VERIFIED** (kunci baru, perlu uninstall).
- **Perubahan lokal belum masuk CI:** delapan fix + test baru belum di-commit/push, jadi CI untuk working tree ini **NOT VERIFIED**.
- **Verifikasi perangkat PARTIAL:** satu trace pada APK release baru menunjukkan `warp=on` dan egress IPv6 (SG/SIN); model/versi Android tidak dicatat. FGS, Doze, OEM, Always-on, Lockdown, reboot, tile, network handover, dan install/upgrade penuh belum diuji.
- **BUG-CI-001 sudah diremediasi dan diverifikasi di CI** pada base commit.
- **Cross-check dokumentasi resmi Cloudflare:** parameter inti selaras; fallback port dan ingress IPv6 sudah ditangani lokal; API registrasi consumer tetap tidak dipublikasikan.
- **Tidak ditemukan secret hardcoded.** Source produksi diubah hanya untuk delapan fix P2 yang diuji; tidak ada commit/push.

**Vonis akhir:** aplikasi **lulus seluruh verifikasi otomatis yang dapat dijalankan untuk base commit, dan delapan P2 sudah ditangani lokal dengan test**, tetapi **masih ada P2 pin dan belum lulus verifikasi runtime perangkat**. Aplikasi **tidak boleh disebut 100% bebas bug** sampai:

1. network-shaping UDP 2408 diblokir dan jaringan IPv6-only diuji di perangkat;
2. stress test/instrumentation state machine/ANR dijalankan di perangkat;
3. matriks perangkat Android 13–16/OEM dijalankan, termasuk lifecycle, FGS, tile, boot, network handover, Doze, Always-on, dan Lockdown;
4. rotasi certificate pin diselesaikan sebelum 2027-03-31;
5. signed release lokal/install-upgrade continuity dan R8 runtime Tink diverifikasi di perangkat;
6. mapping rilis dan verifikasi 16 KB page size diselesaikan.

---

## U. Eksekusi PLAN.md (2026-12-01)

`PLAN.md` dieksekusi berurutan Fase 1 → 4. Tidak ada commit/push.

### U.1 Fase 1 — verifikasi runtime

- Ditambahkan AndroidX Test (`runner` 1.7.0, `core` 1.7.0, `rules` 1.7.0,
  `ext:junit` 1.3.0, `espresso-core` 3.7.0), `testInstrumentationRunner`, dan
  Gradle Managed Device `atd31` (`Pixel 2`, API 31, `aosp-atd`).
- Tes baru: `MainActivityLifecycleTest` (cold start, recreate saat connect,
  executor shutdown), `BootReceiverTest`, `TileServiceTest`, `TestSupport`.
- CI baru: `.github/workflows/instrumented.yml` (PR, manual, mingguan), tanpa
  `continue-on-error`, dengan pemeriksaan `/dev/kvm`.
- **Bukti:** `assembleDebugAndroidTest` PASS. Setelah perbaikan akses `/dev/kvm`
  dan penambahan ABI `x86_64` (GMD `aosp-atd` adalah x86_64), PR #42 run
  [`46697213236`](https://github.com/rollinkxx/velum/actions/runs/46697213236)
  menjalankan **5 tes, 0 failure**, termasuk `recreateDuringInFlightConnectDoesNotCrash`
  dan `executorIsShutDownOnDestroy`.
- **Batas:** tes fisik perangkat (FGS, Doze, Always-on/Lockdown, handover, OEM)
  tetap belum dijalankan. `POT-STATE-001` terverifikasi untuk skenario lifecycle
  yang diuji; matriks perangkat tetap pending.

### U.2 Fase 2 — rotasi pin sebagai gerbang

- `tools/verify_pin_expiry.sh`: warn ≤120 hari, fail ≤90 hari; atribut hilang
  atau tanggal tidak valid = exit 1.
- Gate dipasang di job `verify` dan `release` (`build.yml`), plus workflow
  mingguan `.github/workflows/pin-rotation.yml` yang menjalankan expiry + chain live.
- `SECURITY.md` dan komentar XML diperbarui.
- **Bukti:** sisa 120 hari → warning, exit 0; `--fail-days 99999` → exit 1;
  salinan XML tanpa `expiration` → exit 1; `verify_pin_chain.sh` PASS (YE1).

### U.3 Fase 3 — identitas rilis

- `version.properties` menjadi satu sumber `versionCode`/`versionName`.
  `app/build.gradle.kts` membacanya dan gagal bila berkas/nilai tidak valid.
- `tools/verify_release_identity.sh` memeriksa format tag `vX.Y.Z`, kecocokan
  `versionName`, kenaikan `versionCode`, dan `HEAD == origin/main`.
- Gate dipasang di job `release`; `docs/rilis-github.md` diperbarui.
- **Bukti:** `--tag v0.1.0` PASS; `--tag v0.2.0` exit 1;
  `--require-main-head` PASS; menghapus `version.properties` membuat konfigurasi
  Gradle gagal; mengubah properties ke `2/9.9.9` menghasilkan
  `output-metadata.json` `versionCode=2`, `versionName=9.9.9`, lalu dikembalikan
  ke `1/0.1.0` dan dibangun ulang.

### U.4 Fase 4 — jejak peristiwa diagnostik

- `VelumLog.installRing(200)` + `recent(limit)`; ring in-memory, thread-safe,
  tanpa disk; `w`/`e` selalu, `d`/`i` hanya saat `verboseEnabled`.
- `VelumDiagnostics.Snapshot.recentEvents` + blok `Peristiwa terakhir:`;
  `MainActivity.copyDiagnostics()` mengisinya dengan 20 peristiwa terakhir.
- `VelumTunnel` menginstal ring sekali saat proses mulai.
- `VelumLogRingTest` (5) dan satu tes render diagnostik; `PRIVACY.md` diperbarui.
- **Bukti:** 199 unit test PASS, termasuk kapasitas 200/201, urutan, level, dan
  sink tidak berubah.

### U.5 Gate akhir

| Gate | Hasil |
|---|---|
| `testDebugUnitTest` | **PASS** — 199 test, 0 failure/error/skip |
| `assembleDebug` | **PASS** |
| `assemblePreview` (R8) | **PASS** |
| `lintDebug` | **PASS** — 0 error, 37 warning |
| `assembleDebugAndroidTest` | **PASS** |
| `atd31DebugAndroidTest` | **PASS** — 5 tes, 0 failure (run `46697213236`) |
| `sha256sum --check` | **PASS** |
| `verify_notification_contract.sh` | **PASS** |
| `verify_pin_expiry.sh` | **PASS** (warning 120 hari) |
| `verify_pin_chain.sh` | **PASS** (YE1) |
| `verify_release_identity.sh --tag v0.1.0` | **PASS** |
| `verify_release_identity.sh --require-main-head` | **PASS** |
| Docs gate | **PASS** — 92 berkas, 0 pelanggaran |
| `git diff --check` | **PASS** |

### U.6 Batas yang belum tertutup

- Instrumentasi emulator sudah **PASS** untuk lifecycle/tile/boot yang diuji;
  tes perangkat fisik (FGS, Doze, Always-on, Lockdown, network handover, OEM)
  tetap **NOT VERIFIED**.
- `POT-NET-001` (batas handshake 3 detik) tidak berubah.
- Gate pin akan mulai merah sekitar 2026-12-31 (sisa ≤90 hari); itu perilaku
  yang diminta, bukan regresi.
- Repo sudah dipindahkan ke `rollinkxx/velum`; `build` dan `instrumented` di
  `main` berjalan, bukan lagi diblokir billing org lama.

### U.7 Berkas utama yang berubah

- **Fase 1:** `gradle/libs.versions.toml`, `app/build.gradle.kts`,
  `app/src/androidTest/java/com/rollinkxx/velum/{TestSupport,MainActivityLifecycleTest,BootReceiverTest,TileServiceTest}.kt`,
  `.github/workflows/instrumented.yml`.
- **Fase 2:** `tools/verify_pin_expiry.sh`, `.github/workflows/pin-rotation.yml`,
  `.github/workflows/build.yml`, `SECURITY.md`,
  `app/src/main/res/xml/network_security_config.xml`.
- **Fase 3:** `version.properties`, `tools/verify_release_identity.sh`,
  `.github/workflows/build.yml`, `app/build.gradle.kts`,
  `docs/rilis-github.md`, `.github/scripts/periksa-dokumen.py`.
- **Fase 4:** `VelumLog.kt`, `VelumDiagnostics.kt`, `MainActivity.kt`,
  `VelumTunnel.kt`, `VelumLogRingTest.kt`, `VelumDiagnosticsTest.kt`,
  `PRIVACY.md`.
- **Dokumentasi bukti:** `docs/audits/findings.md`, laporan ini.

---

## Lampiran — Perintah verifikasi yang dijalankan / dapat diulang

```bash
sha256sum --check third_party/wireguard-tunnel/SHA256SUMS
tools/verify_notification_contract.sh
tools/verify_pin_expiry.sh
tools/verify_pin_chain.sh
tools/verify_release_identity.sh --tag v0.1.0
tools/verify_release_identity.sh --require-main-head
./gradlew --no-daemon --stacktrace testDebugUnitTest
./gradlew --no-daemon --stacktrace assembleDebug
./gradlew --no-daemon --stacktrace assemblePreview
./gradlew --no-daemon --stacktrace assembleDebugAndroidTest
./gradlew --no-daemon --stacktrace lintDebug
./gradlew --no-daemon --stacktrace atd31DebugAndroidTest   # butuh /dev/kvm
python3 .github/scripts/periksa-dokumen.py
```

Untuk pengujian perangkat, gunakan `docs/uji-perangkat.md` dan catat hasil aktual ke `docs/verifikasi-perangkat.md`. Jangan menandai `LULUS` tanpa salinan diagnostik dan pengamatan aktual.
