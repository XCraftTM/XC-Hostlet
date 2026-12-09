#!/bin/sh
# Builds a release of the app and publishes it on GitHub, where Obtainium finds it.
# usage: ./release.sh 1.2.3            build XC-Hostlet-1.2.3.apk and check it
#        ./release.sh 1.2.3 publish    ...and create the GitHub release v1.2.3 with it
# The version code follows from the version (1.2.3 -> 10203), so it always grows with it.
set -e
cd "$(dirname "$0")"
VERSION="$1"
echo "$VERSION" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$' || { echo "usage: $0 <major.minor.patch> [publish]" >&2; exit 1; }
CODE=$(echo "$VERSION" | awk -F. '{ print $1 * 10000 + $2 * 100 + $3 }')
[ -f .signing/hostlet.jks ] || { echo "the signing key .signing/hostlet.jks is missing" >&2; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "commit your changes first" >&2; exit 1; }

./build.sh testDebugUnitTest assembleRelease "-Phostlet.versionName=$VERSION" "-Phostlet.versionCode=$CODE"
OUT="app/build/outputs/apk/release/XC-Hostlet-$VERSION.apk"
cp app/build/outputs/apk/release/app-release.apk "$OUT"

# The gateway only accepts apps signed with the key it knows: refuse to publish anything else.
WANT=$(grep -o 'HOSTLET_APP_DIGESTS:-[0-9a-f]*' gateway/compose.yml | cut -d- -f2)
GOT=$(docker run --rm -v "$PWD/app/build/outputs/apk/release:/apk:ro" xchostlet-build-android sh -c \
  "\$ANDROID_HOME/build-tools/*/apksigner verify --print-certs /apk/XC-Hostlet-$VERSION.apk" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
[ "$WANT" = "$GOT" ] || { echo "signed with $GOT, but the gateway expects $WANT" >&2; exit 1; }
echo "built $OUT ($(du -h "$OUT" | cut -f1)), version code $CODE, signature ok"

[ "$2" = "publish" ] || { echo "not published (add 'publish' to create the GitHub release)"; exit 0; }
git tag "v$VERSION"
git push origin "v$VERSION"
gh release create "v$VERSION" "$OUT" --title "XC Hostlet $VERSION" --generate-notes --latest
