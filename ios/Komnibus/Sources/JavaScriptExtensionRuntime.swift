import CryptoKit
import Foundation
import JavaScriptCore
import SwiftSoup

// MARK: - DTOs (1:1 JSON schema compatible with Android source/quickjs & sdk/quickjs-ext-sdk)

public struct SubscribedQuickJsRepo: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var indexUrl: String
    public var enabled: Bool

    public init(id: String = UUID().uuidString, name: String, indexUrl: String, enabled: Bool = true) {
        self.id = id
        self.name = name
        self.indexUrl = indexUrl
        self.enabled = enabled
    }
}

public struct QuickJsRepoIndexDto: Codable, Sendable {
    public var schemaVersion: Int
    public var repoName: String
    public var plugins: [QuickJsPluginIndexEntryDto]

    enum CodingKeys: String, CodingKey {
        case schemaVersion, repoName, plugins
    }

    public init(schemaVersion: Int = 1, repoName: String = "", plugins: [QuickJsPluginIndexEntryDto] = []) {
        self.schemaVersion = schemaVersion
        self.repoName = repoName
        self.plugins = plugins
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.schemaVersion = try c.decodeIfPresent(Int.self, forKey: .schemaVersion) ?? 1
        self.repoName = try c.decodeIfPresent(String.self, forKey: .repoName) ?? ""
        self.plugins = try c.decodeIfPresent([QuickJsPluginIndexEntryDto].self, forKey: .plugins) ?? []
    }
}

public struct QuickJsPluginIndexEntryDto: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var versionName: String
    public var versionCode: Int64
    public var languages: [String]
    public var scriptUrl: String
    public var iconUrl: String?
    public var sha256: String?

    enum CodingKeys: String, CodingKey {
        case id, name, versionName, versionCode, languages, scriptUrl, iconUrl, sha256
    }

    public init(
        id: String,
        name: String,
        versionName: String = "1.0.0",
        versionCode: Int64 = 1,
        languages: [String] = ["en"],
        scriptUrl: String,
        iconUrl: String? = nil,
        sha256: String? = nil
    ) {
        self.id = id
        self.name = name
        self.versionName = versionName
        self.versionCode = versionCode
        self.languages = languages
        self.scriptUrl = scriptUrl
        self.iconUrl = iconUrl
        self.sha256 = sha256
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.versionName = try c.decodeIfPresent(String.self, forKey: .versionName) ?? "1.0.0"
        self.versionCode = try c.decodeIfPresent(Int64.self, forKey: .versionCode) ?? 1
        self.languages = try c.decodeIfPresent([String].self, forKey: .languages) ?? ["en"]
        self.scriptUrl = try c.decode(String.self, forKey: .scriptUrl)
        self.iconUrl = try c.decodeIfPresent(String.self, forKey: .iconUrl)
        self.sha256 = try c.decodeIfPresent(String.self, forKey: .sha256)
    }
}

public struct QuickJsManifestDto: Codable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var language: String
    public var formats: [String]
    public var supportsLatest: Bool

    enum CodingKeys: String, CodingKey {
        case id, name, language, formats, supportsLatest
    }

    public init(
        id: String,
        name: String,
        language: String = "en",
        formats: [String] = ["WESTERN_COMIC"],
        supportsLatest: Bool = true
    ) {
        self.id = id
        self.name = name
        self.language = language
        self.formats = formats
        self.supportsLatest = supportsLatest
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.name = try c.decode(String.self, forKey: .name)
        self.language = try c.decodeIfPresent(String.self, forKey: .language) ?? "en"
        self.formats = try c.decodeIfPresent([String].self, forKey: .formats) ?? ["WESTERN_COMIC"]
        self.supportsLatest = try c.decodeIfPresent(Bool.self, forKey: .supportsLatest) ?? true
    }
}

public struct JsWorkStubDto: Codable, Identifiable, Hashable, Sendable {
    public var id: String { sourceKey }
    public var sourceKey: String
    public var title: String
    public var coverUrl: String?
    public var format: String?

    public init(sourceKey: String, title: String, coverUrl: String? = nil, format: String? = nil) {
        self.sourceKey = sourceKey
        self.title = title
        self.coverUrl = coverUrl
        self.format = format
    }
}

public struct JsPagedWorksDto: Codable, Sendable {
    public var items: [JsWorkStubDto]
    public var hasNextPage: Bool

