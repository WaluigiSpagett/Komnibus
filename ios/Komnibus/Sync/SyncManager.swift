import Foundation

public struct SyncSummary: Equatable, Sendable {
    public let worksCount: Int
    public let entriesCount: Int
}

public struct AutoSyncOffer: Equatable, Sendable {
    public let repo: String
    public let token: String
    public let subfolder: String

    public init(repo: String, token: String, subfolder: String = "komnibus-sync") {
        self.repo = repo
        self.token = token
        self.subfolder = subfolder
    }
}

public struct WifiSyncSummary: Equatable, Sendable {
    public let summary: SyncSummary
    public let autoSyncOffer: AutoSyncOffer?
}

public final class SyncManager {
    public static let shared = SyncManager()

    private let db: AppDatabase
    private let prefs: PreferencesStore
    private let githubClient = GitHubCrossDeviceSyncClient()
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    public init(db: AppDatabase = .shared, prefs: PreferencesStore = .shared) {
        self.db = db
        self.prefs = prefs
    }

    public static func resolveAutoSyncOffer(
        githubSyncAutoEnabled: Bool,
        githubSyncRepo: String,
        githubSyncToken: String,
        githubSyncSubfolder: String,
        partyRepoOwner: String?,
        partyRepoName: String?,
        partyGithubToken: String?
    ) -> AutoSyncOffer? {
        if githubSyncAutoEnabled { return nil }
        let subfolder = githubSyncSubfolder.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "komnibus-sync"
            : githubSyncSubfolder.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedRepo = githubSyncRepo.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedToken = githubSyncToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmedRepo.isEmpty && !trimmedToken.isEmpty {
            return AutoSyncOffer(repo: trimmedRepo, token: trimmedToken, subfolder: subfolder)
        }
        let owner = (partyRepoOwner ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let name = (partyRepoName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let pToken = (partyGithubToken ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !owner.isEmpty && !name.isEmpty && !pToken.isEmpty {
            return AutoSyncOffer(repo: "\(owner)/\(name)", token: pToken, subfolder: subfolder)
        }
        return nil
    }

    public func exportLocalWifiSnapshot() -> KomnibusSyncSnapshot {
        let works = (try? db.fetchAllWorks()) ?? []
        let entries = (try? db.fetchAllEntries()) ?? []
        let parties = (try? db.fetchAllParties()) ?? []
        let notes = (try? db.fetchAllNotes()) ?? []
        let replies = (try? db.fetchAllReplies()) ?? []
        let wifiGitHubCfg: SyncedGitHubSyncConfig? = (!prefs.githubSyncRepo.isEmpty && !prefs.githubSyncToken.isEmpty)
            ? SyncedGitHubSyncConfig(
                repo: prefs.githubSyncRepo,
                token: prefs.githubSyncToken,
                subfolder: prefs.githubSyncSubfolder,
                autoEnabled: prefs.githubSyncAutoEnabled
            )
            : nil
        return KomnibusSyncSnapshot(
            works: works,
            entries: entries,
            customShelves: prefs.customShelves,
            workShelves: prefs.workShelves,
            workReadingStatuses: prefs.workReadingStatuses,
            pageBookmarks: prefs.pageBookmarks,
            notesParties: parties,
            pageNotes: notes,
            noteReplies: replies,
            localWifiGitHubSyncConfig: wifiGitHubCfg
        )
    }

    public func persistSnapshot(_ snapshot: KomnibusSyncSnapshot) {
        for w in snapshot.works { try? db.upsertWork(w) }
        for e in snapshot.entries { try? db.upsertEntry(e) }
        for p in snapshot.notesParties { try? db.upsertParty(p) }
        for n in snapshot.pageNotes { try? db.upsertNote(n) }
        for r in snapshot.noteReplies { try? db.upsertReply(r) }
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            if !snapshot.customShelves.isEmpty {
                self.prefs.customShelves = Array(Set(self.prefs.customShelves + snapshot.customShelves)).sorted()
            }
            if !snapshot.workShelves.isEmpty {
                var merged = self.prefs.workShelves
                for (wid, sh) in snapshot.workShelves {
                    merged[wid] = Array(Set((merged[wid] ?? []) + sh)).sorted()
                }
                self.prefs.workShelves = merged
            }
            if !snapshot.workReadingStatuses.isEmpty {
                var merged = self.prefs.workReadingStatuses
                for (wid, st) in snapshot.workReadingStatuses where st != .none {
                    merged[wid] = st
                }
                self.prefs.workReadingStatuses = merged
            }
            if !snapshot.pageBookmarks.isEmpty {
                var merged = self.prefs.pageBookmarks
                for (eid, pages) in snapshot.pageBookmarks {
                    merged[eid] = Array(Set((merged[eid] ?? []) + pages)).sorted()
                }
                self.prefs.pageBookmarks = merged
            }
            if let cfg = snapshot.localWifiGitHubSyncConfig, !cfg.repo.isEmpty, !cfg.token.isEmpty {
                if self.prefs.githubSyncRepo.isEmpty || self.prefs.githubSyncToken.isEmpty {
                    self.prefs.saveGitHubSyncConfig(
                        repo: cfg.repo,
                        token: cfg.token,
                        subfolder: cfg.subfolder,
                        autoEnabled: cfg.autoEnabled
                    )
                }
            }
        }
    }

    public func syncWithGitHubRepo(
        repo: String,
        token: String,
        subfolder: String,
        autoEnabled: Bool
    ) async throws -> SyncSummary {
        prefs.saveGitHubSyncConfig(repo: repo, token: token, subfolder: subfolder, autoEnabled: autoEnabled)
        let local = exportLocalWifiSnapshot()
        let merged = try await githubClient.syncSnapshot(
            repoSpec: repo,
            token: token,
            subfolder: subfolder,
            localSnapshot: local
        )
        persistSnapshot(merged)
        await MainActor.run {
            prefs.githubSyncLastAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
        }
        return SyncSummary(worksCount: merged.works.count, entriesCount: merged.entries.count)
    }

    public func startLocalWifiSyncHost(
        onPeerSynced: @escaping (WifiSyncSummary) -> Void
    ) async throws -> ActiveWifiSyncSession {
        let hostSnap = exportLocalWifiSnapshot()
        return try await LocalWifiSyncServer.startOneShot(
            hostSnapshotProvider: { hostSnap },
            onMerged: { [weak self] merged in
                guard let self else { return }
                self.persistSnapshot(merged)
                let offer = self.buildAutoSyncOffer()
                let summary = SyncSummary(worksCount: merged.works.count, entriesCount: merged.entries.count)
                DispatchQueue.main.async {
                    onPeerSynced(WifiSyncSummary(summary: summary, autoSyncOffer: offer))
                }
            }
        )
    }

    public func syncWithLocalWifiQr(_ rawQr: String) async throws -> WifiSyncSummary {
        guard let parsed = LocalWifiSyncServer.parseQr(rawQr),
              let url = URL(string: parsed.endpointUrl) else {
            throw NSError(domain: "Komnibus", code: 2, userInfo: [NSLocalizedDescriptionKey: "Invalid Komnibus Wi-Fi sync QR code."])
        }
        let local = exportLocalWifiSnapshot()
        let plainJson = try encoder.encode(local)

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        if let key = parsed.sessionKey {
            req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
            req.httpBody = try SyncSecretCrypto.encryptBytes(plainJson, keyData: key)
        } else {
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = plainJson
        }

        let (respData, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw NSError(domain: "Komnibus", code: 3, userInfo: [NSLocalizedDescriptionKey: "Wi-Fi sync failed."])
        }

        let mergedData: Data
        if let key = parsed.sessionKey {
            guard let dec = SyncSecretCrypto.decryptBytes(respData, keyData: key) else {
                throw NSError(domain: "Komnibus", code: 4, userInfo: [NSLocalizedDescriptionKey: "Wi-Fi sync decryption failed."])
            }
            mergedData = dec
        } else {
            mergedData = respData
        }

        let merged = try decoder.decode(KomnibusSyncSnapshot.self, from: mergedData)
        persistSnapshot(merged)
        return WifiSyncSummary(
            summary: SyncSummary(worksCount: merged.works.count, entriesCount: merged.entries.count),
            autoSyncOffer: buildAutoSyncOffer(snapshot: merged)
        )
    }

    private func buildAutoSyncOffer(snapshot: KomnibusSyncSnapshot? = nil) -> AutoSyncOffer? {
        let activeParty = try? db.fetchActiveParty()
        let wifiCfg = snapshot?.localWifiGitHubSyncConfig
        let effectiveRepo = prefs.githubSyncRepo.isEmpty ? (wifiCfg?.repo ?? "") : prefs.githubSyncRepo
        let effectiveToken = prefs.githubSyncToken.isEmpty ? (wifiCfg?.token ?? "") : prefs.githubSyncToken
        return Self.resolveAutoSyncOffer(
            githubSyncAutoEnabled: prefs.githubSyncAutoEnabled,
            githubSyncRepo: effectiveRepo,
            githubSyncToken: effectiveToken,
            githubSyncSubfolder: prefs.githubSyncSubfolder,
            partyRepoOwner: activeParty?.repoOwner,
            partyRepoName: activeParty?.repoName,
            partyGithubToken: activeParty?.githubToken
        )
    }
}
