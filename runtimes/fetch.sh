#!/bin/sh
# Fetches the Java runtimes that are packaged into the app (OpenJDK built for Android by
# AngelAuraMC, GPLv2 with Classpath Exception) into app/src/main/assets/java. They are not kept in
# git; the checksums next to this script pin exactly which files go into a build.
# usage: runtimes/fetch.sh          (called by build.sh; does nothing when everything is there)
set -e
cd "$(dirname "$0")/.."
OUT=app/src/main/assets/java
mkdir -p "$OUT"
while read -r sum name; do
  [ -n "$name" ] || continue
  file="$OUT/$name"
  if [ -f "$file" ] && [ "$(sha256sum "$file" | cut -d' ' -f1)" = "$sum" ]; then continue; fi
  major=$(echo "$name" | sed 's/^jre\([0-9]*\)-.*/\1/')
  echo "fetching $name"
  curl -fsSL -o "$file.part" "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre$major/$name"
  if [ "$(sha256sum "$file.part" | cut -d' ' -f1)" != "$sum" ]; then
    echo "checksum of $name does not match runtimes/checksums.sha256 (upstream replaced the file?)" >&2
    rm -f "$file.part"; exit 1
  fi
  mv "$file.part" "$file"
done < runtimes/checksums.sha256
