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
