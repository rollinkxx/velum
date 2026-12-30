---
name: android-instrumentation-testing
description: Skill ini dipakai saat pengguna meminta "uji di emulator", "tes instrumentasi", "pasang kondisi jaringan", "adb root", "iptables di emulator", "logcat kosong", "capability=false", "UiAutomation", atau saat tes instrumentasi Android perlu memanipulasi jaringan/perangkat secara istimewa. Berisi protokol pembuktian kapabilitas, pembagian kerja host-aplikasi, dan cara menghindari bukti palsu.
---

# Uji instrumentasi Android: buktikan dulu, baru simpulkan

## Tujuan

Menyusun dan mendiagnosis tes instrumentasi Android yang membutuhkan manipulasi
perangkat (iptables, tc, jaringan, proses) tanpa menghasilkan bukti palsu. Fokus skill
ini bukan menulis tes biasa, melainkan memastikan tiga hal: kapabilitas benar-benar ada,
kondisi benar-benar terpasang, dan pemicu tes benar-benar dijalankan.

## Aturan pokok

1. Buktikan kapabilitas sebelum menyusun rencana apa pun.
2. Jangan menyimpulkan "tidak berpengaruh" dari kegagalan yang tidak terverifikasi.
3. Setiap klaim "gagal" atau "lulus" harus punya baris bukti yang bisa ditunjuk.

## Langkah 1: probe kapabilitas

Jalankan probe pada emulator yang sudah boot, sebelum menulis tes:

```bash
adb root; adb wait-for-device
adb shell id
adb shell which su; adb shell su 0 id
adb shell which iptables; adb shell su 0 iptables -L OUTPUT -n | head -5
adb shell su 0 iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP
adb shell su 0 iptables -C OUTPUT -p udp -d 162.159.192.0/24 -j DROP && echo VERIFIKASI_OK
adb shell su 0 iptables -D OUTPUT -p udp -d 162.159.192.0/24 -j DROP
adb shell su 0 which tc; adb shell su 0 tc qdisc show dev wlan0
adb shell getenforce
```

Gunakan `scripts/probe-emulator.sh` agar hasilnya seragam dan bisa dilampirkan sebagai
bukti. Probe ini menentukan seluruh desain tes: bila `su` hanya bekerja dari shell host,
kondisi harus dipasang dari host.

## Langkah 2: tentukan domain eksekusi

`UiAutomation.executeShellCommand` **bukan** `adb shell`. Perintah dijalankan dengan uid
shell tetapi tetap di domain SELinux aplikasi, sehingga `su` dan pembacaan logcat bisa
ditolak walaupun perintah yang sama berhasil dari host.

Konsekuensi praktis:

- Jangan memasang iptables/tc dari dalam proses tes.
- Jangan menjadikan logcat sebagai jalur komunikasi tes ke host.
- Gunakan berkas di `filesDir` aplikasi sebagai jalur permintaan/jawaban.

Rincian matriks izin dan cara membuktikannya: `references/domain-selinux.md`.

## Langkah 3: pisahkan peran host dan aplikasi

Host memasang kondisi istimewa dan memverifikasinya; aplikasi hanya meminta dan
mengamati. Protokol yang terbukti:

1. Tes menulis nama kondisi ke `files/kondisi-permintaan`.
2. Script host membacanya dengan `adb shell run-as <pkg> cat files/kondisi-permintaan`.
3. Script memasang aturan, memverifikasi dengan `iptables -C`, lalu menulis
   `files/kondisi-siap`.
4. Tes menunggu berkas jawaban bernilai sama dengan permintaannya.

Implementasi lengkap, termasuk penanganan berkas basi dan `run-as` yang menuntut build
debuggable: `references/protokol-kondisi.md`.

## Langkah 4: verifikasi pemasangan, jangan pernah diam-diam melewati

Setiap kondisi wajib diverifikasi sesudah dipasang (`iptables -C`, `tc qdisc show`) dan
kegagalan pemasangan harus menggagalkan job, bukan berubah menjadi `capability=false`.

Alasan: tes yang melewati kondisinya tetap "lulus" tanpa menguji apa pun, dan angka yang
dihasilkannya menyesatkan. Bila kondisi memang tidak bisa dipasang, laporkan sebagai
keterbatasan harness dengan bukti probe, bukan sebagai perilaku aplikasi.

## Langkah 5: pastikan pemicu benar-benar dijalankan

Kegagalan yang tidak meninggalkan satu baris log pun hampir selalu berarti pemicunya
tidak pernah berjalan, bukan berarti aplikasi diam.

Wajibkan asersi pada pemicu, bukan hanya pada hasil akhir:

```kotlin
scenario.onActivity {
    val tombol = it.findViewById<Button>(R.id.action)
    val diklik = tombol.performClick()
    check(diklik) { "tombol tidak menerima klik; tes tidak menyambung apa pun" }
}
```

Aturan umum: bila tes menunggu keadaan (tunnel UP, data lewat), tes itu juga harus
memicu keadaan tersebut dan membuktikan pemicunya berhasil.

## Langkah 6: tangkap log terus-menerus

Buffer logcat emulator hanya menahan beberapa menit. Dump di akhir kehilangan justru
baris kegagalan yang dicari. Jalankan penangkap dari host sebelum tes dan hentikan
sesudahnya:

```bash
adb logcat -c
adb logcat -v time -s Velum:V VelumAudit:I > "$out/logcat-live-$skenario.txt" 2>&1 &
LOGCAT_PID=$!
trap 'kill "$LOGCAT_PID" 2>/dev/null' EXIT
```

Sertakan juga log produksi (tag aplikasi), bukan hanya log tes: tanpa itu kegagalan tidak
dapat diatribusikan ke lapisan mana pun.

## Checklist sebelum menyimpulkan

- [ ] Probe kapabilitas dijalankan dan hasilnya dilampirkan.
- [ ] Kondisi diverifikasi terpasang (`iptables -C` / `tc qdisc show`).
- [ ] Pemicu tes diasersi (nilai balik klik, hasil panggilan) — bukan hanya hasil akhir.
- [ ] Log ditangkap kontinu selama tes, termasuk tag produksi.
- [ ] Angka yang dilaporkan berasal dari baris bukti, bukan dari kesan.
- [ ] Bila kondisi tidak dapat dipasang, job gagal atau ditandai, bukan dilewati diam-diam.

## Sumber daya

- `scripts/probe-emulator.sh` — probe kapabilitas siap pakai; keluar dengan status ≠ 0
  bila ada yang gagal.
- `references/domain-selinux.md` — matriks izin app/shell/root dan cara membuktikannya.
- `references/protokol-kondisi.md` — implementasi jalur permintaan/jawaban host-aplikasi.
- `references/antipola.md` — tiga kegagalan bukti nyata beserta run ID dan perbaikannya.
