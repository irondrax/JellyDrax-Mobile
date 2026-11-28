**JellyDrax 1.2.1** – Optimierung.

### Verbessert
- **App-Größe 16,7 MB → 3,7 MB:** Der Code wird jetzt mit R8 verkleinert, ungenutzte Ressourcen entfernt.
- **Weniger Akkuverbrauch:** Im Hintergrund pausiert die Weboberfläche, wenn nichts abgespielt wird.
- **Weniger Datenverbrauch:** Genre-Cover laden erst, wenn sie in Sichtweite kommen.
- **Keine unnötige Arbeit während der Wiedergabe:** Die JellyDrax-Logik ruht im Video-Player.
- **Behoben:** Hintergrund-Threads der Download-Liste wurden nicht beendet.
- **Schnellerer Start:** Die WebView wird parallel zur Serverprüfung vorbereitet.
- **Media Bar:** zeigt nach 30 Minuten neue Titel.
- **Sicherheit:** Android-Cloud-Sicherung abgeschaltet, damit das Zugangs-Token nicht im Backup landet.

### Hinweis
Ältere Version vor dem Umbenennen in *JellyDrax Mobile*. Sie enthält noch keine Update-Funktion. Für die aktuelle Version siehe das neueste Release.
