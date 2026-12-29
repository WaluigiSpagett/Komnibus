import Foundation

// MARK: - Suwayomi GraphQL Models

public struct SuwayomiExtension: Codable, Identifiable, Hashable, Sendable {
    public var id: String { pkgName }
    public var pkgName: String
    public var name: String
    public var lang: String
    public var versionName: String
    public var versionCode: Int64
    public var iconUrl: String?
    public var repo: String?
    public var isInstalled: Bool
    public var isObsolete: Bool
    public var hasUpdate: Bool

    public init(
        pkgName: String,
        name: String,
        lang: String,
        versionName: String = "1.0.0",
        versionCode: Int64 = 1,
        iconUrl: String? = nil,
        repo: String? = nil,
        isInstalled: Bool = false,
        isObsolete: Bool = false,
        hasUpdate: Bool = false
    ) {
        self.pkgName = pkgName
        self.name = name
        self.lang = lang
        self.versionName = versionName
        self.versionCode = versionCode
        self.iconUrl = iconUrl
        self.repo = repo
        self.isInstalled = isInstalled
        self.isObsolete = isObsolete
        self.hasUpdate = hasUpdate
    }
}

public struct SuwayomiSource: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var lang: String
    public var iconUrl: String?
    public var isConfigurable: Bool
    public var supportsLatest: Bool

    public init(
        id: String,
        name: String,
        lang: String,
        iconUrl: String? = nil,
        isConfigurable: Bool = false,
        supportsLatest: Bool = true
    ) {
        self.id = id
        self.name = name
        self.lang = lang
        self.iconUrl = iconUrl
        self.isConfigurable = isConfigurable
        self.supportsLatest = supportsLatest
    }
}

public struct SuwayomiManga: Codable, Identifiable, Hashable, Sendable {
    public var id: Int
    public var title: String
    public var thumbnailUrl: String?
    public var sourceId: String?
    public var description: String?
    public var author: String?
    public var artist: String?
    public var genre: [String]?
    public var status: String?
    public var inLibrary: Bool?

    public init(
        id: Int,
        title: String,
        thumbnailUrl: String? = nil,
        sourceId: String? = nil,
        description: String? = nil,
        author: String? = nil,
        artist: String? = nil,
        genre: [String]? = nil,
        status: String? = nil,
        inLibrary: Bool? = nil
    ) {
        self.id = id
        self.title = title
        self.thumbnailUrl = thumbnailUrl
        self.sourceId = sourceId
        self.description = description
        self.author = author
        self.artist = artist
        self.genre = genre
        self.status = status
        self.inLibrary = inLibrary
    }
}

public struct SuwayomiChapter: Codable, Identifiable, Hashable, Sendable {
    public var id: Int
    public var name: String
    public var chapterNumber: Float
    public var scanlator: String?
    public var uploadDate: String?
    public var pageCount: Int?
    public var isRead: Bool?

    enum CodingKeys: String, CodingKey {
        case id, name, chapterNumber, scanlator, uploadDate, pageCount, isRead
    }

    public init(
        id: Int,
        name: String,
        chapterNumber: Float = 0,
        scanlator: String? = nil,
        uploadDate: String? = nil,
        pageCount: Int? = nil,
        isRead: Bool? = nil
    ) {
        self.id = id
        self.name = name
        self.chapterNumber = chapterNumber
        self.scanlator = scanlator
        self.uploadDate = uploadDate
        self.pageCount = pageCount
        self.isRead = isRead
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(Int.self, forKey: .id)
        self.name = try c.decodeIfPresent(String.self, forKey: .name) ?? "Issue"
        self.chapterNumber = try c.decodeIfPresent(Float.self, forKey: .chapterNumber) ?? 0
        self.scanlator = try c.decodeIfPresent(String.self, forKey: .scanlator)
        if let str = try? c.decode(String.self, forKey: .uploadDate) {
            self.uploadDate = str
        } else if let num = try? c.decode(Int64.self, forKey: .uploadDate) {
            self.uploadDate = String(num)
        } else {
            self.uploadDate = nil
        }
        self.pageCount = try c.decodeIfPresent(Int.self, forKey: .pageCount)
        self.isRead = try c.decodeIfPresent(Bool.self, forKey: .isRead)
    }
}

