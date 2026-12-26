# StreamVault

Inoffizieller Android- und Google-TV-Client für Gronkh.tv. Keine Verbindung zum Anbieter. Keine eigenen Streamingserver, keine Video-Downloads oder Zugangsumgehung.

## Funktionen
Archiv, Suche, Favoriten, Verlauf, Wiedergabefortschritt, Kapitel, Tempo, Qualität, Sleep-Timer, Smartphone-PiP und TV-Fernbedienung. Lokaler Archivindex, Spiel-/Serienübersicht, Wiedergabelisten, Wiedergabezeit-Statistik und optionaler HTTPS-Abgleich. Bibliotheksdaten bleiben standardmäßig lokal. Opt-in für Live-Benachrichtigungen und TV-Watch-Next. Update-Prüfungen kontaktieren GitHub; Videos und Metadaten werden vom Originalanbieter geladen.

## Bedienung ab 1.3.2
Extras (TV) bzw. Einstellungen → **Vollständige Datensicherung**. Passwortgeschützte .svb-Datei mit YouTube-Schlüssel, Bibliotheken, Listen und Einstellungen per WLAN-QR auf das Smartphone sichern oder über Dateidialog exportieren. [Sicherung & Wiederherstellung](BACKUP.md).

## Bedienung ab 1.3.1
Google TV: Beim YouTube-Video einmal nach rechts auf **Vollbild**. **OK** pausiert/startet, **Zurück** oder **↑/↓** zeigt wieder die Tasten. Playlists und Archiv: **Einrichten** zeigt einen QR-Code zur [einmaligen Google-Einrichtung](API-SETUP.md) und prüft den Schlüssel vor dem Speichern.

## Bedienung ab 1.3.0
YouTube auf TV: native Abspielen-/Pause-Taste mit einfacher Fernbedienungssteuerung; Original-Player bewusst öffnen und mit Zurück/Menü verlassen. Playlists des Hauptkanals mit optionalem eigenem YouTube Data API-Schlüssel, andernfalls offizielle Playlist-Seite. Details in YOUTUBE.md.

## Bedienung ab 1.2.0
Neue TV-Startseite und seitliche Quellen-Navigation; YouTube enthält ausschließlich Gronkhs Hauptkanal. Siehe YOUTUBE.md für Einrichtung und Grenzen. Kumulatives signiertes Update ohne Zwischeninstallationen.

## Bedienung ab 1.1.0
Google TV: Extras → Startbereich der App. Weiterschauen → Fortsetzen öffnet das zuletzt angefangene Video. Suche → Letzte Suchen zeigt die lokal gespeicherten Suchbegriffe (maximal acht), auch ohne erneutes Tippen. Smartphone: Extras → Letzte Suchanfragen oder Suche-Taste halten. Video-Optionen → Wiedergabestatus ändern setzt nach Bestätigung den gespeicherten Fortschritt zurück und markiert lokal als gesehen oder ungesehen. Favoriten und bisherige Wiedergabezeit bleiben erhalten. Die Twitch-Anmeldung aus 1.0.2 bleibt optional und unverändert.

## Installation
Stabile APKs werden nach Einrichtung der Signatur über GitHub Releases bereitgestellt. Debug-Builds in Actions sind nur zum Testen. Vor einem Signaturwechsel Bibliothek in den Smartphone-Einstellungen als JSON sichern und danach wiederherstellen. Auf TV ist der Export abhängig von der Verfügbarkeit eines Android-Dokumentanbieters; noch nicht getestet.

## Veröffentlichung
Vor öffentlicher Verteilung API-Nutzung und Markenrechte mit dem Anbieter klären. Keine offizielle App. Schnittstellenreferenz: https://github.com/CE-Repo/plugin.video.gronkhtv (MIT, Copyright 2026 U3knOwn). Eigenständige Android-Implementierung. Die Freigabe einer eigenen Quellcode-Lizenz bedarf der Entscheidung des Repository-Eigentümers.

Siehe RELEASE.md für Signatur und Veröffentlichung.


