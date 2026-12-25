# App-Vorlage

Grundgerüst der NFD-Apps: läuft auf GrapheneOS, wird von GitHub gebaut und über Obtainium aktualisiert.
Kotlin und Jetpack Compose, ab Android 11, keine Google-Dienste.

**Wie eine NFD-App aussieht und funktioniert, steht in [NFD-APPS.md](NFD-APPS.md).**

## Neue App anlegen

1. Oben auf **Use this template > Create a new repository**, Sichtbarkeit **Public**.
2. Unter **Settings > Secrets and variables > Actions** das Secret `KEYSTORE_PASSWORD` anlegen: zufällig, mindestens
   32 Zeichen. Auch im Passwort-Manager speichern, ohne es gibt es später keine Updates mehr.
3. In `app.properties` Name und ID eintragen und auf `main` pushen.
4. Unter **Actions > Signaturschlüssel erzeugen** auf **Run workflow**. Danach baut GitHub das erste Release.

Jeder Push auf `main` ergibt ein neues Release. `dev` wird gebaut und im Emulator getestet.
Diese README danach durch eine eigene ersetzen und `NFD-APPS.md` in der neuen App löschen, sie wird nur hier gepflegt.

## Installieren (Text für die README der App)

In [Obtainium](https://github.com/ImranR98/Obtainium) "Add App" wählen und die Adresse des Repos eintragen:

```
https://github.com/NFD-Joel/MeineApp
```
