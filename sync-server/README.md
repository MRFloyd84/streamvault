# Optionaler Ein-Benutzer-Sync
Der Server ist nicht Teil der APK und muss separat betrieben werden. Er lauscht ausschließlich auf 127.0.0.1:8765; keine Portfreigabe. Ein Reverse Proxy mit vertrauenswürdigem HTTPS-Zertifikat und Zugriff nur aus deinem Heimnetz/VPN ist erforderlich. Keine TLS-Prüfung abschalten. Python 3, keine Zusatzpakete.

Token lokal erzeugen: python3 -c 'import secrets; print(secrets.token_urlsafe(48))'
Setze STREAMVAULT_SYNC_TOKEN in einer geschützten Umgebungsdatei (chmod 600), optional STREAMVAULT_SYNC_DIR für den Datenpfad. Starte server.py mit dieser Umgebung als unprivilegierter Nutzer. Proxy /snapshot auf http://127.0.0.1:8765 weiterleiten; Authorization und If-Match erhalten. Setze HTTPS-Adresse und Token in StreamVault auf beiden Geräten.

Zum Wechsel des Geräts: Quelle → Bibliothek an Server senden; Ziel → Bibliothek vom Server übernehmen. Dies ist ein manuell bestätigter Snapshot-Austausch, kein automatisches Zusammenführen. Bei gleichzeitiger Server-Änderung während des Uploads wird dieser abgebrochen. Lokale Daten vorher sichern; der Import ersetzt die Bibliothek. Kein Video-Streaming über den Server, keine Statistiken oder Warteschlangen werden übertragen. Token wird in app-internen Einstellungen gespeichert, nicht in der APK. Nicht in Git einchecken. Server und Reverse Proxy noch nicht auf dem Zielgerät installiert oder getestet.
