# Komibus

**Open-source Android comic, manga & webtoon reader built around Cross-Series Reading Guides and On-Device Neural Smart Panel Auto-Read — working across your entire library, not locked to a single publisher.**

[![Release](https://img.shields.io/github/v/release/WaluigiSpagett/Komnibus?label=Release&color=E51923)](https://github.com/WaluigiSpagett/Komnibus/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-13%2B%20(API%2033)-3DDC84.svg)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF.svg)](gradle/libs.versions.toml)

> **Why Komibus?** Publisher apps give you guided panel-by-panel reading and curated event reading orders — but trap you inside one catalog. Open-source readers give you freedom of sources — but leave you scrolling giant folders with no reading orders or smart panel zoom. **Komibus brings both together in one fast, clean-room Android app.**

Komibus is strictly **clean-room**: it ships with **zero pre-bundled unofficial sources or copyrighted content**. Connect your own local comic archives, self-hosted Komga/Kavita/OPDS servers, community `.cbl` / JSON Reading Guides, or user-added Mihon/QuickJS extension repositories.

---

## Why People Switch to Komibus

### 1. Cross-Series Reading Guides (1,700+ Built-In Orders + Editorial Discovery)
Stop juggling browser tabs to figure out what issue to read next in a crossover event or 40-year character history.
- **Editorial Reading Guides Magazine**: Not sure what to read tonight? Flip through **32 curated Staff-Pick Runs** in the Spotlight Hero Banner (covering Marvel, DC, Image, Dark Horse, Star Wars, and IDW events & character histories — all available offline), filter **Browse Runs by Vibe** (*Modern Entry*, *Street-Level Noir*, *Cosmic & Sci-Fi*, *Classic Origins*, *Mega Event*), and read punchy **"Why You Should Read It"** pitches before diving in.
- **1,700+ Searchable Community Reading Orders**: Browse cleanly titled orders with zero cryptic acronyms by **Publisher → Section → Character / Event** (Marvel, DC, Image, Dark Horse, Star Wars, IDW, Valiant, Boom!, Indie & more) or import any `.cbl` or JSON reading list directly.
- **Cross-Source Waterfall Resolver**: Tap any issue in a Reading Guide and Komibus automatically finds it across your **Library, local CBZ/CBR/CB7/PDF folders, Komga/OPDS servers, and installed sources** — even when an event jumps between completely different series.
- **Seamless "Next in Event" Flow & Continue Reading Continuity**: Finish the last page of an issue launched from a guide and Komibus automatically checks off the step, resolves the next issue in the event, and transitions straight into it. Active Reading Orders carry their **cover artwork and `ORDER` badge** right into **Continue Reading**, plus a **Core Only** toggle if you want to skip tie-ins.

### 2. On-Device Neural Smart Panel Auto-Read (`onnx-yolo13n-v3`)
Cinema-grade, panel-by-panel guided reading on **any** comic, manga, or graphic novel — 100% offline on your phone.
- **Bundled Apache-2.0 Neural Detector**: Ships with an on-device **YOLO13n comic-panel & speech-bubble ONNX model** (~34–45 ms CPU inference per page) benchmarked across **129 real modern & classic comic pages** — handling borderless modern spreads, dark gutters, diagonal panels, corner insets, and vintage Golden/Silver Age scans with wide, breathing panel framing so dialogue, SFX, and edge artwork never get clipped.
- **Recursive X-Y Reading Order (LTR & RTL)**: Automatically computes authentic comic (left-to-right) and manga (right-to-left) reading order across nested rows and columns.
- **Clean Shadowless Framing & Interactive Panel Map**: Smooth camera zoom onto each panel without dark background shadows, tap **MAP** to view numbered bounding boxes across the whole page and jump straight to any panel, or toggle full-page overview anytime.
- **Instant Cache + Fallback + Custom Models**: Results cache in SQLite for instant re-opens, fall back cleanly to a pure-Kotlin CV gutter detector when desired, and support loading custom `.onnx` panel models or JSON sidecars in Reader Settings.

---

## Screenshots

| Editorial Reading Guides | Event Guide & Core Filter | Full-Year Pull List Calendar | Reader & Thumbnail Scrubber |
| :---: | :---: | :---: | :---: |
| ![Reading Guides Magazine](docs/screenshots/guides_discover.png) | ![Event Reading Guide](docs/screenshots/guide_detail.png) | ![Pull List Calendar](docs/screenshots/pulllist_calendar.png) | ![Reader Scrubber](docs/screenshots/reader_scrubber.png) |

| Comic Hero Dark (13 Pulp Themes) | Comic Hero Light | Power Reader & Smart Panel Settings |
| :---: | :---: | :---: |
| ![Comic Hero Dark](docs/screenshots/home_midnight_dark.png) | ![Comic Hero Light](docs/screenshots/home_silver_light.png) | ![Reader Settings](docs/screenshots/reader_settings.png) |

---

## Download

Grab the latest signed APK from [**GitHub Releases**](https://github.com/WaluigiSpagett/Komnibus/releases/latest):

| Device Architecture | Recommended APK |
| :--- | :--- |
| Modern Android 13+ phones & tablets (Pixel, Samsung, OnePlus, etc.) | `komibus-v1.0.2-arm64-v8a.apk` |
| Older 32-bit ARM devices | `komibus-v1.0.2-armeabi-v7a.apk` |
| Emulators / x86_64 Chromebooks | `komibus-v1.0.2-x86_64.apk` |
| Unsure | `komibus-v1.0.2-universal.apk` |

Verify checksums against the attached `SHA256SUMS.txt`.

---

## Everything Else Included

### Flagship 7-Mode Comic, Manga & Webtoon Reader
- **7 Reading Modes**: Smart Panel Guided View (LTR/RTL), Single Page (LTR/RTL), 2-Page Spread (LTR/RTL with solo cover alignment & auto double-page splash detection), and Webtoon Vertical (automatic GPU-safe tall-strip slicing).
- **Native Android 13+ AGSL GPU Page Curl**: Hardware-accelerated 3D page-turn shader with real-time curl shadow.
- **Power Reader Controls**: Animated double-tap + bounded pinch-to-zoom, visual page-thumbnail scrubber strip, automatic uniform page-margin cropping, color filters (`Warm`, `Contrast`, `Gray`, `Invert`), night brightness dimmer, volume-key page turning, and keep-screen-awake.

### Stylized Comic Hero UI or Clean Material 3 (Live Switchable)
- **Comic Hero Mode**: Full-canvas Ben-Day halftone paper backdrops, crisp ink frames, masthead badges, and **13 distinct pulp palettes** (**6 Light** + **7 Dark**, including *Four-Color Classic*, *Brooding on Gargoyles*, and *Blind Justice Alley*).
- **Clean Material 3 Mode**: Minimalist, calm surfaces with zero comic ornaments and optional Material You wallpaper Dynamic Color.

### Full-Year Pull List Calendar, Offline Mode & Release Alerts
- Live Weekly Comic + AniList upcoming release calendar across the year with month jump pills, series/character/creator/publisher following, and opt-in release-day notifications.
- **Automatic Offline Mode**: When you lose internet access, Home, Library, and Series pages automatically filter down to your downloaded and local offline comics (with a one-tap **Show All** toggle).

### Extension-Agnostic Multi-Source Engine & Library Migration
- **Local Archives (`:source:local`)**: `.cbz`, `.cbr`, `.cb7`, `.pdf`, Android SAF folder scanning, `ComicInfo.xml` metadata extraction, natural page sorting, and cover thumbnail caching.
- **Self-Hosted (`:source:selfhosted`)**: Native **Komga REST v1** (`X-API-Key` & Basic Auth, authenticated Coil 3 cover thumbnails, full multi-page book pagination, `booksMetadata` creators/year, and automatic `?convert=png` transcoding for TIFF/JXL/JP2/BMP) and **OPDS 1.2 + OPDS-PSE** (Kavita, Ubooquity, Calibre-Web).
- **Mihon / Tachiyomi Compatibility (`:source:mihon-compat`)**: Clean-room ABI shim, `index.min.json` repo parser, SHA-256 certificate trust store, `PathClassLoader` plugin loader, and `FileProvider` APK installer.
- **Sandboxed QuickJS Plugins (`:source:quickjs`)**: Memory-capped (`32 MB` RAM), stateless (`CookieJar.NO_COOKIES`), SSRF-hardened JavaScript extension runtime with TypeScript SDK (`sdk/quickjs-ext-sdk/komibus-ext-sdk.d.ts`).
- **Single & Batch Library Source Migration**: Transfer one comic or batch-migrate your entire library between sources while preserving read progress, page bookmarks, reading mode overrides, and Reading Guide bindings.
- **Portable Sync & Backups (`:engine:sync`)**: Full two-way Tachiyomi/Mihon `.tachibk` import & export (library, chapter progress, history, categories & extension repos), **Save Directly to Google Drive**, automatic Android Google Cloud Backup, scheduled 24h daily backup folder with retention pruning (see [docs/GOOGLE_DRIVE_SETUP.md](docs/GOOGLE_DRIVE_SETUP.md)), JSON snapshots, and WebDAV sync.

---

## Architecture (24 Gradle Modules)

```text
app/                  Single-activity Compose host, Hilt graph, Baseline Profile & R8 rules
core/
  model/              Domain models, format classifier & reading enums
  database/           Room SQLite database (exported schemas)
  datastore/          Preferences DataStore
  network/            OkHttp, origin-scoped HostAuthRegistry, Coil 3 ImageLoader, WebViewCookieJar
  ui/                 KomibusTheme (13 Comic Hero palettes + Clean M3) & editorial components
source/
  api/                Unified SourceDriver, ComicSource & SourceRegistry contracts
  local/              CBZ, CBR, CB7, PDF, ComicInfo.xml & SAF folder driver
  selfhosted/         Native Komga REST v1 & OPDS 1.2 / OPDS-PSE driver
  mihon-compat/       Clean-room Mihon/Tachiyomi ABI & extension loader
  quickjs/            Sandboxed QuickJS runtime & JS host bridges
engine/
  reader/             Spread planner, LRU bitmap pipeline, margin cropper, AGSL shader
  smartpanel/         Bundled YOLO13n ONNX Smart Panel detector, Recursive X-Y sorter & CV fallback
  resolver/           Cross-source title/issue resolver, GuideCoverResolver & batch SourceMigrationEngine
  metadata/           Built-in CBL guide catalog, live NCBD/AniList calendar & release alerts
  downloader/         WorkManager offline .cbz downloader
  sync/               Snapshot merge engine, WebDAV sync, .tachibk importer/exporter & daily backups
feature/
  home/ library/ pulllist/ guides/ extensions/ workdetail/ reader/
sdk/
  quickjs-ext-sdk/    TypeScript definitions & starter plugin examples
```

---

## Building & Testing

**Requirements:** JDK 21, Android SDK 36 (`minSdk 33` / Android 13+).

```bash
# Run all JVM & Android unit tests across all modules
./gradlew :core:model:test :source:api:test testDebugUnitTest

# Run Release lint checks
./gradlew :app:lintVitalRelease

# Build & install Debug APK onto a connected device or emulator
./gradlew :app:installDebug

# Build R8-minified Split Release APKs with compiled ART Baseline Profile
./gradlew :app:assembleRelease
```

---

## Acknowledgements & License

- Bundled on-device Smart Panel ONNX model weights are adapted from [`Gunnm92/comic-panel-bubble-detection-yolo13n`](https://huggingface.co/Gunnm92/comic-panel-bubble-detection-yolo13n), licensed under **Apache License 2.0**.
- Contributions, clean-room QuickJS plugins, and community reading guide packs are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
- See [CHANGELOG.md](CHANGELOG.md) for full release history.

Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
