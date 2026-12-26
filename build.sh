#!/bin/sh
# Builds the APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Point JDK, BT and PLATFORM at a JDK 17, Android build-tools and an android.jar.
set -e

JDK=${JDK:-/workspace/tc/jdk-17.0.13+11}
BT=${BT:-/workspace/tc/bt34/android-14}
PLATFORM=${PLATFORM:-/workspace/tc/plat33/android-13/android.jar}
APP=app
OUT=build
KEYSTORE=${KEYSTORE:-keystore.jks}
KS_PASS=${KS_PASS:-$(cat .keystore-pass 2>/dev/null || true)}
APK_NAME=behance-downloader.apk

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== resources"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLATFORM" \
    --manifest "$APP/AndroidManifest.xml" --java "$OUT/gen" \
    --auto-add-overlay "$OUT/res.zip"

echo "== java"
find "$APP/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JDK/bin/javac" --release 8 -encoding UTF-8 -nowarn -classpath "$PLATFORM" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== dex"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output "$OUT/dex" @"$OUT/classes.txt"

echo "== package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
python3 - "$OUT/unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile, shutil
apk, dex = sys.argv[1], sys.argv[2]
tmp = apk + ".tmp"
with zipfile.ZipFile(apk) as src, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as dst:
    for item in src.infolist():
        dst.writestr(item, src.read(item.filename))
    dst.write(dex, "classes.dex")
shutil.move(tmp, apk)
PY
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "== sign"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --min-sdk-version 24 --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/$APK_NAME"

echo "== identity"
"$BT/aapt2" dump badging "$OUT/$APK_NAME" | head -6
sha256sum "$OUT/$APK_NAME"
