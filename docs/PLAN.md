# XC Hostlet – Plan

XC Hostlet is an Android app (Kotlin, Jetpack Compose, Material 3 Expressive) that hosts one or more
Minecraft: Java Edition servers (plus Pumpkin and Node.js/Python apps) on the phone and makes them
reachable from the internet through the XC Hostlet gateway. Server software is picked from
[mcjars.app](https://mcjars.app), like the "Server Version" page of the Calagopus Minecraft Server
Manager extension.

Audience: the author and friends first, published as GPL-3.0 free software on GitHub (Obtainium)
with a self-hostable gateway (no accounts, no tracking, licenses respected).

## 1. Key decisions

| Topic | Decision |
|---|---|
| UI | Jetpack Compose, `MaterialExpressiveTheme`, dynamic color, expressive motion and shapes |
| Stack | Kotlin, Coroutines/Flow, Hilt, Room (schema v13), Ktor client, kotlinx.serialization, Coil 3 |
| Native | C helpers built with NDK (`native/launcher`, `native/exec`, `native/syslookup`) + Java 8 `native/tools` JAR + prebuilt `libdatachannel-java.so` |
| Java runtime | JREs for Android (8, 17, 21, 25) downloaded on demand per server need (mirrored on GitHub with pinned SHA-256; optional bundling via `HOSTLET_BUNDLE_JAVA=1`) |
| Process model | every server is its own child process, started through `libhostletlaunch.so` (Java), `linker64` (Pumpkin) or `libhostletexec.so` `LD_PRELOAD` (Node.js/Python) |
| Background | foreground service type `specialUse`, wake + wifi lock, battery optimization hint, boot receiver |
| Reachability | LAN-only by default (with LAN-world discovery); optional XC Hostlet gateway (`gateway/`, Rust + Android Key Attestation, TCP + UDP forwards, shared Bedrock port 19132) |
| Language | all code and docs in English; app UI German + English |
| Name | XC Hostlet (no "Minecraft" in the name – Mojang brand guidelines) |

## 2. Running Java on Android (highest risk → phase 1 spike)

- Android 10+ forbids `execve()` of files in app-writable storage. `dlopen()` from there still works.
- `libhostletlaunch.so` ships in `jniLibs` (packaged with `useLegacyPackaging = true` so it is extracted
  and executable from `nativeLibraryDir`). It `dlopen`s `libjli.so` of the selected JRE from app storage and
  calls `JLI_Launch` with the server's arguments.
- The app starts it with `ProcessBuilder` → real child process, stdin/stdout pipes for the console,
  `/proc/<pid>` for CPU/RAM, clean `stop` then SIGTERM/SIGKILL.
- JREs: prebuilt OpenJDK for Android from `AngelAuraMC/angelauramc-openjdk-build` (8, 17, 21, 25 for
  arm64 and x86_64, GPLv2+CE), downloaded on demand. They are older patch releases ("-internal");
  building our own up-to-date runtimes with the same patches is a later task.
- Java version per server comes from mcjars (`java` field of the version).
- Known risk: the helper plugin uses junixsocket on Java < 16 (glibc natives) – check on bionic.

**Go/No-Go:** Vanilla and Paper (Java 21) start, accept a client and stop cleanly on emulator and a
real device.

## 2a. JVM flags, stopping, online mode (spike results)

**JVM flags per server** (`core/server/JvmFlags.kt`):
- Presets: *None*, *Aikar's flags* (default for servers), *Velocity flags* (default for
  Velocity/BungeeCord/Waterfall). `-XX:+AlwaysPreTouch` is dropped from both: it commits the whole
  heap at start, which on a phone gets the app killed.
- Custom JVM flags (quoted words allowed) and server arguments after the jar. Flags the app manages
  (`-Xmx`, `-Xms`, `-jar`, classpath, tmpdir, trust store) are refused with a message.
- Always added: `-Dterminal.jline=false -Dterminal.ansi=true -Djline.terminal=jline.UnsupportedTerminal`
  (plain pipe console, like Pterodactyl/Calagopus eggs), `-DPaper.IgnoreJavaVersion=true` (the
  Android runtimes are "-internal" builds), `-Djdk.lang.Process.launchMechanism=FORK`
  (jspawnhelper can't be executed from app storage).

**Stopping** (user decision): `^C` = SIGINT (`android.os.Process.sendSignal`) for every server by
default, like the Calagopus eggs – the JVM runs Minecraft's shutdown hook (worlds saved), no matter
whether the console reads input (verified with Paper 1.12.2 and 26.3). A custom stop command can
be set per server as an advanced option; without a reaction within 10 s it falls back to `^C`.
After the grace time → SIGKILL. `^C` typed in the console also sends SIGINT.

**Online mode, skins, libraries** – verified on the emulator (Java 8 and 25):
- Before every start a trust store is built *with the server's runtime* from the runtime's CA list
  plus Android's current system CAs (`/apex/com.android.conscrypt/cacerts`,
  `/system/etc/security/cacerts`) and passed via `javax.net.ssl.trustStore` – old runtimes keep
  working when CAs change. Rebuilt when the CA set, runtime or app changes.
