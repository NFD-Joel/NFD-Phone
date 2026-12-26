# NFD Phone

Telefon und Kontakte in einer App, für Android 11+ und GrapheneOS. Ohne Internet, ohne Google-Dienste, ohne Konto.

**Stand:** 0.2, frühe Testversion. Richte gleich die Sicherung ein.

- Anrufliste nach Tagen, verpasste Anrufe rot, aufgenommene markiert
- Kontakte mit Favoriten, Bildern, Geburtstag, Adresse und Notiz. Sie bleiben im Speicher von Android, andere Apps sehen sie weiterhin
- Wählfeld, das auch Namen findet
- Eigener Anrufbildschirm: stumm, Lautsprecher und Bluetooth, Tastenfeld, Halten, zweiter Anruf, Konferenz, zwei SIM-Karten. Geht auch nach einem Neustart vor dem ersten Entsperren
- Einzelne, versteckte oder alle unbekannten Nummern blockieren. Einzelne Nummern stehen in der Sperrliste von Android und gelten auch in NFD Messages
- Ans Zurückrufen erinnern lassen, beim Ablehnen eine kurze Nachricht schicken
- Widget mit Favoriten, ein Tipp ruft an
- Import von der SIM-Karte und aus .vcf-Dateien, tägliche Sicherung als .vcf, Papierkorb, Rückgängig

## Anrufe aufnehmen

Android lässt nur die eigene Telefon-App aufnehmen. Dafür vorher in den Einstellungen unter „Call screen“ zur Telefon-App von GrapheneOS wechseln. NFD Phone läuft daneben weiter und zeigt die Aufnahme danach beim passenden Anruf.

## Notrufe

Notrufe führt immer die Telefon-App von Android, egal welche App eingestellt ist. 24 Stunden danach werden versteckte und unbekannte Nummern nicht blockiert.

## Installieren und aktualisieren

In [Obtainium](https://github.com/ImranR98/Obtainium) "Add App" wählen und diese Adresse eintragen:

```
https://github.com/NFD-Joel/NFD-Phone
```

## Geplant

Abgleich mit eigenem Server (Docker).

## Wo was steht

- `core/`: Nummern, Anrufliste, Kontaktdateien. Ohne Android, mit Tests
- `data/`: Kontakte, Anrufliste, Aufnahmen, Erinnerungen, Sicherung, Widget
- `call/`: laufende Anrufe, Blockieren, Wählen
- `ui/`: Bildschirme
- `app.properties`: Name, ID, Version, erlaubte Berechtigungen

Aufbau und Regeln aller Apps: [Profil der NFD-Apps](https://github.com/NFD-Joel/app-template/blob/main/NFD-APPS.md).
