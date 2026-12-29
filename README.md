# Radioteka — build archive (1.3)

Android radio app for Egyptian stations. Pure Java, no AndroidX, no Gradle.
Package `com.radioteka.app`, versionCode 4, versionName 1.3, minSdk 26, targetSdk 36.

## Reconstruction note

The 1.4 to 1.7 changes in this repository were reconstructed from the delivery
log and verified stream checks after the original source tree was lost, so this
tree is not a byte-for-byte copy of the APKs that shipped. The 42-station list
of 1.7 was recovered exactly from the web build. Signing keys are not included:
a build from this tree is signed with a key you generate, so it is debug-signed
and cannot update an existing install.

## What is in this archive

- `AndroidManifest.xml`, `src/`, `res/`, `assets/` — the full source of 1.3
- `assets/stations.json` — 44 verified stations (name, category, stream URL, optional logo)
- `assets/logos/` — 16 real station logos, 96x96 PNG. Stations without a logo get a
  coloured circle with the first letter of the name (LogoLoader draws it).
- `assets/fonts/` — Tajawal regular + bold
- `keystore/radioteka.keystore` — the app signing keystore (alias `radioteka`)
- `keystore/keystore.pass` — the store/key password, one line
- `tools/build.sh`, `tools/sign.sh` — the exact build and signing commands

## Signing — do not change the key

Certificate SHA-256:
`5230be8130673a9234b8c8849c1ee1544c36d0eef99f42ef87a4535021e14e05`

1.1 was signed with `c41e01db...1595`, a key that was lost. 1.2 and 1.3 use the
key above. Every future build must keep using this keystore, otherwise the user
has to uninstall the app and loses their favourites.

## Toolchain

Needed once per machine (no Android Studio, no Gradle):

- JDK 17 — https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse?project=jdk
- Build tools 36.0.0 — https://dl.google.com/android/repository/build-tools_r36_linux.zip
  (unzips to `android-16/`)
- Platform android-36 — https://dl.google.com/android/repository/platform-36_r01.zip

Then set `BT` (build-tools dir), `PLATFORM` (`platforms/android-36/android.jar`)
and `JDK` at the top of `tools/build.sh` and `tools/sign.sh`.

## Build steps (what the scripts do)

```
aapt2 compile --dir res -o compiled.zip
aapt2 link -o app-unaligned.apk -I $PLATFORM --manifest AndroidManifest.xml \
      -A assets --java gen --min-sdk-version 26 --target-sdk-version 36 compiled.zip
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $PLATFORM -d classes \
      gen/com/radioteka/app/R.java src/com/radioteka/app/*.java
d8 --min-api 26 --lib $PLATFORM --output dex classes/com/radioteka/app/*.class
cp app-unaligned.apk app-dex.apk && (cd dex && zip -q ../app-dex.apk classes.dex)
zipalign -f -p 4 app-dex.apk radioteka.apk
apksigner sign --ks keystore/radioteka.keystore --ks-pass file:keystore/keystore.pass \
      --key-pass file:keystore/keystore.pass radioteka.apk
```

Bump `android:versionCode` and `android:versionName` in `AndroidManifest.xml`
for every release.

## Code map

- `MainActivity` — one screen: header, category chips, search, station list, bottom player.
  All views are built in Java, RTL layout, dark gradient (#1A1A2E -> #16213E), accent #E94560.
- `PlayerService` — foreground service, MediaPlayer, audio focus, noisy receiver,
  `MediaSession` (lock screen / quick settings / Bluetooth buttons), media notification.
- `Stations` — loads `assets/stations.json`.
- `LogoLoader` — logo bitmap cache, letter-avatar fallback.
- `Station` — data holder.

## Known limitations

- No device test harness in this environment; every release so far was verified by
  build, signature, manifest and dex inspection only.
- Stream URLs were verified reachable when 1.1 was built. Dead stations should be
  re-checked before a rebuild that changes the list.


## Signing your own build

This source-only archive does not include the original signing keystore or its password. To sign a build with a key you control, create a new keystore (the command prompts for passwords and certificate details):

```sh
mkdir -p keystore
keytool -genkeypair -v -keystore keystore/radioteka.keystore \
  -alias radioteka -keyalg RSA -keysize 2048 -validity 10000
```

The supplied `tools/sign.sh` expects the keystore at `keystore/radioteka.keystore` and the store/key password in `keystore/keystore.pass` as a single line. Create that password file yourself with the password you chose, then run the signing script. Keep both files private and out of source-control or shared archives. A newly generated key will not match the signing certificate used by previously installed releases, so Android cannot install it as an in-place update of those releases.
