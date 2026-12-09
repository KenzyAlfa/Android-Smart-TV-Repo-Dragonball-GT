#!/bin/bash
# Build APK manual (tanpa Gradle).
#
# Alasan: Gradle daemon tidak bisa jalan di VM ini — setiap build gagal
# dengan "Could not receive a message from the daemon" (transport daemon
# rusak di sandbox ini; sudah dites sampai ke proyek Gradle kosong).
# Pipeline ini memakai tool Android SDK langsung: aapt2 + javac + d8 +
# zipalign + apksigner. Hasilnya identik dengan `gradle assembleDebug`
# untuk proyek sekecil ini (tanpa dependensi eksternal).
#
# Jalankan HANYA saat tidak ada render Blender/Remotion berjalan.
set -e

PROJ=~/workspace/android-smart-tv-dragonball-gt/app
SDK=~/android-sdk
JDKDIR=$(ls -d ~/tools/jdk-17*/ | head -n1)
export JAVA_HOME="$JDKDIR"
export PATH="$JDKDIR/bin:$SDK/build-tools/34.0.0:$SDK/platform-tools:$PATH"

OUT=~/workspace/android-smart-tv-dragonball-gt/build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
AAPT2="$SDK/build-tools/34.0.0/aapt2"

echo "== 1. aapt2 compile resources =="
"$AAPT2" compile --dir "$PROJ/app/src/main/res" -o "$OUT/compiled.zip"

echo "== 2. aapt2 link + R.java =="
"$AAPT2" link -o "$OUT/app.unaligned.apk" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  -I "$SDK/platforms/android-34/android.jar" \
  -A "$PROJ/app/src/main/assets" \
  --java "$OUT/gen" \
  --min-sdk-version 21 --target-sdk-version 34 \
  --version-code 2 --version-name "3.0.1-dragonball" \
  "$OUT/compiled.zip"

echo "== 3. javac =="
find "$PROJ/app/src/main/java" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -cp "$SDK/platforms/android-34/android.jar" \
  -d "$OUT/classes" @"$OUT/sources.txt" \
  "$OUT/gen/io/github/maxhayim/adblocking/R.java"

echo "== 4. d8 (dex) =="
(cd "$OUT/classes" && jar --create --file "$OUT/classes.jar" .)
"$SDK/build-tools/34.0.0/d8" --min-api 21 \
  --lib "$SDK/platforms/android-34/android.jar" \
  --output "$OUT/dex" "$OUT/classes.jar"

echo "== 5. tambah classes.dex ke APK =="
(cd "$OUT/dex" && zip -q -r "$OUT/app.unaligned.apk" classes.dex)

echo "== 6. zipalign =="
"$SDK/build-tools/34.0.0/zipalign" -f 4 "$OUT/app.unaligned.apk" "$OUT/app.apk"

echo "== 7. keystore debug (sekali) + apksigner =="
KEYSTORE=~/workspace/android-smart-tv-dragonball-gt/debug.keystore
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android -dname "CN=Android Debug,O=Android,C=US"
fi
"$SDK/build-tools/34.0.0/apksigner" sign --ks "$KEYSTORE" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/CleanYourTV-debug.apk" "$OUT/app.apk"
"$SDK/build-tools/34.0.0/apksigner" verify -v "$OUT/CleanYourTV-debug.apk"

echo "== hasil =="
ls -la "$OUT/CleanYourTV-debug.apk"
echo BUILD_DONE
