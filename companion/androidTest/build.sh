#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
BASE=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
SDK=${ANDROID_SDK_ROOT:-/opt/android-sdk}
JAR=${COMPANION_ANDROID_JAR:-$SDK/platforms/android-34/android.jar}
D8=${COMPANION_D8_JAR:-$SDK/build-tools/36.0.0/lib/d8.jar}
BUILD="$BASE/.build/androidTest"
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex"
find "$BASE/androidTest/src" -name '*.java' | LC_ALL=C sort > "$BUILD/sources"
javac --release 8 -classpath "$JAR" -d "$BUILD/classes" @"$BUILD/sources"
aapt2 link -o "$BUILD/test.apk" -I "$JAR" --manifest "$BASE/androidTest/AndroidManifest.xml" -A "$BASE/androidTest/assets"
find "$BUILD/classes" -name '*.class' | LC_ALL=C sort > "$BUILD/classfiles"
java -cp "$D8" com.android.tools.r8.D8 --min-api 26 --lib "$JAR" --output "$BUILD/dex" @"$BUILD/classfiles"
touch -t 198001010000 "$BUILD"/dex/*.dex
(cd "$BUILD/dex" && zip -q -X -j "$BUILD/test.apk" ./*.dex)
zipalign -f 4 "$BUILD/test.apk" "$BUILD/aligned.apk"
apksigner sign --ks "$BASE/.build/debug.keystore" --ks-pass pass:android --key-pass pass:android --out "$BASE/dist/resusfs-ui-tests.apk" "$BUILD/aligned.apk"
apksigner verify "$BASE/dist/resusfs-ui-tests.apk"
