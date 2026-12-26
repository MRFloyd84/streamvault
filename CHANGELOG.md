# StreamVault 1.3.2 – Passwortgeschützte Datensicherung

- Vollständige portable .svb-Sicherung einschließlich gespeichertem YouTube-API-Schlüssel, beiden Bibliotheken, Fortschritt, Verlauf, persönlichen Listen, Warteschlange, Statistik und ausgewählten Einstellungen.
- AES-256-GCM mit individuellem Sicherungspasswort; vollständige Prüfung vor Wiederherstellung und ausdrückliche Bestätigung bei Ersetzen des Sicherungsstands.
- TV: lokaler QR-WLAN-Transfer direkt zum Smartphone/PC für Download und Wiederherstellung, auch ohne Android-Dateidialog; Dateidialog bleibt optional.
- Twitch-Anmeldung, Sync-Zugangsdaten, Geräteberechtigungen und Cache nicht migriert. Automatischer Sync wird nach Restore pausiert. Alte JSON-Bibliothekssicherung bleibt verfügbar.

# StreamVault 1.3.1 – Vollbild und YouTube-Einrichtung

- Google TV: eigene Vollbild-Taste direkt rechts neben Abspielen/Pause; der offizielle IFrame wird ohne Neustart auf den gesamten Bildschirm vergrößert. OK steuert Wiedergabe/Pause, Zurück, Menü oder Pfeil hoch/runter verlässt Vollbild und setzt den Fokus zurück auf Vollbild.
- Original-YouTube-Player, externe YouTube-App und die bisherigen TV-Tasten bleiben erreichbar. Keine Überlagerung der YouTube-Bedienelemente, keine Änderung der Werbe- oder Anmelderegeln.
- Gemeinsame Einrichtung für YouTube-Playlists und Archiv: Smartphone-QR zur kompakten Anleitung, direkte Google-Links und Prüfung des individuellen API-Schlüssels vor lokalem Speichern. Ein fehlerhafter neuer Schlüssel ersetzt keinen vorhandenen.
- Ohne eigenen API-Schlüssel bleibt der öffentliche Upload-Feed bzw. die offizielle Playlist-Seite verfügbar. Bisherige lokale Daten bleiben erhalten.

# StreamVault 1.3.0 – YouTube TV-Steuerung und echte Playlists

- YouTube auf Google TV: große native Wiedergabe-/Pause-Taste im anfänglichen Fokus, explizite horizontale Fernbedienungsnavigation und automatische Wiedergabe nach Auswahl nur bei sichtbarem, bereitem Player. Media-Tasten funktionieren unabhängig vom Fokus; Pfeil/OK holen bei verlorenem Fokus die native Steuerung zurück. Keine doppelte Titelzeile, großzügigerer TV-Rand.
- Original-YouTube-Player bleibt mit eigener Taste erreichbar; Zurück/Menü kehrt zur einfachen nativen Steuerung zurück. Keine Abänderung, Überlagerung oder Sperrung der originären YouTube-Funktionen; YouTube entscheidet weiterhin über Wiedergabe, Werbung und Empfehlungen. Externer YouTube-Client als Alternative.
- Eigener Bereich Playlists: offizielle öffentliche Playlists des Gronkh-Hauptkanals über YouTube Data API v3, mit Titeln, Vorschaubildern, Videoanzahl, Nachladen und Suche in den geladenen Listen. Folgen in der Anbieterreihenfolge; nur Videos mit bestätigter Hauptkanal-ID. Andere Kanäle bleiben ausgeschlossen.
- Ohne eigenen API-Schlüssel: aktuelle Uploads weiterhin per RSS; direkte Öffnung der offiziellen Kanal-Playlist-Seite. Der Schlüssel kann im Bereich Playlists eingerichtet werden und wird wie bisher nur lokal gespeichert.
- Bestehende Bibliotheken und Twitch-Anmeldung unverändert; identische App-ID und Signatur. Praktischer TV-Fokus-/Wiedergabetest und Live-Playlist-API mit einem echten eigenen Schlüssel stehen aus.

# StreamVault 1.2.0 – neues Design und Gronkh YouTube

