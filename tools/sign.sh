#!/bin/bash
set -e
cd "$(dirname "$0")/.."
JDK=${JDK:-/path/to/jdk17}
export PATH=$JDK/bin:$PATH
BT=${BT:-/path/to/build-tools}
cp app-unaligned.apk app-dex.apk
(cd dex && zip -q ../app-dex.apk classes.dex)
"$BT/zipalign" -f -p 4 app-dex.apk radioteka.apk
PASS=$(cat keystore/keystore.pass)
"$BT/apksigner" sign --ks keystore/radioteka.keystore --ks-pass "pass:$PASS" --key-pass "pass:$PASS" radioteka.apk
echo "=== verify"
"$BT/apksigner" verify --print-certs radioteka.apk | head -3
"$BT/apksigner" verify --verbose radioteka.apk | grep -E "Verified using v[123] scheme|Number of signers"
echo "=== badging"
"$BT/aapt2" dump badging radioteka.apk | grep -E "^(package|minSdkVersion|targetSdkVersion|application-label)"
echo "=== contents"
unzip -l radioteka.apk | tail -3
echo -n "logos: "; unzip -l radioteka.apk | grep -cE "assets/logos/"
echo -n "zipalign: "; "$BT/zipalign" -c 4 radioteka.apk && echo clean
ls -la radioteka.apk
cp radioteka.apk /downloads/
ls -la /downloads/radioteka.apk
