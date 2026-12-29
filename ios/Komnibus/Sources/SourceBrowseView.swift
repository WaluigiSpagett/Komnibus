import SwiftUI

public struct SourceBrowseView: View {
    public let source: QuickJsComicSource
    public let palette: KomnibusPaletteSpec

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var prefs: PreferencesStore

    private enum BrowseTab: String, CaseIterable {
        case popular = "Popular"
        case latest = "Latest"
        case search = "Search"
    }

    @State private var selectedTab: BrowseTab = .popular
    @State private var searchQuery = ""
    @State private var items: [JsWorkStubDto] = []
    @State private var page = 1
    @State private var hasNextPage = false
    @State private var isLoading = false
    @State private var errorMessage: String?

    private var availableTabs: [BrowseTab] {
        source.manifest.supportsLatest ? BrowseTab.allCases : [.popular, .search]
    }

    private let columns = [
        GridItem(.adaptive(minimum: 132, maximum: 185), spacing: 14)
    ]

    public init(source: QuickJsComicSource, palette: KomnibusPaletteSpec) {
        self.source = source
        self.palette = palette
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)

                VStack(spacing: 12) {
                    HStack(spacing: 8) {
                        ForEach(availableTabs, id: \.self) { tab in
                            Button {
                                selectedTab = tab
                                if tab != .search {
                                    Task { await load(reset: true) }
                                }
                            } label: {
                                Text(tab.rawValue)
                                    .font(.caption.bold())
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(
                                        selectedTab == tab ? palette.primary : palette.surface,
                                        in: Capsule()
                                    )
                                    .foregroundStyle(selectedTab == tab ? palette.onPrimary : palette.onBackground)
                                    .overlay(
                                        Capsule().stroke(palette.outline.opacity(selectedTab == tab ? 0 : 0.6), lineWidth: 1)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    if selectedTab == .search {
                        HStack(spacing: 8) {
                            Image(systemName: "magnifyingglass")
                                .foregroundStyle(palette.onSurfaceVariant)
                            TextField("Search \(source.name)...", text: $searchQuery)
                                .foregroundStyle(palette.onBackground)
                                .onSubmit {
                                    Task { await load(reset: true) }
                                }
                            if !searchQuery.isEmpty {
                                Button("Go") {
                                    Task { await load(reset: true) }
                                }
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

                    if isLoading && items.isEmpty {
                        Spacer()
                        ProgressView("Loading \(source.name)...")
                            .foregroundStyle(palette.onBackground)
                        Spacer()
                    } else if items.isEmpty {
                        Spacer()
                        Text(selectedTab == .search ? "Enter a search query above." : "No items returned by this plugin.")
                            .font(.subheadline)
                            .foregroundStyle(palette.onSurfaceVariant)
                        Spacer()
                    } else {
                        ScrollView {
                            LazyVGrid(columns: columns, spacing: 14) {
                                ForEach(items) { stub in
                                    NavigationLink {
                                        RemoteWorkDetailView(source: source, stub: stub, palette: palette)
                                    } label: {
                                        workCard(stub)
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
                                    if isLoading {
                                        ProgressView()
                                            .tint(palette.onPrimary)
                                            .padding(.horizontal, 24)
                                            .padding(.vertical, 10)
                                    } else {
                                        Text("Load More")
                                            .font(.subheadline.bold())
                                            .padding(.horizontal, 24)
                                            .padding(.vertical, 10)
                                    }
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
                    Button {
                        Task { await load(reset: true) }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                }
            }
            .task {
                if items.isEmpty {
                    await load(reset: true)
                }
            }
        }
    }

    private func workCard(_ stub: JsWorkStubDto) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack {
                RoundedRectangle(cornerRadius: 8)
                    .fill(palette.surfaceVariant)
                if let coverStr = stub.coverUrl, let url = URL(string: coverStr) {
                    AsyncImage(url: url) { phase in
                        switch phase {
                        case .success(let image):
                            image.resizable().scaledToFill()
                        case .failure:
                            Image(systemName: "book.closed.fill")
                                .foregroundStyle(palette.onSurfaceVariant)
                        default:
                            ProgressView()
                        }
                    }
                } else {
                    Image(systemName: "book.closed.fill")
                        .foregroundStyle(palette.onSurfaceVariant)
                }
            }
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.45), lineWidth: 1))

            Text(stub.title)
                .font(.caption.bold())
                .foregroundStyle(palette.onBackground)
                .lineLimit(2)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func load(reset: Bool) async {
        let targetPage = reset ? 1 : page + 1
        if selectedTab == .search && searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            items = []
            hasNextPage = false
            return
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        do {
            let result: JsPagedWorksDto
            switch selectedTab {
            case .popular:
                result = try await source.getPopular(page: targetPage)
            case .latest:
                result = try await source.getLatest(page: targetPage)
            case .search:
                result = try await source.search(query: searchQuery, page: targetPage)
            }
            if reset {
                items = result.items
            } else {
                items.append(contentsOf: result.items)
            }
            page = targetPage
            hasNextPage = result.hasNextPage
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

public struct RemoteWorkDetailView: View {
    public let source: QuickJsComicSource
    public let stub: JsWorkStubDto
    public let palette: KomnibusPaletteSpec

    @EnvironmentObject private var prefs: PreferencesStore

    @State private var details: JsWorkDetailsDto?
    @State private var entries: [JsEntryStubDto] = []
    @State private var isLoading = true
    @State private var isOpeningReader = false
    @State private var errorMessage: String?
    @State private var addedToLibrary = false
    @State private var readerSession: ReaderLaunchSession?

    private struct ReaderLaunchSession: Identifiable {
        let id = UUID()
        let work: Work
        let entry: Entry
        let pageSource: RemotePageSource
    }

    public init(source: QuickJsComicSource, stub: JsWorkStubDto, palette: KomnibusPaletteSpec) {
        self.source = source
        self.stub = stub
        self.palette = palette
    }

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(alignment: .top, spacing: 16) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 10).fill(palette.surfaceVariant)
                            if let coverStr = details?.coverUrl ?? stub.coverUrl, let url = URL(string: coverStr) {
                                AsyncImage(url: url) { phase in
                                    if case .success(let image) = phase {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Image(systemName: "book.closed.fill").foregroundStyle(palette.onSurfaceVariant)
                                    }
                                }
                            } else {
                                Image(systemName: "book.closed.fill").foregroundStyle(palette.onSurfaceVariant)
                            }
                        }
                        .frame(width: 112, height: 168)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.outline.opacity(0.6), lineWidth: 1))

                        VStack(alignment: .leading, spacing: 6) {
                            Text(details?.title ?? stub.title)
                                .font(.title3.bold())
                                .foregroundStyle(palette.onBackground)

                            if let pub = details?.publisher, !pub.isEmpty {
                                Text(details?.startYear.map { "\(pub) • \($0)" } ?? pub)
                                    .font(.caption.bold())
                                    .foregroundStyle(palette.secondary)
                            }
                            if let authors = details?.authors, !authors.isEmpty {
                                Text("By \(authors.joined(separator: ", "))")
                                    .font(.caption)
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                            if let genres = details?.genres, !genres.isEmpty {
                                Text(genres.joined(separator: " • "))
                                    .font(.caption2)
                                    .foregroundStyle(palette.onSurfaceVariant)
                                    .lineLimit(2)
                            }

                            Spacer(minLength: 4)

                            Button {
                                saveToLibrary()
                            } label: {
                                Label(addedToLibrary ? "In Library" : "Add to Library", systemImage: addedToLibrary ? "checkmark.circle.fill" : "plus.circle.fill")
                                    .font(.caption.bold())
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .background(addedToLibrary ? Color.green : palette.primary, in: Capsule())
                                    .foregroundStyle(.white)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if let summary = details?.summary, !summary.isEmpty {
                        Text(summary)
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
                        title: "Issues & Chapters (\(entries.count))",
                        palette: palette,
                        style: prefs.visualStyle
                    )

                    if isLoading {
                        HStack {
                            Spacer()
                            ProgressView()
                            Spacer()
                        }
                        .padding(.vertical, 24)
                    } else if entries.isEmpty {
                        Text("No issues or chapters available.")
                            .font(.subheadline)
                            .foregroundStyle(palette.onSurfaceVariant)
                    } else {
                        LazyVStack(spacing: 8) {
                            ForEach(entries) { entryStub in
                                Button {
                                    Task { await openEntry(entryStub) }
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(entryStub.title)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(palette.onBackground)
                                                .multilineTextAlignment(.leading)
                                            if let imprint = entryStub.scanlatorOrImprint, !imprint.isEmpty {
                                                Text(imprint)
                                                    .font(.caption2)
                                                    .foregroundStyle(palette.onSurfaceVariant)
                                            }
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    .padding(12)
                                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.35), lineWidth: 1))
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
        .navigationTitle(stub.title)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await loadDetails()
        }
        .fullScreenCover(item: $readerSession) { session in
            ReaderView(
                work: session.work,
                entry: session.entry,
                source: session.pageSource,
                palette: palette
            )
            .environmentObject(prefs)
        }
    }

    private func loadDetails() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        do {
            async let d = source.getWorkDetails(workKey: stub.sourceKey)
            async let e = source.getEntries(workKey: stub.sourceKey)
            let (loadedDetails, loadedEntries) = try await (d, e)
            details = loadedDetails
            entries = loadedEntries
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func makeWorkModel() -> Work {
        let formatString = details?.format ?? stub.format ?? source.manifest.formats.first ?? "WESTERN_COMIC"
        return Work(
            id: "\(source.id):\(stub.sourceKey)",
            sourceId: source.id,
            externalKey: stub.sourceKey,
            title: details?.title ?? stub.title,
            format: ComicFormat(rawValue: formatString) ?? .westernComic,
            coverUrl: details?.coverUrl ?? stub.coverUrl,
            publisher: details?.publisher,
            year: details?.startYear,
            synopsis: details?.summary,
            inLibrary: true
        )
    }

    private func saveToLibrary() {
        let work = makeWorkModel()
        do {
            try AppDatabase.shared.upsertWork(work)
            for (idx, e) in entries.enumerated() {
                let entryModel = Entry(
                    id: "\(source.id):\(e.sourceKey)",
                    workId: work.id,
                    externalKey: e.sourceKey,
                    title: e.title,
                    number: e.number ?? Float(idx + 1),
                    type: EntryType(rawValue: e.type ?? "ISSUE") ?? .issue,
                    pageCount: 0,
                    lastPageRead: 0,
                    isRead: false,
                    updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                )
                try AppDatabase.shared.upsertEntry(entryModel)
            }
            addedToLibrary = true
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func openEntry(_ entryStub: JsEntryStubDto) async {
        isOpeningReader = true
        errorMessage = nil
        defer { isOpeningReader = false }
        do {
            let pages = try await source.getPageList(entryKey: entryStub.sourceKey)
            guard !pages.isEmpty else {
                errorMessage = "This issue returned no pages."
                return
            }
            let work = makeWorkModel()
            let entryModel = Entry(
                id: "\(source.id):\(entryStub.sourceKey)",
                workId: work.id,
                externalKey: entryStub.sourceKey,
                title: entryStub.title,
                number: entryStub.number ?? 1,
                type: EntryType(rawValue: entryStub.type ?? "ISSUE") ?? .issue,
                pageCount: pages.count,
                lastPageRead: 0,
                isRead: false,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
            let remoteSource = RemotePageSource(entryKey: entryStub.sourceKey, pages: pages)
            readerSession = ReaderLaunchSession(work: work, entry: entryModel, pageSource: remoteSource)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
