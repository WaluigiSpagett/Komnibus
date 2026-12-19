# Komibus

An open-source, Android-first (API 33+) reader for **Western Comics, Manga, and Webtoons** built with **100% Kotlin + Jetpack Compose**.

Komibus combines the modern reading and discovery experience of the new **Marvel Comics (powered by WEBTOON)** app with a **source-agnostic, multi-driver plugin architecture** spanning local archives, self-hosted libraries, Mihon-compatible APK extensions, and sandboxed QuickJS plugins.

> **Clean-room disclaimer:** Komibus ships with zero bundled unofficial content sources. All external extension repositories, community metadata feeds, and reading guide packs are user-configured URLs.

## Implemented Capabilities (v1.0 Architecture)
- **Multi-Mode Reader Engine (`:engine:reader`, `:engine:smartpanel`):**
  - Single-page (LTR & RTL) with pinch/double-tap zoom
  - Auto-detected 2-page spread with solo cover alignment and native Android 13+ **AGSL GPU page-curl shader**
  - Seamless **Webtoon / Infinity vertical scroll** with automatic tall-strip texture chunking
  - **Hybrid Smart Panel Guided View**: fast pure-Kotlin CV gutter/X-Y cut detector + LTR/RTL reading-order sorter + Room panel cache + JSON sidecar override + optional downloadable ML detector hook, with spring-animated panel camera
- **Extension-Agnostic Source Bus (`:source:*`):**
  - `:source:local` — Zero-extraction `.cbz`/`.zip`, native Android `PdfRenderer` PDFs, `ComicInfo.xml` metadata, natural page sorting, SAF folder picker
  - `:source:selfhosted` — Komga REST v1 & OPDS 1.2 / OPDS-PSE (Kavita, Ubooquity, Calibre-Web, Codex)
  - `:source:mihon-compat` — Clean-room `extensions-lib` shim, `index.min.json` repo parser, SHA-256 certificate trust store + `PathClassLoader` APK loader
  - `:source:quickjs` — Capability-sandboxed QuickJS runtime with native Jsoup DOM & OkHttp host bridges and atomic `.js` plugin installation (zero APK prompts)
- **Discovery, Pull Lists, Reading Guides & Offline Downloads (`:engine:*`, `:feature:*`):**
  - `:engine:downloader` — `WorkManager`-backed offline issue downloader packing portable `.cbz` archives
  - `:engine:metadata` — Zero-API-key Community Metadata & Weekly Calendar repo sync + `PullRuleMatcher` (Series, Character, Creator, Publisher) + portable JSON Reading Guide importer
  - `:engine:resolver` — `SmartSourceResolver` waterfall mapping canonical Reading Guide & Pull List issues across local files and enabled sources
  - `:engine:sync` — Portable JSON snapshots, conflict-free "max progress wins" merge engine, zero-dependency Mihon `.tachibk` gzipped Protobuf importer, and BYO WebDAV / Nextcloud two-way sync

## Module Layout (24 Modules)
- `:app` — Application shell, Hilt DI + WorkManager wiring, adaptive `NavigationSuiteScaffold`
- `:core:model`, `:core:database`, `:core:datastore`, `:core:network`, `:core:ui`
- `:source:api`, `:source:local`, `:source:selfhosted`, `:source:mihon-compat`, `:source:quickjs`
- `:engine:reader`, `:engine:downloader`, `:engine:resolver`, `:engine:metadata`, `:engine:smartpanel`, `:engine:sync`
- `:feature:home`, `:feature:library`, `:feature:pulllist`, `:feature:guides`, `:feature:extensions`, `:feature:workdetail`, `:feature:reader`

## Building & Testing
```bash
./gradlew assembleDebug testDebugUnitTest :core:model:test :source:api:test
```

## License
Apache-2.0 — see [LICENSE](LICENSE).
