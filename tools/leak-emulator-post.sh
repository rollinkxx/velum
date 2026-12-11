#!/usr/bin/env bash
# Dijalankan oleh android-emulator-runner sebagai SATU perintah.
# Action itu mengeksekusi setiap baris `script` terpisah, jadi seluruh alur
# Gradle + pemeriksaan DNS canary harus berada dalam satu skrip.
set -u
cd "$(dirname "$0")/.."

ADB="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb
APP_ID="com.rollinkxx.velum.debug"
TEST_ID="com.rollinkxx.velum.debug.test"
ADMIN="$APP_ID/com.rollinkxx.velum.DebugDeviceAdminReceiver"
mkdir -p build/leak-emulator

run_class() {
  local cls="$1"
  ./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class="$cls" \
    -Pandroid.testInstrumentationRunnerArguments.velumLeak=true \
    -Pandroid.injected.androidTest.installApks=false \
    -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
}

# The debug app acts as Device Owner. Instrumentation runs in that app UID, so it
# can configure Always-on/lockdown; the probe stays in the separate androidTest UID.
# Install first, provision the owner, then run without reinstalling the APKs.
./gradlew --no-daemon --stacktrace :app:assembleDebug :app:assembleDebugAndroidTest
"$ADB" install -r -t app/build/outputs/apk/debug/app-x86_64-debug.apk
"$ADB" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# Idempotent: the emulator can already have the debug app as owner. Never treat
# the framework's "already set" exception as a provisioning failure.
ensure_device_owner() {
  local owners
  owners=$("$ADB" shell dpm list-owners 2>&1 || true)
  if printf '%s\n' "$owners" | grep -Fq "$ADMIN"; then
    echo "Device owner already set: $ADMIN"
    return 0
  fi
  "$ADB" shell dpm set-device-owner "$ADMIN" 2>&1 || true
  owners=$("$ADB" shell dpm list-owners 2>&1 || true)
  printf '%s\n' "$owners"
  printf '%s\n' "$owners" | grep -Fq "$ADMIN"
}
if ! ensure_device_owner; then
  echo "::error::device owner tidak dapat dipasang: $ADMIN"
  exit 1
fi

VPN_COMPONENT="$APP_ID/com.wireguard.android.backend.GoBackend\$VpnService"
clear_device_policy() {
  "$ADB" shell dpm remove-active-admin "$APP_ID/com.rollinkxx.velum.DebugDeviceAdminReceiver" >/dev/null 2>&1 || true
  "$ADB" shell dpm remove-active-admin --user 0 "$APP_ID/com.rollinkxx.velum.DebugDeviceAdminReceiver" >/dev/null 2>&1 || true
  "$ADB" shell settings delete secure always_on_vpn_app >/dev/null 2>&1 || true
  "$ADB" shell settings put secure always_on_vpn_lockdown 0 >/dev/null 2>&1 || true
  "$ADB" shell pm enable --user 0 "'$VPN_COMPONENT'" >/dev/null 2>&1 || true
}

# Always-on/lockdown is sensitive to the VpnService lifetime: the framework reads
# the secure setting when the service is created. Run it first, in a fresh process,
# before the route tests create a VpnService.
"$ADB" shell am force-stop "$APP_ID" >/dev/null 2>&1 || true
run_class com.rollinkxx.velum.AlwaysOnLockdownTest
rc_always_on=$?
cp app/build/outputs/androidTest-results/connected/debug/TEST-*.xml \
  build/leak-emulator/alwayson-results.xml 2>/dev/null || true

# If the always-on test failed before its teardown, clear the policy so the route
# test is not left with lockdown active and no VPN.
clear_device_policy
"$ADB" shell am force-stop "$APP_ID" >/dev/null 2>&1 || true
run_class com.rollinkxx.velum.VpnRouteContractTest
rc_vpn_route=$?

always_status=PASS
[ "$rc_always_on" -eq 0 ] || always_status=FAIL
vpn_status=PASS
[ "$rc_vpn_route" -eq 0 ] || vpn_status=FAIL
test_rc=0
[ "$rc_always_on" -eq 0 ] || test_rc=1
[ "$rc_vpn_route" -eq 0 ] || test_rc=1

# Stop host capture and collect app logs in both success and failure paths.
if [ -f "${RUNNER_TEMP:-/tmp}/velum-tcpdump.pid" ]; then
  sudo kill "$(cat "${RUNNER_TEMP:-/tmp}/velum-tcpdump.pid")" 2>/dev/null || true
fi
sleep 1
"$ADB" logcat -d -v brief > build/leak-emulator/logcat-full.txt || true
"$ADB" logcat -d -s VelumLeakTest:I VelumTestDpc:I > build/leak-emulator/dns-canary.log || true

# Always-on settings and the disabled VpnService component are system state;
# do not leak them into a later run.
"$ADB" shell settings delete secure always_on_vpn_app >/dev/null 2>&1 || true
"$ADB" shell settings put secure always_on_vpn_lockdown 0 >/dev/null 2>&1 || true
VPN_COMPONENT="$APP_ID/com.wireguard.android.backend.GoBackend\$VpnService"
"$ADB" shell pm enable --user 0 "'$VPN_COMPONENT'" >/dev/null 2>&1 || true

if [ "$test_rc" -ne 0 ]; then
  echo "::error::instrumented tests failed (AlwaysOn=$always_status, VpnRoute=$vpn_status); canary check skipped"
  exit "$test_rc"
fi
echo "instrumented tests passed (AlwaysOn=PASS, VpnRoute=PASS)"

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
exit 0
