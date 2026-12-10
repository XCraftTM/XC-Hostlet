# Build the app

The build runs in a Docker image that holds the Android SDK, the NDK and Rust. You need Docker and
nothing else.

```sh
git clone https://github.com/XCraftTM/XC-Hostlet
cd XC-Hostlet
./build.sh assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./build.sh testDebugUnitTest
```

`build.sh` expects an image named `xchostlet-build-android`. It needs JDK 21, the Android SDK
(platform 37, build tools 37.0.0), an NDK and a Rust toolchain with the `aarch64-linux-android`
target.

## Your own build and the gateway

The public gateway only accepts the official app: the phone proves with Android Key Attestation
that it is real hardware running an app signed with the project's key. A build signed with your
own key is turned away there.

Run a [gateway of your own](Host-your-own-gateway) and tell it your key:

```sh
# SHA-256 of your signing certificate, without colons, lower case
apksigner verify --print-certs app-debug.apk | grep SHA-256
```

Put that value into the gateway's `HOSTLET_APP_DIGESTS`. Several values, separated by commas, let
both the official app and yours register.

## Releases and CI

`./release.sh 1.1.0` builds the minified, signed APK and checks its signature against the
gateway's. `./release.sh 1.1.0 publish` also tags the commit and creates the GitHub release.
Unit tests and Rust gateway checks also run automatically via GitHub Actions
(`.github/workflows/ci.yml`).

## Layout

| Folder | What is in it |
|---|---|
| `app/` | The Android app (Kotlin, Jetpack Compose, Material 3 Expressive) |
| `core/runtime/` | Java, Node.js and Python runtimes: download, verification, start |
| `core/server/` | Running a server as a process: console, stop, statistics |
| `core/tunnel/` | The phone's side of the gateway connection |
| `core/mcjars/`, `core/data/` | Server software catalogue; the database |
| `native/` | Small C helpers that make programs run from app storage |
| `gateway/` | The gateway (Rust) |
| `docs/PLAN.md` | What was decided and why |
