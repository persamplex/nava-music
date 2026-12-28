#!/bin/bash
set -e
export JAVA_HOME=$HOME/workspace/android-tools/jdk17
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/android-tools/sdk
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-34/android.jar
PROJ=$HOME/workspace/projects/nava-android
OUT=$PROJ/build-manual
rm -rf $OUT; mkdir -p $OUT/classes $OUT/dex $OUT/gen
# resources + manifest
$BT/aapt2 compile --dir $PROJ/app/src/main/res -o $OUT/res.zip
$BT/aapt2 link -o $OUT/base.apk -I $AJ --manifest $PROJ/app/src/main/AndroidManifest.xml \
  $OUT/res.zip --java $OUT/gen --min-sdk-version 26 --target-sdk-version 34
# kotlin compile (include kotlin-stdlib runtime later via d8)
$HOME/workspace/android-tools/kotlinc/bin/kotlinc -cp $AJ -d $OUT/classes \
  $PROJ/app/src/main/java/ir/nava/music/*.kt
# dex with kotlin stdlib
$BT/d8 --lib $AJ --min-api 26 --output $OUT/dex \
  $(find $OUT/classes -name '*.class') \
  $HOME/workspace/android-tools/kotlinc/lib/kotlin-stdlib.jar
cd $OUT && cp base.apk unsigned.apk && zip -q unsigned.apk -j dex/classes.dex
$BT/zipalign -f 4 unsigned.apk aligned.apk
if [ ! -f $PROJ/debug.keystore ]; then
  keytool -genkeypair -keystore $PROJ/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
mkdir -p $HOME/workspace/your_files/nava-music
$BT/apksigner sign --ks $PROJ/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out $HOME/workspace/your_files/nava-music/nava-music.apk aligned.apk
$BT/apksigner verify --print-certs $HOME/workspace/your_files/nava-music/nava-music.apk | head -2
$BT/aapt2 dump badging $HOME/workspace/your_files/nava-music/nava-music.apk | head -8
ls -lh $HOME/workspace/your_files/nava-music/nava-music.apk
