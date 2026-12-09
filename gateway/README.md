# XC Hostlet gateway

Players join `<name>.<domain>:25565`; the gateway routes them by hostname to the phone that
registered `<name>`. Phones only make outbound connections (port 25564), so it works behind any NAT.
No accounts: a name belongs to the first device that registers it.

## Run

The full guide (DNS, firewall, all settings) is the wiki page
[Host your own gateway](https://github.com/XCraftTM/XC-Hostlet/wiki/Host-your-own-gateway).

- **From the published image:** `stack.yml` in this folder. Set `HOSTLET_DOMAIN` and run
  `docker compose -f stack.yml up -d`, or paste the file into a Portainer stack. Nothing to clone.
- **From source:** `docker compose up -d --build` in this folder (`compose.yml`).

In the app: server > Network > Share on the internet > Advanced: enter the gateway's address.

Who may register a name: only the real app on real hardware (Android Key Attestation); which
apps count is set with `HOSTLET_APP_DIGESTS`. A name belongs to the first device that registers
it (`owners.json` in the `gateway-data` volume; remove an entry to free a name).
`HOSTLET_DEV_CODE` lets a phone register without the device check (emulators, development).

## Bedrock cross-play and voice chat

Bedrock (Geyser) and Simple Voice Chat have no hostnames in their protocols, so every server
that uses them gets a port of its own from `HOSTLET_PORTS` (default `26000-26199`, TCP and UDP),
the same one every time (`owners.json`). UDP between gateway and phone travels through the
control port (`25564/udp`). The compose file therefore uses host networking; open in the firewall:

- `25565/tcp` (Java players), `25564/tcp` and `25564/udp` (phones)
- `26000-26199/tcp` and `26000-26199/udp` (Bedrock, voice chat)

Bedrock players of all servers also share the standard port `19132/tcp` (`HOSTLET_BEDROCK`, `off`
to disable): Bedrock's first contact is HTTP, and the gateway routes it by its Host header, so
players only type the address. Open `19132/tcp` in the firewall as well.

## Connection log

Who connected when and from which address is written to `/data/logs/<date>.log` (one file per UTC
day) and deleted after `HOSTLET_LOG_DAYS` days (default 14). The container's own output holds no
addresses or device models. `/data/owners.json` keeps which device reserved which name.