- TV: dunkle Seitenleiste mit Startseite, Gronkh.tv, Twitch und YouTube; persönliche Bereiche Weiterschauen, Favoriten, Verlauf. Startseite zeigt die letzte angefangene Gronkh.tv-Aufzeichnung und neueste Archivvideos; bisher gewählte Startpräferenz bleibt wirksam. Ohne bereits gesetzte Startpräferenz ist die neue Startseite Standard.
- Mobile Oberfläche: kompakte Quellenleiste und direkter Wiedereinstieg in das letzte Gronkh.tv-Video.
- YouTube: ausschließlich offizieller Hauptkanal UCYJ61XIK64sp6ZFFS8sctxw. Öffentliche Feed-Uploads ohne Google-Schlüssel, sofern YouTube Einträge liefert; sichtbare Fehlermeldung und direkter Kanalzugriff bei leerem Feed; optional eigener Data-API-v3-Schlüssel für ältere Uploads, paginierte Suche und Jahresfilter. Ohne Schlüssel gelten Filter nur für aktuelle Feed-Treffer. YouTube-Suche kann begrenzt sein. Serien-Titelsuche nur bei erkennbarer Nummerierung, keine vollständige automatische Serienbibliothek.
- Offizieller YouTube-IFrame-Player mit App-ID als Referrer, keine Stream-Extraktion oder Werbeblockierung. YouTube-App als jederzeit wählbare Alternative. YouTube selbst kann im offiziellen Player weitere Empfehlungen anzeigen; StreamVault katalogisiert nur den Hauptkanal.
- Separate lokale YouTube-Favoriten, Verlauf und Fortschritt (nur eingebetteter Player). Keine Übernahme oder Zusammenführung mit Gronkh.tv-IDs. Abgelaufene Metadaten werden bei Zugriff aus dem lokalen Speicher entfernt. Google-Schlüssel nur lokal; kein Schlüssel im Repository.
- Kumulatives Update ab älteren signierten StreamVault-Versionen mit identischer App-ID und höherem versionCode. Twitch-Anmeldung aus 1.0.2 und Jahresfilter bleiben unverändert. Praktische TV-, Twitch- und YouTube-Player-Tests ausstehend; keine Zusage für Premium-Werbungsfreiheit im Embed.

# StreamVault 1.1.0 – komfortabler durchs Archiv

- Google TV: wählbarer Startbereich (Archiv, Weiterschauen oder letzter Bereich), direkter Fortsetzen-Button mit zuletzt angefangenem Video. Standard bleibt Archiv. Beim Start außerhalb des Archivs wird die Online-Abfrage erst beim Öffnen des Archivs gestartet.
- Ausgewählte Videokarte je TV-Bereich bleibt beim Wechsel innerhalb der laufenden App erhalten, sofern das Video weiterhin in der geladenen Liste vorhanden ist. Suchbegriff, Register und Filter werden bei Activity-Neuerstellung wiederhergestellt.
- Letzte acht Suchanfragen lokal speichern, auf TV über Suche → Letzte Suchen und auf Smartphone über Extras oder langes Drücken auf Suchen wiederverwenden. Verlauf separat löschbar.
- Kennzeichnung angefangener und gesehener Videos auf TV, Smartphone und im lokalen Index. Status kann nach Bestätigung gesetzt oder zurückgesetzt werden; der Positionsspeicher wird hierbei geleert, bisherige Wiedergabezeit, Favoriten und tatsächlicher Verlauf bleiben erhalten. Gesehen-Status bleibt gerätelokal, wie bisherige Watchstats.
- Twitch-Player, Anmeldung und Jahresfilter-Suchalgorithmus unverändert. Bestehende Signatur und Datenformate bleiben erhalten.

# StreamVault 1.0.2 – optionale Twitch-Player-Anmeldung

- Twitch-Konto im Player: separate, freiwillige Anmeldung auf der offiziellen Twitch-Webseite. Die vorhandene Gerätecode-Verknüpfung für Kanalabfragen bleibt unabhängig.
- Nur nach Zustimmung werden Drittanbieter-Cookies für die Twitch-Player-WebViews zugelassen. Keine Übertragung von OAuth-Tokens, kein Auslesen von Anmeldedaten, keine Werbeblockierung.
- Optionaler offizieller Twitch-Embed mit Anmeldefenster, TV-Mauszeiger und manuellem Neuladen nach der Anmeldung. Die bisherige Player-Seite bleibt standardmäßig aktiv.
- Twitch entscheidet über Anmeldekompatibilität und Abo-Vorteile. Falls der WebView-Login nicht unterstützt wird, bleibt die offizielle Twitch-App die Alternative. Praktischer Geräte- und Abo-Test ausstehend.

# StreamVault 1.0.1 – Jahresfilter-Hotfix

