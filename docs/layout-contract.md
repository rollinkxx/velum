# Kontrak Layout Dashboard

Dokumen ini mengikat perubahan layout dashboard Velum. Tujuannya menghentikan
siklus rilis yang hanya memindahkan ruang kosong dari satu elemen ke elemen lain.

## Baseline

- Baseline visual: tag `v1.0.32` (commit `26ca2c0fac74cfb27aa2ef726d8586f2ded26637`).
- Alasan: rilis UI stabil terakhir sebelum perubahan layout 1.0.33 dan 1.0.34.
- Baseline aksesibilitas: perilaku `ScrollView` dari v1.0.33 tetap berlaku.
  Kontrak menggabungkan proporsi visual v1.0.32 dengan syarat tidak terpotong
  pada font besar dan layar pendek.

## Struktur baseline v1.0.32

- Root `LinearLayout` vertikal, padding 20/6/20/4.
- `cardStack` memakai `layout_height=0dp` + `layout_weight=1`. Ini satu-satunya
  region fleksibel yang menyerap sisa tinggi layar.
- `liveCard` memakai tinggi 288dp pada mode baseline; mode kompak memakai
  `wrap_content` + `minHeight` 128dp.
- `trafficGraph` memakai `layout_height=0dp` + `layout_weight=1`, sehingga
  grafik mengisi sisa kartu (sekitar 183dp pada kartu 288dp).
- `totalCard` memakai `@dimen/prism_ledger_height` (84dp).
- `quickActions` 48dp, `reset` 28dp, footer `wrap_content`.
- Tidak ada `Space` weight=1 tambahan di antara kartu dan quick actions.

## Invariant

R1. Pada mode baseline (layar >=780dp dan font <=1.15), hanya `cardStack` yang
menyerap sisa tinggi (`0dp + weight=1`). Tidak boleh ada spacer berbobot kedua
yang menciptakan celah ganda.

R2. Pada mode baseline: `liveCard` 288dp +/- 16dp dan `trafficGraph` memakai
`0dp + weight=1` sehingga mengisi sisa kartu (sekitar 183dp pada perangkat
nyata).

R3. Pada 360x800 dan font scale 1.0: celah dari bawah `totalCard` ke atas
`quickActions` <= 68dp. Ambang ukuran lain mengikuti baseline v1.0.32 + 32dp
(lihat tabel).

R4. Di luar mode baseline (font >=1.3 atau layar <780dp): mode kompak. Tidak ada
teks atau kontrol terpotong; konten boleh digulir; `trafficGraph` >=48dp;
`liveCard` memakai `wrap_content + minHeight 128dp`.

R5. `totalCard` minimal 84dp dan tumbuh mengikuti font.

R6. Semua kontrol (`action`, `testAction`, `settingsAction`, `reset`, `version`)
berada di dalam tinggi `content` (tidak terpotong).

R7. Tidak ada ruang mati lebih dari 8dp di dalam `liveCard` pada font scale 1.0;
grafik mengisi sisa kartu.

R8. Setiap perubahan layout wajib disertai hasil matriks dan screenshot. Rilis
hanya dilakukan bila seluruh matriks lulus.

R9. `DashboardLayoutTuner` memilih mode baseline bila `screenHeightDp >= 780`
dan `fontScale <= 1.15`. Di luar itu dipakai mode kompak.

## Matriks ukuran dan font

| Ukuran | Qualifier Robolectric | Font scale |
|---|---|---|
| 360x640 | `w360dp-h640dp` | 1.0, 1.3, 2.0 |
| 360x800 | `w360dp-h800dp` | 1.0, 1.3, 2.0 |
| 393x873 | `w393dp-h873dp` | 1.0, 1.3, 2.0 |
| 412x915 | `w412dp-h915dp` | 1.0, 1.3, 2.0 |

## Anggaran celah baseline

Angka ini dihitung dari XML v1.0.32 (tinggi tetap + satu region fleksibel) dan
menjadi ambang atas, bukan target untuk diperbesar.

