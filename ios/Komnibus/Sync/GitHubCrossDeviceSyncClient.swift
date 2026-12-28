import Foundation

/// Pure snapshot merge engine matching Android `SyncMergeEngine`.
/// Furthest reading progress wins; latest note timestamp wins; shelves/bookmarks union.
public enum SyncMergeEngine {
    public static func merge(_ local: KomnibusSyncSnapshot, _ remote: KomnibusSyncSnapshot) -> KomnibusSyncSnapshot {
        var worksById: [String: Work] = [:]
        for w in local.works { worksById[w.id] = w }
        for w in remote.works {
            if let existing = worksById[w.id] {
                var merged = w
                merged.localBookmarkData = existing.localBookmarkData ?? w.localBookmarkData
                merged.inLibrary = existing.inLibrary || w.inLibrary
                worksById[w.id] = merged
            } else {
                worksById[w.id] = w
            }
        }

        var entriesById: [String: Entry] = [:]
        for e in local.entries { entriesById[e.id] = e }
        for e in remote.entries {
            if let existing = entriesById[e.id] {
                var merged = e.updatedAtEpochMs >= existing.updatedAtEpochMs ? e : existing
                merged.lastPageRead = max(existing.lastPageRead, e.lastPageRead)
                merged.isRead = existing.isRead || e.isRead
                merged.pageCount = max(existing.pageCount, e.pageCount)
                merged.localBookmarkData = existing.localBookmarkData ?? e.localBookmarkData
                merged.updatedAtEpochMs = max(existing.updatedAtEpochMs, e.updatedAtEpochMs)
                entriesById[e.id] = merged
            } else {
                entriesById[e.id] = e
            }
        }

        let mergedShelves = Array(Set(local.customShelves + remote.customShelves)).sorted()

        var mergedWorkShelves = local.workShelves
        for (wid, shelves) in remote.workShelves {
            let combined = Set((mergedWorkShelves[wid] ?? []) + shelves)
            mergedWorkShelves[wid] = Array(combined).sorted()
        }

        var mergedStatuses = local.workReadingStatuses
        for (wid, st) in remote.workReadingStatuses where st != .none {
            mergedStatuses[wid] = st
        }

        var mergedBookmarks = local.pageBookmarks
        for (eid, pages) in remote.pageBookmarks {
            let combined = Set((mergedBookmarks[eid] ?? []) + pages)
            mergedBookmarks[eid] = Array(combined).sorted()
        }

        var partiesById: [String: NotesPartyMembership] = [:]
        for p in local.notesParties { partiesById[p.partyId] = p }
        for p in remote.notesParties {
            if let existing = partiesById[p.partyId] {
                var merged = p
                if merged.githubToken.isEmpty { merged.githubToken = existing.githubToken }
                partiesById[p.partyId] = merged
            } else {
                partiesById[p.partyId] = p
            }
        }

        var notesById: [String: PageNote] = [:]
        for n in local.pageNotes { notesById[n.id] = n }
        for n in remote.pageNotes {
            if let existing = notesById[n.id] {
                notesById[n.id] = n.updatedAtEpochMs >= existing.updatedAtEpochMs ? n : existing
            } else {
                notesById[n.id] = n
            }
        }

        var repliesById: [String: NoteReply] = [:]
        for r in local.noteReplies { repliesById[r.id] = r }
        for r in remote.noteReplies { repliesById[r.id] = r }

        var encryptedTokens = local.encryptedPartyTokens
        for (pid, env) in remote.encryptedPartyTokens where !env.isEmpty {
            encryptedTokens[pid] = env
        }

        let wifiCfg = local.localWifiGitHubSyncConfig ?? remote.localWifiGitHubSyncConfig

        return KomnibusSyncSnapshot(
            schemaVersion: max(local.schemaVersion, remote.schemaVersion),
            exportedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
            works: Array(worksById.values),
            entries: Array(entriesById.values),
            customShelves: mergedShelves,
            workShelves: mergedWorkShelves,
            workReadingStatuses: mergedStatuses,
            pageBookmarks: mergedBookmarks,
            notesParties: Array(partiesById.values),
            pageNotes: Array(notesById.values),
            noteReplies: Array(repliesById.values),
            encryptedPartyTokens: encryptedTokens,
            localWifiGitHubSyncConfig: wifiCfg
        )
    }
}

private struct GitHubContentGetResponse: Decodable {
    let sha: String
    let content: String
}

private struct GitHubContentPutRequest: Encodable {
    let message: String
    let content: String
    let sha: String?
}

public final class GitHubCrossDeviceSyncClient: Sendable {
    private let session: URLSession
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    public init(session: URLSession = .shared) {
        self.session = session
    }

