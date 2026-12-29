import Foundation
import UserNotifications

public struct PartnerProgressRecord: Codable, Identifiable, Hashable, Sendable {
    public var id: String { "\(authorId)_\(comicSlug)" }
    public var authorId: String
    public var authorName: String
    public var authorColorHex: Int64
    public var comicSlug: String
    public var seriesTitle: String
    public var issueLabel: String
    public var lastPageRead: Int
    public var pageCount: Int
    public var updatedAtEpochMs: Int64

    public init(
        authorId: String,
        authorName: String,
        authorColorHex: Int64 = 0xFF38BDF8,
        comicSlug: String,
        seriesTitle: String,
        issueLabel: String,
        lastPageRead: Int,
        pageCount: Int,
        updatedAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.authorId = authorId
        self.authorName = authorName
        self.authorColorHex = authorColorHex
        self.comicSlug = comicSlug
        self.seriesTitle = seriesTitle
        self.issueLabel = issueLabel
        self.lastPageRead = lastPageRead
        self.pageCount = pageCount
        self.updatedAtEpochMs = updatedAtEpochMs
    }
}

public struct AuthorNotesBundle: Codable, Sendable {
    public var authorId: String
    public var comicSlug: String
    public var notes: [PageNote]
    public var replies: [NoteReply]
    public var updatedAtEpochMs: Int64
}

public struct PartnerProgressBundle: Codable, Sendable {
    public var authorId: String
    public var authorName: String
    public var items: [PartnerProgressRecord]
    public var updatedAtEpochMs: Int64
}

public struct PartySyncResult: Sendable {
    public let notesSynced: Int
    public let newPartnerNotes: Int
    public let partnerProgress: [PartnerProgressRecord]
}

private struct GitHubTreeResponse: Decodable {
    struct Entry: Decodable {
        let path: String
        let type: String
        let sha: String
    }
    let tree: [Entry]
}

private struct GitHubBlobContent: Decodable {
    let sha: String
    let content: String
}

private struct GitHubPutFileBody: Encodable {
    let message: String
    let content: String
    let sha: String?
}

/// Syncs Notes Party notes, replies, and partner reading progress directly against the
/// party's GitHub repo using the exact same file layout as Android `GitHubNotesTransport`:
///  - `comics/<slug>/author_<authorId>.json`
///  - `party/progress/author_<authorId>.json`
public final class GitHubNotesTransport: Sendable {
    public static let shared = GitHubNotesTransport()

    private let session: URLSession
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    public init(session: URLSession = .shared) {
        self.session = session
    }

