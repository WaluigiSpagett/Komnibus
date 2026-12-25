# Changelog

All notable changes to **Komnibus** are documented in this file.

## [1.1.0] - 2026-12-25

Public-launch polish milestone unifying branding to **Komnibus**, overhauling Smart Panel reading order & framing, adding daily-driver Hub utilities, upgrading Library & Reading Guides, adding Komga two-way progress sync, and replacing all README screenshots with 100% copyright-compliant CC-BY 4.0 & Public Domain comics.

### Added
- **Unified `Komnibus` Rebrand Everywhere**: Renamed Android `applicationId` (`app.komnibus`), launcher label, masthead, packages, classes, Room database & schemas, resources, SDK, workflows, docs, and release APK filenames (`komnibus-v*.apk`) while preserving backward-compatible CI signing secret fallbacks.
- **Komnibus Hub (Updates, Downloads & Storage, Diagnostics)**:
  - In-app **GitHub Update Checker** (`WaluigiSpagett/Komnibus`) with ABI-matched APK download, progress bar, host validation, and `FileProvider` install launch.
  - **Download Queue & Storage Manager** showing storage breakdown (`Downloaded Comics`, `Image & Page Cache`, `Neural Panel Models`), **Clear Cache**, **Delete All Downloads**, and per-item **Cancel / Retry / Delete**.
  - **3-Step First-Run Onboarding** quick-start guide (skippable & replayable from Hub).
  - **Privacy-First Local Crash Log Export** (zero telemetry, automatic credential scrubbing, Copy/Share Markdown report).
- **Library Power Features**: Custom **Shelves / Categories**, **Unread Count Badges**, **Sort Options** (`Title A–Z`, `Recently Read`, `Most Unread`, `Date Added`), and **Long-Press Multi-Select** (Mark Read/Unread, Assign Shelf, Remove from Library).
- **Reading Guides Polish**: `%` completion labels on My Guides & Guide Detail, **Mark All Read / Reset Progress** toggle, and **Export / Share** as standard ComicRack `.cbl` XML or portable `.json`.
- **Komga Two-Way Read-Progress Sync & Kavita OPDS Auth**: Optional `ProgressSyncSource` pushing debounced 1-based page & `completed` state back to Komga (`PATCH /api/v1/books/{id}/read-progress`), plus `X-API-Key` header fallback for Kavita/OPDS servers.
- **Reader Polish**: **Page Bookmarks** (gold badge on thumbnails + quick-jump chip row in Settings), **Customizable Tap Zones** (`Standard`, `Edges`, `L-Shape`, `Off`), **Webtoon Auto-Scroll** (Slow/Medium/Fast speeds), and **Auto 2-Page Spread in Landscape** with subtle center spine shadow.
- **Copyright-Compliant Documentation Media**: Replaced all README screenshots with **Pepper&Carrot** (CC-BY 4.0 by David Revoy) and 1940s **Public Domain** Golden Age comic pages, with full attribution.

### Fixed
- **Smart Panel v4.1 Overhaul (`onnx-yolo13n-v4.1`)**:
  - Removed pre-sort outward padding that caused adjacent panel overlap and scrambled X-Y reading order.
  - Added hybrid 480px pixel-gutter CV refinement (merged-panel splitting, missed-panel recovery, ±2.2% gutter edge snapping), double-page spread spine splitting, nested corner-inset priority (insets read *before* surrounding splashes in both LTR & RTL), and tightened sliver filtering (`minW = 0.065f`, `area >= 0.012f`).
  - Upgraded to **Fit-Whole-Panel** framing (`95% × 90%`, up to `3.6x`), **Full-Page establishing shots** on forward page turns, instant `Animatable` snap across page turns, 2-finger pinch-to-zoom escape hatch, background next-page panel prefetch, and collision-free side-by-side Panel Map badges.
  - Verified live across 5 diverse real English-dialogue comics by reading speech-bubble text inside every numbered panel box.

> **Upgrade Note:** Because `applicationId` changed from `app.komibus` to `app.komnibus` in `v1.1.0`, this installs cleanly as a new app ID. Export a backup from `v1.0.2` if you want to import your library into `v1.1.0`.

