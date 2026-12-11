#!/usr/bin/env bash
# Dijalankan oleh android-emulator-runner sebagai SATU perintah.
# Action itu mengeksekusi setiap baris `script` terpisah, jadi seluruh alur
# Gradle + pemeriksaan DNS canary harus berada dalam satu skrip.
set -u
cd "$(dirname "$0")/.."

ADB="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb
mkdir -p build/leak-emulator

# Provision the test APK as Device Owner on this disposable emulator for lockdown tests.
./gradlew --no-daemon --stacktrace :app:installDebug :app:installDebugAndroidTest || exit $?
instrumentation_line="$("$ADB" shell pm list instrumentation | tr -d '\r' | grep 'target=com.rollinkxx.velum.debug)' | head -n 1 || true)"
test_package="$(printf '%s\n' "$instrumentation_line" | sed -n 's/^instrumentation:\([^/]*\)\/.*/\1/p')"
if [ -z "$test_package" ]; then
  echo "::error::Android instrumentation package was not found after install"
  "$ADB" shell pm list instrumentation
  exit 1
fi
admin_component="$test_package/com.rollinkxx.velum.VelumTestDeviceAdminReceiver"
owner_output="$("$ADB" shell dpm set-device-owner --user 0 "$admin_component" 2>&1 || true)"
printf '%s\n' "$owner_output"
if ! printf '%s' "$owner_output" | grep -qi 'success'; then
  echo "::error::Could not provision test-only Device Owner on disposable emulator"
  exit 1
fi
echo "Provisioned test Device Owner: $admin_component"

./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.rollinkxx.velum.VpnRouteContractTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
test_rc=$?

# Device Owner/always-on cleanup before the disposable emulator is discarded.
# The @AfterClass in the test clears the owner; these are shell fallbacks.
"$ADB" shell dpm remove-active-admin --user 0 "$admin_component" >/dev/null 2>&1 || true
"$ADB" shell pm enable --user 0 'com.rollinkxx.velum.debug/com.wireguard.android.backend.GoBackend$VpnService' >/dev/null 2>&1 || true
"$ADB" shell pm uninstall "$test_package" >/dev/null 2>&1 || true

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
