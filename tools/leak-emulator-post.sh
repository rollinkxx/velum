#!/usr/bin/env bash
# Dijalankan oleh android-emulator-runner sebagai SATU perintah.
# Action itu mengeksekusi setiap baris `script` terpisah, jadi seluruh alur
# Gradle + pemeriksaan DNS canary harus berada dalam satu skrip.
set -u
cd "$(dirname "$0")/.."

ADB="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb
mkdir -p build/leak-emulator

./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.rollinkxx.velum.VpnRouteContractTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
test_rc=$?

# Stop host capture and correlate the app-generated canary against the
# packet payload. The exact canary must not appear on cleartext UDP/53.
if [ -f "${RUNNER_TEMP:-/tmp}/velum-tcpdump.pid" ]; then
  sudo kill "$(cat "${RUNNER_TEMP:-/tmp}/velum-tcpdump.pid")" 2>/dev/null || true
fi
sleep 1
"$ADB" logcat -d -s VelumLeakTest:I > build/leak-emulator/dns-canary.log || true
canary="$(sed -n 's/.*DNS_CANARY=//p' build/leak-emulator/dns-canary.log | tail -1 | tr -d '\r')"
if [ -z "$canary" ]; then
  echo "::error::DNS canary tidak ditemukan dalam log instrumentasi"
  exit 1
fi
sudo tcpdump -nn -A -r build/leak-emulator/dns-egress.pcap > build/leak-emulator/dns-egress.txt 2>/dev/null || true
if grep -Fq "$canary" build/leak-emulator/dns-egress.txt; then
  echo "::error::DNS canary terlihat sebagai cleartext UDP/53 di egress host: $canary"
  exit 1
fi
echo "DNS canary tidak terlihat sebagai cleartext UDP/53 pada egress runner: $canary"
exit "$test_rc"
