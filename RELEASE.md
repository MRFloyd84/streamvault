# Signierte Releases

1. Auf einem vertrauenswürdigen Rechner mit JDK einen dauerhaften PKCS12-Schlüssel erzeugen: `keytool -genkeypair -keystore streamvault-signing.p12 -storetype PKCS12 -alias streamvault -keyalg RSA -keysize 3072 -validity 10000`. Ein starkes, einzigartiges Passwort wählen. Schlüssel und Passwort getrennt sichern. Nie committen.
2. GitHub Repository Settings > Secrets and variables > Actions: `STREAMVAULT_KEYSTORE_B64` (Ausgabe von `base64 -w0 streamvault-signing.p12`) und `STREAMVAULT_KEYSTORE_PASSWORD` anlegen. Nicht im Chat teilen.
3. Actions > Signed release > Run workflow auf main. Der Workflow erstellt eine signierte APK, verifiziert sie und erstellt ein Release mit SHA-256-Datei. Ein existierender Tag wird nicht überschrieben.
4. Erst nach Prüfung von Nutzungsrechten, Repository-Historie, Actions-Protokollen und Lizenzentscheidung die Sichtbarkeit ändern. Ohne öffentliches Release bleibt der integrierte Updater nicht verfügbar.
5. Für jede neue stabile Version versionCode und versionName in app/build.gradle.kts erhöhen, CHANGELOG.md aktualisieren, Debug-Build testen und Signed release manuell starten.

Einmaliger Signaturwechsel: Android akzeptiert keine Updates mit abweichender Signatur. Vor Deinstallation alte Daten sichern; TV-Daten ohne funktionierenden Dokumentanbieter können verloren gehen. Kein automatischer Signaturwechsel. Der Updater prüft SHA-256, Paketname, Versionscode und Zertifikat vor dem Android-Installer. Nutzerbestätigung erforderlich.
