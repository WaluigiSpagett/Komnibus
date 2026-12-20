# Changelog

All notable changes to **Komibus** are documented in this file.

## [1.0.2] - 2026-12-20

### Added & Improved
- **Automatic Offline Downloaded-Only Mode**: Added reactive network connectivity detection (`NetworkConnectivityObserver`) across Home, Library, and Work Detail. When there is no internet connection, Komibus automatically filters to downloaded and local offline comics with an inline Offline banner and one-tap **Show All / Downloaded** toggle (plus a **Downloaded** filter chip in Library that works anytime). Cached downloaded series open cleanly offline without network error banners.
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

First stable release of **Komibus** — open-source Android comic, manga, and webtoon reader.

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
