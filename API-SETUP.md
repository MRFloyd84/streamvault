# StreamVault: YouTube-Playlists freischalten

Einmalige Einrichtung am Smartphone oder Laptop. Du benötigst ein Google-Konto, aber kein YouTube-Premium-Abo und keine OAuth-Anmeldedaten.

## 1. Projekt erstellen

[**Google Cloud: Neues Projekt öffnen**](https://console.cloud.google.com/projectcreate)

Name: StreamVault. Auf **Erstellen** klicken. Existiert schon ein StreamVault-Projekt, verwende es weiter.

## 2. YouTube aktivieren

[**YouTube Data API v3 öffnen**](https://console.cloud.google.com/apis/library/youtube.googleapis.com)

Oben das StreamVault-Projekt auswählen und **Aktivieren** klicken.

## 3. Schlüssel erstellen

[**Direkt zu den Anmeldedaten**](https://console.cloud.google.com/apis/credentials)

Das StreamVault-Projekt auswählen, **Anmeldedaten erstellen → API-Schlüssel**. Keinen OAuth-Client und kein Dienstkonto erstellen.

- Name: StreamVault
- Anwendungseinschränkungen: **Keine** (die aktuelle App übermittelt keine Android-App-Identitätsheader).
- API-Einschränkungen: **Schlüssel einschränken → YouTube Data API v3**.
- Speichern und angezeigten Schlüssel kopieren. Ein bestehender Schlüssel kann auf der gleichen Seite angezeigt/bearbeitet werden.

Auf Google TV in StreamVault: **YouTube → Playlists → Einrichten → Prüfen & speichern**. Über die Tastatur der Google-TV-Fernbedienungs-App vom Smartphone einfügen. Der Schlüssel wird erst gespeichert, wenn YouTube die Anfrage akzeptiert.

Keine Bankdaten und keine Freigabe weiterer APIs nötig für diesen Ablauf. Wenn Google andere Bedingungen für dein Konto anzeigt, nicht blind bestätigen. Das API-Tageskontingent gilt weiterhin; öffentliche Daten benötigen ein eigenes Projekt. Teilen oder veröffentlichen solltest du den Schlüssel nie. StreamVault sendet ihn nur an Googles offizielle API und speichert ihn lokal.

**Ohne Schlüssel:** Aktuelle Uploads über den öffentlichen Feed oder die vollständige Playlist-Seite in der offiziellen YouTube-App öffnen.

[Offizielle Google-Anleitung](https://developers.google.com/youtube/data/guides/authentication)
