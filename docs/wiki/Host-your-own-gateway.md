# Host your own gateway

The gateway is what gives a server on a phone an address on the internet. Phones connect out to
it, players connect in, and it passes the traffic between the two. The project runs one at
`srv.xcrafttm.dev`; this page is for running your own, for your own domain, your own build of the
app, or simply your own data.

It is one small program (Rust, a few megabytes of memory) in one container.

## What you need

- A server with a public IP address and Docker. Any small VPS will do.
- A domain you can add DNS records to.
- Open ports (see below).

## 1. DNS

Players will join `<name>.<your domain>`, so every name under your domain has to point to the
server. Add one **wildcard** record:

| Type | Name | Value |
|---|---|---|
| A | `*.play.example.org` | your server's IPv4 address |
| A | `play.example.org` | the same address (phones connect to this name) |

If your DNS provider offers a proxy (the orange cloud at Cloudflare), switch it **off** for these
records: Minecraft is not web traffic.

## 2. Firewall

| Port | Protocol | For |
|---|---|---|
| 25565 | TCP | Java players |
| 25564 | TCP and UDP | phones (control connection and UDP relay) |
| 19132 | TCP | Bedrock players' first contact |
| 26000-26199 | TCP and UDP | one port per server that uses Bedrock or voice chat |

The last range can be made smaller or moved with `HOSTLET_PORTS`. Each server that uses Bedrock
cross-play or voice chat takes one port from it per feature.

## 3. Start it

Save this as `compose.yml` (it is [`gateway/stack.yml`](https://github.com/XCraftTM/XC-Hostlet/blob/main/gateway/stack.yml)
in the repository), or paste it into a new stack in Portainer:

```yaml
services:
  gateway:
    image: ghcr.io/xcrafttm/hostlet-gateway:latest
    restart: unless-stopped
    environment:
      HOSTLET_DOMAIN: play.example.org
      HOSTLET_APP_DIGESTS: 6c9282d0a3fac0671d5e24e8e7b172c1b2cc727a7c213b154fb95c87f805454a
      HOSTLET_PORTS: 26000-26199
      HOSTLET_LOG_DAYS: 14
    network_mode: host
    volumes:
      - gateway-data:/data
volumes:
  gateway-data:
```

```sh
docker compose up -d
docker compose logs gateway
```

The log's first line repeats what the gateway understood: the domain, the ports, and how many app
signing keys it accepts.

The container uses host networking because it listens on a whole range of ports in both
protocols. Nothing else on the server may use those ports.

## 4. Point the app at it

In the app: open a server, **Network**, **Share on the internet**, then **Advanced**. Enter your
domain as the **Gateway address** (the port stays 25564). Choose a name, start the server, and it
is reachable as `<name>.play.example.org`.

## Settings

All settings are environment variables.

| Variable | Default | Meaning |
|---|---|---|
| `HOSTLET_DOMAIN` | (required) | Players join `<name>.<domain>`. |
| `HOSTLET_APP_DIGESTS` | the official app | Which apps may register: SHA-256 of the app's signing certificate, several separated by commas. |
| `HOSTLET_APP_PACKAGE` | `dev.xcrafttm.hostlet` | The app's package name. |
| `HOSTLET_DEV_CODE` | empty (off) | A secret that lets a phone register without the device check. For emulators and development; enter the same code in the app under Advanced. |
| `HOSTLET_PORTS` | `26000-26199` | Port range for Bedrock and voice chat. |
| `HOSTLET_BEDROCK` | `0.0.0.0:19132` | Where Bedrock players' first contact is answered; `off` disables it. |
| `HOSTLET_PUBLIC` | `0.0.0.0:25565` | Where Java players connect. |
| `HOSTLET_CONTROL` | `0.0.0.0:25564` | Where phones connect (TCP and UDP). |
| `HOSTLET_LOG_DAYS` | `14` | How long the connection log is kept. |
| `HOSTLET_DATA` | `/data` | Where names and logs are stored. |

## Who may register a name

There are no accounts. A name belongs to the first phone that registers it and stays with that
phone: the phone holds a key in its secure hardware, and only that key can use the name again.

Before a phone may register, the gateway checks with Android Key Attestation that

1. the key really lives in a phone's secure hardware (emulators fail this),
2. the app that created it has the package name and signing certificate the gateway expects.

That is what `HOSTLET_APP_DIGESTS` controls. With the default value your gateway accepts the
official XC Hostlet app. If you [build the app yourself](Build-the-app), add your own certificate's
digest.

To free a name, stop the gateway, remove its entry from `owners.json` in the data volume, and
start it again.

## What it stores

| File in the data volume | Content |
|---|---|
| `owners.json` | Which device key owns which name, and which ports that name was given. |
| `logs/<date>.log` | Who connected when and from which address, one file per day, deleted after `HOSTLET_LOG_DAYS` days. |

The container's own output (`docker logs`) contains no addresses.

If other people use your gateway, tell them what you log and for how long. The app's privacy
policy describes the project's own gateway, not yours.

## Updating

```sh
docker compose pull && docker compose up -d
```

Names and ports survive: they are in the data volume. Running servers reconnect on their own
within a few seconds.

## Building the image yourself

```sh
git clone https://github.com/XCraftTM/XC-Hostlet
cd XC-Hostlet/gateway
docker compose up -d --build      # uses gateway/compose.yml, which builds from source
```

## Limits

- The control connection between phone and gateway is not encrypted. The registration is signed
  with the phone's key and secrets are only sent as salted hashes; game traffic is as plain as
  Minecraft's own protocol.
- One gateway serves one domain.