| Ukuran | `liveCard` | `trafficGraph` | Celah bawah ledger |
|---|---|---|---|
| 360x800 | 288dp | ~183dp | ~36dp |
| 393x873 | 288dp | ~183dp | ~109dp |
| 412x915 | 288dp | ~183dp | ~151dp |
| 360x640 | 128dp | ~23dp | konten digulir |

Celah pada 393x873 dan 412x915 besar karena baseline v1.0.32 memakai tinggi
kartu tetap. Kontrak membatasi agar tidak lebih besar dari baseline; kontrak
tidak menambah celah baru.

## Verifikasi

1. `DashboardLayoutContractTest` mengukur seluruh matriks dan gagal bila ada
   invariant yang dilanggar. Pesan kegagalan memuat tabel lengkap. Pada mode
   baseline, test menegakkan struktur (layoutParams); kecocokan piksel dan
   clipping diverifikasi di emulator/perangkat karena metrik font Robolectric
   berbeda dari perangkat nyata.
2. `DashboardScreenshotRobolectricTest` menghasilkan screenshot referensi.
   Screenshot 393x873 ditambahkan agar perangkat umum tercakup.
3. Review visual screenshot dilakukan sebelum rilis, bukan sesudah.
4. Verifikasi perangkat fisik/OEM dicatat terpisah. Bila tidak dijalankan,
   statusnya NOT RUN, bukan PASS.


## Status implementasi per 2026-12-20

1.0.35 memenuhi kontrak:

- `DashboardLayoutTuner` memilih mode baseline (screen >=780dp, font <=1.15)
  dengan `cardStack` `0dp+weight=1`, `liveCard` 288dp, `trafficGraph`
  `0dp+weight=1`.
