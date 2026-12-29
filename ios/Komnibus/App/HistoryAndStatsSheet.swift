import SwiftUI

public struct HistoryAndStatsSheet: View {
    public let palette: KomnibusPaletteSpec
    @Environment(\.dismiss) private var dismiss

    @State private var works: [Work] = []
    @State private var entries: [Entry] = []

    public init(palette: KomnibusPaletteSpec) {
        self.palette = palette
    }

    private var issuesReadCount: Int {
        entries.filter(\.isRead).count
    }

    private var totalPagesRead: Int {
        entries.reduce(0) { sum, entry in
            if entry.isRead {
                return sum + max(entry.pageCount, entry.lastPageRead + 1)
            }
            return sum + max(0, entry.lastPageRead)
        }
    }

    private var recentEntries: [Entry] {
        entries
            .filter { $0.lastPageRead > 0 || $0.isRead }
            .sorted { $0.updatedAtEpochMs > $1.updatedAtEpochMs }
            .prefix(20)
            .map { $0 }
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                palette.background.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        HStack(spacing: 12) {
                            statCard(title: "SERIES", value: "\(works.count)", icon: "books.vertical.fill")
                            statCard(title: "ISSUES READ", value: "\(issuesReadCount)", icon: "checkmark.seal.fill")
                            statCard(title: "PAGES READ", value: "\(totalPagesRead)", icon: "doc.text.fill")
                        }

                        KomnibusSectionHeader(title: "Recent Reading History", palette: palette, style: .comicHero)

                        if recentEntries.isEmpty {
                            Text("Start reading a comic to track your history and stats.")
                                .font(.subheadline)
                                .foregroundStyle(palette.onSurfaceVariant)
                                .padding(.vertical, 12)
                        } else {
                            ForEach(recentEntries) { entry in
                                let workTitle = works.first(where: { $0.id == entry.workId })?.title ?? entry.title
                                HStack(spacing: 12) {
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(workTitle)
                                            .font(.subheadline.bold())
                                            .foregroundStyle(palette.onBackground)
                                        Text(entry.title)
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Spacer()
                                    VStack(alignment: .trailing, spacing: 2) {
                                        Text(entry.isRead ? "COMPLETED" : "P. \(entry.lastPageRead + 1)")
                                            .font(.system(size: 10, weight: .black))
                                            .foregroundStyle(palette.secondary)
                                        let dt = Date(timeIntervalSince1970: TimeInterval(entry.updatedAtEpochMs) / 1000.0)
                                        Text(dt.formatted(date: .abbreviated, time: .shortened))
                                            .font(.caption2)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                }
                                .padding(12)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.outline, lineWidth: 1))
                            }
                        }
                    }
                    .padding(18)
                }
            }
            .navigationTitle("History & Stats")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                works = (try? AppDatabase.shared.fetchAllWorks()) ?? []
                entries = (try? AppDatabase.shared.fetchAllEntries()) ?? []
            }
        }
        .preferredColorScheme(palette.isDark ? .dark : .light)
    }

    private func statCard(title: String, value: String, icon: String) -> some View {
        VStack(spacing: 6) {
            Image(systemName: icon)
                .font(.title3)
                .foregroundStyle(palette.secondary)
            Text(value)
                .font(.title2.black())
                .foregroundStyle(palette.onBackground)
            Text(title)
                .font(.system(size: 9, weight: .black))
                .tracking(0.6)
                .foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 14)
        .background(palette.surface, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.primary.opacity(0.55), lineWidth: 1.2))
    }
}

private extension Font {
    func black() -> Font {
        self.weight(.black)
    }
}
