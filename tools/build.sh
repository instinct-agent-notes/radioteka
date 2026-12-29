#!/bin/bash
set -e
cd "$(dirname "$0")/.."
JDK=${JDK:-/path/to/jdk17}
export PATH=$JDK/bin:$PATH
BT=${BT:-/path/to/build-tools}
PLATFORM=${PLATFORM:-/path/to/android-36/android.jar}
rm -rf gen classes dex compiled.zip app-unaligned.apk
mkdir -p gen classes dex
"$BT/aapt2" compile --dir res -o compiled.zip
echo "compile ok"
"$BT/aapt2" link -o app-unaligned.apk -I "$PLATFORM" --manifest AndroidManifest.xml -A assets --java gen --min-sdk-version 26 --target-sdk-version 36 compiled.zip
echo "link ok"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$PLATFORM" -d classes gen/com/radioteka/app/R.java src/com/radioteka/app/*.java
echo "javac ok"
"$BT/d8" --min-api 26 --lib "$PLATFORM" --output dex classes/com/radioteka/app/*.class
echo "d8 ok"
ls -la dex/classes.dex app-unaligned.apk