    enum CodingKeys: String, CodingKey {
        case items, hasNextPage
    }

    public init(items: [JsWorkStubDto] = [], hasNextPage: Bool = false) {
        self.items = items
        self.hasNextPage = hasNextPage
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.items = try c.decodeIfPresent([JsWorkStubDto].self, forKey: .items) ?? []
        self.hasNextPage = try c.decodeIfPresent(Bool.self, forKey: .hasNextPage) ?? false
    }
}

public struct JsWorkDetailsDto: Codable, Sendable {
    public var sourceKey: String
    public var title: String
    public var coverUrl: String?
    public var summary: String?
    public var publisher: String?
    public var startYear: Int?
    public var authors: [String]
    public var artists: [String]
    public var characters: [String]
    public var genres: [String]
    public var format: String?

    enum CodingKeys: String, CodingKey {
        case sourceKey, title, coverUrl, summary, publisher, startYear, authors, artists, characters, genres, format
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.sourceKey = try c.decodeIfPresent(String.self, forKey: .sourceKey) ?? ""
        self.title = try c.decode(String.self, forKey: .title)
        self.coverUrl = try c.decodeIfPresent(String.self, forKey: .coverUrl)
        self.summary = try c.decodeIfPresent(String.self, forKey: .summary)
        self.publisher = try c.decodeIfPresent(String.self, forKey: .publisher)
        self.startYear = try c.decodeIfPresent(Int.self, forKey: .startYear)
        self.authors = try c.decodeIfPresent([String].self, forKey: .authors) ?? []
        self.artists = try c.decodeIfPresent([String].self, forKey: .artists) ?? []
        self.characters = try c.decodeIfPresent([String].self, forKey: .characters) ?? []
        self.genres = try c.decodeIfPresent([String].self, forKey: .genres) ?? []
        self.format = try c.decodeIfPresent(String.self, forKey: .format)
    }
}

public struct JsEntryStubDto: Codable, Identifiable, Hashable, Sendable {
    public var id: String { sourceKey }
    public var sourceKey: String
    public var title: String
    public var number: Float?
    public var type: String?
    public var scanlatorOrImprint: String?
    public var publishedAtEpochMs: Int64?

    public init(
        sourceKey: String,
        title: String,
        number: Float? = nil,
        type: String? = nil,
        scanlatorOrImprint: String? = nil,
        publishedAtEpochMs: Int64? = nil
    ) {
        self.sourceKey = sourceKey
        self.title = title
        self.number = number
        self.type = type
        self.scanlatorOrImprint = scanlatorOrImprint
        self.publishedAtEpochMs = publishedAtEpochMs
    }
}

public struct JsPageSourceDto: Codable, Hashable, Sendable {
    public var index: Int
    public var imageUrl: String
    public var headers: [String: String]

    enum CodingKeys: String, CodingKey {
        case index, imageUrl, headers
    }

    public init(index: Int, imageUrl: String, headers: [String: String] = [:]) {
        self.index = index
        self.imageUrl = imageUrl
        self.headers = headers
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.index = try c.decode(Int.self, forKey: .index)
        self.imageUrl = try c.decode(String.self, forKey: .imageUrl)
        self.headers = try c.decodeIfPresent([String: String].self, forKey: .headers) ?? [:]
    }
}

public struct JsHttpResponseDto: Codable, Sendable {
    public var status: Int
    public var body: String
    public var finalUrl: String

    public init(status: Int, body: String, finalUrl: String) {
        self.status = status
        self.body = body
        self.finalUrl = finalUrl
    }
}

public struct JsDomNodeDto: Codable, Sendable {
    public var text: String
    public var html: String
    public var attrs: [String: String]

    public init(text: String, html: String, attrs: [String: String]) {
        self.text = text
        self.html = html
        self.attrs = attrs
    }
}

// MARK: - Errors

public enum QuickJsError: LocalizedError, Sendable {
    case mihonApkRepoNotSupported
    case invalidUrl(String)
    case ssrfBlocked(String)
    case checksumMismatch(String)
    case manifestMismatch(expected: String, actual: String)
    case jsException(String)
    case oversizedResponse
    case invalidRepoIndex(String)
    case emptyScript

