import SwiftUI

public struct SuwayomiBrowseView: View {
    public let source: SuwayomiSource
    public let client: SuwayomiClient
    public let palette: KomnibusPaletteSpec

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var prefs: PreferencesStore

    private enum Mode: String, CaseIterable {
        case popular = "Popular"
        case latest = "Latest"
        case search = "Search"

        var gqlType: String {
            switch self {
            case .popular: return "POPULAR"
            case .latest: return "LATEST"
            case .search: return "SEARCH"
            }
        }
    }

    @State private var mode: Mode = .popular
    @State private var searchQuery = ""
    @State private var mangas: [SuwayomiManga] = []
    @State private var page = 1
    @State private var hasNextPage = false
    @State private var isLoading = false
    @State private var errorMessage: String?

    private let columns = [
        GridItem(.adaptive(minimum: 132, maximum: 185), spacing: 14)
    ]

    private var availableModes: [Mode] {
        source.supportsLatest ? Mode.allCases : [.popular, .search]
    }

    public init(source: SuwayomiSource, client: SuwayomiClient, palette: KomnibusPaletteSpec) {
        self.source = source
        self.client = client
        self.palette = palette
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)

                VStack(spacing: 12) {
                    HStack(spacing: 8) {
                        ForEach(availableModes, id: \.self) { m in
                            Button {
                                mode = m
                                if m != .search {
                                    Task { await load(reset: true) }
                                }
                            } label: {
                                Text(m.rawValue)
                                    .font(.caption.bold())
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(mode == m ? palette.primary : palette.surface, in: Capsule())
                                    .foregroundStyle(mode == m ? palette.onPrimary : palette.onBackground)
                                    .overlay(Capsule().stroke(palette.outline.opacity(mode == m ? 0 : 0.6), lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    if mode == .search {
                        HStack(spacing: 8) {
                            Image(systemName: "magnifyingglass")
                                .foregroundStyle(palette.onSurfaceVariant)
                            TextField("Search \(source.name)...", text: $searchQuery)
                                .foregroundStyle(palette.onBackground)
                                .onSubmit { Task { await load(reset: true) } }
                            if !searchQuery.isEmpty {
                                Button("Go") { Task { await load(reset: true) } }
                                    .font(.caption.bold())
                                    .foregroundStyle(palette.primary)
                            }
                        }
                        .padding(10)
                        .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.65), lineWidth: 1))
                        .padding(.horizontal, 16)
                    }

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(.white)
                            .padding(10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.red.opacity(0.85), in: RoundedRectangle(cornerRadius: 8))
                            .padding(.horizontal, 16)
                    }

                    if isLoading && mangas.isEmpty {
                        Spacer()
                        ProgressView("Loading \(source.name)...")
                        Spacer()
                    } else if mangas.isEmpty {
                        Spacer()
                        Text(mode == .search ? "Enter a search query above." : "No comics returned by \(source.name).")
                            .font(.subheadline)
                            .foregroundStyle(palette.onSurfaceVariant)
                        Spacer()
                    } else {
                        ScrollView {
                            LazyVGrid(columns: columns, spacing: 14) {
                                ForEach(mangas) { manga in
                                    NavigationLink {
                                        SuwayomiMangaDetailView(
                                            source: source,
                                            manga: manga,
                                            client: client,
                                            palette: palette
                                        )
                                    } label: {
                                        mangaCard(manga)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.bottom, 16)

                            if hasNextPage {
                                Button {
                                    Task { await load(reset: false) }
                                } label: {
                                    Text(isLoading ? "Loading..." : "Load More")
                                        .font(.subheadline.bold())
                                        .padding(.horizontal, 24)
                                        .padding(.vertical, 10)
                                }
                                .background(palette.primary, in: Capsule())
                                .foregroundStyle(palette.onPrimary)
                                .padding(.bottom, 24)
                                .disabled(isLoading)
                            }
                        }
                    }
                }
            }
            .navigationTitle(source.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { Task { await load(reset: true) } } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                }
            }
            .task {
                if mangas.isEmpty {
                    await load(reset: true)
                }
            }
        }
    }

    private func mangaCard(_ manga: SuwayomiManga) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack {
                RoundedRectangle(cornerRadius: 8).fill(palette.surface)
                if let url = client.resolvedUrl(manga.thumbnailUrl) {
                    AsyncImage(url: url) { phase in
                        switch phase {
                        case .success(let image):
                            image.resizable().scaledToFill()
                        case .failure:
                            Image(systemName: "book.closed.fill").foregroundStyle(palette.onSurfaceVariant)
                        default:
                            ProgressView()
                        }
                    }
                } else {
                    Image(systemName: "book.closed.fill").foregroundStyle(palette.onSurfaceVariant)
                }
            }
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.45), lineWidth: 1))

            Text(manga.title)
                .font(.caption.bold())
                .foregroundStyle(palette.onBackground)
                .lineLimit(2)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func load(reset: Bool) async {
        let targetPage = reset ? 1 : page + 1
        if mode == .search && searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            mangas = []
            hasNextPage = false
            return
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        do {
            let result = try await client.fetchSourceManga(
                sourceId: source.id,
                type: mode.gqlType,
                page: targetPage,
                query: mode == .search ? searchQuery : nil
            )
            if reset {
                mangas = result.mangas
            } else {
                mangas.append(contentsOf: result.mangas)
            }
            page = targetPage
            hasNextPage = result.hasNextPage
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

public struct SuwayomiMangaDetailView: View {
    public let source: SuwayomiSource
    public let manga: SuwayomiManga
    public let client: SuwayomiClient
    public let palette: KomnibusPaletteSpec

    @EnvironmentObject private var prefs: PreferencesStore
    @State private var details: SuwayomiManga?
    @State private var chapters: [SuwayomiChapter] = []
    @State private var isLoading = true
    @State private var isOpeningReader = false
    @State private var addedToLibrary = false
    @State private var errorMessage: String?
    @State private var session: ReaderSession?

    private struct ReaderSession: Identifiable {
        let id = UUID()
        let work: Work
        let entry: Entry
        let source: SuwayomiPageSource
    }

    public init(source: SuwayomiSource, manga: SuwayomiManga, client: SuwayomiClient, palette: KomnibusPaletteSpec) {
        self.source = source
        self.manga = manga
        self.client = client
        self.palette = palette
    }

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(alignment: .top, spacing: 16) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 10).fill(palette.surface)
                            if let url = client.resolvedUrl(details?.thumbnailUrl ?? manga.thumbnailUrl) {
                                AsyncImage(url: url) { phase in
                                    if case .success(let image) = phase {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Image(systemName: "book.closed.fill").foregroundStyle(palette.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        .frame(width: 112, height: 168)
                        .clipShape(RoundedRectangle(cornerRadius: 10))

                        VStack(alignment: .leading, spacing: 6) {
                            Text(details?.title ?? manga.title)
                                .font(.title3.bold())
                                .foregroundStyle(palette.onBackground)
                            if let author = details?.author, !author.isEmpty {
                                Text("By \(author)")
                                    .font(.caption)
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                            if let genres = details?.genre, !genres.isEmpty {
                                Text(genres.joined(separator: " • "))
                                    .font(.caption2)
                                    .foregroundStyle(palette.onSurfaceVariant)
                                    .lineLimit(2)
                            }
                            Spacer(minLength: 4)
                            Button { saveToLibrary() } label: {
                                Label(
                                    addedToLibrary ? "In Library" : "Add to Library",
                                    systemImage: addedToLibrary ? "checkmark.circle.fill" : "plus.circle.fill"
                                )
                                .font(.caption.bold())
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(addedToLibrary ? Color.green : palette.primary, in: Capsule())
                                .foregroundStyle(.white)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if let desc = details?.description, !desc.isEmpty {
                        Text(desc)
                            .font(.subheadline)
                            .foregroundStyle(palette.onBackground.opacity(0.9))
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                    }

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(.white)
                            .padding(10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.red.opacity(0.85), in: RoundedRectangle(cornerRadius: 8))
                    }

                    KomnibusSectionHeader(
                        title: "Issues & Chapters (\(chapters.count))",
                        palette: palette,
                        style: prefs.visualStyle
                    )

                    if isLoading {
                        HStack { Spacer(); ProgressView(); Spacer() }.padding(.vertical, 24)
                    } else {
                        LazyVStack(spacing: 8) {
                            ForEach(chapters) { ch in
                                Button {
                                    Task { await openChapter(ch) }
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(ch.name)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(palette.onBackground)
                                                .multilineTextAlignment(.leading)
                                            if let s = ch.scanlator, !s.isEmpty {
                                                Text(s).font(.caption2).foregroundStyle(palette.onSurfaceVariant)
                                            }
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    .padding(12)
                                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                }
                                .buttonStyle(.plain)
                                .disabled(isOpeningReader)
                            }
                        }
                    }
                }
                .padding(16)
            }

            if isOpeningReader {
                Color.black.opacity(0.35).ignoresSafeArea()
                ProgressView("Opening issue...")
                    .padding(20)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
            }
        }
        .navigationTitle(manga.title)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .fullScreenCover(item: $session) { s in
            ReaderView(work: s.work, entry: s.entry, source: s.source, palette: palette)
                .environmentObject(prefs)
        }
    }

    private func load() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            async let d = client.fetchMangaDetails(mangaId: manga.id)
            async let c = client.fetchChapters(mangaId: manga.id)
            let (loadedDetails, loadedChapters) = try await (d, c)
            details = loadedDetails
            chapters = loadedChapters
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func makeWorkModel() -> Work {
        Work(
            id: "suwayomi:\(source.id):\(manga.id)",
            sourceId: "suwayomi:\(source.id)",
            externalKey: String(manga.id),
            title: details?.title ?? manga.title,
            format: .westernComic,
            coverUrl: client.resolvedUrl(details?.thumbnailUrl ?? manga.thumbnailUrl)?.absoluteString,
            publisher: source.name,
            synopsis: details?.description,
            inLibrary: true
        )
    }

    private func saveToLibrary() {
        let work = makeWorkModel()
        do {
            try AppDatabase.shared.upsertWork(work)
            for ch in chapters {
                let entry = Entry(
                    id: "suwayomi:\(ch.id)",
                    workId: work.id,
                    externalKey: String(ch.id),
                    title: ch.name,
                    number: ch.chapterNumber,
                    type: .issue,
                    pageCount: ch.pageCount ?? 0,
                    lastPageRead: 0,
                    isRead: ch.isRead ?? false,
                    updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                )
                try AppDatabase.shared.upsertEntry(entry)
            }
            addedToLibrary = true
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func openChapter(_ ch: SuwayomiChapter) async {
        isOpeningReader = true
        errorMessage = nil
        defer { isOpeningReader = false }
        do {
            let rawPages = try await client.fetchChapterPages(chapterId: ch.id)
            let urls = rawPages.compactMap { client.resolvedUrl($0) }
            guard !urls.isEmpty else {
                errorMessage = "This issue returned no pages."
                return
            }
            let work = makeWorkModel()
            let entry = Entry(
                id: "suwayomi:\(ch.id)",
                workId: work.id,
                externalKey: String(ch.id),
                title: ch.name,
                number: ch.chapterNumber,
                type: .issue,
                pageCount: urls.count,
                lastPageRead: 0,
                isRead: false,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
            let pageSource = SuwayomiPageSource(chapterId: ch.id, pageUrls: urls)
            session = ReaderSession(work: work, entry: entry, source: pageSource)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
