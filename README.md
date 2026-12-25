# SwiftShelf for Android TV

<p align="center">
  <img src="screenshots/banner.jpg" alt="SwiftShelf Icon" width="500"/>
</p>

A native Android TV client for [Audiobookshelf](https://www.audiobookshelf.org/), offering a sleek, remote-friendly interface for browsing and playing your audiobooks, podcasts, and ebooks.

> **Fork & AI-Assisted Development Notice**
>
> This repository (`axm9/swiftshelf-androidtv`) is a fork of [michaeldvinci/swiftshelf-androidtv](https://github.com/michaeldvinci/swiftshelf-androidtv). **All bug fixes, architectural upgrades, and new features added in this fork (listed below) were designed, implemented, and tested with AI assistance.**

![Screenshot: Home](screenshots/home.png)

---

## What's New in This Fork (AI-Assisted Upgrades)

### Bug Fixes & Stability Audit
- **Audiobookshelf API compatibility**: Fixed progress sync endpoint (`PATCH /api/me/progress/{id}`), user profile resolution (`/api/me`), Continue Listening (`/api/me/items-in-progress`), and `expanded=1` item detail loading.
- **Audiobookshelf 3.0 sign-in**: Username/password sign-in uses the new access + refresh tokens (`x-return-tokens`, `POST /auth/refresh`), refreshes expired access tokens automatically, and still accepts the legacy `token` from older servers. A missing token now shows a clear message instead of crashing.
- **URL normalization & local connections**: Robust host URL normalization with automatic protocol handling and optional default `:13378` port for local IP/LAN connections.
- **Multi-file audiobook playback & seeking**: Fixed chapter/track boundaries, multi-file offset seeking, and accurate Media3 `MediaSession` state reporting.
- **Lifecycle & memory hygiene**: Fixed coroutine and playback session leaks across server switches, item selections, and player restarts; centralized Coil image loading onto the active authenticated OkHttp client.
- **Android TV focus & keyboard stability**: Added visible focus rings across TV controls, fixed overlay focus traps, set `windowSoftInputMode="adjustNothing"`, and redesigned the Login screen into a compact, fixed-height landscape layout that stays steady above the on-screen keyboard.
- **EPUB parsing**: Replaced flat text extraction with JSoup `NodeTraversor` to preserve paragraph structure and clean pagination.
- **Modern Android toolchain & tests**: Upgraded to AGP `9.0.1`, Gradle `9.1.0`, and Kotlin `2.2.10` (built-in Kotlin DSL), removed dead code, and added unit tests covering ViewModel state, filters, settings, queue, and API normalization.

### New Features Added
- **Multi-Server Support & Switcher**: Save multiple Audiobookshelf servers (`ServerProfile`), add/remove servers, and switch between them from the TV navigation drawer or Settings.
- **Full Paginated Library Grid + Filters & A–Z Quick-Jump**: Browse your entire library (not just Recent & Continue Listening) with sorting (**Title A–Z**, **Author A–Z**, **Newest First**), filtering (**All**, **Unfinished**, **In Progress**, **Finished**), and an **A–Z** quick-jump strip.
- **Dedicated Series, Collections & Authors Browsing**: New TV drawer tabs for **Series**, **Collections**, and **Authors** (with A–Z jump), plus clickable **Series** and **Author** links directly inside Book Details.
- **Finished-Book Indicators & Toggle**: Emerald-green progress bars (`#2ECC71`) and circular checkmark badges on finished covers, plus a one-click **Finish / Reset** button in Book Details.
- **OLED Burn-in Protection**: Automatic pure-`#000000` screen blackout after configurable idle minutes (`Off`, `1m`, `3m`, `5m`, `10m`) while playing, an instant **Screen Off** button in the player, and `FLAG_KEEP_SCREEN_ON` held only during active playback so the TV sleeps normally when paused.
- **Soundbar / HDMI Audio Output Control**: Switch live inside the player or in Settings between:
  - **Auto (PCM + DSP)** — full support for playback speed, Skip Silence, and Speech Boost.
  - **Passthrough / Direct** — direct HDMI audio offload to soundbars (automatically bypasses software DSP and advertises AC-3/E-AC-3).
  - **Force PCM Stereo** — locks output to 2-channel PCM to avoid HDMI handshake pops/dropouts.
- **Audio Enhancements**: Real-time **Skip Silence**, **Speech Volume Boost** (`Off`, `+3 dB`, `+6 dB`, `+9 dB`), smart 5-second pause rewind, customizable Skip Back/Forward intervals (`5–60s`), speed-adjusted chapter & book remaining times, and **Per-Book Playback Speed** (saved individually per audiobook).
- **Sleep Timer**: 15 / 30 / 45 / 60 minute countdowns or **End of current chapter**, with a smooth 5-second volume fade-out.
- **Synced Bookmarks**: Create, jump to, and delete bookmarks synced directly with Audiobookshelf (`/api/me/item/{id}/bookmark`).
- **Up Next Queue & Auto-Play Next in Series**: Queue books from Book Details, manage them in the player's **Up Next** overlay, and automatically advance to the next book in the queue or series when a book finishes.
- **Podcast Library Support**: Browse podcast episodes sorted newest-first with per-episode progress and completion badges, streaming via `/api/items/{id}/play/{episodeId}` and syncing per-episode progress.
- **True Background Playback**: Added a Media3 `MediaSessionService` foreground service (`PlaybackService`) and a **Now Playing** quick-jump pill so playback continues reliably in the background.
- **EPUB Reader Upgrades**: Saves and resumes reading position per book, adds **OLED Black / Sepia / Light** themes, adjustable font size (`14–28pt`), and direct **D-pad Left / Right** page flipping.
- **Signed Release Builds**: Configured R8 minification, resource shrinking, ProGuard keep rules, and git-ignored local `keystore.properties` release signing.

---

## Core Features

### Authenticated Connection & Secure Storage
- Logs in with Audiobookshelf **API Key** or **Username / Password**
- Supports multiple saved server profiles with auto-default `:13378` local port
- Credentials securely stored using Android's `EncryptedSharedPreferences`

![Screenshot: Library Selection](screenshots/library-select.png)

### Library Selection & Browsing
- Choose one or more Audiobookshelf libraries (Books & Podcasts)
- Continue Listening, Recently Added, and full paginated library grid with filters & A–Z quick-jump
- Dedicated Series, Collections, Authors, and Search views

![Screenshot: Search](screenshots/search.png)

### Detailed Item Popup & Quick Play
- Material 3 dialog with cover art, description, duration, progress, clickable Series & Author pills
- Chapter list (books) or Episodes list (podcasts) for direct playback
- **Play**, **Read** (for ebooks), **Queue**, and **Finish / Reset** actions

![Screenshot: Book Details](screenshots/book-details.png)

### Full-Screen Media Player
- D-pad scrubbable progress bar with speed-adjusted chapter and total remaining time
- Per-book playback speed (`0.5×` – `3.0×`), customizable skip intervals, and hardware media key / HDMI-CEC support
- Quick overlays for **Chapters**, **Bookmarks**, **Up Next Queue**, **Soundbar & Audio DSP**, **Sleep Timer**, and **OLED Screen Off**

![Screenshot: Media Player](screenshots/full-player.png)

### Settings
- Server switcher, library selection, Soundbar output mode, Skip Silence, Speech Boost, Auto-Play Next in Series, Default Playback Speed, OLED Screen Off timer, custom skip intervals, carousel size, and progress bar color

![Screenshot: Settings](screenshots/settings.png)

---

## Requirements

- Android TV device running Android 8.0 (API 26) or higher (tested on NVIDIA Shield Pro)
- Audiobookshelf server instance
- Network connection to your Audiobookshelf server

## Building from Source

1. Clone the repository:
   ```bash
   git clone https://github.com/axm9/swiftshelf-androidtv.git
   cd swiftshelf-androidtv
   ```
2. Ensure JDK 17+ (or Android Studio's JBR) and Android SDK (API 34) are installed.
3. Run unit tests and build:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### Signed Release Build (Optional)
Create a local `keystore.properties` in the project root (git-ignored):
```properties
storeFile=swiftshelf-release.jks
storePassword=your-store-password
keyAlias=swiftshelf
keyPassword=your-key-password
```
Then build the R8-minified signed APK:
```bash
./gradlew assembleRelease
```

---

## Architecture & Project Structure

- **MVVM + Repository Pattern** with Kotlin Coroutines & `StateFlow`
- **Jetpack Compose + Material 3 + Android TV Material**
- **Media3 ExoPlayer + `MediaSessionService`** (OkHttp data source, audio offload/PCM sink control, `LoudnessEnhancer`)
- **Retrofit + OkHttp + Gson** networking and **Coil** authenticated image loading
- **JSoup** EPUB HTML parsing and **AndroidX Security Crypto** (`EncryptedSharedPreferences`)

```text
app/src/main/java/com/swiftshelf/
├── MainActivity.kt                  # Entry point, TV drawer, overlays & keep-screen-on
├── SwiftShelfViewModel.kt           # App state, multi-server, queue, bookmarks, settings
├── audio/
│   ├── GlobalAudioManager.kt        # Media3 ExoPlayer, soundbar output, DSP, sleep timer
│   └── PlaybackService.kt           # Background MediaSessionService foreground service
├── data/
│   ├── model/                       # Library items, podcasts, series, collections, authors
│   ├── network/                     # AudiobookshelfApi & RetrofitClient
│   └── repository/                  # AudiobookRepository
├── epub/
│   └── EPUBParser.kt                # ZIP/OPF/NCX + JSoup NodeTraversor parser
├── ui/
│   ├── screens/                     # Login, Library, Series, Collections, Authors, Player, EPUB, Settings
│   └── theme/                       # Material 3 dark TV theme
└── util/
    └── SecurePreferences.kt         # EncryptedSharedPreferences persistence
```

### Build Toolchain
- Minimum SDK: 26 (Android 8.0) / Target & Compile SDK: 34 (Android 14)
- Kotlin: `2.2.10`
- Gradle: `9.1.0`
- Android Gradle Plugin: `9.0.1`

## Roadmap

- [x] Sleep timer (countdown & end of chapter with fade-out)
- [x] Playback queue management & auto-play next in series
- [x] Synced bookmarks
- [x] Soundbar / HDMI audio output control, skip silence & speech boost
- [x] Podcast library support
- [x] Multi-server switching
- [ ] Offline playback / local downloads
- [ ] Android Auto integration
- [ ] Cast support

## Acknowledgments

- Original SwiftShelf Android TV project by [michaeldvinci](https://github.com/michaeldvinci/swiftshelf-androidtv)
- [Audiobookshelf](https://www.audiobookshelf.org/)
- The Android and Jetpack Compose communities
