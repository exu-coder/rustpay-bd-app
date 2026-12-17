#!/usr/bin/env bash
set -euo pipefail

# Manual APK build (no Gradle required)
# Requires: java/javac/keytool and Android SDK build-tools + platform

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build-manual"
SDK="${ANDROID_SDK_ROOT:-/usr/lib/android-sdk}"
PLATFORM="$SDK/platforms/android-36/android.jar"
BT="$SDK/build-tools/35.0.0"

AAPT2="$BT/aapt2"
D8="$BT/d8"
ZIPALIGN="$BT/zipalign"
APKSIGNER="$BT/apksigner"

for tool in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
  if [ ! -x "$tool" ]; then
    echo "Missing tool: $tool" >&2
    exit 1
  fi
done
if [ ! -f "$PLATFORM" ]; then
  echo "Missing platform jar: $PLATFORM" >&2
  exit 1
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/obj" "$BUILD/apk" "$BUILD/compiled"

echo "==> Compiling resources..."
"$AAPT2" compile --dir "$APP/src/main/res" -o "$BUILD/compiled/res.zip"

echo "==> Linking resources..."
"$AAPT2" link \
  -I "$PLATFORM" \
  --manifest "$APP/src/main/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  -o "$BUILD/apk/base.apk" \
  "$BUILD/compiled/res.zip" \
  --auto-add-overlay

echo "==> Compiling Java..."
find "$APP/src/main/java" -name "*.java" > "$BUILD/sources.txt"
find "$BUILD/gen" -name "*.java" >> "$BUILD/sources.txt"
javac -source 17 -target 17 \
  -classpath "$PLATFORM" \
  -d "$BUILD/obj" \
  @"$BUILD/sources.txt" 2>&1

echo "==> Dexing..."
# collect classes (including inner classes)
find "$BUILD/obj" -name "*.class" > "$BUILD/classes.txt"
# d8 takes class files as args
mapfile -t CLASS_FILES < "$BUILD/classes.txt"
"$D8" --lib "$PLATFORM" --output "$BUILD/apk" "${CLASS_FILES[@]}"

echo "==> Packaging APK..."
# base.apk already has resources+manifest; add classes.dex
cd "$BUILD/apk"
if [ -f classes.dex ]; then
  zip -u base.apk classes.dex >/dev/null
else
  echo "classes.dex not found!" >&2
  exit 1
fi

echo "==> Zipalign..."
cd "$ROOT"
"$ZIPALIGN" -f -p 4 "$BUILD/apk/base.apk" "$BUILD/apk/aligned.apk"

echo "==> Signing..."
KEYSTORE="$BUILD/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass android \
    -alias androiddebugkey \
    -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=SMS Relay Debug,O=SMSRelay,C=US" >/dev/null 2>&1
fi

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias androiddebugkey \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$BUILD/sms-payment-relay.apk" \
  "$BUILD/apk/aligned.apk"

echo "==> Done!"
ls -lh "$BUILD/sms-payment-relay.apk"
echo "APK: $BUILD/sms-payment-relay.apk"