- Gezielter Seiteneinstieg für Jahres- und Jahres/Monatsfilter über die tatsächliche Seitennummer der Gronkh.tv-API. Nicht mehr nur die ersten acht Archivseiten durchsuchen.
- Sortierung und Seitenmetadaten werden geprüft; bei unbekannter oder nicht plausibler Sortierung wird seitenweise weitergesucht, statt passende Videos zu überspringen.
- Fortschritt mit aktiver Seitennummer; keine irreführende endgültige Nullmeldung solange weitere Seiten geprüft werden können.
- Lokaler Archivindex lädt ausgewählte Zeiträume bei Bedarf online nach; bestehende gültige Datumsangaben werden bei fehlendem API-Datum erhalten.
- Archivdatum aus dem bestätigten API-Feld created_at; public_release_on ist nur ein Fallback bei fehlender oder ungültiger Angabe, nicht zwingend das ursprüngliche Streamdatum.
- Keine Änderung an Installation, Signatur, Favoriten oder Wiedergabefortschritt.

# StreamVault 1.0.0 – persönliche Mediathek

- Lokaler SQLite-Metadatenindex für alle geladenen Archivseiten; Suche, Filter, Spiele und erkennbare nummerierte Serien. Bewusster Scan in Gruppen von bis zu zehn Seiten; kein Video-Download. Der Index ist zunächst unvollständig, da er lokal aufgebaut wird.
- Serienvorschläge nach Spiel und eindeutig aufeinanderfolgenden Episodennummern. Autoplay berücksichtigt zuerst die Warteschlange.
- Eigene benannte Wiedergabelisten und vorhandene Wiedergabezeit-Statistiken.
- Optionaler sicherer Drei-Wege-Abgleich mit dem vorhandenen HTTPS-Sync-Server; automatisch beim Öffnen, ohne Cloud-Pflicht. Widersprüche werden nicht überschrieben; kein serverloser Peer-to-Peer-Abgleich.
- Optionale Twitch-Live-Benachrichtigungen (Gronkh); Android entscheidet über tatsächliches Hintergrundintervall und Anzeige.
- Optionale Android-TV-Watch-Next-Karten; abhängig vom Launcher und seiner Unterstützung.
- Beschränkte Wiederverbindungsversuche bei vorübergehenden Verbindungsfehlern/HTTP 5xx mit gespeicherter Position, manueller Neuversuch und erweiterter Diagnose.
- Bestehende Signatur, App-ID, lokale Favoriten und Fortschritt bleiben erhalten. Automatisierte Unit-Tests; physischer Smartphone-/TV-Test vor stabilem Release erforderlich.

# StreamVault 0.7.1 – Archiv-Sitzung Hotfix

- Erneuert abgelaufene oder fehlende CSRF-Cookies bei Archivabfragen.
- HTTP 419 löst eine neue anonyme Sitzung und höchstens einen Wiederholungsversuch derselben Archivseite aus.
- Synchronisiert Sitzungsaufbau und Archiv-POST; keine Token in Protokollen.
- Aussagekräftige Meldung, wenn der Anbieter die erneuerte Sitzung ablehnt.
- Archivfilter, Twitch, Bibliothek und Wiedergabe-Engine unverändert. Praktischer API-Test ausstehend.

# StreamVault 0.7.0 – Archivfilter

- Kombinierbare Filter für Archivjahr, Monat, Videolänge und gespeicherten Fortschritt, dazu neueste/älteste zuerst.
- Archivdatum auf Videokarten (created_at des Anbieters; nicht garantiert ursprüngliches Streamdatum).
- Filter durchsucht bis zu acht API-Seiten je Ladevorgang; weitere Seiten über Weitere/Weitersuchen. Keine Aussage über das gesamte Archiv, solange weitere Seiten verfügbar sind. Undatierte Einträge werden bei Datumsfilter ausgeschlossen und gezählt.
- Keine bestätigten serverseitigen Datumsparameter; Sortierung asc und reale Datumsmetadaten müssen im Gerätetest bestätigt werden.
- Twitch und Gronkh-Wiedergabe-Engine unverändert.

# StreamVault 0.6.4 – Chat und Mauszeiger

- Virtueller Mauszeiger für Twitch-WebView: Steuerkreuz bewegt, OK klickt, Zurück/Menü beendet den Modus. Keine automatischen Cookie-Entscheidungen.
- Schmalerer Chat (22 % statt 29 %, abhängig von Fenstergröße); Breite im Menü zwischen 22/27/33 % wählbar und lokal gespeichert.
- Player im Chat-Modus möglichst im 16:9-Format zentriert; keine Streckung oder Beschneidung des Videos.
- Aktualisierte GitHub-Pages-Seite erforderlich. Praktischer TV-Test ausstehend.

