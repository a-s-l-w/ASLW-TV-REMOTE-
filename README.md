# VS TV Remote

Native Android remote for Google TV / Android TV, by Veneruso Studio.

## Features in this build
- Discovers Android TV Remote v2 devices over mDNS (`_androidtvremote2._tcp.`).
- Manual IP pairing.
- Six-character TV PIN pairing over TLS with a client certificate stored in Android Keystore.
- Pinned TLS identity for subsequent remote sessions.
- D-pad, OK, Back, Home, Play/Pause, volume and reconnect controls.
- Phone text field that sends supported characters as Android key events to the currently focused TV text field.

## Build and testing
The project builds a debug APK through GitHub Actions. Pairing and command behavior still need to be tested on the physical Saba Google TV; protocol implementation is adapted from CouchPilot (Apache-2.0), and no physical-device compatibility claim is made until that test succeeds.

## Third-party notices
The Google TV Remote v2 adapter is adapted from [CouchPilot](https://github.com/tzvika-por/CouchPilot), licensed under Apache License 2.0. See `LICENSE-THIRD-PARTY.md`.
