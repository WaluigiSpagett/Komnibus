import XCTest
@testable import Komnibus

final class KomnibusCoreTests: XCTestCase {

    func testSyncSecretCryptoRoundTripAndPartyEnvelope() throws {
        let key = SyncSecretCrypto.generateSessionKey()
        let encodedKey = SyncSecretCrypto.encodeKeyUrlSafe(key)
        XCTAssertEqual(SyncSecretCrypto.decodeKeyUrlSafe(encodedKey), key)

        let plain = Data("Komnibus cross-device sync payload".utf8)
        let cipher = try SyncSecretCrypto.encryptBytes(plain, keyData: key)
        XCTAssertTrue(SyncSecretCrypto.isEncryptedPayload(cipher))
        XCTAssertEqual(SyncSecretCrypto.decryptBytes(cipher, keyData: key), plain)

        let envelope = try XCTUnwrap(SyncSecretCrypto.sealPartyToken("github_pat_party123", githubSyncToken: "github_pat_sync456"))
        XCTAssertTrue(envelope.hasPrefix("v1:"))
        XCTAssertEqual(
            SyncSecretCrypto.unsealPartyToken(envelope, githubSyncToken: "github_pat_sync456"),
            "github_pat_party123"
        )
        XCTAssertNil(SyncSecretCrypto.unsealPartyToken(envelope, githubSyncToken: "wrong_token"))
    }

    func testWifiQrEncodeAndParse() {
        let key = SyncSecretCrypto.generateSessionKey()
        let endpoint = "http://192.168.1.42:54321/sync?t=abcdef123456"
        let qr = LocalWifiSyncServer.encodeQrPayload(endpointUrl: endpoint, sessionKey: key)
        let parsed = LocalWifiSyncServer.parseQr(qr)
        XCTAssertEqual(parsed?.endpointUrl, endpoint)
        XCTAssertEqual(parsed?.sessionKey, key)
    }

    func testPageVisualHasherSameFileTrustAndDifferentEditionRejection() {
        var grad0 = [Int](repeating: 0, count: 72)
        var grad1 = [Int](repeating: 0, count: 72)
        for y in 0..<8 {
            for x in 0..<9 {
                grad0[y * 9 + x] = min(255, x * 28)
                grad1[y * 9 + x] = min(255, (8 - x) * 28)
            }
        }
        let h0 = PageVisualHasher.computeDHashFromLuma(width: 9, height: 8, luma: grad0)
        let h1 = PageVisualHasher.computeDHashFromLuma(width: 9, height: 8, luma: grad1)
        XCTAssertGreaterThanOrEqual(PageVisualHasher.hammingDistance(h0, h1), 50)

        let sameFileNote = PageNote(
            comicSlug: "c",
            canonicalIssueKey: "k",
            fileFingerprint: "fp-same",
            seriesTitle: "S",
            issueLabel: "#1",
            pageIndex: 2,
            xNorm: 0.5,
            yNorm: 0.5,
            pageVisualHash: h0,
            authorId: "partner",
            authorName: "Partner"
        )
        XCTAssertTrue(
            PageVisualHasher.isNoteTrustedForPage(
                note: sameFileNote,
                currentPageIndex: 2,
                pageHashes: [2: h1],
                myAuthorId: "me",
                activeFileFingerprint: "fp-same"
            )
        )

        let diffEditionNote = PageNote(
            comicSlug: "c",
            canonicalIssueKey: "k",
            fileFingerprint: "fp-other",
            seriesTitle: "S",
            issueLabel: "#1",
            pageIndex: 2,
            xNorm: 0.5,
            yNorm: 0.5,
            pageVisualHash: h0,
            authorId: "partner",
            authorName: "Partner"
        )
        XCTAssertFalse(
            PageVisualHasher.isNoteTrustedForPage(
                note: diffEditionNote,
                currentPageIndex: 2,
                pageHashes: [1: h1, 2: h1, 3: h1],
                myAuthorId: "me",
                activeFileFingerprint: "fp-mine"
            )
        )
    }

    func testInkStrokeGeometryDotAndShortStroke() {
        let tap = InkStrokeGeometry.finalizeStrokePoints([InkPoint(x: 0.5, y: 0.5)])
        XCTAssertEqual(tap.count, 2)
        XCTAssertTrue(InkStrokeGeometry.isDotStroke(tap))

        let stroke = InkStrokeGeometry.finalizeStrokePoints([
            InkPoint(x: 0.1, y: 0.1),
            InkPoint(x: 0.2, y: 0.1),
        ])
        XCTAssertFalse(InkStrokeGeometry.isDotStroke(stroke))
    }

