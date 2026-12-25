# W′-Akku für den Hammerhead Karoo

Ein Datenfeld für den Karoo 2 und den neuen Karoo. Es zeigt als Akku, wie viel Arbeit über deiner FTP noch übrig ist (W′-Bilanz), in Prozent und kJ.

- Über der FTP leert sich der Akku, darunter lädt er sich wieder auf. In der Pause erholst du dich.
- Bei jeder neuen Fahrt ist er voll.
- Fällt er unter die Warnschwelle (Standard 25 %), kommt eine rote Warnung mit Ton. Die nächste Warnung kommt erst, wenn der Akku sich vorher auf 10 Prozentpunkte über der Schwelle erholt hat.
- Grün ab 50 %, gelb bis zur Warnschwelle, darunter rot.
- Die Rechnung läuft die ganze Fahrt im Hintergrund, auch wenn das Feld gerade nicht zu sehen ist. Startet die App mitten in der Fahrt neu, übernimmt sie den letzten Stand.

Einstellungen (FTP, W′, Warnschwelle) öffnest du auf dem Karoo über die App-Liste, App „W′-Akku“. Standard: FTP 330 W, W′ 26,4 kJ, Warnung unter 25 %.

## APK herunterladen

Jeder Push auf `main` baut die App neu. Die fertige Datei liegt danach unter **Releases → latest → `w-akku.apk`**.

## Installieren auf dem Karoo 2 (per USB und adb)

1. **Entwicklermodus am Karoo:** Einstellungen → Über → mehrmals auf die Build-Nummer tippen, bis der Entwicklermodus an ist. Dann in den Entwickleroptionen **USB-Debugging** einschalten.
2. **adb auf dem Computer:** Die „Android SDK Platform-Tools“ von Google herunterladen und entpacken.
3. **Verbinden:** Karoo per USB-Datenkabel anschließen. Im Ordner der Platform-Tools ein Terminal öffnen und `adb devices` eingeben (Mac: `./adb devices`). Auf dem Karoo die Anfrage erlauben.
4. **Installieren:** `adb install w-akku.apk` (für ein Update: `adb install -r w-akku.apk`).
5. **Neu starten:** Den Karoo einmal aus- und wieder einschalten.

Auf dem neuen Karoo (3. Generation) geht es auch ohne Computer: den Link zur APK auf dem Handy lange drücken und an die Hammerhead-App teilen.

## Feld auf eine Seite legen

Profil bearbeiten → Seite wählen → auf ein Datenfeld tippen → unter den Erweiterungen „W′-Akku“ wählen. Am besten in voller Breite, dann siehst du Prozent und kJ.

## Technik

- Android-App mit Hammerheads [karoo-ext](https://github.com/hammerheadnav/karoo-ext).
- Modell: `WPrimeModel.kt` (Differenzial-Modell, Leistung über 3 Sekunden ohne Wert zählt als 0 W).
- Gebaut wird mit GitHub Actions (`.github/workflows/build.yml`). Den Zugang zum karoo-ext-Paket liefert der automatische Token des Workflows.
- Signiert ist die APK mit einem festen Android-Entwicklerschlüssel (`app/debug.keystore`, Standard-Passwort), damit Updates über die alte Version installiert werden können.
