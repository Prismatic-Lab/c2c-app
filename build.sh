#!/bin/sh
# Builds the signed C2C player APK without Gradle (same system as Goya): aapt2 -> javac -> R8 -> align -> apksigner.
# Material Components 1.12 + AndroidX deps: deps/fetch.py + deps/prepare.sh (run automatically when deps/ex is missing).
# Native: android/lib/arm64-v8a/libgoya.so (tinyasr JNI, built by /workspace/work/goya/native; copied in when missing).
# libbergamot_jni.so is NOT in the APK: it ships in the engine-bergamot-enfa pack and is System.load()ed from there.
# Signed with Amir's master key (referenced by path, never copied into this folder):
#   SIGN_KS=/workspace/work/signing/sivr-release.jks (alias sivr, password file SIGN_PASS=/workspace/work/signing/.pass)
set -e
cd $(dirname $0)
VERSION_NAME=0.1.0
VERSION_CODE=1
T=${TOOLS:-/workspace/work/android}
JAVA=$T/jdk/bin; AAPT2=$T/armtools/build-tools/aapt2
AJAR=$T/plat/android-34/android.jar; LIB=$T/bt/android-14/lib
SIGN_KS=${SIGN_KS:-/workspace/work/signing/sivr-release.jks}
SIGN_PASS=${SIGN_PASS:-/workspace/work/signing/.pass}
SIGN_ALIAS=${SIGN_ALIAS:-sivr}
OUT=${OUT:-dist/c2c-$VERSION_NAME.apk}
GOYA_SO=${GOYA_SO:-/workspace/work/goya/app/lib/arm64-v8a/libgoya.so}
[ -f android/lib/arm64-v8a/libgoya.so ] || { mkdir -p android/lib/arm64-v8a && cp $GOYA_SO android/lib/arm64-v8a/; }
[ -f deps/ex/flats.txt ] || { python3 deps/fetch.py >/dev/null && sh deps/prepare.sh; }
rm -rf build && mkdir -p build/res build/gen build/classes build/dex build/lib/arm64-v8a dist
$AAPT2 compile --dir android/res -o build/res/res.zip
$AAPT2 link -I $AJAR --manifest android/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME -A android/assets --no-compress-regex '\.(ttf|zip)$' \
  -c en,fa --auto-add-overlay $(sed "s/^/-R /" deps/ex/flats.txt) -R build/res/res.zip \
  --extra-packages $(paste -sd: deps/ex/packages.txt) --proguard build/aapt-rules.txt \
  -o build/base.apk --java build/gen
LIBJARS=$(paste -sd: deps/ex/jars.txt)
$JAVA/javac -source 8 -target 8 -encoding UTF-8 -nowarn -Xlint:-options -classpath $AJAR:$LIBJARS -d build/classes $(find android/src build/gen -name "*.java")
(cd build/classes && $JAVA/jar cf ../classes.jar .)
$JAVA/java -Xmx2g -cp $LIB/d8.jar com.android.tools.r8.R8 --release --min-api 24 --lib $AJAR \
  --pg-conf android/proguard-rules.pro --pg-conf build/aapt-rules.txt --pg-conf deps/ex/proguard.txt \
  --output build/dex build/classes.jar $(cat deps/ex/jars.txt)
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes*.dex)
cp android/lib/arm64-v8a/libgoya.so build/lib/arm64-v8a/
(cd build && zip -q -0 unsigned.apk lib/arm64-v8a/libgoya.so)
python3 align.py build/unsigned.apk build/aligned.apk
$JAVA/java -jar $LIB/apksigner.jar sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --ks $SIGN_KS --ks-key-alias $SIGN_ALIAS --ks-pass file:$SIGN_PASS --out $OUT build/aligned.apk
rm -f $OUT.idsig
$JAVA/java -jar $LIB/apksigner.jar verify -v $OUT | head -6
ls -la $OUT