    func testResolveAutoSyncOffer() {
        XCTAssertNil(
            SyncManager.resolveAutoSyncOffer(
                githubSyncAutoEnabled: true,
                githubSyncRepo: "u/r",
                githubSyncToken: "tok",
                githubSyncSubfolder: "komnibus-sync",
                partyRepoOwner: "u",
                partyRepoName: "p",
                partyGithubToken: "ptok"
            )
        )
        XCTAssertEqual(
            SyncManager.resolveAutoSyncOffer(
                githubSyncAutoEnabled: false,
                githubSyncRepo: "",
                githubSyncToken: "",
                githubSyncSubfolder: "",
                partyRepoOwner: "u",
                partyRepoName: "notes",
                partyGithubToken: "ptok"
            ),
            AutoSyncOffer(repo: "u/notes", token: "ptok", subfolder: "komnibus-sync")
        )
    }

    func testSyncMergeEngineFurthestProgressAndUnionShelves() {
        let local = KomnibusSyncSnapshot(
            works: [Work(id: "w1", title: "Local Comic")],
            entries: [Entry(id: "e1", workId: "w1", title: "Issue #1", lastPageRead: 4, updatedAtEpochMs: 100)],
            customShelves: ["Favorites"],
            pageBookmarks: ["e1": [2]]
        )
        let remote = KomnibusSyncSnapshot(
            works: [Work(id: "w2", title: "Remote Comic")],
            entries: [Entry(id: "e1", workId: "w1", title: "Issue #1", lastPageRead: 12, updatedAtEpochMs: 200)],
            customShelves: ["Sci-Fi"],
            pageBookmarks: ["e1": [7]]
        )
        let merged = SyncMergeEngine.merge(local, remote)
        XCTAssertEqual(merged.works.count, 2)
        XCTAssertEqual(merged.entries.first(where: { $0.id == "e1" })?.lastPageRead, 12)
        XCTAssertEqual(merged.customShelves, ["Favorites", "Sci-Fi"])
        XCTAssertEqual(merged.pageBookmarks["e1"], [2, 7])
    }

    func testCoverAndSplashClassifierAndNavigationPlanner() {
        let cover = [
            PanelBox(left: 0.02, top: 0.02, right: 0.98, bottom: 0.98),
            PanelBox(left: 0.05, top: 0.85, right: 0.45, bottom: 0.95),
        ]
        XCTAssertTrue(
            CoverAndSplashClassifier.isCoverOrNoZoomSplash(
                panels: cover,
                pageIndex: 0,
                isDoubleSpread: false,
                bubbleCount: 0
            )
        )

        let backResult = SmartPanelNavigationPlanner.resolveStepNavigation(
            currentPage: 2,
            pageCount: 10,
            stopIndex: 0,
            stopCount: 4,
            delta: -1
        )
        XCTAssertEqual(backResult, .changePage(pageIndex: 1, startAtLastStop: true))

        let grid = [
            PanelBox(left: 0.02, top: 0.02, right: 0.48, bottom: 0.48),
            PanelBox(left: 0.52, top: 0.02, right: 0.98, bottom: 0.48),
        ]
        let stops = SmartPanelNavigationPlanner.planStops(
            panels: grid,
            imageWidth: 1200,
            imageHeight: 1800,
            viewportWidth: 1024,
            viewportHeight: 768
        )
        XCTAssertGreaterThanOrEqual(stops.count, 2)
    }

    func testPullListHtmlParsingDeduplicatesVariants() {
        let sampleHtml = """
        <a href="/issue/LUNAR-1/batman-1"><img src="https://freshcomics.s3.amazonaws.com/cache/bat1.jpg" alt="Batman #1" /></a>
        <a href="/issue/LUNAR-2/batman-1-var"><img src="https://freshcomics.s3.amazonaws.com/cache/bat1v.jpg" alt="Batman #1 (1:25 Variant Cover)" /></a>
        <a href="/issue/PRH-1/daredevil-10"><img src="https://freshcomics.s3.amazonaws.com/cache/dd10.jpg" alt="Daredevil #10 (Main Cover)" /></a>
        """
        let parsed = PullListService.parseFreshComicsHtml(sampleHtml, releaseDate: "2026-12-30")
        XCTAssertEqual(parsed.count, 2)
        XCTAssertEqual(parsed[0].title, "Batman #1")
        XCTAssertEqual(parsed[0].publisher, "DC")
        XCTAssertEqual(parsed[1].title, "Daredevil #10")
        XCTAssertEqual(parsed[1].publisher, "Marvel")
    }

