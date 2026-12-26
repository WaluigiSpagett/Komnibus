# Komnibus

**Open-source Android comic, manga & webtoon reader built around Cross-Series Reading Guides and On-Device Neural Smart Panel Auto-Read — working across your entire library, not locked to a single publisher.**

[![Release](https://img.shields.io/github/v/release/WaluigiSpagett/Komnibus?label=Release&color=E51923)](https://github.com/WaluigiSpagett/Komnibus/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-13%2B%20(API%2033)-3DDC84.svg)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF.svg)](gradle/libs.versions.toml)

> **Why Komnibus?** Publisher apps give you guided panel-by-panel reading and curated event reading orders — but trap you inside one catalog. Open-source readers give you freedom of sources — but leave you scrolling giant folders with no reading orders or smart panel zoom. **Komnibus brings both together in one fast, clean-room Android app.**

Komnibus is strictly **clean-room**: it ships with **zero pre-bundled unofficial sources or copyrighted content**. Connect your own local comic archives, self-hosted Komga/Kavita/OPDS servers, community `.cbl` / JSON Reading Guides, or user-added Mihon/QuickJS extension repositories.

---

## Why People Switch to Komnibus

### 1. On-Device Neural Smart Panel Auto-Read (`onnx-yolo13n-v4.1`)
Cinema-grade, panel-by-panel guided reading on **any** comic, manga, or graphic novel — 100% offline on your phone.
- **Hybrid Neural + Pixel-Gutter Engine**: Combines a bundled Apache-2.0 **YOLO13n comic-panel & speech-bubble ONNX model** (~34–45 ms CPU inference) with fast pixel-gutter CV refinement (~6 ms) to split merged panels, recover missed panels, and snap edges cleanly onto real gutters.
- **Accurate Reading Order (LTR, RTL, T-Junctions & Double-Page Spreads)**: Non-overlapping squared `PanelBox` bounds feed a Recursive X-Y Layout Tree sorter that splits double-page spreads at the spine first and guarantees nested corner insets read *before* their surrounding splash.
- **Fit-Whole-Panel Camera & Full-Page Establishing Shots**: Generous `95% × 90%` framing (up to `3.6x` zoom) with zero background shadow scrim, Full-Page establishing shot on forward page turns, instant cross-page camera snap, 2-finger pinch-to-zoom escape hatch, and background next-page panel prefetch.
- **Interactive Panel Map**: Tap **MAP** to view crisp, collision-free numbered bounding boxes (`1..N`) across the whole page and jump straight to any panel.

### 2. Cross-Series Reading Guides (1,745+ Built-In Orders + Export)
Stop juggling browser tabs to figure out what issue to read next in a crossover event or 40-year character history.
- **Editorial Reading Guides Magazine**: Flip through **32 curated offline Staff-Pick Runs**, filter **Browse Runs by Vibe** (*Modern Entry*, *Street-Level Noir*, *Cosmic & Sci-Fi*, *Classic Origins*, *Mega Event*), and read punchy **"Why You Should Read It"** pitches.
- **1,700+ Searchable Community Orders**: Clean, plain-English titles with zero cryptic acronyms — browse by **Publisher → Section → Character / Event** or import/export standard **`.cbl` XML** and **`.json`** reading lists.
- **Cross-Source Waterfall Resolver & Progress Tracking**: Tap any issue to resolve it across your Library, local archives, Komga/OPDS servers, and installed sources. Track `%` completion on both My Guides and Guide Detail, manually toggle individual issues, or mark all read/reset progress in one tap.

### 3. Shared Comic Notes Party (`v1.3.0` — 100% Non-Destructive)
Read together with a partner or friend by pinning translucent text or **handwritten doodle** sticky notes, replies, and emoji reactions directly onto any comic, manga, Webtoon, or PDF page — **without ever modifying the underlying file**.
- **Text & Handwritten Doodle Notes**: Pinned in normalized page-image coordinates across Single Page, 2-Page Spreads, Webtoon vertical scroll, and Smart Panel zoom. Draw freehand vector doodles with color picker & undo, **press & hold** any note to peek underneath, and drag to reposition your own notes.
- **Spoiler-Safe Party Roster & Live QR Camera**: See progress *only* for comics both readers have started, scan invite QRs live with CameraX + ZXing (zero Play Services/MLKit), and share local files directly over Wi-Fi QR.
- **Zero-Developer-Backend Private GitHub Sync**: Uses **one private GitHub repo** for your entire party (folder-per-comic, per-author files = zero Git merge conflicts). Lightweight `git/trees` ETag `304` checks cost **0 API quota** when idle.
- **QR Pairing, Backups & Rejoin Codes**: Share a Party Invite QR (or personal Recovery QR) so a partner can join in one tap without needing a GitHub account. Every member gets a personal rejoin code saved in the repo, and party credentials/notes are included in `.komnibus.json` backups.
- **Visual Page Verification (`dHash`)**: Stores only tiny 64-bit perceptual hashes (zero copyrighted pixels) to auto-align notes across editions with extra cover/credits pages (`±2` pages) and prevent pasting notes onto mismatched artwork.

---

## Screenshots

*All screenshots below use **100% copyright-compliant** open-license comics ([Pepper&Carrot](https://www.peppercarrot.com/) by David Revoy, **CC-BY 4.0**) and **1940s Public Domain** Golden Age scans. See [Copyright & Artwork Attribution](#copyright--artwork-attribution).*

| Smart Panel Interactive Map | Smart Panel Fit-Whole-Panel Zoom | Comic Hero Light (Default) | Comic Hero Dark |
| :---: | :---: | :---: | :---: |
| ![Smart Panel Map](docs/screenshots/smart_panel_map.png) | ![Smart Panel Zoom](docs/screenshots/smart_panel_zoom.png) | ![Comic Hero Light](docs/screenshots/home_hero_light.png) | ![Comic Hero Dark](docs/screenshots/home_hero_dark.png) |

| Library, Shelves & Unread Badges | Reader Bookmarks & Scrubber | Editorial Reading Guides | Komnibus Hub & Updates |
| :---: | :---: | :---: | :---: |
| ![Library Shelves](docs/screenshots/library_shelves.png) | ![Reader Bookmarks](docs/screenshots/reader_hud_bookmarks.png) | ![Reading Guides](docs/screenshots/guides_discover.png) | ![Komnibus Hub](docs/screenshots/komnibus_hub.png) |

| Event Guide & Export | Reader Settings |
| :---: | :---: |
| ![Guide Detail](docs/screenshots/guide_detail.png) | ![Reader Settings](docs/screenshots/reader_settings.png) |

---

## Download & Updates

Grab the latest signed APK from [**GitHub Releases**](https://github.com/WaluigiSpagett/Komnibus/releases/latest):

| Device Architecture | Recommended APK |
| :--- | :--- |
| Modern Android 13+ phones & tablets (Pixel, Samsung, OnePlus, etc.) | `komnibus-v1.3.0-arm64-v8a.apk` |
| Older 32-bit ARM devices | `komnibus-v1.3.0-armeabi-v7a.apk` |
| Emulators / x86_64 Chromebooks | `komnibus-v1.3.0-x86_64.apk` |
| Unsure | `komnibus-v1.3.0-universal.apk` |

Verify checksums against the attached `SHA256SUMS.txt`.

- **Built-In Update Checker**: Open the **Settings / Hub** icon on Home to check GitHub Releases, download the matching ABI APK, and install in-place.
- **Obtainium Support**: Add `https://github.com/WaluigiSpagett/Komnibus` in [Obtainium](https://github.com/ImranR98/Obtainium) for automatic background release tracking.

---

## Everything Else Included

### Flagship 7-Mode Comic, Manga & Webtoon Reader
- **7 Reading Modes**: Smart Panel Guided View (LTR/RTL), Single Page (LTR/RTL), 2-Page Spread (LTR/RTL with solo cover alignment, center spine shadow & **Auto 2-Page Spread in Landscape**), and Webtoon Vertical (GPU-safe tall-strip slicing + **smooth Auto-Scroll** with Slow/Medium/Fast speeds).
- **Power Reader Controls**: **Page Bookmarks** (gold badge on thumbnails + quick-jump chip row in Settings), **Customizable Tap Zones** (`Standard`, `Edges`, `L-Shape`, `Off`), native Android 13+ **AGSL GPU Page Curl**, pinch/double-tap zoom, thumbnail scrubber, auto-crop margins, color filters, night dimmer, and volume-key navigation.

### Library Power Features, Privacy & Daily-Driver Hub
- **Library Updates & Auto-Download**: Pull-to-refresh + optional 12h Wi-Fi background chapter checks with automatic Pull List rule downloads and persistent Updates feed.
- **Organize Your Vault**: **Reading Statuses** (`Reading`, `Plan to Read`, `Completed`, `On Hold`, `Dropped`), combinable **Multi-Facet Filters**, **Browse by Metadata** (`Publishers`, `Writers`, `Artists`, `Characters`, `Genres`), **Clickable Series Chips** with 1-tap global search, non-destructive **Edit Info & Custom Cover**, custom **Shelves / Categories**, **Unread Badges**, **Sort Options**, and **Long-Press Multi-Select**.
- **Download Queue & Safe Auto-Delete**: Pause/resume & reorder active downloads, per-series storage breakdown, live cache/model totals, **Clear All Read Downloads**, and opt-in safe auto-delete (never touches local folders, bookmarked pages, or Notes Party issues).
- **Cross-Device Sync (Zero Developer Server)**: Two-way phone ↔ tablet sync via **Private GitHub Repo** or **Local Wi-Fi QR** (merges furthest page, bookmarks, shelves, statuses & metadata overrides while excluding locked hidden shelves and raw tokens).
- **Privacy, App Lock & Local Stats**: Biometric/PIN **App Lock** with grace timeouts, **Lockable Hidden Shelves**, automatic **`FLAG_SECURE`** screenshot/recents blocking, **Incognito Mode**, and 100% local **Reading History & Streaks**.
- **Hardware, Foldable & E-Ink Mastery**: Dual-pane Tablet Library + Series Detail, foldable vertical hinge-aware 2-page spreads, **Bluetooth page-turner / keyboard / gamepad** controls, hardware screen brightness slider, **Save / Share Page**, and zero-animation high-contrast **E-Ink Display Mode**.
- **First-Run Quick Start & Privacy-First Crash Export**: 3-step skippable onboarding guide plus zero-telemetry local uncaught-exception capture with automatic credential scrubbing and Copy/Share Markdown bug reports.

### Stylized Comic Hero UI or Clean Material 3 (Live Switchable)
- **Comic Hero Mode**: Full-canvas Ben-Day halftone paper backdrops, crisp ink frames, masthead badges, and **13 distinct pulp palettes** (**6 Light** + **7 Dark**, including *Four-Color Classic* default, *Brooding on Gargoyles*, and *Blind Justice Alley*).
- **Clean Material 3 Mode**: Minimalist, calm surfaces with zero comic ornaments and optional Material You wallpaper Dynamic Color.

### Multi-Source Engine, Two-Way Komga Sync & Offline Mode
- **Local Archives (`:source:local`)**: `.cbz`, `.cbr`, `.cb7`, `.pdf`, Android SAF folder scanning, `ComicInfo.xml` metadata extraction, natural page sorting, and cover thumbnail caching.
- **Self-Hosted (`:source:selfhosted`)**: Native **Komga REST v1** (`X-API-Key` & Basic Auth, **two-way read-progress sync** via `PATCH /api/v1/books/{id}/read-progress`, authenticated Coil 3 thumbnails, full book pagination, `booksMetadata`, and `?convert=png` transcoding) and **OPDS 1.2 + OPDS-PSE** (Kavita API-key auth, Ubooquity, Calibre-Web).
- **Mihon / Tachiyomi Compatibility (`:source:mihon-compat`)**: Clean-room ABI shim, `index.min.json` repo parser, SHA-256 certificate trust store, `PathClassLoader` plugin loader, and `FileProvider` APK installer.
- **Sandboxed QuickJS Plugins (`:source:quickjs`)**: Memory-capped (`32 MB` RAM), stateless, SSRF-hardened JavaScript extension runtime with TypeScript SDK (`sdk/quickjs-ext-sdk/komnibus-ext-sdk.d.ts`).
- **Single & Batch Library Source Migration**, **Full-Year Weekly Pull List Calendar**, **Automatic Offline Mode**, and **Portable `.tachibk` / Google Drive / Daily SAF / WebDAV Backups**.

---

## Architecture (24 Gradle Modules)

```text
app/                  Single-activity Compose host, Hilt graph, Baseline Profile & R8 rules
core/
  model/              Domain models, tap-zone resolver, format classifier & reading enums
  database/           Room SQLite database (exported schemas)
  datastore/          Preferences DataStore (themes, shelves, bookmarks, onboarding)
  network/            OkHttp, origin-scoped HostAuthRegistry, Coil 3 ImageLoader, connectivity observer
  ui/                 KomnibusTheme (13 Comic Hero palettes + Clean M3) & editorial components
source/
  api/                Unified SourceDriver, ComicSource, ProgressSyncSource & SourceRegistry contracts
  local/              CBZ, CBR, CB7, PDF, ComicInfo.xml & SAF folder driver
  selfhosted/         Native Komga REST v1 (two-way sync) & OPDS 1.2 / OPDS-PSE driver
  mihon-compat/       Clean-room Mihon/Tachiyomi ABI & extension loader
  quickjs/            Sandboxed QuickJS runtime & JS host bridges
engine/
  reader/             Spread planner, LRU bitmap pipeline, margin cropper, AGSL shader
  smartpanel/         Bundled YOLO13n ONNX detector, Hybrid CV refinement & Recursive X-Y sorter
  resolver/           Cross-source title/issue resolver, GuideCoverResolver & batch SourceMigrationEngine
  metadata/           Built-in CBL guide catalog, .cbl/.json exporter, live Weekly/AniList calendar
  downloader/         WorkManager offline .cbz downloader & StorageBreakdown manager
  sync/               GitHub update checker, local crash log store, .tachibk & backup sync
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

# Build R8-minified Split Release APKs with compiled ART Baseline Profile
./gradlew :app:assembleRelease
```

---

## Copyright & Artwork Attribution

- **Pepper&Carrot** comic pages shown in documentation screenshots are created by **David Revoy** ([peppercarrot.com](https://www.peppercarrot.com/)) and licensed under **[Creative Commons Attribution 4.0 International (CC-BY 4.0)](https://creativecommons.org/licenses/by/4.0/)**.
- **Golden Age Classics** sample pages (*Daredevil* & *Zip Comics*, 1940s) are **Public Domain** works archived via the Internet Archive / Digital Comic Museum.
- Bundled on-device Smart Panel ONNX model weights are adapted from [`Gunnm92/comic-panel-bubble-detection-yolo13n`](https://huggingface.co/Gunnm92/comic-panel-bubble-detection-yolo13n), licensed under **Apache License 2.0**.
- Contributions, clean-room QuickJS plugins, and community reading guide packs are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
- See [CHANGELOG.md](CHANGELOG.md) for full release history.

Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
