# TV Remote

**A phone remote for Android TV, opened from Quick Settings.**

A light replacement for the remote in the Google TV app. It uses the same network protocol (Android TV Remote v2), so the TV needs nothing extra. Made for a Mi TV 4S (Android TV 9), and it should work with any Android TV that has Android TV Remote Service.

## Features

- Full-screen D-pad. Hold an arrow to repeat it, and hold OK to send a long press.
- Back, Home, power, volume, mute, rewind, play/pause, and forward.
- The phone's volume buttons change the TV volume while the remote is open.
- Keyboard: it opens by itself when the TV asks for text, and characters appear on the TV as you type. One back gesture closes both the keyboard and the field.
- Quick Settings tile: shows the TV name and lights up when the TV is on and reachable.
- No background work. The app connects only while the remote screen is open, and checks the TV once each time you open Quick Settings.
- English interface, plus a Ukrainian translation.

## Requirements

- Android 16 (API 36) or newer.
- Phone and TV on the same local network.

## Pairing

1. Tap the tile, or open **TV Remote**.
2. Choose the TV from the list, or enter its IP address by hand.
3. Type the 6-character code the TV shows.

To pair with another TV, tap the TV name at the top of the remote.

## Build

You need JDK 17 or newer and the Android SDK (platform 36). Point to the SDK with `ANDROID_HOME`, or with `sdk.dir` in `local.properties`.

```sh
./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

### Signing

Android installs an update only if it is signed with the same key as the installed app. Every release so far uses this certificate:

```
SHA-256: 63:EC:E9:51:DB:D1:CD:F0:CB:EF:13:54:C3:C9:11:BA:A7:F9:0A:AF:CA:D2:5A:D6:F5:84:BB:E7:45:D2:F0:C2
```

How the release build picks its key:
- If `SIGNING_KEYSTORE` is set, it signs with that keystore. It reads the other values from `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD`.
- If `SIGNING_KEYSTORE` is not set, it falls back to the local debug key (`~/.android/debug.keystore`).

To check which key an APK is signed with:

```sh
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

To publish an update, raise `versionCode` and `versionName` in `app/build.gradle.kts`.
