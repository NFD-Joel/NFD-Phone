# Profil der NFD-Apps

Muster für jede NFD-App. **Vor jeder neuen App und jeder größeren Änderung zuerst lesen.** Was hier steht, gilt überall und
muss nicht neu besprochen werden. Der Code dazu liegt in diesem Repo.

Stand: Dezember 2026

## 1. Die Apps

| App | Repo | ID | Besonderes |
|---|---|---|---|
| NFD Files + Gallery | NFD-Files-Gallery | `com.xaytag.files` | zwei Icons in einer App, ohne Internet, Tresor, versteckter Ordner |
| NFD Notes | NFD-Notes | `com.xaytag.notes` | Notizen, Checklisten, Aufnahmen als eigene Einträge |
| NFD Mail | NFD-Mail | `com.xaytag.mail` | einzige App mit Internet, eigenes Paket `com.xaytag.mail`, Schlüssel-Alias `nfdmail` |
| NFD Calendar | NFD-Calendar | `com.xaytag.calendar` | Jahr, Monat, Tag, Liste, Aufgaben, Wochenzeiten |

Geplant: NFD Phone (Telefon und Kontakte in einem), Uhr, Taschenrechner, Abgleich (siehe 7).

## 2. Grundsätze

- Läuft auf GrapheneOS ohne Einschränkung, keine Google-Dienste, kein Firebase, keine Play Services.
- Jede App hat ein eigenes öffentliches Repo und kommt über Obtainium.
- Funktioniert vollständig ohne Server und ohne Konto. Abgleich ist immer nur ein Zusatz.
- Internet nur für Mail und für den Abgleich mit dem eigenen Server. Sonst fehlt die Berechtigung ganz, und in den Einstellungen steht „No internet, no Google services.“
- Berechtigungen erst fragen, wenn man die Funktion benutzt. Ein Nein darf nichts kaputt machen.
- Oberfläche auf Englisch, einfache Wörter, keine Fachbegriffe. Code-Kommentare auf Deutsch.
- Die App muss schnell bleiben. Vor jedem Release mit vielen Einträgen messen.

## 3. Aussehen

**Grau mit Markierungen.** Flächen sind grau und weiß, Farbe ist die Ausnahme.

- **Blau heißt immer „aktiv“**: gewählter Tag, gewählter Reiter, Hauptknopf, Schalter an. Sonst nirgends.
- **Farben vergibt nur der Nutzer.** Sie erscheinen als kurzer Strich, kleines Quadrat oder Textmarker. **Nie** wird eine ganze Karte, Notiz, Aufnahme oder ein Termin eingefärbt.
- Sechs Farben mit festen Namen: `yellow orange red green teal violet`. Nicht grell.
- Schalter **„Color accents“** in den Einstellungen jeder App, die solche Farben hat: aus heißt alles grau.
- Keine Farben vom Hintergrundbild, keine Schatten, keine Verläufe, keine Dauerbewegung.
- Hell und dunkel folgen dem Handy. Beide immer prüfen.

| | Hell | Dunkel |
|---|---|---|
| Grund | `#F0F0F1` | `#141415` |
| Karte, Leiste | `#FFFFFF` | `#1F2022` |
| Fläche in der Karte | `#E6E6E8` | `#303135` |
| Text | `#202124` | `#E8E8EA` |
| Text leise | `#5C5E63` | `#A8A9AD` |
| Blau als Fläche | `#3D679F` | `#3D679F` |
| Blau als Schrift | `#3D679F` | `#A3BFE3` |
| Rot (Löschen) | `#C4483D` | `#E58A80` |

- **Schrift:** Figtree. Titel 32 fett, Unterseiten 28 fett, Zeilen 17 halbfett, zweite Zeile 15, Leiste 13. In Widgets geht nur die Systemschrift.
- **Ecken:** Karten 22, einzelne Zeilen 18, Knöpfe und Felder 14, runder Hauptknopf 60 groß mit 21.
- **Abstände:** Rand 12, zwischen Karten 8 bis 10, in Zeilen 16.
- **Symbole:** Linien 2,1 stark, runde Enden, 24 groß.

## 4. Aufbau der Bildschirme