public struct SuwayomiError: LocalizedError, Sendable {
    public let message: String
    public var errorDescription: String? { message }
}

// MARK: - GraphQL Client

public final class SuwayomiClient: @unchecked Sendable {
    public let baseUrl: String
    private let session: URLSession

    public init(baseUrl: String = "http://127.0.0.1:4567", session: URLSession? = nil) {
        self.baseUrl = baseUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if let session {
            self.session = session
        } else {
            let cfg = URLSessionConfiguration.default
            cfg.timeoutIntervalForRequest = 45
            cfg.timeoutIntervalForResource = 90
            self.session = URLSession(configuration: cfg)
        }
    }

    public func resolvedUrl(_ raw: String?) -> URL? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if raw.hasPrefix("http://") || raw.hasPrefix("https://") {
            return URL(string: raw)
        }
        let path = raw.hasPrefix("/") ? raw : "/\(raw)"
        return URL(string: "\(baseUrl)\(path)")
    }

    public func healthCheck() async -> Bool {
        do {
            let data = try await executeRaw(query: "{ __typename }", variables: nil)
            return !data.isEmpty
        } catch {
            return false
        }
    }

    public func fetchExtensionRepos() async throws -> [String] {
        // Suwayomi-Server v2.4+ uses extensionStores table; fall back to legacy settings.extensionRepos.
        struct StoresPayload: Decodable {
            struct Nodes: Decodable {
                struct Store: Decodable { let indexUrl: String }
                let nodes: [Store]
            }
            let extensionStores: Nodes
        }
        if let stores: StoresPayload = try? await execute(
            query: "query { extensionStores { nodes { indexUrl } } }",
            variables: nil
        ) {
            return stores.extensionStores.nodes.map { $0.indexUrl }
        }
        struct Payload: Decodable {
            struct Settings: Decodable { let extensionRepos: [String] }
            let settings: Settings
        }
        let payload: Payload = try await execute(
            query: "query { settings { extensionRepos } }",
            variables: nil
        )
        return payload.settings.extensionRepos
    }

    @discardableResult
    public func addExtensionStore(indexUrl: String) async throws -> String {
        struct Payload: Decodable {
            struct AddResult: Decodable {
                struct Store: Decodable { let indexUrl: String }
                let extensionStore: Store
            }
            let addExtensionStore: AddResult
        }
        let query = """
        mutation AddStore($indexUrl: String!) {
          addExtensionStore(input: { indexUrl: $indexUrl }) {
            extensionStore { indexUrl }
          }
        }
        """
        do {
            let payload: Payload = try await execute(query: query, variables: ["indexUrl": indexUrl])
            return payload.addExtensionStore.extensionStore.indexUrl
        } catch {
            // Fallback for older Suwayomi-Server releases without addExtensionStore.
            var repos = (try? await fetchExtensionRepos()) ?? []
            if !repos.contains(where: { $0.caseInsensitiveCompare(indexUrl) == .orderedSame }) {
                repos.append(indexUrl)
            }
            _ = try await setExtensionRepos(repos)
            return indexUrl
        }
    }

    public func removeExtensionStore(indexUrl: String) async throws {
        let query = """
        mutation RemoveStore($indexUrl: String!) {
          removeExtensionStore(input: { indexUrl: $indexUrl }) {
            extensionStore { indexUrl }
          }
        }
        """
        do {
            let _ = try await executeRaw(query: query, variables: ["indexUrl": indexUrl])
        } catch {
            let current = (try? await fetchExtensionRepos()) ?? []
            let filtered = current.filter { $0.caseInsensitiveCompare(indexUrl) != .orderedSame }
            _ = try await setExtensionRepos(filtered)
        }
    }

    public func setExtensionRepos(_ repos: [String]) async throws -> [String] {
        struct Payload: Decodable {
            struct SetSettings: Decodable {
                struct Settings: Decodable { let extensionRepos: [String] }
                let settings: Settings
            }
            let setSettings: SetSettings
        }
        let query = """
        mutation SetRepos($repos: [String!]) {
          setSettings(input: { settings: { extensionRepos: $repos } }) {
            settings { extensionRepos }
          }
        }
        """
        let payload: Payload = try await execute(query: query, variables: ["repos": repos])
        return payload.setSettings.settings.extensionRepos
    }

    public func fetchExtensions() async throws -> [SuwayomiExtension] {
        struct Payload: Decodable {
            struct FetchExt: Decodable { let extensions: [SuwayomiExtension] }
            let fetchExtensions: FetchExt
        }
        let query = """
        mutation {
          fetchExtensions(input: {}) {
            extensions {
              pkgName
              name
              lang
              versionName
              versionCode
              iconUrl
              repo
              isInstalled
              isObsolete
              hasUpdate
            }
          }
        }
        """
        let payload: Payload = try await execute(query: query, variables: nil)
        return payload.fetchExtensions.extensions
    }

    public func updateExtension(
        pkgName: String,
        install: Bool? = nil,
        uninstall: Bool? = nil,
        update: Bool? = nil
    ) async throws {
        var patch: [String: Any] = [:]
        if let install { patch["install"] = install }
        if let uninstall { patch["uninstall"] = uninstall }
        if let update { patch["update"] = update }

        let query = """
        mutation UpdateExt($id: String!, $patch: UpdateExtensionPatchInput!) {
          updateExtension(input: { id: $id, patch: $patch }) {
            extension { pkgName isInstalled }
          }
        }
        """
        let _ = try await executeRaw(query: query, variables: ["id": pkgName, "patch": patch])
    }

    public func fetchSources() async throws -> [SuwayomiSource] {
        struct Payload: Decodable {
            struct Sources: Decodable { let nodes: [SuwayomiSource] }
            let sources: Sources
        }
        let query = """
        query {
          sources {
            nodes {
              id
              name
              lang
              iconUrl
              isConfigurable
              supportsLatest
            }
          }
        }
        """
        let payload: Payload = try await execute(query: query, variables: nil)
        return payload.sources.nodes
    }

    public func fetchSourceManga(
        sourceId: String,
        type: String = "POPULAR",
        page: Int = 1,
        query searchQuery: String? = nil
    ) async throws -> (mangas: [SuwayomiManga], hasNextPage: Bool) {
        struct Payload: Decodable {
            struct Result: Decodable {
                let mangas: [SuwayomiManga]
                let hasNextPage: Bool
            }
            let fetchSourceManga: Result
        }
        let gql = """
        mutation FetchSource($source: LongString!, $type: FetchSourceMangaType!, $page: Int!, $query: String) {
          fetchSourceManga(input: { source: $source, type: $type, page: $page, query: $query }) {
            mangas {
              id
              title
              thumbnailUrl
              sourceId
            }
            hasNextPage
          }
        }
        """
        var vars: [String: Any] = [
            "source": sourceId,
            "type": type,
            "page": page
        ]
        if let searchQuery, !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            vars["query"] = searchQuery
        }
        let payload: Payload = try await execute(query: gql, variables: vars)
        return (payload.fetchSourceManga.mangas, payload.fetchSourceManga.hasNextPage)
    }

    public func fetchMangaDetails(mangaId: Int) async throws -> SuwayomiManga {
        struct Payload: Decodable {
            struct Result: Decodable { let manga: SuwayomiManga }
            let fetchManga: Result
        }
        let gql = """
        mutation FetchManga($id: Int!) {
          fetchManga(input: { id: $id }) {
            manga {
              id
              title
              thumbnailUrl
              sourceId
              description
              author
              artist
              genre
              status
              inLibrary
            }
          }
        }
        """
        let payload: Payload = try await execute(query: gql, variables: ["id": mangaId])
        return payload.fetchManga.manga
    }

    public func fetchChapters(mangaId: Int) async throws -> [SuwayomiChapter] {
        struct Payload: Decodable {
            struct Result: Decodable { let chapters: [SuwayomiChapter] }
            let fetchChapters: Result
        }
        let gql = """
        mutation FetchChapters($id: Int!) {
          fetchChapters(input: { mangaId: $id }) {
            chapters {
              id
              name
              chapterNumber
              scanlator
              uploadDate
              pageCount
              isRead
            }
          }
        }
        """
        let payload: Payload = try await execute(query: gql, variables: ["id": mangaId])
        return payload.fetchChapters.chapters
    }

    public func fetchChapterPages(chapterId: Int) async throws -> [String] {
        struct Payload: Decodable {
            struct Result: Decodable { let pages: [String] }
            let fetchChapterPages: Result
        }
        let gql = """
        mutation FetchPages($id: Int!) {
          fetchChapterPages(input: { chapterId: $id }) {
            pages
          }
        }
        """
        let payload: Payload = try await execute(query: gql, variables: ["id": chapterId])
        return payload.fetchChapterPages.pages
    }

    // MARK: Core GraphQL Transport

    private struct GraphQLEnvelope<T: Decodable>: Decodable {
        struct GraphQLErrorItem: Decodable { let message: String }
        let data: T?
        let errors: [GraphQLErrorItem]?
    }

    private func execute<T: Decodable>(query: String, variables: [String: Any]?) async throws -> T {
        let data = try await executeRaw(query: query, variables: variables)
        let envelope = try JSONDecoder().decode(GraphQLEnvelope<T>.self, from: data)
        if let firstErr = envelope.errors?.first?.message, !firstErr.isEmpty {
            throw SuwayomiError(message: firstErr)
        }
        guard let result = envelope.data else {
            throw SuwayomiError(message: "Suwayomi GraphQL returned empty data.")
        }
        return result
    }

    private func executeRaw(query: String, variables: [String: Any]?) async throws -> Data {
        guard let url = URL(string: "\(baseUrl)/api/graphql") else {
            throw SuwayomiError(message: "Invalid Suwayomi URL: \(baseUrl)")
        }
        var bodyObj: [String: Any] = ["query": query]
        if let variables {
            bodyObj["variables"] = variables
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.httpBody = try JSONSerialization.data(withJSONObject: bodyObj)

        let (data, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse else {
            throw SuwayomiError(message: "Invalid response from Suwayomi.")
        }
        guard (200..<300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            throw SuwayomiError(message: "Suwayomi HTTP \(http.statusCode): \(text.prefix(240))")
        }
        return data
    }
}

// MARK: - ComicPageSource Adapter

public final class SuwayomiPageSource: ComicPageSource, @unchecked Sendable {
    private let chapterId: Int
    private let pageUrls: [URL]
    private let session: URLSession
    private let cache: NSCache<NSNumber, NSData>

    public var pageCount: Int { pageUrls.count }

    public init(chapterId: Int, pageUrls: [URL], session: URLSession = .shared) {
        self.chapterId = chapterId
        self.pageUrls = pageUrls
        self.session = session
        let nsCache = NSCache<NSNumber, NSData>()
        nsCache.totalCostLimit = 96 * 1024 * 1024
        self.cache = nsCache
    }

    public func loadPageData(at index: Int) async throws -> Data {
        guard index >= 0 && index < pageUrls.count else { throw URLError(.fileDoesNotExist) }
        let key = NSNumber(value: index)
        if let cached = cache.object(forKey: key) {
            return Data(referencing: cached)
        }
        let (data, resp) = try await session.data(from: pageUrls[index])
        guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        cache.setObject(data as NSData, forKey: key, cost: data.count)
        return data
    }

    public func computeFastFileFingerprint() -> String? {
        "suwayomi_\(chapterId)_\(pageUrls.count)"
    }
}
