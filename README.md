# XC Hostlet

Run Minecraft servers on your Android phone and let friends join from anywhere. No rented
server and no PC that has to stay on: the phone is the server.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="56">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/XCraftTM/XC-Hostlet)

## Install and update

XC Hostlet is published here on GitHub, not in an app store.

- **With Obtainium (recommended):** install [Obtainium](https://obtainium.imranr.dev), then tap
  the badge above on your phone. Obtainium installs the app and keeps it up to date.
- **By hand:** download `XC-Hostlet-<version>.apk` from the
  [latest release](https://github.com/XCraftTM/XC-Hostlet/releases/latest) and open it. Updates
  are installed the same way; your servers stay.

Requirements: Android 8.0 or newer on a 64-bit ARM phone. A server needs memory: 6 GB of RAM in
the phone is a comfortable start for a small Paper server.

## What it does

- **Servers:** Paper, Purpur, Leaf, Fabric, Forge, NeoForge, Velocity and more (the list comes
  from [mcjars.app](https://mcjars.app)), plus [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin).
  A guided setup picks the software, version and memory.
- **Apps:** Node.js and Python projects (bots and the like) run next to the servers.
- **Reachable from anywhere:** every server can get an address of its own through the XC Hostlet
  gateway; in the same Wi-Fi it works without.
- **Content:** plugins, mods and modpacks from Modrinth, with updates.
- **Players:** who is online, whitelist, operators and bans; each player's health, inventory,
  position and statistics; kick, teleport, give items and more, also for several at once.
- **Worlds and backups:** several worlds per server, import and export, scheduled backups, a
  live world map (BlueMap).
- **On its own:** restart after a crash, sleep while nobody plays and wake on the first join,
  scheduled tasks, start when the phone starts.
- **Bedrock and voice:** Bedrock players (Geyser) and proximity voice chat at the flip of a
  switch.
- **Statistics:** CPU, memory, network, players, temperature and battery for up to a year.

The Java runtimes, Node.js, Python and Pumpkin are downloaded when a server needs them, each
checked against a checksum. That keeps the app at about 10 MB.

## Build

The build runs in a Docker image with the Android SDK, NDK and Rust; nothing else is needed.

```sh
./build.sh assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./build.sh testDebugUnitTest
./release.sh 1.0.0                  # minified, signed release APK (add "publish" to release it)
```

Every build is signed with the key in `.signing/` (not in the repository). The gateway only
accepts apps signed with a key it knows, so a build with your own key needs your own gateway
(see [gateway/README.md](gateway/README.md)).

The layout of the project and what was decided why is in [docs/PLAN.md](docs/PLAN.md).

## Privacy and licenses

The privacy policy and the licenses of everything the app contains or downloads are in the app
under Settings > About, and in `app/src/main/assets/about` and `app/src/main/assets/licenses`.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
