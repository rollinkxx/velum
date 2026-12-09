# Audit UI/UX — 9 Desember 2026

**Repository:** `rollinkxx/velum`
**Branch yang diaudit:** `main` @ `5bc456474129abc6968e31bbb45ac555288913d8` (tag `v0.1.15`)
**Branch perbaikan:** `fix/ui-ux-audit-0.1.16`
**Tanggal:** 2026-12-09
**Sifat:** audit UI/UX statis menyeluruh + diskusi multi-model + perbaikan terverifikasi.

> **Kesimpulan.** Delapan belas kandidat temuan diperiksa. Sebelas diperbaiki
> (satu di antaranya juga menambah ikon aplikasi), satu diperbaiki sebagian, dan enam
> ditunda dengan alasan yang dicatat. Dua temuan berisiko tinggi bagi pengguna:
> status besar yang mengklaim "Aktif" saat uji manual dimulai, dan ubin pengaturan cepat
> yang membuka aplikasi di belakang panel QS pada Android 7–13. Verifikasi visual di
> perangkat fisik tetap **belum dilakukan**; bukti berasal dari kode, perhitungan kontras,
> unit test, lint, build R8, dan tes instrumentasi GMD di CI.

## 1. Ruang lingkup

Seluruh permukaan UI/UX diperiksa:

1. Layar utama: keadaan terputus, menyambung, tersambung, sibuk, galat, peringatan basi,
   hasil uji, dan penolakan izin VPN.
2. Salin diagnostik: isi, privasi, format angka/waktu, konsistensi placeholder.
3. Layar pengecualian aplikasi: keadaan memuat/kosong/panjang, ceklis, Simpan, kembali,
   penyambungan ulang.
4. Dialog: endpoint manual (valid/invalid/kosong/Hapus), daftar ulang, keystore.
5. Ubin pengaturan cepat: keadaan aktif/nonaktif, alur izin VPN dan registrasi.
6. Notifikasi status (library WireGuard) dan izin notifikasi Android 13+.
7. Navigasi: tombol kembali, gestur sistem, rotasi, proses dimatikan.
8. Tema gelap, kontras, ukuran teks, font scale, layar pendek, lanskap, tablet.
9. Aksesibilitas: TalkBack, live region, urutan fokus, target sentuh, konten dekoratif.
10. Konsistensi istilah, kapitalisasi, dan bahasa.

## 2. Metode

- Pembacaan seluruh sumber UI: `MainActivity`, `AppExclusionActivity`, `VelumController`
  (bagian UI), `VelumTileService`, `VelumInsets`, `VelumDiagnostics`, `VelumFormat`,
  semua layout XML, `colors.xml`, `strings.xml`, `themes.xml`, `styles.xml`, `dimens.xml`,
  dan manifest.
- Perhitungan kontras WCAG dari nilai warna hex (lihat butir 3).
- Diskusi multi-model dua ronde: Groq `openai/gpt-oss-120b`, Groq `qwen/qwen3.8-27b`,
  NVIDIA `nvidia/nemotron-3.5-lightning-30b-a3b`, Cloudflare
  `@cf/meta/llama-3.3-70b-instruct-fp8-fast`.
- Verifikasi API ke dokumentasi resmi: `TileService.startActivityAndCollapse`,
  `Tile.setSubtitle`/`setStateDescription`, `WindowInsetsCompat.Type`.
- Validasi: `testDebugUnitTest`, `lintDebug`, `assemblePreview`, `assembleRelease`,
  parsing XML, gate dokumen, dan dua tes instrumentasi baru.

## 3. Temuan dan status

