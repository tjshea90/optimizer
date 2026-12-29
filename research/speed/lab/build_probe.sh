#!/bin/bash
# Builds the probe and its stand-in "apps that stay" (hog1..hog5) with plain SDK tools into $1.
set -e
OUT=${1:?folder}; HERE=$(cd "$(dirname "$0")" && pwd)/probe; W=$(mktemp -d)
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1); AJ=$ANDROID_HOME/platforms/android-29/android.jar
mkdir -p "$OUT" "$W/c" "$W/d"
"$BT/aapt2" compile --dir "$HERE/res" -o "$W/res.zip"
javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -d "$W/c" $(find "$HERE" -name '*.java')
"$BT/d8" --release --min-api 29 --lib "$AJ" --output "$W/d" $(find "$W/c" -name '*.class')
keytool -genkeypair -keystore "$W/k.jks" -storepass lablab -alias lab -keyalg RSA -validity 1000 -dname CN=lab 2>/dev/null
for p in probe hog1 hog2 hog3 hog4 hog5; do
  "$BT/aapt2" link -I "$AJ" --manifest "$HERE/AndroidManifest.xml" --rename-manifest-package com.tj.optimized.$p -o "$W/$p.0" "$W/res.zip"
  (cd "$W/d" && zip -q -j "$W/$p.0" classes.dex)
  "$BT/zipalign" -f 4 "$W/$p.0" "$W/$p.1"
  "$BT/apksigner" sign --v4-signing-enabled false --ks "$W/k.jks" --ks-pass pass:lablab --out "$OUT/$p.apk" "$W/$p.1"
done
ls -l "$OUT"
