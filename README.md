# InternetFreiheit

[![Android CI](https://github.com/paulhoehne2006-a11y/InternetFreiheit/actions/workflows/ci.yml/badge.svg)](https://github.com/paulhoehne2006-a11y/InternetFreiheit/actions/workflows/ci.yml)

Jugendschutz-App für Android. Eltern legen fest, welche Apps wann und wie lange laufen dürfen, und können einzelnen Apps das Internet abdrehen. Das Kind sieht jederzeit, was gerade gilt und wie es sich selbst mehr Zeit verdienen kann.

Alles läuft lokal auf dem Gerät. Es gibt kein Konto, keine Cloud und kein Tracking.

<p>
  <img src="docs/screenshots/child_home.png" width="260" alt="Ansicht für das Kind: verbleibende Zeit und gesperrte Apps" />
  &nbsp;
  <img src="docs/screenshots/parent_pin.png" width="260" alt="Eltern-Bereich mit PIN-Abfrage" />
</p>

## Funktionen

**Regeln**
- **App-Regeln:** sperren, Zeitfenster (werktags/Wochenende, auch über Mitternacht), Tageslimits, „immer erlaubt“.
- **Kategorie-Budgets:** gemeinsame Tageslimits für ganze Kategorien wie Spiele, Videos oder Social Media. Eingelöste Bonus-Minuten werden angerechnet.
- **Ferienmodus:** nutzt an Wochentagen die Wochenend-Regeln.
- **Bildschirmpausen:** standardmäßig 45 Minuten am Stück, dann 10 Minuten Pause (wählbar: 15, 30, 45, 60, 90, 120 oder 180 Min. Nutzung und 5, 10, 15, 20, 30, 45 oder 60 Min. Pause). Gilt auch nach einem Neustart, auch mit eigenen Dauern.
- **Internet-Sperre:** Ein lokaler VPN schneidet einzelne Apps oder alle vom Netz ab. Es wird kein Datenverkehr nach außen umgeleitet.

**Für den Alltag**
- **Schnell-Modi:** Lern-Modus, Schlafenszeit (mit Zeitplan und „Heute beenden“), Sofort-Sperre. Laufende Modi lassen sich um 15 oder 30 Minuten verlängern.
- **Aufgaben und Belohnungen:** Pflicht-Aufgaben sperren Spiele, Videos, Social Media und Browser, bis die Eltern sie bestätigen. Bonus-Aufgaben füllen ein Guthaben, das das Kind selbst einlösen kann, auch direkt auf dem Sperrbildschirm.
- **Sonderfreigabe:** 15, 30 oder 60 Minuten Extra-Zeit per Freigabe-PIN oder Authenticator-Code.
- **Fernsteuerung vom iPhone:** Freigeben, Sperren und Lernzeit per Kurzbefehl über [ntfy](https://ntfy.sh) oder einen eigenen `ntfy`-Server (nur `https://`). Jeder Befehl ist mit einem geheimen Schlüssel signiert.
- **Protokoll und Wochenbericht:** Manipulationsversuche, Neustarts, Zeitänderungen und Freigaben. Der Wochenbericht zählt dieselben Apps wie die Tagesübersicht plus deinstallierte Apps; Startbildschirm, System-UI und InternetFreiheit selbst bleiben außen vor.

### Welche Regel gewinnt

Eine Sperre schlägt jede Freigabe. Sofort-Sperre, gesperrte Apps und Internet-Sperren bleiben auch während einer Sonderfreigabe bestehen. Eine Sonderfreigabe hebt nur zeitliche Regeln auf: Zeitfenster, App- und Kategorie-Limits, Pausen, Lern- und Schlafenszeit. Die vollständige Reihenfolge steht in `AccessPolicyEngine`.

### Schutz gegen Umgehung

- Geschützte Systemeinstellungen werden überdeckt: Bedienungshilfen, VPN, Geräteadministratoren, Datum und Uhrzeit, Sprache, Mehrbenutzer/Gast, Entwickleroptionen, Gerätewartung und die App-Info der App selbst.
- Wird die Uhrzeit von Hand verstellt (auch in kleinen Schritten) oder die Zeitzone von Hand geändert, sind Apps gesperrt, bis die Eltern bestätigen. Eine automatische Zeitzonenänderung, etwa im Urlaub, wird nur protokolliert.
- Wird der VPN getrennt, startet er innerhalb einer Minute neu.
- Ist die Bedienungshilfe aus, übernimmt ein Notbetrieb über Nutzungsdaten und Overlay.
- Elternbereich:
  - Er schließt sich beim Verlassen der App, nach 3 Minuten ohne Eingabe (Tippen auch in Dialogen, Tastatur und TalkBack zählen als Eingabe) und im geteilten Bildschirm, sobald eine andere App den Fokus bekommt.
  - Solange er offen ist, ignoriert er Tipps durch das Fenster einer anderen App hindurch (Schutz vor untergeschobenen Tipps) und gibt einen Hinweis aus.
- Signierter Wächter-Zustand: Uhrzeit-Referenzen und Neustart-Zähler sind mit dem Android Keystore signiert. Werden sie außerhalb der App verändert, setzt der Wächter sie zurück und protokolliert das; ein kurzzeitig nicht erreichbarer Keystore löst keinen Fehlalarm aus.
- Eltern-PIN:
  - Nach Fehlversuchen steigt die Wartezeit (30 s, 2, 10, 30 min), auch über einen Neustart hinweg.
  - Nach 15 Fehlversuchen in Folge ist die PIN gesperrt. Dann hilft nur der 8-stellige Notfall-Code.
  - Triviale PINs wie 1111 oder 1234 sind nicht erlaubt, und die Freigabe-PIN muss sich von der Eltern-PIN unterscheiden.

**Grenzen:** Abgesicherten Modus, Werksreset und Beenden per ADB kann eine App ohne Geräteeigentümer-Rechte nicht verhindern. Lücken im Schutz erscheinen danach im Protokoll.

## Installation

Voraussetzung ist Android 12 oder neuer.

1. Die Debug-APK aus dem letzten erfolgreichen [CI-Lauf](https://github.com/paulhoehne2006-a11y/InternetFreiheit/actions/workflows/ci.yml) herunterladen (Artefakt `internet-freiheit-debug-apk`, GitHub-Login nötig) oder selbst bauen, siehe unten.
2. Auf dem Gerät des Kindes installieren und öffnen.
3. Der Einrichtungs-Assistent führt durch die Schritte:
   - Eltern-PIN und Notfall-Code festlegen
   - **Erforderlich:** Bedienungshilfe, Zugriff auf Nutzungsdaten, Einblenden über anderen Apps
   - **Empfohlen:** Benachrichtigungen, Akku-Optimierung aus, VPN, Geräteadministrator
4. Danach im Eltern-Bereich festlegen, welche Apps wann erlaubt sind.

Übersprungene Schritte lassen sich jederzeit im Tab „Schutz“ nachholen.

## Datenschutz

- Regeln, Protokoll und Einstellungen liegen nur auf dem Gerät: Room-Datenbank und ein verschlüsselter DataStore (Android Keystore, AES-GCM, PINs mit PBKDF2).
- Der VPN läuft lokal und dient nur zum Sperren. Er leitet keinen Verkehr über fremde Server.
- Die App spricht nur mit dem Internet, wenn die Fernsteuerung eingeschaltet ist, und dann nur mit dem gewählten `ntfy`-Server.
- In Release-Builds sind PIN- und Sperrbildschirme vor Screenshots geschützt.

## Aufbau

Ein Modul `androidApp` mit Kotlin, Jetpack Compose, Hilt, Room und DataStore.

| Paket | Inhalt |
|---|---|
| `domain` | Regel-Logik ohne Android-Abhängigkeiten (`engine`, `model`, `usecase`), vollständig unit-getestet |
| `data` | Room-Datenbank, verschlüsselter DataStore, Repositories |
| `service` | Bedienungshilfe-Wächter, Sperr-Overlay, VPN, Vordergrund-Dienst, Watchdog, Fernsteuerung |
| `ui` | Compose-Oberflächen für Kind, Eltern, Einrichtung und Sperrbildschirm |

Release nutzt die Paket-ID `de.internetfreiheit.app`, Debug `de.internetfreiheit.app.debug`, sodass beide parallel installierbar sind. Der interne `namespace` bleibt `com.example.internet_freiheit`.

## Bauen und testen

```bash
./gradlew :androidApp:assembleDebug              # Debug-APK
./gradlew :androidApp:testDebugUnitTest          # Unit-Tests
./gradlew :androidApp:lintDebug                  # Lint
./gradlew :androidApp:connectedDebugAndroidTest  # Gerätetests (Emulator oder Handy)
./gradlew :androidApp:assembleRelease            # Release-APK
```

- **Unit-Tests** prüfen Regel-Logik (inklusive Ferienmodus und Kategorie-Budgets), Zeitfenster, Pausen (auch nach einem Neustart mit eigenen Dauern), Belohnungen, Uhrzeit-Schutz, signierten Wächter-Zustand, automatische Sperre des Elternbereichs, Erkennung geschützter Einstellungen, PIN-Sperre, TOTP-Replay-Schutz, Einrichtungsablauf, Wochenbericht und den Fernsteuerungs-Codec.
- **Gerätetests** prüfen alle Datenbank-Migrationen (Schema 1 → 5), das Belohnungskonto mit echter Datenbank, Compose-UI-Guards und Eingaben in Dialogen für die Inaktivitätssperre.
- **CI** (`.github/workflows/ci.yml`) läuft bei jedem Push auf `main` und bei Pull Requests mit JDK 21: Unit-Tests, Lint, Debug- und Release-Build und Kompilierung der Gerätetests. Debug- und Release-APK werden als Artefakte hochgeladen. Direkt installierbar ist nur die Debug-APK, die Release-APK ist in der CI unsigniert.

Debug-Builds erlauben Screenshots (`res/values/bools.xml` → `secure_windows`), damit Tests und Doku einfacher sind.

### Release-Signing

Release-Builds werden mit R8 verkleinert (inklusive Log-Stripping). Ohne Signing-Konfiguration baut `assembleRelease` unsigniert.

Für eine signierte Release-APK die Zugangsdaten in eine nicht eingecheckte Datei `keystore.properties` im Projekt-Root legen:

```properties
storeFile=pfad/zum/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

oder als Umgebungsvariablen setzen: `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.
