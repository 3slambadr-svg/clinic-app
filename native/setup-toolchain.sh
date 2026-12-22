#!/usr/bin/env bash
# تنزيل أدوات البناء (JDK 17 + Android SDK build-tools 34 + platform 34) في /workspace.
# مرة واحدة على أي جهاز/ساندبوكس جديد.
set -e
mkdir -p /workspace/tools /workspace/android-sdk

if [ ! -d /workspace/tools/jdk-17.0.21.1+2 ]; then
  echo "== JDK 17"
  curl -sSL -o /workspace/tools/jdk17.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
  tar xzf /workspace/tools/jdk17.tar.gz -C /workspace/tools
fi

if [ ! -f /workspace/android-sdk/platforms/android-34/android.jar ]; then
  echo "== platform 34"
  curl -sSL -o /workspace/tools/plat34.zip "https://dl.google.com/android/repository/platform-34-ext7_r03.zip"
  rm -rf /tmp/plat34 && unzip -q -o /workspace/tools/plat34.zip -d /tmp/plat34
  mkdir -p /workspace/android-sdk/platforms/android-34
  cp /tmp/plat34/android-34/android.jar /workspace/android-sdk/platforms/android-34/
fi

if [ ! -x /workspace/android-sdk/build-tools/34.0.0/aapt2 ]; then
  echo "== build-tools 34"
  curl -sSL -o /workspace/tools/bt34.zip "https://dl.google.com/android/repository/build-tools_r34-linux.zip"
  rm -rf /tmp/bt34 && unzip -q -o /workspace/tools/bt34.zip -d /tmp/bt34
  mkdir -p /workspace/android-sdk/build-tools/34.0.0
  cp -r /tmp/bt34/*/. /workspace/android-sdk/build-tools/34.0.0/
fi

echo "OK — الأدوات جاهزة. شغّل ./build.sh"
