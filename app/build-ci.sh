#!/usr/bin/env bash
# Builds a debug-signed APK for the automated UI testers (mobile-agent-testers).
# Runs on a GitHub Actions ubuntu runner, which already has the Android SDK.
# No release signing key and no secret is used here: debug signing only.
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
[ -d "$SDK" ] || { echo "Android SDK not found (looked in $SDK)"; exit 1; }

BT=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
[ -n "$BT" ] || { echo "no build-tools in $SDK"; exit 1; }
PLAT=$(ls -d "$SDK"/platforms/android-*/ 2>/dev/null | sort -V | tail -1)
[ -n "$PLAT" ] || { echo "no platform in $SDK"; exit 1; }
echo "build-tools: $BT"
echo "platform:    $PLAT"
JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
javac -version

OUT=out
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

"${BT}aapt2" compile --dir res -o "$OUT/res.zip"
"${BT}aapt2" link -o "$OUT/base.apk" -I "${PLAT}android.jar" \
  --manifest AndroidManifest.xml --java "$OUT/gen" -A assets \
  --min-sdk-version 24 --target-sdk-version 30 "$OUT/res.zip"

javac -nowarn -encoding UTF-8 -source 8 -target 8 \
  -classpath "${PLAT}android.jar" -d "$OUT/classes" \
  $(find "$OUT/gen" src -name '*.java')

"${BT}d8" --release --lib "${PLAT}android.jar" --min-api 24 \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -X ../unsigned.apk classes.dex)
"${BT}zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android \
  -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
  -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
"${BT}apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
  --key-pass pass:android --ks-key-alias androiddebugkey \
  --out "$OUT/app-debug.apk" "$OUT/aligned.apk"
"${BT}apksigner" verify --print-certs "$OUT/app-debug.apk" | head -3

echo "BUILD_OK $(du -h "$OUT/app-debug.apk" | cut -f1) -> $OUT/app-debug.apk"
