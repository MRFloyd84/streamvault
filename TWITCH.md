# Twitch-Player-Anmeldung ab 1.0.2 (optional)

Player-Menü → Twitch-Konto im Player → Cookies erlauben & anmelden. Die echte Twitch-Webseite öffnet sich in einem separaten, lokalen WebView-Fenster. Nur Twitch verwaltet die Anmeldung. Fertig • Player neu laden beendet das Fenster und öffnet den offiziellen Twitch Embed unter https://mrfloyd84.github.io/streamvault/twitch-player/session.html. Das eingebettete Twitch-Anmeldefenster kann ebenfalls geöffnet werden; nur Twitch-HTTPS-Adressen sind im oberen Fenster erlaubt. Die TV-Fernbedienung kann einen virtuellen Zeiger aktivieren. StreamVault fragt keine Zugangsdaten ab, übernimmt keine Tokens aus der Gerätecode-Anmeldung und filtert keine Werbung. Drittanbieter-Cookies sind standardmäßig aus und werden nur in den Player-WebViews nach Zustimmung zugelassen. Deaktivieren schaltet sie ab und lädt den bisherigen Player; es meldet nicht automatisch bei Twitch ab. Abmelden erfolgt über die offizielle Twitch-Kontoseite. Externe Anmeldeanbieter oder nicht unterstützte WebView-Logins können scheitern. Die offizielle Twitch-App bleibt als Alternative verfügbar. Ob Twitch die Abo-Vorteile in diesem Embed auf Google TV anerkennt, muss am Gerät getestet werden.

# Twitch 0.6.4

Menü → Mauszeiger aktivieren: Pfeiltasten bewegen, OK klickt in der WebView (auch im offiziellen Chat), Zurück/Menü beendet den Modus. Cookie-Entscheidungen trifft ausschließlich der Nutzer. Menü → Chat-Breite: Schmal 22 %, Normal 27 %, Breit 33 %, abhängig von Mindest-/Maximalbreiten. Der Player bleibt möglichst in 16:9; schwarze Ränder können je nach Stream und Fenster bestehen. GitHub Pages muss den aktualisierten Stand veröffentlichen.

# Twitch TV-Steuerung ab 0.6.3

Mit der Fernbedienung Steuerkreuz oben oder Menü drücken. Native Menüoptionen: Play/Pause, Vollbild, Videoqualität, Chat, Ton an/aus, Neu laden und extern öffnen. OK im App-Vollbild öffnet das Menü. Zurück beendet zuerst Vollbild. Chat wird im Vollbild verborgen und danach wieder eingeblendet. Qualitätsstufen stammen aus Twitch getQualities(); nur angebotene Werte werden verwendet. Die offizielle Chat-Einbettung verwendet den tatsächlichen HTTPS-Parent. Helix-Anmeldung überträgt keine Tokens an den Embed; Chat lesen und gegebenenfalls separate Twitch-Anmeldung sind vom WebView und Twitch abhängig. Pages muss die aktualisierte Seite deployen. Keine neue Konfiguration nötig.

# Twitch-Player ab 0.6.2

GitHub Settings → Pages → Build and deployment → Deploy from a branch → main → /docs → Save. Die Hostseite muss unter https://mrfloyd84.github.io/streamvault/twitch-player/ erreichbar sein. HTTPS aktivieren. Der offizielle Twitch-Player wird mit dem tatsächlichen parent-Hostname geladen. Es werden keine OAuth-Token an die Hostseite gesendet. Login, Abos und Werbung innerhalb des Players werden von Twitch kontrolliert; Helix-Anmeldung ist keine Player-Anmeldung. Kanäle per OK öffnen, lange drücken für externe Optionen. Player-Kompatibilität mit Android TV ist noch nicht bestätigt; bei Problemen steht die externe Twitch-Oberfläche zur Verfügung. VODs/Clips bleiben extern.

# Twitch einrichten

Ab Version 0.6.1 ist die öffentliche StreamVault-Client-ID bereits integriert. Twitch → Mit Twitch verbinden öffnen und den Gerätecode auf https://www.twitch.tv/activate eingeben. Die folgenden Schritte sind nur für eine alternative eigene Client-ID nötig.

Im Twitch Developer Dashboard (https://dev.twitch.tv/console/apps) eine eigene Anwendung registrieren, Client Type Public wählen. Falls eine Redirect URL Pflicht ist, https://localhost verwenden (Device Code Grant benötigt keinen Redirect). Die öffentliche Client-ID in StreamVault → Twitch → Konto → Client-ID einrichten eintragen. Keine Client Secrets erstellen oder eingeben. Danach Gerätecode-Anmeldung wählen und den angezeigten Code auf https://www.twitch.tv/activate eingeben. Berechtigung user:read:follows erlaubt Lesen der gefolgten Kanäle. Tokens werden gerätelokal mit Android Keystore verschlüsselt. Abmelden löscht lokale Sitzung und versucht Token-Widerruf. Gefolgte Kanäle sind auf je 500 API-Einträge begrenzt, Suche auf 50 Treffer. Kanalwiedergabe erfolgt über offizielle externe Twitch-Oberfläche. Ein nativer Player ist nicht Bestandteil dieses Releases; ein offizieller Embed erfordert eine geeignete HTTPS-Hostseite und praktische TV-Kompatibilitätstests. Keine inoffiziellen Playback-Token-Endpunkte.

Offizielle Dokumentation: https://dev.twitch.tv/docs/authentication/getting-tokens-oauth/ und https://dev.twitch.tv/docs/api/reference/.
