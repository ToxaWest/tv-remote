# Build

You need JDK 17 or newer and the Android SDK (platform 36). Point to the SDK with `ANDROID_HOME`, or with `sdk.dir` in `local.properties`.

```sh
./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

## Signing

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

## Releasing

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and describe the version in [`CHANGELOG.md`](../CHANGELOG.md).
2. Push to `main`. GitHub Actions builds and signs the APK, checks the key and the version, and prepares a draft release.
3. Publish the draft.

GitHub Actions takes the key from the repository secrets `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD`.
