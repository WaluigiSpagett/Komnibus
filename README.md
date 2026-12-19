# Komibus

**Open-source Android comic, manga, and webtoon reader combining modern editorial discovery & guided panel reading with an extension-agnostic multi-source architecture.**

[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-13%2B%20(API%2033)-3DDC84.svg)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF.svg)](gradle/libs.versions.toml)

Komibus is strictly **clean-room**: it ships with **zero pre-bundled unofficial sources or copyrighted content**. Bring your own local comic archives, self-hosted Komga/Kavita/OPDS servers, community JSON Reading Guides, or user-added Mihon/QuickJS extension repositories.

---

## Screenshots

| DC Gotham Noir (Dark) | Marvel Newsstand (Light) | Reader & Thumbnail Scrubber | Power Reader Settings |
| :---: | :---: | :---: | :---: |
| ![DC Gotham Dark](docs/screenshots/home_midnight_dark.png) | ![Marvel Newsstand Light](docs/screenshots/home_silver_light.png) | ![Reader Scrubber](docs/screenshots/reader_scrubber.png) | ![Reader Settings](docs/screenshots/reader_settings.png) |

---

## Highlights

### Editorial & Stylized UI (Optional)
- **Two instant visual styles** switchable live with zero restart:
  - **Comic Hero**: Distinct **Marvel Newsstand** Light Mode (comic crimson red, action yellow & crisp newsprint white with ink frames) and **DC Gotham Noir** Dark Mode (iconic DC Hero cobalt blue, electric ice blue & pitch ink black with halftone accents).
  - **Clean Material 3**: Minimalist, calm surfaces with optional Material You wallpaper Dynamic Color.

### Flagship Comic, Manga & Webtoon Reader
- **7 Reading Modes**: Single Page (LTR/RTL), 2-Page Spread (LTR/RTL with solo cover alignment & auto double-page splash detection), Webtoon Vertical (automatic GPU-safe tall-strip slicing), and **Smart Panel Guided View (LTR/RTL)**.
- **Native Android 13+ AGSL GPU Page Curl**: Hardware-accelerated 3D page-turn shader with real-time curl shadow.
- **Hybrid Smart Panel Engine**: Instant SQLite panel cache → JSON sidecar override → pure-Kotlin ~15ms X-Y Cut gutter detector → **optional downloadable ONNX Runtime ML detector** (YOLOv8/v11 compatible) for borderless spreads.
- **Power Reader Controls**: Animated double-tap + bounded pinch-to-zoom, visual page-thumbnail scrubber strip, automatic uniform page-margin cropping, color filters (`Warm`, `Contrast`, `Gray`, `Invert`), night brightness dimmer, volume-key page turning, and keep-screen-awake.

### Cross-Series Reading Guides & Pull List
- **Portable JSON Event Guides**: Subscribe to community guide repos or import JSON directly. Filter by `Core Only` vs full tie-ins.
- **Cross-Series "Next in Event" Flow**: Reaching the final page of an issue launched from a Reading Guide automatically ticks off the step, resolves the next issue across your local files & enabled sources (even when the event jumps to another series), and transitions directly into it.
- **Smart Pull List**: Track weekly releases by title/publisher/writer/artist with 12-hour WorkManager background sync and release notifications.

### Extension-Agnostic Multi-Driver Engine
- **Local Archives (`:source:local`)**: `.cbz`, `.cbr`, `.cb7`, `.pdf`, folder scanning via Android SAF, `ComicInfo.xml` metadata extraction, natural page sorting, and cover thumbnail caching.
- **Self-Hosted (`:source:selfhosted`)**: Native **Komga REST v1** and **OPDS 1.2 + OPDS-PSE** (Kavita, Ubooquity, Calibre-Web).
- **Mihon / Tachiyomi Compatibility (`:source:mihon-compat`)**: Clean-room ABI shim, `index.min.json` repo parser, SHA-256 certificate trust store, `PathClassLoader` plugin loader, and `FileProvider` APK installer.
- **Sandboxed QuickJS Plugins (`:source:quickjs`)**: Memory-capped (`32MB` RAM) JavaScript extension runtime with TypeScript SDK (`sdk/quickjs-ext-sdk/komibus-ext-sdk.d.ts`) and shared WebView cookie jar.
- **Portable Sync & Backups (`:engine:sync`)**: Full two-way Tachiyomi/Mihon `.tachibk` import & export (library, chapter progress, history, categories & extension repos), **3-click Save to Google Drive**, automatic Android Google Cloud Backup (`data_extraction_rules.xml`), automatic 24h daily backup folder with retention pruning (see [docs/GOOGLE_DRIVE_SETUP.md](docs/GOOGLE_DRIVE_SETUP.md)), JSON snapshots, and WebDAV sync.

---

## Architecture (24 Gradle Modules)

```text
app/                  Single-activity Compose host, Hilt graph, Baseline Profile & R8 rules
core/
  model/              Domain models & reading enums
  database/           Room SQLite database (exported schemas)
  datastore/          Preferences DataStore
  network/            OkHttp, Coil 3 ImageLoader, WebViewCookieJar
  ui/                 KomibusTheme (Comic Hero + Clean M3) & editorial components
source/
  api/                Unified SourceDriver, ComicSource & SourceRegistry contracts
  local/              CBZ, CBR, CB7, PDF, ComicInfo.xml & SAF folder driver
  selfhosted/         Komga REST v1 & OPDS 1.2 / OPDS-PSE driver
  mihon-compat/       Clean-room Mihon/Tachiyomi ABI & extension loader
  quickjs/            Sandboxed QuickJS runtime & JS host bridges
engine/
  reader/             Spread planner, LRU bitmap pipeline, margin cropper, AGSL shader
  smartpanel/         Classic CV detector, panel order sorter, optional ONNX ML runtime
  resolver/           Deterministic cross-source title & issue waterfall resolver
  metadata/           Zero-API-key community guide & release repo sync
  downloader/         WorkManager offline .cbz downloader
  sync/               Snapshot merge engine, WebDAV sync & .tachibk importer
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
./gradlew testDebugUnitTest :core:model:test :source:api:test

# Build & install Debug APK onto a connected device or emulator
./gradlew :app:installDebug

# Build R8-minified Release APK with compiled ART Baseline Profile
./gradlew :app:assembleRelease
```

---

## Contributing & License

Contributions, clean-room QuickJS plugins, and community JSON reading guide templates are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).

Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
