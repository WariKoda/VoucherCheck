#!/usr/bin/env bash
# Builds the unsigned release APK twice from clean and fails if the two APKs differ.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
# shellcheck source=scripts/env.sh
source "$SCRIPT_DIR/env.sh"

cd "$REPO_ROOT"

APK_PATH="app/build/outputs/apk/release/app-release-unsigned.apk"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

build_and_copy() {
    local target="$1"
    ./gradlew clean assembleRelease -PunsignedRelease --no-build-cache
    if [[ ! -f "$APK_PATH" ]]; then
        echo "FAIL: $APK_PATH was not produced" >&2
        exit 1
    fi
    cp "$APK_PATH" "$target"
}

build_and_copy "$TMP_DIR/build1.apk"
HASH1="$(sha256sum "$TMP_DIR/build1.apk" | cut -d' ' -f1)"

build_and_copy "$TMP_DIR/build2.apk"
HASH2="$(sha256sum "$TMP_DIR/build2.apk" | cut -d' ' -f1)"

echo "Build 1 SHA-256: $HASH1"
echo "Build 2 SHA-256: $HASH2"

if cmp -s "$TMP_DIR/build1.apk" "$TMP_DIR/build2.apk" && [[ "$HASH1" == "$HASH2" ]]; then
    echo "PASS: both unsigned release builds are byte-identical"
    exit 0
fi

echo "FAIL: unsigned release builds differ" >&2
cmp "$TMP_DIR/build1.apk" "$TMP_DIR/build2.apk" >&2 || true
unzip -Z1 "$TMP_DIR/build1.apk" | sort >"$TMP_DIR/list1.txt"
unzip -Z1 "$TMP_DIR/build2.apk" | sort >"$TMP_DIR/list2.txt"
diff "$TMP_DIR/list1.txt" "$TMP_DIR/list2.txt" >&2 || true
exit 1