    public var errorDescription: String? {
        switch self {
        case .mihonApkRepoNotSupported:
            return "This URL is a Mihon/Tachiyomi Android APK repository (e.g. Keiyoushi). Android .apk extensions cannot run on iPadOS. Use a Komnibus QuickJS plugin repo index.json instead, or connect to Suwayomi-Server via Komga/OPDS."
        case .invalidUrl(let url):
            return "Invalid HTTP/HTTPS URL: \(url)"
        case .ssrfBlocked(let host):
            return "Sandbox blocked private or loopback host: \(host)"
        case .checksumMismatch(let id):
            return "SHA-256 checksum mismatch for plugin '\(id)'."
        case .manifestMismatch(let expected, let actual):
            return "Plugin manifest id '\(actual)' does not match package id '\(expected)'."
        case .jsException(let message):
            return "Plugin JavaScript error: \(message)"
        case .oversizedResponse:
            return "Response exceeded the sandbox size limit."
        case .invalidRepoIndex(let detail):
            return "Invalid QuickJS repository index: \(detail)"
        case .emptyScript:
            return "Downloaded plugin script was empty."
        }
    }
}

// MARK: - Sandboxed JavaScriptCore Plugin Source

public final class QuickJsComicSource: Identifiable, @unchecked Sendable {
    public typealias HttpFetcher = @Sendable (String, [String: String]) -> JsHttpResponseDto

    public static let driverId = "quickjs"
    private static let maxHttpResponseBytes = 5 * 1024 * 1024
    private static let maxStorageEntries = 128
    private static let maxStorageValueChars = 8 * 1024

    public let manifest: QuickJsManifestDto
    public var id: String { "\(Self.driverId):\(manifest.id)" }
    public var name: String { manifest.name }
    public var language: String { manifest.language }

    private let scriptSource: String
    private let httpFetcher: HttpFetcher
    private let execQueue: DispatchQueue
    private let storageLock = NSLock()
    private var pluginStorage: [String: String] = [:]

    public init(
        manifest: QuickJsManifestDto,
        scriptSource: String,
        httpFetcher: HttpFetcher? = nil
    ) {
        self.manifest = manifest
        self.scriptSource = scriptSource
        self.execQueue = DispatchQueue(label: "app.komnibus.quickjs.\(manifest.id)", qos: .userInitiated)
        self.httpFetcher = httpFetcher ?? { url, headers in
            Self.defaultHttpGet(url: url, headers: headers)
        }
    }

    // MARK: Public Async Plugin API

    public func getPopular(page: Int = 1) async throws -> JsPagedWorksDto {
        let raw = try await invokePluginJson(methodName: "getPopular", jsArgLiterals: ["\(page)"])
        return try JSONDecoder().decode(JsPagedWorksDto.self, from: Data(raw.utf8))
    }

    public func getLatest(page: Int = 1) async throws -> JsPagedWorksDto {
        let raw = try await invokePluginJson(methodName: "getLatest", jsArgLiterals: ["\(page)"])
        return try JSONDecoder().decode(JsPagedWorksDto.self, from: Data(raw.utf8))
    }

    public func search(query: String, page: Int = 1) async throws -> JsPagedWorksDto {
        let encoded = Self.jsStringLiteral(query)
        let raw = try await invokePluginJson(methodName: "search", jsArgLiterals: [encoded, "\(page)"])
        return try JSONDecoder().decode(JsPagedWorksDto.self, from: Data(raw.utf8))
    }

    public func getWorkDetails(workKey: String) async throws -> JsWorkDetailsDto {
        let encoded = Self.jsStringLiteral(workKey)
        let raw = try await invokePluginJson(methodName: "getWorkDetails", jsArgLiterals: [encoded])
        return try JSONDecoder().decode(JsWorkDetailsDto.self, from: Data(raw.utf8))
    }

    public func getEntries(workKey: String) async throws -> [JsEntryStubDto] {
        let encoded = Self.jsStringLiteral(workKey)
        let raw = try await invokePluginJson(methodName: "getEntries", jsArgLiterals: [encoded])
        return try JSONDecoder().decode([JsEntryStubDto].self, from: Data(raw.utf8))
    }

    public func getPageList(entryKey: String) async throws -> [JsPageSourceDto] {
        let encoded = Self.jsStringLiteral(entryKey)
        let raw = try await invokePluginJson(methodName: "getPageList", jsArgLiterals: [encoded])
        return try JSONDecoder().decode([JsPageSourceDto].self, from: Data(raw.utf8))
    }

    // MARK: Manifest Inspection

