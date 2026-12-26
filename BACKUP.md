# Datensicherung ab StreamVault 1.3.2

**Google TV:** Extras → Vollständige Datensicherung. Alternativ YouTube → Einstellungen → Vollständige Datensicherung.
**Smartphone:** Einstellungen → Vollständige Datensicherung.

## Erstellen

1. Sicherung erstellen. Ein langes, einzigartiges Passwort (mindestens 12 Zeichen) zweimal eingeben.
2. **Auf Smartphone oder PC herunterladen (WLAN)** auswählen. QR-Code mit der Smartphone-Kamera scannen. Smartphone und TV müssen im selben vertrauenswürdigen Heimnetz sein.
3. Im Browser die verschlüsselte Datei herunterladen. Kontrollieren, dass die Datei tatsächlich außerhalb der TV-App (z. B. in den Downloads des Smartphones) gespeichert wurde. Transfer am TV beenden.
4. Alternativ **Als Datei speichern** verwenden, sofern ein Android-Dateidialog installiert ist. Datei außerhalb des App-Speichers aufbewahren. Passwort separat im Passwortmanager sichern.

## Wiederherstellen nach Neuinstallation

1. StreamVault ab 1.3.2 installieren. Datensicherung → Sicherung wiederherstellen.
2. **Vom Smartphone oder PC übertragen (WLAN)** wählen, QR-Code scannen und die zuvor gespeicherte .svb-Datei auswählen und übertragen. Alternativ die Datei direkt öffnen.
3. Passwort ausschließlich in StreamVault eingeben. Die App prüft die komplette Datei vor der Übernahme.
4. Sicherungsstand bestätigen. Bestehende Daten in den gesicherten Bereichen werden ersetzt; bei einer frischen Installation werden sie wiederhergestellt. Der automatische HTTPS-Sync wird pausiert, damit er den wiederhergestellten Stand nicht unbemerkt verändert.

## Umfang

- Gronkh.tv-Bibliothek, Favoriten, Verlauf, Fortschritt, Gesehen-Status, Wiedergabezeit, persönliche Listen und Warteschlange.
- YouTube-API-Schlüssel, Favoriten, Verlauf, Fortschritt und Wiedergabepräferenz. YouTube-Metadaten behalten ihr ursprüngliches Alter; abgelaufene Metadaten werden nicht übernommen.
- Suchverlauf, TV-Startbereich, Autoplay und Chatbreite.
- Keine Twitch-Sitzung, Cookies, Sync-Token oder Server-Adresse, Watch-Next-IDs, Benachrichtigungsfreigaben, Archivcache, Videos oder Update-Dateien. Diese geräte-/kontogebundenen Funktionen nach Neuinstallation separat einrichten.
- Die ältere JSON-Bibliothekssicherung und HTTPS-Synchronisierung bleiben erhalten, enthalten weiterhin keinen API-Schlüssel.

## Sicherheit & Grenzen

SVB1 verwendet AES-256-GCM mit zufälligem Salz und Nonce sowie PBKDF2-HMAC-SHA256 (600.000 Iterationen); sämtliche Nutzdaten sind verschlüsselt und authentifiziert. Ohne das Passwort gibt es keine Wiederherstellung. Es wird nicht in der App gespeichert. Maximale Klartextgröße 16 MiB. Daten werden vollständig entschlüsselt und validiert, bevor vorhandene Einstellungen ersetzt werden; bei Speicherfehlern versucht die App eine Rücksetzung, SharedPreferences bietet jedoch keine atomare Transaktion über mehrere Dateien.

WLAN-Transfer: Nur im Heimnetz verwenden. Kurzzeitiger HTTP-Dienst an einer privaten IPv4-Adresse mit zufälligem Zugriffslink (bis zu fünf Minuten), kein Internetserver. Nur die verschlüsselte Datei wird übertragen; kein Passwort und kein unverschlüsselter Schlüssel. Gerät und Browser müssen lokale HTTP-Verbindungen erlauben. Wenn der Transfer geschlossen wird oder die App verlassen wird, endet der Zugriff. Der Schlüssel bleibt nach dem Import ausschließlich in den privaten YouTube-Einstellungen der App; Google kann einen Schlüssel unabhängig davon deaktivieren.
