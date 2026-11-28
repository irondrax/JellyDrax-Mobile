# JellyDrax – Jellyfin-Client für Android mit eigenem Design und Offline-Downloads

## Installation
1. Lade `JellyDrax-1.0.0.apk` auf das Handy.
2. Öffne die Datei und erlaube, wenn One UI fragt, „Apps aus dieser Quelle installieren“.
3. Gib beim ersten Start die Server-Adresse ein, z. B. `http://192.168.178.20:8096`.

## So funktioniert's
- **Online:** Die App zeigt die Weboberfläche deines eigenen Servers. Plugins, die die Weboberfläche erweitern, laufen deshalb genau wie im Browser. Dazu gehören z. B. Media Bar, Intro Skipper, Themes und Custom CSS.
- **Herunterladen:** Bei einem Film oder einer Folge tippst du auf ⋮ und dann auf „Herunterladen“. Bei Staffeln und Serien gibt es „Alle herunterladen“. Gespeichert werden Video, Cover, Untertitel und Intro-/Abspann-Marken.
  Dein Benutzer braucht auf dem Server das Recht **„Herunterladen von Inhalten erlauben“**.
- **Downloads ansehen:** über das Benutzermenü (Profilbild) → „Downloads“. Ohne Verbindung zum Server öffnet die App die Downloads automatisch.
- **Offline-Player:** Er hat einen Knopf „Intro überspringen“ bzw. „Abspann überspringen“ (Daten vom Intro Skipper). Er setzt an der letzten Position fort, spielt die nächste heruntergeladene Folge automatisch ab und unterstützt Bild-in-Bild.
- **Sync:** Fortschritt und „gesehen“ aus dem Offline-Modus werden beim nächsten Online-Start an den Server übertragen.
- **Einstellungen** (Zahnrad in den Downloads oder Benutzermenü → „Client-Einstellungen“):
  - Download-Qualität: Automatisch, Original, 1080p, 720p oder 480p
  - Nur über WLAN herunterladen
  - Server ändern

## Design
- **11 fertige Themes:** Drax, Mitternacht (OLED), Jellyfin Classic, Karmesin, Smaragd, Sonnenuntergang, Ozean, Nord, Dracula, Gold, Hell.
- **Anpassen:** Akzentfarbe (12 Farben oder eigene Farbe per Farbregler), Textgröße, Kartengröße, Kartenstil (Schatten, flach, Rahmen, Leuchten), Titel unter Covern, Kopfzeile (Milchglas, deckend, transparent), Rubriktitel (Farbbalken, schlicht, Akzentfarbe, unterstrichen), Animationen reduzieren, OLED-Schwarz, Medienbilder im Hintergrund (standardmäßig aus, Hintergrund einheitlich), Farbverlauf im Hintergrund, Ecken (eckig, rund, extra rund), JellyDrax-Schrift (Inter).
- **Server-CSS:** Eigenes CSS des Servers wird standardmäßig ignoriert (abschaltbar).
- **Video-Player:** Er bleibt unverändert. So funktionieren Server-Plugins wie Intro Skipper dort wie gewohnt.

## Media Bar
- Großes Titelbild-Karussell auf der Startseite mit Logo, Jahr, Bewertung, Altersfreigabe, Laufzeit, Genres und Beschreibung.
- Knöpfe: Abspielen bzw. Fortsetzen, Mehr Infos, Favorit.
- Wechselt automatisch, lässt sich wischen, langsamer Zoom auf das Hintergrundbild.
- Einstellbar: Inhalt (zufällig, ungesehen, neu, am besten bewertet, Favoriten), Medientyp, Anzahl, Größe, Form (volle Breite oder Karte), Ausrichtung, Übergang (überblenden, schieben, Zoom), Anzeige (Punkte, Zeitbalken, Zähler), automatisches Weiterblättern mit Wechselzeit, sichtbare Elemente (Logo, Infos, Beschreibung, Favoriten-Knopf).
- Ein Media-Bar-Plugin des Servers kann ausgeblendet werden, damit nichts doppelt erscheint.

## Startseite: Genre-Rubriken
- Zusätzliche Rubriken wie Action, Science-Fiction, Fantasy. Jedes Genre deines Servers lässt sich per Schalter ein- und ausschalten.
- Einstellbar: Position (über oder unter den Server-Rubriken), Reihenfolge (zufällig, neueste, beste Bewertung, A–Z), Medientyp, Kartenform (Poster oder Breitbild), Titel je Rubrik.
- „Alle“ öffnet die komplette Genre-Liste des Servers.

## Selbst bauen
```
ANDROID_HOME=/pfad/zum/sdk gradle assembleRelease
```
Signiert wird mit `keystore/finpocket.jks` (Passwort `finpocket`). Bewahre die Datei auf: Updates lassen sich nur mit demselben Schlüssel installieren.
