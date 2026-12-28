import SwiftUI

public struct WorkDetailView: View {
    public let work: Work
    public let palette: KomnibusPaletteSpec
    public var onReadEntry: (Work, Entry, ComicPageSource) -> Void

    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss
    @State private var entries: [Entry] = []

    public init(work: Work, palette: KomnibusPaletteSpec, onReadEntry: @escaping (Work, Entry, ComicPageSource) -> Void) {
        self.work = work
        self.palette = palette
        self.onReadEntry = onReadEntry
    }

    private var currentStatus: ReadingStatus {
        prefs.workReadingStatuses[work.id] ?? .none
    }

    private var currentShelves: [String] {
        prefs.workShelves[work.id] ?? []
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        // Header card
                        KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 14) {
                            HStack(alignment: .top, spacing: 16) {
                                RoundedRectangle(cornerRadius: 10)
                                    .fill(palette.elevated)
                                    .frame(width: 112, height: 164)
                                    .overlay {
                                        Image(systemName: "book.closed.fill")
                                            .font(.largeTitle)
                                            .foregroundStyle(palette.primary)
                                    }
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.primary.opacity(0.6), lineWidth: 1.4))

                                VStack(alignment: .leading, spacing: 8) {
                                    Text(work.format.rawValue.replacingOccurrences(of: "_", with: " "))
                                        .font(.system(size: 10, weight: .black))
                                        .tracking(0.8)
                                        .foregroundStyle(palette.secondary)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 3)
                                        .background(palette.elevated, in: RoundedRectangle(cornerRadius: 4))

                                    Text(work.title)
                                        .font(.title3.bold())
                                        .foregroundStyle(palette.onBackground)

                                    if let pub = work.publisher, !pub.isEmpty {
                                        Text(pub)
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }

                                    Spacer(minLength: 4)

                                    Button {
                                        if let first = entries.first {
                                            openEntry(first)
                                        }
                                    } label: {
                                        Label("Read Now", systemImage: "play.fill")
                                            .font(.subheadline.bold())
                                            .padding(.horizontal, 16)
                                            .padding(.vertical, 9)
                                            .background(palette.primary, in: RoundedRectangle(cornerRadius: 8))
                                            .foregroundStyle(palette.onPrimary)
                                    }
                                    .buttonStyle(.plain)
                                    .disabled(entries.isEmpty)
                                }
                                Spacer()
                            }
                            .padding(14)
                        }

                        // Status picker
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(title: "Reading Status", palette: palette, style: prefs.visualStyle)
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(ReadingStatus.allCases, id: \.self) { st in
                                        let active = currentStatus == st
                                        Button {
                                            var updated = prefs.workReadingStatuses
                                            updated[work.id] = st
                                            prefs.workReadingStatuses = updated
                                        } label: {
                                            Text(st.rawValue.replacingOccurrences(of: "_", with: " "))
                                                .font(.system(size: 10, weight: .black))
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 6)
                                                .background(active ? palette.primary : palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                                .foregroundStyle(active ? palette.onPrimary : palette.onSurfaceVariant)
                                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(active ? palette.secondary : palette.outline, lineWidth: 1))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }

                        // Shelves
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(title: "Shelves", palette: palette, style: prefs.visualStyle)
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(prefs.customShelves, id: \.self) { shelf in
                                        let active = currentShelves.contains(shelf)
                                        Button {
                                            var updated = prefs.workShelves
                                            var list = Set(updated[work.id] ?? [])
                                            if active { list.remove(shelf) } else { list.insert(shelf) }
                                            updated[work.id] = Array(list).sorted()
                                            prefs.workShelves = updated
                                        } label: {
                                            Label(shelf.uppercased(), systemImage: active ? "checkmark.circle.fill" : "plus.circle")
                                                .font(.system(size: 10, weight: .black))
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 6)
                                                .background(active ? palette.secondary : palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                                .foregroundStyle(active ? palette.onSecondary : palette.onSurfaceVariant)
                                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline, lineWidth: 1))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }

                        if let syn = work.synopsis, !syn.isEmpty {
                            VStack(alignment: .leading, spacing: 6) {
                                KomnibusSectionHeader(title: "Synopsis", palette: palette, style: prefs.visualStyle)
                                Text(syn)
                                    .font(.subheadline)
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                        }

                        // Issues / Chapters
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(title: "Issues & Chapters (\(entries.count))", palette: palette, style: prefs.visualStyle)
                            ForEach(entries) { entry in
                                Button {
                                    openEntry(entry)
                                } label: {
                                    KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 10) {
                                        HStack {
                                            VStack(alignment: .leading, spacing: 3) {
                                                Text(entry.title)
                                                    .font(.subheadline.bold())
                                                    .foregroundStyle(entry.isRead ? palette.onSurfaceVariant : palette.onBackground)
                                                if entry.pageCount > 0 {
                                                    Text("Page \(min(entry.lastPageRead + 1, entry.pageCount)) of \(entry.pageCount)")
                                                        .font(.caption2)
                                                        .foregroundStyle(palette.secondary)
                                                }
                                            }
                                            Spacer()
                                            Image(systemName: entry.isRead ? "checkmark.circle.fill" : "chevron.right")
                                                .foregroundStyle(entry.isRead ? palette.secondary : palette.onSurfaceVariant)
                                        }
                                        .padding(12)
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(20)
                }
            }
            .navigationTitle(work.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .onAppear {
                entries = (try? AppDatabase.shared.fetchEntries(forWorkId: work.id)) ?? []
            }
        }
        .preferredColorScheme(palette.isDark ? .dark : .light)
    }

    private func openEntry(_ entry: Entry) {
        guard let bm = entry.localBookmarkData ?? work.localBookmarkData else { return }
        var isStale = false
        guard let url = try? URL(resolvingBookmarkData: bm, options: [], relativeTo: nil, bookmarkDataIsStale: &isStale) else { return }
        _ = url.startAccessingSecurityScopedResource()
        if let source = try? LocalArchivePageSource(url: url) {
            dismiss()
            onReadEntry(work, entry, source)
        }
    }
}
