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

# Logcat kontinu: buffer emulator hanya menahan beberapa menit, sehingga dump di akhir
# kehilangan justru baris kegagalan yang dicari.
adb logcat -c >/dev/null 2>&1 || true
adb logcat -v time -s Velum:V VelumAudit:I > "$out/logcat-live-$skenario.txt" 2>&1 &
LOGCAT_PID=$!
trap 'kill "$LOGCAT_PID" >/dev/null 2>&1 || true' EXIT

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
