# InternetFreiheit

Jugendschutz-App, Android 12+ (minSdk 31). Kotlin 2.4, Compose, Hilt, Room, WorkManager. Modul `:androidApp`.

## Befehle
- Build: `./gradlew :androidApp:assembleDebug -q`
- Unit-Tests: `./gradlew :androidApp:testDebugUnitTest`
- Lint: `./gradlew :androidApp:lintDebug`
- Geräte-Tests (nur mit Gerät): `./gradlew :androidApp:connectedDebugAndroidTest`

## Anker
- Kern-Logik: `androidApp/src/main/kotlin/com/example/internet_freiheit/domain/engine/AccessPolicyEngine.kt`
- Packages: domain, data, service, ui, receiver, di.

## Fallen
- Accessibility-, VPN-, DeviceAdmin-, UsageStats- und Overlay-Funktionen sind nur auf echtem Gerät prüfbar; im Prüfbericht als ungeprüft führen.
- Room: Schema ändern = Version erhöhen + Migration + `DatabaseMigrationTest` + Schema-Export.
- ntfy-Fernsteuerung: Befehle bleiben HMAC-signiert; Signaturprüfung nie lockern.
