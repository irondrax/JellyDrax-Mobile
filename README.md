<p align="center">
  <img src="app/src/main/assets/native/logo.svg" width="96" alt="JellyDrax Mobile Logo">
</p>

<h1 align="center">JellyDrax <i>Mobile</i></h1>

<p align="center">
  Ein Android-Client für deinen eigenen <a href="https://jellyfin.org">Jellyfin</a>-Server –<br>
  mit eigenem Design, Media Bar, Genre-Rubriken und Offline-Downloads.
</p>

<p align="center">
  <a href="https://github.com/irondrax/JellyDrax-Mobile/releases/latest"><b>⬇ Neueste Version herunterladen</b></a>
</p>

---

## Was ist JellyDrax Mobile?

JellyDrax Mobile verbindet sich mit deinem Jellyfin-Server und zeigt deine Filme und Serien in einem eigenen, anpassbaren Design. Die App baut auf der Weboberfläche deines Servers auf. Deshalb funktionieren **Server-Plugins wie Intro Skipper** genauso wie im Browser, und der **Video-Player bleibt der originale Jellyfin-Player**.

Für unterwegs lädst du Filme und Folgen aufs Handy und schaust sie **offline**. Ohne Verbindung zum Server öffnet die App automatisch deine Downloads.

<p align="center"><img src="docs/startseite.png" width="720" alt="Startseite mit Media Bar und Genre-Rubriken"></p>

## Funktionen

### 🎬 Media Bar
Ein großes Titelbild-Karussell auf der Startseite mit Logo, Jahr, Bewertung, Altersfreigabe, Laufzeit, Genres und Beschreibung. Es hat Knöpfe für **Abspielen/Fortsetzen**, **Mehr Infos** und **Favorit**.

- **7 Stile:** Kino, Poster, Geteilt, Glas, Minimal, Karussell, Magazin
- **Inhalt:** zufällig, ungesehen, neu hinzugefügt, am besten bewertet, Favoriten; nur Filme, nur Serien oder beides
- **Aussehen:** Größe (groß, mittel, klein oder **16:9 – ganzes Bild** mit Text darunter), volle Breite oder Karte, links oder zentriert, Übergang (Überblenden, Schieben, Zoom), Anzeige (Punkte, Zeitbalken, Zähler)
- Automatisches Weiterblättern, Wischen, langsamer Zoom aufs Hintergrundbild
- Media-Bar-Plugins des Servers können ausgeblendet werden, damit nichts doppelt erscheint

<p align="center"><img src="docs/media-bar-stile.png" width="720" alt="Die sieben Media-Bar-Stile"></p>

### 🏷️ Genre-Rubriken
Zusätzliche Reihen auf der Startseite, zum Beispiel Action, Science-Fiction, Fantasy oder Comedy. **Jedes Genre deines Servers lässt sich per Schalter ein- und ausschalten.** Einstellbar sind außerdem:
- Position
- Sortierung
- Medientyp
- Poster oder Breitbild
- Anzahl Titel

### 🎨 Design
- **11 fertige Themes:** Drax, Mitternacht (OLED), Jellyfin Classic, Karmesin, Smaragd, Sonnenuntergang, Ozean, Nord, Dracula, Gold, Hell
- **Akzentfarbe:** 12 Farben oder eine eigene per Farbregler
- **Karten:** Ecken, Kartenstil (Schatten, flach, Rahmen, Leuchten), Kartengröße, Titel unter Covern
- **Seite:** Textgröße, Kopfzeile (Milchglas, deckend, transparent), Rubriktitel-Stil
- **Weitere Schalter:** OLED-Schwarz, Farbverlauf, einheitlicher Hintergrund statt Medienbilder, eigene Schrift, Animationen reduzieren
- Eigenes CSS des Servers wird auf Wunsch ignoriert, der Video-Player bleibt immer unverändert

<p align="center"><img src="docs/einstellungen.png" width="720" alt="Einrichtung und Einstellungen"></p>

