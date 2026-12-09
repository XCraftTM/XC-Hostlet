#!/bin/sh
# Runs Gradle in the build image with bounded resources (the homelab also runs other services).
# usage: ./build.sh assembleDebug [more gradle args]
cd "$(dirname "$0")"
# Java runtimes are downloaded by the app when a server needs one. A build that carries them
# instead (no downloads of native code, e.g. for a store that requires it): HOSTLET_BUNDLE_JAVA=1.
if [ "$HOSTLET_BUNDLE_JAVA" = "1" ]; then runtimes/fetch.sh || exit 1; else rm -rf app/src/main/assets/java; fi
exec docker run --rm --memory 5g --memory-swap 5g --cpus 6 \
  -e CARGO_HOME=/cache/cargo -v "$PWD:/src" -v xchostlet-cache:/cache xchostlet-build-android \
  sh -c "./gradlew --console=plain $* ; status=\$?; chown -R $(id -u):$(id -g) /src; exit \$status"
