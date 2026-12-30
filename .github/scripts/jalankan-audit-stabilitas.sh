#!/usr/bin/env bash
# Menjalankan satu skenario audit stabilitas pada emulator yang sudah boot.
#
# Argumen: nama kelas uji (VelumAuditFlapTest, VelumAuditLossTest, ...) atau
# "death" yang menjalankan dua fase: siapkan sesi -> bunuh proses -> amati
# pemulihan. Fase kematian proses memakai `am instrument` langsung, bukan Gradle,
# karena `connectedDebugAndroidTest` mencopot APK di akhir run sehingga memo niat
# (`wasUp`) hilang sebelum fase kedua.
set -uo pipefail

skenario="${1:?nama skenario wajib}"
pkg="com.rollinkxx.velum.debug"
test_pkg="com.rollinkxx.velum.debug.test"
runner="androidx.test.runner.AndroidJUnitRunner"
activity="$pkg/com.rollinkxx.velum.MainActivity"
out="build/stability-audit"
mkdir -p "$out"

# ---------- Kondisi jaringan dari host ----------
# `executeShellCommand` di dalam proses tes berjalan di domain SELinux aplikasi sehingga
# `su` ditolak; dari host `adb shell su 0 iptables` bekerja (probe 52751021629). Karena
# itu tes hanya meminta lewat logcat dan menunggu penanda, sedangkan pemasangan dan
# verifikasinya terjadi di sini.

permintaan_kondisi() {
  adb shell run-as "$pkg" cat files/kondisi-permintaan 2>/dev/null | tr -d '\r'
}

jawab_kondisi() {
  local nilai="$1"
  adb shell "run-as $pkg sh -c 'echo $nilai > files/kondisi-siap'" >/dev/null 2>&1 || true
}

pasang_kondisi() {
  case "$1" in
    blackhole)
      adb shell su 0 iptables -I OUTPUT -p udp -d 162.159.192.0/24 -j DROP || return 1
      adb shell su 0 ip6tables -I OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP || true
      adb shell su 0 iptables -C OUTPUT -p udp -d 162.159.192.0/24 -j DROP || return 1
      ;;
    dns)
      adb shell su 0 iptables -I OUTPUT -p udp --dport 53 -j DROP || return 1
      adb shell su 0 iptables -I OUTPUT -p tcp --dport 53 -j DROP || return 1
      adb shell su 0 iptables -C OUTPUT -p udp --dport 53 -j DROP || return 1
      ;;
    loss)
      adb shell su 0 iptables -I OUTPUT -p udp -m statistic --mode random \
        --probability 0.6 -j DROP || return 1
      adb shell su 0 iptables -C OUTPUT -p udp -m statistic --mode random \
        --probability 0.6 -j DROP || return 1
      ;;
    *) return 1 ;;
  esac
}

lepas_kondisi() {
  case "$1" in
    blackhole)
      adb shell su 0 iptables -D OUTPUT -p udp -d 162.159.192.0/24 -j DROP || true
      adb shell su 0 ip6tables -D OUTPUT -p udp -d 2606:4700:d0::/48 -j DROP || true
      ;;
    dns)
      adb shell su 0 iptables -D OUTPUT -p udp --dport 53 -j DROP || true
      adb shell su 0 iptables -D OUTPUT -p tcp --dport 53 -j DROP || true
      ;;
    loss)
      adb shell su 0 iptables -D OUTPUT -p udp -m statistic --mode random \
        --probability 0.6 -j DROP || true
      ;;
  esac
}

bersihkan_kondisi() {
  lepas_kondisi blackhole
  lepas_kondisi dns
  lepas_kondisi loss
}

