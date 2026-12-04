#!/bin/sh
# Runs Gradle in the build image with bounded resources (the homelab also runs other services).
# usage: ./build.sh assembleDebug [more gradle args]
cd "$(dirname "$0")"
exec docker run --rm --memory 5g --memory-swap 5g --cpus 6 \
  -e CARGO_HOME=/cache/cargo -v "$PWD:/src" -v xchostlet-cache:/cache xchostlet-build-android \
  sh -c "./gradlew --console=plain $* ; status=\$?; chown -R $(id -u):$(id -g) /src; exit \$status"
