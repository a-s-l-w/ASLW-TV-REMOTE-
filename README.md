# VS TV Remote

Native Android app project by **Veneruso Studio** for controlling Google TV / Android TV from a phone.

## Current development status

**Version:** 0.1.0 development scaffold

Implemented in this first source commit:
- Android Studio / Kotlin / Jetpack Compose project structure.
- mDNS discovery for the `_androidtvremote2._tcp.` service.
- Initial device list UI.
- GitHub Actions workflow to compile a debug APK and publish it as a workflow artifact.

Not implemented yet:
- Android TV Remote v2 TLS pairing.
- Remote command channel and D-pad/media/volume controls.
- Phone keyboard text injection.
- Persistent pairing and automatic reconnect.
- Manual-IP connection and VPN diagnostics.

The current app is therefore a development scaffold, **not yet a usable TV remote**. Do not treat the debug APK as a completed product.

## Build

GitHub Actions runs on pushes to `main` and can also be started manually from the Actions tab. A successful run publishes `VS-TV-Remote-debug` as a downloadable workflow artifact.

Local build (JDK 17, Android SDK 35, Gradle 8.9):

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Compatibility and testing

The target TV is a Saba Google TV with Android TV Remote Service reported as version `7.1.1035172387`. This version alone does not establish that pairing or all protocol features work. Pairing, control, and text input must be tested on the physical TV.

## Planned implementation order

1. Complete and test Android TV Remote v2 pairing (TLS, certificate and PIN flow).
2. Implement the persistent remote session and key commands.
3. Implement live phone-keyboard input for focused TV text fields.
4. Add manual IP connection, saved devices, reconnect, and VPN/LAN diagnostics.
5. Produce and test a release APK.

## Third-party code

No third-party application source code is included in this initial scaffold.
