# siakad-mhki-apk

Capacitor 6 Android wrapper for the SIAKAD S2 MHKI Google Apps Script web app. The production deployment URL is configured in `capacitor.config.json`; `www/index.html` is the offline/error fallback.

## Development

```sh
npm install
npx cap sync android
cd android
./gradlew assembleDebug
```

Building requires JDK 17 and Android SDK Platform 34. Install the Android platform once with `npx cap add android` if the `android/` project is absent. After changing Capacitor configuration or web assets, run `npx cap sync android`.

## Release APK

Set `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` in the build environment to sign a release APK with the release keystore. If any value is missing, Gradle warns and uses the debug signing config; that APK is for testing, not distribution. Never commit keystores or passwords. The release output is named `android/app/build/outputs/apk/release/SIAKAD-S2-MHKI-v1.0.1.apk`.
