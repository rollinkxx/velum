# Velum Live Traffic Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Menyajikan dashboard Velum sesuai konsep yang disetujui dengan grafik VPN otomatis dan satuan byte adaptif.

**Architecture:** Tetap memakai Android Views/XML dan statistik byte/detik dari WireGuard melalui `VelumTrafficSession`. `TrafficGraphView` menggambar grafik utama memakai Canvas; `TrafficSparklineView` menggambar ringkasan kecil; formatter satuan byte menjadi sumber tampilan kecepatan.

**Tech Stack:** Kotlin, Android Views/XML, Canvas, Gradle, JUnit, Android Instrumentation Tests.

**Spec:** `docs/superpowers/specs/2026-12-15-velum-live-traffic-dashboard-design.md`

## Global Constraints

- Tidak mengonversi byte ke bit.
- Basis satuan tetap 1024: B, KB, MB, GB.
- Tidak ada filter waktu, slider, tooltip, zoom, drag, atau input sentuh pada grafik.
- Tidak menambah dependency grafik eksternal.
- Tidak mengubah logika koneksi VPN/endpoint.
- Grafik tidak membuat sampel saat VPN mati atau statistik tak tersedia.
- Seluruh ID yang dipakai Activity harus tersedia di layout portrait dan landscape.

## Review Focus

- Laju nol atau negatif tidak boleh menghasilkan angka/sumbu negatif.
- Lonjakan dekat ambang 1024 tidak boleh menghasilkan label sumbu seperti 1.500 KB/s.
- Download dan Upload harus berbagi skala, agar perbandingan visual tetap jujur.
- Saat VPN terputus, grafik berhenti dan tidak menambahkan sampel nol.
- Pergantian portrait/landscape tidak boleh membuat Activity gagal karena ID view tidak tersedia.

---

### Task 1: Formatter dan skala byte adaptif

**Files:**
- Modify: `app/src/main/java/com/rollinkxx/velum/VelumFormat.kt`
- Create: `app/src/main/java/com/rollinkxx/velum/TrafficRateScale.kt`
- Test: `app/src/test/java/com/rollinkxx/velum/VelumFormatTest.kt`
- Test: `app/src/test/java/com/rollinkxx/velum/TrafficRateScaleTest.kt`

**Interfaces:**
- Produces: `VelumFormat.formatRate(bytesPerSecond: Long): String`
- Produces: `TrafficRateScale.fromPeakBytesPerSecond(peak: Long)`, `unit`, `step`, `maxBytesPerSecond`, dan `labelAt(tick: Int)`.

- [ ] Tulis test untuk B/s, KB/s, MB/s, GB/s, nilai negatif, nol, dan batas unit.
- [ ] Jalankan test khusus dan amati kegagalan yang diharapkan sebelum implementasi.
- [ ] Implementasikan skala byte adaptif dengan ambang 1024 dan pembulatan sumbu yang mudah dibaca.
- [ ] Jalankan test khusus lalu seluruh `testDebugUnitTest`.

### Task 2: Grafik utama dan sparkline tanpa interaksi

**Files:**
- Modify: `app/src/main/java/com/rollinkxx/velum/TrafficGraphView.kt`
- Modify: `app/src/main/java/com/rollinkxx/velum/MainActivity.kt`
- Test: `app/src/androidTest/java/com/rollinkxx/velum/MainActivityLayoutTest.kt`

**Interfaces:**
- Consumes: `VelumFormat.formatRate(Long)` dan `TrafficRateScale` dari Task 1.
- Produces: `TrafficGraphView.addSample(downloadBytesPerSecond: Long, uploadBytesPerSecond: Long)`, `TrafficSparklineView.addSample(bytesPerSecond: Long)`, dan `setSeriesColor(Int)`.

- [ ] Pastikan grafik utama non-clickable dan non-long-clickable.
- [ ] Gambar area/garis hijau dan biru memakai satu skala bersama dari byte/detik.
- [ ] Batasi buffer ke 36 sampel untuk grafik utama dan 12 untuk sparkline.
- [ ] Jangan menambah sampel saat tunnel tidak aktif; tampilkan LIVE, MENUNGGU, atau JEDA sesuai keadaan statistik.
- [ ] Jalankan tes instrumentasi dashboard dan verifikasi hasilnya.

### Task 3: Penyelarasan dashboard portrait dan landscape

**Files:**
- Modify: `app/src/main/res/layout/activity_main.xml`
- Modify: `app/src/main/res/layout-land/activity_main.xml`
- Modify: `app/src/main/res/values/colors.xml`
- Modify: `app/src/main/res/values/strings.xml`

- [ ] Susun kartu durasi/endpoint dan Download/Upload sesuai konsep.
- [ ] Tampilkan legenda, indikator status, grafik besar, serta catatan pembaruan otomatis.
- [ ] Pastikan ID `rxSparkline`, `txSparkline`, `graphLive`, dan `trafficGraph` tersedia di kedua orientasi.
- [ ] Pastikan tidak ada filter waktu atau kontrol interaksi grafik.

### Task 4: Verifikasi CI dan review delta

**Files:**
- Tidak ada file produksi tambahan.

- [ ] Jalankan `testDebugUnitTest`, `assembleDebug`, `assemblePreview`, dan `lintDebug` melalui GitHub Actions.
- [ ] Jalankan instrumented matrix API 24/29/35 dan periksa hasil tiap job.
- [ ] Periksa diff branch terhadap `main`; pastikan hanya file dalam ruang lingkup yang berubah.
- [ ] Catat keterbatasan visual/perangkat yang belum teruji; jangan mengklaim verifikasi fisik.
