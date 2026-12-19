#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME=/opt/homebrew/opt/openjdk@17; export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/android-sdk; BT=$SDK/build-tools/30.0.3; JAR=$SDK/platforms/android-30/android.jar
rm -rf build && mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets --min-sdk-version 28 --target-sdk-version 30 --version-code "${VERSION_CODE:-2}" --version-name "${VERSION_NAME:-1.0.1}" build/res.zip
javac -source 8 -target 8 -Xlint:-options,-deprecation -cp "$JAR" -d build/classes src/dev/carlauncher/*.java
$BT/d8 --lib "$JAR" --min-api 28 --output build/dex build/classes/dev/carlauncher/*.class
cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes.dex)
$BT/zipalign -f 4 build/unaligned.apk build/aligned.apk
# Release builds: KEYSTORE=/path/to.jks KEYSTORE_PASS=... bash build.sh   (otherwise a throwaway debug key is used)
if [ -n "${KEYSTORE:-}" ]; then
  $BT/apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --key-pass env:KEYSTORE_PASS --ks-key-alias "${KEY_ALIAS:-carmode}" --out CarMode.apk build/aligned.apk
else
  [ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=CarMode" >/dev/null 2>&1
  $BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out CarMode.apk build/aligned.apk
fi
$BT/apksigner verify CarMode.apk && ls -la CarMode.apk