# StreamVault 0.6.3 – Twitch TV controls

- Native, fernbedienbare Buttons für Vollbild, Chat und Player-Menü.
- Steuerkreuz oben oder Menü-Taste öffnet Player-Menü; OK im Vollbild ebenfalls. Zurück verlässt Vollbild.
- Auswahl der tatsächlich verfügbaren Qualitätsstufen über die offizielle Twitch Player API, Play/Pause und Ton an/aus.
- Optionaler offizieller Twitch-Chat rechts neben dem Video, im Vollbild ausgeblendet und danach wieder sichtbar.
- Keine Überlagerung oder Veränderung der originalen Twitch-Bedienelemente; eigene App-Leiste außerhalb des Players.
- Aktualisierte GitHub-Pages-Hostseite erforderlich; kein neues Pages-Setup nötig. Chat-Anmeldung separat von Helix; Schreibfunktion nicht zugesichert.
- Gronkh.tv-Player und Update-Manager unverändert. Praktischer TV-Test ausstehend.

# StreamVault 0.6.2

- In-App-Livestreams über offiziellen Twitch-Embed und HTTPS-Hostseite (GitHub Pages muss aktiviert werden).
- Kanal direkt auswählen; lange drücken für externe VODs/Clips und Alternativen.
- Play/Pause-Medientasten, Vollbild-Unterstützung, Rückkehr zur Kanalliste.
- Twitch-Anmeldung und Gronkh.tv-Player unverändert.
- Experimentell: WebView-Wiedergabe, Autoplay und TV-Fokus müssen auf Geräten getestet werden.

# StreamVault 0.6.1

- Öffentliche StreamVault Twitch-Client-ID als Standard integriert; keine Eingabe per Fernbedienung nötig.
- Direkter Button „Mit Twitch verbinden“ im Twitch-Bereich.
- Eigene Client-ID und vorhandene Sitzungen bleiben erhalten. Keine Client Secrets oder Zugangstoken im Quellcode.
- Wiedergabe und Update-Manager unverändert.

# StreamVault 0.6.0

- Separater Twitch-Bereich für Android und TV, Gerätecode-Anmeldung mit eigener Public Client-ID.
- Offizielle Helix-API: gefolgte Kanäle, Live-Status, Zuschauerzahlen, Kategorie, Kanalsuche.
- Zugangstoken lokal mit Android Keystore verschlüsselt, keine Client Secrets in APK.
- Kanal, VODs und Clips über offizielle Twitch-App oder Browser öffnen. Keine native Twitch-Wiedergabe in diesem Release.
- Gronkh.tv-Player und Update-Manager unverändert.
- Twitch-Anmeldung und TV-Bedienung noch nicht praktisch getestet.

# StreamVault 0.5.2

- Kontrolliertes Testupdate für den korrigierten Update-Manager aus 0.5.1.
- Versionsnummer aktualisiert; keine Änderungen an Wiedergabe, Bibliothek, Synchronisation oder Signaturprüfung.
- Test: 0.5.1 (signierte Release-APK) → Info → Updates prüfen → Download & installieren → Versionsnummer 0.5.2 kontrollieren. Favoriten und Fortschritt müssen erhalten bleiben.

# StreamVault 0.5.1

- Korrigiert falsche Signaturwarnung bei fehlenden APK-Zertifikatsmetadaten auf Android.
- APK-Zwischendatei mit .apk-Endung, zusätzlicher Legacy-Zertifikatsabruf.
- SHA-256, Paketname, Versionsprüfung und Android-Systemsignaturprüfung bleiben aktiv. Tatsächlich unterschiedliche auslesbare Zertifikate werden blockiert.
- Release-Build prüft den bestehenden Signatur-Fingerabdruck; Zertifikats-Namensangaben werden nicht mehr ausgegeben.
- Keine Änderungen an der Wiedergabe.

# StreamVault 0.5.0

- Player-Diagnose, lokale Wiedergabezeit-Statistik, TV-Backup.
- Spiele aus vorhandenen API-Metadaten, Suche nach Spiel.
- Manuelle Warteschlange und optionaler Auto-Start mit Countdown.
- Twitch-Verknüpfungen (kein nativer Live-Player oder Live-Status).
- Optionaler eigener HTTPS-Snapshot-Sync; Server separat einrichten, kein automatisches Zusammenführen.

Die Wiedergabe-Engine bleibt Media3/HLS. Funktionen noch nicht auf Geräten getestet.


