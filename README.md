# Prism Glass

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="Prism Glass" width="72">

Prism Glass is a fork of [Violet Glass Launcher](https://github.com/Lordunio/Violet-Glass) by Lordunio, distributed under the Apache License 2.0. Application ID and Kotlin package: `com.prismglass.launcher`. Backups exported from Violet Glass can be imported.

Android launcher with configurable home screens, a glass theme, app categories, widgets and an optional animated desktop companion. Choose Polish or English in Launcher settings → App language.

- Customize the app grid, dock, folders, gestures and icon packs.
- Touch and hold apps on the expandable shelf to reorder them across both rows or move them to the home screen. Drag from the home screen or drawer to add them to the shelf. Tap empty space on the home screen to collapse the shelf. Both rows are transparent by default.
- Open the app drawer with a swipe up and close it with a swipe down from the top of the list.
- Open **All apps → ⋮ → Layout and sort** to adjust visible rows and columns, change the app order, or enable automatic grouping into 22 on-device folders. By default, apps are sorted A–Z. Folders open as cards sized to their contents. Touch and hold a folder to change its appearance. To add apps, use **Add apps** inside the folder or drag an icon onto it.
- Add a Home Assistant dashboard in a separate panel. Set your server address and view in launcher settings.
- Use the phone as an optional Home Assistant Assist satellite. A local wake phrase starts the conversation, and a tap on the companion's status bubble stops it.
- Enable the companion and wallpaper effects independently. Notification badges and the companion envelope use Android notification access when the user grants it.
- Choose a color palette under **Theme and colors**, including the NexoTV palettes and dark Matrix, Graphite and Night Ink themes. Under **Wallpaper and effects**, choose snow, rain, fireflies or sparks. These effects appear throughout Prism. Enable **Effects over other apps** to see the selected effect in other apps and stop it from its notification.
- Export layout and preferences as JSON. Restored Android widgets need to be bound again.

## Instalacja i pierwsze uruchomienie

1. Pobierz podpisany plik APK z [wydań Prism Glass na GitHubie](https://github.com/Seba882/Violet-Glass/releases) lub zbuduj lokalny APK. Prism Glass wymaga Androida 12 lub nowszego.
2. Otwórz APK. Jeśli Android zapyta o zgodę na instalację z tego źródła, zezwól aplikacji, z której otwierasz plik.
3. W ustawieniach Androida wybierz **Aplikacje → Aplikacje domyślne → Aplikacja ekranu głównego → Prism Glass**. Nazwa pozycji może się różnić zależnie od telefonu.
4. Uszczypnij pulpit dwoma palcami, żeby otworzyć jego opcje. Gest działa też na ikonach, folderach, docku i widżetach. Przesuń w górę, żeby wyświetlić wszystkie aplikacje.

APK z GitHuba aktualizuje wcześniejsze wydania z GitHuba. Jeśli instalator zgłosi inny podpis, anuluj instalację. Przed zmianą kanału z kompilacji `local` wyeksportuj układ i ustawienia z launchera. Po przywróceniu kopii Android może poprosić o ponowne dodanie widżetów, a połączenie z Home Assistant wymaga ponownego ustawienia.

### Home Assistant i asystent głosowy

- W **Ustawienia launchera → Home Assistant** wpisz adres swojego serwera i ścieżkę widoku, a następnie włącz panel. W ustawieniach możesz podać lokalny adres i zdalny adres HTTPS.
- Aby uruchamiać automatyzacje po otwarciu aplikacji, dodaj token Home Assistant w ustawieniach **Asystent**, a następnie wybierz aplikacje w **Home Assistant → Automatyzacje przy otwarciu aplikacji**. W Home Assistant użyj wyzwalacza zdarzenia `prism_glass_app_launched`. Pole `package_name` pozwala rozróżnić aplikacje, np. `org.jellyfin.mobile`.
- Żeby użyć głosu, otwórz **Aktywacja głosowa**, przyznaj dostęp do mikrofonu i włącz funkcję. W Home Assistant dodaj **Wyoming Protocol**, podając lokalny adres IP telefonu oraz port **10700**. Telefon i Home Assistant muszą móc się ze sobą połączyć po sieci lokalnej. Profil Assist i głos odpowiedzi wybiera się w Home Assistant.
- Do wyboru są **Hey Jarvis**, **Okay Nabu** oraz własna polska fraza. Aby zapisać np. **Hej Stefan**, wyłącz aktywację na czas konfiguracji, wpisz frazę i wybierz **Użyj własnego hasła**. Pierwsze użycie pobiera ok. 50 MB. Dźwięk hasła jest analizowany na telefonie, a polecenie wysyłane do Home Assistant po wybudzeniu. Dotknięcie dymka zatrzymuje bieżącą rozmowę.

## Screenshots

<p>
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/1.png" alt="Home screen with the pixel fox" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/2.png" alt="Open Tools folder" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/3.png" alt="Liquid Glass app drawer" width="190">
  <img src="fastlane/metadata/android/pl-PL/images/phoneScreenshots/4.png" alt="Fly Hunter in-game panel" width="190">
</p>

## Build from source

Use OpenJDK 17 or newer, Android SDK Platform 37, NDK 28.2.13676358, CMake 3.22.1 and the checked Gradle wrapper. The app requires Android 12 (API 31) or newer. Set `ANDROID_HOME` to your SDK installation.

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

Home Assistant is disabled by default and connects to the server you configure. The optional app launch event sends the package name for apps you explicitly select. Wake-word detection runs locally. The selected Home Assistant Assist pipeline determines how commands and responses are processed. Notification indicators process Android metadata locally. The backup contains the launcher layout, preferences and selected notification source packages. The Home Assistant address, login and launch-event selections, notification contents and wallpaper image stay on the device.

To set up the launcher, install a signed build and select Prism Glass as your default Home app in Android settings.

## License

Prism Glass, like the original Violet Glass, is available under the [Apache License 2.0](LICENSE). Original work © Lordunio.