    public func syncSnapshot(
        repoSpec: String,
        token: String,
        subfolder: String,
        localSnapshot: KomnibusSyncSnapshot
    ) async throws -> KomnibusSyncSnapshot {
        let trimmedRepo = repoSpec.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = trimmedRepo.split(separator: "/")
        guard parts.count == 2 else {
            throw NSError(domain: "Komnibus", code: 10, userInfo: [NSLocalizedDescriptionKey: "Repo must be formatted as owner/repo."])
        }
        let cleanToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanToken.isEmpty else {
            throw NSError(domain: "Komnibus", code: 11, userInfo: [NSLocalizedDescriptionKey: "GitHub token is missing."])
        }
        let cleanSubfolder = subfolder.trimmingCharacters(in: CharacterSet(charactersIn: "/ "))
        let path = cleanSubfolder.isEmpty ? "komnibus-sync.json" : "\(cleanSubfolder)/komnibus-sync.json"
        guard let url = URL(string: "https://api.github.com/repos/\(parts[0])/\(parts[1])/contents/\(path)") else {
            throw URLError(.badURL)
        }

        // 1. GET existing snapshot
        var getReq = URLRequest(url: url)
        getReq.httpMethod = "GET"
        getReq.setValue("Bearer \(cleanToken)", forHTTPHeaderField: "Authorization")
        getReq.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        getReq.setValue("Komnibus-iOS", forHTTPHeaderField: "User-Agent")

        let (getData, getResp) = try await session.data(for: getReq)
        guard let httpGet = getResp as? HTTPURLResponse else {
            throw URLError(.badServerResponse)
        }

        var remoteSha: String?
        var remoteSnap: KomnibusSyncSnapshot?
        if httpGet.statusCode == 200 {
            let meta = try decoder.decode(GitHubContentGetResponse.self, from: getData)
            remoteSha = meta.sha
            let cleanedB64 = meta.content.replacingOccurrences(of: "\n", with: "")
            if let decodedBytes = Data(base64Encoded: cleanedB64),
               let parsed = try? decoder.decode(KomnibusSyncSnapshot.self, from: decodedBytes) {
                remoteSnap = parsed
            }
        } else if httpGet.statusCode == 401 || httpGet.statusCode == 403 {
            throw NSError(domain: "Komnibus", code: httpGet.statusCode, userInfo: [NSLocalizedDescriptionKey: "GitHub token expired or lacks Contents read/write permission."])
        } else if httpGet.statusCode != 404 {
            throw NSError(domain: "Komnibus", code: httpGet.statusCode, userInfo: [NSLocalizedDescriptionKey: "GitHub GET failed (HTTP \(httpGet.statusCode))."])
        }

        // 2. Merge local & remote, then seal party tokens for upload
        var merged = remoteSnap.map { SyncMergeEngine.merge(localSnapshot, $0) } ?? localSnapshot
        var sealedTokens = merged.encryptedPartyTokens
        for party in merged.notesParties where !party.githubToken.isEmpty {
            if let env = SyncSecretCrypto.sealPartyToken(party.githubToken, githubSyncToken: cleanToken) {
                sealedTokens[party.partyId] = env
            }
        }
        // Attempt to unseal any missing party tokens from the remote snapshot
        var restoredParties = merged.notesParties
        for idx in restoredParties.indices where restoredParties[idx].githubToken.isEmpty {
            if let env = sealedTokens[restoredParties[idx].partyId],
               let unsealed = SyncSecretCrypto.unsealPartyToken(env, githubSyncToken: cleanToken) {
                restoredParties[idx].githubToken = unsealed
            }
        }
        merged.notesParties = restoredParties
        merged.encryptedPartyTokens = sealedTokens

        // 3. PUT sanitized snapshot back to GitHub
        let uploadSnap = merged.sanitizedForRemoteSync()
        let uploadBytes = try encoder.encode(uploadSnap)
        let putBody = GitHubContentPutRequest(
            message: "Sync Komnibus library snapshot",
            content: uploadBytes.base64EncodedString(),
            sha: remoteSha
        )
        var putReq = URLRequest(url: url)
        putReq.httpMethod = "PUT"
        putReq.setValue("Bearer \(cleanToken)", forHTTPHeaderField: "Authorization")
        putReq.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        putReq.setValue("application/json", forHTTPHeaderField: "Content-Type")
        putReq.setValue("Komnibus-iOS", forHTTPHeaderField: "User-Agent")
        putReq.httpBody = try encoder.encode(putBody)

        let (_, putResp) = try await session.data(for: putReq)
        guard let httpPut = putResp as? HTTPURLResponse, (200..<300).contains(httpPut.statusCode) else {
            let code = (putResp as? HTTPURLResponse)?.statusCode ?? -1
            throw NSError(domain: "Komnibus", code: code, userInfo: [NSLocalizedDescriptionKey: "GitHub PUT failed (HTTP \(code))."])
        }
        return merged
    }
}
