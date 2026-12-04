# InternetFreiheit

Android-Jugendschutz-App: Eltern legen fest, welche Apps wann und wie lange genutzt werden dürfen.
Das Kind sieht jederzeit, was gerade gilt und wie es selbst mehr Zeit bekommt (Aufgaben, Belohnungen).

## Funktionen

- **App-Regeln:** sperren, Zeitfenster (werktags/Wochenende, auch über Mitternacht), Tageslimits, „immer erlaubt“.
- **Schnell-Modi:** Lern-Modus, Schlafenszeit (mit Zeitplan, „Heute beenden“), Sofort-Sperre. Laufende Modi lassen sich um +15/+30 Min verlängern.
- **Aufgaben und Belohnungen:** Pflicht-Aufgaben sperren Spiele, Videos, Social Media und Browser, bis die Eltern sie bestätigen. Bonus-Aufgaben füllen ein Guthaben, das das Kind selbst einlösen kann, auch direkt auf dem Sperrbildschirm.
- **Bildschirmpausen:** Nach 45 Minuten am Stück gibt es 10 Minuten Pause. Gilt auch über einen Neustart hinweg.
- **Internet-Sperre:** Ein lokaler VPN schneidet einzelne Apps oder alle vom Netz ab. Es wird kein Datenverkehr nach außen umgeleitet.
- **Sonderfreigabe:** Das Kind bekommt mit Freigabe-PIN oder Authenticator-Code 15/30/60 Minuten Extra-Zeit.
- **Fernsteuerung vom iPhone:** Freigeben, Sperren und Lernzeit per Kurzbefehl über ntfy.sh, signiert mit einem geheimen Schlüssel.
- **Protokoll und Wochenbericht:** Manipulationsversuche, Neustarts, Zeitänderungen, Freigaben.

### Vorrang der Regeln

Eine Sperre schlägt jede Freigabe: Sofort-Sperre und gesperrte Apps bleiben auch während einer Sonderfreigabe gesperrt.
Eine Sonderfreigabe hebt nur zeitliche Regeln auf (Zeitfenster, Limits, Pausen, Lern- und Schlafenszeit).
Internet-Sperren bleiben ebenfalls bestehen.
Die vollständige Reihenfolge steht in `AccessPolicyEngine`.

### Schutz gegen Umgehung

- Geschützte Systemeinstellungen (Bedienungshilfen, VPN, Geräteadministratoren, Datum/Uhrzeit, Entwickleroptionen, App-Info der App) werden überdeckt.
- Wird die Uhrzeit bei ausgeschalteter automatischer Zeit von Hand verstellt, sind Apps gesperrt, bis die Eltern bestätigen. Das gilt auch beim Verstellen in kleinen Schritten.
  - Eine von Hand geänderte Zeitzone sperrt ebenfalls.
  - Eine automatische Zeitzonenänderung, etwa im Urlaub, wird nur protokolliert.
- Wird der VPN getrennt, startet er innerhalb einer Minute neu.
- Ohne Bedienungshilfe übernimmt ein Notbetrieb über Nutzungsdaten und Overlay.
- Eltern-PIN:
  - Die Wartezeit nach Fehlversuchen steigt (30 s, 2, 10, 30 min).
  - Nach 15 Fehlversuchen in Folge ist die PIN gesperrt. Dann hilft nur noch der 8-stellige Notfall-Code.
  - Neue PINs dürfen nicht trivial sein (1111, 1234 …).
- **Grenzen:** Abgesicherter Modus, Werksreset und Beenden per ADB kann eine App ohne Geräteeigentümer-Rechte nicht verhindern. Lücken im Schutz erscheinen danach im Protokoll.

## Aufbau

Ein Modul `androidApp` mit Kotlin, Jetpack Compose, Hilt, Room und DataStore.

| Paket | Inhalt |
|---|---|
| `domain` | Reine Regel-Logik ohne Android (`engine`, `model`, `usecase`), vollständig unit-getestet |
| `data` | Room-Datenbank, verschlüsselter DataStore (Keystore, AES-GCM, PBKDF2 für PINs), Repositories |
| `service` | Bedienungshilfe-Wächter, Sperr-Overlay, VPN, Vordergrund-Dienst, Watchdog, Fernsteuerung |
| `ui` | Compose-Oberflächen für Kind, Eltern, Einrichtung und Sperrbildschirm |

## Bauen und testen

```powershell
./gradlew :androidApp:assembleDebug
```

```powershell
./gradlew :androidApp:testDebugUnitTest
```

```powershell
./gradlew :androidApp:connectedDebugAndroidTest
```

```powershell
./gradlew :androidApp:assembleRelease
```

- Die **Unit-Tests** prüfen Regel-Logik, Zeitfenster, Pausen, Belohnungen, Uhrzeit-Schutz, PIN-Sperre, Einrichtungsablauf und Fernsteuerungs-Codec.
- Die **Gerätetests** (Emulator oder Handy) prüfen alle Datenbank-Migrationen (Schema 1 → 5) und das Belohnungskonto mit echter Datenbank.
- **Release-Builds** werden mit R8 verkleinert. Für eine installierbare Release-APK muss noch eine Signatur eingerichtet werden.

Debug-Builds erlauben Screenshots für Tests (`res/values/bools.xml` → `secure_windows`).
In Release-Builds sind PIN- und Sperrbildschirme vor Screenshots geschützt.