## [1.0.2] - 2026-12-20

### Added & Improved
- **Automatic Offline Downloaded-Only Mode**: Added reactive network connectivity detection (`NetworkConnectivityObserver`) across Home, Library, and Work Detail. When there is no internet connection, Komnibus automatically filters to downloaded and local offline comics with an inline Offline banner and one-tap **Show All / Downloaded** toggle (plus a **Downloaded** filter chip in Library that works anytime). Cached downloaded series open cleanly offline without network error banners.
- **Massively Expanded Reading Orders (32 Built-In Curated Runs)**: Added 19 new handcrafted offline reading guides covering iconic events & character histories across Marvel, DC, Image, Dark Horse, Star Wars, and IDW — including *Civil War*, *The Infinity Gauntlet*, *Annihilation*, *Wolverine*, *Thor: God Butcher to War of the Realms*, *Moon Knight*, *Venom: Lethal Protector to King in Black*, *Fantastic Four: Solve Everything*, *Crisis on Infinite Earths*, *Flashpoint*, *Wonder Woman*, *The Flash*, *Nightwing*, *DCeased*, *Watchmen*, *Saga*, *Hellboy*, *Star Wars: Darth Vader*, and *Teenage Mutant Ninja Turtles (IDW)*.
- **Clean, Plain-English Reading Guide Titles & Labels (Zero Cryptic Acronyms)**: Stripped obscure community abbreviations (`CMRO`, `CBRO`, `WEB-CBRO`, `UXRO`, `DCRO`, `SWRO`, `COGU`, `MG`, `CBH`, `CBT`, `LOCG`, `HTLC`, `TKP`, `WEB-KCV`, `ANAD`) from both guide titles and folder/subgroup labels, bumped the directory cache (`v4`) so existing installs refresh immediately, and replaced the `NCBD` Pull List header tag with `WEEKLY`.

### Fixed
- **Step-by-Step Back Navigation**: Pressing Back now moves back one step at a time instead of jumping straight to the Home screen — both across tabs (`Sources → Guides → Library → Home`), inside Reading Guides hierarchy (`Search → Subgroup → Section → Publisher → All Publishers`), inside Source Browse search bars, and inside Library Migration multi-select mode.

## [1.0.1] - 2026-12-20

### Changed & Improved
- **Light Mode Hero Default**: Fresh installs now launch directly into **Comic Hero Light (Four-Color Classic)** by default (still switchable live anytime to Dark Hero or Clean Material 3).
- **Popular DC & Marvel Pull List on Home**: "This Week on Your Pull List" now highlights this week's flagship DC & Marvel releases with cover artwork first (instead of far-future/obscure drops), while keeping your own followed Pull List rules at the very top.
- **Wider, Shadowless Smart Panel Auto-Read (`onnx-yolo13n-v3`)**: Removed the dark surrounding focus-scrim shadow overlay and widened panel detection & camera framing heuristics (softer 0.24 confidence threshold, outward panel breathing margin, broader speech-bubble expansion, wider `0.86x/0.78x` camera framing with page-edge pan clamping, and `2.85x` max zoom) so dialogue, SFX, and edge artwork stay natural and unclipped.

### Fixed
- **Komga REST v1 Hardening (6 Fixes)**:
  - Added origin-scoped `HostAuthRegistry` so Coil 3 loads authenticated Komga & OPDS/Kavita cover thumbnails without `401 Unauthorized` (strictly scoped to exact `scheme + host + port`).
  - Enabled `coerceInputValues` & `isLenient` JSON parsing so null Komga metadata fields never throw `SerializationException`.
  - Paginated `getEntries()` across all book pages (fixes truncation on series with >500 books).
  - Extracted `booksMetadata` writers, artists, `startYear`, tags, and summary fallback on series details.
  - Added automatic `?convert=png` query parameter for non-Android image formats (`TIFF`, `JXL`, `JP2`, `BMP`, `PDF`).
  - Normalized `/api/v1` trailing URL suffixes and filtered out soft-deleted series/books.

