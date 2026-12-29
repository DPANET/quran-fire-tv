#!/usr/bin/env bash
# Checks what a store would turn an APK down for: bash check-apk.sh quran-tv.apk
# Needs the Android SDK, in ANDROID_HOME.
set -euo pipefail
apk="$1"
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
info="$("$tools/aapt2" dump badging "$apk")"
failed=0

check() { # what it's about, then a command that succeeds when all is well
  if "${@:2}" >/dev/null; then echo "OK    $1"; else echo "WRONG $1"; failed=1; fi
}
has() { grep -qE -- "$1" <<<"$info"; }
lacks() { ! has "$1"; }

has "^package: name='com.qurantv.reader' " || { echo "This isn't the release version of the TV app."; exit 1; }
grep -oE "versionCode='[0-9]+' versionName='[^']+'" <<<"$info"
check "signed" "$tools/apksigner" verify --min-sdk-version 25 "$apk"
check "not a debug version" lacks "^application-debuggable"
check "for TVs" has "uses-feature: name='android.software.leanback'"
check "opens from the TV's home screen" has "^leanback-launchable-activity"
check "no touch screen needed" has "uses-feature-not-required: name='android.hardware.touchscreen'"
check "targets Android 14 or later" has "^targetSdkVersion:'(3[4-9]|[4-9][0-9])'"
check "no microphone, camera, location or phone" lacks "permission\.(RECORD_AUDIO|CAMERA|ACCESS_(FINE|COARSE)_LOCATION|READ_PHONE_STATE|CALL_PHONE)'"
check "under 300 MB, the limit for upload.py" test "$(wc -c <"$apk")" -lt 300000000
exit $failed
