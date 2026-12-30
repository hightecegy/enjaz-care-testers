#!/bin/bash
set -euo pipefail
SDK=/tmp/sdk
BT=$SDK/android-14
PLAT=$SDK/android-11/android.jar
export JAVA_HOME=$(ls -d /tmp/sdk/jdk-17*)
export PATH=$JAVA_HOME/bin:$PATH
OUT=${OUT:-/workspace/out}
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip" >/dev/null
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLAT" --manifest AndroidManifest.xml \
  --java "$OUT/gen" -A assets --min-sdk-version 24 --target-sdk-version 30 "$OUT/res.zip" >/dev/null
javac -source 8 -target 8 -bootclasspath "$PLAT" -nowarn -encoding UTF-8 -d "$OUT/classes" $(find "$OUT/gen" src -name '*.java')
"$BT/d8" --release --lib "$PLAT" --min-api 24 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') >/dev/null
cd "$OUT" && cp base.apk unsigned.apk && (cd dex && zip -q -X ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 unsigned.apk aligned.apk
echo BUILD_OK $(du -h aligned.apk | cut -f1)
