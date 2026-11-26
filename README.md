# Prism Glass

Prism Glass is a fork of [Violet Glass Launcher](https://github.com/Lordunio/Violet-Glass) by Lordunio, distributed under the Apache License 2.0. Application ID and Kotlin package: `com.prismglass.launcher`. Backups exported from Violet Glass can be imported.

Android launcher with configurable home screens, a glass theme, app categories, widgets and an optional animated desktop companion. The interface is primarily in Polish.

- Customize the app grid, dock, folders, gestures and icon packs.
- Open the app drawer with a swipe up and close it with a swipe down from the top of the list.
- Add a Home Assistant dashboard in a separate panel. Set your server address and view in launcher settings.
- Enable the companion and wallpaper effects independently. Notification badges and the companion envelope use Android notification access when the user grants it.
- Export layout and preferences as JSON. Restored Android widgets need to be bound again.

## Screenshots

<p>
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/1.png" alt="Home screen with the pixel fox" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/2.png" alt="Open Tools folder" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/3.png" alt="Liquid Glass app drawer" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/4.png" alt="Fly Hunter in-game panel" width="190">
</p>

## Build from source

Use OpenJDK 17 or newer, the Android SDK Platform 37 and the checked Gradle wrapper. The app requires Android 12 (API 31) or newer. Set `ANDROID_HOME` to your SDK installation.

```sh
./gradlew :app:testStandardDebugUnitTest :app:assembleStandardRelease
./gradlew :app:testFdroidDebugUnitTest :app:assembleFdroidRelease
```

The `standard` variant has an optional experimental Google Discover integration that needs the installed Google app and may need the separate AIDL Bridge. The `fdroid` variant omits Discover. Release tasks generate unsigned APKs. Debug builds for local testing are available with `:app:assembleStandardDebug` and `:app:assembleFdroidDebug`.

## Releases and signing

GitHub Actions (`.github/workflows/android.yml`) runs unit tests, lint and a debug build on every push and pull request. Pushing a tag such as `v0.23.0` builds signed release APKs and attaches them to a GitHub release, which can be installed and kept up to date on the phone with [Obtainium](https://github.com/ImranR98/Obtainium).

Create the release key once, outside the repository, and keep a backup of it: updates must be signed with the same key.

```sh
keytool -genkeypair -v -keystore ~/prism-release.jks -alias prism -keyalg RSA -keysize 4096 -validity 10000
```

For local release builds create a git-ignored `key.properties` in the project root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. For CI add repository secrets `PRISM_KEYSTORE_BASE64` (output of `base64 -i ~/prism-release.jks`), `PRISM_KEYSTORE_PASSWORD`, `PRISM_KEY_ALIAS` and `PRISM_KEY_PASSWORD`. Without them release builds stay unsigned.

## Privacy and setup

Home Assistant connects to the server you configure. Notification indicators process Android metadata locally. The backup contains the launcher layout, preferences and selected notification source packages. It leaves the Home Assistant address and session, notification contents and wallpaper image on the device.

To set up the launcher, install a signed build and select Prism Glass as your default Home app in Android settings.

## License

Prism Glass, like the original Violet Glass, is available under the [Apache License 2.0](LICENSE). Original work © Lordunio.