    public static func inspectManifest(scriptSource: String) throws -> QuickJsManifestDto {
        let vm = JSVirtualMachine()
        guard let ctx = JSContext(virtualMachine: vm) else {
            throw QuickJsError.jsException("Failed to create JavaScriptCore context.")
        }
        var capturedError: String?
        ctx.exceptionHandler = { _, exc in
            capturedError = exc?.toString() ?? "Unknown JavaScript error"
        }
        ctx.evaluateScript(scriptSource)
        if let err = capturedError {
            throw QuickJsError.jsException(err)
        }
        let raw = ctx.evaluateScript("JSON.stringify(globalThis.komnibusPlugin && globalThis.komnibusPlugin.manifest)")?.toString()
        if let err = capturedError {
            throw QuickJsError.jsException(err)
        }
        guard let jsonString = raw, jsonString != "undefined", jsonString != "null",
              let data = jsonString.data(using: .utf8) else {
            throw QuickJsError.jsException("Plugin does not expose globalThis.komnibusPlugin.manifest.")
        }
        return try JSONDecoder().decode(QuickJsManifestDto.self, from: data)
    }

    // MARK: Execution & Host Bridge

    private func invokePluginJson(methodName: String, jsArgLiterals: [String]) async throws -> String {
        try await withCheckedThrowingContinuation { continuation in
            execQueue.async { [weak self] in
                guard let self else {
                    continuation.resume(throwing: QuickJsError.jsException("Plugin instance deallocated."))
                    return
                }
                do {
                    let result = try self.invokePluginJsonSync(methodName: methodName, jsArgLiterals: jsArgLiterals)
                    continuation.resume(returning: result)
                } catch {
                    continuation.resume(throwing: error)
                }
            }
        }
    }

    private func invokePluginJsonSync(methodName: String, jsArgLiterals: [String]) throws -> String {
        let vm = JSVirtualMachine()
        guard let ctx = JSContext(virtualMachine: vm) else {
            throw QuickJsError.jsException("Failed to initialize JavaScriptCore context.")
        }
        var capturedError: String?
        ctx.exceptionHandler = { _, exc in
            capturedError = exc?.toString() ?? "Unknown JavaScript error"
        }

        installHostBridge(on: ctx)
        ctx.evaluateScript(scriptSource)
        if let err = capturedError {
            throw QuickJsError.jsException(err)
        }

        let safeId = Self.jsStringLiteral(manifest.id)
        let argsJoined = jsArgLiterals.isEmpty ? "" : ", " + jsArgLiterals.joined(separator: ", ")
        let callExpr = """
        (function() {
            const plugin = globalThis.komnibusPlugin;
            const fn = plugin && plugin.\(methodName);
            if (typeof fn !== "function") {
                throw new Error("Plugin " + \(safeId) + " does not implement \(methodName)()");
            }
            const res = fn.call(plugin\(argsJoined));
            return typeof res === "string" ? res : JSON.stringify(res);
        })();
        """

        let value = ctx.evaluateScript(callExpr)
        if let err = capturedError {
            throw QuickJsError.jsException(err)
        }
        guard let output = value?.toString(), output != "undefined" else {
            throw QuickJsError.jsException("Plugin \(manifest.id).\(methodName)() returned undefined.")
        }
        return output
    }