## [1.0.0] - 2026-12-19

First stable release of **Komnibus** — open-source Android comic, manga, and webtoon reader.

### Added
- **Smart Panel Auto-Framer (`onnx-yolo13n-v2`)**:
  - Benchmarked bundled Apache-2.0 YOLO13n comic-panel & speech-bubble ONNX detector across 129 real modern and classic comic pages (~34 ms mean CPU latency).
  - Added giant full-page wrapper suppression, containment-aware duplicate NMS (preserving genuine corner inset panels), and bleeding row-sibling overlap trimming.
  - Lazy background ONNX asset extraction and automatic SQLite cache invalidation/re-use for both ML and CV modes.
- **Continue Reading & Reading Order Continuity**:
  - Reading Order items launched from Reading Guides now carry full cover art, series title, work key, and `ORDER • <Guide>` badge directly into **Continue Reading**, and resume seamlessly inside their active Reading Guide event context.
  - Automatic cover backfill for existing Continue Reading entries via `GuideCoverResolver`.
- **Release Infrastructure & Documentation**:
  - Added `CHANGELOG.md`, refreshed `README.md` for `v1.0.0`, restored verbatim Apache-2.0 `LICENSE` text, and enforced persistent release keystore signing on stable release tags.

### Fixed
- **Full UI Text-Cutoff & Overlap Polish**:
  - Eliminated clipped/truncated labels and overlapping controls across Home, Continue Reading, Bottom Navigation, Reading Guides (Spotlight banner, Editorial cards, Publisher cards, My Guides FAB clearance), Reader HUD & End-of-Issue transition cards, Work Detail action buttons, Library Migration Hub, Pull List, Global Search, Appearance Sheet, and Sources.
- **Engine, Source & Security Hardening**:
  - Prevented potential library data loss in `SourceMigrationEngine` if a target source fails or returns empty chapters during migration.
  - Fixed numeric issue matching in `TitleAndIssueMatcher` so `#1` never falsely matches `#10`, `#11`, or `#100`.
  - Fixed `HARDWARE` bitmap double-recycle edge case in `HybridSmartPanelEngine` and native `OrtSession.SessionOptions` leak in `OnnxMlPanelDetector`.
  - Fixed multi-page OPDS pagination & search capability advertisement in `OpdsComicSource`.
  - Closed OkHttp response bodies in Mihon compat `asJsoup()` and `HttpSource`, cached lazy Mihon page URL resolutions, preserved `PullReleaseItem` read/resolved state across calendar syncs, isolated Google Drive vs local SAF daily backups, hardened `PageBitmapPipeline` cancellation/invalidation/memory bounds, bounded SAF archive cache size, added explicit XXE `<!DOCTYPE`/`<!ENTITY` guards to `ComicInfoParser` and `OpdsParser`, and added `-keep class org.brotli.dec.**` to R8 rules.

---

## [0.1.0-alpha01 .. alpha12] - 2026-12-18 to 2026-12-19

- Initial clean-room 24-module Android 13+ architecture (`Compose`, `Hilt`, `Room`, `Coil 3`, `OkHttp`).
- 13 Comic Hero palettes (6 Light + 7 Dark including *Blind Justice Alley*) + Clean Material 3 mode with full-canvas Ben-Day halftone backdrops and circle-safe adaptive launcher icon.
- Flagship 7-mode reader with Android 13+ AGSL GPU Page Curl, visual thumbnail scrubber, auto-crop margins, color filters, night dimmer, and bundled YOLO13n ONNX Smart Panel guided view.
- Editorial Reading Guides Magazine with 1,700+ `.cbl` guides, 13 Staff-Pick runs, Browse by Vibe, and cross-series "Next in Event" transitions.
- Full-year NCBD + AniList Pull List calendar with release-day notifications.
- Local (`CBZ`/`CBR`/`CB7`/`PDF` + `ComicInfo.xml`), Komga/OPDS-PSE, Mihon/Tachiyomi compat, sandboxed QuickJS plugins, batch Library Source Migration, and `.tachibk` / Google Drive / WebDAV backups.
