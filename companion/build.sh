#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Dependency-free Android SDK build. Uses native host aapt2/zipalign from PATH.
set -eu
BASE=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SDK=${ANDROID_SDK_ROOT:-/opt/android-sdk}
ANDROID_JAR=${COMPANION_ANDROID_JAR:-$SDK/platforms/android-34/android.jar}
D8=${COMPANION_D8_JAR:-$SDK/build-tools/36.0.0/lib/d8.jar}
BUILD="$BASE/.build"
rm -rf "$BUILD/classes" "$BUILD/dex"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BASE/dist"
command -v aapt2 >/dev/null
command -v zipalign >/dev/null
command -v apksigner >/dev/null
find "$BASE/src" -name '*.java' > "$BUILD/sources"
javac -encoding UTF-8 --release 8 -classpath "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/sources"
aapt2 compile --dir "$BASE/res" -o "$BUILD/resources.zip"
aapt2 link -o "$BUILD/unsigned.apk" -I "$ANDROID_JAR" --manifest "$BASE/AndroidManifest.xml" "$BUILD/resources.zip"
find "$BUILD/classes" -name '*.class' > "$BUILD/classfiles"
java -cp "$D8" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" --output "$BUILD/dex" @"$BUILD/classfiles"
(cd "$BUILD/dex" && zip -q -j "$BUILD/unsigned.apk" ./*.dex)
zipalign -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
if [ ! -f "$BUILD/debug.keystore" ]; then
 keytool -genkeypair -keystore "$BUILD/debug.keystore" -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -keysize 2048 -validity 3650 >/dev/null 2>&1
fi
apksigner sign --ks "$BUILD/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$BASE/dist/resusfs-companion-debug.apk" "$BUILD/aligned.apk"
apksigner verify "$BASE/dist/resusfs-companion-debug.apk"
printf 'Built %s\n' "$BASE/dist/resusfs-companion-debug.apk"
