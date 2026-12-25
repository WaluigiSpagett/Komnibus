# Contributing to Komnibus

Thanks for helping build **Komnibus**! All contributions are licensed under **Apache-2.0**.

## Clean-Room Policy (Strictly Enforced)
Komnibus is a **100% source-agnostic reader**. Pull requests to this repository must **never** bundle unofficial content sources, hardcoded scraper URLs, or copyrighted comic files.
- Source extensions belong in independent user-added repositories (Mihon APK repos or QuickJS plugin repos).
- Metadata calendars and Reading Guide packs belong in independent open community repositories.

## Local Development Setup
- **JDK:** 21 (Temurin recommended)
- **Android SDK:** Platform 36 (`compileSdk = 36`, `minSdk = 33`), Build Tools 35.0.0+
- **Build & Test:**
  ```bash
  ./gradlew assembleDebug testDebugUnitTest :core:model:test :source:api:test
  ```

## Authoring Community Extensions & Packs
See the `sdk/` directory for ready-to-use templates:
- QuickJS TypeScript SDK & example plugin: `sdk/quickjs-ext-sdk/`
- Portable Reading Guide JSON template: `sdk/schemas/reading-guide-example.json`
- Community Metadata & Weekly Releases feed template: `sdk/schemas/weekly-releases-example.json`

## Pull Request Checklist
1. Keep changes scoped to the appropriate Gradle module (`:core:*`, `:source:*`, `:engine:*`, `:feature:*`).
2. Add or update unit tests for domain logic, parsers, and engines.
3. Ensure `./gradlew assembleDebug testDebugUnitTest :core:model:test :source:api:test` passes cleanly.
