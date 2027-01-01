# VS Remote

Telecomando universale per Android, di Veneruso Studio.

| Dispositivo | Collegamento | Provato su un apparecchio vero |
|---|---|---|
| Google TV / Android TV | Wi-Fi, pairing con codice | No |
| Roku | Wi-Fi | No |
| TV Samsung e LG | Infrarossi (serve un telefono con emettitore) | No |

## Struttura
- `core/`: logica Kotlin senza dipendenze Android (protocolli, codici infrarossi, test).
- `app/`: interfaccia, ricerca in rete, certificati, hardware infrarossi.

Per aggiungere un dispositivo: implementa `RemoteDriver`, aggiungi un `DeviceType`
e collegalo in `RemoteViewModel`.

## Compilazione
GitHub Actions esegue i test e produce l'APK. In locale: `gradle :core:test assembleDebug`
(Gradle 8.10, JDK 17, Android SDK 35).

## Crediti
Il protocollo Google TV è adattato da [CouchPilot](https://github.com/tzvika-por/CouchPilot),
licenza Apache 2.0: vedi `LICENSE-THIRD-PARTY.md`.
