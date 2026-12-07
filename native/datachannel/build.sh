#!/bin/sh
# Builds Geyser's WebRTC library (libdatachannel-java) for Android and puts it where the app
# packages it: app/src/main/jniLibs/arm64-v8a/libdatachannel-java.so.
#
# Geyser needs this library for Bedrock players (NetherNet) and ships it for desktop systems only.
# The app points Geyser at this build with -Dlibdatachannel.native.datachannel-java.path.
# The commit must match the libdatachannel-java version in Geyser's gradle/libs.versions.toml.
#
# Needs docker (the upstream build runs in ghcr.io/pschichtel/cross-build/android) and a JDK.
set -eu
COMMIT="${1:-fd6ffdd}"   # libdatachannel-java 0.24.6.0 snapshot of 2026-12-01 (Geyser 2.12.1-b1321)
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${WORK:-$HERE/build}"
[ -d "$WORK/.git" ] || git clone https://github.com/opencollab-incubator/libdatachannel-java "$WORK"
cd "$WORK"
git fetch -q origin && git checkout -q "$COMMIT"
git submodule update --init --recursive
# Android 15+ devices may use 16 KB memory pages; the NDK the upstream build uses still links for 4 KB.
grep -q max-page-size jni/build.sh || sed -i 's|    "-DANDROID_STL=c++_static"|    "-DANDROID_STL=c++_static"\n    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384"|' jni/build.sh
./gradlew compileNativeForAndroidArm64V8a \
  -Plibdatachannel.targets=android-arm64-v8a -Plibdatachannel.build-release-binaries=true
OUT="$HERE/../../app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT"
cp build/dockcross/android-arm64-v8a/native/libdatachannel-java.so "$OUT/"
echo "done: $OUT/libdatachannel-java.so"