    func testQuickJsManifestAndBridgeExecution() async throws {
        let pluginScript = """
        globalThis.komnibusPlugin = {
          manifest: {
            id: "test-source",
            name: "Test Source",
            language: "en",
            formats: ["WESTERN_COMIC"],
            supportsLatest: true
          },
          getPopular: function(page) {
            hostStorageSet("lastPage", String(page));
            const resp = JSON.parse(hostHttpGet("https://example.com/list?p=" + page));
            const cards = JSON.parse(hostHtmlSelect(resp.body, "a.comic"));
            return {
              items: cards.map(function(c) {
                return { sourceKey: c.attrs.href, title: c.text };
              }),
              hasNextPage: hostStorageGet("lastPage") === "1"
            };
          },
          getWorkDetails: function(workKey) {
            return { sourceKey: workKey, title: "Batman #1", publisher: "DC", startYear: 2026 };
          },
          getEntries: function(workKey) {
            return [{ sourceKey: workKey + "/1", title: "Issue #1", number: 1, type: "ISSUE" }];
          },
          getPageList: function(entryKey) {
            return [{ index: 0, imageUrl: "https://example.com/p1.jpg", headers: { Referer: "https://example.com" } }];
          }
        };
        """
        let manifest = try QuickJsComicSource.inspectManifest(scriptSource: pluginScript)
        XCTAssertEqual(manifest.id, "test-source")
        XCTAssertEqual(manifest.name, "Test Source")

        let source = QuickJsComicSource(manifest: manifest, scriptSource: pluginScript) { url, _ in
            JsHttpResponseDto(
                status: 200,
                body: "<div class='grid'><a class='comic' href='/series/batman'>Batman</a></div>",
                finalUrl: url
            )
        }
        let popular = try await source.getPopular(page: 1)
        XCTAssertEqual(popular.items.count, 1)
        XCTAssertEqual(popular.items.first?.sourceKey, "/series/batman")
        XCTAssertEqual(popular.items.first?.title, "Batman")
        XCTAssertTrue(popular.hasNextPage)

        let details = try await source.getWorkDetails(workKey: "/series/batman")
        XCTAssertEqual(details.publisher, "DC")
        XCTAssertEqual(details.startYear, 2026)

        let entries = try await source.getEntries(workKey: "/series/batman")
        XCTAssertEqual(entries.count, 1)
        XCTAssertEqual(entries.first?.title, "Issue #1")

        let pages = try await source.getPageList(entryKey: "/series/batman/1")
        XCTAssertEqual(pages.count, 1)
        XCTAssertEqual(pages.first?.headers["Referer"], "https://example.com")
    }