| ID | Temuan | Bukti | Tingkat | Status |
|---|---|---|---|---|
| `UI-UX-001` | Baris status besar menampilkan "Aktif — lalu lintas lewat Velum" **sebelum** uji manual berjalan. Saat tunnel putus, pengguna melihat klaim aktif selama uji (hingga ±15 dtk). | `VelumController.runTraceTest(fromButton=true)` memanggil `setStatusText(R.string.test_on)`; `test_on` = "Aktif — lalu lintas lewat Velum". | Tinggi | **Fixed** — status kini "Menguji…" |
| `UI-UX-002` | Ubin pengaturan cepat memakai `startActivity()` pada API < 34, sehingga panel QS tidak menutup dan aplikasi terbuka di belakangnya. | `VelumTileService.openApp()`; docs: `startActivityAndCollapse(Intent)` "Will collapse Quick Settings after launching", deprecated API 34, melempar `UnsupportedOperationException` di 34+. | Tinggi | **Fixed** — `startActivityAndCollapse(Intent)` untuk API < 34 |
| `UI-UX-003` | Tagline 11sp memakai `#7A5B2E` di atas `#0E1116`/`#151B24`: kontras 3,03:1 / 2,77:1, di bawah WCAG AA 4,5:1 untuk teks kecil. | `activity_main.xml`, `colors.xml`; perhitungan rasio. | Tinggi (a11y) | **Fixed** — `accent_muted` `#B98F4A` = 6,39:1 / 5,84:1 |
| `UI-UX-004` | Layar utama tidak bisa digulir. Pada font scale 200% atau layar pendek, baris endpoint/salin diagnostik tidak terjangkau. Komentar XML mengakui isi bisa terpotong. | `activity_main.xml` root tanpa `ScrollView`; `layout_weight=1` pada isi. | Tinggi (a11y) | **Fixed** — `ScrollView` + `fillViewport`; tes layout font 200% |
| `UI-UX-005` | Pesan `message` dibatasi 3 baris **tanpa** ellipsize. Petunjuk "belum ada data" (±180 karakter, 4–5 baris) terpotong tanpa tanda. | `activity_main.xml` `message`; `strings.xml` `test_no_data_hint`. | Sedang | **Fixed** — batas baris dihapus, isi bisa digulir |
| `UI-UX-006` | Titik status 7dp punya `contentDescription` yang menduplikasi teks status; tidak ada live region pada status/pesan. | `activity_main.xml`; `MainActivity.render()`. | Sedang (a11y) | **Fixed** — titik dekoratif, live region `polite` |
| `UI-UX-007` | Inset hanya `systemBars()`, tidak menyertakan `displayCutout()`. Di lanskap/perangkat berponi konten bisa masuk area cutout. | `VelumInsets.applySystemBars`. | Sedang | **Fixed** — union `displayCutout()` |
| `UI-UX-008` | Daftar pengecualian membaca `queryIntentActivities` + `loadLabel` untuk semua aplikasi di main thread, lalu menambah 100+ view sekaligus. Berpotensi membeku/ANR. | `AppExclusionActivity.launcherApps()` dipanggil dari `onCreate`. | Tinggi | **Fixed** — worker + loading + Simpan ditahan; ikon ditambahkan |
| `UI-UX-009` | Tombol "Uji koneksi" tetap aktif saat `busy`, tetapi `runTest()` langsung `return` → tap tanpa respons. | `MainActivity.setBusy()` hanya mengubah tombol utama dan baris reset; `VelumController.runTest()` menjaga `busy`. | Sedang | **Fixed** — tombol ikut dinonaktifkan |
| `UI-UX-010` | `infoEndpoint`/`infoTest` dipaksa satu baris; endpoint IPv6 panjang terpotong (port hilang). | `activity_main.xml` `maxLines=1` menimpa style 2 baris. | Rendah | **Fixed** — memakai 2 baris |
| `UI-UX-011` | Baris "Daftar ulang" (destruktif) adalah baris aksi pertama dengan ikon emas yang sama seperti baris jinak. | Urutan `activity_main.xml`. | Rendah | **Deferred** — perubahan desain, perlu keputusan maintainer |
| `UI-UX-012` | Daftar pengecualian tanpa ikon dan tanpa pencarian; sulit dipindai pada 100+ aplikasi. | `addAppRow()` hanya `CheckBox` teks. | Sedang | **Fixed sebagian** — ikon ditambahkan; pencarian ditunda |
| `UI-UX-013` | Izin notifikasi diminta langsung di `onCreate`, tanpa konteks/rasional. | `requestNotificationPermissionIfNeeded()`. | Rendah | **Deferred** — perlu keputusan alur |
| `UI-UX-014` | Komentar mengklaim animasi predictive back, tetapi `enableOnBackInvokedCallback` tidak diset. | `AndroidManifest.xml`; komentar `AppExclusionActivity`. | Rendah | **Deferred** — perlu uji perilaku back |
| `UI-UX-015` | Ubin tidak memakai `Tile.setSubtitle`/`setStateDescription` (API 29/30) untuk teks keadaan. | `VelumTileService.updateTile()`. | Rendah | **Deferred** — enhancement |
| `UI-UX-016` | Tidak ada batas lebar konten untuk tablet/foldable; kartu dan tombol melebar penuh. | `activity_main.xml` tanpa `sw600dp`. | Sedang | **Deferred** — perlu desain tablet |
| `UI-UX-017` | Placeholder tidak konsisten: diagnostik `Endpoint: -`, UI `—`, `Handshake: belum ada`. | `VelumDiagnostics.render()`. | Rendah | **Deferred** — kosmetik |
| `UI-UX-018` | Resource mati: `notif_channel`, `notif_connected`, `cd_status_up`, `cd_status_down`, `title_start`, `title_glow`, `title_shadow`. | Lint `UnusedResources`; grep. | Rendah | **Fixed** — dihapus |

## 4. Diskusi multi-model

Konsensus ronde 1: `UI-UX-001`, `UI-UX-002`, `UI-UX-004`, `UI-UX-008`, dan `UI-UX-009`
adalah perbaikan dengan rasio dampak : risiko terbaik; `UI-UX-003` dan `UI-UX-006`
wajib untuk aksesibilitas.

Perbedaan yang perlu dikoreksi (ronde 2):

