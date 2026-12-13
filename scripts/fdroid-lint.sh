#!/usr/bin/env bash
# Local F-Droid readiness checks. Prints PASS/FAIL per check and exits 1 if any check fails.
# Usage: scripts/fdroid-lint.sh [path/to/release.apk]
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
# shellcheck source=scripts/env.sh
source "$SCRIPT_DIR/env.sh"

cd "$REPO_ROOT"

BUILD_TOOLS="$ANDROID_HOME/build-tools/37.0.0"
DEFAULT_APK="app/build/outputs/apk/release/app-release-unsigned.apk"
SIGNED_APK="app/build/outputs/apk/release/app-release.apk"
APK="${1:-$DEFAULT_APK}"

EXPECTED_TESSDATA_SIZE=4113088
EXPECTED_TESSDATA_SHA256="7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"
TESSDATA="app/src/main/assets/tessdata/eng.traineddata"
TESSDATA_IN_APK="assets/tessdata/eng.traineddata"
APP_PACKAGE_PATH="io/github/warikoda/vouchercheck"
FORBIDDEN_DEPENDENCIES=(com.google.android.gms com.google.firebase com.google.mlkit com.huawei.hms io.sentry)

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

FAILURES=0
pass() { echo "PASS: $1"; }
fail() { echo "FAIL: $1"; FAILURES=$((FAILURES + 1)); }