- Mode kompak + ScrollView dipakai untuk font besar dan layar <780dp.
- `DashboardLayoutContractTest` 12/12 lulus pada build run
  [`50648060822`](https://github.com/rollinkxx/velum/actions/runs/50648060822).
- Dirilis sebagai `v1.0.35` (commit `675d9b2`, publish run
  [`50650242716`](https://github.com/rollinkxx/velum/actions/runs/50650242716)).

Kecocokan piksel dan clipping pada mode baseline tetap harus diverifikasi di
emulator/perangkat; status perangkat fisik/OEM adalah NOT RUN sampai ada bukti.

## Invarian per tema (1.0.39)

1.0.39 menambahkan tema kedua. Kontrak di atas tetap berlaku untuk tema
**Obsidian Protocol** tanpa perubahan. Tema **Hardware Console 3D** mengikuti
varian C2 (`design/hardware-console-adjustments/variant-c2-seimbang.html`) dan
memakai aturan tambahan:

- T1. Baris STATUS/Aktif dihapus dari kartu PEMAKAIAN DATA. `ledgerMeta`
  (ARUS DATA + STATUS) hanya tampil pada tema Obsidian.
- T2. ARUS DATA menjadi dua chip sejajar (`arusRow`: `arusDownChip`,
  `arusUpChip`) pada satu baris di bawah DOWNLOAD/UPLOAD, lebar sama
  (`0dp + weight=1`), dan tidak meluber pada font 1.3 (nilai chip memakai
  auto-size 12-18sp).
- T3. Tinggi kartu PEMAKAIAN DATA (min height) ~104dp; quick actions ~54dp;
  reset ~50dp.
- T4. Pada 360x800, font 1.0: celah dari bawah `totalCard` ke atas
  `quickActions` ~9dp (toleransi 6dp di test Robolectric karena metrik font).
- T5. (Digantikan aturan S1 pada 1.0.41.) Sisa tinggi mode baseline dialokasikan
  ke `actionRow` (area power), bukan ke `liveCard`, sehingga kartu tetap rapat.
  `cardStack` dan `liveCard` memakai `wrap_content` pada tema ini.
- T6. LIVE TELEMETRY memakai VU ladder per arah + LCD angka + satu baris
  "Puncak"; `trafficGraph`, `speedsRow`, dan `liveBar` disembunyikan (GONE).
- T7. Chip tema di kanan atas minimal 48dp, fokusable, dan menampilkan tema
  aktif ("HARDWARE 3D"/"OBSIDIAN").
- T8. Kedua tema wajib lulus matriks ukuran/font di atas; kontrol tidak boleh
  terpotong dan `version` harus berada di dalam tinggi `content`.

`DashboardThemeContractTest` menegakkan T1-T5 dan T8 pada 360x800/360x640 font
1.0/1.3 untuk kedua tema.

## Kebijakan perubahan

- Satu perubahan struktural per siklus. Tidak ada rangkaian patch gejala.
- Tidak ada rilis yang hanya memindahkan ruang kosong.
- Temuan residual dicatat di `docs/audits/findings.md` dan tidak memicu rilis
  baru tanpa perubahan kontrak.
- Perubahan kontrak harus disetujui maintainer dan disertai alasan terukur.

## Invarian per tema (1.0.40)

1.0.40 menambah tema ketiga **Front Depth (C)** dan kedalaman ekstrusi pada
kedua tema lama. Kontrak Obsidian dan Hardware di atas tetap berlaku; aturan
berikut menambahkan invarian baru.

### Chip tema (semua tema)

- C1. Frame visual chip (`themeChip`) tinggi <=32dp (implementasi 32dp),
  padding horizontal 5dp, vertikal 2dp, teks 10sp, border 1dp, corner 5dp.
- C2. Touch target tetap >=48dp melalui wrapper transparan `themeChipHit`
  (tinggi 48dp, minWidth 48dp) yang meneruskan klik ke chip.
- C3. Label chip mengikuti tema aktif: `OBSIDIAN`, `HARDWARE 3D`,
  `FRONT DEPTH`. Dialog berisi tiga pilihan dengan urutan tetap
  Obsidian, Hardware, Front Depth dan tanda pilihan pada tema aktif.
- C4. Chip tidak boleh terpotong/terlipat pada 360dp dan font 1.3; label
  wajib satu baris tanpa ellipsis.
- C5. Teks opsi dialog tema memakai warna teks tema (`fd_text`, `hw_text`,
  `prism_text`) dan harus kontras >=4.5:1 terhadap panel dialog.

### Front Depth (C)

- R1. Layout slab bertumpuk tanpa kemiringan layar. Kedalaman berasal dari
  ekstrusi 13dp bawah + 7dp kanan, bevel terang, ambient occlusion, cast
  shadow, dan z-depth; teks tidak boleh tertutup bayangan ekstrusi
  (`liveCard`/`totalCard` memakai padding bawah 15dp).
- R2. Palet kertas: bg `#EFE8DC`, bgAlt `#F7F2E9`, surface `#FFFFFF`,
  surfaceAlt `#FCF3E4`, text `#1B2449`, muted `#5D5A6E`, line `#D8CDBA`,
  accent/down `#2F4CEB`, up `#C2410C`, signal `#1F9055`. Judul/isi sans-serif,
  angka monospace.
- R3. Telemetri: grafik garis + baris kecepatan/Puncak + bar live
  (`trafficGraph`, `speedsRow`, `liveBar` VISIBLE); VU ladder/LCD
  (`telemetryConsole`) GONE. Orb besar (`statusIcon`) GONE; status memakai
  `statusDot`.
- R4. Kartu PEMAKAIAN DATA memakai dua chip UNDUH/UNGGAH (`arusRow`) satu
  baris, lebar sama, tanpa baris STATUS (`ledgerMeta` GONE); min height 104dp.
- R5. (Digantikan aturan S1/S3 pada 1.0.41.) Baseline 360x800 font 1.0:
  `actionRow` `0dp + weight=1`, `cardStack`/`liveCard` `wrap_content`; kelebihan
  tinggi diserap area power.
  Bukti piksel "tidak menggulir" dijalankan di emulator
  (`MainActivityLayoutTest.frontDepthBaselineTidakMenggulirDi360x800`), bukan
  Robolectric (metrik font Robolectric ~2x perangkat).
- R6. Pada 360x640 atau font 1.3, `ScrollView` boleh menggulir; kontrol tidak
  boleh terpotong.

### Kedalaman Hardware dan Obsidian

- D1. Hardware: ekstrusi 13dp bawah + 7dp kanan pada panel/tombol/chip/LED/
  LCD/knob, elevation kartu 10dp/7dp. Palet, tipografi, layout, dan kartu C2
  tidak berubah.
- D2. Obsidian: ekstrusi 14dp bawah + 8dp kanan pada panel/tombol/chip/orb/
  grafik/kartu. Palet, tipografi, layout, serta kartu ARUS DATA + STATUS tidak
  berubah.
- D3. Efek kedalaman tidak boleh menutup teks; padding konten kartu minimal
  sama dengan inset ekstrusi drawable.

### Rata-rata dihapus

- A1. Tidak ada view `rxAverage`/`txAverage`, string `ui_average_value`/
  `ui_average_placeholder`, atau teks "Rata-rata"/"Rata²" pada tema mana pun.
  Telemetri hanya menampilkan kecepatan saat ini dan Puncak.

## Invarian per tema (1.0.41)

1.0.41 menghapus spasi kosong dan mengoreksi pusat teks. Aturan berikut menggantikan
T5 dan R5 pada 1.0.40.

- S1. Mode baseline (layar >=780dp, font <=1.15): `cardStack` **dan** `liveCard`
  memakai `0dp + weight=1`; tidak ada `Space` berbobot. Baris aksi selalu
  `wrap_content` tanpa weight sehingga tombol Putuskan kompak (minHeight V3-B
  per tema: Obsidian 56dp, Hardware 60dp, Front Depth 58dp; terukur <=64dp di
  Robolectric, mengikuti `velumActionMin` + margin 4dp). Mode kompak membatasi
  tinggi tombol ke <=52dp (2026-12-23, V3-B).
- S2. Obsidian: grafik garis `0dp + weight=1` mengisi `liveCard`; karakter grafik
  besar dipertahankan.
- S3. Front Depth: grafik garis `0dp + weight=1` mengisi `liveCard`; baris
  kecepatan/Puncak dan bar live tetap `wrap_content`.
- S4. Hardware: `telemetryConsole` `0dp + weight=1`; `rxLadder`/`txLadder`
  `0dp + weight=1` sehingga VU ladder membesar proporsional dan tidak ada celah
  kosong di dalam kartu. LCD dan Puncak tetap `wrap_content`.
- S5. Pada 360x800 font 1.0, celah antar blok utama
  (`actionRow` -> `cardStack` -> `quickActions` -> `reset`) <=12dp, dan tidak ada
  celah >12dp di dalam `liveCard`. Konten 800@1.0 tidak menggulir.
- S6. Semua kontrol ber-ekstrusi memberi kompensasi center: `paddingEnd` ditambah
  ekstrusi kanan dan `paddingBottom` ditambah ekstrusi bawah
  (`velumActionInset*` 7/13 console & C, 5/9 Obsidian; `velumQuickInset*` 6/8,
  4/8; `velumResetInset*` 5/6, 4/6; `velumArusInset*` 2/3 C, 2/4 Hardware,
  4/6 Obsidian).
- S7. Label tengah memakai `gravity=center` dan padding simetris setelah
  kompensasi: status, message, pill TERLINDUNGI, tombol Putuskan, Uji koneksi,
  Pengaturan, Setel ulang, dan footer. Label kartu (LIVE TELEMETRY,
  DOWNLOAD/UPLOAD, PEMAKAIAN DATA, ARUS DATA) tetap mengikuti desain kiri/kanan.
- S8. Mode kompak (640dp atau font 1.3) tetap memakai tinggi alami dan
  `ScrollView`; kontrol tidak boleh terpotong.

`DashboardLayoutPlanTest`, `DashboardLayoutTunerTest`,
`DashboardThemeContractTest`, `DashboardLayoutContractTest`, dan
`DashboardScreenshotRobolectricTest` menegakkan S1-S8.

## Invarian per tema (1.0.42)

1.0.42 memindahkan tombol power dan mengganti bayangan ekstrusi dengan model
tiga lapis. Aturan 1.0.41 tetap berlaku kecuali urutan blok pada S5.

- P1. Urutan blok semua tema: `cardStack` (telemetri + PEMAKAIAN DATA) ->
  `actionRow` (tombol Putuskan) -> `quickActions` (Uji koneksi/Pengaturan) ->
  `reset` -> footer. Tombol power tidak boleh berada di atas kartu data.
- P2. `actionRow` tetap `wrap_content` tanpa weight dan tombol `action` full
  width, minHeight V3-B per tema (56/60/58dp), teks center. Baseline terukur
  <=64dp (mengikuti `velumActionMin` + margin 4dp); mode kompak <=52dp
  (2026-12-23, V3-B). `cardStack` menyerap sisa tinggi pada mode baseline;
  quick actions tepat di bawah tombol power.
- P3. Celah `cardStack` -> `actionRow` -> `quickActions` -> `reset` <=12dp pada
  360x800 font 1.0; tidak menggulir dan tidak clipping.
- P4. Setiap panel, tombol, chip, pill, LCD, dan orb memakai tiga lapis:
  rim light 1dp di atas/kiri, sisi objek 2-13dp yang diturunkan dari warna muka
  (darken 15-25%), dan cast shadow terpisah di belakang objek (offset
  kanan-bawah 4-8dp, alpha 20-35%).
- P5. Tidak ada slab netral di bawah tombol berwarna: sisi tombol hijau memakai
  hijau tua, amber memakai amber tua, jade memakai jade tua, dan permukaan
  netral memakai netral yang lebih gelap. Tombol power ber-ekstrusi tetap
  memberi kompensasi center pada teks.
- P6. Front Depth menghapus border tan pada tombol; kartu kertas boleh tetap
  bertepi tan, tetapi wajib memiliki rim light dan cast shadow.
- P7. Screenshot wajib mencakup ketiga tema pada 360x800@1.0, 360x640@1.0, dan
  360x800@1.3; urutan tombol power di atas quick actions harus terlihat.

`DashboardThemeContractTest.verifyPowerOrder` dan
`powerActionFollowsDataCardBeforeQuickActionsForAllThemes` menegakkan P1-P3;
`ThemeDepthDrawableTest` menegakkan P4-P5.

## Invarian bayangan lembut (1.0.43)

1.0.43 tidak mengubah posisi, ukuran, teks, atau urutan blok 1.0.42. Yang berubah
hanya model bayangan di belakang objek: bitmap blur kanan-bawah dengan offset
presisi dari tepi luar sisi. Aturan P1-P7 tetap berlaku.

- S9. Bayangan digambar oleh `ShadowLinearLayout` di belakang anak-anaknya.
  `ScrollView` dan host memakai `clipChildren=false`/`clipToPadding=false`.
  Bayangan kartu digambar oleh `content`; chip/LCD di dalam kartu digambar oleh
  `liveCard` agar tidak tertutup muka kartu.
- S10. Offset dari tepi luar sisi: kartu +24/+25dp (sisi 13dp), tombol
  +15/+23dp (sisi 7/13dp), chip +8/+12dp (sisi 4/6dp), chip tema/orb +4/+6dp.
  Blur kartu/tombol 18dp (alpha 38%) di Obsidian/Hardware, blur chip 12dp
  (alpha 35%), chip tema/orb blur 8dp (alpha 30%).
- S11. FRONT_DEPTH menambah +2dp pada offset kartu/tombol/chip dan memakai blur
  20dp alpha 45%; chip tema/orb tetap 4/6+2dp dengan blur 8dp alpha 30%.
  Warna bayangan berasal dari `velumShadow` per tema.
- S12. Elevation platform pada target bayangan adalah 0; drawable muka, sisi,
  rim, dan warna objek tidak berubah. Offset tidak boleh kembali ke elevation.
- S13. Screenshot 27 berkas (3 tema x 3 viewport) wajib memperlihatkan bayangan
  lebih jelas dari 1.0.42, arah kanan-bawah, tetap blur, tanpa teks tertutup.

`SoftShadowTest` menegakkan S10-S11;
`DashboardThemeContractTest.softShadowHostsCoverAllThemesAndDisablePlatformFallback`
menegakkan S9 dan S12; `DashboardScreenshotRobolectricTest` menghasilkan S13.
