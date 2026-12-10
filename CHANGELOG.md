# Changelog

All notable changes to XC Hostlet are documented in this file.

## [1.2.0] - 2026-12-10

### Added
- **Leaf-first Quick-Start Presets & Prioritized Software List:** New goal-based wizard presets (**Friends SMP**, **Cross-Play**, **Creative Build**, **Modded Co-op**) prioritizing **Leaf** for phone performance, with Leaf (*Best for phones*), Paper, Purpur, Fabric, NeoForge, Vanilla, and Velocity moved to the top of the software picker.
- **Wizard Admin & Spawn Protection Setup:** Optional Minecraft username field in the wizard automatically adds you to `ops.json` (and `whitelist.json` when whitelisting is enabled), with Spawn Protection defaulting to off so friends can build right away.
- **Visual Config Editor with HOCON & Syntax Safety:** Structured **Visual / Raw** editor for `.yml`, `.yaml`, `.toml`, `.json`, `.properties`, `.cfg`, `.ini`, and **HOCON `.conf`** (BlueMap, Sponge, LuckPerms), with live option search (by label, key, section, comment, or value), pre-save syntax validation, and one-tap **Restore previous** backups.
- **Expressive Plugin/Mod Config Picker Sheet:** Replaced the cramped dialog with a Material 3 Expressive bottom sheet grouped by subfolder (`General`, `Maps`, `Storages`, …), format icons/badges, and search for plugins/mods with many config files.
- **Folder Search in Files Tab:** Search inside the current folder and subfolders by **File name**, **Content (key / value)**, or **Both**, with line-number snippets that open directly into the Visual Editor pre-filtered to your query.
- **Gameplay Power Tools & Per-Software Tuning:** Added a 64×64 `server-icon.png` gallery picker with live server-list preview, **Phone performance** profiles (*Cool & battery*, *Balanced*, *Maximum*), live/offline **World rules** (`level.dat` gamerules), Resource Pack URL with automatic SHA-1 hashing, sticky **Restart to apply** banner across tabs, and dedicated **Software tuning** cards for **Leaf**, **Purpur**, **Paper-family**, and **Pumpkin**.
- **Categorized `server.properties`:** Added filter chips (`All`, `Gameplay`, `World`, `Access`, `Performance`, `Advanced`), human-readable labels above monospace keys, and per-setting Reset buttons.
- **Modded Helper Mods & `ViaFabric`:** Bundled 53 prebuilt **Fabric, NeoForge, and Forge** helper mod jars (`1.16.5`–`26.3`) for live player telemetry and actions over `.mcmanager.sock`, enabled **ViaFabric + ViaBackwards** on Fabric/Quilt, and added **BungeeCord/Waterfall** add-on support plus **BlueMap** on Sponge.
- **Expanded Proxy & Connector Support:** Added automatic **FabricProxy-Lite** (Fabric/Quilt behind Velocity), **Pumpkin** Velocity forwarding, **BungeeCord / Waterfall** proxy wiring (`config.yml` + `spigot.yml`), compatibility checks in the visual Server Network connector, and full `config.yml` editing in the Proxy tab.
- **Automation & Task Scheduler Overhaul:** Replaced the narrow task dialog with a spacious full-width Material 3 Expressive bottom sheet featuring 2-column action cards, a new **Stop server** action, optional task names, **weekday selection** (Mon–Sun + Every day / Weekdays / Weekend), custom minute intervals, configurable **player warning countdowns** (`0s`–`5m`), configurable **backup retention**, multi-line console commands, quick-add templates, tap-to-edit, **Run now** button, and last-run timestamps (Room AutoMigration v13 → v14).

