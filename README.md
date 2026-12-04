# InternetFreiheit (`v1.2.0`)

Android-Jugendschutz-App: Eltern legen fest, welche Apps wann und wie lange genutzt werden dürfen.
Das Kind sieht jederzeit, was gerade gilt und wie es selbst mehr Zeit bekommt (Aufgaben, Belohnungen).

## Funktionen

- **App-Regeln:** sperren, Zeitfenster (werktags/Wochenende, auch über Mitternacht), Tageslimits, „immer erlaubt“.
- **Kategorie-Tagesbudgets:** gemeinsame Tageslimits für ganze Kategorien (z. B. Spiele, Videos, Social Media), auf die auch eingelöste Bonus-Minuten angerechnet werden.
- **Ferienmodus:** nutzt an Wochentagen automatisch die Wochenend-Regeln (Wochenend-Zeitfenster und -Tageslimits).
- **Schnell-Modi:** Lern-Modus, Schlafenszeit (mit Zeitplan, „Heute beenden“), Sofort-Sperre. Laufende Modi lassen sich um +15/+30 Min verlängern.
- **Aufgaben und Belohnungen:** Pflicht-Aufgaben sperren Spiele, Videos, Social Media und Browser, bis die Eltern sie bestätigen. Bonus-Aufgaben füllen ein Guthaben, das das Kind selbst einlösen kann, auch direkt auf dem Sperrbildschirm.
- **Bildschirmpausen:** Konfigurierbare Nutzungs- und Pausendauern (Standard: 45 Minuten am Stück, danach 10 Minuten Pause). Wählbar sind 15, 30, 45, 60, 90, 120 oder 180 Min. Nutzung und 5, 10, 15, 20, 30, 45 oder 60 Min. Pause. Gilt auch über einen Neustart hinweg, auch mit eigenen Dauern.
- **Internet-Sperre:** Ein lokaler VPN schneidet einzelne Apps oder alle vom Netz ab. Es wird kein Datenverkehr nach außen umgeleitet.
- **Sonderfreigabe:** Das Kind bekommt mit Freigabe-PIN oder Authenticator-Code 15/30/60 Minuten Extra-Zeit.
- **Fernsteuerung vom iPhone:** Freigeben, Sperren und Lernzeit per Kurzbefehl über `ntfy.sh` oder einen optionalen eigenen `https://`-`ntfy`-Server, signiert mit einem geheimen Schlüssel.
- **Protokoll und Wochenbericht:** Manipulationsversuche, Neustarts, Zeitänderungen, Freigaben. Der Wochenbericht zählt dieselben Apps wie die Tagesübersicht (startbare, nicht lebenswichtige Apps) und behält die Zeit von Apps, die im Lauf der Woche deinstalliert wurden; Startbildschirm, System-UI und InternetFreiheit selbst zählen nicht.

### Vorrang der Regeln

Eine Sperre schlägt jede Freigabe: Sofort-Sperre und gesperrte Apps bleiben auch während einer Sonderfreigabe gesperrt.
Eine Sonderfreigabe hebt nur zeitliche Regeln auf (Zeitfenster, App- und Kategorie-Limits, Pausen, Lern- und Schlafenszeit).
Internet-Sperren bleiben ebenfalls bestehen.
Die vollständige Reihenfolge steht in `AccessPolicyEngine`.

### Schutz gegen Umgehung

- Geschützte Systemeinstellungen (Bedienungshilfen, VPN, Geräteadministratoren, Datum/Uhrzeit, Sprache, Mehrbenutzer/Gast, Entwickleroptionen, Gerätewartung, App-Info der App) werden überdeckt.
- Wird die Uhrzeit bei ausgeschalteter automatischer Zeit von Hand verstellt, sind Apps gesperrt, bis die Eltern bestätigen. Das gilt auch beim Verstellen in kleinen Schritten.
  - Eine von Hand geänderte Zeitzone sperrt ebenfalls.
  - Eine automatische Zeitzonenänderung, etwa im Urlaub, wird nur protokolliert.
- Wird der VPN getrennt, startet er innerhalb einer Minute neu.
- Ohne Bedienungshilfe übernimmt ein Notbetrieb über Nutzungsdaten und Overlay.
- Elternbereich:
  - Er schließt sich beim Verlassen der App, nach 3 Minuten ohne Eingabe (Tippen auch in Dialogen, Tastatur und TalkBack zählen als Eingabe) und im geteilten Bildschirm, sobald eine andere App den Fokus bekommt.
  - Solange er offen ist, ignoriert er Tipps durch das Fenster einer anderen App hindurch (Schutz vor untergeschobenen Tipps) und sagt dann, warum.
