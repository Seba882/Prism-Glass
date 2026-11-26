# Prism Launcher – wskazówki dla Claude

Odpowiadaj po polsku. UI aplikacji jest po polsku (`res/values/strings.xml`).

## Projekt
Fork launchera **Violet Glass** (Lordunio, Apache 2.0, Kotlin + Compose) rozwijany jako **Prism Launcher**.
- Oryginał: https://github.com/Lordunio/Violet-Glass, fork: https://github.com/Seba882/Violet-Glass.
- `applicationId` = `it.cichocki.prism`. Namespace i pakiety Kotlin (`pl.violetglass.launcher`) zostają bez zmian, żeby łatwiej łączyć zmiany z upstreamu.
- `LICENSE` i informacja o pochodzeniu (README, sekcja „Informacje o aplikacji”) muszą zostać.

## Budowanie
JDK z Android Studio, SDK w `~/Library/Android/sdk`:
```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :app:testFdroidDebugUnitTest :app:assembleFdroidDebug
```
Wariant do testów: `fdroidDebug` (emulator arm64, API 31+).

## Plan
1. Zmiana nazwy – zrobione.
2. Wybór koloru akcentu (`accentColor` w `LauncherPreferences`, `VioletTheme(mode, accent)`, `AccentPicker`) – zrobione.
3. **Foldery z AI (Gemini)**: AI tylko dopisuje NOWE aplikacje do istniejących folderów użytkownika; rozlokowanych aplikacji nigdy nie przenosi. Wysoka pewność → od razu do folderu, niska → powiadomienie z propozycją. Offline: `ApplicationInfo.category` + podobieństwo do aplikacji w folderze. Podpiąć się pod istniejące `autoAddNewApps` (`LauncherViewModel`, `PreferencesRepository.knownApps`, `AppsRepository` `LauncherApps.Callback`). Interfejs `AppClassifier`, przycisk „Przypisz nieprzypisane”.
4. **Pasek najczęstszych aplikacji** wysuwany z dołu nad dockiem (jak Microsoft Launcher) – zrobione: `apps/FrequentApps.kt` (ranking z wygasaniem, osobny DataStore `app_usage` poza kopią), `ui/FrequentAppsBar.kt`, ustawienia w sekcji Dock. Do rozważenia: `UsageStatsManager`.
5. **Czat/głos z AI** (pl-PL): Gemini bezpośrednio albo `/api/conversation/process` Home Assistanta.

## Zasady AI
- Dostawca wymienny: adres API + klucz w ustawieniach launchera (Gemini pierwszy).
- **Klucz API nigdy w kodzie ani w repo** – tylko DataStore/EncryptedSharedPreferences.
- Do AI wysyłamy tylko nazwy aplikacji, pakiety i nazwy folderów.

## Mapa kodu (`app/src/main/java/pl/violetglass/launcher/`)
- Foldery: `workspace/LayoutModel.kt` (`folderContainer(id)` = `"folder:$id"`, `LayoutState.children`), `workspace/LayoutEngine.kt`, `workspace/LayoutRepository.kt`.
- `settings/DrawerCategories.kt` to filtry szuflady, NIE foldery – nie ruszać przy kroku 3.
- Dock: `ui/LauncherScreen.kt` (`WorkspaceDock`), ustawienia: `ui/PersonalizationDialog.kt`.
- Preferencje: `settings/PreferencesRepository.kt` (decode/encode DataStore).
- HA: `ha/HaSettings.kt`, `ui/HomeAssistantScreen.kt`.

Kod generowany przez AI to szkic do przeglądu. Bez danych firmowych i kluczy w repo.
