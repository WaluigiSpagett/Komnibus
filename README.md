# Komibus

**Open-source Android comic, manga, and webtoon reader combining editorial discovery & neural guided-panel reading with an extension-agnostic multi-source architecture.**

[![Release](https://img.shields.io/github/v/release/WaluigiSpagett/Komnibus?label=Release&color=E51923)](https://github.com/WaluigiSpagett/Komnibus/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-13%2B%20(API%2033)-3DDC84.svg)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF.svg)](gradle/libs.versions.toml)

Komibus is strictly **clean-room**: it ships with **zero pre-bundled unofficial sources or copyrighted content**. Bring your own local comic archives, self-hosted Komga/Kavita/OPDS servers, community `.cbl` / JSON Reading Guides, or user-added Mihon/QuickJS extension repositories.

---

## Download

Grab the latest signed APK from [**GitHub Releases**](https://github.com/WaluigiSpagett/Komnibus/releases/latest):

| Device Architecture | Recommended APK |
| :--- | :--- |
| Modern Android 13+ phones & tablets (Pixel, Samsung, OnePlus, etc.) | `komibus-v1.0.0-arm64-v8a.apk` |
| Older 32-bit ARM devices | `komibus-v1.0.0-armeabi-v7a.apk` |
| Emulators / x86_64 Chromebooks | `komibus-v1.0.0-x86_64.apk` |
| Unsure | `komibus-v1.0.0-universal.apk` |

Verify checksums against the attached `SHA256SUMS.txt`.

---

## Screenshots

| Comic Hero Dark | Comic Hero Light | Reader & Thumbnail Scrubber | Reader Settings |
| :---: | :---: | :---: | :---: |
| ![Comic Hero Dark](docs/screenshots/home_midnight_dark.png) | ![Comic Hero Light](docs/screenshots/home_silver_light.png) | ![Reader Scrubber](docs/screenshots/reader_scrubber.png) | ![Reader Settings](docs/screenshots/reader_settings.png) |

---

## Highlights

### Editorial & Stylized UI (Live Switchable)
- **Two instant visual styles** switchable live with zero restart:
  - **Comic Hero**: Full-canvas Ben-Day halftone paper backdrops, crisp ink frames, masthead badges, and **13 distinct pulp palettes** (**6 Light** + **7 Dark**, including *Four-Color Classic*, *Brooding on Gargoyles*, and *Blind Justice Alley*).
  - **Clean Material 3**: Minimalist, calm surfaces with zero comic ornaments and optional Material You wallpaper Dynamic Color.

### Flagship Comic, Manga & Webtoon Reader
- **7 Reading Modes**: Single Page (LTR/RTL), 2-Page Spread (LTR/RTL with solo cover alignment & auto double-page splash detection), Webtoon Vertical (automatic GPU-safe tall-strip slicing), and **Smart Panel Guided View (LTR/RTL)**.
- **Bundled Neural Smart Panel Engine (`onnx-yolo13n-v2`)**:
  - Instant SQLite panel cache → JSON sidecar override → **bundled on-device Apache-2.0 YOLO13n comic-panel & speech-bubble ONNX detector** (~34–45 ms CPU inference, benchmarked across 129 modern & classic comic pages with giant-wrapper suppression and containment-aware NMS) → fast pure-Kotlin CV fallback.
  - Recursive X-Y Layout Tree reading-order sorting (LTR & RTL) + interactive **Panel Map** overlay to inspect or jump to any panel on the page.
  - Supports installing custom user-provided YOLO `.onnx` models anytime in Reader Settings.
- **Native Android 13+ AGSL GPU Page Curl**: Hardware-accelerated 3D page-turn shader with real-time curl shadow.
- **Power Reader Controls**: Animated double-tap + bounded pinch-to-zoom, visual page-thumbnail scrubber strip, automatic uniform page-margin cropping, color filters (`Warm`, `Contrast`, `Gray`, `Invert`), night brightness dimmer, volume-key page turning, and keep-screen-awake.

### Editorial Reading Guides & Full-Year Pull List
- **Editorial Reading Guides Magazine**: Browse **13 curated Staff-Pick Runs** with Spotlight Hero Banner, *Browse by Vibe* shelf, *"Why You Should Read It"* pitches, and **1,700+ searchable community `.cbl` reading orders** organized by Publisher → Section → Character/Event — plus custom `.cbl` / JSON import.
- **Cross-Series "Next in Event" Flow & Cover Art Continuity**: Reading Order issues carry cover artwork and event badges into **Continue Reading**, automatically tick off completed steps, and resolve the next issue across your local files & installed sources even when an event jumps across series.
- **Full-Year Pull List Calendar & Release Alerts**: Live NCBD + AniList upcoming comic & manga calendar with month jump pills, series/character/creator/publisher following, and opt-in release-day notifications.

### Extension-Agnostic Multi-Driver Engine & Library Migration
- **Local Archives (`:source:local`)**: `.cbz`, `.cbr`, `.cb7`, `.pdf`, folder scanning via Android SAF, `ComicInfo.xml` metadata extraction, natural page sorting, and cover thumbnail caching.
- **Self-Hosted (`:source:selfhosted`)**: Native **Komga REST v1** and **OPDS 1.2 + OPDS-PSE** (Kavita, Ubooquity, Calibre-Web).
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
  network/            OkHttp, Coil 3 ImageLoader, WebViewCookieJar
  ui/                 KomibusTheme (13 Comic Hero palettes + Clean M3) & editorial components
source/
  api/                Unified SourceDriver, ComicSource & SourceRegistry contracts
  local/              CBZ, CBR, CB7, PDF, ComicInfo.xml & SAF folder driver
  selfhosted/         Komga REST v1 & OPDS 1.2 / OPDS-PSE driver
  mihon-compat/       Clean-room Mihon/Tachiyomi ABI & extension loader
  quickjs/            Sandboxed QuickJS runtime & JS host bridges
engine/
  reader/             Spread planner, LRU bitmap pipeline, margin cropper, AGSL shader
  smartpanel/         Bundled YOLO13n ONNX ML detector, Recursive X-Y sorter & Classic CV fallback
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
