#!/usr/bin/env bash
# SpeakWrite AI — native Java build (no Gradle, no WebView, offline with aapt2/javac/d8)
set -euo pipefail
PROJ_DIR="$(cd "$(dirname "$0")" && pwd)"
ANDROID_JAR="${ANDROID_JAR:-$HOME/.android-sdk/platforms/android-34/android.jar}"
BUILD_DIR="${TMPDIR:-$HOME/projects/speakwrite-native-java/build-tmp}/sw_build"
LOCAL_CONFIG="$PROJ_DIR/local.properties"

# Firebase client config and signing password are local-only and ignored by git.
if [ -f "$LOCAL_CONFIG" ]; then
  # shellcheck disable=SC1090
  source "$LOCAL_CONFIG"
fi
FIREBASE_API_KEY="${FIREBASE_API_KEY:-}"
FIREBASE_RTDB_URL="${FIREBASE_RTDB_URL:-}"
KS_PASS="${KEYSTORE_PASS:-${KS_PASS:-}}"
KEYSTORE="${KEYSTORE_PATH:-$PROJ_DIR/speakwrite-native.jks}"
OUT_APK="$PROJ_DIR/SpeakWrite-Native.apk"

if [ -z "$FIREBASE_API_KEY" ] || [ -z "$FIREBASE_RTDB_URL" ]; then
  echo "ERROR: Copy local.properties.example to local.properties and fill FIREBASE_API_KEY + FIREBASE_RTDB_URL."
  exit 1
fi
if [ -z "$KS_PASS" ]; then
  echo "ERROR: Set KEYSTORE_PASS in ignored local.properties or environment. Never commit your signing password."
  exit 1
fi
if [ ! -f "$ANDROID_JAR" ]; then
  echo "ERROR: Android platform jar not found: $ANDROID_JAR"
  exit 1
fi

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/gen/com/speakwrite/sahinshazi" "$BUILD_DIR/classes" "$BUILD_DIR/dex"

# Inject Firebase client settings only into generated build output, not tracked source.
cat > "$BUILD_DIR/gen/com/speakwrite/sahinshazi/Secrets.java" <<EOF
package com.speakwrite.sahinshazi;
final class Secrets {
    static final String FIREBASE_API_KEY = "$FIREBASE_API_KEY";
    static final String FIREBASE_RTDB_URL = "$FIREBASE_RTDB_URL";
    private Secrets() {}
}
EOF

echo "[1/5] aapt2 compile resources..."
aapt2 compile --dir "$PROJ_DIR/res" -o "$BUILD_DIR/res.zip"

echo "[2/5] aapt2 link..."
aapt2 link \
  -o "$BUILD_DIR/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJ_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  -A "$PROJ_DIR/assets" \
  "$BUILD_DIR/res.zip" \
  --auto-add-overlay

echo "[3/5] javac..."
mapfile -t JAVA_FILES < <(find "$BUILD_DIR/gen" "$PROJ_DIR/src" -name "*.java" | sort)
javac --release 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$BUILD_DIR/classes" "${JAVA_FILES[@]}"

echo "[4/5] d8..."
mapfile -t CLASS_FILES < <(find "$BUILD_DIR/classes" -name "*.class" | sort)
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$BUILD_DIR/dex" "${CLASS_FILES[@]}"
(cd "$BUILD_DIR/dex" && jar -uf "$BUILD_DIR/unsigned.apk" classes.dex)

if [ ! -f "$KEYSTORE" ]; then
  echo "[*] generating local signing keystore (gitignored)..."
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias speakwrite -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=SpeakWrite AI, OU=SahinShazi, O=SpeakWrite, L=Dhaka, S=Dhaka, C=BD"
fi

echo "[5/5] sign + verify..."
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias speakwrite --out "$OUT_APK" "$BUILD_DIR/unsigned.apk"
apksigner verify --verbose "$OUT_APK"
rm -rf "$BUILD_DIR"
ls -lh "$OUT_APK"