if [[ ! -f "$APK" ]]; then
    if [[ $# -ge 1 ]]; then
        fail "APK $APK does not exist"
        exit 1
    fi
    echo "APK $APK missing, building it"
    if ! ./gradlew assembleRelease -PunsignedRelease; then
        fail "assembleRelease -PunsignedRelease failed"
        exit 1
    fi
    if [[ ! -f "$APK" ]]; then
        fail "APK $APK missing after build"
        exit 1
    fi
fi
echo "Checking APK: $APK"

# 1. No proprietary dependencies in the release runtime classpath.
if ./gradlew :app:dependencies --configuration releaseRuntimeClasspath >"$WORK_DIR/deps.txt" 2>&1; then
    found=0
    for group in "${FORBIDDEN_DEPENDENCIES[@]}"; do
        count="$(grep -cF "$group" "$WORK_DIR/deps.txt" || true)"
        if [[ "$count" -ne 0 ]]; then
            echo "  forbidden dependency group $group: $count occurrence(s)"
            found=$((found + count))
        fi
    done
    if [[ "$found" -eq 0 ]]; then
        pass "1. no forbidden dependencies (${FORBIDDEN_DEPENDENCIES[*]}) in releaseRuntimeClasspath"
    else
        fail "1. $found forbidden dependency occurrence(s) in releaseRuntimeClasspath"
    fi
else
    tail -n 20 "$WORK_DIR/deps.txt"
    fail "1. ./gradlew :app:dependencies failed"
fi

# 2. Vector drawables only, no raster PNGs in resources.
png_count="$(find app/src/main/res -type f -name '*.png' | wc -l)"
if [[ "$png_count" -eq 0 ]]; then
    pass "2. 0 .png files under app/src/main/res"
else
    find app/src/main/res -type f -name '*.png'
    fail "2. $png_count .png file(s) under app/src/main/res"
fi

# 3. The foojay toolchain resolver downloads JDKs at build time, which F-Droid's build server forbids.
foojay_count="$(grep -rIc 'foojay-resolver-convention' settings.gradle.kts build.gradle.kts app/build.gradle.kts gradle/ 2>/dev/null | awk -F: '{s += $NF} END {print s + 0}')"
if [[ "$foojay_count" -eq 0 ]]; then
    pass "3. 0 occurrences of foojay-resolver-convention in Gradle files"
else
    grep -rIn 'foojay-resolver-convention' settings.gradle.kts build.gradle.kts app/build.gradle.kts gradle/
    fail "3. $foojay_count occurrence(s) of foojay-resolver-convention"
fi

# 4. tessdata must be exactly the audited file.
if [[ -f "$TESSDATA" ]]; then
    actual_size="$(stat -c %s "$TESSDATA")"
    actual_sha="$(sha256sum "$TESSDATA" | cut -d' ' -f1)"
    if [[ "$actual_size" -eq "$EXPECTED_TESSDATA_SIZE" && "$actual_sha" == "$EXPECTED_TESSDATA_SHA256" ]]; then
        pass "4. eng.traineddata size $actual_size bytes, SHA-256 $actual_sha"
    else
        fail "4. eng.traineddata size $actual_size (expected $EXPECTED_TESSDATA_SIZE), SHA-256 $actual_sha (expected $EXPECTED_TESSDATA_SHA256)"
    fi
else
    fail "4. $TESSDATA missing"
fi

# 5. Fastlane metadata limits, counted in characters without the trailing newline.
if python3 -I - "$REPO_ROOT/fastlane/metadata/android" <<'PY'
import pathlib
import sys

root = pathlib.Path(sys.argv[1])
limits = {
    "title.txt": 30,
    "short_description.txt": 80,
    "full_description.txt": 4000,
    "changelogs/1.txt": 500,
}
failed = False
for locale in ("en-US", "de-DE"):
    for name, limit in limits.items():
        path = root / locale / name
        if not path.is_file():
            print(f"  {locale}/{name}: missing")
            failed = True
            continue
        length = len(path.read_text(encoding="utf-8").rstrip("\n"))
        status = "ok" if length <= limit else "TOO LONG"
        print(f"  {locale}/{name}: {length}/{limit} {status}")
        if length > limit:
            failed = True
sys.exit(1 if failed else 0)
PY
then
    pass "5. fastlane metadata within limits (en-US, de-DE)"
else
    fail "5. fastlane metadata limit violated or file missing"
fi

# 6. Native libs must be 16 KB page aligned, stored entries 4-byte aligned.
if "$BUILD_TOOLS/zipalign" -c -P 16 4 "$APK"; then
    pass "6. zipalign -c -P 16 4 exits 0"
else
    fail "6. zipalign -c -P 16 4 failed"
fi

# 7. No android.util.Log invocations left after R8.
DEX_DIR="$WORK_DIR/dex"
mkdir -p "$DEX_DIR"
if unzip -q -o "$APK" 'classes*.dex' -d "$DEX_DIR" && ls "$DEX_DIR"/classes*.dex >/dev/null 2>&1; then
    : >"$WORK_DIR/dexdump.txt"
    dexdump_ok=1
    for dex in "$DEX_DIR"/classes*.dex; do
        "$BUILD_TOOLS/dexdump" -d "$dex" >>"$WORK_DIR/dexdump.txt" || dexdump_ok=0
    done
    if [[ "$dexdump_ok" -eq 1 ]]; then
        counts="$(python3 -I - "$WORK_DIR/dexdump.txt" "$APP_PACKAGE_PATH" <<'PY'
import re
import sys

dump, package = sys.argv[1], sys.argv[2]
class_re = re.compile(r"Class descriptor\s+:\s+'L([^;]+);'")
invoke_re = re.compile(r"\binvoke-\S+\s.*Landroid/util/Log;\.")
current = None
total = in_package = package_classes = 0
with open(dump, encoding="utf-8", errors="replace") as handle:
    for line in handle:
        match = class_re.search(line)
        if match:
            current = match.group(1)
            if current.startswith(package + "/"):
                package_classes += 1
            continue
        if invoke_re.search(line):
            total += 1
            if current is not None and current.startswith(package + "/"):
                in_package += 1
print(in_package, total, package_classes)
PY
)"
        read -r pkg_refs total_refs pkg_classes <<<"$counts"
        echo "  Log invoke references in $APP_PACKAGE_PATH: $pkg_refs (in $pkg_classes classes)"
        echo "  Log invoke references in full release DEX: $total_refs"
        if [[ "$pkg_classes" -eq 0 ]]; then
            fail "7. no classes under $APP_PACKAGE_PATH found in DEX, the Log check would be vacuous"
        elif [[ "$pkg_refs" -eq 0 ]]; then
            pass "7. 0 android.util.Log invoke references in $APP_PACKAGE_PATH (full DEX: $total_refs)"
        else
            fail "7. $pkg_refs android.util.Log invoke reference(s) remain in $APP_PACKAGE_PATH"
        fi
        if [[ "$total_refs" -ne 0 ]]; then
            echo "  NOTE: $total_refs Log references remain in the full DEX (dependency code)"
        fi
    else
        fail "7. dexdump failed"
    fi
else
    fail "7. no classes*.dex in $APK"
fi

# 8. tessdata must be stored uncompressed so Tesseract can read it without extraction.
tess_line="$(unzip -v "$APK" "$TESSDATA_IN_APK" 2>/dev/null | grep -F "$TESSDATA_IN_APK" || true)"
if [[ -n "$tess_line" ]]; then
    echo "  $tess_line"
    if [[ "$tess_line" == *" Stored "* ]]; then
        pass "8. $TESSDATA_IN_APK is Stored (uncompressed)"
    else
        fail "8. $TESSDATA_IN_APK is not Stored"
    fi
else
    fail "8. $TESSDATA_IN_APK missing in APK"
fi

# 9. The signing block must not carry Google's dependency metadata (block ID 0x504b4453).
if python3 -I - <<'PY' app/build.gradle.kts
import re
import sys

source = open(sys.argv[1], encoding="utf-8").read()
block = re.search(r"dependenciesInfo\s*\{(.*?)\}", source, re.S)
ok = bool(block) and re.search(r"includeInApk\s*=\s*false", block.group(1)) and re.search(r"includeInBundle\s*=\s*false", block.group(1))
sys.exit(0 if ok else 1)
PY
then
    pass "9a. dependenciesInfo includeInApk and includeInBundle are false in app/build.gradle.kts"
else
    fail "9a. dependenciesInfo is not disabled in app/build.gradle.kts"
fi

inspect_signing_block() {
    python3 -I - "$1" <<'PY'
import struct
import sys

SDK_DEPENDENCY_BLOCK_ID = 0x504B4453
MAGIC = b"APK Sig Block 42"

data = open(sys.argv[1], "rb").read()
eocd = data.rfind(b"PK\x05\x06")
if eocd < 0:
    print("  no end-of-central-directory record")
    sys.exit(2)
cd_offset = struct.unpack_from("<I", data, eocd + 16)[0]
if data[cd_offset - 16:cd_offset] != MAGIC:
    print("  no APK signing block (unsigned or v1-only)")
    sys.exit(0)
block_size = struct.unpack_from("<Q", data, cd_offset - 24)[0]
pos = cd_offset - block_size - 8
end = cd_offset - 24
pos += 8
ids = []
while pos < end:
    pair_len = struct.unpack_from("<Q", data, pos)[0]
    ids.append(struct.unpack_from("<I", data, pos + 8)[0])
    pos += 8 + pair_len
print("  signing block IDs: " + ", ".join(hex(i) for i in ids))
sys.exit(1 if SDK_DEPENDENCY_BLOCK_ID in ids else 0)
PY
}

signing_candidates=("$APK")
if [[ -f "$SIGNED_APK" && "$SIGNED_APK" != "$APK" ]]; then
    signing_candidates+=("$SIGNED_APK")
fi
for candidate in "${signing_candidates[@]}"; do
    echo "  inspecting $candidate"
    inspect_signing_block "$candidate"
    status=$?
    if [[ "$status" -eq 0 ]]; then
        pass "9b. $candidate has no 0x504b4453 dependency block"
    else
        fail "9b. $candidate: dependency block 0x504b4453 present or inspection failed (exit $status)"
    fi
done

# 10. Signing material must never be tracked.
tracked="$(git ls-files | grep -E '(^|/)key\.properties$|\.jks$|\.keystore$' || true)"
if [[ -z "$tracked" ]]; then
    pass "10. 0 tracked key.properties, *.jks or *.keystore files"
else
    echo "$tracked"
    fail "10. signing material is tracked by git"
fi

echo
if [[ "$FAILURES" -eq 0 ]]; then
    echo "All F-Droid lint checks passed."
    exit 0
fi
echo "$FAILURES F-Droid lint check(s) failed."
exit 1
