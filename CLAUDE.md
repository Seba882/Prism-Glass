# Prism Glass – wskazówki dla Claude

Odpowiadaj po polsku. UI aplikacji jest po polsku (`res/values/strings.xml`).

## Projekt
Fork launchera **Violet Glass** (Lordunio, Apache 2.0, Kotlin + Compose) rozwijany jako **Prism Glass**.
- Oryginał: https://github.com/Lordunio/Violet-Glass, fork: https://github.com/Seba882/Violet-Glass.
- `applicationId`, namespace i pakiety Kotlin: `com.prismglass.launcher` (pełna zmiana nazwy; zmiany z upstreamu trzeba przenosić ręcznie / cherry-pick z poprawką ścieżek).
- Kopie zapasowe: zapis w formacie `prism-glass-backup`, odczyt też `violet-glass-backup` (import z Violet Glass).
- „Violet” zostaje tylko jako nazwa koloru (`LabelColor.VIOLET`, `AccentPalette.VIOLET`) i w informacji o pochodzeniu.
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
2. Wybór koloru akcentu (`accentColor` w `LauncherPreferences`, `PrismTheme(mode, accent)`, `AccentPicker`) – zrobione.
3. **Foldery z AI (Gemini)** – zrobione: `ai/` (`AppClassifier`, `OfflineClassifier`, `AiProtocol`, `GeminiClassifier`, `FolderAssistant`, `SecretStore`), `LayoutEngine.addAppToFolder`, `ui/AiFolderControls.kt`, `ui/FolderSuggestionCard.kt`. Pewność ≥ 0,8 → od razu do folderu, niżej → karta propozycji na pulpicie (nie systemowe powiadomienie). Offline: folder nazwany jak producent (0,95), wspólny producent/kategoria Androida → tylko propozycja. Rozmieszczonych aplikacji nigdy nie przenosimy.
4. **Pasek aplikacji** na samym dole ekranu (pod dockiem), wysuwany uchwytem: aplikacje wybrane przez użytkownika (małe ikony bez podpisów, bez tła po zwinięciu / ciemne tło po rozwinięciu, kolejność dodania, 1. rząd zawsze widoczny, 2. rząd wysuwany jak w Microsoft Launcherze, 3–8 w rzędzie, max 16, przeciąganie z szuflady/pulpitu), bez historii uruchomień – `settings/ShelfSettings.kt`, `ui/AppShelf.kt`, menu „Dodaj do paska/Usuń z paska”, ustawienia w sekcji Dock. Gdy pasek jest włączony, szuflada otwiera się gestem w górę na pulpicie.
5. **Asystent** – zrobione: `assistant/Assistant.kt` (Gemini chat / HA `/api/conversation/process`), `ui/AssistantScreen.kt` (mowa pl-PL, TTS), gest podwójnego stuknięcia (`GestureAction.ASSISTANT`). Token HA w `SecretStore.HA_TOKEN`.

## Dodatki
- Szuflada: indeks A–Z (`apps/DrawerIndex.kt`), opcjonalny rząd ostatnich (osobny DataStore `recent_apps`), zakładki Osobiste/Praca (profile Androida w `AppsRepository.load`).
- AI: wykluczanie folderów (`AiFolderSettings.excludedFolders`), „Testuj połączenie” (GET models/{model}), przegląd propozycji.
- Tryb pracy (`settings/WorkMode.kt`): foldery widoczne tylko w godzinach pracy (szuflada i pulpit).
- Wyszukiwanie (`search/UniversalSearch.kt`): kalkulator, skróty ustawień, kontakty (READ_CONTACTS, opcjonalnie), encje HA.
- CI: `.github/workflows/android.yml`; podpisywanie z `key.properties` lub zmiennych `PRISM_*` (README „Releases and signing”).
- Do zrobienia: import kopii Microsoft Launchera (potrzebny plik od użytkownika).

## Foldery w szufladzie (jak Microsoft Launcher)
Kontener `DRAWER` ("drawer") w `LayoutModel`: foldery na górze szuflady (alfabetycznie), pod nimi aplikacje spoza tych folderów (wyszukiwanie/kategorie pokazują wszystko). „Nowy folder” w szufladzie przyjmuje kilka nazw po przecinku, menu aplikacji ma „Dodaj do folderu…”. AI (`FolderPlanner.folders`) widzi foldery z pulpitu i z szuflady. Docelowe kategorie użytkownika: Dokumenty, Dom, Firma, Google, Gry, IT, Jedzenie, Kamper, Komunikacja, Komunikatory, MFA, Microsoft, Narzędzia, Nauka, Odtwarzacze, Płatności, Portale, Różne, Sklepy, Sklepy Internetowe, SpyroSoft, Usługi.

## Zasady AI
- Dostawca wymienny: adres API + klucz w ustawieniach launchera (Gemini pierwszy).
- **Klucz API nigdy w kodzie ani w repo** – tylko DataStore/EncryptedSharedPreferences.
- Do AI wysyłamy tylko nazwy aplikacji, pakiety i nazwy folderów.

## Mapa kodu (`app/src/main/java/com/prismglass/launcher/`)
- Foldery: `workspace/LayoutModel.kt` (`folderContainer(id)` = `"folder:$id"`, `LayoutState.children`), `workspace/LayoutEngine.kt`, `workspace/LayoutRepository.kt`.
- `settings/DrawerCategories.kt` to filtry szuflady, NIE foldery – nie ruszać przy kroku 3.
- Dock: `ui/LauncherScreen.kt` (`WorkspaceDock`), ustawienia: `ui/PersonalizationDialog.kt`.
- Preferencje: `settings/PreferencesRepository.kt` (decode/encode DataStore).
- HA: `ha/HaSettings.kt`, `ui/HomeAssistantScreen.kt`.

Kod generowany przez AI to szkic do przeglądu. Bez danych firmowych i kluczy w repo.
