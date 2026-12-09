# When something goes wrong

## The server does not start

Open the console. If the app recognizes the cause it says so above the output:

| Message | What to do |
|---|---|
| The port is already in use | Give the server another port in its settings, or stop the server that uses it. |
| The server ran out of memory | Give it more memory, or use fewer mods and a smaller view distance. |
| Needs another Java version | Reinstall the server from its menu; the app fetches the Java it needs. |
| An add-on could not be loaded | It is for another version or needs another add-on. Switch it off under Content. |
| Not enough memory to start | Running servers already use what the phone can spare. Stop one, or lower this server's memory. |

## The server stops by itself

When the app comes back after being ended, the start page says why Android ended it.

- **"Android needed the memory"**: give the server less memory or close other apps.
- **"To save battery"** or **"Android ended the app"**: open **Settings > Background operation**
  and work through the list, including the manufacturer's extra setting.
- **A notification "Crashed. Restarting…"**: the server itself crashed. The notification and the
  console name the reason when it is a known one.

## Friends cannot join

1. Is the server running? Its card shows the address only while it runs.
2. In the same Wi-Fi, use the Wi-Fi address. From elsewhere, the server needs **Share on the
   internet** (Network).
3. Is the whitelist on? Then the friend must be on it (Players).
4. Does the friend play the same Minecraft version? If not, the feature **Other Minecraft versions**
   (ViaVersion) lets other versions in.
5. "The gateway only accepts the official app": you are using an emulator or a build of your own.
   See [Host your own gateway](Host-your-own-gateway).

## The phone gets hot or slow

A server is real work for a phone. Lower the view distance (Game), give the phone air, and
take it off the charger if it is very warm: charging adds heat.

## Storage is running out

**Settings > System** shows what each server and its backups take, and can clear old logs and
leftovers. Old backups and unused worlds are the usual candidates. A full phone can damage a world
while it is being saved, so act on the warning.

## Getting help

Open an [issue](https://github.com/XCraftTM/XC-Hostlet/issues) and include the server software and
version, your phone model and Android version, and the last lines of the console.
