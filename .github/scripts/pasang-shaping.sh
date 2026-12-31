#!/usr/bin/env bash
# Memasang degradasi latensi yang DIVERIFIKASI pada emulator gate `VPN network conditions`.
#
# `adb emu network delay 300` + `adb emu network speed 50:50` tidak lagi dipakai:
# emulator membalas `OK`, tetapi canary DNS di dalam tunnel WARP tetap mengukur
# `rtt=13..25ms` (run 52961511545, artefak `vpn-conditions-evidence`), jadi shaping
# itu tidak terbukti diterapkan. Shaping sekarang dipasang dari host lewat
# `adb shell su 0 tc` dan dibaca kembali dengan `tc qdisc show`, mengikuti pola
# AUD-STAB-004 (`adb shell su 0 iptables` + verifikasi `-C`, probe 52751021629).
#
# Ruang lingkup yang diklaim HANYA latensi (netem `delay`): gate ini membuktikan
# latensi terdegradasi terukur pada jalur tunnel. Shaping rate/bandwidth tidak
# dipasang dan tidak diklaim, karena dukungan netem `rate` pada image emulator ini
# belum pernah diprobe.
#
# Subperintah: iface | probe | pasang | verifikasi | hapus
set -euo pipefail

DELAY="300ms"
JITTER="50ms"

# Interface default dibaca dari tabel rute, bukan ditebak: image AOSP bisa memakai
# `eth0`, `wlan0`, atau nama lain.
iface() {
  local rute dev
  if ! rute=$(adb shell su 0 ip route show default 2>&1 | tr -d '\r'); then
    echo "::error::gagal menjalankan 'adb shell su 0 ip route show default'" >&2
    printf '%s\n' "${rute:-<kosong>}" >&2
    return 1
  fi
  dev=$(printf '%s\n' "$rute" |
    awk '/^default/ { for (i = 1; i < NF; i++) if ($i == "dev") { print $(i + 1); exit } }')
  if [ -z "$dev" ]; then
    echo "::error::interface default tidak terdeteksi pada keluaran ip route" >&2
    printf '%s\n' "${rute:-<kosong>}" >&2
    return 1
  fi
  printf '%s\n' "$dev"
}

# Membuktikan dukungan sch_netem sebelum gate bergantung padanya: pasang, baca
# kembali, lalu bersihkan. Dukungan tidak diasumsikan dari dokumentasi image.
probe() {
  local dev keluaran tampil
  dev=$(iface) || return 1
  echo "PROBE_IFACE=$dev"
  echo "perintah: adb shell su 0 tc qdisc add dev $dev root netem delay 1ms"
  keluaran=$(adb shell su 0 tc qdisc add dev "$dev" root netem delay 1ms 2>&1 | tr -d '\r') || true
  echo "keluaran_add=${keluaran:-<kosong>}"
  tampil=$(adb shell su 0 tc qdisc show dev "$dev" 2>&1 | tr -d '\r') || true
  echo "qdisc_show=${tampil:-<kosong>}"
  adb shell su 0 tc qdisc del dev "$dev" root >/dev/null 2>&1 || true
  if grep -q 'netem' <<<"$tampil"; then
    echo "PROBE_NETEM=ok"
    return 0
  fi
  echo "PROBE_NETEM=gagal"
  return 1
}

pasang() {
  local dev perintah keluaran
  dev=$(iface) || return 1
  perintah="adb shell su 0 tc qdisc add dev $dev root netem delay $DELAY $JITTER distribution normal"
  echo "perintah: $perintah"
  if ! keluaran=$(adb shell su 0 tc qdisc add dev "$dev" root netem delay "$DELAY" "$JITTER" \
    distribution normal 2>&1 | tr -d '\r'); then
    echo "PASANG_SHAPING=gagal"
    echo "keluaran_add=${keluaran:-<kosong>}"
    return 1
  fi
  echo "PASANG_SHAPING=ok"
  echo "keluaran_add=${keluaran:-<kosong>}"
  echo "qdisc_setelah_pasang:"
  adb shell su 0 tc qdisc show dev "$dev" 2>&1 | tr -d '\r'
}

# Satu-satunya bukti bahwa shaping benar-benar terpasang: qdisc yang dibaca kembali.
verifikasi() {
  local dev tampil
  dev=$(iface) || return 1
  if ! tampil=$(adb shell su 0 tc qdisc show dev "$dev" 2>&1 | tr -d '\r'); then
    echo "::error::gagal membaca 'tc qdisc show dev $dev'" >&2
    printf '%s\n' "${tampil:-<kosong>}" >&2
    echo "VERIFIKASI_SHAPING=gagal"
    return 1
  fi
  echo "qdisc_terpasang:"
  printf '%s\n' "${tampil:-<kosong>}"
  if ! grep -q 'netem' <<<"$tampil"; then
    echo "::error::qdisc netem tidak ada pada interface $dev" >&2
    echo "VERIFIKASI_SHAPING=gagal"
    return 1
  fi
  # Beberapa implementasi tc mencetak "delay 300ms", yang lain "delay 300.0ms".
  if ! grep -qE "delay ${DELAY%ms}(\.0+)?ms" <<<"$tampil"; then
    echo "::error::delay $DELAY tidak terbaca pada qdisc interface $dev" >&2
    echo "VERIFIKASI_SHAPING=gagal"
    return 1
  fi
  echo "VERIFIKASI_SHAPING=ok"
}

# Idempoten: dipanggil juga saat tidak ada shaping tertinggal (mis. add gagal).
hapus() {
  local dev
  dev=$(iface) || return 1
  adb shell su 0 tc qdisc del dev "$dev" root >/dev/null 2>&1 || true
  echo "HAPUS_SHAPING=ok interface=$dev"
}

perintah="${1:-}"
case "$perintah" in
  iface) iface ;;
  probe) probe ;;
  pasang) pasang ;;
  verifikasi) verifikasi ;;
  hapus) hapus ;;
  *)
    echo "penggunaan: $0 {iface|probe|pasang|verifikasi|hapus}" >&2
    exit 2
    ;;
esac
