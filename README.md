<p align="center"><img src="docs/icon.svg" width="112" alt=""></p>
<h1 align="center">TV Remote</h1>
<p align="center"><b>A phone remote for Android TV and Google TV, opened from Quick Settings.</b></p>
<p align="center">
  <a href="https://github.com/ToxaWest/tv-remote/releases/latest"><img src="https://img.shields.io/github/v/release/ToxaWest/tv-remote?label=release" alt="Latest release"></a>
  <a href="https://github.com/ToxaWest/tv-remote/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/ToxaWest/tv-remote/build.yml?branch=main" alt="Build"></a>
  <img src="https://img.shields.io/badge/Android-16%2B-3ddc84?logo=android&logoColor=white" alt="Android 16 or newer">
</p>
<p align="center"><a href="https://github.com/ToxaWest/tv-remote/releases/latest/download/tv-remote.apk"><b>⬇ Download the APK</b></a></p>

<p align="center">
  <img src="docs/remote.png" width="320" alt="The remote: D-pad, keyboard, back, home, volume and media keys">
</p>

A light replacement for the remote in the Google TV app. It uses the same network protocol (Android TV Remote v2), so the TV needs nothing extra. No ads, no account, no background work.

## Features

- Full-screen D-pad. Hold an arrow to repeat it, and hold OK to send a long press.
- Back, Home, power, volume, mute, rewind, play/pause, and forward.
- The phone’s volume buttons change the TV volume while the remote is open.
- Keyboard: it opens by itself when the TV asks for text, and characters appear on the TV as you type. One back gesture closes both the keyboard and the field.
- Quick Settings tile: shows the TV name and lights up when the TV is on and reachable.
- Light and dark theme, English and Ukrainian.

## Install

You need Android 16 or newer, with the phone and the TV on the same local network.

1. Install [`tv-remote.apk`](https://github.com/ToxaWest/tv-remote/releases/latest/download/tv-remote.apk).
2. Open Quick Settings, tap **Edit**, and drag the **TV** tile into place.
3. Tap the tile, choose the TV from the list, or enter its IP address by hand.
4. Type the 6-character code the TV shows.

<p align="center"><img src="docs/tile.png" width="220" alt="The TV tile in Quick Settings, lit because the TV is on"></p>

The app has no launcher icon: it opens from the tile. To pair with another TV, tap the TV name at the top of the remote.

To get updates automatically, add this repository to [Obtainium](https://github.com/ImranR98/Obtainium).

## Which TVs work

It is made for a Mi TV 4S (Android TV 9), and should work with any TV or box that has Android TV Remote Service. If yours does or doesn’t, please [open an issue](https://github.com/ToxaWest/tv-remote/issues).

## How it works

```mermaid
sequenceDiagram
    participant P as Phone
    participant T as TV
    P->>T: Looks for _androidtvremote2._tcp on the network
    Note over P,T: Once: pairing, port 6467
    P->>T: Asks to pair
    T-->>P: Shows a code on the screen
    P->>T: Proves it knows the code
    Note over P,T: While the remote is open, port 6466
    P->>T: Keys and text
    T-->>P: Power, volume, focused text field
```

Both connections use TLS. The phone’s key stays in Android Keystore. The phone remembers the TV’s certificate after pairing and refuses to talk to any other. It connects only while the remote is open, and checks the TV once each time you open Quick Settings.

## Build

You need JDK 17 or newer and the Android SDK (platform 36). Point to the SDK with `ANDROID_HOME`, or with `sdk.dir` in `local.properties`.

```sh
./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

<details>
<summary>Signing and releases</summary>

### Signing

Android installs an update only if it is signed with the same key as the installed app. Every version so far uses this certificate:

```
SHA-256: 63:EC:E9:51:DB:D1:CD:F0:CB:EF:13:54:C3:C9:11:BA:A7:F9:0A:AF:CA:D2:5A:D6:F5:84:BB:E7:45:D2:F0:C2
```

- If `SIGNING_KEYSTORE` is set, the release build signs with that keystore. It reads the other values from `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD`.
- If it is not set, the build falls back to the local debug key (`~/.android/debug.keystore`).

To check which key an APK is signed with:

```sh
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

### Releasing

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and describe the version in `CHANGELOG.md`.
2. Push to `main`. GitHub Actions builds and signs the APK, checks the key and the version, and prepares a draft release.
3. Publish the draft.

GitHub Actions takes the key from the repository secrets `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD`.

</details>