### ⬇️ Offline-Downloads
- Im ⋮-Menü einer Folge oder eines Films „Herunterladen“ wählen. Bei Staffeln und Serien gibt es „Alle herunterladen“.
- Gespeichert werden Video, Cover, Untertitel und Intro-/Abspann-Marken.
- **Qualität:** Automatisch (Original, wenn das Handy es abspielen kann, sonst wandelt der Server z. B. DTS-Ton nach AAC um), Original, 1080p, 720p, 480p
- Optional nur über WLAN
- **Offline-Player:**
  - „Intro überspringen“
  - Fortsetzen an der letzten Position
  - nächste Folge automatisch
  - Bild-in-Bild
- Gesehen-Status und Position werden beim nächsten Online-Start mit dem Server abgeglichen.

### 🔄 Updates in der App
JellyDrax Mobile prüft beim Start (höchstens einmal täglich) die [Releases dieses Repositorys](https://github.com/irondrax/JellyDrax-Mobile/releases). Neue Versionen installierst du direkt in der App unter **Einstellungen › Updates**. Android installiert ein Update nur, wenn es mit demselben Schlüssel signiert ist wie die installierte App.

## Installation

1. Lade die neueste `JellyDrax-Mobile-x.y.z.apk` von der [Release-Seite](https://github.com/irondrax/JellyDrax-Mobile/releases/latest).
2. Öffne die Datei und erlaube, wenn Android fragt, die Installation aus dieser Quelle.
3. Gib die Adresse deines Servers ein, z. B. `http://192.168.178.20:8096`, und melde dich an.
4. Erlaube beim ersten Start den Zugriff auf **Geräte in der Nähe**. Darüber gibt Android ab Version 17 den Zugriff aufs Heimnetz frei.

Für Downloads braucht dein Jellyfin-Benutzer das Recht **„Herunterladen von Inhalten erlauben“** (Dashboard › Benutzer).

**Voraussetzungen:**
- Android 9 oder neuer, getestet für das Samsung Galaxy S24+ mit One UI 9
- ein Jellyfin-Server ab Version 10.9

## Selbst bauen

```bash
./gradlew assembleRelease
```

Ohne Signaturdaten entsteht eine unsignierte APK. Zum Signieren legst du eine `keystore.properties` neben das Projekt. Die Datei ist von Git ausgeschlossen:

```properties
storeFile=/pfad/zu/deinem.jks
storePassword=…
keyAlias=…
keyPassword=…
```

### Neue Version veröffentlichen

1. `versionCode` und `versionName` in `app/build.gradle.kts` erhöhen.
2. Optional Release-Notizen in `release-notes/vX.Y.Z.md` anlegen.
3. Auf `main` pushen.

Der Workflow [`release.yml`](.github/workflows/release.yml) bemerkt die neue Versionsnummer. Er baut die signierte APK, prüft den Signaturschlüssel, legt den Tag `vX.Y.Z` an und veröffentlicht das Release. Danach findet die App das Update selbst. Gibt es das Release schon, tut der Workflow nichts.

Den Signaturschlüssel liest der Workflow aus diesen Repository-Secrets (Settings › Secrets and variables › Actions):

| Secret | Inhalt |
|---|---|
| `JD_KEYSTORE_B64` | Keystore-Datei, Base64-kodiert |
| `JD_STORE_PASSWORD` | Passwort des Keystores |
| `JD_KEY_ALIAS` | Alias des Schlüssels |
| `JD_KEY_PASSWORD` | Passwort des Schlüssels |

## Technik

- Kotlin, Android SDK 35, Media3/ExoPlayer, OkHttp, Material 3
- Die Weboberfläche des Servers läuft in einer WebView. JellyDrax Mobile bindet sich über die NativeShell-Schnittstelle von Jellyfin ein: Downloads, Einstellungen und Vollbild.
- Design, Media Bar und Genre-Rubriken stecken in `app/src/main/assets/native/` (`jellydrax.css`, `jellydrax.js`). Sie werden auf der Player-Seite (`#/video`) komplett abgeschaltet.

## Lizenzen

JellyDrax Mobile ist ein inoffizieller Client und steht in keiner Verbindung zum Jellyfin-Projekt. Mitgelieferte Schriften: [Inter](licenses/Inter-OFL.txt) und [Dancing Script](licenses/DancingScript-OFL.txt), beide unter der SIL Open Font License 1.1.
