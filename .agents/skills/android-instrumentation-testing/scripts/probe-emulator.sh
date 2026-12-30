#!/usr/bin/env bash
# Probe kapabilitas emulator untuk uji instrumentasi.
#
# Jalankan pada emulator yang sudah boot dan sudah terhubung ke adb. Keluar dengan
# status 0 hanya bila seluruh pemeriksaan wajib berhasil. Hasil probe dilampirkan
# sebagai bukti; desain tes ditentukan oleh hasil ini, bukan oleh dokumentasi.
set -uo pipefail

gagal=0
catat() {
  local status="$1" nama="$2" detail="$3"
  printf '%-28s %-6s %s\n' "$nama" "$status" "$detail"
  if [ "$status" = "GAGAL" ]; then gagal=$((gagal + 1)); fi
}

periksa() {
  local nama="$1" perintah="$2" harapan="${3:-}"
  local keluaran status
  keluaran=$(eval "$perintah" 2>&1 | tr -d '\r' | head -3 | tr '\n' ' ')
  if [ -n "$harapan" ]; then
    if grep -q "$harapan" <<<"$keluaran"; then status="OK"; else status="GAGAL"; fi
  else
    if [ -n "$keluaran" ] && ! grep -qi "not found\|denied\|inaccessible" <<<"$keluaran"; then
      status="OK"
    else
      status="GAGAL"
    fi
  fi
  catat "$status" "$nama" "${keluaran:0:90}"
}

echo "== probe emulator =="
adb root >/dev/null 2>&1 || true
sleep 2
adb wait-for-device

periksa "adb shell id"            "adb shell id"                          "uid="
periksa "su dari shell"           "adb shell su 0 id"                     "uid=0"
periksa "iptables tersedia"       "adb shell which iptables"              "iptables"
periksa "iptables list"           "adb shell su 0 iptables -L OUTPUT -n"  "Chain OUTPUT"
periksa "iptables tambah"         "adb shell su 0 iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP && echo TAMBAH_OK" "TAMBAH_OK"
periksa "iptables verifikasi"     "adb shell su 0 iptables -C OUTPUT -p udp -d 162.159.192.0/24 -j DROP && echo VERIFIKASI_OK" "VERIFIKASI_OK"
periksa "iptables hapus"          "adb shell su 0 iptables -D OUTPUT -p udp -d 162.159.192.0/24 -j DROP && echo HAPUS_OK" "HAPUS_OK"
periksa "tc tersedia"             "adb shell su 0 which tc"               "tc"
periksa "tc qdisc"                "adb shell su 0 tc qdisc show dev wlan0" "qdisc"
periksa "SELinux"                 "adb shell getenforce"                  "Enforcing\|Permissive"

echo
if [ "$gagal" -gt 0 ]; then
  echo "hasil: $gagal pemeriksaan gagal — jangan menganggap kondisi jaringan bisa dipasang"
  exit 1
fi
echo "hasil: semua pemeriksaan wajib berhasil"
