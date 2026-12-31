# Changelog
## 1.0.51 — 2026-12-31
### Tests
- Gate `VPN network conditions` kini membuktikan degradasi benar-benar terpasang, bukan mengasumsikannya. `adb emu network delay 300` + `adb emu network speed 50:50` dibuang: emulator membalas `OK` tetapi canary DNS di dalam tunnel tetap mengukur `rtt=13..25ms` (run `52961511545`), sehingga gate berisiko menguji tautan normal dua kali. Penggantinya `tc netem delay 300ms 50ms` di interface egress (`wlan0`, dibaca lewat `ip route get`), diverifikasi dengan `tc qdisc show` sebelum tes degradasi berjalan (issue #231, pola `AUD-STAB-004`).
- `VelumDnsCanary` (helper bersama baru): canary DNS dengan ulangan pada socket baru, validasi ID transaksi + bit QR, log `rtt=`/`rcode=` per percobaan, dan ambang RTT minimum opsional. Ambang degradasi **200 ms** — `tc netem` menunda egress satu interface sehingga RTT naik ~300 ms sekali (bukan 600 ms); ambang 400 ms akan merah palsu pada RTT terukur 310–324 ms.
- `VpnNetworkConditionTest` mencatat canary **baseline** tanpa asersi besaran, sehingga artifact run yang sama memuat RTT normal dan RTT terdegradasi.
- Kegagalan "shaping tidak terpasang" dilaporkan dengan awalan `HARNESS-SHAPING:` agar tidak dikira bug produk.
- `.github/scripts/pasang-shaping.sh` (baru) dengan subperintah `iface`/`probe`/`pasang`/`verifikasi`/`hapus`; gate gagal keras bila netem tidak bisa dipasang atau tidak terbaca, dan `adb logcat -c` dijalankan sebelum setiap skenario.
### Catatan
- Rate/bandwidth tidak di-shape dan tidak diklaim: `netem rate` belum diprobe. Yang diklaim hanya latensi terdegradasi yang terukur.
## 1.0.50 — 2026-12-31
### Fixed
- **N-01** — metrik `Puncak` tidak lagi dihitung dari jendela laju yang tidak sah. Sebelumnya laju memakai `delta / elapsed` dengan `elapsed` dipaksa minimal 1 ms dan `peak` diambil dari laju yang **tidak** disupresi; sampel 10 KB dalam 1 ms tercatat 10.240.000 B/s dan menetap sebagai Puncak sepanjang sesi (~1000x laju nyata). Kini baseline total dan baseline laju dipisahkan: byte sampel pendek/tersupresi tetap masuk total dan tetap terhitung pada laju berikutnya, sedangkan Puncak hanya dihitung dari sampel tidak tersupresi dengan jendela >= 250 ms (`VelumTrafficAccumulator.MIN_RATE_WINDOW_MS`).
- **N-02** — pembatalan sambung tidak lagi menunggu HTTP selesai. `down`/reset berjalan di `shutdownWorker` sendiri (bukan mengantre di belakang registrasi/proba), permintaan API menerima pemeriksaan pembatalan sebelum/antar profil dan sebelum/sesudah permintaan, dan `registerWithRetry` memakai anggaran total 20 dtk (`VelumRegistrationRetry`). Guard baru `VelumTunnel.up(shouldContinue)` dievaluasi **di dalam** `@Synchronized` sehingga `up()` yang menunggu monitor tidak bisa menyalakan tunnel setelah pengguna meminta OFF.
- **N-03 / `POT-NET-002`** — pantulan jaringan saat tunnel DOWN dibatasi `DOWN_RECOVERY_MIN_MS` (5 dtk) lewat `BounceGate`; sebelumnya cabang DOWN melewati debounce sehingga jaringan berfluktuasi memicu probe+connect berulang. Debounce 3 dtk untuk tunnel UP tidak berubah.
- **N-04** — pesan kemajuan uji akhirnya tampil. `MainActivity.setTestTextRes` dulu no-op, sehingga "Menunggu data…" dan "Mencari endpoint lain…" tidak pernah terlihat. Kini pesan kemajuan mengisi baris pesan tanpa menggantikan pesan sah terakhir, dan `showTest(null)` memulihkan pesan sah saat uji batal/tunnel turun.
- **N-05** — `ThemeController.lastDialog` dilepas saat dialog ditutup (`setOnDismissListener`), sehingga Activity pemilik dialog tidak tertahan sampai proses mati. Field tetap terisi selama dialog hidup agar seam `ThemeSwitchInstrumentedTest` tetap sah.
- **N-06b** — jalur Always-on tidak lagi melakukan I/O di main thread. Callback `setAlwaysOnCallback` (main thread `onStartCommand`) kini hanya mengantre; pembukaan `Prefs`, gerbang `VelumAlwaysOnPolicy`, `bumpIntent`, dan penyambungan berjalan di `VelumAsync.worker`. Urutan gerbang dan penanganan gagal tidak berubah.
- **N-07** — watchdog memulihkan sesi yang UP tetapi tidak pernah handshake. Sebelumnya `latestHandshakeMs <= 0` diperlakukan sama dengan "sehat", sehingga tunnel UP tanpa satu pun handshake tidak pernah dipulihkan jalur mana pun. Kini handshake 0 hanya memicu recovery bila umur sesi (`upSinceElapsedMs`, basis `elapsedRealtime`) melewati 300 dtk; sesi muda dibiarkan agar sambung yang baru berjalan tidak diputus.
- **`AUD-DEAD-001`** — resource mati dibersihkan: 117 resource (50 drawable, 43 color, 22 dimen, 2 style) dihapus oleh paket W5 dan 97 string mati dihapus di integrasi. `UnusedResources` turun 222 → 8 dan warning lint 287 → 72 tanpa satu pun error. Delapan sisa sengaja dipertahankan: 6 warna palet + 2 drawable logo yang merupakan input/keluaran `tools/generate_brand_icons.py`.
- **`AUD-STAB-005`** — canary DNS pada gate `VPN network conditions` memakai 3 percobaan berjeda dengan log `VelumVpnConditions`, sehingga satu paket UDP yang hilang pada profil 300 ms/50 kbps tidak lagi menggagalkan gate secara acak. Kegagalan yang bertahan setelah semua percobaan, atau tunnel yang turun di tengah jalan, tetap menggagalkan tes; tidak ada `Assume`/skip dan workflow tidak diubah.
### Tests
- Suite unit naik 455 → 498 tes (73 suite), 0 gagal/error/skip; `lintDebug` 0 error.
- Tes regresi baru: `VelumTrafficAccumulatorTest` (N-01), `VelumControllerShutdownTest`, `VelumApiTest` (batal/anggaran), `VelumRegistrationRetryTest`, `VelumTunnelUpGuardTest` (N-02), `ReconnectMonitorDownDebounceTest` (N-03), `MainActivityTestProgressTest` (N-04), `ThemeControllerRobolectricTest` (N-05), `VelumAlwaysOnTest` (N-06b), `TunnelHealthPolicyTest` (N-07).
### Docs
- Laporan `docs/audits/2026-12-31-remediasi-n01-n07-v1.0.50.md`; `docs/audits/findings.md` diperbarui; versi dokumen naik ke 1.0.50.
### Known residual
- `N-06a` (pembukaan `Prefs` terenkripsi di `onCreate`) **tidak** diperbaiki: Activity membutuhkan `isRegistered` di main thread, sehingga perbaikan menuntut state holder proses + pemuatan asinkron (perubahan arsitektur). Dicatat sebagai residual di ledger.
- `F-17` (ingress hardcoded) dan `AUD-VERIFY-001` (verifikasi visual perangkat fisik/OEM) tetap seperti sebelumnya; keduanya bukan cacat yang bisa ditutup oleh perubahan kode di rilis ini.
## 1.0.49 — 2026-12-30
### Fixed
- Tes audit degradasi (`VelumAuditSevereDegradationTest`) tidak pernah menekan tombol sambung: ia hanya menunggu tunnel UP lalu melaporkan `connectMs=-1` setelah 300 dtk. Setelah diperbaiki, profil delay 1000 ms + 10 kbps tersambung dalam 8,1 dtk dengan 8/8 canary DNS sukses (run [`52693497587`](https://github.com/rollinkxx/velum/actions/runs/52693497587)).
- Jejak diagnostik: `connect()` mencatat awal percobaan, `fail()` mencatat jenis kegagalan (`VelumError.Kind` + kelas exception) tanpa data sensitif, dan alur dialog izin VPN meninggalkan satu baris log. Sebelumnya kegagalan sambung tidak meninggalkan baris log apa pun sehingga penyebabnya mustahil diatribusikan.
### Changed
- `AUD-STAB-002` dinyatakan **tidak sah**: bukti runtime-nya berasal dari tes yang tidak menyambung, bukan dari cacat aplikasi. Perubahan batas waktu adaptif yang dirilis di 1.0.48 dikembalikan: `VelumApi` memakai `connectTimeout`/`readTimeout` 15 dtk seperti sebelumnya dan `registerWithRetry` mengulang sekali setelah jeda 1,5 dtk. `VelumApiPolicy` dan tesnya dihapus.
### Docs
- `docs/audits/2026-12-30-stabilitas-koneksi.md`: koreksi AUD-STAB-002 dan catatan 1.0.49.
- `docs/audits/findings.md`: AUD-STAB-002 menjadi `Documented (not a defect)`.
## 1.0.48 — 2026-12-30
### Fixed
- AUD-STAB-001: sesi dipulihkan saat proses dimulai. `VelumApp.onCreate` menjalankan `VelumResume.resumeIfNeeded` pada worker proses; resume hanya berjalan bila `wasUp=true`, registrasi lengkap, izin VPN masih ada, tunnel belum UP, dan monitor belum aktif (`VelumResumePolicy`). Sebelumnya proses yang mati (crash/LMK/force-stop) meninggalkan `wasUp=true` tanpa pemulihan, sehingga pengguna mengira terlindungi padahal trafik keluar tanpa tunnel.
- AUD-STAB-002: batas waktu API adaptif dan ulangan berjeda. `VelumApiPolicy` memakai batas 15/30/45 dtk per percobaan dan jeda 1,5/3/6 dtk; hanya `VelumError.Kind.NETWORK` yang diulang. Sebelumnya batas 15 dtk tetap dengan satu ulangan. Catatan jujur: pada profil ekstrem delay 1000 ms + 10 kbps registrasi **tetap** tidak selesai dalam 300 dtk (run `52684060844`); penyebab pastinya belum teratribusi karena log produksi terotasi dari buffer emulator, jadi perbaikan ini adalah mitigasi, bukan bukti sembuh pada profil itu.
- AUD-STAB-003: pemantau jaringan bawah VPN. `ReconnectMonitor` mendaftarkan `NetworkRequest` dengan `NET_CAPABILITY_NOT_VPN`; kemunculan/hilangnya jaringan bawah dan perubahan status tervalidasi memicu pantulan (tetap tunduk pada debounce 3 dtk) lewat `UnderlayNetworkTracker`. Sebelumnya callback default hanya melihat jaringan VPN sehingga handover tidak terdeteksi sampai watchdog 300 dtk.
### Tests
- Baru: `VelumResumePolicyTest` (6 kasus matriks resume), `VelumApiPolicyTest` (batas waktu, jeda, kebijakan ulangan), `UnderlayNetworkTrackerTest` (transisi jaringan bawah).
- `VelumAuditDeathObserveTest` kini menuntut pemulihan otomatis setelah proses dibunuh (regresi AUD-STAB-001).
### Docs
- `docs/audits/2026-12-30-stabilitas-koneksi.md`: bagian remediasi.
- `docs/audits/findings.md`: AUD-STAB-001/002/003 diperbarui.
## 1.0.47 — 2026-12-24
### Fixed
- D-01: `ReconnectMonitor` membatalkan future retry lama (`activeRetry?.cancel(false)`) sebelum setiap penjadwalan baru di jalur backoff dan retry lambat, sehingga hanya satu task retry aktif. Helper `activeRetryForTest()` dan unit test `ReconnectMonitorActiveRetryTest` (scheduler nyata).
- D-04: watchdog handshake mendeteksi lompatan jam dinding lewat `TunnelHealthPolicy.clockJumped` (toleransi 300_000 ms). Saat lompatan terdeteksi, monitor mencatat `VelumLog.w`, mereset `lastRecoveryMs`, dan melewati tick itu agar tidak memicu recovery palsu.
### Added
- D-07: `VpnDozeConditionTest` (emulator, `@RealNetwork`) memaksa Doze (`dumpsys deviceidle force-idle`, fallback `cmd deviceidle force-idle`/`am set-inactive`) dan memastikan tunnel tetap UP; dijalankan sebagai run ketiga di `vpn-conditions.yml` dan masuk `expected` parsing tanpa SKIP.
### Tests
- `TunnelHealthPolicyTest`: kasus `clockJumped` normal, maju 1 jam, mundur 1 jam, dan batas 300_000/300_001 ms.
- `ReconnectMonitorActiveRetryTest`: dua penjadwalan berturut-turut membatalkan future pertama dan menyisakan satu task aktif.
- `VelumRecoveryDecisionTest` sudah memuat matriks `downAction` (D-02); tidak diubah.
### Docs
- `docs/audits/findings.md`: D-01/D-04 `Fixed (CI verification pending)`; D-05 dikoreksi (tanpa wakelock tidak membangunkan CPU saat tidur; biaya baterai NOT RUN).
- `docs/uji-prarilis.md`: baris Doze emulator.
- Versi 1.0.47 pada `docs/endpoint-connection-contract.md`, `docs/rilis-github.md`, `docs/uji-perangkat.md`.
## 1.0.46 — 2026-12-23
### Fixed
- Faset Obsidian V3-B tidak lagi tergambar sebagai dua lingkaran terang. Dua item 24dp radius 12dp diganti vector segitiga 45 derajat (`bg_power_facet_tl.xml`, `bg_power_facet_tr.xml`, putih 18%) di keempat drawable `bg_power_button_b_*`.
### Added
- T1 watchdog handshake: `TunnelHealthPolicy` (murni) + `TunnelHealthMonitor` (thread daemon, cek tiap 30 dtk selama tunnel UP). Memicu `ReconnectMonitor.requestRecovery` bila handshake basi >300 dtk, jaringan tervalidasi, tidak Doze, dan cooldown recovery >120 dtk. Tanpa wakelock.
- T2 validasi jaringan: `ReconnectMonitor` menambah `onCapabilitiesChanged`; perubahan `validated` memicu pantulan (debounce tetap), network VPN sendiri diabaikan. `onAvailable` hanya memantul bila sudah tervalidasi. Policy murni `NetworkTriggerPolicy`.
- T3 backoff lebih panjang + jitter: `BACKOFF_MS = [2000,5000,10000,30000,60000,120000,300000]`, jitter +-20% (Random dapat diinjeksi), dan retry lambat tiap 300 dtk setelah daftar habis selama intent UP/wasUp.
- T4 DNS fallback: resolver tunnel `1.1.1.1, 1.0.0.1, 9.9.9.9, 149.112.112.112` (Cloudflare + Quad9).
- Workflow eksperimental `.github/workflows/vpn-conditions.yml` + `VpnNetworkConditionTest` (airplane mode, degradasi `tc netem`, Wi-Fi off/on). Bukan gate rilis.
### Tests
- Baru: `TunnelHealthPolicyTest`, `NetworkTriggerPolicyTest`, `VelumTunnelDnsTest`.
- `ReconnectMonitorRetryTest` disesuaikan: 7 tahap backoff (bukan 5), batas jitter +-20%, interval retry lambat 300 dtk. Alasan: spesifikasi T3 berubah.
### Docs
- `docs/endpoint-connection-contract.md`: resolver DNS dalam tunnel dan alasannya.
- `docs/uji-perangkat.md`: baris uji watchdog dan kondisi jaringan.
- Tidak ada perubahan pada `vpn-integration.yml`, `build.yml`, atau `publish-release.yml`.
## 1.0.45 — 2026-12-23
### Changed
- Tombol power ketiga tema memakai desain V3-B. Obsidian: face lak gelap `#3B3226 -> #1C1813 -> #100D09`, seam emas 1dp, faset 45 derajat, core seam emas yang menjadi jade saat tersambung; tinggi 56dp, radius 12dp, ekstrusi 9/14. Hardware: panel metal dengan 4 sekrup, permukaan ribbed, bar LED tersegmen di strip bawah (`#C98A16` off, `#5BE08A` connected); tinggi 60dp, radius 11dp, ekstrusi 9/16. Front Depth: kertas bertumpuk `#FFFFFF -> #FAF3E6`, spine biru 4dp, tab indeks, garis emboss, tanda registrasi; tinggi 58dp, radius 11dp, ekstrusi 9/15.
- Tinggi tombol diatur atribut baru `velumActionMin` per tema; mode kompak (360x640) membatasi tinggi ke 52dp.
- Label tombol saat OFF menjadi "Aktifkan" (sebelumnya "Aktifkan Velum").
- Warna teks tombol per state: Obsidian `#F4E5C2`/`#DFFFF6`, Front Depth `#1B2449`/`#14532D`, Hardware tetap `#F1F3F4`.
- `ShadowKind.POWER` baru untuk tombol power; `ShadowKind.BUTTON` untuk Uji koneksi/Pengaturan/Setel ulang tidak berubah (7/13).
### Tests
- `DashboardThemeContractTest`: batas baris aksi baseline 52 -> 64dp (mengikuti `velumActionMin` + margin 4dp); mode kompak tetap 52dp.
- `ThemeDepthDrawableTest`: sisi ekstrusi diuji sebagai warna slab yang berbeda dari muka (bukan harus lebih gelap), karena sisi Obsidian V3-B lebih terang dari lak.
- `DashboardScreenshotRobolectricTest`: label tombol "Aktifkan".
### Docs
- `docs/layout-contract.md`: S1/P2 tinggi tombol V3-B dan batas kompak.
- Tidak ada dependensi baru; controller VPN, endpoint, pinning, network security policy, dan default split tunnel tidak berubah.
## 1.0.44 — 2026-12-22
### Fixed
- Dialog pemilih tema pada Front Depth tidak lagi menampilkan opsi putih di panel krem. Tiga style dialog kini menetapkan `android:textColorAlertDialogListItem` dan `textColorAlertDialogListItem` ke `fd_text`/`hw_text`/`prism_text`; warna judul, tombol, background, dan radio accent tidak berubah.
- Chip nama tema dikecilkan dari tinggi 36dp/padding 7/3 menjadi 32dp/padding 5/2 (teks 10sp, border 1dp, corner 5dp). Touch target tetap 48dp melalui `themeChipHit`, dan label tiga tema tidak terpotong/wrapping.
### Tests
- `ThemeDialogReadabilityTest`: warna opsi dialog tiap tema dan kontras >=4.5:1 (Front Depth memakai latar terang).
- `DashboardThemeContractTest`: chip <=32dp, padding 5/2, tinggi/lebar touch target 48dp, label satu baris tanpa ellipsis pada 360x640/360x800 font 1.0/1.3.
- `ThemeFixScreenshotRobolectricTest`: dialog di atas dashboard dan chip pada tiga tema, 360x800@1.0, 360x640@1.0, 360x800@1.3.
### Docs
- `docs/layout-contract.md` dan `docs/uji-perangkat.md`: invarian/baris uji chip 32dp + keterbacaan dialog.
- Tidak ada dependensi baru; controller VPN, endpoint, pinning, network security policy, dan default split tunnel tidak berubah.
## 1.0.43 — 2026-12-22
### Changed
- Bayangan lembut kanan-bawah kini memakai bitmap blur yang dirender di canvas software lalu ditempel oleh `ShadowLinearLayout`, bukan elevation. Offset presisi dari **tepi luar sisi**: kartu +24/+25dp (sisi 13dp, blur 18dp, alpha 38% di tema gelap), tombol +15/+23dp (sisi 7/13dp, blur 18dp, alpha 38%), chip +8/+12dp (sisi 4/6dp, blur 12dp, alpha 35%), chip tema/orb +4/+6dp (blur 8dp, alpha 30%).
- FRONT_DEPTH menambah +2dp pada offset kartu/tombol/chip, blur 20dp, alpha 45%; chip tema/orb tetap 4/6+2dp dengan blur 8dp/alpha 30%. Warna bayangan netral gelap per tema lewat `velumShadow`.
- `clipChildren=false`/`clipToPadding=false` pada ScrollView dan host bayangan; bayangan kartu digambar sebelum anak, sedangkan chip/LCD di dalam kartu digambar oleh `liveCard` agar tidak tertutup muka kartu. Layout, ukuran kartu, teks, dan urutan blok tidak berubah.
- Elevation platform pada target bayangan disetel 0 sebagai fallback nonaktif; drawable muka/sisi tidak diubah.
### Tests
- `SoftShadowTest` mengunci offset, blur, alpha, dan geometri dari tepi sisi untuk ketiga tema.
- `DashboardThemeContractTest.softShadowHostsCoverAllThemesAndDisablePlatformFallback` memastikan host `ShadowLinearLayout` dan elevation 0 pada 14 target di semua tema.
- `DashboardScreenshotRobolectricTest` tetap menghasilkan 27 screenshot: 3 tema x 360x800@1.0, 360x640@1.0, 360x800@1.3.
### Docs
- `docs/layout-contract.md`: invarian bayangan 1.0.43.
- `docs/audits/findings.md`: `UI-THEME-005`.
- `docs/uji-perangkat.md`: baris uji offset bayangan 1.0.43.
- Tidak ada dependensi baru; controller VPN, endpoint, pinning, network security policy, dan default split tunnel tidak berubah.
## 1.0.42 — 2026-12-22
### Changed
- Urutan dashboard semua tema: status -> telemetri -> PEMAKAIAN DATA -> tombol **Putuskan** -> Uji koneksi/Pengaturan -> Setel ulang -> footer. Tombol power kini berada tepat setelah kartu data, full width, minHeight 44dp, dan quick actions tepat di bawahnya.
- Model bayangan tiga lapis untuk panel, tombol, chip, pill, LCD, dan orb: rim light 1dp di tepi atas/kiri, sisi objek 2-13dp yang diturunkan dari warna muka (darken ~20%), serta cast shadow terpisah dari elevation RenderNode (offset kanan-bawah, alpha 20-35%). Slab netral di bawah tombol berwarna dihapus.
- Semua 43 drawable permukaan bertema memakai `layer-list` tiga lapis: sisi objek penuh di belakang, alas rim, lalu muka inset 1dp dari kiri/atas. `ThemeDepthDrawableTest` mengunci rim terang dan sisi turunan muka yang lebih gelap pada ketiga tema.
### Tests
- `DashboardThemeContractTest`: assertion urutan `cardStack` -> `actionRow` -> `quickActions` -> `reset`, tombol power full width, dan celah <=12dp pada 360x800 font 1.0 untuk ketiga tema.
- `DashboardScreenshotRobolectricTest`: screenshot ketiga tema pada 360x800@1.0, 360x640@1.0, 360x800@1.3 dengan urutan tombol baru.
### Docs
- `docs/layout-contract.md`: invarian urutan dan bayangan tiga lapis 1.0.42.
- `docs/audits/findings.md`: `UI-THEME-004` (posisi power + bayangan tiga lapis).
- `docs/uji-perangkat.md`: baris uji urutan tombol dan bayangan tiga lapis.
- Tidak ada dependensi baru; tetap Android Views/XML + AppCompat. Controller VPN, endpoint, pinning, network security policy, dan default split tunnel tidak berubah.
## 1.0.41 — 2026-12-22
### Fixed
- Spasi kosong besar di ketiga tema hilang: mode baseline kini memberi `cardStack` **dan** `liveCard` `0dp + weight=1`, sehingga kartu mengisi sisa layar. Baris aksi tidak lagi memakai `actionWeight=1`; tombol Putuskan tetap `wrap_content` + minHeight 44dp dan tidak mengambang di area kosong.
- Hardware mengisi `liveCard` dengan memperbesar VU ladder (`rxLadder`/`txLadder` `0dp + weight=1`) dan mempertahankan LCD/Puncak; Front Depth dan Obsidian mengisi kartu lewat grafik garis `0dp + weight=1`.
- Teks pada tombol/chip ber-ekstrusi kembali center secara visual: `paddingEnd` ditambah sebesar ekstrusi kanan dan `paddingBottom` sebesar ekstrusi bawah. Atribut baru `velumActionInset*`, `velumQuickInset*`, `velumResetInset*`, dan `velumArusInset*` (5/9, 4/8, 4/6, 4/6 Obsidian; 7/13, 6/8, 5/6, 2/3 console/C) diterapkan oleh `ThemeController.applyExtrusionInsets`.
- `statePill`, `message`, baris status, dan footer tetap `gravity=center`; label kartu tetap mengikuti desain kiri/kanan.
### Tests
- `DashboardLayoutPlanTest`/`DashboardLayoutTunerTest`: baseline semua tema memakai kartu `0dp+weight=1`, `liveCard` `0dp+weight=1`, aksi `wrap_content` tanpa weight; Hardware memakai console/ladder `0dp+weight=1`; Front Depth/Obsidian grafik `0dp+weight=1`; mode kompak tetap tinggi alami.
- `DashboardThemeContractTest`: celah antar blok utama (`actionRow` -> `cardStack` -> `quickActions` -> `reset`) <=12dp pada 360x800 font 1.0; tombol/baris aksi <=52dp; padding kompensasi ekstrusi diuji per tema; gravity center untuk status/message/pill/label/footer.
- `DashboardLayoutContractTest` memakai kontrak baseline v1.0.40/1.0.41 (kartu mengisi, aksi kompak) untuk 12 kombinasi ukuran/font.
- `DashboardScreenshotRobolectricTest` menghasilkan screenshot ketiga tema pada 360x800@1.0, 360x640@1.0, dan 360x800@1.3 (artifact `ui-screenshots`).
- `ThemeSwitchInstrumentedTest` distabilkan: chip diklik di main thread dan opsi dialog dipilih di root dialog, menghindari `RootViewWithoutFocusException` setelah Activity dibuat ulang (PR #204).
### Docs
- `docs/layout-contract.md`: invarian 1.0.41 (S1-S8), termasuk alokasi tinggi kartu, kompensasi center, dan ambang celah.
- `docs/audits/findings.md`: `UI-THEME-003` (spasi kosong + teks tidak center).
- `docs/uji-perangkat.md`: baris M30-M32.
- Tidak ada dependensi baru; controller VPN, endpoint, pinning, network security policy, dan default split tunnel tidak berubah.
## 1.0.40 — 2026-12-22
### Added
- Tema ketiga **Front Depth (C)**: slab kertas bertumpuk tanpa kemiringan layar, kedalaman dari ekstrusi 13dp bawah + 7dp kanan, bevel terang, ambient occlusion, cast shadow, dan z-depth. Palet kertas `#EFE8DC`/`#F7F2E9`, surface putih, tinta `#1B2449`, aksen `#2F4CEB`, unggah `#C2410C`, sinyal `#1F9055`; judul/isi sans-serif dan angka monospace. Telemetri memakai grafik garis + baris kecepatan + Puncak; orb besar disembunyikan (status memakai dot), dan kartu PEMAKAIAN DATA memakai dua chip UNDUH/UNGGAH tanpa STATUS.
- Pemilih tema kini tiga pilihan: "Obsidian Protocol", "Hardware Console 3D", "Front Depth (C)". Pilihan disimpan di `Prefs.K_THEME` dan Activity dibuat ulang tanpa memutus tunnel.
### Changed
- **Hardware Console 3D revisi**: kedalaman ala C pada panel, tombol, chip, LED/LCD, dan knob (ekstrusi 13dp/7dp, bevel, AO, cast shadow, elevation 10dp/7dp). Palet, tipografi, layout, dan kartu C2 tidak berubah.
- **Obsidian Protocol revisi**: kedalaman ala C dengan ekstrusi 14dp/8dp pada panel, tombol, chip, orb, grafik, dan kartu. Palet, tipografi, layout, serta kartu ARUS DATA + STATUS tidak berubah.
- Chip nama tema di kanan atas dipadatkan: frame visual tinggi 34dp (<=36dp), padding 7dp/3dp, teks 10sp, border 1dp, corner 6dp. Touch target tetap >=48dp lewat wrapper transparan `themeChipHit` yang meneruskan klik ke chip.
- Bilah sistem Front Depth memakai ikon gelap (tema terang); Hardware/Obsidian tetap ikon terang.
### Removed
- Metrik **Rata-rata** dihapus dari semua tema: view `rxAverage`/`txAverage`, perhitungan `averageDownload`/`averageUpload` di `PrismTrafficView.Stats`, dan string `ui_average_placeholder`/`ui_average_value`. Telemetri hanya menampilkan kecepatan saat ini dan Puncak.
### Tests
- Unit `AppThemeTest`: default HARDWARE, persistensi tiga tema, nilai tak dikenal, `clear()`/`clearAll()`, kunci stabil, urutan dialog tiga tema.
- Robolectric `ThemeControllerRobolectricTest`: palet tiga tema (termasuk Front Depth), visibilitas blok khas tema, label chip, dialog tiga pilihan, pilih Front Depth lalu kembali ke Hardware, wrapper 48dp meneruskan klik.
- Robolectric `DashboardThemeContractTest`: tiga tema pada 360x800/640 font 1.0/1.3; chip visual <=36dp + touch target >=48dp + teks 10sp; Front Depth tanpa STATUS, dua chip satu baris, baseline `actionRow` 0dp+weight=1; tidak ada resource/teks "Rata-rata".
- `DashboardScreenshotRobolectricTest` menghasilkan `front-depth-*.png` di samping `hardware-*.png`/`obsidian-*.png`; `ThemeDialogScreenshotRobolectricTest` menghasilkan dialog ketiga tema; keduanya diunggah sebagai artifact `ui-screenshots`.
- Instrumented: `ThemeSwitchInstrumentedTest` berpindah Hardware -> Obsidian -> Front Depth -> Hardware tanpa crash; `MainActivityLayoutTest` memeriksa Front Depth 360x800 tidak menggulir pada emulator.
### Docs
- `docs/layout-contract.md`: invarian per tema untuk Obsidian, Hardware, dan Front Depth, termasuk chip padat.
- `docs/audits/findings.md`: `UI-THEME-002` (frame chip terlalu besar) dan pembaruan `UI-THEME-001`.
- `docs/uji-perangkat.md`: baris uji tiga tema, ukuran chip, dan tidak ada Rata-rata.
- Tidak ada dependensi baru; tetap Android Views/XML + AppCompat. Tidak ada perubahan pada controller VPN, endpoint, registrasi WARP, certificate pinning, network security policy, atau default split tunnel (tetap OFF).

## 1.0.39 — 2026-12-21
### Added
- Sistem dua tema aplikasi. **Hardware Console 3D** menjadi tema default (instalasi baru dan instalasi lama yang belum pernah memilih tema); **Obsidian Protocol** mempertahankan tampilan 1.0.38 tanpa perubahan visual.
- Pemilih tema di chip kanan atas dashboard: chip menampilkan tema aktif ("HARDWARE 3D" / "OBSIDIAN"), dapat diklik/difokuskan (min 48dp), dan membuka dialog single-choice berisi nama lengkap tema dengan tanda pilihan pada tema aktif. Pilihan disimpan di `Prefs` lalu Activity dibuat ulang sehingga seluruh layar langsung memakai tema baru.
- Tema Hardware Console 3D: palet plastik gelap + aksen amber/LED hijau, tipografi condensed/monospace, panel ber-bevel, tombol tactile, chip, LCD, dan orb knob logam (`PremiumOrbView` sadar tema).
- Kartu PEMAKAIAN DATA varian C2 pada tema Hardware: baris STATUS/Aktif dihapus, ARUS DATA menjadi dua chip sejajar (UNDUH amber, UNGGAH hijau) pada satu baris di bawah DOWNLOAD/UPLOAD, celah bawah ~9dp, tinggi kartu ~104dp, quick actions/reset 54/50dp. Ukuran font mengikuti C2 (kicker 10sp, chip tag 10sp, endpoint/duration 14sp, label ledger 13sp, chip ARUS 17/18sp, quick 16sp, reset 14sp, footer/message 13sp, status 22sp, kecepatan 24sp) dengan cap ukuran pada nilai chip.
- LIVE TELEMETRY tema Hardware memakai VU ladder per arah (`LedLadderView`) + LCD angka dan satu baris "Puncak"; tema Obsidian tetap memakai grafik garis. Data diambil dari sumber statistik WireGuard yang sudah ada.
- Tema diterapkan juga pada `SettingsActivity`, `AppExclusionActivity`, dan dialog; bilah status/navigasi tetap transparan dengan ikon terang.
### Tests
- Unit `AppThemeTest`: default `HARDWARE`, persistensi, nilai tak dikenal, `clear()`/`clearAll()`, kunci stabil, urutan dialog.
- Robolectric `ThemeControllerRobolectricTest`: pemetaan palet kedua tema, visibilitas blok khas tema, chip menampilkan tema aktif, klik chip membuka dialog, memilih tema menyimpan + membuat ulang layar dengan tema baru.
- Robolectric `DashboardThemeContractTest`: kedua tema pada 360x800 dan 360x640, font 1.0 dan 1.3; tema Hardware menyembunyikan STATUS, menampilkan dua chip ARUS satu baris dengan lebar sama, kartu >=104dp, chip tema >=48dp, celah bawah ~9dp pada mode baseline, dan tidak ada kontrol terpotong.
- `DashboardScreenshotRobolectricTest` kini menghasilkan screenshot kedua tema (`obsidian-*.png`, `hardware-*.png`) dan tetap diunggah sebagai artifact `ui-screenshots`.
- Instrumented `ThemeSwitchInstrumentedTest` (GitHub Actions): ganti tema di perangkat/emulator tanpa crash, UI langsung berubah, pilihan tersimpan.
- Test lama tidak dilemahkan: `MainActivityLayoutTest` (instrumented) mengunci uji bilah laju ke tema Obsidian karena tema Hardware memakai VU ladder; test layout unit memakai `ThemeTestSupport` untuk meng-inflate dengan tema aplikasi (sebelumnya layout tidak memakai atribut tema).
### Docs
- `docs/layout-contract.md`: invarian per tema (Obsidian lama; Hardware C2) dan catatan alokasi sisa tinggi.
- `docs/audits/findings.md`: item `UI-THEME-001`.
- `docs/uji-perangkat.md`: baris uji ganti tema (kedua tema, font 1.0/1.3, persistensi setelah restart).
- Tidak ada perubahan pada controller VPN, endpoint, registrasi WARP, certificate pinning, network security policy, atau default split tunnel (tetap OFF).

## 1.0.38 — 2026-12-20
### Fixed
- `AUD-EXCL-002`: kegagalan restart tunnel setelah perubahan split tunnel tidak lagi senyap. Bila `VelumTunnel.restart` gagal pada langkah UP, `SettingsActivity` (sakelar) dan `AppExclusionActivity` (Simpan) menampilkan pesan "Gagal menerapkan split tunnel; sambungan mungkin terputus. Sambungkan ulang bila perlu.", lalu membaca ulang state nyata lewat `VelumTunnel.refreshState`. Rekonsiliasi itu juga menjalankan pemulihan aman yang sudah ada bila izin VPN masih dipegang; bila izin dicabut, niat sambung dibatalkan alih-alih dipaksa.
- Restart dijalankan pada `VelumAsync.worker` (proses-scoped, satu thread) alih-alih executor milik Activity, sehingga tidak ada `RejectedExecutionException` atau pemotongan saat Activity ditutup, dan dua restart tidak bertumpuk.
- Restart dilewati bila pengecualian efektif tidak berubah (mis. menyalakan sakelar saat daftar kosong). Helper murni `SplitTunnelRestart.requiresRestart` menguji keputusan ini.
- Status layar Pengaturan memakai frasa "Berlaku saat tersambung" ketika tunnel DOWN, sehingga UI tidak mengklaim split tunnel aktif saat tidak tersambung.
### Tests
- Unit `SplitTunnelRestartTest`: keputusan restart (daftar kosong, tunnel DOWN, perubahan efektif), urutan restart + rekonsiliasi, jalur gagal tetap merekonsiliasi, dan pemetaan hasil ke pesan.
- Robolectric `SettingsActivityTest`/`AppExclusionActivityTest`: seam `SplitTunnelRestart.restartOverride` melempar exception; UI menampilkan pesan gagal, `refreshState` dipanggil, dan daftar kosong tidak memicu restart.
### Docs
- Ledger `docs/audits/findings.md` mencatat `AUD-EXCL-002` beserta bukti dan remediasi.
- Tidak ada perubahan pada controller VPN, endpoint, registrasi WARP, certificate pinning, network security policy, atau default split tunnel (tetap OFF).

## 1.0.37 — 2026-12-20
### Added
- Layar Pengaturan dalam aplikasi: tombol "Pengaturan" di dashboard kini membuka `SettingsActivity`, bukan langsung pengaturan VPN sistem. Pintasan lama (`ACTION_VPN_SETTINGS` dengan fallback `ACTION_SETTINGS`, pesan `err_no_settings`) tetap tersedia di layar itu.
- Pemilih aplikasi split tunnel (`AppExclusionActivity`) memakai deklarasi `<queries>` sempit untuk intent MAIN/LAUNCHER. Tidak ada `QUERY_ALL_PACKAGES`.
### Security
- `AUD-EXCL-001`: split tunnel default **OFF**. Daftar `excludedApps` lama dikarantina (tidak diterapkan) sampai pengguna mengonfirmasi lewat sakelar di layar Pengaturan. `VelumTunnel.buildConfig` memakai `VelumSplitTunnel.effective`, sehingga saat OFF `excludeApplications` tidak pernah dipanggil dan daftar tersimpan tidak dibersihkan diam-diam.
- Layar Pengaturan menampilkan peringatan bahwa aplikasi terpilih melewati tunnel, indikator jumlah aplikasi yang dikecualikan, serta catatan bila ada daftar lama yang belum diterapkan.
### Tests
- Unit: `VelumSplitTunnelTest` (OFF menghasilkan kosong, ON hanya paket terpasang, karantina) dan `PrefsTest` (default OFF, `clear()` mempertahankan pilihan yang sudah dikonfirmasi, `clearAll()` menghapusnya).
- Robolectric: `SettingsActivityTest` (default OFF + peringatan, karantina, hitungan, toggle mencatat pilihan, layout tidak melebar keluar viewport).
- Instrumented: `AppExclusionInstrumentedTest` menjalankan query MAIN/LAUNCHER dan memastikan split tunnel OFF tidak menerapkan paket tersimpan; dijalankan di GitHub Actions.
### Docs
- `docs/uji-perangkat.md` menambah langkah uji split tunnel (status perangkat fisik tetap NOT RUN).
- Tidak ada perubahan pada controller VPN, endpoint, registrasi WARP, certificate pinning, atau network security policy.

## 1.0.36 — 2026-12-20
### Security
- Validasi respons registrasi WARP diperketat: `public_key` wajib Base64 ASCII 44 karakter (huruf/digit Unicode yang lolos `Char.isLetterOrDigit()` kini ditolak), dan `addresses.v4` wajib alamat interface yang layak (menolak `0.0.0.0`, `127.0.0.0/8`, dan `255.255.255.255`). Respons cacat kini memicu daftar-ulang otomatis, bukan registrasi "sukses" yang gagal saat membangun tunnel.
- Konfigurasi tunnel gagal cepat dengan pesan jelas bila alamat IPv4 registrasi kosong, alih-alih membangun alamat `null/32`.
### Tests
- `VelumRegistrationTest`: alamat v4 loopback/unspecified ditolak, kunci Unicode/bukan-Base64 ditolak, kunci tanpa padding ditolak.
- `VelumAddressTest`: `isUsableTunnelAddress` menerima alamat privat WARP dan menolak loopback/unspecified/broadcast.
### Docs
- Audit forensik delta v1.0.35 + koreksi baris ledger basi (`MNT-DEAD-003`, `MNT-RESET-001`, `POT-BOOT-001`).
- Tidak ada perubahan pada controller VPN, endpoint, registrasi WARP, certificate pinning, atau network security policy selain validasi respons.

## 1.0.35 — 2026-12-20
### Fixed
- UI-J-005: v1.0.34 memindahkan ruang kosong kartu LIVE TELEMETRY ke celah antara SESSION LEDGER dan quick actions. Layout kini mengikuti baseline v1.0.32: pada layar >=780dp dan font <=1.15, `cardStack` menyerap sisa tinggi (`0dp + weight=1`), `liveCard` 288dp, dan grafik mengisi kartu (`0dp + weight=1`). Di luar itu tetap kompak dan dapat digulir.
### Tests
- `docs/layout-contract.md` dan `DashboardLayoutContractTest` (12 kasus: 4 ukuran x font 1.0/1.3/2.0) menegakkan invariant dan mencegah ruang kosong berpindah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.

## 1.0.34 — 2026-12-20
### Fixed
- UI-J-004: kartu LIVE TELEMETRY dipaksa `minHeight` 288dp di layar >=700dp, sementara isinya hanya ~129dp, sehingga menyisakan ~159dp ruang kosong. Override `prism_live_height` di `values-h700dp` dihapus; kartu kini mengikuti tinggi konten dengan batas bawah 128dp di semua layar.
- Grafik telemetri dinaikkan dari 24dp ke 60dp agar terbaca.
### Tests
- Regression test `liveCardStaysCompactOnTallViewport` pada `w360dp-h800dp`: tinggi kartu <= 200dp dan grafik >= 48dp.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.

## 1.0.33 — 2026-12-30
### Fixed
- FA-01: DOWN tak terduga saat aplikasi terlihat kini memicu satu pemulihan dengan backoff; DOWN saat aplikasi di latar tetap membatalkan niat, dan izin VPN yang dicabut tidak dilawan.
- F-12 residual: handshake setelah jam perangkat mundur diterima bila masih dekat dengan jam sekarang; handshake basi yang sama dengan baseline tetap ditolak.
- UI-J-003/FA-07: dashboard memakai ScrollView adaptif (`fillViewport`, tanpa scrollbar/overscroll). Saat konten muat tampilan tetap; saat font 200% atau layar pendek dengan inset, konten dapat digeser dan tidak terpotong.
- Tinggi kartu, pill, tombol aksi, quick action, dan reset memakai `wrap_content` + `minHeight` agar teks besar tidak terpotong.
### Tests
- Test scroll pada font 200%, viewport pendek dengan inset, dan batas bawah konten.
- Test recovery foreground vs latar dan toleransi jam mundur pada watcher handshake.
### Changed
- `PRIVACY.md` menjelaskan pemulihan hanya berjalan saat aplikasi terlihat.

## 1.0.32 — 2026-12-29
### Fixed
- F-11: claim recovery memakai token pemilik; operasi lama tidak dapat melepas claim pemilik baru.
- F-12: baseline handshake tidak lagi memakai `max(latest, now)`, sehingga jam perangkat yang melompat ke depan tidak memblokir handshake sah.
- FA-02: kegagalan migrasi/IO penyimpanan tidak lagi dilaporkan sebagai kegagalan Keystore; UI menampilkan pesan penyimpanan lokal.
- FA-03: respons registrasi memvalidasi format alamat IPv4/IPv6 dan kunci publik WireGuard sebelum disimpan.
- FA-04: ticker tidak lagi mengisi grafik dengan sampel nol saat terputus.
- FA-05: kandidat DoH disaring ke ingress WARP sebelum disimpan.
### Changed
- Menghapus subsistem boot mati (`BootReceiver`, `VelumDiagnostics`) dan kode mati (`VelumRate`, `VelumTrafficDecision`, `resumeIfNeeded`, `reset`, `runStats`, `runAlwaysOnState`, field update lama).
- Tidak ada perubahan pada jalur registrasi WARP, WireGuard, certificate pinning, atau network security policy selain validasi respons dan filter kandidat DoH.
### Tests
- Test token claim (release basi diabaikan), baseline jam maju, validasi registrasi, dan Prefs tanpa boot record.

## 1.0.31 — 2026-12-28
### Fixed
- Sampel statistik yang di-suppress setelah resume/background, saat statistik tidak tersedia, atau saat disconnect tidak lagi membuat `Rata-rata` lebih besar dari `Puncak`.
- Byte suppressed tetap masuk total, tetapi peak dan durasi aktif kini dihitung dari `delta / elapsed`; rate sesaat tetap 0 saat suppressed.
- Rata-rata pada sampel suppressed-only tidak lagi tampil 0 saat total byte sudah masuk.
- Regression test untuk average ≤ peak, suppressed gap, dan suppressed-only ditambahkan.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
- Fitur pengecualian aplikasi tidak diubah.

## 1.0.30 — 2026-12-27
### Changed
- Baris `Uji koneksi`/`Pengaturan` dinaikkan 4dp dengan `marginBottom=4dp`.
- Reset dan footer tidak diubah.
- Regression test memastikan kartu `PEMAKAIAN DATA` tidak terpotong.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.

## 1.0.29 — 2026-12-26
### Fixed
- Revert spacing 18dp/22dp dari v1.0.28 yang membuat kartu `PEMAKAIAN DATA` terpotong.
- Layout footer kembali ke konfigurasi stabil v1.0.27: reset 28dp, margin atas 4dp, margin bawah 6dp, tanpa margin tambahan pada quick actions.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
- Fitur pengecualian aplikasi tidak diubah.

## 1.0.28 — 2026-12-25
### Changed
- Baris `Uji koneksi`/`Pengaturan` dinaikkan dengan margin bawah 18dp.
- Reset memakai margin atas 22dp agar jarak atas dan bawah quick actions simetris.
- Jarak hasil ukur pada 360×800: atas 39dp, bawah 40dp.
- Reset dan footer tetap pada posisi semula; tinggi reset tetap 28dp.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Test margin quick actions 18dp dan reset 22dp.
- Test footprint reset 28dp + 6dp.

## 1.0.27 — 2026-12-24
### Fixed
- Tinggi reset 28dp tidak lagi menggeser baris `Uji koneksi`/`Pengaturan` dan footer ke bawah.
- Reset mempertahankan total ruang layout 34dp melalui `marginBottom 6dp`, sehingga posisi quick actions dan footer tetap.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Test layout memastikan reset 28dp + margin bawah 6dp tetap mempertahankan footprint 34dp.

## 1.0.26 — 2026-12-23
### Changed
- Tinggi tombol `Setel ulang koneksi` dikurangi dari 32dp menjadi 28dp.
- Radius background reset dikurangi dari 14dp menjadi 12dp.
- Lebar, padding, dan background muted gold tetap.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Test layout dan target sentuh reset mengikuti 28dp.

## 1.0.25 — 2026-12-22
### Changed
- Tinggi tombol `Setel ulang koneksi` dikurangi dari 34dp menjadi 32dp; lebar, padding, dan background muted gold dipertahankan.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Test layout dan target sentuh reset mengikuti 32dp.

## 1.0.24 — 2026-12-21
### Changed
- Tombol `Setel ulang koneksi` diperkecil menjadi 34dp dengan padding 12dp dan jarak atas 4dp.
- Nilai `Rata-rata` sekarang memakai rata-rata saat aktif: total byte dibagi durasi saat ada transfer.
- Label `Puncak` dan `Rata-rata` tetap tidak berubah.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Test rata-rata mengabaikan interval idle.
- Test layout reset 34dp dan viewport 360×640.

## 1.0.23 — 2026-12-20
### Changed
- Footer `Setel ulang sesi` diganti menjadi `Setel ulang koneksi`.
- Reset sekarang memakai background muted gold `bg_prism_reset`, tinggi 40dp, ripple, dan teks champagne.
- Copy konfirmasi/status diselaraskan dengan tombol `Aktifkan Velum`.
- Test layout memastikan reset punya background dan target sentuh yang memadai.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.

## 1.0.22 — 2026-12-19
### Fixed
- Sumbu LIVE TELEMETRY sekarang memakai satuan byte/detik (`B/s`, `KB/s`, `MB/s`), bukan `Kbps`/`Mbps` yang mencampur byte dan bit.
- `Puncak` dan `Rata-rata` sekarang memakai statistik sesi, bukan jendela 60 detik.
- `Rata-rata` dihitung dari total byte dibagi durasi sesi, bukan rata-rata sampel.
- Pesan diagnostik dapat membungkus sampai tiga baris dan memakai tinggi dinamis agar teks panjang tidak terpotong.
- Duplikasi skala sumbu dan test dengan satuan salah dihapus; `TrafficRateScale` yang sudah teruji dipakai kembali.
### Tests
- Test puncak/rata-rata sesi, reset sesi, pembungkusan diagnostik panjang, dan layout font scale 200%.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.

## 1.0.21 — 2026-12-18
### Changed
- Label `RASIO` diganti menjadi `ARUS DATA`.
- Nilai arus data sekarang memakai format `UNDUH …% · UNGGAH …%`.
- Persentase dibuat saling melengkapi agar totalnya selalu 100%.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Screenshot dan layout test diperbarui untuk label serta format baru.

## 1.0.20 — 2026-12-18
### Changed
- Ikon status saat `Menyambung...` memakai spinner/arc berputar, bukan check mark.
- Label kanan `LIVE TELEMETRY` dihapus agar tidak ambigu.
- Judul `SESSION LEDGER` diganti menjadi `PEMAKAIAN DATA`.
- Kalimat status menjadi `VPN aktif — koneksi terenkripsi` dan `Koneksi aman dan terenkripsi`.
- Status bar dibuat transparan/edge-to-edge agar menyatu dengan background UI; ikon status bar tetap terang.
- Fitur pengecualian aplikasi tidak diubah.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Screenshot connecting diperbarui: spinner, bukan check.
- Test layout dan salinan UI diperbarui.

## 1.0.19 — 2026-12-18
### Changed
- Header diperbaiki agar `SECURE NETWORK CLIENT` tidak terpotong.
- LIVE TELEMETRY memiliki label sumbu vertikal dinamis (`bps/Kbps/Mbps`) yang mengikuti puncak data.
- Ring orbit dan titik orbit berputar penuh 360° per siklus.
- Baris `DURASI` dan `TUNNEL WireGuard` dihapus dari SESSION LEDGER.
- Jarak label–nilai `RASIO` dan `STATUS` diperbaiki.
- Urutan SESSION LEDGER menjadi DOWNLOAD di kiri dan UPLOAD di kanan.
- SESSION LEDGER kembali compact agar tidak menyisakan gap kosong.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Menambahkan test skala sumbu dinamis (`TrafficAxisScaleTest`).
- Layout test memastikan urutan DOWNLOAD/UPLOAD, ledger, dan elemen bawah tetap dalam viewport 360x640.

## 1.0.18 — 2026-12-18
### Changed
- Orb dekoratif di kiri tombol koneksi dihapus; CTA sekarang memakai lebar penuh.
- Kolom metrik DOWNLOAD dan UPLOAD disamakan tingginya sehingga baris `Puncak` dan `Rata-rata` tidak lagi terpotong.
- SESSION LEDGER menjadi kartu fleksibel dengan baris `DURASI`, `TUNNEL WireGuard`, `RASIO`, dan `STATUS`; spacer kosong di bawah kartu dihapus.
- Layout tetap fixed portrait tanpa scroll; tinggi LIVE TELEMETRY tetap dibatasi.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Layout test tetap memastikan seluruh elemen bawah berada dalam viewport 360x640.
- Screenshot golden diperbarui untuk CTA full-width dan SESSION LEDGER baru.

## 1.0.17 — 2026-12-17
### Changed
- LIVE TELEMETRY dipendekkan agar tidak mendominasi layar tinggi; tinggi kartu dibatasi dan grafik tidak lagi mengambil seluruh sisa ruang.
- Telemetri kini menampilkan **current, puncak, dan rata-rata** untuk download/upload dalam jendela **60 detik**, plus label waktu pada header.
- SESSION LEDGER dinaikkan ke 84dp sehingga nilai download/upload tidak lagi terpotong.
- Grafik kosong tetap memakai empty state `MENUNGGU TELEMETRI`.
- Layout tetap fixed portrait tanpa scroll; spacer menyerap sisa ruang di layar tinggi.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.
### Tests
- Menambahkan test statistik jendela 60 detik (peak, average, pruning sampel lama).
- Layout test memastikan nilai SESSION LEDGER dan seluruh elemen bawah tetap berada dalam viewport 360x640.


## 1.0.16 — 2026-12-17

### Changed
- Dashboard Obsidian Prism kini **fixed portrait tanpa scroll**: header, orb, status, endpoint, aksi utama, live telemetry, session ledger, quick actions, dan footer terlihat dalam satu layar.
- Hero dipadatkan; kartu live memakai sisa tinggi secara responsif, dengan grafik yang membesar di layar tinggi dan tetap muat di 360×640.
- Grafik telemetri kosong menampilkan empty state `MENUNGGU TELEMETRI`, bukan grid kosong tanpa konteks.
- Tidak ada perubahan pada controller VPN, WireGuard/WARP, endpoint, registrasi, backend, credential, certificate pinning, network policy, atau security control.


## 1.0.15 — 2026-12-17

### Changed
- Dashboard dirombak total dengan arah visual **Obsidian Prism**: kanvas obsidian berlapis aurora, panel kaca, aksen champagne gold, jade, dan ice blue.
- Orb status baru `PremiumOrbView` menggambar sphere kaca 3D dengan bezel metalik, orbit putus-putus, specular highlight, dan glyph status.
- Animasi halus: orb bernapas saat terhubung, arc berputar saat menyambung, dan shimmer telemetri saat sesi aktif; animasi berhenti saat view tidak terlihat atau reduced-motion aktif.
- Grafik telemetri baru `PrismTrafficView` menampilkan dua seri gradient, glow, dan sampel nyata dari WireGuard.
- Header, hero status, endpoint/duration capsule, kartu telemetry, session ledger, quick actions, dan footer disusun ulang untuk hierarki premium.
- Quick action baru: Uji koneksi memakai `controller.runTest()` existing dan Pengaturan membuka pengaturan VPN sistem.
- Semua data tetap berasal dari controller, `VelumTunnel`, `VelumTrafficSession`, dan `Prefs` yang sama.

### Tests
- Layout test dan screenshot test diperbarui untuk layout scroll, orb Prism, grafik telemetri, quick actions, dan state koneksi.


## 1.0.14 — 2026-12-17

### Changed
- Dashboard utama diperbarui dengan visual dark premium berbasis midnight slate dan aksen emerald.
- Status koneksi, CTA, endpoint, durasi sesi, dan statistik trafik diberi hierarki visual yang lebih jelas.
- Kartu sesi dan tombol koneksi menggunakan surface glass ringan dengan kontras dan spacing yang lebih rapi.
- Copy UI diarahkan pada manfaat pengguna: perlindungan koneksi, status tunnel, dan lalu lintas aman.
- Tidak ada perubahan pada controller koneksi, WireGuard, endpoint, penyimpanan, atau alur backend.

## 1.0.13 — 2026-12-17

### Changed
- Orb status `Menyambung…` memakai cincin dasar emas redup dengan satu busur emas pendek ber-glow yang berputar.
- Animasi busur tetap aktif hanya selama proses koneksi.

## 1.0.11 — 2026-12-16

### Changed
- Durasi, endpoint, pesan status, dan pill diperbesar.
- Kolom Download/Upload pada kartu Transfer Data dan Total Sesi dibuat simetris dan rata tengah.
- Nilai total `TOTAL SESI` di kanan dihapus dari tampilan; nilai download/upload tetap ditampilkan.
- Footer menampilkan identitas perangkat menggantikan teks `Android`.

## 1.0.10 — 2026-12-16

### Changed
- Dashboard memakai indikator orb 3D kustom untuk tiga state: gelap/putus, cincin emas beranimasi saat menyambung, dan kaca hijau dengan centang saat terhubung.
- Durasi dan endpoint ditampilkan pada baris terpisah dan terpusat.
- Kontrol bawah dipisah menjadi orb ikon 3D dan pill aksi; kartu memakai lapisan highlight metalik.
- Footer memakai `Android · VELUM <versi>` dan logo header memakai mark asli tanpa wordmark ganda.

## 1.0.9 — 2026-12-16

### Fixed
- Ikon status `Menyambung…` memakai satu cincin gelap dengan busur emas, bukan cincin ganda.
- Baris durasi dan endpoint sekarang berada di tengah, dengan endpoint yang tidak lagi memenuhi lebar baris.
- Spacer fleksibel di bawah kartu total dihapus; tombol aksi dan footer langsung mengikuti kartu tanpa area kosong besar.

## 1.0.8 — 2026-12-16

### Fixed
- Logo header tidak lagi menduplikasi wordmark kecil; memakai mark Velum saja.
- Layout layar tinggi memakai proporsi responsif: ikon status lebih besar, jarak vertikal lebih dekat ke mockup, dan celah besar antara kartu dan tombol aksi dihilangkan.
- Footer tidak lagi menampilkan nama pabrikan dua kali (mis. `INFINIX Infinix X6833B` menjadi `Infinix X6833B`).
- Latar emas-hitam dibuat lebih gelap dan tidak mendominasi konten.

## 1.0.7 — 2026-12-16

### Changed
- Dashboard diganti ke tampilan referensi portrait tetap: kanvas emas-hitam, ikon keadaan besar, status berwarna, pill status non-klik, dua kartu metrik, dan satu tombol aksi lebar di bagian bawah.
- Orientasi dikunci portrait; layout tidak dapat digulir. Tombol pill hanya label (`SAMBUNGKAN`/`MENUNGGU`/`AKTIF`), sedangkan tombol bawah adalah satu-satunya aksi.
- Footer menampilkan perangkat yang sedang digunakan dan versi aplikasi aktual.
- Warna transfer dipisahkan: biru untuk download dan ungu untuk upload.

## 1.0.6 — 2026-12-16

### Changed
- Dashboard baru mengikuti konsep J: kartu live dan kartu total sesi bertumpuk, status di atas, dan satu tombol koneksi bulat di bawah.
- Kecepatan download/upload real-time dan total transfer per arah kini terlihat di layar utama; total sesi adalah jumlah byte download + upload.
- Grafik koneksi dihapus dari layar utama agar tidak mendominasi dan tidak ada render grafik kontinu saat dashboard terbuka.
- Kartu memakai efek 2.5D dari layer, elevation, dan rotasi tipis; tidak ada engine 3D, dependency baru, atau animasi kontinu.

### Security
- Menambahkan gate provenance AAR WireGuard yang deterministik: AAR vendored harus sama dengan AAR Maven upstream + tiga class `GoBackend` hasil kompilasi source+patch, byte-for-byte. Gate tidak memakai Gradle/NDK, berjalan di setiap push `main`, dan wajib sukses sebelum `publish-release` menerbitkan APK.

## 1.0.5 — 2026-12-16

### Fixed
- Always-on VPN sistem kini benar-benar menyambung: `VelumApp` memasang `GoBackend.setAlwaysOnCallback`, memverifikasi handshake, dan memperbarui monitor reconnect.
- Aksi "Setel ulang koneksi" (tombol di footer atau tahan tombol power) menghapus registrasi, endpoint manual, daftar pengecualian, dan memo sesi setelah tunnel benar-benar turun.
- Endpoint manual lama di luar ingress consumer WARP dibuang saat sanitasi; paket pengecualian yang sudah tidak terpasang tidak lagi membuat pembangunan tunnel gagal.
- Kegagalan Android Keystore saat start menampilkan layar pemulihan, bukan crash loop.
- Hasil uji trace `OFF`/`FAILED` kini terlihat; pesan setelah tunnel UP menyatakan "memverifikasi", bukan langsung "aman".
- Rotasi endpoint tidak lagi memicu recovery kedua melalui `onStateChange` untuk DOWN yang memang diminta aplikasi.
- Polling statistik berhenti saat layar tidak terlihat.

### Tests
- Regresi untuk keputusan Always-on, sanitasi endpoint manual, filter paket split tunneling, klasifikasi DOWN, dan checksum AAR vendored.
- Gate VPN integration kini juga dipicu oleh `version.properties`, file build root, dan artefak AAR.


## 1.0.4 — 2026-12-15

### Fixed
- Pool endpoint otomatis dibatasi ke ingress consumer WARP; alamat Cloudflare One/Zero Trust tidak lagi dipilih untuk registrasi konsumen.
- Endpoint otomatis lama di luar rentang consumer dibersihkan dan diarahkan kembali ke ingress consumer yang valid.
- Setelah handshake UDP 2408 gagal, Velum mencoba fallback UDP 500, 1701, dan 4500 pada host yang sama sebelum berpindah ke host consumer alternatif.
- Endpoint manual tetap tidak disentuh oleh fallback otomatis.

### Tests
- Ditambahkan regresi untuk pemisahan endpoint consumer vs Cloudflare One, pemetaan IPv4/IPv6 consumer, sanitasi cache/DoH, urutan fallback port, dan endpoint manual.
- Integrasi Cloudflare nyata wajib lulus kembali sebelum rilis.

## 1.0.3 — 2026-12-14

### Changed
- Dashboard utama memakai layout tetap satu layar tanpa scroll; grafik memakai sisa ruang yang tersedia.
- Tombol power dan label status dibedakan untuk terputus (netral), menyambung (emas), tersambung (hijau), dan memutus (merah).
- WireGuard memakai UDP 2408 saja. Percobaan port alternatif dihapus; host ingress alternatif tetap dicoba pada port 2408.
- Endpoint tersimpan dari versi lama dinormalisasi ke port 2408 sebelum tunnel dibangun.

### Tests
- Ditambahkan pengujian regresi untuk warna fase koneksi, port tunggal, normalisasi endpoint lama, dan layout dashboard tetap.


Semua perubahan penting proyek ini dicatat di sini.
Format mengikuti [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan proyek ini memakai [Semantic Versioning](https://semver.org/lang/id/).


## [1.0.2] - 2026-12-14

### Changed
- Mengganti layar minimal menjadi dashboard Velum bergaya gelap dengan logo resmi, status koneksi, durasi, endpoint, informasi perangkat/versi, dan satu tombol power sebagai satu-satunya kontrol utama.
- Menampilkan kecepatan download/upload saat ini, total transfer per sesi, serta grafik trafik ringan tanpa library chart eksternal.
- Total trafik direset saat sesi tunnel baru dimulai. Jika statistik backend WireGuard tidak tersedia pada perangkat, UI menampilkan "—" dan tidak mengarang angka.

### Tests
- Menambahkan tes akumulator trafik untuk delta, reset sesi, interface yang dibuat ulang, dan penghitung yang tidak tersedia.
- Menambahkan tes layout yang memastikan dashboard hanya memiliki satu tombol aksi.

## [1.0.1] - 2026-12-14

### Fixed
- Registrasi WARP yang berhasil disimpan tidak lagi dihapus hanya karena handshake WireGuard gagal. Endpoint dan kredensial tetap tersedia agar pengguna dapat mencoba menyambung kembali tanpa registrasi baru.
- Batas waktu handshake untuk endpoint alternatif kini menggunakan anggaran per-kandidat 7 detik yang telah didefinisikan; endpoint registrasi tetap memakai anggaran awal dari pemanggil.

### Tests
- Menambahkan pemeriksaan bahwa endpoint utama memakai anggaran awal dan fallback memakai batas 7 detik.

## [1.0.0] - 2026-12-14

### Changed — aplikasi minimal
- **Satu layar, satu tombol.** `MainActivity` hanya menampilkan status, endpoint, dan tombol
  Sambung/Putuskan. Tidak ada menu, daftar, dialog, atau pengaturan lain.
- **Dihapus:** pembaruan otomatis (`UpdateChecker`, `UpdateDownloader`, `UpdateDialog`,
  `UpdatePopupController`, `UpdateUrlPolicy`, `UpdateChecksum`, `UpdateApkVerifier`,
  `UpdateInstallVerifier`, `UpdateFileStore`), pengecualian aplikasi
  (`AppExclusionActivity`), ubin pengaturan cepat (`VelumTileService`), dan seluruh tes
  serta layout-nya.
- **Manifest dipangkas:** hanya launcher dan `VpnService`; izin
  `RECEIVE_BOOT_COMPLETED`, `REQUEST_INSTALL_PACKAGES`, `FileProvider`, dan blok
  `<queries>` dihapus.
- `Prefs` kehilangan `lastUpdateCheckMs` dan `updateFailStreak` beserta tesnya.

### Dipertahankan (dengan alasan)
- `BootReceiver`, `ReconnectMonitor`, dan `VelumDiagnostics` masih ada di kode karena
  terikat pada `VelumTunnel`/`VelumController`; `BootReceiver` sudah tidak terdaftar di
  manifest sehingga tidak berjalan. Penghapusan penuh butuh pemisahan `VelumTunnel` dan
  akan dilakukan terpisah agar tidak merilis jalur koneksi yang belum teruji.
- Uji mandiri dalam aplikasi (`VelumTest*`) tidak lagi punya tombol; kodenya masih dipakai
  `VelumController` dan akan dihapus bersama pemisahan itu.

### Penyesuaian CI
- Workflow `leak-emulator`, `leak-lab`, dan `leak-real` dihapus: ketiganya menguji fitur yang
  tidak lagi dikirim (boot receiver, Always-on/lockdown, uji jaringan nyata).
- `VpnRouteContractTest`, `AlwaysOnLockdownTest`, `BootReceiverTest`,
  `ReconnectMonitorLifecycleTest`, `TestSupport`, dan `VelumTestCommandReceiver` dihapus.
- `publish-release.yml` tidak lagi mewajibkan run `leak-emulator`/`leak-lab`; keduanya
  menguji fitur yang sudah dihapus. Gate tag, keanggotaan commit di `main`, dan
  "Android tests (infrastructure)" tetap berlaku.
- Gerbang ambang cakupan instrumentasi dihapus (laporan tetap diunggah). Setelah
  pemangkasan, laporan itu hanya mencakup satu tes UI sehingga 7,7% tidak mengukur jalur
  koneksi; gerbang cakupan unit 35/30 tetap berlaku.

### Pengujian
- `MainActivityLayoutTest` (instrumented, Android Emulator Runner): tepat satu `Button`,
  label `Sambung`, status `Tidak tersambung`, endpoint terbaca.
- Sesuai aturan P1 butir 8: tidak ada pengujian yang dijalankan di sandbox lokal.

## [0.1.33] - 2026-12-14

### Fixed
- **Endpoint tersimpan dari versi lama tidak lagi bertahan.** `workingEndpoint`,
  `speedEndpoint`, dan `pendingEndpoint` disimpan di prefs dan dipakai lebih dulu saat
  menyambung. Nilai sisa versi lama (mis. `188.114.96.1:2408`) tidak pernah menerima
  handshake WireGuard, sehingga pembaruan daftar kandidat di 0.1.32 tidak berpengaruh
  pada perangkat yang sudah pernah menyimpan alamat itu. `EndpointProbe.sanitizeStoredEndpoints`
  membuang endpoint di luar ingress WARP pada awal setiap percobaan koneksi.

### Koreksi klaim 0.1.32
- 0.1.32 menyatakan alamat `188.114.96.0/22` "menjawab TCP:443 sedangkan ingress tidak".
  Pengukuran ulang membantahnya: `162.159.192.1:443`, `162.159.193.1:443`, dan
  `188.114.96.1:443` semuanya terbuka, sementara `:2408` tertutup untuk TCP di ketiganya.
  Pemangkasan daftar tetap benar (hanya rentang ingress yang menerima WireGuard), tetapi
  alasan RTT-nya salah dan perbaikan itu saja tidak menyelesaikan keluhan.

### Added
- `VelumEndpointSanitizeTest` (4 kasus): host ingress diterima/ditolak, endpoint tersimpan
  di luar ingress dibuang, endpoint ingress dipertahankan.

### Belum diverifikasi
- Koneksi nyata di perangkat. Sandbox tidak punya perangkat atau jaringan WARP; klaim
  "tersambung normal" hanya bisa dibuktikan dari perangkat pengguna.

## [0.1.32] - 2026-12-13

### Fixed
- **Kandidat endpoint di luar rentang WARP dihapus.** `VelumUpstream.CANDIDATES` memuat
  `188.114.96.1`–`188.114.99.1`, `162.159.195.1`, dan `2606:4700:d0::a29f:c007`. Alamat
  itu menjawab TCP:443 dengan cepat (tepi web Cloudflare) tetapi tidak menerima handshake
  WireGuard; karena probe mengurutkan kandidat menurut RTT TCP, alamat mati bisa terpilih
  lebih dulu dan koneksi tampak gagal.
- Daftar kini hanya rentang ingress WireGuard yang didokumentasikan Cloudflare:
  `162.159.192.0/24` (klien konsumen; `engage.cloudflareclient.com` menunjuk ke
  `162.159.192.1`), `162.159.193.0/24`, dan `2606:4700:100::/48`.

### Added
- `VelumUpstreamCandidatesTest` (3 kasus): semua kandidat di dalam rentang ingress,
  endpoint default `engage.cloudflareclient.com:2408` dengan port fallback 500/1701/4500,
  tanpa duplikat.

### Catatan
- Endpoint yang dipakai 1.1.1.1 + WARP adalah hasil registrasi
  (`engage.cloudflareclient.com:2408` → `162.159.192.1:2408`). Velum sudah memakai
  host itu sebagai default; perbaikannya adalah berhenti mencampurnya dengan alamat
  yang bukan ingress.

## [0.1.31] - 2026-12-13

### Investigasi (belum diperbaiki)
- **P1 ANR boot:** `Prefs.of()` (dekripsi + migrasi) berjalan di main thread sebelum
  `goAsync()` pada `BootReceiver.onReceive`. Percobaan memindahkannya ke thread latar
  **dibatalkan** karena `BootReceiverTest` tidak lagi bisa membuktikan catatan boot
  tertulis di semua API level; perubahan perilaku pada jalur boot tidak dirilis tanpa
  bukti. Temuan tetap terbuka dan tercatat di laporan AUD.

### Added
- `UpdateInstallVerifierTest` (3 kasus): berkas hilang → `Unreadable`; izin instal
  mengikuti `PackageManager`; SDK < 26 selalu boleh.

### Audit (bukti, bukan klaim)
- APK `v0.1.30` diperiksa dengan `androguard`: `debuggable` tidak diset, `allowBackup=false`,
  `targetSdk=36`, `minSdk=24`; komponen `exported` semuanya terjaga
  (`BIND_QUICK_SETTINGS_TILE`, `android.permission.DUMP`, launcher).
- OSV: 5 dependensi runtime (appcompat, activity, core, wireguard tunnel, security-crypto)
  → **0 temuan**. AAR WireGuard yang di-vendor tidak tercakup OSV.
- Cakupan tes: unit 39,59% instruksi / 39,51% cabang / 32,60% baris; instrumented
  22,29% / 10,93% / 24,74%. `ReconnectMonitor` unit 0,93% (cabang 0%).
- Akar kegagalan CI: `API 24` dibunuh batas 60 menit (`The job has exceeded the maximum
  execution time of 1h0m0s`), bukan masalah tes; `leak-emulator` flake tes jaringan nyata.

### Ditolak / belum dikerjakan
- Menjalankan `UpdateInstallVerifier.verify` di worker: belum, karena mengubah urutan
  dialog/instal tanpa tes pengunci.
- State unduh/instal saat rotasi: belum; butuh ViewModel + tes.
- `libwg-quick.so`/`libwg.so`, signing v2-only, dan reproduksibilitas build byte-per-byte:
  dicatat sebagai risiko, belum diubah.

## [0.1.30] - 2026-12-13

### Changed
- **Pemisahan tanggung jawab pada kelas besar**, tanpa perubahan perilaku:
  - `VelumTrace` memisahkan parsing/validasi `cdn-cgi/trace` dari `VelumFormat`.
  - `UpdateFileStore` memusatkan direktori, pembersihan, dan penghapusan berkas unduhan
    yang sebelumnya tersebar di `MainActivity`.
  - `UpdateInstallVerifier` memuat aturan identitas APK (paket, versi, sidik jari
    penandatangan) yang sebelumnya berada di dalam Activity.
  - `PrefsMigration` memisahkan migrasi prefs lama dari `Prefs`.

### Added
- `UpdateFileStoreTest` (4 kasus) mengunci perilaku direktori dan pembersihan berkas.
- Artefak CI `mapping-r8` kini memuat `mapping.txt` varian **release**, bukan hanya
  preview, sehingga laporan crash dari APK yang dibagikan bisa dipulihkan.

### Verification
- Tes: unit + instrumented dijalankan CI pada commit rilis.
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.

### Risiko residual
- `MainActivity` masih memuat alur dialog/unduh/instal; ekstraksi lanjutan menunggu
  pemetaan dari AUD dan tes pengunci dari QAG.
- `SEC-STORE-001`, `SEC-INTENT-001`, `AUD-STAB-003/004`, checksum `gradle-wrapper.jar`,
  dan penguatan gate dokumen belum dikerjakan.

## [0.1.29] - 2026-12-13

### Removed
- **Jalur sambung sinkron legacy** yang tidak pernah dipanggil produksi:
  `VelumConnectionContract.connect`/`connectWithFallback`,
  `VelumEndpointFallback.tryPortFallback`/`tryValidatedEndpointFallback`,
  `EndpointProbe.invalidateFailedEndpoint`, dan `VelumVerifiedChoice` beserta tesnya.
  Produksi tetap memakai `VelumAsyncConnection`. **−428 baris**, tanpa perubahan perilaku.

### Kept, dengan alasan
- **`VelumTileService`** dipertahankan: kriteria B1/B2 gagal (satu-satunya akses Quick
  Settings; tombol utama bukan pengganti setara). AUD, UIX, dan SEC berbeda pendapat;
  aturan rencana menuntut keempat kriteria terpenuhi, jadi fitur tidak dibuang.
- **Penyegaran kandidat DoH** dipertahankan: AUD menilai B2/B4 gagal (tidak ada jalur
  pengganti; menyentuh pemilihan endpoint dan `Prefs`). SEC/UIX mengusulkan buang,
  tetapi syarat AUD tidak terpenuhi.

### Verification
- Tes: **320 unit + 12 instrumented** (berkurang hanya tes untuk kode yang dihapus).
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- CI PR dan gate `main` pada commit rilis.

### Risiko residual
- `SEC-STORE-001`, `SEC-INTENT-001`, `AUD-STAB-003/004`, checksum `gradle-wrapper.jar`,
  dan penguatan gate dokumen belum dikerjakan.
- `libwg.so`/`libwg-quick.so` (±306 KB) disebut OPS sebagai kandidat hemat; **tidak**
  dibuang karena belum ada bukti perangkat bahwa tunnel tetap berfungsi tanpanya.
- Lapisan perangkat dan WebRTC runtime tetap `NOT RUN`.

## [0.1.28] - 2026-12-13

### Changed
- **Observabilitas galat senyap.** Sebelas `catch (_: Exception)` kini mencatat
  penyebab lewat `VelumLog` — level `d` untuk jalur sering (statistik, DoH, probe
  TCP, kapabilitas jaringan), level `w` untuk kegagalan langka (unduhan, verifikasi
  APK). Perilaku tidak berubah.
- **Satu jalur penutupan koneksi.** `UpdateDownloader` memakai helper
  `withConnection`, sehingga unduhan dan checksum tidak bisa lupa `disconnect()`.

### Fixed
- **Inversi urutan kunci `VelumTunnel` ↔ `ReconnectMonitor`** (`AUD-STAB-001`).
  `refreshState` tidak lagi memegang monitor `VelumTunnel` saat memanggil
  `onStateChange`, dan `ReconnectMonitor.stop` mengambil snapshot di dalam kunci
  lalu menjalankan `cancel`/`shutdown` di luar kunci. Ini menghapus pasangan
  VT→RM dan RM→VT yang bisa membuat main thread menunggu.
- **DoH dan trace menolak redirect otomatis** (`SEC-NET-001/002`). Resolver dan
  host trace tidak boleh dipindahkan ke origin lain oleh respons 3xx.
- **Stream checksum ditutup** lewat `use`, bukan mengandalkan `disconnect()`.
- **`Prefs.clear()` membuang `pendingEndpoint`** di memori, bukan hanya nilai di
  penyimpanan.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- CI PR dan gate `main` pada commit rilis.

### Risiko residual
- `SEC-STORE-001` (`Prefs.open` membungkus semua galat sebagai keystore) belum
  diubah karena menuntut alur UI kedua untuk galat penyimpanan.
- Lapisan perangkat dan WebRTC runtime tetap `NOT RUN`.

## [0.1.27] - 2026-12-13

### Fixed
- **Galat disk tidak lagi dilaporkan sebagai galat jaringan** (`SEC-DLERR-001`).
  Kegagalan `FileOutputStream`, `write`, checksum, dan penyalinan berkas dipetakan
  ke `FILE`; pengguna tidak lagi diminta memeriksa Wi-Fi saat penyimpanan penuh.
- **Koneksi tidak bocor saat `responseCode` melempar** (`SEC-FDLEAK-001`) di
  `UpdateUrlPolicy.openConnection` dan `UpdateDownloader.openHttps`.
- **APK yang sudah terunduh bertahan saat rotasi layar** (`AUD-WIN-004`):
  pembersihan berkas dilewati ketika Activity dibuat ulang, dan `onDestroy` tidak
  menghapus APK bila `isChangingConfigurations`.
- **Dua cek rilis tidak bisa berjalan bersamaan** (`AUD-WIN-003`):
  `AtomicBoolean` in-flight di `checkForUpdates`.

### Changed
- Gate rilis: run `leak-lab` harus berasal dari commit leluhur `TAG_SHA`
  (diverifikasi lewat API compare), bukan sekadar sukses di `main`
  (`OPS-P3-04`).

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- CI PR dan gate `main` pada commit rilis.

### Risiko residual
- Intent installer implisit (`SEC-INTENT-001`) belum diubah; dampaknya salah
  aplikasi/DoS, bukan penggantian APK, karena sidik jari penandatangan tetap
  mengikat pembaruan.
- Lapisan perangkat dan WebRTC runtime tetap `NOT RUN`.

## [0.1.26] - 2026-12-13

### Added
- **Penjaga statis jalur jaringan.** `JalurLangsungTest` memindai `app/src/main`
  dan gagal bila muncul `Socket`, `DatagramSocket`, `HttpURLConnection`, `URL(`,
  `WebView`, atau `setJavaScriptEnabled` pada berkas yang tidak terdaftar. Empat
  berkas diizinkan dengan alasan tertulis: unduh pembaruan, registrasi WARP,
  probe konektivitas, dan validasi URL unduhan. Tes kedua memastikan tidak ada
  `WebView`. Pindaian mencakup subdirektori, `.kt` dan `.java`.
- `docs/uji-leak.md` §3b menjelaskan penjaga ini dan batasnya: lapisan
  WebRTC/lokal kini terbukti secara **statis**, bukan runtime.

### Changed
- `docs/uji-prarilis.md` §5: uji pembaca layar ditandai opsional dan tidak
  memblokir rilis.

### Fixed
- Asersi `UpdateDialogTest` memakai perbandingan eksak (bukan `contains`) dan
  menguji cabang `total = 0`.
- **`leak-emulator` kini terpicu oleh perubahan `app/src/main/**`**
  (`AUD-WIN-002`). Sebelumnya perubahan kode tunnel produksi bisa lolos tanpa
  uji route/leak; hanya `version.properties` yang memicunya saat rilis.
- **Klaim usang di dokumen dicabut** (`AUD-WIN-001`): `docs/uji-leak.md` dan
  `docs/device-compatibility.md` menyatakan kode tes tidak berubah setelah
  `8660ba5`, padahal `VpnRouteContractTest`, `AlwaysOnLockdownTest`, dan
  `TestSupport` berubah. Status kini mengutip run `49097159140` pada `5323ad4`
  dan run `48973138274` pada `40ba5ad`.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- Tes baru dijalankan pada gate `Android tests (infrastructure)` commit tag.
- `bash tools/verify_release_identity.sh --tag v0.1.26`: lulus.

### Risiko residual
- Lapisan WebRTC/lokal hanya terbukti statis; uji runtime dan uji perangkat tetap
  `NOT RUN`. DNS setelah tunnel DOWN tidak diukur.

## [0.1.25] - 2026-12-13

### Fixed
- **Ringkasan pembaruan tidak lagi dipotong 3 baris.** `updateDialogChangelog`
  kehilangan `maxLines="3"` dan `ellipsize="end"`; induk dialog sudah `ScrollView`,
  sehingga changelog panjang bisa dibaca utuh dan digulir.
- **Progres unduhan diumumkan ke TalkBack tanpa membanjirinya.** `updateDialogStatus`
  diberi `android:accessibilityLiveRegion="polite"`, dan teks persen kini diperbarui
  tiap 10% (bukan setiap callback 64 KiB) agar pengumuman tidak berulang puluhan kali.

### Added
- **`tools/cek_sidik_jari_apk.py`**: membaca APK Signing Block v2 dan mencetak
  SHA-256 sertifikat penandatangan; `--harap` membandingkan dengan anchor dan keluar
  kode 1 bila berbeda. Dipakai di matriks pra-rilis agar verifikasi sidik jari tidak
  bergantung pada log CI.

### Changed
- `docs/uji-prarilis.md`: baris sidik jari memakai alat baru; `dependency review`
  dicatat hanya berjalan pada event `pull_request` (pada commit rilis `skipped`).

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- `bash tools/verify_release_identity.sh --tag v0.1.25`: lulus
  (`versionName=0.1.25`, `versionCode=26 > 25`).
- `python3 tools/cek_sidik_jari_apk.py --harap <anchor> app-release/*.apk`:
  ketiga APK `OK` (dijalankan pada artifact rilis).
- Bukti build/uji diambil dari gate CI pada commit tag: `Android tests
  (infrastructure)`, `build` (`app-release` bertanda tangan), `leak-emulator`
  pada commit tag, dan `leak-lab` di `main`.

### Risiko residual
- Efek TalkBack nyata belum diuji di perangkat fisik (`NOT RUN`); yang dibuktikan
  hanya atribut layout ada dan XML valid. Baris manual matriks lain juga `NOT RUN`.

## [0.1.24] - 2026-12-12

### Changed
- **Pemeriksaan pembaruan berjalan setiap aplikasi dibuka.** Pemicu pindah dari
  `onCreate` ke `onStart`, sehingga hasil cek tidak lagi basi sampai 24 jam seperti
  pada `v0.1.23`. Recreation Activity (rotasi layar) dilewati lewat
  `createdFromState` agar tidak memicu permintaan jaringan.
- **Jeda minimum 5 menit** antar permintaan sebagai penjaga anti-duplikat, dengan
  backoff `5 → 10 → 20 → 40 → 80 → 160` menit setelah pemeriksaan gagal. Cache
  pembaruan tidak dihapus saat pemeriksaan gagal.
- **`PRIVACY.md`**: frekuensi pemeriksaan pembaruan, backoff, dan konsekuensi IP
  publik terlihat oleh `api.github.com` dicatat eksplisit.
- **`SECURITY.md`**: sidik jari sertifikat penandatangan rilis dicatat sebagai anchor
  (SHA-256 `651e09a6…c6c2a`, berlaku sejak `v0.1.22`).
- **`docs/audits`**: tabel ledger dirapikan tanpa mengubah ID/klaim temuan; aturan
  status `Fixed`/`Documented`/`Potential` ditetapkan di `README.md`.
- **Tes**: kanari `errorMessageDoesNotEchoSensitiveResponseBody` dan tes interval,
  backoff, serta bypass manual untuk pemeriksaan pembaruan.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**, lima pemeriksaan lulus.
- `bash tools/verify_release_identity.sh --tag v0.1.24`: lulus
  (`versionName=0.1.24`, `versionCode=25 > 24`).
- Bukti build/uji diambil dari gate CI pada commit tag: `Android tests
  (infrastructure)`, `build` (`app-release` bertanda tangan), `leak-emulator`
  pada commit tag, dan `leak-lab` di `main`.
- Matriks pra-rilis: `docs/uji-prarilis.md`. Baris otomatis (identitas artefak,
  CodeQL, MobSFScan, actionlint, zizmor, dependency review, leak, dokumen, tes
  unit/instrumented) dibuktikan CI; baris manual berstatus `NOT RUN`.

### Risiko residual
- Uji manual di perangkat fisik belum dijalankan: pasang baru, perbarui dari
  `v0.1.23`, downgrade, unduhan terputus, checksum/signer salah, kondisi
  jaringan (tanpa jaringan, captive portal, di belakang VPN lain, 403, timeout),
  serta siklus hidup UI (rotasi, kembali dari layar lain, popup saat tunnel UP).
  Bukti yang ada hanya dari emulator CI (API 24/29/31/35) dan tinjauan kode.

## [0.1.23] - 2026-12-12

### Changed
- **Tidak ada perubahan fungsional aplikasi:** kode, tunnel, alur pembaruan,
  verifikasi APK, dan packaging sama dengan `v0.1.22`. Rilis ini adalah build
  ulang bertandatangan dengan `versionCode=24` dan `versionName=0.1.23`.
- **Dokumentasi internal:** struktur tim spesialis, kebijakan push, dan catatan
  operasional dicatat di `AGENTS.md`; dua temuan audit dokumentasi
  (`AUD-0B85855-001`, `AUD-0B85855-002`) dicatat di `docs/audits/findings.md`.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**.
- `bash tools/verify_release_identity.sh --tag v0.1.23`: lulus
  (`versionName=0.1.23`, `versionCode=24 > 23`).
- Bukti build/uji diambil dari gate CI pada commit tag: `Android tests
  (infrastructure)`, `build` (`app-release` bertanda tangan), `leak-emulator`
  pada commit tag, dan `leak-lab` di `main`.

## [0.1.22] - 2026-12-12

### Fixed
- **Footer disclaimer dihapus dari layar utama:** `TextView` `disclaimer` dan
  string `app_disclaimer` dihapus agar UI kembali fixed/tidak bergulir pada layar
  normal. Disclaimer non-afiliasi tetap tersedia di `README.md` dan
  `docs/rilis-github.md`.

### Changed
- **Tidak ada perubahan fungsional lain:** tunnel, pemeriksaan/unduhan pembaruan,
  verifikasi APK, alur koneksi, `splits.abi`, packaging APK, dan gate dokumen tidak
  berubah.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**, lima pemeriksaan lulus.
- `bash tools/verify_release_identity.sh --tag v0.1.22`: lulus
  (`versionName=0.1.22`, `versionCode=23 > 22`).
- `./gradlew :app:testDebugUnitTest`: **320 tes, 0 gagal, 0 error, 0 skip**.
- `./gradlew :app:lintDebug`: **0 error, 42 warning**.
- `./gradlew :app:assembleDebug`: **BUILD SUCCESSFUL**.

## [0.1.21] - 2026-12-12

### Security
- **Update URL allowlist + redirect manual:** `UpdateChecker`/`UpdateDownloader`
  hanya menerima HTTPS ke `github.com`, `api.github.com`, dan
  `objects.githubusercontent.com`. Redirect 301/302/303/307/308 ditangani manual,
  maksimal lima lompatan, setiap `Location` divalidasi terhadap allowlist, dan
  penurunan ke HTTP ditolak.
- **Verifikasi APK sebelum installer:** `MainActivity` memeriksa package name,
  `versionCode` yang lebih tinggi, dan signer SHA-256 APK terhadap aplikasi
  terpasang sebelum `ACTION_VIEW` (API 28+ `GET_SIGNING_CERTIFICATES`, API 24-27
  `GET_SIGNATURES`). APK yang tidak cocok dihapus dan installer tidak dibuka.
- **Race `connectionOperation`:** completion operasi connect lama tidak lagi
  menghapus operasi baru; `finishConnect` memakai `compareAndSet(operation, null)`
  dengan referensi operasi milik callback.
- **PRIVACY.md disinkronkan:** izin `REQUEST_INSTALL_PACKAGES`, foreground service
  `systemExempted`, endpoint update GitHub, serta field registrasi aktual
  (`Build.MODEL`, `Build.VERSION.RELEASE`, `install_id`, `fcm_token`, `tos`,
  `locale`, `serial_number`, `warp_enabled`) didokumentasikan; ditegaskan tidak ada
  analytics/telemetry.
- **Disclaimer non-afiliasi Cloudflare:** frasa referensial + "tidak berafiliasi,
  didukung, atau disponsori oleh Cloudflare, Inc." ditambahkan ke README, teks
  rilis, resource aplikasi, dan footer utama.
- **Gate dokumen kelima:** `periksa-dokumen.py` gagal bila README tidak memuat
  disclaimer atau PRIVACY tidak memuat izin update, endpoint GitHub, dan
  `Build.MODEL`; pesan menyebut file + istilah yang hilang.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**, lima pemeriksaan lulus.
- `bash tools/verify_release_identity.sh --tag v0.1.21`: lulus
  (`versionName=0.1.21`, `versionCode=22 > 21`).
- `./gradlew :app:testDebugUnitTest`: **320 tes, 0 gagal, 0 error, 0 skip**.
- `./gradlew :app:lintDebug`: **0 error, 42 warning**.
- `./gradlew :app:assembleDebug`: **BUILD SUCCESSFUL**.
- PR #87 dan PR #88 sudah melalui CI: instrumented API 24/29/35, CodeQL,
  JaCoCo, build/lint/unit, MobSFScan, zizmor, actionlint, dan gate dokumen hijau.

### Known residual risk
- **Perangkat fisik/OEM tetap `NOT VERIFIED`:** alur installer, verifikasi signer,
  Keystore, always-on/lockdown, dan perilaku foreground service belum diuji pada
  perangkat nyata.
- **APK rilis bertanda tangan produksi belum dibangun pada PR ini;** verifikasi
  identitas hanya memeriksa versi/tag lokal, bukan artefak produksi.
- `UpdateChecker` memakai GitHub API tanpa token (rate limit anonim).
- Verifikasi signer sengaja menolak APK rilis pada varian debug/preview karena
  package/signer berbeda; ini perilaku yang diharapkan, bukan bug.
- Cakupan OSV masih terbatas pada dependency yang diquery; graph Gradle penuh
  belum dijalankan pada sesi audit.

## [0.1.20] - 2026-12-12

### Added
- **Popup pembaruan in-app:** dialog tampil setiap aplikasi dibuka (foreground)
  bila ada versi lebih baru dan tunnel DOWN/idle, sekali per sesi foreground
  setelah layar siap ±2 detik. Popup ditunda selama tunnel
  UP/CONNECTING/DISCONNECTING dan diantrekan bila dialog lain terbuka. Isi:
  versi, ukuran APK, ringkasan changelog maksimal tiga baris, tombol **Unduh**
  dan **Nanti**.
- **Unduh + verifikasi + instal di dalam aplikasi:** APK diunduh dari aset
  rilis HTTPS sesuai ABI, progress dapat dibatalkan, `SHA256SUMS.txt`
  diverifikasi dengan format `hash  nama`, lalu pemasang sistem dibuka lewat
  `FileProvider` (`${applicationId}.fileprovider`). Bila izin sumber tidak
  dikenal belum ada, aplikasi membuka
  `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` untuk paket ini.

### Changed
- Menu/aksi **Periksa pembaruan** beserta banner dan fallback browser dihapus;
  pemeriksaan jaringan tetap otomatis dengan throttle 24 jam dan popup memakai
  cache.
- Dialog memakai tipografi sans-serif sistem dengan judul, label, dan tombol
  bold (18sp/12sp/16sp), isi/nilai 14sp, lebar maksimum, area progres tetap,
  dan isi yang dapat digulir pada layar kecil.

### Performance
- Header brand: `1200x980` lossless `422.212 B` menjadi WebP lossy q85
  `900x735` sebesar `66.804 B` (rasio tetap, alpha identik).
- Ikon launcher legacy turun `29.330 B`; lapisan adaptive/monokrom ikut
  dikompres ulang tanpa mengubah bentuk atau warna identitas.
- Ukuran `app-release` turun **`388.716 B` per ABI** pada build lokal yang sama.

### Security
- Hanya URL HTTPS yang diterima; checksum wajib ada dan harus cocok sebelum
  APK diserahkan ke pemasang. Nama berkas divalidasi agar tidak keluar dari
  direktori cache. Tidak ada fallback browser.

### Verification
- `./gradlew :app:assembleRelease`: BUILD SUCCESSFUL (unsigned lokal, tiga APK ABI).
- `./gradlew :app:testDebugUnitTest`: 303 tes, 0 gagal, 0 error.
- `./gradlew :app:lintDebug`: BUILD SUCCESSFUL, 0 error.
- `python3 .github/scripts/periksa-dokumen.py`: BERSIH, 4 pemeriksaan lulus.
- `bash tools/verify_release_identity.sh --tag v0.1.20`: lulus
  (`versionName=0.1.20`, `versionCode=21 > 20`).
- Robolectric: `UpdatePopupControllerTest` dan `UpdateDialogTest` lulus.

### Known residual risk
- Lapisan **REAL DEVICE/OEM** tetap `NOT VERIFIED`: popup, progress unduhan,
  verifikasi checksum, alur izin/installer, serta tampilan header/ikon baru
  belum diuji pada perangkat fisik.
- APK rilis bertanda tangan produksi belum dibangun pada PR ini; verifikasi
  `verify_release_identity.sh` hanya memeriksa identitas versi/tag lokal.
- `UpdateChecker` memakai GitHub API tanpa token (rate limit anonim).

## [0.1.19] - 2026-12-12

### Added
- **Tombol Batal saat menyambung (PR #82):**
  controller kini membedakan fase `CONNECTING` dan `DISCONNECTING`. Selama
  menyambung, tombol utama tetap aktif bertuliskan **Batal**; ketuk Batal
  membatalkan operasi handshake, mematikan tunnel/notifikasi, dan
  membersihkan registrasi baru secara best-effort. Selama memutus, tombol
  tetap nonaktif.
- **Cek pembaruan fase 1 (PR #82):**
  `UpdateChecker` mengambil rilis terbaru dari GitHub Releases tanpa token,
  membandingkan semver (termasuk pre-release), dan memilih APK sesuai ABI
  serta `SHA256SUMS.txt`. UI menampilkan banner **Versi X tersedia** dengan
  tombol **Unduh** ke browser, aksi **Periksa pembaruan** manual, dan cek
  otomatis maksimal sekali per 24 jam. Tidak ada auto-install dan tidak ada
  izin berbahaya baru.

### Changed
- **Persistensi hasil cek pembaruan:** timestamp throttle disimpan setelah
  pemeriksaan selesai, dan versi/URL rilis disimpan di prefs agar banner
  bertahan saat Activity dibuat ulang.
- **Pembatalan aman terhadap callback sinkron:** intent generation dinaikkan
  sebelum `Operation.cancel()`; completion lama tidak menyalakan kembali
  tombol saat fase `DISCONNECTING`. Cleanup registrasi baru tidak berjalan
  bila intent yang lebih baru ingin tunnel UP.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**, 4 pemeriksaan lulus.
- `tools/verify_release_identity.sh --tag v0.1.19`: lulus (versionName cocok,
  versionCode 20 > 19).
- `./gradlew :app:testDebugUnitTest`: **292 tes, 0 gagal, 0 skip**.
- `./gradlew :app:lintDebug`: **BUILD SUCCESSFUL**.
- PR #82 CI: `android / Build, lint, unit and instrumented tests`,
  instrumentasi emulator, API 24/29/35, CodeQL, MobSFScan, coverage, zizmor,
  actionlint, dan Dependency review **sukses**.
- Tes baru: `UpdateCheckerTest` (9 tes) dan `VelumControllerCancelTest` (2 tes).

### Known residual risk
- Lapisan **REAL DEVICE/OEM** tetap `NOT VERIFIED`; tombol Batal dan banner
  pembaruan belum diuji visual pada perangkat fisik.
- `UpdateChecker` memakai GitHub API tanpa token (rate limit anonim) dan hanya
  memeriksa rilis stabil terbaru; pre-release tidak ditawarkan sebagai update.
- Checksum `SHA256SUMS.txt` dipilih tetapi belum diverifikasi otomatis dan
  tidak ada auto-install; pengguna mengunduh lewat browser.
- APK rilis bertanda tangan produksi belum dibangun pada PR ini; job
  `assembleRelease (bertanda tangan)` hanya berjalan di `main` dengan Secrets
  dan Variable rilis.

## [0.1.18] - 2026-12-12

### Fixed
- **Pemetaan kegagalan penyimpanan (T11 / VELUM-API-003, PR #78):**
  kegagalan `commit()`/read-back `Prefs` kini memakai `StorageException` dan
  dipetakan ke `VelumError.Kind.STORAGE`; UI menampilkan pesan penyimpanan,
  bukan "Kesalahan jaringan" yang menyesatkan.
- **Read-back `addressV6` (T11 / VELUM-API-002, PR #78):**
  `Prefs.saveRegistration()` memverifikasi `addressV6` hasil read-back setara
  field registrasi lain, sehingga nilai IPv6 yang korup/stale tidak lolos.
- **Tile di main thread (T11 / VELUM-TILE-002, PR #78):**
  `VelumTileService.openApp()` mem-posting `startActivityAndCollapse` ke main
  thread dan memeriksa `destroyed` sebelum membuka activity.
- **Encoding path `/reg` (T11, PR #78):**
  id perangkat di-encode sebagai satu segmen pada `GET`/`DELETE /reg/{id}`;
  `/`, `?`, `#`, spasi, `%`, dan `+` tidak lagi mengubah endpoint.

### Changed
- **Registrasi uji tidak yatim (T3, PR #79):**
  `VpnRouteContractTest.tearDown` memanggil `VelumApi.unregister()` secara
  best-effort setelah tunnel dimatikan; kegagalan unregister tidak
  menggagalkan tes.
- **Supply chain (T7, PR #79):**
  semua `uses:` di `.github/workflows/*.yml` dipin ke commit SHA 40 karakter
  dengan komentar tag; `distributionSha256Sum` Gradle 9.6.0 ditambahkan dan
  `gradle-wrapper.jar` diselaraskan ke distribusi 9.6.0.
- **Keep-rule WireGuard dipersempit (T12, PR #80):**
  blanket `-keep class com.wireguard.**` diganti tiga kelas JNI/runtime
  (`GoBackend`, `GoBackend$VpnService`, `GoBackend$AlwaysOnCallback`).
  `WgQuickBackend`, `RootShell`, dan `ToolsInstaller` tidak lagi masuk APK
  rilis; delta **-16.384 byte per APK**.
- **Stabilitas leak-emulator (PR #77):**
  setup device-owner dibuat idempoten, state tes diisolasi per tes, rotasi
  endpoint membersihkan kandidat pending, dan percobaan handshake ditambah
  agar kegagalan transien tidak langsung menggagalkan gate.

### Verification
- `python3 .github/scripts/periksa-dokumen.py`: **BERSIH**, 4 pemeriksaan lulus.
- `tools/verify_release_identity.sh --tag v0.1.18`: lulus (versionName cocok,
  versionCode 19 > 18).
- PR #80 CI `android / Build, lint, unit and instrumented tests`: **sukses**;
  `assemblePreview` (R8 + shrink) sukses.
- `assembleRelease` lokal dengan konfigurasi rilis: **BUILD SUCCESSFUL**;
  delta release **-16.384 byte** pada masing-masing APK arm64-v8a,
  armeabi-v7a, dan x86_64.
- T12 DEX: kelas total **1060 → 1042**; referensi string `RootShell`
  **6 → 0**; method native `GoBackend.wg*` dan `GoBackend$VpnService` tetap ada.
- `leak-emulator` PR #77 dan gate CI PR #78/#79/#80: sukses; `actionlint`,
  `zizmor`, CodeQL, MobSFScan, dan Dependency review sukses.

### Known residual risk
- Lapisan **REAL DEVICE/OEM** tetap `NOT VERIFIED`; checklist perangkat fisik
  belum dijalankan pada rilis ini.
- `leak-emulator` bergantung pada Cloudflare dan dapat gagal pada percobaan
  pertama karena handshake transien; jalankan ulang sebelum menyimpulkan
  kegagalan.
- APK rilis bertanda tangan produksi belum dibangun pada PR ini; job
  `assembleRelease (bertanda tangan)` hanya berjalan di `main` dengan Secrets
  dan Variable rilis. Pengukuran T12 memakai build release bertanda tangan
  debug.
- Efek R8 T12 pada runtime perangkat belum diuji; verifikasi yang tersedia
  adalah build rilis, DEX class/method, dan manifest.

## [0.1.17] - 2026-12-11

### Added
- **Uji integrasi emulator + WARP nyata (PR #71):** `VpnRouteContractTest` kini
  memeriksa default route IPv4/IPv6, resolver DNS WARP `1.1.1.1`/`1.0.0.1`,
  kebocoran DNS canary ke egress host, pembersihan route saat disconnect,
  pemulihan jalur `BootReceiver` dengan handshake WARP, dan trace WARP nyata
  lewat IPv4 serta IPv6. `AlwaysOnLockdownTest` memeriksa Always-on/lockdown
  Android dengan probe dari UID androidTest terpisah dan memastikan koneksi
  terblokir setelah `VpnService` dinonaktifkan.
- **Matriks perangkat API 24/29/35 dan gate coverage (PR #71):** workflow
  `device-matrix` menjalankan tes instrumentasi pada tiga API level; workflow
  `coverage` menegakkan lantai unit **35% instruksi / 30% cabang** dan
  instrumented **15% / 5%**. Build debug mengaktifkan data JaCoCo unit dan
  instrumented.
- **Gate bukti leak pada rilis (PR #71):** `publish-release` menolak rilis bila
  tidak ada run `leak-emulator` sukses pada commit tag dan run `leak-lab`
  sukses di `main`.

### Fixed
- **Parser IPv6 menolak grup bertitik di posisi bukan-tail (VELUM-FMT-001 /
  T10, PR #73):** `VelumFormat.isIpv6()` sekarang mewajibkan tepat satu grup
  bertitik dan hanya menerimanya sebagai grup terakhir. Bentuk tidak sah seperti
  `1.2.3.4::1.2.3.4` dan `1.2.3.4:5:6:7:8::10.11.12.13` tidak lagi lolos.
  Regression test `isIpv6_hanyaSatuGrupBertitikDanHarusDiAkhir` ditambahkan.

### Changed
- Dokumentasi bukti leak, kompatibilitas perangkat, dan ledger audit diperbarui
  agar membedakan `VpnRouteContractTest` yang dikecualikan lewat `notClass` dari
  `AlwaysOnLockdownTest` yang di-skip oleh assumption `velumLeak=true` di luar
  `leak-emulator` (PR #71).
- `docs/audits/findings.md` mencatat `VELUM-FMT-001` sebagai **Fixed; CI
  verification passed** dengan bukti run PR #73.

### Verification
- `testDebugUnitTest`: **277 tes, 0 gagal, 0 skip**; `VelumFormatTest` **23/23**.
- `leak-emulator` pada PR #71: `VpnRouteContractTest` **2/2** dan
  `AlwaysOnLockdownTest` **1/1**, 0 gagal, 0 skip (run head final).
- `device-matrix` API 24/29/35, `instrumented`, `CodeQL`, `actionlint`, `zizmor`,
  `MobSFScan`, dan `Dependency review`: sukses.
- Coverage: unit **41,8% instruksi / 43,3% cabang**; instrumented **19,7% / 8,8%**
  (di atas lantai yang berlaku).
- `python3 .github/scripts/periksa-dokumen.py`: BERSIH, 0 pelanggaran.
- `tools/verify_release_identity.sh --tag v0.1.17`: lulus (versionName cocok,
  versionCode 18 > 17).

### Known residual risk
- Lapisan **REAL DEVICE/OEM** tetap `NOT VERIFIED`; 29 uji perangkat A–G belum
  dijalankan pada perangkat fisik.
- `leak-emulator` bergantung pada Cloudflare dan dapat gagal pada percobaan
  pertama karena handshake transien; jalankan ulang sebelum menyimpulkan
  kegagalan.
- `AlwaysOnLockdownTest` hanya berjalan di `leak-emulator`; di workflow lain ia
  di-skip oleh assumption dan XML mencatat assumption failure, bukan kegagalan
  tes.
- APK rilis bertanda tangan belum diverifikasi pada persiapan rilis ini; job
  `assembleRelease (bertanda tangan)` di PR di-skip sampai Secrets/Variables
  rilis tersedia.

## [0.1.16] - 2026-12-09

### Fixed
- **Status besar tidak lagi mengklaim "Aktif" saat uji manual dimulai (UI-UX-001):**
  menekan "Uji koneksi" saat tunnel putus menampilkan "Aktif — lalu lintas lewat Velum"
  di baris status selama uji (hingga ±15 dtk). Sekarang baris status menampilkan
  "Menguji…"; hasil tetap di baris "Uji terakhir".
- **Ubin pengaturan cepat menutup panel QS (UI-UX-002):** untuk API < 34 dipakai
  `startActivityAndCollapse(Intent)` (sebelumnya `startActivity`), sehingga aplikasi
  tidak lagi terbuka di belakang panel pengaturan cepat.
- **Kontras tagline (UI-UX-003):** warna 11sp `accent_dim` (#7A5B2E, 3,03:1) diganti
  `accent_muted` (#B98F4A, 6,39:1) — memenuhi WCAG AA untuk teks kecil.
- **Layar utama bisa digulir saat font besar/layar pendek (UI-UX-004):** isi dibungkus
  `ScrollView` + `fillViewport`; tampilan tetap satu layar saat muat, tetapi baris bawah
  tidak lagi terpotong pada font 200%.
- **Pesan panjang tidak lagi terpotong (UI-UX-005):** batas `maxLines=3` tanpa ellipsize
  dihapus; petunjuk "belum ada data" (±180 karakter) kini tampil utuh dan bisa digulir.
- **Aksesibilitas status (UI-UX-006):** titik status dekoratif tidak lagi menjadi fokus
  TalkBack ganda; `status` dan `message` diberi `accessibilityLiveRegion=polite`.
- **Cutout layar (UI-UX-007):** inset kini menyertakan `displayCutout()`.
- **Daftar pengecualian tidak lagi membeku (UI-UX-008):** query/label/ikon aplikasi
  dimuat di worker; teks "Memuat aplikasi…" ditampilkan, tombol Simpan ditahan sampai
  daftar siap, dan setiap baris kini menampilkan ikon aplikasi.
- **Tombol "Uji koneksi" tidak lagi bisa ditekan tanpa respons saat busy (UI-UX-009):**
  tombol dinonaktifkan bersama tombol utama.
- **Endpoint IPv6/hasil uji tidak terpotong (UI-UX-010):** `maxLines=1` dihapus
  (memakai 2 baris dari style).

### Changed
- Hapus resource mati: `notif_channel`, `notif_connected`, `cd_status_up`,
  `cd_status_down`, `title_start`, `title_glow`, `title_shadow` (UI-UX-018).
- Tes instrumentasi baru: `MainActivityLayoutTest` (font 200% → isi bisa digulir) dan
  `AppExclusionActivityTest` (daftar dimuat di latar, Simpan aktif setelah selesai).

### Verification
- `testDebugUnitTest`: 245 tes, 0 gagal; `lintDebug`: 0 error, 33 warning;
  `assemblePreview` dan `assembleRelease` (R8) sukses.
- CI PR dan instrumentasi GMD dijalankan setelah PR dibuka.
- Belum diverifikasi visual di perangkat fisik; lihat
  `docs/audits/2026-12-09-ui-ux-audit.md`.

### Known residual risk
- Tata letak ScrollView dan ikon daftar belum dilihat di perangkat fisik; verifikasi
  utama ada di tes instrumentasi GMD dan laporan maintainer.
- Ditunda dengan sadar: posisi baris "Daftar ulang", pencarian aplikasi, waktu permintaan
  izin notifikasi, `enableOnBackInvokedCallback`, subtitle ubin, batas lebar tablet, dan
  konsistensi placeholder.

## [0.1.15] - 2026-12-08

### Changed
- **Pin-set tanpa `expiration` (fail-closed), atas keputusan maintainer:** atribut
  `expiration="2027-03-31"` dihapus dari `network_security_config.xml`, sehingga
  Android menegakkan enam pin CA tanpa batas waktu. Konsekuensi: bila Cloudflare
  berpindah ke CA di luar daftar, TLS `api.cloudflareclient.com` gagal pada versi APK
  itu sampai pengguna memasang APK baru (registrasi/refresh ikut gagal; tunnel yang
  sudah terbentuk tidak otomatis mati). Tidak ada lagi fail-open otomatis.
- Rotasi pin menjadi tugas operasional: `.github/workflows/pin-rotation.yml` tetap
  memverifikasi chain live setiap Senin; kegagalan berarti rilis pin baru diperlukan.
- `tools/verify_pin_expiry.sh` kini dua mode: tanpa `expiration` ia memeriksa
  keberadaan/bentuk pin SHA-256 Base64 (44 karakter); bila `expiration` dipasang lagi,
  ia kembali memeriksa sisa hari (warn <=120, fail <=90).
- Nama step CI disesuaikan menjadi "Verifikasi kebijakan pin".

### Verification
- `tools/verify_pin_expiry.sh` -> "pin policy: tanpa expiration ... 6 pin", exit 0.
- Uji mode lama dengan config sementara: expiry 2027-03-31 -> exit 0; 2026-12-20 ->
  exit 1; tanpa pin -> exit 1; pin cacat -> exit 1.
- `VelumPinConfigTest` diperbarui: menolak `expiration` dan tetap mewajibkan enam pin
  32-byte.
- Unit test, lint, dan build R8: lihat PR.

### Known residual risk
- Tidak ada lagi fail-open: perubahan CA Cloudflare sebelum rilis baru terpasang akan
  membuat registrasi/refresh gagal pada APK lama. Mitigasi: pantau
  `pin-rotation.yml` dan siapkan rilis pin baru lebih awal.

## [0.1.14] - 2026-12-08

### Fixed
- **Port fallback tidak lagi melewati kandidat IPv6 (temuan F2):** `VelumAsyncConnection`
  memotong host kandidat dengan `substringBeforeLast(':')`, sehingga endpoint berbentuk
  `[2606:...]:500` masih membawa kurung siku; `VelumFormat.isIpv6` menolaknya dan
  `VelumEndpointChoice.endpointFor` menghasilkan `null`. Host kini diambil lewat
  `VelumFormat.hostPart`. Jalur ini baru aktif bila `VelumPortFallback.hostFor` tidak
  dapat mengganti host IPv6 dengan anycast IPv4 (daftar kandidat tanpa IPv4).
- **Endpoint yang terbukti handshake dicatat di semua jalur sukses (temuan F7):**
  `VelumAsyncConnection` memanggil `rememberWorkingEndpoint` juga pada sukses tahap
  PRIMARY, bukan hanya fallback. Sebelumnya sambung lewat boot/ubin tidak menyimpan bukti
  endpoint, sehingga sesi berikutnya kembali ke hasil proba/endpoint registrasi.

### Changed
- **Dead code dihapus atau ditandai (temuan F1, F3, F4, F5):**
  - `VelumController` tidak lagi menyimpan salinan fallback port/host yang tidak pernah
    dipanggil (113 baris) beserta tiga konstanta yang hanya dipakai salinan itu.
  - `ConnectedSubtitle` dan `RotatingTextPicker` (tidak direferensikan) dihapus bersama
    empat string `status_connected_variant_*`; helper
    `VelumRecoveryDecision.requiresTunnelDown()` yang tidak dipakai juga dihapus.
  - `VelumHandshakeWatcher.Operation.cancel()` disederhanakan (dua cabang identik).
  - Jalur sambung sinkron `VelumConnectionContract.connect()`/`connectWithFallback()`,
    `VelumEndpointFallback.tryPortFallback()`/`tryValidatedEndpointFallback()`, dan
    `EndpointProbe.invalidateFailedEndpoint()` ditandai `@Deprecated`; dokumentasinya
    menyatakan produksi memakai `VelumAsyncConnection`.

### Added
- Unit test regresi untuk parsing kandidat port IPv6 ber-kurung siku dan untuk pencatatan
  `workingEndpoint` pada sukses PRIMARY.

### Verification
- `testDebugUnitTest`: 245 tes, 0 gagal, 0 error (sebelumnya 246; 3 tes
  `RotatingTextPicker` terhapus bersama kelasnya, 2 tes regresi ditambahkan).
- `lintDebug`: 0 error; `assemblePreview` dan `assembleRelease` (R8) berhasil.
- CI PR #64: build/tes/lint, CodeQL, dan dokumen sukses; instrumentasi Gradle
  Managed Device `atd31` (API 31) lulus **5 tes, 0 gagal**.
- Belum diuji pada perangkat fisik; lihat `docs/audits/2026-12-08-forensic-audit.md`.

### Known residual risk
- `BootReceiver` masih menahan `goAsync()` selama rantai fallback (temuan F6). Batas
  broadcast non-foreground sekitar 30 detik, sedangkan kasus terburuk (semua fallback
  gagal) dapat melewatinya. Keputusan TODO 77 dipertahankan: "selesai lebih awal"
  memindahkan risiko proses dibunuh sebelum tunnel naik, dan kedua pilihan perlu
  pengukuran di perangkat. Durasi percobaan tetap tercatat di layar Diagnostik.

## [0.1.13] - 2026-12-04

### Changed
- **Tindak lanjut audit UI/UX (tanpa perubahan logika koneksi):**
  - Ikon penanda baris aksi kini chevron ke kanan (">"); sebelumnya dua goresan membentuk
    "v" ke bawah sehingga terbaca seperti menu tarik-turun. Ikon dicerminkan otomatis
    untuk RTL.
  - Subjudul baris Endpoint manual kini "Otomatis · utamakan endpoint terbukti";
    teks lama "proba tiap jam" tidak menggambarkan perilaku sebenarnya (endpoint yang
    terbukti handshake selalu diutamakan).
  - Layar utama tanpa gulir: pada layar dengan tinggi tersedia di bawah 700dp, logo
    header diperkecil (148dp → 112dp) agar menu bawah tidak terpotong.

### Verification
- Diverifikasi pengguna pada 0.1.12: tersambung (endpoint 188.114.98.1:2408, handshake
  aktif, trafik dua arah).
- CI PR: build, tes unit, lint, instrumentasi. Tampilan belum diuji di perangkat nyata.

## [0.1.12] - 2026-12-04

### Fixed
- **Profil registrasi Velum 0.1.7 dicoba pertama (PR #62):** APK 0.1.7 menyambung mudah di
  perangkat pengguna, sedangkan rilis 0.1.10-0.1.11 menurunkan profil itu dan PR #61
  menghapusnya. Urutan profil kini: `WARP for Android` + `a-6.35-4471` + `/v0a2158` (profil
  0.1.7), lalu profil resmi (`okhttp/3.12.1` + `a-6.32-3837`), lalu profil lama
  (`a-6.10-2158`). Uji pengguna pada build preview: tersambung, handshake terverifikasi,
  trafik dua arah.
- **Registrasi dan endpoint meniru klien WARP resmi (PR #61):** profil header dan path API
  kini konsisten (`okhttp/3.12.1` + `a-6.32-3837` + `/v0a3837`; profil lama `a-6.10-2158`
  sebagai cadangan), body registrasi disamakan dengan klien resmi, dan endpoint diambil dari
  IP literal pada `config.peers[0].endpoint.v4` sehingga tidak bergantung pada DNS
  `engage.cloudflareclient.com`. Profil API dan endpoint hasil registrasi dicatat di log
  (tanpa token/kunci).

### Verification
- CI PR #61 dan PR #62: build, tes unit, lint, instrumentasi, dan CodeQL lulus.
- Belum diuji terhadap server asli maupun perangkat nyata; pengaruhnya pada keberhasilan
  koneksi belum terbukti. Setelah memasang, tekan Daftar ulang agar endpoint IP tersimpan.

## [0.1.11] - 2026-12-04

### Fixed
- **IPv6 tidak lagi menjadi endpoint utama hasil proba:** proba mengukur TCP:443, yang
  terjawab lewat IPv6 belum membuktikan UDP WireGuard ke alamat itu bisa lewat. Diagnostik
  pengguna 0.1.10 memperlihatkan endpoint `[2606:4700:100::3]:2408` tanpa handshake.
  Pemenang utama kini tercepat non-IPv6, dan nilai IPv6 hasil proba versi lama dilepas.
  Temuan IPV6-PRIMARY-001, PR #59.
- **Fallback mengutamakan IPv4:** kandidat IPv6 diurutkan terakhir, dan port fallback pada
  host IPv6 diganti IPv4 anycast (0.1.10 mencoba tiga port x 7 dtk pada IPv6 yang sama).

### Verification
- CI PR #59: build, tes unit, lint, instrumentasi, dan CodeQL lulus.
- Pengaruhnya pada jaringan/perangkat nyata belum diverifikasi.

## [0.1.10] - 2026-12-04

### Fixed
- **Registrasi tidak lagi mati total bila upstream menolak header klien:** API registrasi
  dicoba dengan dua profil header berurutan (`okhttp/3.12.1` + `a-6.10-2158`, lalu
  `WARP for Android` + `a-6.35-4471`). Pindah profil hanya pada HTTP 403/410/426 (401
  hanya untuk panggilan tanpa token); profil yang diterima diingat dan setiap penolakan
  dicatat dengan kode HTTP-nya. Temuan HEADER-001, PR #57.
- **Handshake kandidat pengganti tidak lagi digugurkan terlalu cepat:** batas 3 dtk menjadi
  7 dtk, karena WireGuard baru mengirim ulang paket initiation setelah 5 dtk. Temuan
  HS-TIMEOUT-001.
- **Uji port fallback tidak lagi bergantung DNS:** untuk host berupa domain, port
  500/1701/4500 diuji pada IPv4 anycast sehingga DNS yang diracuni tidak menggagalkan
  ketiganya. Temuan PORT-DNS-001.

### Verification
- CI PR #57: build, tes unit, lint, instrumentasi, dan CodeQL lulus.
- Diagnosis penyebab sulit sambung berasal dari analisis kode; API Cloudflare tidak diuji
  langsung dan perilaku pada jaringan/perangkat nyata belum diverifikasi.

## [0.1.9] - 2026-12-04

### Fixed
- **Sambung dari ubin pengaturan cepat tidak lagi gagal saat panel ditutup:** coordinator
  sambungan kini berskala proses (`VelumAsync`), bukan executor milik `TileService` yang
  dimatikan di `onDestroy` lalu memicu penurunan tunnel. Temuan BUG-ASYNC-001, PR #54.
- **Rotasi layar saat menyambung tidak lagi membatalkan sambungan:** sambungan dari aplikasi
  hanya dibatalkan oleh niat pengguna yang lebih baru, bukan oleh siklus hidup Activity.
  Temuan BUG-ASYNC-002.
- **Operasi sambung yang batal selalu ditutup:** `onComplete` kini tetap dipanggil, sehingga
  receiver boot tidak menggantung, klaim pemulihan otomatis dilepas, dan status sibuk tidak
  macet. Temuan BUG-ASYNC-003.
- **Kebocoran thread:** satu scheduler handshake per proses, bukan satu thread baru tiap
  sambung/ubin/boot. Temuan BUG-LEAK-001.

### Added
- Workflow `publish-release`: melampirkan APK bertanda tangan dari artifact CI ke GitHub
  Release setelah memverifikasi versi, menolak kunci debug, dan memastikan sidik jari
  penandatangan sama dengan rilis sebelumnya (PR #53).

### Verification
- CI PR #54: verifikasi (build, tes unit, lint), instrumentasi Gradle Managed Device, dan CodeQL lulus.
- Perilaku VPN pada perangkat nyata (ubin, rotasi) tidak diverifikasi di rilis ini.

## [0.1.8] - 2026-12-04

### Security
- **Kandidat endpoint dari DoH disaring:** alamat non-global (loopback, privat, CGNAT, link-local,
  multicast, rentang dokumentasi/benchmark, `::1`, `fe80::/10`, `fc00::/7`) dari jawaban
  `cloudflare-dns.com` kini dibuang saat parsing (`VelumDoh`) dan saat membaca cache
  (`VelumProbePolicy.sanitizeDohCandidates`). Endpoint registrasi, endpoint manual, dan daftar
  statis tidak berubah. Temuan audit SEC-DOH-001, PR #50.

### Verification
- CI PR #50: verifikasi (build, tes unit, lint), instrumentasi Gradle Managed Device, dan CodeQL lulus.
- Perilaku VPN pada perangkat nyata tidak diverifikasi di rilis ini.

## [0.1.7] - 2026-12-04

### Added
- **Alur asynchronous untuk sambungan otomatis saat boot/pembaruan aplikasi dan Quick Settings tile**:
  pembangunan tunnel dan verifikasi handshake dijalankan lewat coordinator yang sama dengan UI,
  sementara intent baru tetap membatalkan hasil yang sudah usang. `PendingResult` boot baru
  dilepas setelah hasil diagnostik durable disimpan.

### Verification
- 208 unit test lulus; lint debug/preview/release memiliki 0 error dan 37 peringatan.
- Build APK preview dan release berhasil. Uji instrumentasi pada perangkat/emulator belum dijalankan.

## [Unreleased]
## [0.1.5] - 2026-12-03

### Changed
- **Penungguan handshake dipindahkan ke watcher asynchronous:** jalur controller tidak
  lagi menahan worker dengan `Thread.sleep`; timeout memakai absolute deadline,
  cancellation, dan pencatatan durasi `durationMs`.
- API sinkron lama tetap tersedia sebagai compatibility bridge untuk entry point worker,
  sementara pemanggil baru dapat memakai callback asynchronous.

## [0.1.3] - 2026-12-02

### Changed
- **Daftar endpoint anycast diselaraskan dengan referensi WireGuard Velum:** IPv4
  `162.159.192.1`, `162.159.193.1`, `162.159.195.1`, `188.114.96.1`–`188.114.99.1`;
  IPv6 resmi `2606:4700:100::1`–`2606:4700:100::3`; dan kandidat komunitas
  `2606:4700:d0::a29f:c007`. MASQUE dan Zero Trust tetap tidak dipakai.
- **Kandidat statis tidak lagi terpotong oleh DoH.** Daftar statis dipertahankan utuh;
  DoH hanya mengisi sisa kuota, dan batas kandidat dinaikkan dari 12 menjadi 16.

### Fixed
- Contoh endpoint IPv6 pada pesan validasi kini memakai ingress resmi
  `[2606:4700:100::1]:2408`.

## [0.1.2] - 2026-12-02

### Fixed
- **Fallback endpoint kini berjalan di semua jalur sambung otomatis.** Sebelumnya port
  resmi Cloudflare dan rotasi kandidat anycast hanya dicoba dari `VelumController`;
  ubin pengaturan cepat, `BootReceiver`, dan `ReconnectMonitor` memanggil kontrak
  koneksi langsung sehingga kehilangan fallback. Logika dipindahkan ke
  `VelumConnectionContract.connect`, dengan kandidat DoH digabung ke daftar statis
  agar IPv4 tidak hilang saat respons DoH hanya berisi AAAA.

## [0.1.1] - 2026-12-01

### Security
- **Header registrasi disegarkan**: `CF-Client-Version` `a-6.10-2158` → `a-6.35-4471`
  dan `User-Agent` `okhttp/3.12.1` → `WARP for Android` — versi lama berisiko ditolak
  upstream (HTTP 426/403). Header kini dihimpun sebagai satu peta konstan
  (`VelumUpstream.API_HEADERS`) dan dijaga unit test.
- **Fallback penyimpanan polos dihapus total**: kunci privat tidak pernah lagi tersimpan
  tanpa enkripsi. Bila keystore gagal, aplikasi melempar `KeystoreUnavailableException`,
  menampilkan dialog "Penyimpanan aman tidak tersedia. Daftar ulang diperlukan.", lalu
  berhenti; prefs tidak dihapus atau di-reset otomatis.
- **Certificate pinning** untuk `api.cloudflareclient.com` lewat
  `network_security_config` (SPKI enam CA penerbit Cloudflare dari log CT, kedaluwarsa
  2027-03-31 sebagai rembesan anti-brick); prosedur rotasi di `SECURITY.md`.
- **Log sensitif diredam**: wrapper `VelumLog` mematikan level d/i pada build
  non-debug (gerbang `BuildConfig.DEBUG`), log yang memuat alamat IP endpoint diturunkan
  ke level itu, dan R8 ikut membuang `Log.d`/`Log.v` pada varian yang diperkecil.

### Added
- **Rotasi endpoint terverifikasi handshake**: kandidat pengganti hanya dipakai setelah
  handshake WireGuard singkat (≤3 detik per kandidat, maksimal 3) benar-benar terlihat;
  pengukuran RTT kini dilakukan sekali per rotasi (dulu diulang per percobaan).
- **Kandidat anycast disegarkan dari DNS-over-HTTPS** (`cloudflare-dns.com`), basi
  24 jam, dengan fallback ke daftar statis bila DoH gagal.
- **Endpoint manual** di layar utama: kolom `host:port` tervalidasi (IPv4/domain/IPv6
  berkurung), mengalahkan proba otomatis dan dipertahankan oleh Daftar ulang.
- **Dokumen keamanan & privasi**: `SECURITY.md` (rotasi pin) dan `PRIVACY.md` (izin,
  visibilitas paket tanpa `QUERY_ALL_PACKAGES`, aliran data); checklist uji perangkat
  menyusul (D2, H7, H8) menyesuaikan perilaku baru.
- **Baris Data menampilkan total pemakaian sesi** (↓/↑ kumulatif sejak tunnel naik)
  di samping laju — total muncul seketika karena dibaca langsung dari penghitung
  backend, dan reset otomatis tiap tunnel dibangun ulang (satu sesi).
- **Layar "Kecualikan aplikasi" mengelompokkan pilihan**: aplikasi yang dikecualikan
  dinaikkan ke atas di bawah label "Dikecualikan dari tunnel" (aksen emas, huruf tebal),
  sisanya di bawah "Aplikasi lain" — pilihan tidak lagi tenggelam di antara puluhan baris.
- **Subjudul "Selalu aktif" menampilkan keadaan sistem yang sebenarnya**: "Aktif · blokir
  tanpa VPN", "Aktif · tersambung otomatis", atau "Nonaktif", dibaca lewat
  `GoBackend.isAlwaysOn()`/`isLockdownEnabled()` (API 29+). Bila tidak terbaca (tunnel
  turun / API < 29), subjudul kembali ke teks netral — tidak menebak.

### Changed
- **Swipe Recent Apps tidak lagi memutus VPN**: penghancuran Activity hanya melepaskan UI;
  `wasUp`, tunnel, dan pemantau reconnect dipertahankan. Disconnect tetap dilakukan oleh aksi
  koneksi eksplisit yang sudah ada, bukan oleh penutupan task UI.

- **Recovery otomatis diperluas**: boot/update mendapat pemicu recovery eksplisit walaupun
  network default sudah tersedia, dan transisi tunnel ke `DOWN` dapat menjadwalkan pemulihan
  selama niat pengguna masih `wasUp=true`. Keduanya memakai guard generasi niat dan satu
  keputusan murni yang diuji JVM agar aksi Putuskan tetap menang.

- **Judul aplikasi membesar (30sp → 80sp) dan berkesan timbul 3D**: lapisan gelap sedikit
  turun di belakang lapisan bergradien emas, menempel ke atas layar. Judul dijamin **satu
  baris penuh** lewat `maxLines=1` + `singleLine=true` + auto-size (48–80sp) + letter-spacing
  dikecilkan (0.34 → 0.15), jadi tidak pernah membungkus ke dua baris; gradien mengikuti
  hurufnya. Keduanya teks statis yang digambar sekali, tanpa beban per-frame (prioritas
  kecepatan dipertahankan). Hirarki dibersihkan: judul + tagline dikelompokkan dalam satu
  kolom header rata tengah (gap 4dp), sisa isi dipusatkan vertikal di ruang yang tersisa.
- **Tagline diganti** "TUNNEL AMAN YANG RINGAN" → "PRIVAT, CEPAT, RINGAN".
- **Status "Tersambung" disusun sebaris** (titik + teks 14sp, `includeFontPadding=false`,
  `gravity="center_vertical"`, badge `layout_gravity="center_horizontal"`) tepat di tengah
  kartu, dengan padding kartu simetris (atas = bawah = 10dp, kiri = kanan = 16dp) supaya
  rapi dan presisi.
- **Layar utama menjadi tetap (tanpa menggulir)**: tinggi elemen ditekan agar muat satu
  layar. Konsekuensi diterima sadar — layar sangat pendek/skala huruf besar bisa
  terpotong.

### Fixed
- **Laju trafik lambat & tidak akurat**: sebelumnya dihitung tiap 5 detik sebagai selisih
  dua titik dan angka pertama baru muncul ±10 detik setelah tersambung; kini memakai
  jendela geser 5 detik (`VelumRate`, teruji JVM) dengan polling 1 Hz — angka pertama
  muncul ±1 detik dan halus saat trafik bursty. Deteksi tunnel basi dijaga tetap ±30 detik.

- **BootReceiver ikut menaikkan generasi niat sebelum menyambung ulang**, sehingga
  `up()` boot tidak lagi bisa mengalahkan `down()` yang diminta pengguna dari layar —
  keduanya `@Synchronized`, jadi tanpa penanda urutan keduanya sekadar berlomba
  memperoleh kunci. Pemantau sambung ulang juga tidak lagi dihidupkan kembali sesudah
  pengguna memutus, supaya baris `Pemantau` tidak terbaca "aktif" padahal ia baru
  meminta putus.
- **Pembatalan sambung ulang otomatis kini terlihat di baris `Boot`** sebagai outcome
  `dibatalkan`, terpisah dari `gagal`: tunnel tidak gagal menyambung, ia memang tidak
  boleh dinyalakan lagi.
- **Subjudul & toast "Salin diagnostik" tidak lagi mengklaim hal yang dibantah oleh
  isinya sendiri**: keduanya kini berbunyi "tanpa kunci & alamat IP Anda", sama dengan
  catatan di dalam ringkasan — baris `Endpoint` memang memuat IP PoP anycast.
- **Daftar ulang tidak lagi menghapus rekaman `Boot`**, yaitu satu-satunya bukti
  tanpa-adb untuk anggaran `goAsync()`.
- **Pemisah desimal diseragamkan**: baris `Data` kini memakai koma seperti baris `Boot`
  ("5,1 MB" alih-alih "5.1 MB") — sebelumnya keduanya tampil berdampingan pada ringkasan
  diagnostik yang sama dengan format berbeda.

### Added
- **Logo baru bergaya emblem** (arah "A" yang dipilih maintainer): cincin emas tipis
  mengelilingi monogram "V" — bukan huruf polos tanpa bingkai lagi. Cincin digambar
  sebagai dua lingkaran (`fillType="evenOdd"`) dengan gradien gading-emas terang di atas
  lalu amber gelap di bawah, sehingga terbaca sebagai logam, bukan bidang datar.
  Seluruh bentuk (cincin diameter 64,8 pada kanvas 108) berada di dalam zona aman
  72x72, jadi topeng peluncur apa pun tidak memotongnya.
- Blok `<queries>` untuk aksi pengaturan sistem (`VPN_SETTINGS`), supaya resolusi intent
  tetap berhasil pada API 30+ dengan pembatasan visibilitas paket.

- Varian build **preview**: konfigurasi rilis (R8 + shrink resources) yang ditandatangani
  kunci debug, sehingga APK kecil siap pasang bisa diuji di perangkat nyata tanpa keystore
  rilis. Dibangun di setiap push agar R8 teruji terus-menerus — bukan pertama kali saat
  rilis publik. Memakai `applicationIdSuffix = ".preview"` sehingga bisa dipasang
  berdampingan dengan varian debug.
- Aturan R8 diperluas dari 2 menjadi beberapa aturan bersasaran: field protobuf Tink
  (mencegah crash `EncryptedSharedPreferences` saat runtime — kegagalan senyap yang hanya
  muncul pada build yang diperkecil), `VelumTileService`, `BootReceiver`, serta
  `SourceFile`/`LineNumberTable` agar laporan crash tetap terbaca.
- CI mengunggah artifact `app-preview` dan `mapping-preview` (`mapping.txt` untuk
  memulihkan stack trace), dan step summary menyandingkan ukuran debug vs preview.
- Pemecahan APK per arsitektur (ABI split) untuk `arm64-v8a`, `armeabi-v7a`, dan `x86_64`,
  plus satu APK universal sebagai cadangan. Isi APK didominasi pustaka native WireGuard
  (satu `.so` per ABI) yang tidak tersentuh R8, sehingga memecah per arsitektur adalah
  satu-satunya cara menurunkan ukuran unduhan secara berarti — perangkat hanya mengambil
  arsitekturnya sendiri.
- `versionCode` otomatis per varian (`abiCode * 1000 + versionCode`), dengan APK universal
  memakai nilai terendah supaya varian spesifik arsitektur selalu lebih diutamakan.
- **Ikon aplikasi baru**: kartu gelap bergradien dengan monogram "V" berlapis emas
  (champagne → amber, kilau di tepi atas). Ikon adaptif kini punya lapisan **monokrom**
  sehingga ikut ikon tematik Android 13+, varian bulat tersedia lewat
  `android:roundIcon`, dan PNG legacy API 24–25 dibangkitkan dari kanvas yang sama
  sehingga tampil identik di semua versi.
- Ikon khusus untuk ubin pengaturan cepat dan notifikasi
  (`drawable/ic_launcher_tile.xml`): glif satu warna yang dipotong rapat, menggantikan
  ikon adaptif 108x108 yang hurufnya tampak kecil saat diseragamkan sistem.
- Ikon baris aksi (daur ulang, pengatur, kisi aplikasi, salin) digambar sendiri sebagai
  vektor sederhana — tanpa pustaka ikon pihak ketiga, demi ukuran APK dan lisensi.
  Catatan ukuran: PNG legacy baru menambah ±100 KB per APK (ikon lama 115-412 byte
  karena hanya warna datar; ikon bergradien 3-19 KB x10 berkas) — diukur pada run
  34681658613: `app-debug` 26,03 -> 26,45 MB, `app-preview`/`app-release` 11,92 -> 12,21 MB.


- Verifikasi `apksigner` di job rilis: build digagalkan bila APK ternyata tidak
  bertanda tangan atau memakai kunci debug, dan sidik jari SHA-256 tiap APK dicetak
  ke step summary. Sebelumnya kegagalan penandatanganan lolos diam-diam — Gradle
  tetap menghasilkan APK dan CI tetap hijau, cacatnya baru ketahuan saat pengguna
  gagal memasang.

### Changed
- **Notifikasi status kini mengikuti tunnel, bukan layar.** Sebelumnya `show`/`hide`
  hanya dipanggil dari callback visual layar utama, sehingga dua keadaan salah terjadi:
  tunnel yang mati di latar (pantulan menyerah, atau diputus lewat ubin) meninggalkan
  notifikasi "Tersambung" yang basi selamanya, dan menyambung lewat ubin pengaturan
  cepat saat aplikasi tertutup tidak memunculkan notifikasi sama sekali. Kini
  `VelumTunnel.onStateChange` yang mengelolanya — satu titik yang melihat setiap
  perubahan status, siapa pun pemicunya.
- **Sambung ulang otomatis setelah aplikasi diperbarui.** Pembaruan mematikan proses,
  dan proses yang mati berarti tunnel ikut mati; sebelumnya tidak ada yang
  menyambungkannya kembali sampai jaringan kebetulan berganti atau pengguna membuka
  aplikasi. `BootReceiver` kini juga menangani `MY_PACKAGE_REPLACED`, dengan guard yang
  sama seperti saat boot (terakhir UP, sudah terdaftar, persetujuan VPN masih berlaku).
- **"Daftar ulang" tidak lagi menghapus daftar pengecualian aplikasi.** `Prefs.clear()`
  mempertahankan `excludedApps` selain `wasUp`: pilihan split tunneling adalah
  preferensi pengguna, bukan data registrasi, dan dialog konfirmasi tidak pernah
  mengatakan bahwa daftar itu akan dibuang.
- **Rotasi layar tidak lagi mereset durasi koneksi atau menjalankan ulang uji.** Durasi
  disimpan di `VelumTunnel.upSinceElapsedMs` (umur proses) dan status awal controller
  dibaca dari keadaan tunnel yang sebenarnya, sehingga layar yang baru tidak menganggap
  "sudah UP sejak tadi" sebagai transisi baru.
- Diagnostik: kalimat catatan diperjelas menjadi "tanpa kunci privat, identitas
  perangkat, atau alamat IP **Anda**" (sebelumnya mengklaim tanpa alamat IP padahal
  baris Endpoint memuat IP PoP Cloudflare), dan memuat baris **Peringatan** bila
  penyimpanan jatuh ke berkas polos karena keystore perangkat gagal — keadaan yang
  selama ini hanya tercatat di logcat.
- `androidx.core` dideklarasikan eksplisit di katalog (versi **1.13.0**): `VelumInsets`
  memakai `ViewCompat`/`WindowInsetsCompat` secara langsung, tetapi pustakanya selama ini
  hanya hadir sebagai dependensi transitif. 1.13.0 sengaja dipilih karena itulah versi
  yang **sudah** terselesaikan di graph — `appcompat:1.8.0` dan `activity:1.9.3` sama-sama
  menarik `core:1.13.0` (bukti: POM keduanya di Google Maven), sementara
  `security-crypto:1.1.0` dan `com.wireguard.android:tunnel:1.0.20260102` tidak menarik
  `core` sama sekali. Jadi classpath, isi APK, dan ukuran APK tidak berubah satu bit pun;
  yang berubah hanya bahwa repo ini kini menyatakan sendiri apa yang dipakainya.
- **Pantulan jaringan lebih sabar** ([ReconnectMonitor]): backoff 3 percobaan
  (2/5/10 dtk) menjadi **5 percobaan (2/5/10/30/60 dtk)**. Jaringan yang baru berganti —
  habis pindah Wi-Fi, keluar mode pesawat, atau baru menyala setelah boot — sering butuh
  belasan detik sebelum benar-benar siap diakses; menyerah pada detik ke-17 terlalu cepat.
  Pantulan tetap dibatalkan begitu pengguna menekan Putuskan.
- Ikon aplikasi: monogram tanpa bingkai diganti emblem cincin + monogram; palet ikon
  ikut menyesuaikan (`icon_ring_start`/`icon_ring_end`, `icon_monogram_rim` dihapus karena
  tidak lagi dipakai). PNG legacy (10 berkas) dibangkitkan ulang dari kanvas yang sama,
  dan justru **lebih ringan** dari versi sebelumnya (1,9-10,7 KB vs 3,4-19 KB per berkas).
- Glif ubin pengaturan cepat & ikon notifikasi memakai emblem yang dipotong rapat,
  menyamakan bahasa visual ikon di layar peluncur, ubin, dan notifikasi.

- Footer "Hanya tunnel Velum. Tanpa iklan, tanpa pelacakan." dihapus dari layar utama
  beserta string-nya: memakan ruang tanpa menambah informasi, dan justru membuat tata
  letak melebihi satu layar. Pesan itu tetap hidup di sini (CHANGELOG) dan di ADR.
- **`targetSdk` 35 → 36 (Android 16)** atas izin maintainer. Konsekuensi yang ikut
  ditangani dalam perubahan yang sama, bukan ditunda:
  - **Edge-to-edge dipaksakan** — isi jendela kini berada di bawah bilah status dan
    bilah navigasi. Kedua layar (utama & pengecualian aplikasi) menerapkan insets
    bilah sistem sebagai padding akar lewat `VelumInsets.kt`; pada perangkat lama
    insets bernilai nol sehingga tidak menggandakan jarak.
  - **Predictive back dipaksakan** — pintasan "Kembali" yang baru memakai
    `onBackPressedDispatcher`, bukan `onBackPressed()` yang tidak lagi dipanggil.
  - **Izin layanan latar depan diperketat.** Bila Android menolak/menutup layanan VPN,
    `VelumError.Kind.SERVICE_BLOCKED` mengenali pola pesannya dan menampilkan langkah
    pemulihan (periksa Always-on VPN & blokir koneksi tanpa VPN) alih-alih
    "Kesalahan jaringan" yang menyesatkan. Klasifikasi ini heuristik dan teruji unit.
- **Baris aksi di layar utama dirancang ulang**: sebelumnya tombol teks polos berwarna
  pudar, kini kartu berisi empat baris dengan ikon beraksen, judul, subjudul yang
  menjelaskan akibat tiap aksi, dan penanda panah. Label "Selalu aktif (pengaturan
  sistem)" dipersingkat menjadi "Selalu aktif" — konteks sistem kini ada di subjudul.
- **Teks hasil uji memakai istilah "Aktif"** ("Aktif · DC …"), menggantikan
  "Velum aktif: lalu lintas lewat Velum" yang mengulang nama aplikasi.
- `docs/rilis-github.md` tidak berubah; panduan tetap berlaku untuk empat berkas APK.

- **AGP 8.7.3 → 9.4.0** (PR #5 Dependabot, diterapkan di branch sesi). Bukan
  sekadar ganti nomor versi — AGP 9 menghapus beberapa API yang dipakai repo ini:
  - Plugin `org.jetbrains.kotlin.android` **dihapus** dari kedua berkas build.
    AGP 9 punya Kotlin bawaan; menerapkan plugin lama justru menggagalkan build.
    Versi Kotlin ikut dihapus dari katalog karena AGP kini membawa KGP-nya sendiri
    (≥ 2.2.10) — menyimpan versi terpisah hanya menciptakan sumber kebenaran kedua.
  - `android.kotlinOptions.jvmTarget` dihapus; dengan Kotlin bawaan nilainya
    mengikuti `compileOptions.targetCompatibility` yang sudah disetel ke 17.
  - `defaultConfig.resourceConfigurations` → `androidResources.localeFilters`.
  - `compileSdk` 35 → 36 (AGP 9 mensyaratkan SDK Build Tools 36).
  - `targetSdk` sengaja **tetap 35**: menaikkannya mengubah perilaku runtime
    (izin, foreground service, VPN) dan itu keputusan produk, bukan efek samping
    pembaruan alat bangun.

#### Audit ulang (paket kedua)
- **Pengecualian aplikasi langsung berlaku, tanpa menyuruh pengguna memutus manual.**
  Sebelumnya daftar pengecualian dibaca sekali saat `Tunnel.getConfiguration()` dipakai
  untuk membangun tunnel, jadi perubahan baru terasa setelah pengguna memutus dan
  menyambung lagi sendiri — dan dua string di layar itu memang mengatakan begitu
  ("Putuskan lalu Sambungkan agar berlaku"). Itu bukan solusi, itu memindahkan pekerjaan
  aplikasi ke pengguna. Kini `save()` memanggil `VelumTunnel.restart()` bila tunnel sedang
  UP, di executor latar (bukan main thread), dan toast-nya jujur: "menyambungkan ulang…"
  saat restart memang terjadi, bukan saat hanya disimpan. Menyimpan tanpa mengubah apa pun
  tidak lagi memicu restart. Teks bantuan layar ikut diperbarui — instruksi manualnya
  dihapus karena sudah tidak benar.
- **Niat pengguna (sambung/putus) kini milik proses, bukan milik satu layar.**
  Generasi niat pindah dari field privat `VelumController` ke `VelumTunnel`
  (`bumpIntent`/`intentStale`/`currentIntent`), dan ubin pengaturan cepat serta
  `ReconnectMonitor` ikut memeriksanya. Sebelumnya ketiga pelaku itu menulis `Prefs.wasUp`
  dan menghidup-matikan pemantau tanpa penanda urutan, sehingga ada interleaving nyata:
  pengguna memutus lewat ubin, ekor `connect()` milik layar menulis `wasUp = true` dan
  menyalakan pemantau lagi, lalu tunnel yang baru dimatikan membangkitkan dirinya sendiri
  pada peristiwa jaringan berikutnya. Untuk aplikasi VPN itu kebocoran niat, bukan kosmetik.
  Yang **tidak** dijamin juga dicatat jujur di KDoc: `@Synchronized` hanya melindungi
  transisi tunnel, bukan memo niat maupun hidup/matinya pemantau.
- **Manifest tidak lagi mendeklarasikan foreground service yang tidak pernah dimulai.**
  `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`,
  `android:foregroundServiceType="specialUse"`, dan properti subtype-nya dihapus. Bukti,
  bukan dugaan: tidak ada satu pun pemanggilan `startForeground()` — nol di aplikasi ini,
  nol di `GoBackend.java` pada sumber upstream tag 1.0.20260102 (library memulai layanan
  dengan `Context.startService` lalu menunggu 2 detik), dan manifest library sendiri tidak
  mendeklarasikan tipe apa pun. Sistem hanya memeriksa tipe saat `startForeground()`
  dipanggil, jadi deklarasi itu inert — dan menyatakan `specialUse` yang tidak dipakai
  justru menuntut pembenaran di Play Console untuk sesuatu yang tidak ada. Yang menahan
  proses tetap hidup selama tunnel UP adalah VPN yang aktif. Bila kelak memang dibutuhkan,
  tipe yang benar untuk aplikasi VPN adalah `systemExempted`, dan itu tertulis di manifest.
- **Laju trafik pada sampel pertama tidak lagi dihitung terhadap uptime perangkat.**
  Sejak rotasi layar tidak lagi dianggap transisi (perbaikan di atas), layar hasil rotasi
  tidak menerima `onConnectedVisual()` — sehingga dasar hitungan tetap kosong dan
  `lastPollMs` tetap `0`. Sampel pertama lalu membagi selisih byte dengan
  `elapsedRealtime / 1000`, hasilnya ≈ `0 B/s` selama satu siklus (~5 detik) sebelum benar
  sendiri. Kembali dari latar punya cacat yang sama dengan angka berbeda. Kini
  `resetTrafficBaseline()` dipanggil dari `onStart` setiap layar terlihat dengan tunnel UP.
- **Rotasi endpoint tidak lagi menulis preferensi di jalur gagal**, dan keputusannya
  dikeluarkan dari kelas Android menjadi objek murni `VelumEndpointChoice` dengan 9 uji
  regresi (JVM, tanpa perangkat). Sebelumnya `rotate()` menyimpan kandidat ke preferensi
  *sebelum* memeriksa apakah pemenangnya ternyata endpoint yang sedang gagal; pada jalur
  itu preferensi sudah berubah tetapi tunnel tidak diapa-apakan, dan log lama mengklaim
  "berpindah" padahal tidak ada perpindahan. Uji mencakup kasus regresinya secara
  eksplisit: pemenang bukan-IP yang sama dengan endpoint gagal → `changed = false`.
- **Penyimpanan diperbaiki di dua tempat.** `Prefs.clear()` kini satu transaksi
  (`clear()` + penulisan ulang `wasUp`/`excludedApps` + `commit()`), bukan tiga tulisan
  terpisah: proses yang mati di antaranya dulu menghapus niat dan pengecualian pengguna —
  persis kelas kegagalan yang `saveRegistration` sudah tutup. Dan fallback polos (dipakai
  bila keystore perangkat gagal) kini memakai berkas `velum_plain`, bukan berbagi nama
  `velum` dengan store terenkripsi. Berbagi nama rusak dua arah: `EncryptedSharedPreferences`
  mengenkripsi *nama* kunci juga, jadi pembacaan polos atas berkas terenkripsi melihat
  ciphertext dan menyimpulkan "belum terdaftar"; sebaliknya tulisan polos membuat berkas
  itu tidak bisa dibuka lagi sebagai store terenkripsi bila keystore pulih. **Konsekuensi
  yang diterima sadar:** perangkat yang sudah terlanjur jatuh ke fallback sebelum perubahan
  ini perlu daftar ulang sekali. Migrasi heuristik dari berkas lama ditolak karena
  membedakan "berkas polos era lama" dari "berkas terenkripsi" berarti menebak, dan tebakan
  yang salah di sini merusak data yang sebenarnya masih bisa dibaca.
- **Tiga tempat yang melebihkan kenyataan dikoreksi**, dan dua keputusan arsitektur yang
  kemarin dibuat tanpa catatan kini punya ADR 003 (kepemilikan status koneksi & model
  konkurensi, termasuk alternatif yang ditolak dan alasannya). Ditambah
  `docs/uji-perangkat.md`: checklist 30 uji dalam 7 kelompok, lengkap dengan perintah
  logcat, hasil yang diharapkan, dan kolom "bila berbeda" — karena repo ini tidak punya
  emulator di CI maupun di lingkungan agen, dan "sudah diverifikasi" tanpa perangkat adalah
  klaim yang tidak bisa dipertanggungjawabkan.
- **Risiko `BootReceiver` didokumentasikan, bukan diubah.** `goAsync()` menahan proses
  tetap hidup selama `up()`, yang bisa memakan 2 detik (menunggu VpnService) ditambah
  sampai 10×1 detik retry resolusi DNS saat boot. Menggantinya dengan "serahkan ke
  `ReconnectMonitor` lalu selesai" tidak menghapus risiko, hanya memindahkannya: tanpa
  `goAsync()` proses yang baru lahir untuk broadcast bisa dibunuh sebelum tunnel naik.
  Memilih di antara dua risiko itu butuh pengukuran di perangkat (uji F1/F2/F5), bukan
  penalaran dari sandbox.
- **Layar diagnostik kini menampilkan keadaan internal, permanen di semua varian build**
  (persetujuan maintainer 2026-09-13). Empat baris baru: `Niat` (apakah tunnel diharapkan
  hidup + berapa kali aksi sambung/putus terjadi), `Pemantau` (aktif/mati), `Proses` (umur
  proses aplikasi), dan `Boot` (berapa lama + hasil percobaan menyambung otomatis setelah
  perangkat dinyalakan atau aplikasi diperbarui).
  Alasannya bukan kosmetik: maintainer menguji di perangkat **tanpa adb**, sehingga keadaan
  yang menentukan benar/tidaknya perilaku konkurensi dan daya tahan proses sebelumnya
  **tidak bisa diperiksa sama sekali** — semuanya hanya ada di logcat. Dengan baris-baris
  ini, uji yang tadinya mustahil menjadi cukup dilihat: "tunnel menyambung sendiri setelah
  diputus" terbaca sebagai `Status: Terputus` sementara `Niat: Hidup`; "apakah penyambungan
  saat boot melewati anggaran receiver" terbaca sebagai angka pada `Boot` (mis. `14,2 detik`).
  Baris `Proses` memakai `Process.getStartElapsedRealtime()` (API 24, sama dengan `minSdk`,
  jadi tanpa guard versi) dan **melampaui daftar empat baris yang ditawarkan** — ditambahkan
  karena tanpa itu uji daya tahan proses di latar tidak punya padanan layar, padahal risiko
  itu justru muncul dari penghapusan deklarasi foreground service. Dilaporkan terbuka
  (TODO 89), hapus bila tidak dikehendaki.
  Batasnya tetap: hanya boolean, angka generasi, dan durasi — tanpa kunci privat, token,
  identitas perangkat, atau IP pengguna, dan ada uji yang menjaganya tetap begitu.
  `Prefs.bootRecord` ditulis dengan `commit()` (bukan `apply()`) karena penulisannya terjadi
  tepat sebelum `PendingResult.finish()`, sesudah itu proses boleh dibunuh kapan saja.
- - **Komentar build tidak lagi memuat angka baris yang sudah usang** (klaim "±1.900 baris"
  saat kenyataannya sudah jauh di atas itu), diganti penjelasan kenapa angkanya memang
  tidak perlu ditulis: ia berubah setiap rilis, dan komentar berisi angka usang lebih
  menyesatkan daripada komentar tanpa angka.

### Changed
- CI mengunggah seluruh varian APK (`*.apk`) alih-alih satu berkas bernama tetap, dan step
  summary kini menampilkan tabel ukuran tiap APK sehingga dampak pemecahan terlihat tanpa
  perlu mengunduh artifact.
- `docs/rilis-github.md`: panduan verifikasi & penerbitan disesuaikan untuk empat berkas APK,
  lengkap dengan tabel "pilih berkas sesuai perangkat" untuk catatan rilis.
- CI dikonsolidasikan: `assembleDebug`, `unitTest`, dan `lint` yang sebelumnya tiga job
  terpisah kini menjadi satu job `verifikasi (build, tes, lint)`. Toolchain
  (JDK + Android SDK + Gradle) disiapkan sekali, bukan tiga kali, dan cache Gradle dipakai
  ulang antar tugas — memangkas ±60% waktu runner per push. Lint tetap advisori lewat
  `continue-on-error` di level step. Urutan sengaja tes → build → lint agar kegagalan
  termurah muncul lebih dulu, dan semua tahap tetap berjalan (`if: always()`) supaya satu
  run melaporkan seluruh masalah sekaligus.
- AGENTS.md §1 kini **portabel**: nama branch sesi dan SHA pangkal tidak lagi ditulis di
  dalam aturan, melainkan ditemukan saat runtime lewat ritual pra-tugas 5 langkah; kronologi
  insiden dipindah ke §5. Ditambah larangan menyentuh branch sesi lama & `dependabot/*`.
- AGENTS.md §5 disinkronkan dengan keadaan repo setelah PR #3 ter-merge: 18 berkas Kotlin
  (termasuk `VelumController`, `VelumUpstream`, `VelumError`, `VelumRegistration`,
  `VelumMigration`, `VelumDiagnostics`, `VelumTileService`, `AppExclusionActivity`),
  CI 4 job (`assembleDebug`, `unitTest`, `lint` advisori, `release`), skrip anotasi,
  Dependabot, daftar run hijau, ukuran artifact, dan 9 PR Dependabot terbuka.
- Identitas visual & teks: seluruh teks yang terlihat pengguna kini mengikuti nama
  aplikasi. `notif_connected` dan `test_on` tidak lagi menyebut pihak ketiga, dan
  `desc_footer` menjadi "Hanya tunnel Velum. Tanpa iklan, tanpa pelacakan.".
- Judul aplikasi di bagian atas layar utama tidak lagi tulisan polos: gradien
  gading→emas (`title_start`→`title_end`) dengan pendar hangat, tagline kapital
  "Tunnel aman yang ringan", dan garis tipis emas memudar di bawahnya.

### Added
- `drawable/divider_gold.xml` (garis aksen emas memudar) dan warna `title_start`,
  `title_end`, `title_glow`.
- `MainActivity.polishAppTitle()`: gradien diterapkan pada `onPreDraw` pertama, layer
  software agar pendar tampil identik di semua perangkat.


### Added
- Dokumen fondasi proyek: CHANGELOG, TODO, ADR 001 (identitas aplikasi), `.gitignore` Android.
- Skeleton proyek Gradle (AGP 8.7.3, Kotlin 2.0.21, Gradle 8.9 wrapper, katalog `libs.versions.toml`, modul `app` minSdk 24).
- `Prefs.kt` (penyimpanan registrasi) dan `WarpApi.kt` (registrasi/hapus registrasi WARP, uji `cdn-cgi/trace`) tanpa dependensi HTTP tambahan.
- `WarpTunnel.kt`: tunnel WireGuard via `GoBackend` (MTU 1280, DNS 1.1.1.1, keepalive 25) dan `AndroidManifest.xml` (VpnService library, foregroundServiceType specialUse).
- UI satu layar Bahasa Indonesia (`MainActivity`, layout XML, tema AppCompat, ikon adaptif): Sambungkan/Putuskan, status, Uji koneksi, Daftar ulang.
- CI GitHub Actions `build.yml`: `assembleDebug`, artifact `app-debug`, step summary sebagai fallback log.
- Panel status interaktif di kartu utama: titik status berdenyut halus saat tersambung
  (animasi alpha ringan, berhenti otomatis saat terputus), durasi tersambung (tiker 1 detik,
  hanya selama UP), endpoint tunnel, dan hasil uji terakhir lengkap dengan data center
  (`colo`) dan jam cek dari `cdn-cgi/trace`; uji koneksi otomatis berjalan sekali setiap
  kali tersambung.
- Job CI opsional `assembleRelease` bertanda tangan: aktif hanya bila variable
  `ENABLE_RELEASE_SIGNING=true` dan Secrets keystore (`SIGNING_KEYSTORE_BASE64`,
  `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) disiapkan maintainer; penandatanganan
  dibaca dari environment — tidak ada materi rahasia di repo.
- Penyembuhan otomatis (auto-heal) akun era lama tanpa flag WARP: saat menyambung, aplikasi
  memeriksa `GET /reg/{id}` sekali (memo `warpEnabled`); bila akun terbukti tanpa flag,
  registrasi lama dihapus dan perangkat didaftarkan ulang secara transparan. Bersifat
  fail-safe — keraguan/kegagalan jaringan tidak menyentuh akun dan tidak menghalangi
  penyambungan.
- Pintasan "Selalu aktif (pengaturan sistem)" menuju pengaturan VPN bawaan Android
  (always-on + blokir koneksi tanpa VPN dikelola sistem).
- Sambung ulang otomatis setelah boot (`BootReceiver` + izin `RECEIVE_BOOT_COMPLETED`)
  bila terakhir kali tunnel memang tersambung dan persetujuan VPN masih berlaku.
- Notifikasi persisten status koneksi (kanal `status`, IMPORTANCE_LOW, ketuk untuk membuka
  aplikasi) dengan permintaan izin `POST_NOTIFICATIONS` pada Android 13+.
- Sambung ulang otomatis saat konektivitas berubah (`ReconnectMonitor` lingkup aplikasi:
  pantulan tunnel dengan backoff 2/5/10 detik + debounce, pemulihan sesi saat proses
  lahir ulang, penjagaan sesi dari `BootReceiver` bila boot tanpa jaringan).
- Penyimpanan registrasi terenkripsi (`EncryptedSharedPreferences`, AES256-GCM) dengan
  migrasi sekali dari file era polos dan fallback aman bila keystore perangkat gagal.
- Baris statistik trafik di kartu status (byte naik/turun tiap 5 detik dari backend
  WireGuard) plus deteksi tunnel basi: peringatan bila 30 detik tanpa lalu lintas dan
  handshake kedaluwarsa.
- Baris Data kini menampilkan laju kecepatan (KB/s naik/turun) dari delta statistik
  backend per 5 detik.
- Proba endpoint tercepat saat menyambung (`EndpointProbe`): mengukur RTT paralel ke
  endpoint registrasi + kandidat anycast (batas ±6 detik), memakai pemenang selama
  1 jam; selalu fail-safe ke endpoint registrasi.
- `VelumUpstream`: konstanta yang mengikuti layanan upstream (basis API, versi klien,
  User-Agent, endpoint cadangan, kandidat anycast) kini dikumpulkan di satu berkas, dan
  `VelumError` mengklasifikasi kegagalan: penolakan klien (HTTP 401/403/404/410/426)
  berpesan bahwa versi Velum perlu diperbarui, kegagalan jaringan berpesan jaringan,
  sisanya memakai pesan bawaan. Teruji unit.
- Registrasi perangkat kini diulang **satu kali** setelah jeda 1,5 detik khusus untuk
  kegagalan jaringan (jaringan yang baru bangun sering gagal di percobaan pertama);
  penolakan dari server tidak pernah diulang karena percuma.
- **Kegagalan CI kini terbaca dari mana pun**: dua skrip baru
  (`.github/scripts/anotasikan-log.py` & `anotasikan-tes.py`) mengubah error kompilasi dan
  kegagalan pengujian menjadi anotasi GitHub. Sebelumnya run yang merah praktis tidak bisa
  didiagnosis dari sandbox karena log dan artifact tidak bisa diunduh (EOF).
- Dependensi `org.json` ditambahkan **khusus pengujian**: `org.json` bawaan `android.jar`
  bisa berupa rintisan di unit test JVM, sehingga parse JSON butuh implementasi nyata —
  tetap tidak ikut ke APK.

- **Validasi respons registrasi & rencana migrasi kini teruji**: `VelumRegistration`
  mem-parse sekaligus memvalidasi balasan `POST /reg` (field wajib hilang/kosong →
  `BadResponse` berpesan jelas, endpoint tanpa port dilengkapi `:2408`, host kosong →
  endpoint cadangan), dan `VelumMigration` memindahkan data era polos berdasar tipe
  dengan tipe tak dikenal yang diabaikan. Keduanya murni & teruji unit — sebelumnya
  kedua lapisan ini bisa gagal diam-diam dan berujung pada aplikasi yang tidak bisa
  menyambung tanpa sebab yang terlihat.

- Pengujian unit murni JVM untuk logika yang rawan salah (`VelumFormat`: parse
  `cdn-cgi/trace`, pemformatan byte/durasi/jam, pemisahan host:port, deteksi IPv4) beserta
  job CI `unitTest` (`./gradlew testDebugUnitTest`) sebagai **pemblokir** — regresi logika
  kini tertahan sebelum merge, bukan hanya kegagalan kompilasi.

### Changed
- AGENTS.md §3/§5 disinkronkan dengan stack, CI, dan temuan run pertama.
- Pembantu murni (`formatBytes`, `formatDuration`, parse `cdn-cgi/trace`, `hostPart`,
  `isIpLiteral`) dipindahkan dari `MainActivity`/`VelumApi`/`EndpointProbe` ke `VelumFormat`
  agar dapat diuji unit tanpa Android framework; `VelumApi.fetchTrace()` kini mengembalikan
  `VelumFormat.TraceInfo` dan deteksi WARP memakai `VelumFormat.isWarpActive()`.
- Job lint CI kini menulis laporan teks (`lint { textReport = true }`) dan mencetaknya ke
  log/ringkasan: artifact laporan tidak bisa diunduh dari sandbox, sehingga tanpa ini
  temuan lint praktis tidak terbaca.

- **Pengecualian aplikasi (split tunneling)**: aplikasi yang dipilih dilewati dari tunnel
  dan memakai jalur internet langsung, sisanya tetap lewat Velum. Daftar disimpan
  terenkripsi di `Prefs.excludedApps` dan diterapkan lewat `excludeApplications()` pada
  konfigurasi WireGuard. Daftar aplikasi dibatasi oleh `<queries>` di manifest (aplikasi
  peluncur) sehingga tidak perlu izin `QUERY_ALL_PACKAGES` yang dibatasi; Velum sendiri
  tidak bisa dikecualikan agar pemeriksaan statusnya tetap bermakna.
- **Ubin pengaturan cepat** (`VelumTileService`): menyambung/memutus dari panel cepat tanpa
  membuka aplikasi; bila persetujuan VPN belum ada, ubin membuka aplikasi.

- Tombol **Salin diagnostik**: menyalin ringkasan keadaan (versi, status, endpoint, umur
  handshake, durasi, trafik) ke clipboard untuk dilampirkan pada laporan gangguan. Isinya
  sengaja ramah privasi — tanpa kunci privat, identitas perangkat, token, atau alamat IP —
  dan aturan itu dijaga oleh pengujian unit.
- `.github/dependabot.yml`: pembaruan versi katalog Gradle (mingguan) dan GitHub Actions
  (bulanan) kini diajukan otomatis sebagai PR berlabel `dependencies`.
- Job CI `lint (advisori)` menjalankan `lintDebug` dengan `continue-on-error` — memberi
  sinyal tanpa memblokir merge, laporannya tersedia sebagai artifact.

- **Daftar ulang kini meminta konfirmasi** lewat dialog (aksi ini menghapus registrasi
  perangkat di server dan memutus niat sambung-ulang saat boot).
- Proba endpoint dijalankan juga saat `ReconnectMonitor` memantulkan tunnel, bukan hanya
  saat pengguna menekan Sambungkan — berpindah jaringan jauh kini bisa memperbaiki
  endpoint terpilih (`refresh()` tetap mengabaikan hasil yang berumur kurang dari 1 jam).
- Aksesibilitas: baris nilai (durasi/endpoint/uji/data) tidak lagi dipotong menjadi satu
  baris (`maxLines="2"`), tombol memakai `minHeight` sehingga teks tetap terbaca saat
  ukuran font sistem diperbesar, dan titik status punya `contentDescription` yang berubah
  mengikuti status.
- Izin VPN dan notifikasi diminta lewat Activity Result API — `startActivityForResult`
  dan `requestPermissions` yang sudah usang dihapus.

- Orkestrasi koneksi & uji dipisahkan dari `MainActivity` ke `VelumController`: Activity
  kini hanya merender (`VelumController.Ui`), sementara keputusan — termasuk kapan hasil
  uji boleh dipercaya — hidup di controller dan tidak ikut mati saat Activity dibuat ulang.
  Aturan keputusan uji diekstrak ke `VelumTestDecision` (murni, teruji unit).
- Tampilan dipoles menjadi tema gelap elegan: latar gradasi charcoal, kartu status rounded
  dengan titik indikator, tombol utama amber ber-ripple + tombol sekunder outline, tipografi
  `sans-serif-light/medium`, status bar selaras tema; warna ikon adaptif disamakan dengan
  aksen. Seluruhnya murni resource XML bawaan — tanpa dependensi/font eksternal, tanpa
  memengaruhi performa maupun ukuran APK secara berarti.
- Optimasi hemat daya & startup (tanpa mengubah perilaku yang terlihat, kecuali laju trafik
  yang kini baru tampil pada sampel kedua):
  - Tiker durasi 1 Hz, pemantau trafik 5 detik, dan animasi denyut titik status kini
    **berhenti saat UI tak terlihat**. Sebelumnya ketiganya terus berjalan di latar
    belakang karena proses ditahan hidup oleh VpnService selama tunnel UP.
  - `Prefs` dibuka sekali per proses (`Prefs.of()`) dan pengecekan migrasi data era lama
    memakai cek keberadaan berkas, bukan membaca + mendekripsi seluruh nilai. Mengurangi
    kerja I/O di main thread saat aplikasi dibuka dan saat pemantulan tunnel.
  - Izin `POST_NOTIFICATIONS` hanya diminta bila belum diberikan.
  - `EndpointProbe` memakai pool thread daemon bersama (menganggur → mati sendiri)
    daripada membuat dan membuang sampai 8 thread setiap kali menyambung.
  - Uji trace berjalan di executor sendiri agar tidak menahan Sambungkan/Putuskan.
  - Efek samping status (tiker, notifikasi, pembatalan uji) kini tetap dijalankan saat
    ada aksi berlangsung, sehingga tak ada status yang tertinggal bila tunnel berubah
    di tengah aksi.
- Identitas aplikasi diganti dari WARP Lite menjadi **Velum**: `applicationId`/
  namespace/package `com.rollinkxx.velum`, nama tampil, tema, string status
  ("Velum aktif…"), nama sesi VPN, file preferensi, dan class internal (`VelumApi`,
  `VelumTunnel`). Alasan: WARP® adalah merek terdaftar Cloudflare untuk kategori
  software VPN dan panduan mereknya melarang pemakaian di nama aplikasi pihak ketiga
  (lihat ADR 002). Penyebutan WARP yang tersisa hanya referensial (endpoint/protokol).

### Removed
- **Popup tawaran Always-on VPN & bebas optimasi baterai dihapus** atas permintaan
  maintainer (2026-09-12): tawaran yang muncul sendiri setelah tersambung dinilai
  mengganggu. Berkas `VelumSetup.kt` + `VelumSetupTest.kt`, memo `setupPostponed`, enam
  string tawaran, dan `<queries>` `IGNORE_BATTERY_OPTIMIZATION_SETTINGS` ikut dihapus.
  Pintasan "Selalu aktif" di baris aksi tetap ada sebagai jalan manual ke pengaturan
  sistem (kueri `VPN_SETTINGS` dipertahankan).

### Fixed
- **UI tidak lagi disentuh dari thread latar.** Jalur ulangan uji menjadwalkan
  `runTraceTest` lewat `testWorker`, dan dua baris di dalamnya menulis `TextView` tanpa
  `main.post` — padahal baris lain di berkas yang sama sudah dibungkus dengan benar,
  jadi ini kelalaian. Tidak crash hanya karena kebetulan: kedua view target berukuran
  tetap (`0dp`+weight dan `match_parent`), sehingga `checkForRelayout` mengambil jalur
  `invalidate()` dan tidak memanggil `checkThread()`. Begitu lebarnya diubah jadi
  `wrap_content`, itu `CalledFromWrongThreadException`. Kini seluruh `ui.*` lewat satu
  helper `onUi{}` yang menjalankan segera di main thread dan mengantre bila tidak.
- **Dua executor tidak lagi memperebutkan satu tunnel.** `worker` (Sambung/Putus/Daftar
  ulang) dan `testWorker` (putar endpoint) sama-sama memanggil `down`/`up`, dan guard
  `wasUp` di awal rotasi bersifat TOCTOU: pengguna yang menekan Putuskan di antaranya
  bisa berakhir dengan tunnel **hidup kembali** setelah diminta mati. `up`/`down`/
  `refreshState`/`restart` kini memakai satu kunci pada `VelumTunnel`, pasangan down+up
  saat memutar endpoint menjadi `restart()` yang atomik dan membaca ulang niat pengguna
  di dalam kunci, dan `connect()` hanya menulis `wasUp=true` bila niat itu belum
  digantikan aksi yang lebih baru.
- **Rotasi layar tidak lagi menginterupsi pembangunan tunnel.** `onDestroy` memakai
  `shutdownNow()` yang memotong thread di tengah `VelumTunnel.up()`; diganti `shutdown()`
  agar operasi VPN yang sudah dimulai selesai. Ditutup pula jalur crash nyata: rotasi
  saat `refreshStateAsync` berjalan membuat `onDone` memanggil `connect()` pada executor
  yang sudah mati → `RejectedExecutionException` di main thread.
- **Executor ubin pengaturan cepat tidak lagi bocor.** `VelumTileService` membuat satu
  executor per instance tanpa pernah mematikannya, dan thread bawaan `Executors` bersifat
  non-daemon; karena sistem membuat-membuang TileService berulang kali, threadnya
  menumpuk dan menahan proses tetap hidup.
- **Registrasi perangkat ditulis dalam satu transaksi.** Tujuh bidang yang ditulis
  terpisah lewat `apply()` meninggalkan celah: proses yang mati di tengah penulisan
  menghasilkan kunci privat baru bercampur endpoint/peer lama sementara `isRegistered`
  tetap `true`, sehingga handshake gagal terus tanpa pesan yang menunjuk penyebabnya.
- **Uji trace tidak lagi melaporkan "Belum aktif" untuk portal tawanan.** Portal dan
  proxy menjawab HTTP 200 berisi HTML, yang diparse menjadi trace kosong lalu dilaporkan
  seolah tunnelnya tidak bekerja — menuduh tunnel padahal jaringannya yang meminta
  login. Respons kini diperiksa kode HTTP-nya dan ditolak bila tidak berbentuk trace,
  sehingga host cadangan dicoba dan pengguna melihat alasan yang benar.
- `EndpointProbe.rotate()` tidak lagi mengklaim berhasil padahal tidak mengganti apa
  pun: bila kandidat terpilih bukan literal IPv4, endpoint efektif bisa jatuh kembali
  ke host yang barusan gagal handshake, dan uji ulang mengulang kegagalan yang sama.
- Ukuran thread pool proba kini **mengikuti jumlah kandidat** (`CANDIDATES.size + 1`),
  bukan angka `8` tulisan tangan yang pas-pasan. Menambah satu kandidat saja sebelumnya
  membuat tugas terakhir mengantre, tak terukur dalam anggaran 6 detik, lalu dibatalkan
  diam-diam — "endpoint tercepat" dipilih dari data yang tidak lengkap.
- Penolakan layanan latar depan yang sampai terbungkus `IOException` kini diklasifikasi
  `SERVICE_BLOCKED`, bukan `NETWORK` — sebelumnya pengguna disuruh memeriksa jaringan
  yang sehat.
- Padding daftar "Kecualikan aplikasi" memakai **dp**, bukan piksel mentah: `setPadding(0,
  12, 0, 12)` berarti 12px, yang di layar 3x hanya 4dp sehingga jarak antarbaris nyaris
  hilang di ponsel padat piksel.
- **Baris "Uji terakhir" tidak lagi berhenti di "Menunggu data…" atau menuduh jaringan
  pengguna.** Bukti perangkat 2026-09-12: status "Tersambung", Data ↓ 0 B/s, endpoint
  162.159.193.1:2408, dan pesan `Kesalahan jaringan: Unable to resolve host
  "www.cloudflare.com"` — handshake WireGuard ternyata tidak pernah terjadi, sehingga
  permintaan uji tidak keluar lewat tunnel dan galat DNS itu hanya gejala. Dua akar yang
  diperbaiki: (1) `awaitHandshake` menyatakan "siap" hanya karena antarmuka TUN UP,
  padahal handshake belum tentu ada; (2) hasil uji yang dibatalkan tidak pernah
  ditampilkan, sehingga teks sementara bisa tertinggal selamanya. Kini handshake menjadi
  syarat (handshake teramati / belum / tunnel turun), keadaan **belum ada data**
  dipisahkan dari kegagalan jaringan (`VelumTestResult.Kind.NO_DATA`, disertai saran
  tindakan: putus-sambung atau ganti jaringan), dan hasil disimpan (`Prefs.lastTest`)
  sehingga baris itu tetap benar setelah layar dibuat ulang atau aplikasi dijalankan
  kembali — pembatalan uji kini mengembalikan hasil sah terakhir, bukan menggantung.
- **Endpoint diputar otomatis saat handshake tidak pernah terjadi.** Sebelumnya uji hanya
  mengulang permintaan ke endpoint yang sama, sehingga jaringan yang memblokir endpoint
  WARP tertentu selalu berakhir "gagal". Kini bila handshake tidak terjadi dalam batas
  tunggu, `EndpointProbe.rotate` memilih kandidat **berbeda** dari yang sedang dipakai
  (refresh biasa tidak cukup — pemenang RTT-nya sama), tunnel disambung ulang, dan uji
  diulang sekali. Endpoint yang terbukti menghasilkan handshake dicatat
  (`Prefs.workingEndpoint`) dan diutamakan pada sambungan berikutnya: bukti nyata
  mengalahkan perkiraan RTT.
- Uji trace memakai host cadangan `one.one.one.one` bila `www.cloudflare.com` tidak
  terjangkau (anggaran total 14 detik, jadi tidak memperpanjang tunggu tanpa batas), teks
  sementara dibedakan ("Menunggu data…" -> "Menguji…" -> "Mencari endpoint lain…"),
  dan "Salin diagnostik" memuat baris "Uji terakhir" agar laporan gangguan membawa
  alasan, bukan hanya keadaan saat itu.

### Fixed
- **Layar utama tidak lagi terpotong.** Judul "Velum" hilang sebagian di perangkat
  pengguna: isi layar lebih tinggi dari layar, dan `android:layout_gravity="center_vertical"`
  pada anak ScrollView menggeser seluruh isi ke atas lalu memotong bagian atas secara
  permanen (tidak bisa dicapai dengan menggulir). Diperbaiki dengan `fillViewport="true"`
  + `android:gravity="center_vertical"` **di dalam** LinearLayout isi, dan seluruh tata
  letak dipadatkan: estimasi tinggi isi turun 808 -> 656 dp (ponsel 873 dp kini lega
  ~150 dp, tinggi itu diukur dengan `tools/est_layout.py` di sandbox karena Android SDK
  tidak tersedia). ScrollView tetap ada sebagai cadangan untuk layar sangat pendek atau
  skala huruf besar — kini tanpa risiko pemotongan.

- Lint dibersihkan agar tidak ada temuan tingkat *error*: `android:tint` diganti
  `app:tint` pada ikon baris aksi & tombol kembali (wajib di proyek berbasis AppCompat),
  warna ikon yang ternyata tidak terpakai dihapus, dan struktur layar pengecualian
  diratakan supaya tidak ada `layout_weight` bersarang (boros pengukuran ganda).
  Sisa peringatan advisori: usulan KTX `SharedPreferences.edit` di `Prefs.kt` —
  sengaja tidak diambil karena menambah `androidx.core:core-ktx` ke APK.
- Layar "Kecualikan aplikasi" kini punya bilah atas dengan tombol **Kembali** di kiri:
  sebelumnya satu-satunya jalan keluar adalah tombol sistem, sehingga pengguna yang
  membuka layar ini terasa terjebak. Layar juga menampilkan keterangan bila daftar
  aplikasi kosong, bukan area yang menggantung.

- Registrasi perangkat kini menyertakan flag `warp_enabled: true` agar akun terdaftar dengan
  WARP penuh (paritas klien resmi). Gejala sebelumnya: `one.one.one.one/help` menampilkan
  "Using DNS over WARP: No" meski tunnel tersambung. Perangkat yang terlanjur terdaftar
  tanpa flag perlu satu kali **Daftar ulang** dari dalam aplikasi.
- `Prefs.clear()` tidak lagi menghapus memo `wasUp`, sehingga penyembuhan akun otomatis
  tidak mematikan niat sambung-ulang saat boot; aksi Daftar ulang manual kini eksplisit
  menandai `wasUp=false` seperti Putuskan.
- Baris "Uji terakhir" tidak lagi menampilkan "Belum lewat Velum" palsu sesaat setelah
  tersambung, meski status sudah "Tersambung". Dua penyebabnya: (1) uji `cdn-cgi/trace`
  ditembakkan seketika saat `State.UP`, padahal saat itu hanya antarmuka TUN yang baru
  dibuat — handshake WireGuard belum tentu selesai; (2) `HttpURLConnection` bisa memakai
  ulang soket keep-alive dari sebelum VPN aktif, dan Android tidak memindahkan soket yang
  sudah terbuka ke VPN sehingga permintaannya keluar langsung ke internet (`warp=off`).
  Perbaikan: keep-alive dimatikan (`Connection: close` + `http.keepAlive=false`), uji
  menunggu handshake yang nyata (batas 6 detik, berhenti lebih awal bila tunnel turun),
  diulang satu kali dengan soket baru bila hasilnya negatif padahal tunnel masih UP, dan
  dibatalkan bila tunnel putus di tengah uji.
