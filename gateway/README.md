# XC Hostlet gateway

Players join `<name>.<domain>:25565`; the gateway routes them by hostname to the phone that
registered `<name>`. Phones only make outbound connections (port 25564), so it works behind any NAT.
No accounts: a name belongs to the first device that registers it.

## Run

1. DNS: a wildcard record covering `*.<domain>` (e.g. `*.xcrafttm.dev` covers `*.srv.xcrafttm.dev`)
   points to the host.
2. Open TCP 25565 (players) and 25564 (phones) in the firewall.
3. `HOSTLET_ACCESS_CODE=<code> docker compose up -d --build` in this folder
   (set `HOSTLET_DOMAIN` in `compose.yml`). Give the code to the people who may register names;
   leave it empty for open registration.

In the app: server → Network → "Share over the gateway"; gateway address and access code are set
under "Gateway: …".

Names are stored in the `gateway-data` volume (`names.json`); delete an entry to free a name.

Limits of this version: the control connection is not encrypted (secrets are only sent as salted
hashes, game traffic is as plain as Minecraft itself), TCP only (no Bedrock).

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
