# StreamVault 1.0.0 – Abnahmecheck

Die APK ist bis zu den nachfolgenden Prüfungen auf realen Geräten ein Release-Kandidat. Installation als Update nur mit dem bisherigen Zertifikat sowie VersionCode 15. Vor Aktualisierung eine JSON-Bibliothekssicherung erstellen. Keine Deinstallation nötig.

## Smartphone und Google TV

- [ ] Über 0.7.1 installieren; App-ID, Favoriten, Verlauf und Fortschritt erhalten.
- [ ] Archiv öffnen, Suche, Jahr/Monat, alte/neue Sortierung. Original-API und HTTP 419 erneut prüfen.
- [ ] Extras → Archivindex & Serien. Zehn Seiten indexieren, Treffer zählen, App beenden und lokal suchen; bei Flugmodus bleibt Metadatensuche nutzbar (Wiedergabe benötigt Internet).
- [ ] Spiele und nummerierte Folgen prüfen. Unklare Titel werden nicht automatisch einer Folge zugeordnet.
- [ ] Wiedergabeliste erstellen, Eintrag hinzufügen, später abspielen, einzelne Einträge löschen. Auch mit TV-Fernbedienung.
- [ ] Gronkh-Video starten, vorspulen, pausieren, App verlassen; Position darf nicht zurückspringen. Vorübergehend WLAN trennen, wieder anschalten; begrenzte automatische Neuversuche.
- [ ] Autoplay zunächst Warteschlange, danach genau nächste eindeutige Serienfolge. Countdown abbrechen; Sleep-Timer/PiP haben Vorrang.
- [ ] Zwei Geräte mit dem eigenen HTTPS-Sync-Server verbinden, sichere Zusammenführung: unabhängige Änderungen erhalten, widersprüchliche Fortschritte stoppen den Vorgang. Automatik öffnen und erneut öffnen.
- [ ] Twitch verbinden, Live-Alarm erlauben, keinen zweiten Alarm während des gleichen Streams. Hintergrundintervall ist nicht garantiert.
- [ ] Google-TV-Watch-Next aktivieren; wenn der Launcher die Funktion unterstützt, Karte starten und nach Wiedergabeende entfernen. Deaktivieren entfernt nur App-eigene Karten.
- [ ] Twitch-Player, Chat, Remote-Cursor, Update-Prüfung und lokale Sicherung ohne Regression.

## Automatische Prüfungen
GitHub Actions kompiliert Debug und Release, führt die Unit-Tests aus und verifiziert den bestehenden SHA-256-Signaturfingerabdruck. Der Branch `release/1.0.0` veröffentlicht keinen neuen öffentlichen Release. Die signierte Kandidaten-APK wird als Actions-Artefakt gespeichert. Erst nach Abnahme den Release-Workflow auf `main` bewusst auslösen.
