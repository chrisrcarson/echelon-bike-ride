# Bike Ride

A replacement app for the tablet on an Echelon EX-4s exercise bike. It talks to the bike directly over
Bluetooth, so it needs no Echelon app, account or sign-in.

- Live cadence, resistance, time and pedal turns from the bike
- Estimated power, speed, distance and calories
- YouTube cycle classes with the stats in a strip below the video, including in full screen
- Opens by itself when the tablet starts

Resistance is still changed with the bike's own knob. The app never sends resistance commands.

> Unofficial. Not affiliated with or endorsed by Echelon. Built for and tested on one EX-4s (Android 9 tablet).
> Other models may behave differently. Use at your own risk.

## Build and install

You need Java 17, `adb`, and an Android SDK with `platforms;android-28` and `build-tools;34.0.0`.
There are no other dependencies. The build script is written for macOS; on Linux, set `JAVA_HOME`.

```bash
ANDROID_SDK=/path/to/android-sdk ride-app/build.sh
adb install -r ride-app/build/bike-ride.apk
```

The first build creates `ride-app/signing.keystore`. Keep it private and keep a copy: Android only installs an
update over the old app if it is signed with the same key.

Open the app once and allow location access, which Android 9 requires for Bluetooth scanning. Only one app can
be connected to the bike, so close the Echelon app first.

To see the screens without a bike (nothing is sent over Bluetooth):

```bash
adb shell am start -n ca.gomagen.ride/.MainActivity --ez demo true
```

## What's here

| Path | What it is |
|---|---|
| `ride-app/` | The Android app, in plain Java. `test/` replays frames captured from a real bike |
| `echelon_ble.py` | Connects to the bike from a computer and prints its frames (needs `pip install bleak`) |
| `echelon_live.py` | Prints frames from the Echelon app's own log over `adb`; sends nothing |
| `tools/dex_disasm.py` | Small `.dex` disassembler, used to study the message format |
| `PROTOCOL.md` | The Bluetooth messages |

On macOS, run `echelon_ble.py` from Terminal so the system can ask for Bluetooth permission.

## Limits

- Rides are not saved. Starting a new one clears the last.
- Power comes from a lookup table, so power and calories are estimates. Speed and distance are a fixed amount
  per pedal turn.
- If a bike asks for Echelon verification (`E0`), the app stops and says so. It does not answer.
- The tablet's web engine is from 2018. The class screen is limited to YouTube and Google pages; signing in to
  an account there is not recommended.

## Credits and licence

The power table and cadence-to-speed factor come from
[QZ (qdomyos-zwift)](https://github.com/cagnulein/qdomyos-zwift) by Roberto Viola and contributors, which was
also the reference for the Bluetooth protocol. QZ is GPL-3.0, so this project is too. See [LICENSE](LICENSE).
