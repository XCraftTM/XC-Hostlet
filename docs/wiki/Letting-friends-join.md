# Letting friends join

## In the same Wi-Fi

Nothing to set up. A running server's card shows its address in the Wi-Fi (for example
`192.168.1.23`). Friends in the same network type it under **Multiplayer > Direct Connection**.

## From anywhere

Open the server, go to **Network** and use **Share on the internet**. Choose a name; the
server is then reachable as

```
<name>.srv.xcrafttm.dev
```

No account, no port forwarding, no router settings. It works because the phone connects out to a
gateway, and the gateway passes players on to the phone. A name belongs to the first phone that
takes it, and stays with that phone.

The address appears on the server's card as soon as the server runs. Tap it to copy it, or use the
share button to send an invitation.

> The gateway only accepts the official app on a real phone. Emulators and modified apps are
> turned away. If you build the app yourself, you need a [gateway of your own](Host-your-own-gateway).

## Who may join

By default everyone who knows the address can join. To keep it among friends, open **Players** and
switch on the **Whitelist**, then add your friends' names. When somebody who is not on the list
tries to join, the phone shows a notification with an **Allow** button.

## Bedrock players (phones, consoles, Windows edition)

Open **Network > Manage features** (or the server's top-right menu > **Features**) and switch on
**Bedrock players**. The app installs Geyser and Floodgate and sets them up. Bedrock players then
join with the same address; the card shows a second line labelled BEDROCK with the address and,
where needed, the port.

## Voice chat

Switch on **Voice chat** in **Network > Manage features**. The app installs Simple Voice Chat and
opens the port it needs through the gateway. Players need the Simple Voice Chat mod in their own
game.

## Several servers behind one address

A **Velocity** proxy lets players move between several of your servers. Create a Velocity server,
then connect the others to it under **Server network** (the hub icon on the start page). Players
join the proxy's address.