    func testQuickJsSsrfProtection() {
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("localhost"))
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("127.0.0.1"))
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("192.168.1.10"))
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("10.0.0.5"))
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("169.254.169.254"))
        XCTAssertTrue(QuickJsComicSource.isDisallowedHost("::1"))
        XCTAssertFalse(QuickJsComicSource.isDisallowedHost("example.com"))
    }

    @MainActor
    func testMihonApkRepoDetection() {
        let mihon = Data("""
        [{"pkg":"eu.kanade.tachiyomi.extension.en.batcave","apk":"tachiyomi-en.batcave-v1.4.0.apk"}]
        """.utf8)
        XCTAssertTrue(QuickJsPluginManager.isMihonApkRepoJson(mihon))

        let quickjs = Data("""
        {"schemaVersion":1,"repoName":"Sample","plugins":[]}
        """.utf8)
        XCTAssertFalse(QuickJsPluginManager.isMihonApkRepoJson(quickjs))
    }

    func testSuwayomiModelsAndUrlResolution() throws {
        let client = SuwayomiClient(baseUrl: "http://127.0.0.1:4567")
        XCTAssertEqual(
            client.resolvedUrl("/api/v1/manga/12/thumbnail")?.absoluteString,
            "http://127.0.0.1:4567/api/v1/manga/12/thumbnail"
        )
        XCTAssertEqual(
            client.resolvedUrl("https://cdn.example.com/p1.jpg")?.absoluteString,
            "https://cdn.example.com/p1.jpg"
        )

        let extJson = Data("""
        {"pkgName":"eu.kanade.tachiyomi.extension.en.batcave","name":"BatCave","lang":"en","versionName":"1.4.0","versionCode":40,"isInstalled":true,"isObsolete":false,"hasUpdate":false}
        """.utf8)
        let ext = try JSONDecoder().decode(SuwayomiExtension.self, from: extJson)
        XCTAssertEqual(ext.name, "BatCave")
        XCTAssertTrue(ext.isInstalled)

        let chJson = Data("""
        {"id":99,"name":"Issue #1","chapterNumber":1,"uploadDate":1735488000000,"pageCount":22,"isRead":false}
        """.utf8)
        let ch = try JSONDecoder().decode(SuwayomiChapter.self, from: chJson)
        XCTAssertEqual(ch.id, 99)
        XCTAssertEqual(ch.pageCount, 22)
        XCTAssertEqual(ch.uploadDate, "1735488000000")
    }

    func testLiveSuwayomiKeiyoushiExtensionFlow() async throws {
        guard ProcessInfo.processInfo.environment["KOMNIBUS_LIVE_SUWAYOMI"] == "1" else {
            throw XCTSkip("Live Suwayomi test skipped (set KOMNIBUS_LIVE_SUWAYOMI=1 to run).")
        }
        let client = SuwayomiClient(baseUrl: "http://127.0.0.1:4567")
        let healthy = await client.healthCheck()
        XCTAssertTrue(healthy, "Suwayomi-Server must be reachable on 127.0.0.1:4567")

        let keiyoushiUrl = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
        let added = try await client.addExtensionStore(indexUrl: keiyoushiUrl)
        print("[LIVE_MIHON] Added extension store: \(added)")
        let repos = try await client.fetchExtensionRepos()
        XCTAssertTrue(repos.contains(where: { $0.caseInsensitiveCompare(added) == .orderedSame }))

        var exts = try await client.fetchExtensions()
        XCTAssertGreaterThan(exts.count, 10, "Expected Keiyoushi repo to return extensions")

        // Prefer BatCave; also log and install a reliable English comic fallback if BatCave hits Cloudflare.
        if let batcave = exts.first(where: { $0.pkgName.contains("batcave") || $0.name.localizedCaseInsensitiveContains("BatCave") }) {
            if !batcave.isInstalled {
                try await client.updateExtension(pkgName: batcave.pkgName, install: true)
            }
            print("[LIVE_MIHON] Installed BatCave: \(batcave.pkgName) v\(batcave.versionName)")
        } else {
            print("[LIVE_MIHON] BatCave not found in index; total extensions: \(exts.count)")
        }

        // Also install XKCD or ReadAllComics for a reliable non-Cloudflare browse verification.
        if let fallback = exts.first(where: { $0.pkgName.contains("readallcomics") || $0.pkgName.contains("xkcd") }) {
            if !fallback.isInstalled {
                try await client.updateExtension(pkgName: fallback.pkgName, install: true)
            }
            print("[LIVE_MIHON] Installed fallback: \(fallback.pkgName)")
        }

        let sources = try await client.fetchSources()
        XCTAssertFalse(sources.isEmpty, "Expected at least one installed Mihon source")
        print("[LIVE_MIHON] Active sources: \(sources.map { "\($0.name) (\($0.id))" }.joined(separator: ", "))")

        // Try fetching popular comics from each installed source until one succeeds.
        var gotMangas = false
        for src in sources where src.id != "0" {
            do {
                let res = try await client.fetchSourceManga(sourceId: src.id, type: "POPULAR", page: 1)
                print("[LIVE_MIHON] Source '\(src.name)' returned \(res.mangas.count) comics: \(res.mangas.prefix(3).map { $0.title })")
                if let first = res.mangas.first {
                    gotMangas = true
                    let chapters = try await client.fetchChapters(mangaId: first.id)
                    print("[LIVE_MIHON] '\(first.title)' has \(chapters.count) chapters")
                    if let firstCh = chapters.first {
                        let pages = try await client.fetchChapterPages(chapterId: firstCh.id)
                        print("[LIVE_MIHON] Chapter '\(firstCh.name)' has \(pages.count) pages")
                    }
                    break
                }
            } catch {
                print("[LIVE_MIHON] Source '\(src.name)' browse error: \(error.localizedDescription)")
            }
        }
        XCTAssertTrue(gotMangas, "Expected at least one installed Tachiyomi/Mihon extension to return comics")
    }
}
