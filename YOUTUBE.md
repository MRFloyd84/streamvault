# YouTube – ausschließlich Gronkhs Hauptkanal

Der integrierte Katalog ist fest auf https://www.youtube.com/@gronkh (UCYJ61XIK64sp6ZFFS8sctxw) begrenzt. Keine allgemeine YouTube-Suche, keine zusätzlichen Kanalabonnements, keine inoffiziellen Stream-Endpunkte. Die öffentlichen Atom-Feed-Endpunkte zeigen, wenn vom Anbieter befüllt, aktuelle Uploads, nicht das vollständige Archiv. Bei leerem oder nicht erreichbarem Feed zeigt StreamVault eine klare Meldung statt einer irreführenden Nulltreffer-Anzeige und bietet den direkten Kanalzugriff oder den eigenen offiziellen API-Schlüssel an.

YouTube → Einstellungen → Älteres Archiv: Optional einen eigenen YouTube Data API v3 Schlüssel aus https://console.cloud.google.com/apis/credentials lokal eingeben und auf die YouTube Data API beschränken. Die API muss im eigenen Google-Cloud-Projekt aktiviert sein. Der Schlüssel wird nicht mitgeliefert, nicht protokolliert und nicht exportiert. Uploads werden über die bestätigte Upload-Playlist abgefragt; Jahres-/Titelsuche ist auf den festgelegten Kanal beschränkt und unterliegt YouTubes Suchlimits. Keine Vollständigkeitszusage. Ohne Schlüssel funktioniert nur der aktuelle Feed.

Die Wiedergabe nutzt den offiziellen IFrame-Player mit lokaler App-ID als Referer. In YouTube öffnen oder Einstellungen → Wiedergabe auf die offizielle YouTube-App umstellen, falls der Embed auf dem Gerät nicht funktioniert oder der Rechteinhaber Einbettung nicht gestattet. Die YouTube-App kann die bereits vorhandene Google-Anmeldung verwenden; der Embed führt keine automatische Kontoanmeldung durch. Werbung, Premium und Empfehlungen kontrolliert allein YouTube. Die externe Wiedergabe meldet keine Position zurück. Der eingebettete Player speichert nur den Fortschritt zum ausgewählten Video. Favoriten/Verlauf/Fortschritt bleiben separat lokal, nicht Teil des bisherigen Gronkh.tv-Backups oder Syncs. Kein Upload-Alarm in dieser ersten Integration.

Bei der Abnahme: 1.0.1 direkt auf 1.2.0 aktualisieren (ohne Zwischeninstallationen), gespeicherte Daten kontrollieren, TV-Seitenleiste, Startseite, Suche/Jahresfilter und alle Quellen testen. YouTube: ohne Schlüssel Feed öffnen; Titel/Kanal prüfen; Video starten, Pause, Rückkehr und Resume testen, ggf. externe YouTube-App. Bei API-Schlüssel zusätzlich ältere Uploads, Filter, Paging und ungültigen Schlüssel testen. Twitch-Spieleranmeldung separat freiwillig testen. Keine Deinstallation nötig.

## Ab 1.3.0

Google TV: Ein Video auswählen; der eingebettete Player wird nach tatsächlicher Sichtbarkeit zum Abspielen aufgefordert. Große goldene Abspielen-/Pause-Taste ist im Fokus; links/rechts wechselt zwischen den nativen Tasten. Original-Player ermöglicht die unveränderte YouTube-Bedienung (Qualität, Untertitel, Lautstärke, Fortschrittsregler usw.). Zurück/Menü führt wieder zu den nativen Tasten. Bei nicht unterstützter Wiedergabe YouTube-App verwenden. 

Der Tab Playlists zeigt die öffentlichen Kanal-Playlists (offizielle Data API, eigener API-Schlüssel erforderlich) und deren Videos in YouTube-Reihenfolge. Jede Playlist und jede Folge wird auf die Hauptkanal-ID geprüft. Die Suche filtert geladene Seiten; Weitere laden lädt die nächste Seite. Ohne Schlüssel ist Kanal-Playlists öffnen verfügbar. Die Wiedergabe und Favoriten funktionieren wie bei den Uploads. Keine automatische Wiedergabe weiterer Folgen in dieser Version.


## Ab 1.3.1

Google TV: Die native Taste **Vollbild** direkt rechts neben Abspielen/Pause blendet die StreamVault-Leiste aus und vergrößert denselben offiziellen IFrame, ohne das Video neu zu laden. OK pausiert/startet. Zurück, Menü oder Pfeil nach oben/unten kehrt zur Leiste zurück; Fokus landet auf Vollbild. Original-Player mit dessen eigenen Bedienelementen bleibt separat verfügbar.

Playlists → Einrichten bzw. YouTube-Einstellungen: Der gemeinsame Dialog zeigt auf TV einen QR-Code zur [Schritt-für-Schritt-Anleitung](API-SETUP.md). Der eingegebene Schlüssel wird mit einer echten offiziellen Playlist-Anfrage geprüft. Er wird nur bei Erfolg lokal gespeichert; ein zuvor gültiger Schlüssel bleibt bei fehlgeschlagener Prüfung erhalten. Keine gemeinsame oder im APK vorinstallierte API-Kennung.


## Ab 1.3.2
Der eigene API-Schlüssel kann in einer passwortgeschützten [vollständigen Datensicherung](BACKUP.md) exportiert und nach Neuinstallation lokal wiederhergestellt werden. Alte JSON-Exporte und HTTPS-Bibliothekssync enthalten den Schlüssel weiterhin nicht. Passwort separat aufbewahren.
