import Foundation

public enum ComicFormat: String, Codable, CaseIterable, Sendable {
    case westernComic = "WESTERN_COMIC"
    case manga = "MANGA"
    case webtoon = "WEBTOON"
}

public enum EntryType: String, Codable, CaseIterable, Sendable {
    case issue = "ISSUE"
    case chapter = "CHAPTER"
    case volume = "VOLUME"
    case omnibus = "OMNIBUS"
}

public enum ReadingStatus: String, Codable, CaseIterable, Sendable {
    case none = "NONE"
    case reading = "READING"
    case completed = "COMPLETED"
    case planToRead = "PLAN_TO_READ"
    case onHold = "ON_HOLD"
    case dropped = "DROPPED"
}

public enum ReadingMode: String, Codable, CaseIterable, Sendable {
    case singlePageLtr = "SINGLE_PAGE_LTR"
    case singlePageRtl = "SINGLE_PAGE_RTL"
    case twoPageSpreadLtr = "TWO_PAGE_SPREAD_LTR"
    case twoPageSpreadRtl = "TWO_PAGE_SPREAD_RTL"
    case webtoonVertical = "WEBTOON_VERTICAL"
    case smartPanelLtr = "SMART_PANEL_LTR"
    case smartPanelRtl = "SMART_PANEL_RTL"

    public var isRtl: Bool {
        self == .singlePageRtl || self == .twoPageSpreadRtl || self == .smartPanelRtl
    }

    public var isVertical: Bool {
        self == .webtoonVertical
    }

    public var isSmartPanel: Bool {
        self == .smartPanelLtr || self == .smartPanelRtl
    }

    public var displayName: String {
        switch self {
        case .singlePageLtr: return "Single Page (LTR)"
        case .singlePageRtl: return "Manga (RTL)"
        case .twoPageSpreadLtr: return "Two-Page Spread (LTR)"
        case .twoPageSpreadRtl: return "Two-Page Spread (RTL)"
        case .webtoonVertical: return "Webtoon Vertical"
        case .smartPanelLtr: return "Smart Panel (LTR)"
        case .smartPanelRtl: return "Smart Panel (RTL)"
        }
    }
}

public enum StickyNoteVisibilityMode: String, Codable, CaseIterable, Sendable {
    case fullStickies = "FULL_STICKIES"
    case pinsOnly = "PINS_ONLY"
    case hidden = "HIDDEN"
}

public struct Work: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var sourceId: String
    public var externalKey: String
    public var title: String
    public var format: ComicFormat
    public var coverUrl: String?
    public var publisher: String?
    public var year: Int?
    public var synopsis: String?
    public var inLibrary: Bool
    public var localBookmarkData: Data?

    public init(
        id: String = UUID().uuidString,
        sourceId: String = "local",
        externalKey: String = "",
        title: String,
        format: ComicFormat = .westernComic,
        coverUrl: String? = nil,
        publisher: String? = nil,
        year: Int? = nil,
        synopsis: String? = nil,
        inLibrary: Bool = true,
        localBookmarkData: Data? = nil
    ) {
        self.id = id
        self.sourceId = sourceId
        self.externalKey = externalKey
        self.title = title
        self.format = format
        self.coverUrl = coverUrl
        self.publisher = publisher
        self.year = year
        self.synopsis = synopsis
        self.inLibrary = inLibrary
        self.localBookmarkData = localBookmarkData
    }
}

public struct Entry: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var workId: String
    public var externalKey: String
    public var title: String
    public var number: Float
    public var type: EntryType
    public var pageCount: Int
    public var lastPageRead: Int
    public var isRead: Bool
    public var updatedAtEpochMs: Int64
    public var localBookmarkData: Data?

    public init(
        id: String = UUID().uuidString,
        workId: String,
        externalKey: String = "",
        title: String,
        number: Float = 1,
        type: EntryType = .issue,
        pageCount: Int = 0,
        lastPageRead: Int = 0,
        isRead: Bool = false,
        updatedAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        localBookmarkData: Data? = nil
    ) {
        self.id = id
        self.workId = workId
        self.externalKey = externalKey
        self.title = title
        self.number = number
        self.type = type
        self.pageCount = pageCount
        self.lastPageRead = lastPageRead
        self.isRead = isRead
        self.updatedAtEpochMs = updatedAtEpochMs
        self.localBookmarkData = localBookmarkData
    }
}

public struct InkPoint: Codable, Hashable, Sendable {
    public var x: Float
    public var y: Float

    public init(x: Float, y: Float) {
        self.x = x
        self.y = y
    }
}

public struct InkStroke: Codable, Hashable, Sendable {
    public var colorHex: Int64
    public var widthNorm: Float
    public var points: [InkPoint]

    public init(colorHex: Int64 = 0xFF1E293B, widthNorm: Float = 0.014, points: [InkPoint] = []) {
        self.colorHex = colorHex
        self.widthNorm = widthNorm
        self.points = points
    }
}

