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
# Tiga kendala image emulator yang membentuk skrip ini (probe 52967667715):
#   - policy routing Android: `ip route show default` (tabel `main`) kosong dan
#     trafik keluar lewat `wlan0` di tabel per-interface. Interface karena itu
#     dibaca dari `ip route get <tujuan>`, bukan dari tabel `main`.
#   - `distribution normal` butuh `/usr/lib/tc/normal.dist` yang tidak ada di
#     Android; `tc` berhenti SEBELUM memasang qdisc, jadi opsi itu dibuang.
#   - root qdisc pada `wlan0` yang default-nya `noqueue` bisa ditolak; karena itu
#     qdisc dicoba sebagai root langsung, lalu sebagai anak `prio`.
#
# Ruang lingkup yang diklaim HANYA latensi (netem `delay`): gate ini membuktikan
# latensi terdegradasi terukur pada jalur tunnel. Rate/bandwidth tidak dipasang
# dan tidak diklaim — dukungannya belum pernah terbukti pada `su 0` + toybox `tc`.
#
# Subperintah: iface | probe | pasang | verifikasi | hapus
set -euo pipefail

DELAY="300ms"
JITTER="50ms"
PRIO_HANDLE="1:"
NETEM_HANDLE="10:"

# Token setelah `dev` pada keluaran `ip route`.
token_dev() {
  awk '{ for (i = 1; i < NF; i++) if ($i == "dev") { print $(i + 1); exit } }'
}

# Interface egress dibaca dari rute yang benar-benar dipakai, lalu daftar cadangan.
iface() {
  local keluaran dev up

  keluaran=$(adb shell su 0 ip route get 1.1.1.1 2>&1 | tr -d '\r') || true
  dev=$(token_dev <<<"$keluaran")
  if [ -n "$dev" ]; then printf '%s\n' "$dev"; return 0; fi
  echo "iface_cadangan=rute_get_kosong keluaran=$(tr '\n' ' ' <<<"${keluaran:-<kosong>}")" >&2

  keluaran=$(adb shell su 0 ip route show table all 2>&1 | tr -d '\r') || true
  dev=$(awk '/default/ { for (i = 1; i < NF; i++) if ($i == "dev") { print $(i + 1); exit } }' <<<"$keluaran")
  if [ -n "$dev" ]; then printf '%s\n' "$dev"; return 0; fi

  # /proc/net/route hanya memuat tabel `main`; tujuan default ditulis 00000000.
  keluaran=$(adb shell su 0 cat /proc/net/route 2>&1 | tr -d '\r') || true
  dev=$(awk '$2 == "00000000" { print $1; exit }' <<<"$keluaran")
  if [ -n "$dev" ]; then printf '%s\n' "$dev"; return 0; fi

  up=$(adb shell su 0 ip -o link show 2>&1 | tr -d '\r' |
    awk '/<[^>]*UP[^>]*>/ { sub(/:$/, "", $2); print $2 }') || true
  keluaran=$(adb shell su 0 ip -o -4 addr show 2>&1 | tr -d '\r') || true
  dev=$(awk -v up="$up" '
    $2 != "lo" && $2 != "lo:" {
      nama = $2; sub(/:$/, "", nama)
      if (index("\n" up "\n", "\n" nama "\n")) { print nama; exit }
    }' <<<"$keluaran")
  if [ -n "$dev" ]; then printf '%s\n' "$dev"; return 0; fi

  echo "::error::interface egress tidak terdeteksi: rute get, tabel all, /proc/net/route, dan interface UP ber-IPv4 semuanya kosong" >&2
  return 1
}

# Memasang netem $2.. pada $1: root langsung lebih dulu, lalu anak `prio` bila root
# ditolak. Opsi netem diteruskan apa adanya.
pasang_netem() {
  local dev="$1" keluaran
  shift

  if keluaran=$(adb shell su 0 tc qdisc replace dev "$dev" root netem "$@" 2>&1 | tr -d '\r'); then
    echo "perintah: adb shell su 0 tc qdisc replace dev $dev root netem $*"
    echo "keluaran=${keluaran:-<kosong>}"
    return 0
  fi
  echo "root_gagal=${keluaran:-<kosong>}"

  if ! keluaran=$(adb shell su 0 tc qdisc replace dev "$dev" root handle "$PRIO_HANDLE" prio 2>&1 |
    tr -d '\r'); then
    echo "::error::gagal memasang qdisc prio pada $dev: ${keluaran:-<kosong>}" >&2
    return 1
  fi
  echo "perintah: adb shell su 0 tc qdisc replace dev $dev root handle $PRIO_HANDLE prio"
  if ! keluaran=$(adb shell su 0 tc qdisc replace dev "$dev" parent "${PRIO_HANDLE}1" \
    handle "$NETEM_HANDLE" netem "$@" 2>&1 | tr -d '\r'); then
    echo "::error::gagal memasang netem anak pada $dev ${PRIO_HANDLE}1: ${keluaran:-<kosong>}" >&2
    adb shell su 0 tc qdisc del dev "$dev" root >/dev/null 2>&1 || true
    return 1
  fi
  echo "perintah: adb shell su 0 tc qdisc replace dev $dev parent ${PRIO_HANDLE}1 handle $NETEM_HANDLE netem $*"
  echo "keluaran=${keluaran:-<kosong>}"
}

# Membuktikan dukungan netem pada interface egress sebelum gate bergantung padanya.
probe() {
  local dev tampil
  dev=$(iface) || return 1
  echo "PROBE_IFACE=$dev"
  if ! pasang_netem "$dev" delay 1ms; then
    echo "PROBE_NETEM=gagal"
    return 1
  fi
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
  local dev tampil
  dev=$(iface) || return 1
  if ! pasang_netem "$dev" delay "$DELAY" "$JITTER"; then
    echo "PASANG_SHAPING=gagal"
    return 1
  fi
  echo "PASANG_SHAPING=ok"
  echo "qdisc_setelah_pasang:"
  tampil=$(adb shell su 0 tc qdisc show dev "$dev" 2>&1 | tr -d '\r') || true
  printf '%s\n' "${tampil:-<kosong>}"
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

# Idempoten: dipanggil juga saat tidak ada shaping tertinggal (mis. pasang gagal).
# `del root` mencabut seluruh subtree, termasuk prio + netem anak.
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
