#!/usr/bin/env bash
# Checks what Google Play would turn a bundle down for:
#   bash check-bundle.sh quran-tv.aab from-bundle.apk quran-tv.apk
# The second file is the APK that Gradle makes out of the bundle, and the third is the one for Amazon.
# Needs the Android SDK, in ANDROID_HOME, and Java.
set -euo pipefail
bundle="$1" made="$2" amazon="$3"
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
failed=0

check() { # what it's about, then a command that succeeds when all is well
  if "${@:2}" >/dev/null; then echo "OK    $1"; else echo "WRONG $1"; failed=1; fi
}
version() { "$tools/aapt2" dump badging "$1" | sed -n "s/^package: \(.* versionName='[^']*'\).*/\1/p"; }
same_version() { [ -n "$(version "$made")" ] && [ "$(version "$made")" = "$(version "$amazon")" ]; }
bundle_key() { keytool -printcert -jarfile "$bundle" | sed -n 's/.*SHA256: //p' | head -1 | tr -d ':' | tr A-F a-f; }
apk_key() { "$tools/apksigner" verify --print-certs "$amazon" | sed -n 's/.*SHA-256 digest: //p' | head -1; }
same_key() { [ -n "$(bundle_key)" ] && [ "$(bundle_key)" = "$(apk_key)" ]; }
intact() { [[ "$(jarsigner -verify "$bundle")" == *"jar verified"* ]]; }

# Google wants every native library for both 32 and 64 bits, and the latter ready for 16 KB of memory a page
libraries() {
  python3 - "$bundle" <<'PY'
import re, struct, sys, zipfile
found = {}
with zipfile.ZipFile(sys.argv[1]) as bundle:
    for name in bundle.namelist():
        match = re.fullmatch(r'base/lib/([^/]+)/(.+\.so)', name)
        if not match:
            continue
        found.setdefault(match[1], set()).add(match[2])
        data = bundle.read(name)
        if data[4] != 2:  # not 64 bits
            continue
        start, = struct.unpack_from('<Q', data, 32)
        size, count = struct.unpack_from('<HH', data, 54)
        for header in range(start, start + size * count, size):
            kind, = struct.unpack_from('<I', data, header)
            align, = struct.unpack_from('<Q', data, header + 48)
            if kind == 1 and align < 16384:
                sys.exit(f'{name} is made for pages of {align} bytes')
for small, large in (('armeabi-v7a', 'arm64-v8a'), ('x86', 'x86_64')):
    if found.get(small) != found.get(large):
        sys.exit(f'{small} and {large} have different libraries')
PY
}

echo "The app in the bundle:"
bash "$(dirname "$0")/check-apk.sh" "$made" || failed=1
echo "The bundle:"
check "the same app and version as for Amazon" same_version
check "signed, and not changed since" intact
check "signed with the same key as for Amazon" same_key
check "32 and 64 bits, and 16 KB pages" libraries
check "its libraries stay ready for 16 KB pages in an APK" "$tools/zipalign" -c -P 16 4 "$made"
exit $failed
