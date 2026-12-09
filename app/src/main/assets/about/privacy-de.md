# Datenschutzerklärung

*Stand: 8. Dezember 2026*

## Kurz gesagt

XC Hostlet hat kein Benutzerkonto, keine Werbung und keine Analyse- oder Tracking-Dienste. Deine Server, Welten und Einstellungen liegen nur auf deinem Gerät.

## Verantwortlich

Erik Selesnev  
Max-Peschel-Str. 27  
86633 Neuburg an der Donau  
Bayern, Deutschland

E-Mail: panel@xcrafttm.dev

## Was auf deinem Gerät bleibt

Server-Dateien, Welten, Spielerlisten, Backups, Konsolenausgaben und alle Einstellungen der App. Sie verlassen das Gerät nur, wenn du sie selbst teilst (Export, Backup-Ordner, Übertragung auf ein anderes Handy).

## Verbindungen ins Internet

Die App ruft Daten nur ab, wenn eine Funktion sie braucht. Dabei sieht der jeweilige Anbieter wie bei jedem Internetzugriff deine IP-Adresse.

| Wofür | Anbieter |
|---|---|
| Server-Software und Versionen | mcjars.app |
| Plugins, Mods, Modpacks, verwaltete Funktionen (z. B. Voice Chat, Weltkarte, ViaVersion) | Modrinth |
| Java-Laufzeit, Pumpkin, Programm-Icons | GitHub |
| Node.js und Python | packages.termux.dev |
| Bedrock-Unterstützung | GeyserMC |
| Pumpkin-Plugins | market.pumpkinmc.org |
| Spielerköpfe in der Spielerliste (übermittelt wird der Spielername) | mc-heads.net |
| Bilder von Items im Inventar und in der Statistik eines Spielers (übermittelt wird der Item-Name) | raw.githubusercontent.com (GitHub) |
| Java-Laufzeiten (aus den eigenen Releases des Projekts, sonst von ihrem Herausgeber) | github.com (GitHub) |
| Anmeldung der Spieler, Spieler-IDs | Mojang / Microsoft (durch den Minecraft-Server selbst) |

Für die Inhalte und die Datenverarbeitung dieser Anbieter gelten deren eigene Datenschutzerklärungen.

## Öffentliche Adresse (Gateway)

Nur wenn du für einen Server die öffentliche Freigabe einschaltest, verbindet sich die App mit dem XC-Hostlet-Gateway. Dabei werden verarbeitet:

- ein Gerätenachweis von Android (Key Attestation), der bestätigt, dass die echte App auf einem echten Gerät läuft, samt Gerätemodell,
- der gewählte Servername und die zugewiesenen Ports,
- deine IP-Adresse und die IP-Adressen der Spieler, die über die öffentliche Adresse beitreten – sie sind technisch nötig, um die Verbindungen weiterzuleiten.

Der Spielverkehr wird nur durchgeleitet und nicht gespeichert. Das Gateway protokolliert Verbindungsaufbau und -abbau deines Geräts (Zeit, Servername, IP-Adresse, Gerätemodell), um Störungen und Missbrauch erkennen zu können. Diese Protokolle werden nach 14 Tagen automatisch gelöscht. Dauerhaft gespeichert bleibt nur, welcher Gerätenachweis welchen Servernamen reserviert hat (mit Gerätemodell), damit niemand anderes deinen Namen übernehmen kann. Schaltest du die Freigabe aus, wird keine Verbindung zum Gateway aufgebaut.

## Web-Dashboard und Weltkarte

Das Web-Dashboard ist standardmäßig aus und nur in deinem eigenen Netzwerk erreichbar. Die Weltkarte wird von deinem Gerät selbst ausgeliefert.

## Berechtigungen

- **Benachrichtigungen:** Status laufender Server, Beitritte, falls eingeschaltet.
- **Dienst im Vordergrund / Akku-Ausnahme:** damit Server weiterlaufen, wenn die App nicht offen ist.
- **Netzwerk:** für alles oben Genannte.

## Deine Rechte

Du kannst alle Daten der App jederzeit löschen, indem du Server in der App löschst oder die App deinstallierst. Für Auskunft oder Löschung von Gateway-Daten schreibe an panel@xcrafttm.dev; das gilt auch für die Freigabe eines reservierten Servernamens. Du hast außerdem das Recht, dich bei einer Datenschutz-Aufsichtsbehörde zu beschweren.