- Uhrzeit-Referenzen und Neustart-Zähler des Wächters sind mit einem Keystore-Schlüssel signiert. Werden sie außerhalb der App verändert, setzt der Wächter sie zurück und protokolliert das; ein vorübergehend nicht erreichbarer Keystore löst keinen Fehlalarm aus.
- Eltern-PIN:
  - Die Wartezeit nach Fehlversuchen steigt (30 s, 2, 10, 30 min) und bleibt auch über einen Neustart bestehen.
  - Nach 15 Fehlversuchen in Folge ist die PIN gesperrt. Dann hilft nur noch der 8-stellige Notfall-Code.
  - Neue PINs dürfen nicht trivial sein (1111, 1234 …); die Freigabe-PIN muss sich von der Eltern-PIN unterscheiden.
- **Grenzen:** Abgesicherter Modus, Werksreset und Beenden per ADB kann eine App ohne Geräteeigentümer-Rechte nicht verhindern. Lücken im Schutz erscheinen danach im Protokoll.

## Aufbau

Ein Modul `androidApp` mit Kotlin, Jetpack Compose, Hilt, Room und DataStore.

- **Paket-IDs:** Release nutzt `de.internetfreiheit.app`, Debug nutzt `de.internetfreiheit.app.debug` (`applicationIdSuffix = ".debug"`), sodass Debug- und Release-Builds parallel installierbar sind. Der interne Kotlin-/Room-`namespace` bleibt stabil bei `com.example.internet_freiheit`.

| Paket | Inhalt |
|---|---|
| `domain` | Reine Regel-Logik ohne Android (`engine`, `model`, `usecase`), vollständig unit-getestet |
| `data` | Room-Datenbank, verschlüsselter DataStore (Keystore, AES-GCM, PBKDF2 für PINs), Repositories |
| `service` | Bedienungshilfe-Wächter, Sperr-Overlay, VPN, Vordergrund-Dienst, Watchdog, Fernsteuerung |
| `ui` | Compose-Oberflächen für Kind, Eltern, Einrichtung und Sperrbildschirm |

## Bauen und testen

```bash
./gradlew :androidApp:assembleDebug
```

```bash
./gradlew :androidApp:testDebugUnitTest
```

```bash
./gradlew :androidApp:lintDebug
```

```bash
./gradlew :androidApp:connectedDebugAndroidTest
```

```bash
./gradlew :androidApp:assembleRelease
```

- Die **Unit-Tests** prüfen Regel-Logik (inkl. Ferienmodus und Kategorie-Tagesbudgets), Zeitfenster, Pausen (auch nach einem Neustart mit eigenen Dauern), Belohnungen, Uhrzeit-Schutz, signierten Wächter-Zustand, automatische Sperre des Elternbereichs, Settings-Guard-Erkennung, PIN-Sperre/TOTP-Replay-Schutz, Einrichtungsablauf, Wochenbericht und Fernsteuerungs-Codec.
- Die **Gerätetests** (Emulator oder Handy) prüfen alle Datenbank-Migrationen (Schema 1 → 5), das Belohnungskonto mit echter Datenbank, Compose-UI-Guards sowie, dass Eingaben in Dialogen die Inaktivitätssperre zurücksetzen.
- **CI-Workflow & APK-Download:** `.github/workflows/ci.yml` führt bei jedem Push auf `main` und bei Pull Requests automatisch Unit-Tests, `lintDebug`, Debug- und Release-Build sowie die Kompilierung der Android-Tests mit JDK 21 aus und lädt die gebaute Debug- und Release-APK als GitHub-Actions-Artefakte (`internet-freiheit-debug-apk`, `internet-freiheit-release-apk`) hoch. Direkt aufs Handy installierbar ist nur die Debug-APK; die Release-APK ist in der CI unsigniert (siehe Release-Signing).

### Release-Signing

Release-Builds werden mit R8 verkleinert (inkl. Log-Stripping). Ohne Signing-Konfiguration baut `:androidApp:assembleRelease` sauber unsigniert (z. B. in CI oder lokal zum Prüfen).

Für eine signierte Release-APK können die Zugangsdaten entweder in einer nicht eingecheckten Datei `keystore.properties` im Projekt-Root hinterlegt werden:

```properties
storeFile=pfad/zum/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

oder alternativ über Umgebungsvariablen bereitgestellt werden:

- `RELEASE_STORE_FILE`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

Debug-Builds erlauben Screenshots für Tests (`res/values/bools.xml` → `secure_windows`).
In Release-Builds sind PIN- und Sperrbildschirme vor Screenshots geschützt.