    private func installHostBridge(on ctx: JSContext) {
        let fetcher = self.httpFetcher

        let httpGetBlock: @convention(block) (String, String?) -> String = { url, headersJson in
            guard let parsed = URL(string: url),
                  let scheme = parsed.scheme?.lowercased(),
                  scheme == "http" || scheme == "https" else {
                let errDto = JsHttpResponseDto(status: 0, body: "Sandbox denied non-HTTP URL", finalUrl: url)
                return Self.encodeJsonString(errDto)
            }
            if let host = parsed.host, Self.isDisallowedHost(host) {
                let errDto = JsHttpResponseDto(status: 0, body: "Sandbox blocked private/loopback host: \(host)", finalUrl: url)
                return Self.encodeJsonString(errDto)
            }
            var headers: [String: String] = [:]
            if let hJson = headersJson, !hJson.isEmpty,
               let data = hJson.data(using: .utf8),
               let decoded = try? JSONDecoder().decode([String: String].self, from: data) {
                headers = decoded
            }
            let response = fetcher(url, headers)
            return Self.encodeJsonString(response)
        }
        ctx.setObject(httpGetBlock, forKeyedSubscript: "hostHttpGet" as NSString)

        let htmlSelectBlock: @convention(block) (String, String) -> String = { html, selector in
            do {
                let doc = try SwiftSoup.parse(html)
                let elements = try doc.select(selector)
                let nodes: [JsDomNodeDto] = elements.array().map { el in
                    var attrMap: [String: String] = [:]
                    if let attrs = el.getAttributes() {
                        for attr in attrs {
                            attrMap[attr.getKey()] = attr.getValue()
                        }
                    }
                    let text = (try? el.text()) ?? ""
                    let innerHtml = (try? el.html()) ?? ""
                    return JsDomNodeDto(text: text, html: innerHtml, attrs: attrMap)
                }
                return Self.encodeJsonString(nodes)
            } catch {
                return "[]"
            }
        }
        ctx.setObject(htmlSelectBlock, forKeyedSubscript: "hostHtmlSelect" as NSString)

        let storageGetBlock: @convention(block) (String) -> String = { [weak self] key in
            guard let self else { return "" }
            self.storageLock.lock()
            defer { self.storageLock.unlock() }
            return self.pluginStorage[key] ?? ""
        }
        ctx.setObject(storageGetBlock, forKeyedSubscript: "hostStorageGet" as NSString)

        let storageSetBlock: @convention(block) (String, String) -> Bool = { [weak self] key, value in
            guard let self else { return false }
            let trimmedKey = String(key.prefix(128))
            if trimmedKey.isEmpty || value.count > Self.maxStorageValueChars {
                return false
            }
            self.storageLock.lock()
            defer { self.storageLock.unlock() }
            if self.pluginStorage[trimmedKey] == nil && self.pluginStorage.count >= Self.maxStorageEntries {
                return false
            }
            self.pluginStorage[trimmedKey] = value
            return true
        }
        ctx.setObject(storageSetBlock, forKeyedSubscript: "hostStorageSet" as NSString)
    }

    // MARK: Sandboxed HTTP & SSRF Guards

    public static func isDisallowedHost(_ rawHost: String) -> Bool {
        let host = rawHost
            .trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
            .lowercased()
        if host.isEmpty || host == "localhost" || host.hasSuffix(".localhost") || host.hasSuffix(".local") {
            return true
        }
        if host == "::1" || host == "::" || host.hasPrefix("fe80:") || host.hasPrefix("fc") || host.hasPrefix("fd") {
            return true
        }
        let octets = host.split(separator: ".").compactMap { Int($0) }
        if octets.count == 4 && octets.allSatisfy({ (0...255).contains($0) }) {
            let (b0, b1) = (octets[0], octets[1])
            if b0 == 0 || b0 == 10 || b0 == 127 { return true }
            if b0 == 169 && b1 == 254 { return true }
            if b0 == 172 && (16...31).contains(b1) { return true }
            if b0 == 192 && b1 == 168 { return true }
            if b0 == 100 && (64...127).contains(b1) { return true }
            if b0 == 198 && (18...19).contains(b1) { return true }
            if b0 >= 224 { return true }
        }
        return false
    }

    fileprivate static func makeSandboxedSession() -> URLSession {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.httpCookieStorage = nil
        cfg.httpShouldSetCookies = false
        cfg.urlCache = nil
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 30
        cfg.httpAdditionalHeaders = ["User-Agent": "Komnibus/1.0 QuickJS"]
        return URLSession(configuration: cfg)
    }

    private static func defaultHttpGet(url: String, headers: [String: String]) -> JsHttpResponseDto {
        guard let target = URL(string: url) else {
            return JsHttpResponseDto(status: 0, body: "Invalid URL", finalUrl: url)
        }
        var request = URLRequest(url: target)
        request.httpMethod = "GET"
        for (k, v) in headers {
            request.setValue(v, forHTTPHeaderField: k)
        }
        let session = makeSandboxedSession()
        let sem = DispatchSemaphore(value: 0)
        var result = JsHttpResponseDto(status: 0, body: "", finalUrl: url)

        let task = session.dataTask(with: request) { data, response, error in
            defer { sem.signal() }
            if let error {
                result = JsHttpResponseDto(status: 0, body: error.localizedDescription, finalUrl: url)
                return
            }
            let http = response as? HTTPURLResponse
            let finalUrl = response?.url?.absoluteString ?? url
            if let finalHost = response?.url?.host, isDisallowedHost(finalHost) {
                result = JsHttpResponseDto(status: 0, body: "Sandbox blocked redirect to private host", finalUrl: finalUrl)
                return
            }
            if let data, data.count > maxHttpResponseBytes {
                result = JsHttpResponseDto(status: 0, body: "Response exceeded 5 MB sandbox limit", finalUrl: finalUrl)
                return
            }
            let body = data.flatMap { String(data: $0, encoding: .utf8) } ?? ""
            result = JsHttpResponseDto(status: http?.statusCode ?? 0, body: body, finalUrl: finalUrl)
        }
        task.resume()
        _ = sem.wait(timeout: .now() + 20)
        return result
    }

