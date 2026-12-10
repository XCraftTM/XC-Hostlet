<div align="center">

# XC Hostlet

**Your phone is the server.**

Run Minecraft servers on an Android phone and let friends join from anywhere.<br>
No rented server, no PC that has to stay on.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="96">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/XCraftTM/XC-Hostlet)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)
![64-bit ARM](https://img.shields.io/badge/CPU-arm64-555)
![App size](https://img.shields.io/badge/app-about%2010%20MB-555)
![Material 3 Expressive](https://img.shields.io/badge/design-Material%203%20Expressive-6750a4)
![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)

<br>

<img src="docs/images/wizard.png" alt="Creating a server" width="24%">
<img src="docs/images/features.png" alt="Server features" width="24%">
<img src="docs/images/review.png" alt="Review and Minecraft EULA" width="24%">
<img src="docs/images/system.png" alt="System load, storage and web dashboard" width="24%">

</div>

<br>

## Highlights

<table>
<tr>
<td width="50%" valign="top">

### Every kind of server

Paper, Purpur, Leaf, Folia, Fabric, Forge, NeoForge, Velocity and more: the list comes from
[mcjars.app](https://mcjars.app) and is always current. Plus
[Pumpkin](https://github.com/Pumpkin-MC/Pumpkin), the server written in Rust.

A guided setup picks software, version and memory, and never offers more memory than the
phone can spare.

</td>
<td width="50%" valign="top">

### Reachable from anywhere

Every server can get an address of its own through the XC Hostlet gateway. No port
forwarding, no router settings. In the same Wi-Fi it works without it.

Bedrock players (Geyser) and proximity voice chat are one switch each.

</td>
</tr>
<tr>
<td valign="top">

### Players at a glance

Who is online, who may join, who may not. Each player's health, live-synced game mode,
inventory with the game's item pictures, position and statistics.

Kick, ban, teleport, give items, send a title: for one player or several at once, also
while the server is stopped.

</td>
<td valign="top">

### It looks after itself

Restarts after a crash and tells you why it crashed. Updates server builds automatically,
sleeps while nobody plays and wakes on the first join. Scheduled backups, restarts and
commands. Starts with the phone if you want.

Warns before storage runs out or the phone gets too hot.

</td>
</tr>
<tr>
<td valign="top">

### Plugins, mods and modpacks

Search and install from Modrinth, with updates. Switch a server to another Minecraft
version, or to another software altogether, with a backup made first and add-ons moved
along where they exist.

</td>
<td valign="top">

### Worlds, backups and a live map

Several worlds per server, import and export, pre-generation. Backups on a schedule and
before every risky step. A live world map (BlueMap) that also opens while the server is
stopped.

</td>
</tr>
<tr>
<td valign="top">

### Statistics for a year

CPU, memory, network, players, temperature and battery, per minute at first and per
quarter of an hour later. Pick any day and time, touch a chart to read the values.

</td>
<td valign="top">

### More than Minecraft

Node.js and Python projects (bots and the like) run next to the servers, with their own
console, environment and dependencies.

</td>
</tr>
</table>

## Install and update

XC Hostlet is published here on GitHub, not in an app store.

| | |
|---|---|
| **With Obtainium** (recommended) | Install [Obtainium](https://obtainium.imranr.dev), then tap the badge at the top on your phone. Obtainium installs the app and keeps it up to date. |
| **By hand** | Download `XC-Hostlet-<version>.apk` from the [latest release](https://github.com/XCraftTM/XC-Hostlet/releases/latest) and open it. Updates are installed the same way; your servers stay. |

**What the phone needs:** Android 8.0 or newer and a 64-bit ARM processor. A server takes the
memory you give it: 6 GB of RAM in the phone is a comfortable start for a small Paper server.

## Good to know

- **Power:** a server needs power. Keep the phone plugged in for long sessions.
- **Heat:** the phone gets warm under load. Take it out of a thick case and give it air.
- **Background:** Android likes to stop apps it does not see. The app asks for what it needs at
  the first start and explains the extra setting some manufacturers require.
- **Small download:** the Java runtimes, Node.js, Python and Pumpkin are downloaded when a server
  needs them, each checked against a checksum. That keeps the app at about 10 MB.

## Build it yourself

The build runs in a Docker image with the Android SDK, NDK and Rust; nothing else is needed.

```sh
./build.sh assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./build.sh testDebugUnitTest
./release.sh 1.1.0                  # minified, signed release APK (add "publish" to release it)
```

Every build is signed with the key in `.signing/` (not in the repository). The gateway only
accepts apps signed with a key it knows, so a build with your own key needs your own gateway
(see [gateway/README.md](gateway/README.md)).

Guides and troubleshooting live in the [wiki](https://github.com/XCraftTM/XC-Hostlet/wiki);
release history is in [CHANGELOG.md](CHANGELOG.md), and architecture notes are in
[docs/PLAN.md](docs/PLAN.md).

## License

XC Hostlet is free software under the [GNU General Public License, version 3](LICENSE): you may
use, change and share it, and changed versions must stay free under the same license.

Copyright © 2026 XCraftTM

## Privacy and third-party licenses

The privacy policy and the licenses of everything the app contains or downloads are in the app
under Settings > About, and in [`app/src/main/assets/about`](app/src/main/assets/about) and
[`app/src/main/assets/licenses`](app/src/main/assets/licenses).

<div align="center">
<sub>Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.</sub>
</div>