- *Net check* (`native/tools`, runs inside the server's runtime with the same trust store): DNS +
  HTTPS to sessionserver (auth, skins), api.minecraftservices.com / api.mojang.com (profiles, keys),
  textures.minecraft.net, piston-meta/piston-data, libraries.minecraft.net, Paper, Maven Central,
  Fabric, Forge, NeoForge, Modrinth. Shown in the app; result 16/16 on Java 8 and 25.
- `online-mode=true` works: `whitelist add Notch` resolved the real UUID through Mojang.
- Android specifics for phase 3: the server's child process has the app's UID, so it has network
  exactly while the app may use it → foreground service, ask for the battery-optimization exemption
  (Doze would cut the network when the screen is off), warn when Data Saver / background data
  restriction is on (`ConnectivityManager.getRestrictBackgroundStatus`), Wi-Fi lock.

**Runtime notes:** Java 8 prints "No monotonic clock was available" (harmless). Java 8 needs
`JAVA_HOME` set (patched launcher). `libc++_shared.so` (NDK) is shipped for newer runtimes. The
libjvm directory must not be on `LD_LIBRARY_PATH` (JLI would re-exec `bin/java`).

**Fixed: console input on old servers.** The Java 8 runtime's `libnet` closes file descriptor 0
(stdin) while probing for IPv6 on the first network use; the number was then reused by a socket or
`/dev/null`, so console commands never arrived (Paper 1.12.2) or garbage did (Vanilla 1.12.2: a
flood of "Unknown command"). Found with strace (`close(0)` right after loading `libnet.so`). The
launcher now exports `close()`, which interposes libc's, and ignores attempts of the JVM process
to close 0–2. Verified: Paper 1.12.2 executes `whitelist add jeb_` from the app console.
**Java starting Java** (server starters like mcjars' Forge/NeoForge `server.jar`, installers,
plugins): `jre/bin/java` is a symlink to the launcher (Android follows it into the executable
native library dir; refreshed on every start because that dir changes with app updates). The
launcher expands `@argfiles` and `JDK_JAVA_OPTIONS` like the real `java` (JDK 9+), and the app's
system flags (trust store, tmpdir, FORK) reach child JVMs through `JAVA_TOOL_OPTIONS`.
Modern Forge/NeoForge are started directly with `@libraries/.../unix_args.txt` (one JVM; our
memory settings instead of `user_jvm_args.txt`).

**ServerMatrixTest** (androidTest, runs inside the app process with the app's sandbox): installs
from mcjars, starts, sends a console command and checks the answer (`whitelist add jeb_` = online
profile lookup for servers, `glist` for proxies), stops with `^C`. Cases: Vanilla 1.8.9, 1.12.2,
1.16.5, 1.17.1, 1.20.1, latest; Paper 1.8.8, 1.16.5, 1.20.4; Purpur latest; Fabric 1.20.1;
Forge 1.12.2, 1.20.1 (direct and via starter jar); NeoForge 1.21.1; Velocity; BungeeCord.
`adb shell am instrument -w [-e cases TYPE:VERSION,...] dev.xcrafttm.hostlet.test/androidx.test.runner.AndroidJUnitRunner`

## 3. mcjars.app integration

Same flow and API usage as `calagopus-mc-server-manager/src/versions.rs` + `ServerVersion.tsx`:

- `GET /api/v2/types` – software by category with icon, color, description, fork info, compatibility.
- `GET /api/v3/builds/types/{TYPE}/versions?page&per_page&search` – versions (snapshots hideable) with
  release date, Java version, newest build.
- `GET /api/v2/builds/{TYPE}/{version}` – builds with change notes and `installation` step groups
  (`download`, `unzip`, `remove`; steps of one group run concurrently, groups in order).
- Generic install engine executes the steps (https only, paths confined to the server folder), selects the
  JRE, writes `eula.txt` on explicit consent, optional clean start.
- Version detection of an existing server by SHA-256 of the jar (mcjars lookup), "newer build available".
- Responses cached (types 1 h, versions 15 min) like the extension.

Wizard: software (grid with icons/colors by category) → version → build → name, RAM, port →
EULA → install with progress.

## 4. Reachability: LAN & XC Hostlet gateway

### XC Hostlet gateway (`gateway/`, active since Phase 5/6)
- Standalone Rust/Tokio server (`gateway/`, Docker Compose & GHCR image) that routes
  `<name>.<domain>:25565` by reading the Minecraft handshake hostname, routes Bedrock HTTP
  signaling on shared port `19132` by Host header, and allocates persistent TCP+UDP extra ports
  (`HOSTLET_PORTS`) for Bedrock game traffic and Simple Voice Chat (UDP relayed through the control
  port).
- No user accounts: each device creates a hardware-backed EC key in Android Keystore (`DeviceKey`)
  with an Android Key Attestation chain verified by `gateway/src/attest.rs` (validity dates,
  Google hardware roots, hardware security level, package name & signing certificate digest).
- Client in `core/tunnel` (`Gateway.kt`, `UdpRelay.kt`, `DeviceKey.kt`).

### Superseded / rejected alternatives (historical)
- **Minekube Connect (rejected 2026-12-04):** Free tier lists every endpoint publicly in Minekube's
  server browser and has no Fabric/Forge/NeoForge connector.
- **playit.gg (implemented in Phase 4, removed in Phase 6):** Worked via `playit-agent-core`, but
  was replaced by our own account-free gateway (avoids third-party ToS constraints and gives clean
  hostnames + Bedrock/Voice port forwarding).
- **frp / rathole (replaced in Phase 5):** Dropped in favor of the custom Minecraft-aware gateway.

### LAN only (default, no external provider)
- External providers are **optional**. A server can run LAN-only: every device in the same WLAN/LAN
  (or connected to the phone's hotspot) joins with `<phone-ip>:<port>`.
- **LAN discovery:** the app sends the vanilla "Open to LAN" multicast announcement
  (`[MOTD]…[/MOTD][AD]<port>[/AD]` to `224.0.2.60:4445` every 1.5 s, needs a `WifiManager.MulticastLock`),
  so the server shows up under *LAN worlds* in the multiplayer screen without typing an address.
- Shows the LAN IPs of all interfaces (WLAN, hotspot, Ethernet) as copyable address + QR code.
- Direct mode: same as LAN, plus the public IP for users who forward a port on their router.
- Per server the reachability can be any combination: LAN always on, plus at most one tunnel provider.

## 5. Reuse from calagopus-mc-server-manager

- **mcjars logic and UX** of the Server Version page (see §3).
- **Helper plugin / mod**: they already listen on `.mcmanager.sock` (unix socket in the server root,
  newline-delimited JSON, `hello` + request/response + events, protocol 1). The app owns the server
  folder, so it can connect directly with `LocalSocket` (filesystem namespace) – live players, TPS,
  chat, moderation without RCON. Install the helper from the extension's release assets.
- **Rust data code** (`src/mc`, `src/nbt`, configs, worlds, content stores) is written against the
  `ServerFs` trait. Plan: extract a panel-independent crate (e.g. `mcmanager-core`) in the extension repo
  and use it from `hostlet-native` with a local-filesystem `ServerFs`. This is a later phase; the panel
  extension must keep building.
- The React UI (inventory, item builder, map rendering) is not reusable 1:1 – Compose rewrites, in later
  phases and only where useful on a phone.

## 6. Architecture

```
app/                      Compose UI (ui/), server orchestration (servers/), content (Modrinth/modpacks), LAN web dashboard (web/), DI
core/data                 Room database (v13, exported schemas + AutoMigrations) & DAOs
core/mcjars               mcjars API client, software metadata & install engine
core/runtime              JRE + Termux runtime download/verify/select, launcher & network/compat setup
core/server               process lifecycle, console stream, JVM flags, CPU/RAM process stats
core/tunnel               XC Hostlet gateway client, UDP relay & Android Keystore DeviceKey
native/launcher           C launcher (libhostletlaunch.so: dlopen libjli.so, fd 0-2 guard, sysroot remap)
native/exec               C LD_PRELOAD exec/path wrapper (libhostletexec.so) for Node.js/Python packages
native/syslookup          C Bionic lookup shim (libhostletsyslookup.so) for Java 21+ FFM
native/tools              Java 8 helper JAR (trust store builder & network check)
native/datachannel        Build script for Geyser NetherNet's libdatachannel-java.so
gateway/                  Rust/Tokio public gateway (attest, control, eventlog, forward, minecraft, protocol)
deploy/                   Docker build image (JDK 21, Android SDK/NDK, Rust) & emulator image
```

Build/test infrastructure uses `xchostlet-build-android` (via `./build.sh` / `./release.sh`) and
GitHub Actions CI (`.github/workflows/ci.yml`, `.github/workflows/gateway.yml`).

## 7. Features

- Server list: status, players, RAM/CPU, public address (copy/share), quick start/stop
- Console: ANSI colors, command input with history, filter
- Lifecycle: start, graceful stop, restart, auto-restart on crash, auto-start with the app/boot
- `server.properties` as a form, RAM slider, JVM flag presets (Aikar), EULA switch
- Multiple servers: one process each, RAM budget check before start, thermal warning
  (`PowerManager.getThermalHeadroom`)
- Players: online list, whitelist, ops, bans (files + console, helper plugin for live data)
- Files, world import/export, backups as zip (SAF / cloud folders)
- Later: plugin/mod browser (Modrinth, Hangar), Quick Settings tile, widget, Bedrock via Geyser

## 8. Publishing readiness (built in from the start)

- Self-hostable gateway (`gateway/stack.yml`, `gateway/compose.yml`) with configurable endpoint in the app.
- GPL-3.0 license across app and gateway; open-source license screen (`assets/licenses`) and privacy
  policy (`assets/about/privacy-*.md`); runtimes downloaded on demand with SHA-256 verification.
- Per-server Minecraft EULA consent.
- `specialUse` foreground service justification in `AndroidManifest.xml`.
- Release signing key kept outside git in `.signing/`; `release.sh` checks the APK signature digest
  against `gateway/compose.yml` before publishing to GitHub Releases / Obtainium.

## 9. Phases

| # | Phase | Result |
|---|---|---|
| 0 | Setup | repo, Gradle version catalog, module skeleton, build image (SDK, NDK, cargo-ndk), emulator, Expressive theme |
| 1 | Runtime spike | JRE + launcher, Paper runs on emulator and device → go/no-go |
| 2 | mcjars | client, wizard, install engine, JRE selection |
| 3 | Server management | foreground service, multiple servers, console, properties, notifications |
| 3 | (also) LAN mode | LAN addresses, QR code, LAN-world discovery broadcast |
| 4 | playit.gg | native agent, claim flow, automatic tunnels |
| 5 | Self-hosted | frpc in app, `selfhost/compose.yml`, QR setup |
| 6 | Management+ | files, backups, players, helper plugin bridge, Modrinth/Hangar |
| 7 | Polish | motion, widget, QS tile, i18n, tests, release build |
| later | Extras | Bedrock/Geyser, `mcmanager-core` reuse (inventories, worlds) |

## 10. Status

| Phase | Status |
|---|---|
| Plan | done (2026-12-04) |
| 0 | done (2026-12-04): build images, Gradle modules, Expressive theme |
| 1 | go (2026-12-04): Paper 26.3 (Java 25), Vanilla 1.20.1 (Java 17), Paper 1.12.2 (Java 8) run on the emulator; real arm64 device test pending |
| 2 | done (2026-12-04): Room database, mcjars v3 client with caching, software info from the extension, wizard (software → version → build → settings), background install with progress, server list and detail with start/stop/restart/console (ANSI colors), DE/EN |
| 3a | done (2026-12-04): foreground service (specialUse) with notification + stop all, wake/Wi-Fi lock, LAN-world announcement (verified), setup card for notifications/battery exemption/Data Saver, auto-restart after crashes (max 3 in 10 min, verified with kill -9), CPU/RAM/uptime, memory budget check, proxy ports (Velocity `--port`, BungeeCord config.yml), DB migration v1→v2 |
| 3b | done (2026-12-04): server settings (name, memory, port with conflict check, JVM flags, stop setting, auto-restart, EULA), server.properties editor with the extension's descriptions, choices and limits (comments and order kept; port managed by the app, MOTD only set initially) |
| 4 | done (2026-12-04): playit.gg end to end – claim in the browser, tunnel via `/tunnels/create` (the v1 endpoint rejects the client's own schema; the agent must have connected once, else `AgentVersionTooOld`), agent (Rust, JNI) connects, public address `*.tun.ply.gg` with SRV record; verified with a server-list ping from the internet; turning it off deletes the tunnel |
| 5 | done (2026-12-07): own gateway instead of frp (user decision): `gateway/` (Rust, Docker Compose) routes `<name>.srv.xcrafttm.dev:25565` by the handshake hostname to the phone; no accounts (name owned by the first device key, optional access code), offline/unknown answers in the server list; client in `core:tunnel/Gateway.kt`; verified on the user's phone against a test gateway. Deployment on the rootserver pending. playit.gg stays as an alternative. |
| UI | 2026-12-07: server screen with bottom navigation (Console, Files, Backups, Network, Settings), file manager + editor, backups, launcher icon |
| 6 | done (2026-12-07): players tab, content tab (Modrinth: installed/updates/discover, project pages, sort and filters), worlds, server connector (Velocity), system overview, playit.gg removed, gateway with Android Key Attestation |
| 8 | 2026-12-07, inspired by Anvil-MC (see below): code complete, **mostly untested on a device** (the phone was locked during the work) |

### Phase 8 (Anvil-MC round, 2026-12-07)

| Part | State |
|---|---|
| Gateway extra ports | `gateway/` protocol 3: per server one TCP+UDP port from `HOSTLET_PORTS` (Bedrock, voice chat), UDP relayed through the control port; compose uses host networking. Verified end to end against a test gateway on the homelab with `GatewayForwardTest` (TCP, UDP, several clients, 1300-byte datagrams). **Needs a redeploy on the rootserver and the port range opened.** |
| Voice chat | switch in the Network tab; installs Simple Voice Chat from Modrinth, writes `voicechat-server.properties` (`port`, `voice_host`). Untested with a real client. |
| Bedrock cross-play | switch in the Network tab; installs Geyser + Floodgate (GeyserMC download API, daily refresh), configured through Geyser's system properties (`geyserUdpPort`, `geyserTransport=nethernet`, `geyserAdvertiseAddresses`, `geyserStunDiscovery=false`). Geyser's NetherNet transport needs `libdatachannel-java.so` for Android, which Geyser does not ship (GeyserMC/Geyser#6848): built with `native/datachannel/build.sh` from opencollab-incubator/libdatachannel-java (commit must match Geyser's `libs.versions.toml`, rebuild when Geyser moves on; linked for 16 KB pages) and committed in `app/src/main/jniLibs`. Verified 2026-12-07 on the phone: Geyser 2.12.1-b1321 starts with NetherNet, signaling (`/v1/join`) answers in the LAN and through the gateway port. A join with a real Bedrock client is untested. |
| Automation | `Automation.kt`: scheduled tasks (restart with countdown, save, backup, announcement, command; interval or daily; skip when empty), sleep when empty (`WakeListener` answers the server list and wakes on a login; verified with `WakeListenerTest`), join notifications, whitelist "let in" notifications. Room v8 (`schedules` table, `sleepMinutes`, `notifyJoins`, `bedrock`, `voiceChat`). |
| Modpacks | create wizard: Modrinth modpacks (`.mrpack`), server software/version/build derived from the pack, files + overrides applied after the install. Format checked against a real pack; install untested on a device. |
| Console | search, "problems only" filter, completions (commands, arguments, online players), command history, CPU/RAM/player charts (30 min / 2 h). No TPS (asking the server would spam its console). |
| Transfer | `Transfer.kt`: a server as one `.hostlet.zip` (settings, tasks, files), share sheet, import in the wizard, duplicate. |
| Backups | optional copy of every backup to a picked folder (Storage Access Framework), newest 10 kept for scheduled ones. Google Drive itself does not offer folder access this way; a Drive API integration would need an OAuth client. |
| Quick Settings tile | starts the last server; opens the app while servers run. |
| Web dashboard | `web/Dashboard.kt` + `assets/dashboard.html`: LAN only, plain HTTP, 6-digit code from the System page, console/start/stop/files/upload. |

Added afterwards (2026-12-07, no device available, untested on a device; `LogicTest` covers the pure logic):

| Part | State |
|---|---|
| Console hints | `Diagnosis.kt`: known problems (port in use, out of memory, Java version, EULA, add-on failed, mod dependencies, locked or broken world, overload) as a card with a button to the place to fix them. |
| Exit reason | after Android ended the app while servers ran, the start page says why (`ApplicationExitInfo`). |
| Game tab | MOTD editor with colours and preview, difficulty, default game mode, player slots, view distance, PvP, flying, hardcore (`server.properties`, live commands where they exist). |
| Pre-generation | Worlds tab: installs Chunky and runs `chunky radius/start`. |
| Version change | `Upgrader.kt`: backup, new build, add-ons from Modrinth updated to the new version, the rest listed. |
| Storage | System page: free space, size per server and its backups, clean-up of old logs, crash reports and download leftovers. |
| Small things | invite sharing, app shortcuts "Start <server>". |

Device test 2026-12-07 evening (Galaxy S25 Ultra, real gateway on the rootserver, which runs protocol 3): verified – automation tab, scheduled save after 15 min, sleep when empty and wake by a login through the public address, voice chat install + config + gateway port (26000), console completions/history/search/charts, game tab (live difficulty, MOTD preview), invite sharing, system page (storage, web dashboard API incl. upload/download/path check), duplicate, share export, import, backup copy folder, modpack install and start (Cobblemon, Fabric 1.21.1), version change (Paper 1.21.10 → 1.21.11). Found and fixed: Leaf 26.3 logs joins as "System chat: X joined the game" (player detection), `PackIndex` could not be decoded on Android with a private companion, unescaped closing quotes in German strings. Still untested on a device: voice chat with a real client, join/whitelist notifications, pre-generation, Quick Settings tile, shortcuts, console problem hints, exit reason card, dashboard page in a browser (its API is verified), Bedrock (library not built).

Pumpkin (2026-12-07 night, verified on the phone): the official Android build (0.2.2, Minecraft 26.3 + Bedrock 26.60) is packaged as `jniLibs/arm64-v8a/libpumpkin.so` (stripped, ~100 MB; a downloaded copy cannot be executed on Android, and it is updated with the app). `Pumpkin.kt` + `ServerProcess.startNative`: wizard entry, start/stop/console, `pumpkin.toml` managed for ports, MOTD and built-in Bedrock (NetherNet; it listens on the server's gateway port so the address it announces is right), market.pumpkinmc.org plugins in the content tab with an in-app permission prompt, player lists from `data/`, game tab and worlds mapped to the toml. Open: join detection with a real player (regex is unit-tested against the source's format), settings screen still shows memory/JVM flags that do not apply, the binary sits in git (95 MB, GitHub's limit is 100 MB: fetch it in the build instead when it grows). PowerNukkitX: not started.

Gateway: shared Bedrock port 19132 routed by the HTTP Host header (needs a redeploy and 19132/tcp open); the app asks again when a forward could not be opened.

UI round 2026-12-08 (built and installed; **not looked at on a device**, the phone was locked): whole interface scaled (`UiPrefs.scale`, default 0.9, five steps), global settings screen (language DE/EN, size, bottom bar) behind a settings icon on the start page, per-app language (`LocaleManager` from Android 13, `attachBaseContext` below), compact setup wizard (software list, version goes straight to settings, extras block), running server card with addresses/players/stats, top bar Stop turns into Kill while stopping, quick actions menu, content tab opens on Discover with filters in a left drawer, new file editor (`EditorDialog.kt`: syntax highlighting, wrap toggle, cursor kept in view), players tab (`PlayersTab.kt`: search, filters, heads from mc-heads.net, sheet with saved state from `playerdata` via `Nbt.kt`), world map (BlueMap switch in the worlds tab, `MapScreen` WebView on 127.0.0.1; `Addons.configureMap` accepts the download and sets the port once BlueMap wrote its config).

Not taken over from Anvil-MC: AI crash analyzer (needs a paid service), PumpkinMC, in-app world map, benchmark, home screen widget, game mode templates, TPS display, game rules (their names changed between Minecraft versions; needs testing against real servers).

## Players round 2026-12-08

- Player page (`ui/detail/PlayerPage.kt`, full-screen) replaces the bottom sheet: state tiles, about
  (position, client, address, language, first/last seen), inventory/armor/ender chest, actions, moderation.
- Helper plugin (`assets/helper/CalagopusMcManager.jar`, the Calagopus manager's) is copied into `plugins/`
  of Bukkit-family servers (skipped when `CalagopusMcManager.jar.disabled` exists); `servers/Bridge.kt`
  talks to its unix socket `.mcmanager.sock`. Without it the page falls back to console commands.
- Server stopped: edits `<world>/playerdata/<uuid>.dat` via `Nbt.write` (keeps a `.bak`) and
  `ops.json` / `whitelist.json` / `banned-players.json`.
- NOT yet verified on a device: whether the JVM can create the unix socket in app data on Android,
  the page itself, Map tab, grouped More list, BlueMap pre-accepted config, Markdown pages, filter overlay.

## Release preparation 2026-12-08

- Server screen: More tab replaced by the top-right menu (features sheet, rename, transfer, duplicate with
  progress/cancel, version change, delete; each explains itself and asks first). Server list: long press
  selects servers to move or delete. Pull to refresh on server list, players, content.
- Content: results in pages (numbers, arrows, horizontal swipe).
- Features sheet: Bedrock, voice chat, other Minecraft versions (ViaVersion + ViaBackwards), world map.
- World map: full screen, no reload on rotation, and viewable while the server is stopped
  (`web/StaticWeb.kt` serves `bluemap/web`, `.gz` files with gzip encoding).
- About page (settings): version, creator, privacy policy draft (`assets/about/privacy-*.md`), credits,
  license texts (`assets/licenses`). Open: contact details of the responsible person.
- Play policy: Java runtimes are packaged (`runtimes/fetch.sh` + pinned checksums, assets `java/`,
  not in git; APK ~159 MB). Pumpkin is NOT packaged on the user's request (updates matter more):
  `PumpkinBuilds` downloads official Android builds per version from GitHub and runs them through
  `/system/bin/linker64` — verified on Android 17. This is downloaded native code: a Play policy risk
  (Anvil-MC appears to do the same). GPL-3.0: Pumpkin runs as its own process.
- Anvil-MC 2.3.1 (com.armmc.app) for comparison: JREs 17/21/25 in assets, FGS type specialUse
  "Minecraft server hosting", frp tunnels, licenses folder, ads/billing/Firebase.
- Not yet device-verified: runtime unpacked from the package (jre25 was removed on the phone for this
  test; the next start of a Java 25 server unpacks it), About page, ViaVersion switch, offline map,
  content pages, pull to refresh.

## Apps and wizard round 2026-12-08 (evening)

Concept:
- **Apps** = programs that are not Minecraft servers (Discord bots, small web services). Software ids
  `NODEJS` / `PYTHON`; one server entry, folder and console like every server (`servers/Apps.kt`).
- **Runtimes** come as Termux packages (Node.js LTS/Current, Python 3 + pip): `PackagedRuntimes`
  (core/runtime) resolves the dependency closure from the repository's package list, verifies each
  .deb's SHA-256 and unpacks it into `files/packages/<name>/usr`. Shared by all apps of a kind.
- **Starting programs**: Android does not execute files from app storage. `native/exec/hostlet_exec.c`
  (`libhostletexec.so`, LD_PRELOAD) rewrites every exec to `linker64 <program>` or to the script's
  interpreter, answers `/proc/self/exe` with the real program (npm/node need it) and redirects the
  packages' fixed install path. The app starts `/system/bin/sh -c "<install deps if changed>; exec <command>"`.
- **Entry fields**: `serverArgs` = start command, `appEnv` = NAME=value lines, `appInstall`,
  `buildUuid` = runtime package. DB version 10.
- No C compiler on the phone: npm/pip packages that must compile native code do not install
  (pure-Python fallbacks of aiohttp & co. are switched on by environment variables).
- **Wizard**: steps by kind — server: Software → Version → Basics → Game → Features → Review;
  proxy/Pumpkin/modpack skip what does not apply; app: Software → Project → Basics → Review.
  Game settings are written to server.properties at creation.
- **Catalog**: `SoftwareCatalog` keeps mcjars' software list in files and prefetches icons; the image
  loader's disk cache lives in files (not purgeable cache).

Device-tested on the S25 Ultra (Android 17), 2026-12-08: Node.js app (npm install with a dependency,
`node index.js` and `npm run start`, child processes, HTTPS, environment variable, ^C stop without
leftover processes) and Python app (pip install -r requirements.txt incl. an Android wheel, HTTPS via
requests, child process, ^C stop); wizard flows for Node.js, Python and Pumpkin; start tab.
Found and fixed on the device: endless loop in the /proc/self/exe override (libc's readlink is
readlinkat), npm is its own package, the packages' shell path (Android refuses realpath on links to
system programs), absolute package links pointed into the temp folder (now relative, marker `.complete2`).
Not yet tested: ZIP import in the wizard, game step values arriving in server.properties, features
chosen in the wizard, Node.js "Current", packages that need native builds.
- Pumpkin: `nightly` / `canary` can be chosen in the wizard (tested: nightly downloads and starts).
- Auto-updater (`ServerEntity.autoUpdate`, DB 11): before every start the newest non-experimental
  mcjars build for the server's Minecraft version is installed (`ServerManager.updateBuild`); switch in
  the server settings and the wizard; not for modpacks, Pumpkin, apps. Tested on the Paper test server
  (it re-patched after the switch was turned on).
- Node.js versions: the package repository only carries Node.js 24 (LTS) and 26 (Current), Python 3.14.
- APK size (2026-12-09, user decision): Java runtimes are downloaded on demand again (like other launchers
  do); `HOSTLET_BUNDLE_JAVA=1 ./build.sh ...` still builds an APK that carries them. x86_64 dropped
  (runtimes exist for arm64 only). Debug APK: 159 MB -> 35 MB. R8/minify waits for the first release.
- Statistics (2026-12-09): table `stats` (DB 12): one row per minute a server runs (CPU/RAM average and
  peak, traffic of the app, players); minutes older than two days are merged into quarter hours, a year is
  kept (`Automation.collect/compact`). Tab "Stats" for every kind of server: ranges 1 h to 1 y, window moved
  by arrows or set to a day and time, summary tiles, "when it ran" bar, charts with touch-to-read
  (`ui/detail/Charts.kt`, `StatsTab.kt`), player statistics from the game's stats files. Console: stat cards
  with 30-second gliding graphs; a tap opens the Stats tab.

## Release preparation round (2026-12-09)

- **Release**: `./release.sh <version> [publish]` builds the minified (R8), signed APK
  (`XC-Hostlet-<version>.apk`, about 10 MB), checks its signing certificate against the gateway's and,
  with `publish`, tags and creates the GitHub release. Version name/code come from Gradle properties
  (`hostlet.versionName`, `hostlet.versionCode`; other builds are `0.1.0-dev`). Distribution is GitHub +
  Obtainium (README badge, link in About); no Play release for now. The repository has to be public
  for Obtainium and for the runtime mirror.
- **Java runtimes**: mirrored unmodified as release `runtimes-1` of this repository; the app downloads
  from the mirror first, then from the publisher, and unpacks only what matches the SHA-256 pinned in
  `JavaRuntimes.CHECKSUMS` (= `runtimes/checksums.sha256`). A new runtime set means a new release tag
  and new checksums.
- **First start**: `ui/onboarding/Onboarding.kt` (three pages; shown until done, never for
  installations that already have servers). `BackgroundChecklist` (notifications, battery optimization,
  per-manufacturer hint, data saver) is also reachable from the settings.
- **Problems**: start/install errors are localized (`ServerManager.describe`), a process killed by
  Android (exit 137/9) is recognized (`Diagnosis`), notifications on channel `problems` for a crash
  (with the diagnosed reason), low storage (< 1 GB) and heat (battery >= 45 °C).
- **Start at boot**: `ServerEntity.startOnBoot` (DB 13), `BootReceiver`.
- **Statistics**: battery temperature and charge per row (`StatEntity.temperature/battery`, DB 13),
  charted in the Stats tab.
- **Wide screens**: the server screen's tabs move into a rail at the side from 600 dp width.
- **Players**: list as cards (badges, last seen from the save file's time, play time from the stats
  file), sort menu, per-player menu, long press for several at once, message/title/action bar to
  everyone, several names in the add dialog, whitelist switch. Player page with tabs: overview (bars,
  game mode, details incl. last death and respawn point, effects, abilities), inventory as slot grids
  with item pictures (`ItemIcon`, textures from the minecraft-assets repository on GitHub, text when
  there is none), statistics (`PlayersViewModel.numbers`), actions grouped by purpose. Live actions
  fall back to plain commands when the helper plugin is not there.
- Checked on the emulator (arm64 translation, made-up player data, server stopped): first-start pages,
  server list, player list incl. choosing several and German texts, all four tabs of the player page,
  the level dialog and that it writes the save file. Not checked anywhere: everything that needs a
  running server (live actions, crash/heat/storage notifications, start at boot), the release APK on a
  device, the rail layout.

## Design round: Material 3 Expressive (branch `design/expressive`, 2026-12-09)

Why: every surface was the same grey card, text was the smallest style almost everywhere, colour
only appeared in small headings, and none of the Expressive components were used.

- **Text**: `ui/theme/Theme.kt` maps Material's styles onto five sizes (22 / 17 / 15 / 13 sp and
  14 sp for controls). Use the style that names the role; never set a font size at a call site.
- **Building blocks** in `ui/common/Expressive.kt`: `HCard` (flat tonal card, replaces
  ElevatedCard), `Grouped`/`GroupRow` and `Modifier.segmentOf` (connected rows: round outside,
  nearly square between, 3 dp apart; replaces cards with dividers), `Choice` (joined toggle bar,
  replaces rows of filter chips where one of a few is chosen), `StatePill`, `PowerButton` (start /
  stop as one button that changes shape and colour, with a loading shape while starting).
- **Motion**: `jellySpring` / `softSpring`, `Modifier.jelly()` (gives under the finger and wobbles
  back), `Modifier.popIn(index)` (list rows arrive one after the other), spring placement in lazy
  lists, spring slide between screens, tabs cross over with a small scale, the chosen tab's pill
  widens with a spring, the state pill slides when the state changes.
- **Colour**: only what is on right now carries `primaryContainer` (a running server's card);
  everything else stays on the surface tones.
- Done: server list, server screen bar and tabs, players (list, filters, floating bar for several
  chosen, broadcast dialog), settings (app, server, properties, runtimes, About), files, backups,
  worlds (incl. pre-generation), content lists and project versions, statistics ranges, first-start
  pages (turning Material shapes), wizard steps (software, version, build, basics, game, features,
  app, review), network, automation, gameplay, proxy and startup tabs, player page (overview,
  inventory, stats, actions, teleport dialogs), system page, features sheet and bar editor dialog.
- Checked on the emulator only for the first batch (dark theme, stopped test server); the second
  batch (wizard steps, tabs, player page, system page, settings/runtimes/properties, dialogs) built
  and passed unit tests, visual/motion verification on a device is still open.

## Post-v1.0.0 maintenance round (2026-12-10)

- **UI finish:** Remaining wizard steps, tabs (Network, Automation, Gameplay, Proxy, Startup),
  PlayerPage, SystemScreen, Settings/Runtimes/Properties and dialogs migrated to Material 3
  Expressive (`Grouped`, `GroupSwitch`, `Choice`, `segmentOf`, `softSpring`).
- **Refactoring:** Split `ServerDetailScreen.kt` (1,544 → 363 LOC + 7 tab/dialog files), extracted
  `ServerInstaller.kt` and `ServerConfig.kt` from `ServerManager.kt`, and split `gateway/src/main.rs`
  (820 → 139 LOC + `protocol`, `control`, `forward`, `minecraft`, `eventlog`).
- **Quality, CI & hardening:** Added `.github/workflows/ci.yml` (Rust test+clippy, Android unit
  tests + debug APK), unit tests for `core:server`, `core:tunnel`, `core:mcjars`, `:app` and all
  `gateway/` modules, certificate validity checks in `gateway/src/attest.rs`, bounded worker pool /
  512 MB upload cap / expiring session tokens in `Dashboard.kt`, and aligned `gateway/Cargo.toml`
  to `GPL-3.0-only`.
