import Foundation
import Security

public final class PreferencesStore: ObservableObject {
    public static let shared = PreferencesStore()

    private let defaults: UserDefaults
    private let keychainService = "app.komnibus.ios.secrets"

    @Published public var crispInkShaderEnabled: Bool {
        didSet { defaults.set(crispInkShaderEnabled, forKey: "crispInkShaderEnabled") }
    }
    @Published public var panelAiUpscaleEnabled: Bool {
        didSet { defaults.set(panelAiUpscaleEnabled, forKey: "panelAiUpscaleEnabled") }
    }
    @Published public var incognitoMode: Bool {
        didSet { defaults.set(incognitoMode, forKey: "incognitoMode") }
    }
    @Published public var themeMode: ThemeColorMode {
        didSet { defaults.set(themeMode.rawValue, forKey: "themeMode") }
    }
    @Published public var lightPaletteId: String {
        didSet { defaults.set(lightPaletteId, forKey: "lightPaletteId") }
    }
    @Published public var darkPaletteId: String {
        didSet { defaults.set(darkPaletteId, forKey: "darkPaletteId") }
    }
    @Published public var visualStyle: AppVisualStyle {
        didSet { defaults.set(visualStyle.rawValue, forKey: "visualStyle") }
    }
    @Published public var eInkModeEnabled: Bool {
        didSet { defaults.set(eInkModeEnabled, forKey: "eInkModeEnabled") }
    }
    @Published public var defaultReadingMode: ReadingMode {
        didSet { defaults.set(defaultReadingMode.rawValue, forKey: "defaultReadingMode") }
    }
    @Published public var githubSyncRepo: String {
        didSet { defaults.set(githubSyncRepo, forKey: "githubSyncRepo") }
    }
    @Published public var githubSyncSubfolder: String {
        didSet { defaults.set(githubSyncSubfolder, forKey: "githubSyncSubfolder") }
    }
    @Published public var githubSyncAutoEnabled: Bool {
        didSet { defaults.set(githubSyncAutoEnabled, forKey: "githubSyncAutoEnabled") }
    }
    @Published public var githubSyncToken: String {
        didSet { saveKeychainSecret(githubSyncToken, account: "github_sync_token") }
    }
    @Published public var customShelves: [String] {
        didSet { defaults.set(customShelves, forKey: "customShelves") }
    }
    @Published public var lockedShelves: Set<String> {
        didSet { defaults.set(Array(lockedShelves), forKey: "lockedShelves") }
    }
    @Published public var workShelves: [String: [String]] {
        didSet {
            if let data = try? JSONEncoder().encode(workShelves) {
                defaults.set(data, forKey: "workShelves")
            }
        }
    }
    @Published public var workReadingStatuses: [String: ReadingStatus] {
        didSet {
            if let data = try? JSONEncoder().encode(workReadingStatuses) {
                defaults.set(data, forKey: "workReadingStatuses")
            }
        }
    }
    @Published public var pageBookmarks: [String: [Int]] {
        didSet {
            if let data = try? JSONEncoder().encode(pageBookmarks) {
                defaults.set(data, forKey: "pageBookmarks")
            }
        }
    }
    @Published public var completedGuideSteps: Set<String> {
        didSet { defaults.set(Array(completedGuideSteps), forKey: "completedGuideSteps") }
    }
    @Published public var pulledItemIds: Set<String> {
        didSet { defaults.set(Array(pulledItemIds), forKey: "pulledItemIds") }
    }
    @Published public var selfHostedServers: [SelfHostedServerConfig] {
        didSet {
            if let data = try? JSONEncoder().encode(selfHostedServers) {
                defaults.set(data, forKey: "selfHostedServers")
            }
        }
    }
    @Published public var subscribedQuickJsRepos: [SubscribedQuickJsRepo] {
        didSet {
            if let data = try? JSONEncoder().encode(subscribedQuickJsRepos) {
                defaults.set(data, forKey: "subscribedQuickJsRepos")
            }
        }
    }
    @Published public var readerColorFilter: String {
        didSet { defaults.set(readerColorFilter, forKey: "readerColorFilter") }
    }
    @Published public var stickyNoteVisibilityMode: StickyNoteVisibilityMode {
        didSet { defaults.set(stickyNoteVisibilityMode.rawValue, forKey: "stickyNoteVisibilityMode") }
    }
    @Published public var githubSyncLastAtEpochMs: Int64 {
        didSet { defaults.set(githubSyncLastAtEpochMs, forKey: "githubSyncLastAtEpochMs") }
    }
    @Published public var partyAlertsEnabled: Bool {
        didSet { defaults.set(partyAlertsEnabled, forKey: "partyAlertsEnabled") }
    }

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        self.crispInkShaderEnabled = defaults.bool(forKey: "crispInkShaderEnabled")
        self.panelAiUpscaleEnabled = defaults.bool(forKey: "panelAiUpscaleEnabled")
        self.incognitoMode = defaults.bool(forKey: "incognitoMode")
        self.themeMode = ThemeColorMode(rawValue: defaults.string(forKey: "themeMode") ?? "") ?? .dark
        self.lightPaletteId = defaults.string(forKey: "lightPaletteId") ?? "FOUR_COLOR_CLASSIC"
        self.darkPaletteId = defaults.string(forKey: "darkPaletteId") ?? "CAPED_NOIR"
        self.visualStyle = AppVisualStyle(rawValue: defaults.string(forKey: "visualStyle") ?? "") ?? .comicHero
        self.eInkModeEnabled = defaults.bool(forKey: "eInkModeEnabled")
        self.defaultReadingMode = ReadingMode(rawValue: defaults.string(forKey: "defaultReadingMode") ?? "") ?? .singlePageLtr
        self.githubSyncRepo = defaults.string(forKey: "githubSyncRepo") ?? ""
        self.githubSyncSubfolder = defaults.string(forKey: "githubSyncSubfolder") ?? "komnibus-sync"
        self.githubSyncAutoEnabled = defaults.bool(forKey: "githubSyncAutoEnabled")
        self.customShelves = defaults.stringArray(forKey: "customShelves") ?? ["Favorites", "To Read"]
        self.lockedShelves = Set(defaults.stringArray(forKey: "lockedShelves") ?? [])
        if let d = defaults.data(forKey: "workShelves"), let decoded = try? JSONDecoder().decode([String: [String]].self, from: d) {
            self.workShelves = decoded
        } else {
            self.workShelves = [:]
        }
        if let d = defaults.data(forKey: "workReadingStatuses"), let decoded = try? JSONDecoder().decode([String: ReadingStatus].self, from: d) {
            self.workReadingStatuses = decoded
        } else {
            self.workReadingStatuses = [:]
        }
        if let d = defaults.data(forKey: "pageBookmarks"), let decoded = try? JSONDecoder().decode([String: [Int]].self, from: d) {
            self.pageBookmarks = decoded
        } else {
            self.pageBookmarks = [:]
        }
        self.completedGuideSteps = Set(defaults.stringArray(forKey: "completedGuideSteps") ?? [])
        self.pulledItemIds = Set(defaults.stringArray(forKey: "pulledItemIds") ?? [])
        if let d = defaults.data(forKey: "selfHostedServers"), let decoded = try? JSONDecoder().decode([SelfHostedServerConfig].self, from: d) {
            self.selfHostedServers = decoded
        } else {
            self.selfHostedServers = []
        }
        if let d = defaults.data(forKey: "subscribedQuickJsRepos"), let decoded = try? JSONDecoder().decode([SubscribedQuickJsRepo].self, from: d) {
            self.subscribedQuickJsRepos = decoded
        } else {
            self.subscribedQuickJsRepos = []
        }
        self.readerColorFilter = defaults.string(forKey: "readerColorFilter") ?? "NORMAL"
        self.stickyNoteVisibilityMode = StickyNoteVisibilityMode(rawValue: defaults.string(forKey: "stickyNoteVisibilityMode") ?? "") ?? .fullStickies
        self.githubSyncLastAtEpochMs = Int64(defaults.integer(forKey: "githubSyncLastAtEpochMs"))
        self.partyAlertsEnabled = defaults.object(forKey: "partyAlertsEnabled") as? Bool ?? true
        self.githubSyncToken = ""
        self.githubSyncToken = loadKeychainSecret(account: "github_sync_token") ?? ""
    }

    public func saveGitHubSyncConfig(repo: String, token: String, subfolder: String, autoEnabled: Bool) {
        githubSyncRepo = repo.trimmingCharacters(in: .whitespacesAndNewlines)
        githubSyncToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        githubSyncSubfolder = subfolder.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "komnibus-sync" : subfolder.trimmingCharacters(in: .whitespacesAndNewlines)
        githubSyncAutoEnabled = autoEnabled
    }

    private func saveKeychainSecret(_ value: String, account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
        guard !value.isEmpty, let data = value.data(using: .utf8) else { return }
        var addQuery = query
        addQuery[kSecValueData as String] = data
        addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(addQuery as CFDictionary, nil)
    }

    private func loadKeychainSecret(account: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }
}