- **Kopf:** großer Titel links, darunter klein, was gerade zu sehen ist. Rechts höchstens Suche und Menü.
- **Unterseiten:** Zurück-Pfeil, Titel, kein zweites Menü.
- **Leiste unten mit Symbol und Wort.** Dort steht alles Häufige: Edit, Move, Copy, Lock, Delete, oder die Ansichten der App. Höchstens fünf, zur Not sechs. Löschen steht rechts und ist rot. **Nichts Häufiges hinter drei Punkten.**
- **Auswählen durch Ziehen** in jeder Liste: halten, dann ziehen. Zurückziehen nimmt weg, am Rand scrollt es weiter. Die Leiste zeigt links „3 selected“ und bleibt gleich hoch, damit nichts verrutscht.
- **Rückgängig** nach jeder Änderung über die Meldung unten. Nachgefragt wird nur, wenn etwas endgültig ist.
- **Papierkorb**, leert sich nach 30 Tagen, einstellbar.
- **Zurück-Taste** führt immer einen Schritt zurück: erst Auswahl, dann Unterseite, dann App. Halb Eingegebenes geht nie still verloren.
- **Gesten** sind Abkürzungen. Alles muss auch ohne sie erreichbar sein.
- Tippfläche mindestens 44 hoch. Jedes Symbol ohne Wort hat eine Beschreibung für Vorlese-Funktionen.

**Einstellungen, immer in dieser Reihenfolge:** Appearance (Startansicht, Color accents, App icon), Inhalte der App, Reminders, Backup, Trash, About mit Version.

## 5. App-Icon

- Ein Linienmotiv auf einer ruhigen, einfarbigen Fläche. Kein Weiß als Fläche, kein Verlauf. Linien 4,8 stark, Motiv in der Mitte, Maßstab 0,9.
- 16 Farben zur Auswahl, 8 kräftige mit weißen Linien und 8 zarte mit dunklen. Blau ist der Standard.
- Technisch hat jede Farbe einen `activity-alias`, nur einer ist an. **Die Namen nie ändern**, sonst verschwindet das Icon vom Startbildschirm. Der blaue heißt immer `.MainActivity`.

## 6. Widgets

- Gleiche Flächen und Karten wie die App, Farben nur als Strich.
- 4x2 auf dem Handy des Nutzers sind etwa **374 x 225 dp**. Dort müssen **drei Einträge** hinpassen.
- Karten füllen die Höhe aus. Sind es weniger Einträge, bleiben sie normal groß.
- Gesperrtes erscheint ohne Titel. Widgets wecken das Handy nicht auf.
- Nur in RemoteViews erlaubte Views benutzen: kein einfaches `View`, kein `Space`.

## 7. Daten

- Eigene SQLite-Datenbank, im Speicher gehalten, geschrieben der Reihe nach im Hintergrund.
- **Für den Abgleich vorbereitet**, von der ersten Version an: feste ID (UUID), `created`, `modified`, `trashed`, `rev` und eine Tabelle `gone` für endgültig Gelöschtes.
- Datenbank erweitern: Version erhöhen, Spalte mit Standardwert, und einen Test mit der alten Datenbank schreiben.
- **Sicherung:** Der Nutzer wählt einen Ordner. Gesichert wird beim Verlassen der App, wenn sich etwas geändert hat. Das Format ist offen und ohne die App lesbar (Markdown, `.ics`, `.vcf`). Bei Tagesdateien bleiben die letzten 14.
- Wiederherstellen fügt hinzu und überschreibt nie Neueres.
- **Abgleich (geplant):** ein Docker-Container für alle Apps, auf dem eigenen Server. Eingerichtet wird er **in jeder App einzeln** (Server, Anmeldung, an oder aus), es gibt keine eigene Sync-App. Ziel: private Sicherung, mehrere Geräte, Zugriff von überall. Betrifft Notes, Calendar und Phone. Ohne eingetragenen Server baut die App keine Verbindung auf.
- Zeiten im Kalender sind Ortszeit: 14 Uhr bleibt 14 Uhr.

## 8. Sperren

- Einzelne Einträge sperren, geöffnet per Fingerabdruck, sonst mit PIN, Muster oder Passwort des Handys. Kein eigenes App-Passwort.
- Titel, Ort und Inhalt sind überall verborgen: Listen, Suche, Benachrichtigungen, Widgets, letzte Apps.
- Beim Verlassen der App ist alles wieder zu.
- In der Sicherung nur verschlüsselt (AES-256-GCM, PBKDF2 mit 600 000 Durchläufen) und nur, wenn der Nutzer dafür ein Passwort gesetzt hat. Sonst bleibt es draußen, und die App sagt das.