public struct PageNote: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var partyId: String
    public var comicSlug: String
    public var canonicalIssueKey: String
    public var fileFingerprint: String?
    public var seriesTitle: String
    public var issueLabel: String
    public var pageIndex: Int
    public var xNorm: Float
    public var yNorm: Float
    public var widthNorm: Float
    public var pageVisualHash: Int64?
    public var patchVisualHash: Int64?
    public var authorId: String
    public var authorName: String
    public var authorColorHex: Int64
    public var body: String
    public var inkStrokes: [InkStroke]
    public var createdAtEpochMs: Int64
    public var updatedAtEpochMs: Int64
    public var deletedAtEpochMs: Int64?

    public init(
        id: String = UUID().uuidString,
        partyId: String = "local-party",
        comicSlug: String,
        canonicalIssueKey: String,
        fileFingerprint: String? = nil,
        seriesTitle: String,
        issueLabel: String,
        pageIndex: Int,
        xNorm: Float,
        yNorm: Float,
        widthNorm: Float = 0.44,
        pageVisualHash: Int64? = nil,
        patchVisualHash: Int64? = nil,
        authorId: String,
        authorName: String,
        authorColorHex: Int64 = 0xFFD92626,
        body: String = "",
        inkStrokes: [InkStroke] = [],
        createdAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        updatedAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        deletedAtEpochMs: Int64? = nil
    ) {
        self.id = id
        self.partyId = partyId
        self.comicSlug = comicSlug
        self.canonicalIssueKey = canonicalIssueKey
        self.fileFingerprint = fileFingerprint
        self.seriesTitle = seriesTitle
        self.issueLabel = issueLabel
        self.pageIndex = pageIndex
        self.xNorm = xNorm
        self.yNorm = yNorm
        self.widthNorm = widthNorm
        self.pageVisualHash = pageVisualHash
        self.patchVisualHash = patchVisualHash
        self.authorId = authorId
        self.authorName = authorName
        self.authorColorHex = authorColorHex
        self.body = body
        self.inkStrokes = inkStrokes
        self.createdAtEpochMs = createdAtEpochMs
        self.updatedAtEpochMs = updatedAtEpochMs
        self.deletedAtEpochMs = deletedAtEpochMs
    }
}

public struct NoteReply: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var noteId: String
    public var authorId: String
    public var authorName: String
    public var authorColorHex: Int64
    public var body: String
    public var createdAtEpochMs: Int64

    public init(
        id: String = UUID().uuidString,
        noteId: String,
        authorId: String,
        authorName: String,
        authorColorHex: Int64 = 0xFFD92626,
        body: String,
        createdAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.id = id
        self.noteId = noteId
        self.authorId = authorId
        self.authorName = authorName
        self.authorColorHex = authorColorHex
        self.body = body
        self.createdAtEpochMs = createdAtEpochMs
    }
}

public struct NotesPartyMembership: Codable, Identifiable, Hashable, Sendable {
    public var id: String { partyId }
    public var partyId: String
    public var partyName: String
    public var repoOwner: String
    public var repoName: String
    public var githubToken: String
    public var authorId: String
    public var displayName: String
    public var pinColorHex: Int64
    public var createdAtEpochMs: Int64
    public var rejoinCode: String

    public init(
        partyId: String = UUID().uuidString,
        partyName: String,
        repoOwner: String,
        repoName: String,
        githubToken: String,
        authorId: String = UUID().uuidString,
        displayName: String = "Reader",
        pinColorHex: Int64 = 0xFFD92626,
        createdAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        rejoinCode: String = ""
    ) {
        self.partyId = partyId
        self.partyName = partyName
        self.repoOwner = repoOwner
        self.repoName = repoName
        self.githubToken = githubToken
        self.authorId = authorId
        self.displayName = displayName
        self.pinColorHex = pinColorHex
        self.createdAtEpochMs = createdAtEpochMs
        self.rejoinCode = rejoinCode
    }
}

public struct SyncedGitHubSyncConfig: Codable, Hashable, Sendable {
    public var repo: String
    public var token: String
    public var subfolder: String
    public var autoEnabled: Bool

    public init(repo: String, token: String, subfolder: String = "komnibus-sync", autoEnabled: Bool = false) {
        self.repo = repo
        self.token = token
        self.subfolder = subfolder
        self.autoEnabled = autoEnabled
    }
}

public struct KomnibusSyncSnapshot: Codable, Hashable, Sendable {
    public var schemaVersion: Int
    public var exportedAtEpochMs: Int64
    public var works: [Work]
    public var entries: [Entry]
    public var customShelves: [String]
    public var workShelves: [String: [String]]
    public var workReadingStatuses: [String: ReadingStatus]
    public var pageBookmarks: [String: [Int]]
    public var notesParties: [NotesPartyMembership]
    public var pageNotes: [PageNote]
    public var noteReplies: [NoteReply]
    public var encryptedPartyTokens: [String: String]
    public var localWifiGitHubSyncConfig: SyncedGitHubSyncConfig?

    public init(
        schemaVersion: Int = 2,
        exportedAtEpochMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        works: [Work] = [],
        entries: [Entry] = [],
        customShelves: [String] = [],
        workShelves: [String: [String]] = [:],
        workReadingStatuses: [String: ReadingStatus] = [:],
        pageBookmarks: [String: [Int]] = [:],
        notesParties: [NotesPartyMembership] = [],
        pageNotes: [PageNote] = [],
        noteReplies: [NoteReply] = [],
        encryptedPartyTokens: [String: String] = [:],
        localWifiGitHubSyncConfig: SyncedGitHubSyncConfig? = nil
    ) {
        self.schemaVersion = schemaVersion
        self.exportedAtEpochMs = exportedAtEpochMs
        self.works = works
        self.entries = entries
        self.customShelves = customShelves
        self.workShelves = workShelves
        self.workReadingStatuses = workReadingStatuses
        self.pageBookmarks = pageBookmarks
        self.notesParties = notesParties
        self.pageNotes = pageNotes
        self.noteReplies = noteReplies
        self.encryptedPartyTokens = encryptedPartyTokens
        self.localWifiGitHubSyncConfig = localWifiGitHubSyncConfig
    }

    public func sanitizedForRemoteSync() -> KomnibusSyncSnapshot {
        var copy = self
        copy.notesParties = notesParties.map { party in
            var stripped = party
            stripped.githubToken = ""
            return stripped
        }
        copy.localWifiGitHubSyncConfig = nil
        return copy
    }
}