pantau_kondisi() {
  local berhenti="$1" terakhir=""
  while [ ! -f "$berhenti" ]; do
    local sekarang
    sekarang=$(permintaan_kondisi)
    if [ -n "$sekarang" ] && [ "$sekarang" != "$terakhir" ]; then
      terakhir="$sekarang"
      case "$sekarang" in
        lepas:*)
          local k="${sekarang#lepas:}"
          lepas_kondisi "$k"
          jawab_kondisi "lepas:$k"
          echo "kondisi $k dilepas"
          ;;
        *)
          if pasang_kondisi "$sekarang"; then
            jawab_kondisi "$sekarang"
            echo "kondisi $sekarang dipasang"
          else
            echo "::error::gagal memasang kondisi $sekarang"
          fi
          ;;
      esac
    fi
    sleep 1
  done
}

# Logcat kontinu: buffer emulator hanya menahan beberapa menit, sehingga dump di akhir
# kehilangan justru baris kegagalan yang dicari.
adb logcat -c >/dev/null 2>&1 || true
adb logcat -v time -s Velum:V VelumAudit:I > "$out/logcat-live-$skenario.txt" 2>&1 &
LOGCAT_PID=$!
BERHENTI="$out/berhenti-pantau-$skenario"
rm -f "$BERHENTI"
pantau_kondisi "$BERHENTI" &
PANTAU_PID=$!
trap 'touch "$BERHENTI"; kill "$PANTAU_PID" "$LOGCAT_PID" >/dev/null 2>&1 || true; bersihkan_kondisi' EXIT

adb shell appops set "$pkg" ACTIVATE_VPN allow >/dev/null 2>&1 || true
adb shell svc wifi enable >/dev/null 2>&1 || true
adb shell svc data enable >/dev/null 2>&1 || true


run_kelas() {
  ./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class="com.rollinkxx.velum.$1"
}

case "$skenario" in
  death)
    ./gradlew --no-daemon :app:installDebug :app:installDebugAndroidTest
    adb shell am instrument -w -e class "com.rollinkxx.velum.VelumAuditDeathPrepareTest" \
      "$test_pkg/$runner" | tee "$out/am-instrument-fase1.txt"
    rc1=${PIPESTATUS[0]}
    adb logcat -d -s VelumAudit:I > "$out/logcat-death-fase1.txt" 2>&1 || true
    adb shell am force-stop "$pkg"
    sleep 2
    adb shell am start -W -n "$activity" >/dev/null 2>&1
    sleep 5
    adb shell am instrument -w -e class "com.rollinkxx.velum.VelumAuditDeathObserveTest" \
      "$test_pkg/$runner" | tee "$out/am-instrument-fase2.txt"
    rc2=${PIPESTATUS[0]}
    rc=$((rc1 + rc2))
    ;;
  VelumAuditSevereDegradationTest)
    # Delay 1000 ms + throttle 10 kbps dipasang dari host: emulator console tidak
    # mendukung packet loss/blackhole, jadi ini kondisi terburuk yang deterministik.
    adb emu network delay 1000
    adb emu network speed 10:10
    ./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
      -Pandroid.testInstrumentationRunnerArguments.class="com.rollinkxx.velum.$skenario" \
      -Pandroid.testInstrumentationRunnerArguments.velumDelay=1000
    rc=$?
    adb emu network delay none
    adb emu network speed full
    ;;
  *)
    run_kelas "$skenario"
    rc=$?
    ;;
esac

mkdir -p "$out/results"
cp app/build/outputs/androidTest-results/connected/debug/TEST-*.xml "$out/results/" 2>/dev/null || true
adb logcat -d -s VelumAudit:I > "$out/logcat-$skenario.txt" 2>&1 || true
# Log produksi (tag Velum) ikut disimpan: tanpa ini kegagalan sambung tidak dapat
# diatribusikan ke registrasi, probe, atau backend.
adb logcat -d -s Velum:V > "$out/logcat-velum-$skenario.txt" 2>&1 || true
# Buffer bisa terotasi; dump penuh dipakai saat mengejar kegagalan sambung.
adb logcat -d > "$out/logcat-penuh-$skenario.txt" 2>&1 || true
echo "skenario=$skenario rc=$rc"
exit "$rc"