    private static func jsStringLiteral(_ value: String) -> String {
        if let data = try? JSONEncoder().encode(value),
           let str = String(data: data, encoding: .utf8) {
            return str
        }
        let escaped = value
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
            .replacingOccurrences(of: "\n", with: "\\n")
        return "\"\(escaped)\""
    }

    private static func encodeJsonString<T: Encodable>(_ value: T) -> String {
        guard let data = try? JSONEncoder().encode(value),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }
}

// MARK: - QuickJS Plugin & Repo Manager

@MainActor
public final class QuickJsPluginManager: ObservableObject {
    public static let shared = QuickJsPluginManager()
    private static let maxPluginScriptBytes = 2 * 1024 * 1024

    @Published public private(set) var installedSources: [QuickJsComicSource] = []
    @Published public private(set) var availablePlugins: [QuickJsPluginIndexEntryDto] = []
    @Published public private(set) var isLoading = false
    @Published public var lastError: String?

    private let pluginsDirectory: URL
    private let session: URLSession

    public init() {
        let appSupport = FileManager.default
            .urls(for: .applicationSupportDirectory, in: .userDomainMask)
            .first ?? FileManager.default.temporaryDirectory
        self.pluginsDirectory = appSupport
            .appendingPathComponent("Komnibus", isDirectory: true)
            .appendingPathComponent("quickjs_plugins", isDirectory: true)
        try? FileManager.default.createDirectory(at: pluginsDirectory, withIntermediateDirectories: true)
        self.session = QuickJsComicSource.makeSandboxedSession()
        reloadInstalledPlugins()
    }

    public static func isMihonApkRepoJson(_ data: Data) -> Bool {
        guard let array = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
              let first = array.first else {
            return false
        }
        return first["apk"] != nil || first["pkg"] != nil
    }

    public func isInstalled(pluginId: String) -> Bool {
        installedSources.contains { $0.manifest.id == pluginId }
    }

    public func reloadInstalledPlugins() {
        let fm = FileManager.default
        guard let files = try? fm.contentsOfDirectory(at: pluginsDirectory, includingPropertiesForKeys: nil) else {
            installedSources = []
            return
        }
        let jsFiles = files
            .filter { $0.pathExtension.lowercased() == "js" }
            .sorted { $0.lastPathComponent < $1.lastPathComponent }

        var loaded: [QuickJsComicSource] = []
        for file in jsFiles {
            guard let script = try? String(contentsOf: file, encoding: .utf8),
                  let manifest = try? QuickJsComicSource.inspectManifest(scriptSource: script) else {
                continue
            }
            loaded.append(QuickJsComicSource(manifest: manifest, scriptSource: script))
        }
        installedSources = loaded
    }

    public func addRepo(indexUrl rawUrl: String) async throws {
        let trimmed = rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: trimmed),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else {
            throw QuickJsError.invalidUrl(trimmed)
        }
        if let host = url.host, QuickJsComicSource.isDisallowedHost(host) {
            throw QuickJsError.ssrfBlocked(host)
        }

        isLoading = true
        lastError = nil
        defer { isLoading = false }

