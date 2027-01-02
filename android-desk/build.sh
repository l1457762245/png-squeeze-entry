#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK folder}"
BT="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}"
JAR="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
OUT="${OUT:-build}"
mkdir -p "$OUT"
TEMP=$(mktemp -d "$OUT/tmp.XXXXXX")
trap 'rm -rf "$TEMP"' EXIT
t="$TEMP"
mkdir -p "$t/classes" "$t/java"
"$BT/aapt2" compile --dir res -o "$t/res.zip"
"$BT/aapt2" link --manifest AndroidManifest.xml --rename-manifest-package cn.starboard.aicards -I "$JAR" --java "$t/java" -o "$t/desk.apk" "$t/res.zip"
javac -encoding UTF-8 -g:none -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d "$t/classes" $(find src "$t/java" -name '*.java')
(cd "$t/classes" && zip -q -r ../code.jar .)
"$BT/d8" --release --lib "$JAR" --min-api 28 --output "$t" "$t/code.jar"
(cd "$t" && zip -q -0 desk.apk classes*.dex)
"$BT/zipalign" -f 4 "$t/desk.apk" "$t/aligned.apk"
"$BT/zipalign" -c 4 "$t/aligned.apk"
cp "$t/aligned.apk" "$OUT/AiDesk-unsigned.apk"
"$BT/aapt" dump badging "$OUT/AiDesk-unsigned.apk" >"$OUT/badging.txt"
head -6 "$OUT/badging.txt"
