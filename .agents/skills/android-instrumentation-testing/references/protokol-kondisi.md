# Protokol permintaan kondisi: tes meminta, host memasang

## Masalah yang diselesaikan

Tes instrumentasi perlu kondisi jaringan (packet loss, blackhole, DNS mati) yang hanya
bisa dipasang dengan hak istimewa, sementara proses tes tidak punya hak itu dan juga
tidak bisa membaca logcat untuk menerima perintah.

Solusi: berkas di `filesDir` aplikasi sebagai jalur permintaan/jawaban. Tes menulis,
host membaca lewat `run-as`, host memasang dan memverifikasi, lalu host menulis jawaban.

## Sisi aplikasi (Kotlin)

```kotlin
private fun berkasPermintaan() = File(context.filesDir, "kondisi-permintaan")
private fun berkasJawaban() = File(context.filesDir, "kondisi-siap")

fun mintaKondisi(kondisi: String, timeoutMs: Long = 90_000): Boolean {
    log("kondisi", "minta", "kondisi" to kondisi)
    berkasJawaban().delete()          // jawaban lama tidak boleh dianggap jawaban baru
    berkasPermintaan().writeText(kondisi)
    val siap = waitFor(timeoutMs) { jawaban() == kondisi }
    log("kondisi", "siap", "kondisi" to kondisi, "aktif" to siap)
    return siap
}

fun lepasKondisi(kondisi: String, timeoutMs: Long = 60_000): Boolean {
    val target = "lepas:$kondisi"
    berkasJawaban().delete()
    berkasPermintaan().writeText(target)
    return waitFor(timeoutMs) { jawaban() == target }
}

private fun jawaban(): String? =
    runCatching { berkasJawaban().takeIf { it.exists() }?.readText()?.trim() }.getOrNull()
```

Hapus kedua berkas pada awal setiap tes (`resetState`), agar permintaan dari skenario
sebelumnya tidak dipasang ulang.

## Sisi host (bash)

```bash
permintaan_kondisi() {
  adb shell run-as "$pkg" cat files/kondisi-permintaan 2>/dev/null | tr -d '\r'
}

jawab_kondisi() {
  adb shell "run-as $pkg sh -c 'echo $1 > files/kondisi-siap'" >/dev/null 2>&1 || true
}

pantau_kondisi() {
  local berhenti="$1" terakhir=""
  while [ ! -f "$berhenti" ]; do
    local sekarang; sekarang=$(permintaan_kondisi)
    if [ -n "$sekarang" ] && [ "$sekarang" != "$terakhir" ]; then
      terakhir="$sekarang"
      case "$sekarang" in
        lepas:*) local k="${sekarang#lepas:}"
                 lepas_kondisi "$k"; jawab_kondisi "lepas:$k" ;;
        *)       if pasang_kondisi "$sekarang"; then
                   jawab_kondisi "$sekarang"
                 else
                   echo "::error::gagal memasang kondisi $sekarang"
                 fi ;;
      esac
    fi
    sleep 1
  done
}
```

Aturan pemasangan yang dipakai di repo ini:

| Kondisi | Perintah | Verifikasi |
|---|---|---|
| `blackhole` | `iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP` (+ `ip6tables` untuk /48) | `iptables -C ...` |
| `dns` | `iptables -I OUTPUT -p udp --dport 53 -j DROP` dan TCP 53 | `iptables -C ...` |
| `loss` | `iptables -I OUTPUT -p udp -m statistic --mode random --probability 0.6 -j DROP` | `iptables -C ...` |

Pasang `trap` yang melepas semua kondisi saat job berakhir, agar kegagalan di tengah
tidak meninggalkan aturan yang memengaruhi skenario berikutnya.

## Jebakan yang sudah terbukti

1. **Berkas jawaban basi** — tanpa `delete()` sebelum menulis permintaan baru, tes
   membaca jawaban lama dan menganggap kondisi baru sudah siap.
2. **Aplikasi belum terpasang** — watcher host mulai sebelum `gradle installDebug`;
   `run-as` gagal dan `cat` mengembalikan kosong. Perlakukan kosong sebagai "belum ada
   permintaan", bukan sebagai error.
3. **Paket tidak debuggable** — `run-as` menolak; pastikan varian uji memakai
   `applicationIdSuffix` debug.
4. **Watcher menimpa kondisi** — simpan nilai terakhir yang sudah ditangani, jangan
   bereaksi pada isi berkas yang sama berulang kali.
5. **Logcat sebagai jalur komunikasi** — tidak bekerja dari domain aplikasi; jangan
   diulang.
