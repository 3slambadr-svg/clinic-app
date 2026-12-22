#!/usr/bin/env bash
# بناء APK موقّع للتطبيق — أمر واحد.
# الاستخدام: ./build.sh   (المخرجات في build/clinic-<version>.apk)
set -e

export JAVA_HOME=/workspace/tools/jdk-17.0.21.1+2
export PATH="$JAVA_HOME/bin:$PATH"

BT=/workspace/android-sdk/build-tools/34.0.0
AJ=/workspace/android-sdk/platforms/android-34/android.jar
KS=/workspace/apk-build/clinic-release.jks
KSPW=/workspace/apk-build/keystore-password.txt

VERSION_NAME="${VERSION_NAME:-1.0.0-stage1}"
VERSION_CODE="${VERSION_CODE:-1}"

cd "$(dirname "$0")"
rm -rf build
mkdir -p build/gen build/classes build/dex

# ---- درايف: مكان واحد للـclient id (drive-client-id.txt) بيغذّي المانيفست والكود ----
CID="$(tr -d '[:space:]' < drive-client-id.txt 2>/dev/null || true)"
if [ -z "$CID" ]; then
  DRIVE_SCHEME="com.drbadr.clinic"
else
  # جوجل بتطلب الـprefix من غير لاحقة .apps.googleusercontent.com
  DRIVE_ID="${CID%.apps.googleusercontent.com}"
  DRIVE_SCHEME="com.googleusercontent.apps.$DRIVE_ID"
fi
sed "s|__DRIVE_SCHEME__|$DRIVE_SCHEME|g" AndroidManifest.template.xml > build/AndroidManifest.xml
cat > build/gen/DriveConfig.java <<EOF
package com.drbadr.clinic;

/** مولَّد من build.sh — المصدر الوحيد هو drive-client-id.txt. */
final class DriveConfig {
    static final String CLIENT_ID = "$CID";
    static final String CLIENT_BARE = "$DRIVE_ID";
    static final String SCHEME = "$DRIVE_SCHEME";
    static final String REDIRECT = SCHEME + ":/oauth2redirect";
    private DriveConfig() { }
}
EOF

echo "== aapt2 compile"
"$BT/aapt2" compile --dir res -o build/res.zip

echo "== aapt2 link"
"$BT/aapt2" link -o build/app-unsigned.apk -I "$AJ" \
  --manifest build/AndroidManifest.xml --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -A assets \
  build/res.zip

echo "== javac"
find src build/gen -name '*.java' > build/sources.txt
if ! javac -nowarn -encoding UTF-8 -source 11 -target 11 -cp "$AJ" -d build/classes @build/sources.txt 2> build/javac.log; then
  grep -v -E 'bootstrap class path|system modules path' build/javac.log || true
  echo "BUILD FAILED (javac)"
  exit 1
fi

echo "== d8"
"$BT/d8" --lib "$AJ" --min-api 26 --output build/dex $(find build/classes -name '*.class')

echo "== package"
( cd build/dex && zip -q ../app-unsigned.apk classes.dex )
"$BT/zipalign" -f -p 4 build/app-unsigned.apk build/app-aligned.apk

echo "== sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass "file:$KSPW" --key-pass "file:$KSPW" \
  --out "build/clinic-$VERSION_NAME.apk" build/app-aligned.apk
"$BT/apksigner" verify --print-certs "build/clinic-$VERSION_NAME.apk" | head -6

ls -l "build/clinic-$VERSION_NAME.apk"
echo "DONE build/clinic-$VERSION_NAME.apk"
