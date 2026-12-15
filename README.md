# KontoRadar 2.1

Android-App (Kotlin, Jetpack Compose), die Abos und Verträge findet, Kündigungsfristen berechnet, rechtzeitig erinnert und beim Kündigen hilft. Alle Daten bleiben auf dem Gerät.

## Neu in 2.0 und 2.1

**Echte Daten statt Vorführung**
- Alle Verträge, Kündigungen und Einstellungen werden gespeichert (JSON im privaten App-Speicher). Eine beschädigte Datei wird gesichert statt überschrieben.
- Die App startet leer, mit einem Willkommensbildschirm. Beispielverträge gibt es nur auf Wunsch, sie sind als „Beispiel“ markiert und lassen sich wieder entfernen.

**Fristen werden berechnet**
- Pro Vertrag: Vertragsbeginn, Mindestlaufzeit, Verlängerung, Kündigungsfrist (Tage, Wochen, Monate) oder „jederzeit kündbar“.
- Daraus berechnet die App den letzten sicheren Kündigungstag (mit einem Tag Puffer) und das Vertragsende. Verpasste Fristen rollen korrekt in die nächste Laufzeit.
- Radar mit „Nächste Fristen“ als Fortschrittsbalken; Warnstufen nach Resttagen.

**Kontoauszug-Import (CSV)**
- Liest CSV-Exporte deutscher Banken (Sparkasse, Volksbank, DKB, ING, comdirect, N26 …): Trennzeichen, Kopfzeilen, Zeichensatz und deutsche Beträge werden erkannt.
- Findet regelmäßige Abbuchungen (monatlich, vierteljährlich, halbjährlich, jährlich), erkennt Preiserhöhungen und ignoriert Einkäufe mit schwankenden Beträgen sowie bereits beendete Abos. PayPal-Abbuchungen werden nach Verwendungszweck getrennt.
- Vorschau mit Auswahl, bevor etwas übernommen wird.

**Vertrags-Scan (ML Kit)**
- Liest Anbieter, E-Mail, Betrag, Zahlweise, Vertragsnummer, Vertragsbeginn, Laufzeit und Kündigungsfrist.
- Öffnet das Ergebnis im Editor zum Prüfen. Nicht erkannte Felder bleiben leer – es werden keine Werte mehr erfunden.
- Fehler behoben: Die Ladeanzeige endete, bevor die Texterkennung fertig war.

**Ehrliches Kündigen**
- Kündigungsschreiben mit eigenem Absender, Vertragsnummer und konkretem Kündigungstermin.
- Versand über die eigene Mail-App, „Teilen“ (Brief, Messenger) oder „Kopieren“ (Kündigungsbutton auf Websites). Danach fragt die App, ob wirklich verschickt wurde.
- Die simulierte „Direkt senden“-Funktion mit erfundener Versand-ID und die simulierte Anbieter-Bestätigung sind entfernt. Bestätigungen trägt man selbst ein.

**Erinnerungen**
- Tägliche Prüfung im Hintergrund (WorkManager): Benachrichtigung zum gewählten Vorlauf (7/14/30/45 Tage), 3 Tage vorher und am Vortag.
- Nachfrage, wenn eine verschickte Kündigung nach 14 Tagen nicht bestätigt ist.
- Frist mit einem Tipp als Termin in die Kalender-App eintragen (ohne Kalender-Berechtigung).

**Verwalten**
- Verträge anlegen, bearbeiten, löschen (mit „Rückgängig“), bewusst behalten, reaktivieren.
- Suche und Filter (laufend / erledigt), Sortierung nach nächster Frist.
- Spar-Hinweise werden aus deinen echten Daten berechnet: doppelte Dienste, Preiserhöhungen, kaum genutzte Verträge, fehlende Laufzeitdaten.
- „Schon gespart“-Anzeige für bestätigte Kündigungen; Arbeitszeit-Rechner in den Einstellungen.
- Dunkles Design.

