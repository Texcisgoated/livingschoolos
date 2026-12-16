# Living School OS

Native Java Android application for the Samsung Galaxy Tab 3 Lite (API 19, 1024×600 landscape). AI inference runs on the existing Ubuntu server. The app has seven screens: Overview, Face, Conversation, Vision, Hardware, Diagnostics and Settings.

## Build

The project uses Android Gradle Plugin 8.13.2, Gradle 8.13, JDK 17 and Android SDK 35, with `minSdkVersion 19`. Open this directory in Android Studio, or run `./gradlew :app:assembleRelease` on Windows PowerShell. The local build uses `tools/jdk17/jdk-17.0.21.1+2` and the installed Android SDK; `tools/` and `local.properties` are not committed.

The build reads `private/app.token` and `private/hardware.token`, each containing one 256-bit random hex credential. `private/signing.properties` supplies `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. These files and the signing key are excluded from source control. Never share an APK or a copy of these files: the APK contains the private application credential. Revoke a lost APK by replacing the server app token and rebuilding.

The signed APK is `app/build/outputs/apk/release/app-release.apk`. Its current SHA-256 is recorded in `DEPLOYMENT.md`. To install over wireless ADB, first enable wireless debugging on the tablet if supported, then use `adb connect <tablet-ip>:<adb-port>` and `adb install -r app/build/outputs/apk/release/app-release.apk`. Android 4.4 commonly needs a one-time USB authorization before ADB over TCP can be enabled. Since USB is unavailable, see `DEPLOYMENT.md` for the private Wi-Fi transfer procedure and its prerequisite.

## Network and security

The app connects to `wss://aichat.laskify.com/session`, then automatically tries `wss://192.0.2.174:8443/session` in AUTO mode. Both require a bearer credential during the handshake. The server returns a 30-minute session token. The app bundles the ISRG X1/X2 roots for old Android and pins the local server certificate. TLS verification remains enabled. See `PROTOCOL.md` and `SERVER.md`.

Microphone recording starts only while push-to-talk is held. Camera analysis is disabled by default on the server. Simulation mode affects local hardware and camera displays while preserving access to the real AI backend.

## Known limits

Physical Galaxy Tab 3 Lite, ESP32 SPP, ESP32-CAM and HuskyLens hardware were unavailable for direct testing. The emulator's microphone test used its virtual input. On Android 4.4, browser trust for Cloudflare's current ECDSA edge certificate differs from the app's bundled trusted roots; the app successfully negotiated verified TLS 1.2 on the API 19 emulator. Hardware firmware must implement the documented protocols before controls can operate.
