#!/usr/bin/env bash
# Builds and signs the APK without Gradle, using the Android SDK's own tools.
#
# Tools are found in $ANDROID_HOME (build-tools + platforms) unless overridden:
#   AAPT2, D8 (or DX_JAR), ANDROID_JAR
# SIGNER_JAR must point at uber-apk-signer.jar (signs with its built-in debug key,
# so every release has the same signature and installs over the previous one).
set -euo pipefail
cd "$(dirname "$0")"

# shellcheck disable=SC1091
source version.properties
PKG=dev.mmrock9.azahar3dtoggle
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"

if [ -z "${AAPT2:-}" ] || { [ -z "${D8:-}" ] && [ -z "${DX_JAR:-}" ]; }; then
  BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
  AAPT2="${AAPT2:-$BT/aapt2}"
  D8="${D8:-$BT/d8}"
fi
if [ -z "${ANDROID_JAR:-}" ]; then
  ANDROID_JAR="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar"
fi
: "${SIGNER_JAR:?Set SIGNER_JAR to the path of uber-apk-signer.jar}"

echo "Building Azahar 3D Toggle $versionName (code $versionCode)"
echo "  aapt2: $AAPT2"
echo "  android.jar: $ANDROID_JAR"

rm -rf build && mkdir -p build/classes

# Manifest with package + version filled in
sed "s#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$PKG\" android:versionCode=\"$versionCode\" android:versionName=\"$versionName\">\n    <uses-sdk android:minSdkVersion=\"26\" android:targetSdkVersion=\"34\" />#" \
  app/src/main/AndroidManifest.xml > build/AndroidManifest.xml

"$AAPT2" compile --dir app/src/main/res -o build/res.zip
"$AAPT2" link -o build/base.apk -I "$ANDROID_JAR" --manifest build/AndroidManifest.xml build/res.zip

javac -nowarn -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_JAR" \
  -d build/classes $(find app/src/main/java -name '*.java')

if [ -n "${DX_JAR:-}" ]; then
  java -cp "$DX_JAR" com.android.dx.command.Main --dex --min-sdk-version=26 \
    --output=build/classes.dex build/classes
else
  (cd build/classes && jar cf ../classes.jar .)
  "$D8" --release --min-api 26 --lib "$ANDROID_JAR" --output build build/classes.jar
fi

(cd build && zip -q -j base.apk classes.dex)
java -jar "$SIGNER_JAR" -a build/base.apk -o build/signed --allowResign
cp build/signed/base-aligned-debugSigned.apk "build/Azahar3DToggle-$versionName.apk"
echo "Built build/Azahar3DToggle-$versionName.apk"