        let (data, response) = try await session.data(from: url)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw QuickJsError.invalidRepoIndex("Server returned HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0)")
        }
        if Self.isMihonApkRepoJson(data) {
            throw QuickJsError.mihonApkRepoNotSupported
        }
        let index: QuickJsRepoIndexDto
        do {
            index = try JSONDecoder().decode(QuickJsRepoIndexDto.self, from: data)
        } catch {
            throw QuickJsError.invalidRepoIndex(error.localizedDescription)
        }

        let name = index.repoName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? (url.host ?? "QuickJS Repo")
            : index.repoName

        var repos = PreferencesStore.shared.subscribedQuickJsRepos
        if let existingIdx = repos.firstIndex(where: { $0.indexUrl.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            repos[existingIdx].name = name
            repos[existingIdx].enabled = true
        } else {
            repos.append(SubscribedQuickJsRepo(name: name, indexUrl: trimmed, enabled: true))
        }
        PreferencesStore.shared.subscribedQuickJsRepos = repos
        await refreshRepos()
    }

    public func removeRepo(id: String) {
        PreferencesStore.shared.subscribedQuickJsRepos.removeAll { $0.id == id }
        Task { await refreshRepos() }
    }

    public func refreshRepos() async {
        let repos = PreferencesStore.shared.subscribedQuickJsRepos.filter { $0.enabled }
        guard !repos.isEmpty else {
            availablePlugins = []
            return
        }
        isLoading = true
        lastError = nil
        defer { isLoading = false }

        var discovered: [QuickJsPluginIndexEntryDto] = []
        for repo in repos {
            guard let url = URL(string: repo.indexUrl) else { continue }
            do {
                let (data, response) = try await session.data(from: url)
                guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                    continue
                }
                if Self.isMihonApkRepoJson(data) {
                    lastError = QuickJsError.mihonApkRepoNotSupported.errorDescription
                    continue
                }
                let index = try JSONDecoder().decode(QuickJsRepoIndexDto.self, from: data)
                let baseString: String
                if let slashIdx = repo.indexUrl.lastIndex(of: "/") {
                    baseString = String(repo.indexUrl[..<slashIdx])
                } else {
                    baseString = repo.indexUrl
                }
                for var entry in index.plugins {
                    if !(entry.scriptUrl.hasPrefix("http://") || entry.scriptUrl.hasPrefix("https://")) {
                        let cleaned = entry.scriptUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
                        entry.scriptUrl = "\(baseString)/\(cleaned)"
                    }
                    discovered.append(entry)
                }
            } catch {
                lastError = error.localizedDescription
            }
        }
        availablePlugins = discovered.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    public func installPlugin(_ entry: QuickJsPluginIndexEntryDto) async throws {
        guard let url = URL(string: entry.scriptUrl),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else {
            throw QuickJsError.invalidUrl(entry.scriptUrl)
        }
        if let host = url.host, QuickJsComicSource.isDisallowedHost(host) {
            throw QuickJsError.ssrfBlocked(host)
        }

        isLoading = true
        lastError = nil
        defer { isLoading = false }

        let (data, response) = try await session.data(from: url)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw QuickJsError.invalidRepoIndex("Download failed with HTTP \((response as? HTTPURLResponse)?.statusCode ?? 0)")
        }
        guard !data.isEmpty else { throw QuickJsError.emptyScript }
        guard data.count <= Self.maxPluginScriptBytes else { throw QuickJsError.oversizedResponse }

        if let expected = entry.sha256?.trimmingCharacters(in: .whitespacesAndNewlines), !expected.isEmpty {
            let actual = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            guard actual.caseInsensitiveCompare(expected) == .orderedSame else {
                throw QuickJsError.checksumMismatch(entry.id)
            }
        }

        guard let script = String(data: data, encoding: .utf8) else {
            throw QuickJsError.jsException("Plugin script is not valid UTF-8.")
        }
        let manifest = try QuickJsComicSource.inspectManifest(scriptSource: script)
        guard manifest.id == entry.id else {
            throw QuickJsError.manifestMismatch(expected: entry.id, actual: manifest.id)
        }

        let target = pluginsDirectory.appendingPathComponent("\(Self.sanitizeFileId(manifest.id)).js")
        try data.write(to: target, options: .atomic)
        reloadInstalledPlugins()
    }

    public func uninstallPlugin(id: String) {
        let bareId = id.replacingOccurrences(of: "\(QuickJsComicSource.driverId):", with: "")
        let target = pluginsDirectory.appendingPathComponent("\(Self.sanitizeFileId(bareId)).js")
        try? FileManager.default.removeItem(at: target)
        reloadInstalledPlugins()
    }

    private static func sanitizeFileId(_ raw: String) -> String {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "_-"))
        let cleaned = raw.unicodeScalars.map { allowed.contains($0) ? Character($0) : "_" }
        let str = String(cleaned)
        return str.isEmpty ? "plugin" : str
    }
}
