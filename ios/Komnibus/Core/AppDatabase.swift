import Foundation
import GRDB

public final class AppDatabase: @unchecked Sendable {
    public static let shared: AppDatabase = {
        do {
            let folder = try FileManager.default
                .url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
                .appendingPathComponent("Komnibus", isDirectory: true)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let dbUrl = folder.appendingPathComponent("komnibus.sqlite")
            return try AppDatabase(path: dbUrl.path)
        } catch {
            fatalError("Failed to initialize Komnibus database: \(error)")
        }
    }()

    public let dbQueue: DatabaseQueue

    public init(path: String) throws {
        self.dbQueue = try DatabaseQueue(path: path)
        try migrator.migrate(dbQueue)
    }

    public init(inMemory: Bool = true) throws {
        self.dbQueue = try DatabaseQueue()
        try migrator.migrate(dbQueue)
    }

    private var migrator: DatabaseMigrator {
        var m = DatabaseMigrator()
        m.registerMigration("v1_initial") { db in
            try db.create(table: "works") { t in
                t.column("id", .text).primaryKey()
                t.column("payload", .blob).notNull()
            }
            try db.create(table: "entries") { t in
                t.column("id", .text).primaryKey()
                t.column("workId", .text).notNull().indexed()
                t.column("payload", .blob).notNull()
            }
            try db.create(table: "page_notes") { t in
                t.column("id", .text).primaryKey()
                t.column("canonicalIssueKey", .text).notNull().indexed()
                t.column("payload", .blob).notNull()
            }
            try db.create(table: "note_replies") { t in
                t.column("id", .text).primaryKey()
                t.column("noteId", .text).notNull().indexed()
                t.column("payload", .blob).notNull()
            }
            try db.create(table: "notes_parties") { t in
                t.column("partyId", .text).primaryKey()
                t.column("payload", .blob).notNull()
            }
        }
        return m
    }

    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    public func upsertWork(_ work: Work) throws {
        let data = try encoder.encode(work)
        try dbQueue.write { db in
            try db.execute(
                sql: "INSERT OR REPLACE INTO works (id, payload) VALUES (?, ?)",
                arguments: [work.id, data]
            )
        }
    }

    public func fetchAllWorks() throws -> [Work] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM works")
            return blobs.compactMap { try? decoder.decode(Work.self, from: $0) }
        }
    }

    public func upsertEntry(_ entry: Entry) throws {
        let data = try encoder.encode(entry)
        try dbQueue.write { db in
            try db.execute(
                sql: "INSERT OR REPLACE INTO entries (id, workId, payload) VALUES (?, ?, ?)",
                arguments: [entry.id, entry.workId, data]
            )
        }
    }

    public func fetchEntries(forWorkId workId: String) throws -> [Entry] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM entries WHERE workId = ?", arguments: [workId])
            return blobs.compactMap { try? decoder.decode(Entry.self, from: $0) }.sorted { $0.number < $1.number }
        }
    }

    public func fetchAllEntries() throws -> [Entry] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM entries")
            return blobs.compactMap { try? decoder.decode(Entry.self, from: $0) }
        }
    }

    public func upsertNote(_ note: PageNote) throws {
        let data = try encoder.encode(note)
        try dbQueue.write { db in
            try db.execute(
                sql: "INSERT OR REPLACE INTO page_notes (id, canonicalIssueKey, payload) VALUES (?, ?, ?)",
                arguments: [note.id, note.canonicalIssueKey, data]
            )
        }
    }

    public func fetchNotes(canonicalIssueKey: String) throws -> [PageNote] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(
                db,
                sql: "SELECT payload FROM page_notes WHERE canonicalIssueKey = ?",
                arguments: [canonicalIssueKey]
            )
            return blobs
                .compactMap { try? decoder.decode(PageNote.self, from: $0) }
                .filter { $0.deletedAtEpochMs == nil }
        }
    }

    public func fetchAllNotes() throws -> [PageNote] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM page_notes")
            return blobs.compactMap { try? decoder.decode(PageNote.self, from: $0) }
        }
    }

    public func upsertReply(_ reply: NoteReply) throws {
        let data = try encoder.encode(reply)
        try dbQueue.write { db in
            try db.execute(
                sql: "INSERT OR REPLACE INTO note_replies (id, noteId, payload) VALUES (?, ?, ?)",
                arguments: [reply.id, reply.noteId, data]
            )
        }
    }

    public func fetchReplies(noteId: String) throws -> [NoteReply] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM note_replies WHERE noteId = ?", arguments: [noteId])
            return blobs
                .compactMap { try? decoder.decode(NoteReply.self, from: $0) }
                .sorted { $0.createdAtEpochMs < $1.createdAtEpochMs }
        }
    }

    public func fetchAllReplies() throws -> [NoteReply] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM note_replies")
            return blobs.compactMap { try? decoder.decode(NoteReply.self, from: $0) }
        }
    }

    public func upsertParty(_ party: NotesPartyMembership) throws {
        let data = try encoder.encode(party)
        try dbQueue.write { db in
            try db.execute(
                sql: "INSERT OR REPLACE INTO notes_parties (partyId, payload) VALUES (?, ?)",
                arguments: [party.partyId, data]
            )
        }
    }

    public func fetchActiveParty() throws -> NotesPartyMembership? {
        try dbQueue.read { db in
            guard let blob = try Data.fetchOne(db, sql: "SELECT payload FROM notes_parties LIMIT 1") else { return nil }
            return try? decoder.decode(NotesPartyMembership.self, from: blob)
        }
    }

    public func fetchAllParties() throws -> [NotesPartyMembership] {
        try dbQueue.read { db in
            let blobs = try Data.fetchAll(db, sql: "SELECT payload FROM notes_parties")
            return blobs.compactMap { try? decoder.decode(NotesPartyMembership.self, from: $0) }
        }
    }

    public func deleteParty(partyId: String) throws {
        try dbQueue.write { db in
            try db.execute(sql: "DELETE FROM notes_parties WHERE partyId = ?", arguments: [partyId])
        }
    }
}
