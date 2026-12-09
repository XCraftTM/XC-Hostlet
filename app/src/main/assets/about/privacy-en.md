# Privacy policy

*As of 8 December 2026*

## In short

XC Hostlet has no user account, no ads and no analytics or tracking. Your servers, worlds and settings are stored on your device only.

## Who is responsible

Erik Selesnev  
Max-Peschel-Str. 27  
86633 Neuburg an der Donau  
Bavaria, Germany

Email: panel@xcrafttm.dev

## What stays on your device

Server files, worlds, player lists, backups, console output and all settings of the app. They only leave the device when you share them yourself (export, backup folder, transfer to another phone).

## Connections to the internet

The app only fetches data when a feature needs it. As with any internet access, the provider sees your IP address.

| What for | Provider |
|---|---|
| Server software and versions | mcjars.app |
| Plugins, mods, modpacks, managed features (e.g. voice chat, world map, ViaVersion) | Modrinth |
| Java runtime, Pumpkin, program icons | GitHub |
| Node.js and Python | packages.termux.dev |
| Bedrock support | GeyserMC |
| Pumpkin plugins | market.pumpkinmc.org |
| Player heads in the player list (the player name is sent) | mc-heads.net |
| Pictures of items in a player's inventory and statistics (the item name is sent) | raw.githubusercontent.com (GitHub) |
| Java runtimes (from the project's own releases, else from their publisher) | github.com (GitHub) |
| Player sign-in and player ids | Mojang / Microsoft (by the Minecraft server itself) |

These providers' own privacy policies apply to what they do with it.

## Public address (gateway)

Only when you switch on public sharing for a server does the app connect to the XC Hostlet gateway. It then processes:

- a device proof from Android (key attestation) confirming that the real app runs on a real device, with the device model,
- the server name you chose and the ports assigned to it,
- your IP address and the IP addresses of players joining through the public address – they are technically required to forward the connections.

Game traffic is only passed through and not stored. The gateway logs when your device connects and disconnects (time, server name, IP address, device model) to be able to find faults and abuse. These logs are deleted automatically after 14 days. What stays stored is only which device proof reserved which server name (with the device model), so nobody else can take over your name. With sharing switched off, no connection to the gateway is made.

## Web dashboard and world map

The web dashboard is off by default and reachable in your own network only. The world map is served by your device itself.

## Permissions

- **Notifications:** state of running servers, joins if switched on.
- **Foreground service / battery exemption:** so servers keep running while the app is not open.
- **Network:** for everything above.

## Your rights

You can delete all of the app's data at any time by deleting servers in the app or uninstalling it. For access to or deletion of gateway data, write to panel@xcrafttm.dev; this includes releasing a reserved server name. You also have the right to complain to a data protection authority.
