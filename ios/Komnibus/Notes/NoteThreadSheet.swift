import SwiftUI

public struct NoteThreadSheet: View {
    public let note: PageNote
    public let palette: KomnibusPaletteSpec
    public var onUpdated: () -> Void = {}

    @Environment(\.dismiss) private var dismiss
    @State private var replies: [NoteReply] = []
    @State private var replyText = ""
    @State private var editedBody = ""
    @State private var isEditing = false

    public init(note: PageNote, palette: KomnibusPaletteSpec, onUpdated: @escaping () -> Void = {}) {
        self.note = note
        self.palette = palette
        self.onUpdated = onUpdated
    }

    private var activeParty: NotesPartyMembership? {
        try? AppDatabase.shared.fetchActiveParty()
    }

    private var myAuthorId: String {
        activeParty?.authorId ?? "local-reader"
    }

    private var isMine: Bool {
        note.authorId == myAuthorId
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                palette.background.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        // Original sticky note card
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Circle()
                                    .fill(Color(hex: UInt32(truncatingIfNeeded: note.authorColorHex)))
                                    .frame(width: 10, height: 10)
                                Text(note.authorName)
                                    .font(.caption.bold())
                                    .foregroundStyle(palette.onBackground)
                                Spacer()
                                Text("PAGE \(note.pageIndex + 1)")
                                    .font(.system(size: 10, weight: .black))
                                    .foregroundStyle(palette.secondary)
                            }

                            if isEditing {
                                TextField("Edit note…", text: $editedBody, axis: .vertical)
                                    .padding(10)
                                    .background(palette.elevated, in: RoundedRectangle(cornerRadius: 8))
                                    .foregroundStyle(palette.onBackground)
                                HStack {
                                    Button("Cancel") { isEditing = false }
                                        .font(.caption)
                                    Spacer()
                                    Button("Save") {
                                        var updated = note
                                        updated.body = editedBody.trimmingCharacters(in: .whitespacesAndNewlines)
                                        updated.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
                                        try? AppDatabase.shared.upsertNote(updated)
                                        isEditing = false
                                        onUpdated()
                                        dismiss()
                                    }
                                    .font(.caption.bold())
                                }
                            } else if !note.body.isEmpty {
                                Text(note.body)
                                    .font(.body)
                                    .foregroundStyle(palette.onBackground)
                            }

                            if !note.inkStrokes.isEmpty {
                                InkStrokesPreview(strokes: note.inkStrokes)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 150)
                                    .background(Color.yellow.opacity(0.18), in: RoundedRectangle(cornerRadius: 10))
                            }

                            if isMine && !isEditing {
                                HStack(spacing: 16) {
                                    Button("Edit") {
                                        editedBody = note.body
                                        isEditing = true
                                    }
                                    .font(.caption.bold())
                                    .foregroundStyle(palette.secondary)

                                    Button("Delete", role: .destructive) {
                                        var deleted = note
                                        deleted.deletedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
                                        deleted.updatedAtEpochMs = deleted.deletedAtEpochMs ?? note.updatedAtEpochMs
                                        try? AppDatabase.shared.upsertNote(deleted)
                                        onUpdated()
                                        dismiss()
                                    }
                                    .font(.caption.bold())
                                }
                                .padding(.top, 4)
                            }
                        }
                        .padding(14)
                        .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.primary.opacity(0.5), lineWidth: 1.2))

                        // Replies
                        Text("REPLIES (\(replies.count))")
                            .font(.system(size: 11, weight: .black))
                            .tracking(0.8)
                            .foregroundStyle(palette.onSurfaceVariant)

                        ForEach(replies) { reply in
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Circle()
                                        .fill(Color(hex: UInt32(truncatingIfNeeded: reply.authorColorHex)))
                                        .frame(width: 8, height: 8)
                                    Text(reply.authorName)
                                        .font(.caption.bold())
                                        .foregroundStyle(palette.onBackground)
                                    Spacer()
                                }
                                Text(reply.body)
                                    .font(.subheadline)
                                    .foregroundStyle(palette.onBackground)
                            }
                            .padding(12)
                            .background(palette.elevated, in: RoundedRectangle(cornerRadius: 10))
                        }

                        // Reply input
                        HStack(spacing: 8) {
                            TextField("Add a reply…", text: $replyText)
                                .padding(10)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.outline, lineWidth: 1))
                                .foregroundStyle(palette.onBackground)
                            Button {
                                sendReply()
                            } label: {
                                Image(systemName: "paperplane.fill")
                                    .foregroundStyle(palette.onPrimary)
                                    .padding(10)
                                    .background(palette.primary, in: Circle())
                            }
                            .buttonStyle(.plain)
                            .disabled(replyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                    }
                    .padding(18)
                }
            }
            .navigationTitle("Sticky Note Thread")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                replies = (try? AppDatabase.shared.fetchReplies(noteId: note.id)) ?? []
            }
        }
        .preferredColorScheme(palette.isDark ? .dark : .light)
    }

    private func sendReply() {
        let body = replyText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !body.isEmpty else { return }
        let reply = NoteReply(
            noteId: note.id,
            authorId: myAuthorId,
            authorName: activeParty?.displayName ?? "You",
            authorColorHex: activeParty?.pinColorHex ?? 0xFFD92626,
            body: body
        )
        try? AppDatabase.shared.upsertReply(reply)
        replies.append(reply)
        replyText = ""
        onUpdated()
    }
}