### Fixed & Hardened
- **Modern Forge / NeoForge Launch:** Allowed starting servers that launch via `@libraries/.../unix_args.txt` even when no root `.jar` file is present.
- **Limbo Support (`NanoLimbo`, `LooHP Limbo`):** Skips unnecessary EULA/Gameplay/Worlds/Players steps & tabs, sets lightweight `256 MB` / `None` JVM defaults, patches NanoLimbo `settings.yml` `bind.port`, and detects Limbo startup lines cleanly.
- **Proxy & Limbo CLI Flags:** Stopped appending `nogui` when launching proxies and limbo servers; added metadata/loader aliases for `LEGACY_FABRIC`, `LOOHP_LIMBO`, and `ARCLIGHT`.
- **Files Tab Auto-Refresh:** Automatically refreshes the active folder listing when switching back to the Files tab.

## [1.1.0] - 2026-12-10

### Added
- **Readable Minecraft EULA:** Setup wizard review and server settings now include a grouped EULA card with a direct link to read Mojang's EULA (`aka.ms/MinecraftEULA`) in the browser.
- **Direct Features access in Network tab:** Added a **Manage features** shortcut inside the Network tab to open Bedrock cross-play, Voice chat, ViaVersion, and World map (BlueMap) directly.
- **Semantic icon badges & color accents:** Added animated tonal `IconBadge` accents across switches, wizard tiles, features, automation, gameplay, proxy, startup, player abilities, system metrics, and runtimes (including Java, Node.js, and Python icons).
- **Live-syncing Player Game Mode Select Menu:** Replaced horizontal game mode chips on the player page with a full-width select menu with icons and checkmarks, instant optimistic updates via the helper plugin, faster 1.5 s live polling, and live console-log game mode tracking when running without the helper plugin.
- **Unit tests & CI:** Added unit tests across `:app`, `core:server`, `core:tunnel`, `core:mcjars`, and the Rust `gateway`, plus a GitHub Actions CI workflow (`.github/workflows/ci.yml`).

### Changed
- **Material 3 Expressive polish:** Completed Expressive migration across the setup wizard, server detail tabs, player page, system screen, runtimes, and settings.
- **Gameplay MOTD editor:** Arranged all 16 Minecraft colors in a clean 2×8 grid with dedicated, always-visible Bold, Italic, and Reset formatting buttons.
- **Automation & Settings layout:** Moved **Update automatically** into the **Automation** tab alongside crash restarts, boot start, sleep when empty, and join notifications; removed duplicate switches from Server settings.
- **Cleaner headings & System colors:** Removed duplicate section headings in Network (*Internet*) and System (*Remote access*), and gave CPU, RAM, and Storage distinct color bars.
- **Modrinth Markdown renderer:** Overhauled project description and changelog parsing to support recursive blockquotes with full-height accent bars, nested inline formatting inside links (`[**Bold Link**](url)`), inline `<img width=…>` icons, clickable linked banners, collapsible `<details><summary>` cards, cleaner `<br>` breaks, and HTML-safe inline/fenced code blocks.
- **Codebase modularization:** Split `ServerDetailScreen`, `ServerManager`, and `gateway/src/main.rs` into focused modules.

### Security
- Hardened the LAN web dashboard with a bounded thread pool, upload size cap, and expiring session tokens.
- Added certificate validity checks to Android Key Attestation in the gateway.
- Aligned `gateway/Cargo.toml` license metadata to `GPL-3.0-only`.

## [1.0.0] - 2026-12-09

- Initial public release of XC Hostlet.
- Minecraft server hosting on Android (Paper, Purpur, Leaf, Folia, Fabric, Forge, NeoForge, Velocity, Pumpkin, and Modrinth modpacks) plus Node.js and Python apps.
- Public reachability via the XC Hostlet gateway (`<name>.srv.xcrafttm.dev`), Bedrock cross-play (Geyser/Floodgate), Simple Voice Chat, ViaVersion, and BlueMap live world map.
- Player management, Modrinth content browser with updates, worlds & pre-generation, backups, schedules, sleep-when-empty, LAN web dashboard, and one-year resource statistics.
