# Changelog

All notable changes to XC Hostlet are documented in this file.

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