- **`UI-UX-002`:** satu model menyatakan
  `startActivityAndCollapse(PendingIntent)` tersedia sejak API 23 dan menyarankan
  memakainya untuk semua versi. Dokumentasi Android menunjukkan overload `PendingIntent`
  adalah pengganti untuk API 34+, sedangkan overload `Intent` tersedia sejak API 24,
  deprecated di 34, dan **melempar `UnsupportedOperationException` di 34+**. Memakai
  `PendingIntent` di API < 34 akan gagal karena metode belum ada. Keputusan: split
  berdasarkan versi, sesuai kode.
- **`UI-UX-004`:** beberapa model memperingatkan `layout_weight` di dalam `ScrollView`
  diabaikan. Peringatan itu benar untuk weight pada **child ScrollView**, tetapi rencana
  ini menaruh `layout_weight` pada **ScrollView itu sendiri** (child dari root
  `LinearLayout`), sedangkan isi di dalamnya `wrap_content` tanpa weight. Tes layout
  font 200% membuktikan isi bisa digulir.
- **`UI-UX-006`:** satu model khawatir menyembunyikan titik status menghilangkan informasi
  bagi TalkBack. Tidak: teks status di sebelahnya membacakan keadaan yang sama; titik
  hanya dekorasi dan selama ini menghasilkan pengumuman ganda.
- **`UI-UX-008`:** risiko yang diangkat model (thread leak, tinggi baris berubah) dijawab
  dengan `worker.shutdown()` di `onDestroy`, pemeriksaan `isFinishing/isDestroyed`, dan
  ikon 28dp agar tinggi baris tetap wajar.

## 5. Perbaikan yang diterapkan

- `app/src/main/java/com/rollinkxx/velum/VelumController.kt`: status uji manual menjadi
  "Menguji…", bukan hasil "Aktif".
- `app/src/main/java/com/rollinkxx/velum/VelumTileService.kt`: `startActivityAndCollapse`
  untuk API < 34; `@SuppressLint` untuk API deprecated.
- `app/src/main/java/com/rollinkxx/velum/VelumInsets.kt`: inset `displayCutout`.
- `app/src/main/java/com/rollinkxx/velum/MainActivity.kt`: tombol uji dinonaktifkan saat
  sibuk; CD titik status dihapus.
- `app/src/main/java/com/rollinkxx/velum/AppExclusionActivity.kt`: pemuatan di worker,
  keadaan memuat, Simpan ditahan, ikon aplikasi.
- `app/src/main/res/layout/activity_main.xml`: `ScrollView` + `fillViewport`, live region,
  titik status dekoratif, pesan tanpa batas baris, endpoint/uji 2 baris, tagline
  `accent_muted`.
- `app/src/main/res/values/colors.xml`, `strings.xml`: warna baru, string "Memuat
  aplikasi…", hapus resource mati.
- `app/src/androidTest/.../MainActivityLayoutTest.kt` dan
  `AppExclusionActivityTest.kt`: tes regresi.

## 6. Verifikasi

| Aktivitas | Hasil |
|---|---|
| `testDebugUnitTest` | **245 tes, 0 gagal, 0 error** |
| `lintDebug` | **0 error, 33 warning** (turun dari 38) |
| `assemblePreview` + `assembleRelease` (R8) | **BUILD SUCCESSFUL** |
| Parsing XML layout/colors/strings | valid |
| Kontras tagline | 6,39:1 / 5,84:1 (AA) |
| Tes instrumentasi (GMD `atd31`) | run [`48216316676`](https://github.com/rollinkxx/velum/actions/runs/48216316676): **7 tes, 0 gagal**, termasuk `MainActivityLayoutTest` dan `AppExclusionActivityTest` |
| CI PR #67 build/CodeQL/dokumen | run [`48216316773`](https://github.com/rollinkxx/velum/actions/runs/48216316773) sukses |
| Perangkat fisik | **belum diverifikasi** |

## 7. Risiko residual

- Perubahan `ScrollView` dan ikon daftar belum dilihat di perangkat fisik. Tes
  instrumentasi memeriksa isi bisa digulir pada font 200% dan daftar termuat, tetapi
  bukan estetika/visual akhir.
- TalkBack, font scale 300%, lanskap, tablet, dan RTL belum diuji di perangkat.
- Item yang ditunda tetap menjadi utang UX yang tercatat di `findings.md`.

## Referensi

[1]: https://developer.android.com/reference/android/service/quicksettings/TileService "TileService.startActivityAndCollapse"
[2]: https://developer.android.com/reference/android/service/quicksettings/Tile "Tile (setSubtitle, setStateDescription)"
[3]: https://developer.android.com/develop/ui/views/layout/edge-to-edge "Edge-to-edge dan insets"
[4]: https://www.w3.org/WAI/WCAG21/Understanding/contrast-minimum.html "WCAG 2.1 Contrast Minimum"
[5]: https://developer.android.com/guide/topics/ui/accessibility/apps "Android accessibility guidance"
