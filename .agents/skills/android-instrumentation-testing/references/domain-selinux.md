# Domain eksekusi: aplikasi, shell, dan root

## Ringkasan

Perintah yang sama bisa berhasil atau gagal tergantung dari mana ia dijalankan. Pada
emulator AOSP (`target: default`) dengan SELinux `Enforcing`, hasil yang terukur:

| Kemampuan | Dari proses tes (`UiAutomation.executeShellCommand`) | Dari host (`adb shell`) | Dari host (`adb shell su 0`) |
|---|---|---|---|
| `id` | berhasil (uid 2000) | berhasil | berhasil (uid 0) |
| `su 0 id` | **ditolak** | berhasil | berhasil |
| `iptables -I/-C/-D` | ditolak (butuh NET_ADMIN) | ditolak | **berhasil** |
| `tc qdisc` | ditolak | ditolak | berhasil |
| membaca `logcat -d` | **ditolak** | berhasil | berhasil |
| membaca `ip -o link show` | berhasil | berhasil | berhasil |
| menulis `filesDir` sendiri | berhasil | — | — |
| membaca `filesDir` aplikasi | berhasil | butuh `run-as` | butuh `run-as` |

Penyebab: `executeShellCommand` memakai uid shell tetapi tetap berada di domain SELinux
aplikasi. Yang membatasi bukan uid, melainkan domain.

## Cara membuktikan, bukan mengasumsikan

Jalankan bertiga dan bandingkan:

```bash
adb shell su 0 id                              # dari host
adb shell su 0 iptables -C OUTPUT -j DROP      # aturan harus ada lebih dulu
```

```kotlin
// dari dalam tes
harness.shell("su 0 id")                       // kosong/denied = domain aplikasi menolak
harness.shell("logcat -d -s MyTag:I | tail -1") // kosong = logcat tidak terbaca
```

Bila keluaran dari tes kosong sementara perintah yang sama berhasil dari host, jangan
menyimpulkan "perintah tidak tersedia". Kesimpulannya: perintah harus dijalankan dari
host.

## Konsekuensi desain

1. Manipulasi jaringan, proses, atau paket: lakukan dari host, bukan dari tes.
2. Komunikasi tes ke host: berkas di `filesDir` aplikasi (lihat
   `protokol-kondisi.md`), bukan logcat.
3. `run-as` hanya bekerja pada build `debuggable`; paket uji pada repo ini memakai
   `applicationIdSuffix = ".debug"`, jadi `run-as com.example.app.debug` sah.
4. Jangan menonaktifkan SELinux (`setenforce 0`) untuk "membuat tes jalan": itu mengubah
   lingkungan yang sedang diuji dan membuat hasil tidak mewakili perangkat nyata.

## Catatan versi

Hasil di atas terukur pada API 35, `target: default`, `arch: x86_64`, emulator runner
GitHub Actions. Image `google_apis_playstore` berperilaku berbeda: `adb root` tidak
tersedia, sehingga `su 0` tidak bisa dipakai sama sekali.
