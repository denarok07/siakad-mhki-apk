# Project instructions

* This repository is a Capacitor 6 Android shell for a remote Google Apps Script web app. The app UI and business logic live in Apps Script; `www/index.html` is only the offline/error screen.
* Keep the deployment URL in `capacitor.config.json` and the offline screen's retry button in sync. Keep `server.errorPath` pointing to the local fallback page.
* Keep `server.allowNavigation` limited to the Google and institutional hosts the app needs. External meeting links and downloads should open through Android intents, not by widening the in-app navigation allowlist.
* Preserve Capacitor's `BridgeWebViewClient` behavior when changing `MainActivity`. Maintain DOM storage, third-party cookies, WebView back navigation, and the PDF size/type checks.
* Save PDFs in Downloads with MediaStore on Android 10+ and use the app's FileProvider for older Android versions. Grant read access when opening the PDF.
* Keep release signing environment-based (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); never hardcode or commit signing secrets or keystores. The debug-signing fallback is for testing only.
* Preserve the APK name pattern `SIAKAD-S2-MHKI-v<versionName>.apk` when changing Android build variants.
* After changing dependencies, run `npm install`. After changing Capacitor config, web assets, or native plugins, run `npx cap sync android`.
* Build the Android app with `cd android && ./gradlew assembleDebug` using JDK 17 and an Android SDK with API 34 installed. There is no configured JavaScript test suite.