    public func syncActiveParty(
        db: AppDatabase = .shared,
        alertsEnabled: Bool = true
    ) async throws -> PartySyncResult {
        guard let party = try db.fetchActiveParty() else {
            return PartySyncResult(notesSynced: 0, newPartnerNotes: 0, partnerProgress: [])
        }
        let token = party.githubToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !token.isEmpty else {
            throw NSError(domain: "Komnibus", code: 401, userInfo: [NSLocalizedDescriptionKey: "Notes Party GitHub token is missing."])
        }

        let existingIds = Set(((try? db.fetchAllNotes()) ?? []).map(\.id))
        var newPartnerCount = 0
        var partnerProgress: [PartnerProgressRecord] = []

        // 1. Fetch repo tree to discover partner note bundles & progress files
        let treeEntries = try await fetchTree(party: party, token: token)
        for entry in treeEntries where entry.type == "blob" {
            if entry.path.hasPrefix("comics/") && entry.path.hasSuffix(".json") && entry.path.contains("/author_") {
                if let raw = try await getRawFile(party: party, token: token, path: entry.path)?.0,
                   let bundle = try? decoder.decode(AuthorNotesBundle.self, from: raw) {
                    for note in bundle.notes {
                        if note.authorId != party.authorId && !existingIds.contains(note.id) && note.deletedAtEpochMs == nil {
                            newPartnerCount += 1
                        }
                        try? db.upsertNote(note)
                    }
                    for reply in bundle.replies {
                        try? db.upsertReply(reply)
                    }
                }
            } else if entry.path.hasPrefix("party/progress/author_") && entry.path.hasSuffix(".json") {
                if let raw = try await getRawFile(party: party, token: token, path: entry.path)?.0,
                   let bundle = try? decoder.decode(PartnerProgressBundle.self, from: raw),
                   bundle.authorId != party.authorId {
                    partnerProgress.append(contentsOf: bundle.items)
                }
            }
        }

        // 2. Push this author's own note bundles grouped by comicSlug
        let allNotes = (try? db.fetchAllNotes()) ?? []
        let allReplies = (try? db.fetchAllReplies()) ?? []
        let myNotesBySlug = Dictionary(grouping: allNotes.filter { $0.authorId == party.authorId }, by: \.comicSlug)
        for (slug, notes) in myNotesBySlug where !slug.isEmpty {
            let noteIds = Set(notes.map(\.id))
            let relatedReplies = allReplies.filter { noteIds.contains($0.noteId) }
            let bundle = AuthorNotesBundle(
                authorId: party.authorId,
                comicSlug: slug,
                notes: notes,
                replies: relatedReplies,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
            let path = "comics/\(slug)/author_\(party.authorId).json"
            let data = try encoder.encode(bundle)
            try await putFile(party: party, token: token, path: path, data: data, message: "Update notes for \(slug)")
        }

        // 3. Push this author's reading progress
        let works = (try? db.fetchAllWorks()) ?? []
        let entries = (try? db.fetchAllEntries()) ?? []
        let progressItems: [PartnerProgressRecord] = entries.compactMap { e in
            guard e.lastPageRead > 0 || e.isRead else { return nil }
            let work = works.first { $0.id == e.workId }
            return PartnerProgressRecord(
                authorId: party.authorId,
                authorName: party.displayName,
                authorColorHex: party.pinColorHex,
                comicSlug: e.workId,
                seriesTitle: work?.title ?? e.title,
                issueLabel: e.title,
                lastPageRead: e.lastPageRead,
                pageCount: e.pageCount,
                updatedAtEpochMs: e.updatedAtEpochMs
            )
        }
        if !progressItems.isEmpty {
            let progBundle = PartnerProgressBundle(
                authorId: party.authorId,
                authorName: party.displayName,
                items: progressItems,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
            let progData = try encoder.encode(progBundle)
            try await putFile(
                party: party,
                token: token,
                path: "party/progress/author_\(party.authorId).json",
                data: progData,
                message: "Update reading progress"
            )
        }

        if alertsEnabled && newPartnerCount > 0 {
            postSpoilerFreeAlert(count: newPartnerCount, partyName: party.partyName)
        }

        return PartySyncResult(
            notesSynced: allNotes.count,
            newPartnerNotes: newPartnerCount,
            partnerProgress: partnerProgress.sorted { $0.updatedAtEpochMs > $1.updatedAtEpochMs }
        )
    }

    private func postSpoilerFreeAlert(count: Int, partyName: String) {
        let content = UNMutableNotificationContent()
        content.title = partyName
        content.body = count == 1
            ? "New sticky note waiting in your comic."
            : "\(count) new sticky notes waiting in your comics."
        content.sound = .default
        let req = UNNotificationRequest(
            identifier: "komnibus-party-\(UUID().uuidString)",
            content: content,
            trigger: nil
        )
        UNUserNotificationCenter.current().add(req, withCompletionHandler: nil)
    }

    private func fetchTree(party: NotesPartyMembership, token: String) async throws -> [GitHubTreeResponse.Entry] {
        guard let url = URL(string: "https://api.github.com/repos/\(party.repoOwner)/\(party.repoName)/git/trees/main?recursive=1") else {
            return []
        }
        var req = URLRequest(url: url)
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("Komnibus-iOS", forHTTPHeaderField: "User-Agent")
        let (data, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse else { return [] }
        if http.statusCode == 404 || http.statusCode == 409 { return [] }
        if http.statusCode == 401 || http.statusCode == 403 {
            throw NSError(domain: "Komnibus", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: "GitHub token expired or lacks Contents permission."])
        }
        guard http.statusCode == 200 else { return [] }
        return (try? decoder.decode(GitHubTreeResponse.self, from: data).tree) ?? []
    }

    private func getRawFile(party: NotesPartyMembership, token: String, path: String) async throws -> (Data, String)? {
        guard let url = URL(string: "https://api.github.com/repos/\(party.repoOwner)/\(party.repoName)/contents/\(path)") else {
            return nil
        }
        var req = URLRequest(url: url)
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("Komnibus-iOS", forHTTPHeaderField: "User-Agent")
        let (data, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse, http.statusCode == 200,
              let meta = try? decoder.decode(GitHubBlobContent.self, from: data) else {
            return nil
        }
        let cleaned = meta.content.replacingOccurrences(of: "\n", with: "")
        guard let bytes = Data(base64Encoded: cleaned) else { return nil }
        return (bytes, meta.sha)
    }

    private func putFile(party: NotesPartyMembership, token: String, path: String, data: Data, message: String) async throws {
        guard let url = URL(string: "https://api.github.com/repos/\(party.repoOwner)/\(party.repoName)/contents/\(path)") else {
            return
        }
        let existingSha = try? await getRawFile(party: party, token: token, path: path)?.1
        let body = GitHubPutFileBody(message: message, content: data.base64EncodedString(), sha: existingSha)
        var req = URLRequest(url: url)
        req.httpMethod = "PUT"
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Komnibus-iOS", forHTTPHeaderField: "User-Agent")
        req.httpBody = try encoder.encode(body)
        _ = try? await session.data(for: req)
    }
}