**Sicherung**
- Einstellungen → Sicherung: alle Verträge, Kündigungen und den Absender als JSON-Datei speichern (z. B. in Google Drive) und auf einem anderen Handy wieder laden.
- Beim Laden wählbar: ersetzen oder nur Fehlendes ergänzen.
- Hinweis im Radar, wenn noch nie oder seit über 2 Monaten nicht gesichert wurde.
- Zusätzlich sichert Android die App-Daten automatisch im Google-Konto, wenn die Gerätesicherung eingeschaltet ist (`allowBackup`).

**Technik**
- Build-Fehler aus 1.0 behoben: fehlende `gradle.properties` (`android.useAndroidX=true`), App-Theme aus einer nicht eingebundenen Bibliothek, Gradle-Wrapper ergänzt.
- Kompilierfehler aus 1.0 behoben (ungültige Regex-Escapes wie `"\d"` in `OcrParser.kt`).
- INTERNET-Berechtigung aus dem eigenen Manifest entfernt; POST_NOTIFICATIONS ergänzt.
- Neue Abhängigkeiten: `androidx.work:work-runtime-ktx:2.9.1`, für Tests `junit:junit:4.13.2`.
- Unit-Tests für Fristberechnung, Betragserkennung, CSV-Import und Scan: `./gradlew test`.

## Web-App fürs iPhone (Ordner `web/`)

Dieselben Funktionen als Web-App, die in Safari läuft und sich über „Teilen → Zum Home-Bildschirm“ wie eine App installieren lässt. Kein Apple-Entwicklerkonto nötig.

- Speichert alles im Browser auf dem Gerät; Sicherung als Datei (gleiches Format wie die Android-App, also austauschbar).
- Kontoauszug-Import (CSV), Fristberechnung, Radar, Spar-Hinweise, Kündigungsschreiben über die Mail-App.
- Erinnerungen über den iPhone-Kalender (.ics mit drei Weckern pro Frist), weil Web-Apps auf dem iPhone ohne Server nicht im Hintergrund erinnern können.
- Vertrags-Scan über Live Text: Text im Foto/PDF markieren, kopieren, einfügen.
- Funktioniert offline (Service Worker).

Veröffentlichung: Der Workflow `web.yml` stellt die App bei jeder Änderung auf GitHub Pages bereit. Einmalig nötig: im Repository unter Settings → Pages bei „Source“ **GitHub Actions** wählen.

Tests der Rechenlogik: `node web/test/logic.test.js`

## Bauen

**Online mit GitHub (ohne eigenen Computer):**
1. Projekt in ein GitHub-Repository hochladen (inklusive des versteckten Ordners `.github`).
2. Bei jedem Hochladen baut GitHub die App automatisch (Reiter „Actions“ → „App bauen“). Dauert ca. 5–8 Minuten.
3. Im fertigen Lauf unten bei „Artifacts“ `KontoRadar-APK` herunterladen, entpacken und die `.apk` auf dem Handy installieren („Installation aus unbekannten Quellen“ für Browser/Dateien-App erlauben).

**Lokal:** Projekt in Android Studio öffnen (Ladybug oder neuer), Gradle synchronisieren lassen und auf einem Gerät oder Emulator ab Android 8 starten. Oder im Terminal: `./gradlew assembleDebug`.

Die gebaute APK ist eine Debug-Version zum Selbst-Installieren. Für den Play Store braucht es eine signierte Release-Version.

## Aufbau

```
data/        Modelle, Fristberechnung, Radar-Analyse, CSV- und Scan-Parser, Speicher
reminders/   Hintergrundprüfung und Benachrichtigungen
viewmodel/   Zustand und Aktionen der App
ui/          Bildschirme (Radar, Verträge, Kündigen, Einstellungen), Dialoge, Theme
```

Hinweis: Die App ist keine Rechtsberatung. Fristen im Zweifel im Vertrag prüfen.
