#!/usr/bin/env bash
# Runs the remote-control tests on the connected Fire TV, virtual or real, and writes report/.
# Needs adb and Maestro (https://github.com/mobile-dev-inc/maestro). Open the app once first and
# let the page download finish.
set -uo pipefail
cd "$(dirname "$0")"
app="${APP_ID:-com.qurantv.reader.debug}"
report="report/$(date +%Y%m%d-%H%M%S)"

for tool in adb maestro; do
  command -v "$tool" >/dev/null || { echo "Install $tool first."; exit 2; }
done
[ "$(adb devices | grep -cw device)" -eq 1 ] || { echo "Connect exactly one Fire TV first."; exit 2; }
adb shell pm path "$app" >/dev/null || { echo "Install the app ($app) first."; exit 2; }
mkdir -p "$report"
adb logcat -c

maestro test --env APP_ID="$app" --format junit --output "$report/results.xml" \
  --debug-output "$report" flows
status=$?

{
  echo "Device:  $(adb shell getprop ro.product.model) / Fire OS $(adb shell getprop ro.build.version.name) / API $(adb shell getprop ro.build.version.sdk)"
  adb shell am force-stop "$app"
  echo "--- Opening from cold (first screen under 2000 ms)"
  for _ in 1 2 3; do
    adb shell am start -W -n "$app/com.quran.labs.androidquran.QuranDataActivity" | grep TotalTime
    sleep 5
    adb shell am force-stop "$app"
  done
  adb shell am start -n "$app/com.quran.labs.androidquran.QuranDataActivity" >/dev/null
  sleep 10
  echo "--- Memory in use (under 300000 KB)"
  adb shell dumpsys meminfo "$app" | grep -m1 "TOTAL"
  echo "--- Permissions"
  adb shell dumpsys package "$app" | sed -n '/requested permissions:/,/install permissions:/p'
  echo "--- Crashes (should be empty)"
  adb logcat -d -b crash
} | tee "$report/measurements.txt"

[ $status -eq 0 ] && echo "All flows passed." || echo "Some flows failed."
echo "Report: fire-tv-tests/$report"
exit $status