## 9. Erinnerungen

- Es ist immer nur ein Wecker gestellt, für die nächste Erinnerung. `USE_EXACT_ALARM`, ohne Google.
- Nach Neustart, Update, Uhr- und Zeitzonenwechsel neu stellen. Verpasstes nachholen.
- Benachrichtigung mit „Done“ und „In 10 minutes“, auf dem Sperrbildschirm ohne Inhalt.

## 10. Technik

- Kotlin, Jetpack Compose (BOM 2024.12.01), Gradle 8.11.1, JDK 17, SDK 35, ab Android 11. Möglichst keine weiteren Bibliotheken, nichts mit nativem Code.
- Paket immer `com.xaytag.app`, nach außen zählt nur `id` in `app.properties`: `com.xaytag.<name>`.
- `core/` ohne Android und mit Tests, `data/` für Speicher und System, `ui/` für Bildschirme.
- Nur eine Activity: `AppActivity`.
- Tempo: Zahlen und viele kleine Texte zeichnen statt einzeln setzen. Teures im Hintergrund rechnen. Nachbarseiten erst nach dem Start vorbereiten.

**Bausteine in diesem Repo, unverändert übernehmen**

| Datei | Inhalt |
|---|---|
| `Theme.kt`, `res/font` | Farben, Schrift, Ecken |
| `ui/Kit.kt` | Kopf, Leiste, Karten, Zeilen, Datum und Uhrzeit wählen, Auswahl, Farbfelder |
| `ui/AppIcon.kt` | Icon-Farben und ihre Auswahl |
| `ui/DragSelect.kt` | Auswählen durch Ziehen |
| `ui/Dialogs.kt`, `ui/PasswordDialog.kt` | Name, Bestätigung, Passwort |
| `data/Unlock.kt` | Fingerabdruck und PIN |
| `data/SafTree.kt` | gewählter Ordner |
| `core/Sealed.kt` | Verschlüsselung in der Sicherung |

Verbessert man einen Baustein in einer App, kommt die Änderung auch hierher.

## 11. Nie ändern

- `id` in `app.properties` und den Signaturschlüssel
- Name von `.github/workflows/build.yml` (sonst zählt GitHub wieder ab 1)
- Namen der `activity-alias`
- Kennung am Anfang verschlüsselter Dateien

## 12. Bauen, testen, veröffentlichen

1. Entwickelt wird auf dem Zweig `dev`. GitHub baut, prüft die Berechtigungen und bedient die App im Emulator. Bilder liegen danach auf dem Zweig `shots`.
2. Bilder ansehen, hell und dunkel. Tempo mit vielen Einträgen messen.
3. Erst wenn alles grün ist, als **ein** Commit auf `main`. Jeder Push auf `main` ist ein Release.
4. **Ein Release pro Version.** Viele kleine bringen Obtainium an das Abfragelimit von GitHub.
5. Signatur mit dem vorigen Release vergleichen.

Fehlgeschlagene Tests bleiben rot und werden nicht versteckt.

**Schlüssel:** Er liegt verschlüsselt in `signing/release.p12`, das Passwort als Secret `KEYSTORE_PASSWORD` (bei Mail `KEYSTORE_PASSWORD_NEW`) und im Passwort-Manager. Passwörter und Schlüssel gehören nie in einen Chat.

## 13. Neue App: Reihenfolge

1. Aufbau und Funktionen mit dem Nutzer durchgehen, Ansichten als Bild zeigen. **Erst danach bauen.**
2. Repo aus dieser Vorlage anlegen, `NFD-<Name>`, öffentlich.
3. Secret `KEYSTORE_PASSWORD` anlegen, zufällig, mindestens 32 Zeichen, auch im Passwort-Manager.
4. `app.properties` ausfüllen, `ic_fg.xml` und `ic_fg_soft.xml` zeichnen, Beispiel in `AppModel.kt` und `Root.kt` ersetzen, Kennung in `Sealed.kt` anpassen.
5. Lauf „Signaturschlüssel erzeugen“ starten. Danach entsteht das erste Release.
6. README der App schreiben und die App oben in die Tabelle eintragen.

**Fertig ist eine App, wenn** sie Leiste unten, Auswählen durch Ziehen, Rückgängig, Papierkorb, Color accents, Icon-Farben, Suche, Sicherung und hell wie dunkel hat, soweit es zu ihr passt.
