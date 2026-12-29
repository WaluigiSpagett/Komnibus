import Foundation

@MainActor
public final class EmbeddedMihonEngine: ObservableObject {
    public static let shared = EmbeddedMihonEngine()

    public enum EngineState: Equatable {
        case idle
        case starting
        case running
        case unavailable(String)
        case error(String)

        public var label: String {
            switch self {
            case .idle: return "Idle"
            case .starting: return "Starting…"
            case .running: return "Running"
            case .unavailable: return "No JVM Bundle"
            case .error: return "Error"
            }
        }
    }

    @Published public private(set) var state: EngineState = .idle
    @Published public var baseUrl: String {
        didSet {
            UserDefaults.standard.set(baseUrl, forKey: "suwayomiBaseUrl")
            client = SuwayomiClient(baseUrl: baseUrl)
        }
    }
    @Published public private(set) var extensionRepos: [String] = []
    @Published public private(set) var extensions: [SuwayomiExtension] = []
    @Published public private(set) var sources: [SuwayomiSource] = []
    @Published public private(set) var isBusy = false
    @Published public var lastError: String?

    public private(set) var client: SuwayomiClient
    private let defaultPort = 4567

    private init() {
        let saved = UserDefaults.standard.string(forKey: "suwayomiBaseUrl") ?? "http://127.0.0.1:4567"
        self.baseUrl = saved
        self.client = SuwayomiClient(baseUrl: saved)
    }

    public static func looksLikeMihonRepoUrl(_ url: String) -> Bool {
        let lower = url.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return lower.contains("index.pb") || lower.contains("index.min.json") || lower.contains("keiyoushi") || lower.contains("tachiyomi")
    }

    public func startIfNeeded() async {
        // 1. Check if localhost (or configured URL) is already responding.
        if await client.healthCheck() {
            state = .running
            await refreshAll()
            return
        }

        // 2. Check if the embedded OpenJDK 21 Zero runtime + Suwayomi JAR are bundled.
        guard let bundleUrl = Bundle.main.resourceURL else {
            state = .unavailable("Unable to locate app bundle resources.")
            return
        }
        let jreDir = bundleUrl.appendingPathComponent("Frameworks/jre21", isDirectory: true)
        let jarPath = bundleUrl.appendingPathComponent("Runtime/suwayomi-server.jar")
        let fm = FileManager.default
        guard fm.fileExists(atPath: jreDir.path), fm.fileExists(atPath: jarPath.path) else {
            state = .unavailable("Embedded JVM runtime not bundled in this build. Connect a Suwayomi URL or use the full runtime IPA.")
            return
        }

        state = .starting
        let appSupport = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? fm.temporaryDirectory
        let rootDir = appSupport
            .appendingPathComponent("Komnibus", isDirectory: true)
            .appendingPathComponent("suwayomi", isDirectory: true)

        do {
            try EmbeddedJvmBridge.startSuwayomi(
                withJreDir: jreDir.path,
                jarPath: jarPath.path,
                rootDir: rootDir.path,
                port: defaultPort
            )
        } catch {
            state = .error(error.localizedDescription)
            lastError = error.localizedDescription
            return
        }

        // 3. Poll localhost until GraphQL responds (up to 30s on Zero interpreter).
        for _ in 0..<60 {
            if await client.healthCheck() {
                state = .running
                await refreshAll()
                return
            }
            try? await Task.sleep(nanoseconds: 500_000_000)
        }
        state = .error("Embedded Mihon engine timed out during startup.")
    }

    public func refreshAll() async {
        guard await client.healthCheck() else {
            if state == .running {
                state = .idle
            }
            return
        }
        state = .running
        isBusy = true
        lastError = nil
        defer { isBusy = false }

        do {
            extensionRepos = try await client.fetchExtensionRepos()
            sources = try await client.fetchSources()
            if !extensionRepos.isEmpty {
                extensions = try await client.fetchExtensions()
            } else {
                extensions = []
            }
        } catch {
            lastError = error.localizedDescription
        }
    }

    public func addMihonRepo(_ rawUrl: String) async throws {
        let trimmed = rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }

        if state != .running {
            await startIfNeeded()
        }
        guard state == .running else {
            throw SuwayomiError(message: "Mihon engine is not running (\(state.label)).")
        }

        isBusy = true
        lastError = nil
        defer { isBusy = false }

        var repos = try await client.fetchExtensionRepos()
        if !repos.contains(where: { $0.caseInsensitiveCompare(trimmed) == .orderedSame }) {
            repos.append(trimmed)
        }
        extensionRepos = try await client.setExtensionRepos(repos)
        extensions = try await client.fetchExtensions()
        sources = try await client.fetchSources()
    }

    public func removeMihonRepo(_ url: String) async {
        isBusy = true
        lastError = nil
        defer { isBusy = false }
        do {
            let updated = extensionRepos.filter { $0.caseInsensitiveCompare(url) != .orderedSame }
            extensionRepos = try await client.setExtensionRepos(updated)
            extensions = try await client.fetchExtensions()
            sources = try await client.fetchSources()
        } catch {
            lastError = error.localizedDescription
        }
    }

    public func installExtension(_ ext: SuwayomiExtension) async throws {
        isBusy = true
        lastError = nil
        defer { isBusy = false }
        try await client.updateExtension(pkgName: ext.pkgName, install: true)
        extensions = try await client.fetchExtensions()
        sources = try await client.fetchSources()
    }

    public func uninstallExtension(_ ext: SuwayomiExtension) async throws {
        isBusy = true
        lastError = nil
        defer { isBusy = false }
        try await client.updateExtension(pkgName: ext.pkgName, uninstall: true)
        extensions = try await client.fetchExtensions()
        sources = try await client.fetchSources()
    }
}
