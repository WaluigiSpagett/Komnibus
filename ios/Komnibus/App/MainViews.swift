import SwiftUI
import UniformTypeIdentifiers

public enum AppTab: String, CaseIterable, Identifiable {
    case home = "Home"
    case library = "Library"
    case pullList = "Pull List"
    case guides = "Guides"
    case sources = "Sources"

    public var id: String { rawValue }
    public var icon: String {
        switch self {
        case .home: return "house.fill"
        case .library: return "books.vertical.fill"
        case .pullList: return "calendar"
        case .guides: return "map.fill"
        case .sources: return "puzzlepiece.extension.fill"
        }
    }
}

public struct RootNavigationView: View {
    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.colorScheme) private var systemScheme
    @State private var selectedTab: AppTab

    public init() {
        let args = ProcessInfo.processInfo.arguments
        var initial: AppTab = .home
        if let idx = args.firstIndex(of: "--tab"), idx + 1 < args.count {
            switch args[idx + 1].lowercased() {
            case "library": initial = .library
            case "pulllist", "pull": initial = .pullList
            case "guides": initial = .guides
            case "sources": initial = .sources
            default: initial = .home
            }
        }
        _selectedTab = State(initialValue: initial)
        if let tidx = args.firstIndex(of: "--theme"), tidx + 1 < args.count {
            switch args[tidx + 1].lowercased() {
            case "light": PreferencesStore.shared.themeMode = .light
            case "dark": PreferencesStore.shared.themeMode = .dark
            default: break
            }
        }
    }

    private var activeIsDark: Bool {
        switch prefs.themeMode {
        case .dark: return true
        case .light: return false
        case .system: return systemScheme == .dark
        }
    }

    private var palette: KomnibusPaletteSpec {
        KomnibusPalettes.resolve(
            isDark: activeIsDark,
            lightId: prefs.lightPaletteId,
            darkId: prefs.darkPaletteId,
            eInkMode: prefs.eInkModeEnabled
        )
    }

    public var body: some View {
        Group {
            if sizeClass == .regular {
                // 1:1 Android expanded NavigationRail on iPad (both Portrait & Landscape)
                HStack(spacing: 0) {
                    VStack(spacing: 10) {
                        Spacer().frame(height: 16)
                        ForEach(AppTab.allCases) { tab in
                            let isSelected = selectedTab == tab
                            Button {
                                selectedTab = tab
                            } label: {
                                VStack(spacing: 4) {
                                    ZStack {
                                        if isSelected {
                                            Capsule()
                                                .fill(palette.primary)
                                                .frame(width: 56, height: 32)
                                        }
                                        Image(systemName: tab.icon)
                                            .font(.system(size: 17, weight: isSelected ? .bold : .medium))
                                            .foregroundStyle(isSelected ? palette.onPrimary : palette.onSurfaceVariant)
                                    }
                                    .frame(width: 56, height: 32)
                                    Text(tab.rawValue.uppercased())
                                        .font(.system(size: 9, weight: isSelected ? .black : .bold))
                                        .tracking(0.3)
                                        .foregroundStyle(isSelected ? palette.primary : palette.onSurfaceVariant)
                                }
                                .padding(.vertical, 6)
                                .frame(width: 78)
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }
                    .frame(width: 84)
                    .background(palette.surface.ignoresSafeArea())
                    .overlay(alignment: .trailing) {
                        Rectangle()
                            .fill(palette.outline.opacity(palette.isDark ? 0.55 : 0.16))
                            .frame(width: 1)
                            .ignoresSafeArea()
                    }

                    tabContent(for: selectedTab)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else {
                // 1:1 Android bottom NavigationBar on iPhone
                VStack(spacing: 0) {
                    tabContent(for: selectedTab)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    HStack(spacing: 0) {
                        ForEach(AppTab.allCases) { tab in
                            let isSelected = selectedTab == tab
                            Button {
                                selectedTab = tab
                            } label: {
                                VStack(spacing: 4) {
                                    Image(systemName: tab.icon)
                                        .font(.system(size: 17, weight: isSelected ? .bold : .medium))
                                        .foregroundStyle(isSelected ? palette.onPrimary : palette.onSurfaceVariant)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 5)
                                        .background(isSelected ? palette.primary : Color.clear, in: Capsule())
                                    Text(tab.rawValue.uppercased())
                                        .font(.system(size: 9, weight: isSelected ? .black : .bold))
                                        .foregroundStyle(isSelected ? palette.primary : palette.onSurfaceVariant)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .background(palette.surface.ignoresSafeArea(edges: .bottom))
                    .overlay(alignment: .top) {
                        Rectangle()
                            .fill(palette.outline.opacity(palette.isDark ? 0.55 : 0.16))
                            .frame(height: 1)
                    }
                }
            }
        }
        .preferredColorScheme(palette.isDark ? .dark : .light)
        .tint(palette.primary)
    }

    @ViewBuilder
    private func tabContent(for tab: AppTab) -> some View {
        switch tab {
        case .home:
            HomeView(palette: palette, onSwitchTab: { selectedTab = $0 })
        case .library:
            LibraryView(palette: palette, onOpenSources: { selectedTab = .sources })
        case .pullList:
            PullListView(palette: palette)
        case .guides:
            ReadingGuidesView(palette: palette)
        case .sources:
            SourcesView(palette: palette)
        }
    }
}

// MARK: - Shared Android-Matched Helpers

private func komnibusEmptyCard(
    icon: String,
    title: String,
    subtitle: String,
    buttonLabel: String?,
    palette: KomnibusPaletteSpec,
    style: AppVisualStyle,
    onButton: (() -> Void)? = nil
) -> some View {
    KomnibusCard(palette: palette, style: style, cornerRadius: 14) {
        VStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 10)
                    .fill(palette.secondary)
                    .frame(width: 48, height: 48)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(palette.isDark ? palette.primary : Color(hex: 0x101218), lineWidth: 1.5)
                    )
                Image(systemName: icon)
                    .font(.system(size: 21, weight: .bold))
                    .foregroundStyle(palette.primary)
            }
            Text(title.uppercased())
                .font(.system(size: 14, weight: .black))
                .tracking(0.6)
                .foregroundStyle(palette.onBackground)
                .multilineTextAlignment(.center)
            Text(subtitle)
                .font(.subheadline)
                .foregroundStyle(palette.onSurfaceVariant)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 520)
            if let buttonLabel, let onButton {
                Button(action: onButton) {
                    Text(buttonLabel.uppercased())
                        .font(.system(size: 12, weight: .black))
                        .tracking(0.5)
                        .foregroundStyle(palette.onPrimary)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 10)
                        .background(palette.primary, in: RoundedRectangle(cornerRadius: 6))
                }
                .buttonStyle(.plain)
                .padding(.top, 2)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 26)
        .padding(.horizontal, 20)
    }
}

private func komnibusFab(palette: KomnibusPaletteSpec, action: @escaping () -> Void) -> some View {
    Button(action: action) {
        Image(systemName: "plus")
            .font(.system(size: 22, weight: .bold))
            .foregroundStyle(palette.onPrimary)
            .frame(width: 56, height: 56)
            .background(palette.primary, in: RoundedRectangle(cornerRadius: 16))
            .shadow(color: .black.opacity(0.32), radius: 6, x: 0, y: 3)
    }
    .buttonStyle(.plain)
}

private func komnibusChip(
    label: String,
    active: Bool,
    palette: KomnibusPaletteSpec,
    useYellowActive: Bool = true,
    action: @escaping () -> Void
) -> some View {
    let activeBg = useYellowActive ? palette.secondary.opacity(palette.isDark ? 0.25 : 0.35) : palette.primary
    let activeFg = useYellowActive ? palette.onBackground : palette.onPrimary
    return Button(action: action) {
        Text(label)
            .font(.system(size: 12, weight: active ? .bold : .semibold))
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(active ? activeBg : palette.surface, in: RoundedRectangle(cornerRadius: 8))
            .foregroundStyle(active ? activeFg : palette.onBackground)
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.outline.opacity(active ? 0.65 : 0.28), lineWidth: 1)
            )
    }
    .buttonStyle(.plain)
}

// MARK: - 1. Home Screen (1:1 Android HomeScreen.kt)

public struct HomeView: View {
    public let palette: KomnibusPaletteSpec
    public var onSwitchTab: (AppTab) -> Void

    @EnvironmentObject private var prefs: PreferencesStore
    @State private var works: [Work] = []
    @State private var entries: [Entry] = []
    @State private var livePullReleases: [LivePullRelease] = PullListService.fallbackReleases()
    @State private var showImporter = false
    @State private var showAppearanceSheet = false
    @State private var showNotesPartySheet = false
    @State private var showCrossDeviceSheet = false
    @State private var showHubSheet = false
    @State private var showHistorySheet = false
    @State private var showSearchSheet = false
    @State private var selectedWorkDetail: Work?
    @State private var activeReaderItem: (Work, Entry, ComicPageSource)?

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)

            VStack(spacing: 0) {
                // 1:1 Android TopAppBar
                HStack(spacing: 12) {
                    KomnibusPageTitleBadge(
                        title: "Komnibus",
                        tag: palette.issueTag,
                        palette: palette,
                        style: prefs.visualStyle
                    )
                    if prefs.incognitoMode {
                        Text("INCOGNITO")
                            .font(.system(size: 10, weight: .black))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 3)
                            .background(Color(hex: 0x6D28D9), in: RoundedRectangle(cornerRadius: 5))
                    }
                    Spacer()
                    topIconButton("magnifyingglass") { showSearchSheet = true }
                    topIconButton("person.2.fill") { showNotesPartySheet = true }
                    topIconButton("paintpalette.fill") { showAppearanceSheet = true }
                    topIconButton("gearshape.fill") { showHubSheet = true }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 12)

                ScrollView {
                    VStack(alignment: .leading, spacing: 20) {
                        // Continue Reading
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(
                                title: "Continue Reading",
                                palette: palette,
                                style: prefs.visualStyle
                            )

                            if works.isEmpty {
                                komnibusEmptyCard(
                                    icon: "book.fill",
                                    title: "Your Reading Desk Is Clear",
                                    subtitle: "Connect a local comic folder, Komga/Kavita server, or extension repository to start reading.",
                                    buttonLabel: "Add Sources & Repos",
                                    palette: palette,
                                    style: prefs.visualStyle,
                                    onButton: { onSwitchTab(.sources) }
                                )
                            } else {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(works) { work in
                                            Button { selectedWorkDetail = work } label: {
                                                KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 10) {
                                                    VStack(alignment: .leading, spacing: 0) {
                                                        WorkCoverImage(work: work, palette: palette)
                                                            .frame(width: 140, height: 204)
                                                        VStack(alignment: .leading, spacing: 3) {
                                                            Text(work.title)
                                                                .font(.system(size: 13, weight: .bold))
                                                                .foregroundStyle(palette.onBackground)
                                                                .lineLimit(2)
                                                                .multilineTextAlignment(.leading)
                                                        }
                                                        .padding(10)
                                                        .frame(width: 140, alignment: .leading)
                                                    }
                                                }
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    .padding(.trailing, 8)
                                    .padding(.bottom, 6)
                                }
                            }
                        }

                        // This Week on Your Pull List (portrait 2:3 full-bleed covers + crisp footer)
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(
                                title: "This Week on Your Pull List",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "Calendar",
                                onAction: { onSwitchTab(.pullList) }
                            )
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 14) {
                                    ForEach(livePullReleases.prefix(10)) { item in
                                        Button { onSwitchTab(.pullList) } label: {
                                            KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 10) {
                                                VStack(alignment: .leading, spacing: 0) {
                                                    ZStack {
                                                        palette.elevated
                                                        if let urlStr = item.coverUrl, let url = URL(string: urlStr) {
                                                            AsyncImage(url: url) { phase in
                                                                switch phase {
                                                                case .success(let img):
                                                                    img.resizable().scaledToFill()
                                                                default:
                                                                    Image(systemName: "book.closed.fill")
                                                                        .foregroundStyle(palette.primary)
                                                                }
                                                            }
                                                        } else {
                                                            Image(systemName: "book.closed.fill")
                                                                .foregroundStyle(palette.primary)
                                                        }
                                                    }
                                                    .frame(width: 140, height: 210)
                                                    .clipped()

                                                    VStack(alignment: .leading, spacing: 3) {
                                                        Text(item.title)
                                                            .font(.system(size: 12, weight: .bold))
                                                            .foregroundStyle(palette.onBackground)
                                                            .lineLimit(2)
                                                            .multilineTextAlignment(.leading)
                                                        Text(item.releaseDate)
                                                            .font(.system(size: 10, weight: .medium))
                                                            .foregroundStyle(palette.onSurfaceVariant)
                                                    }
                                                    .padding(9)
                                                    .frame(width: 140, height: 64, alignment: .topLeading)
                                                    .background(palette.surface)
                                                }
                                            }
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(.trailing, 8)
                                .padding(.bottom, 6)
                            }
                        }

                        // From Your Sources (1)
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(
                                title: "From Your Sources (\(1 + prefs.selfHostedServers.count))",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "Manage",
                                onAction: { onSwitchTab(.sources) }
                            )
                            komnibusEmptyCard(
                                icon: "puzzlepiece.extension.fill",
                                title: "Clean-Room By Design",
                                subtitle: "Komnibus ships with zero bundled third-party sources. Add local folders, self-hosted OPDS/Komga/Kavita servers, or QuickJS plugins anytime.",
                                buttonLabel: nil,
                                palette: palette,
                                style: prefs.visualStyle
                            )
                        }

                        // Active Reading Guides
                        VStack(alignment: .leading, spacing: 8) {
                            KomnibusSectionHeader(
                                title: "Active Reading Guides",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "All Guides",
                                onAction: { onSwitchTab(.guides) }
                            )
                            komnibusEmptyCard(
                                icon: "safari.fill",
                                title: "No Pinned Reading Guides Yet",
                                subtitle: "Import community event reading orders and Komnibus will resolve each issue across your local files and installed sources.",
                                buttonLabel: "Explore Guides",
                                palette: palette,
                                style: prefs.visualStyle,
                                onButton: { onSwitchTab(.guides) }
                            )
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 32)
                }
            }
        }
        .onAppear { reloadWorks() }
        .task {
            livePullReleases = await PullListService.fetchThisWeek()
        }
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: [.zip, .pdf, .folder],
            allowsMultipleSelection: true
        ) { result in
            if case .success(let urls) = result {
                importLocalFiles(urls)
            }
        }
        .sheet(isPresented: $showAppearanceSheet) {
            AppearanceSheet(palette: palette).environmentObject(prefs)
        }
        .sheet(isPresented: $showNotesPartySheet) {
            NotesPartySheet(palette: palette).environmentObject(prefs)
        }
        .sheet(isPresented: $showCrossDeviceSheet) {
            CrossDeviceSyncSheet(palette: palette).environmentObject(prefs)
        }
        .sheet(isPresented: $showHubSheet) {
            AppHubSheet(
                palette: palette,
                onOpenSync: { showHubSheet = false; showCrossDeviceSheet = true },
                onOpenAppearance: { showHubSheet = false; showAppearanceSheet = true },
                onOpenImport: { showHubSheet = false; showImporter = true },
                onOpenHistory: { showHubSheet = false; showHistorySheet = true }
            ).environmentObject(prefs)
        }
        .sheet(isPresented: $showHistorySheet) {
            HistoryAndStatsSheet(palette: palette)
        }
        .sheet(isPresented: $showSearchSheet) {
            GlobalSearchSheet(palette: palette, works: works) { work in
                showSearchSheet = false
                selectedWorkDetail = work
            }
        }
        .sheet(item: $selectedWorkDetail) { work in
            WorkDetailView(work: work, palette: palette) { w, e, src in
                activeReaderItem = (w, e, src)
            }.environmentObject(prefs)
        }
        .fullScreenCover(isPresented: Binding(
            get: { activeReaderItem != nil },
            set: { if !$0 { activeReaderItem = nil; reloadWorks() } }
        )) {
            if let item = activeReaderItem {
                ReaderView(work: item.0, entry: item.1, source: item.2, palette: palette)
                    .environmentObject(prefs)
            }
        }
    }

    private func topIconButton(_ systemName: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(palette.onBackground)
                .frame(width: 36, height: 36)
        }
        .buttonStyle(.plain)
    }

    private func reloadWorks() {
        works = (try? AppDatabase.shared.fetchAllWorks()) ?? []
        entries = (try? AppDatabase.shared.fetchAllEntries()) ?? []
    }

    private func importLocalFiles(_ urls: [URL]) {
        for url in urls {
            let accessed = url.startAccessingSecurityScopedResource()
            defer { if accessed { url.stopAccessingSecurityScopedResource() } }
            let bookmark = try? url.bookmarkData(options: [], includingResourceValuesForKeys: nil, relativeTo: nil)
            let title = url.deletingPathExtension().lastPathComponent
            let work = Work(title: title, localBookmarkData: bookmark)
            let entry = Entry(workId: work.id, externalKey: title, title: title, localBookmarkData: bookmark)
            try? AppDatabase.shared.upsertWork(work)
            try? AppDatabase.shared.upsertEntry(entry)
        }
        reloadWorks()
    }
}

// MARK: - 2. Library Screen (1:1 Android LibraryScreen.kt + Dual-Pane Landscape Split!)

public struct LibraryView: View {
    public let palette: KomnibusPaletteSpec
    public var onOpenSources: () -> Void = {}

    @EnvironmentObject private var prefs: PreferencesStore
    @State private var works: [Work] = []
    @State private var selectedFilter = "All"
    @State private var selectedWork: Work?
    @State private var activeReaderItem: (Work, Entry, ComicPageSource)?
    @State private var showSearch = false
    @State private var query = ""
    @State private var showNewShelfDialog = false
    @State private var newShelfName = ""

    private var filteredWorks: [Work] {
        works.filter { w in
            if !query.isEmpty && !w.title.localizedCaseInsensitiveContains(query) { return false }
            switch selectedFilter {
            case "All": return true
            case "Downloaded": return w.localBookmarkData != nil
            case "Comics": return w.format == .westernComic
            case "Manga": return w.format == .manga
            case "Webtoons": return w.format == .webtoon
            default: return (prefs.workShelves[w.id] ?? []).contains(selectedFilter)
            }
        }
    }

    public var body: some View {
        GeometryReader { geo in
            let isLandscapeSplit = geo.size.width > geo.size.height && geo.size.width >= 760
            ZStack {
                ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
                if isLandscapeSplit {
                    HStack(spacing: 0) {
                        libraryListPane
                            .frame(width: geo.size.width * 0.46)
                        Rectangle()
                            .fill(palette.outline.opacity(0.25))
                            .frame(width: 1)
                        libraryDetailPane
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(palette.background.ignoresSafeArea())
                    }
                } else {
                    libraryListPane
                }
            }
        }
        .onAppear { works = (try? AppDatabase.shared.fetchAllWorks()) ?? [] }
        .alert("Create Shelf", isPresented: $showNewShelfDialog) {
            TextField("Shelf name", text: $newShelfName)
            Button("Add") {
                let name = newShelfName.trimmingCharacters(in: .whitespacesAndNewlines)
                if !name.isEmpty && !prefs.customShelves.contains(name) {
                    prefs.customShelves.append(name)
                }
                newShelfName = ""
            }
            Button("Cancel", role: .cancel) { newShelfName = "" }
        }
        .fullScreenCover(isPresented: Binding(
            get: { activeReaderItem != nil },
            set: { if !$0 { activeReaderItem = nil; works = (try? AppDatabase.shared.fetchAllWorks()) ?? [] } }
        )) {
            if let item = activeReaderItem {
                ReaderView(work: item.0, entry: item.1, source: item.2, palette: palette)
                    .environmentObject(prefs)
            }
        }
    }

    private var libraryListPane: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 14) {
                KomnibusPageTitleBadge(title: "Library", tag: "VAULT", palette: palette, style: prefs.visualStyle)
                Spacer()
                smallBarIcon("square.stack.3d.up.fill") { showSearch.toggle() }
                smallBarIcon("line.3.horizontal.decrease") {}
                smallBarIcon("arrow.up.arrow.down") {}
                smallBarIcon("folder.badge.plus") { showNewShelfDialog = true }
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)

            if showSearch {
                TextField("Filter library…", text: $query)
                    .padding(10)
                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.outline.opacity(0.45), lineWidth: 1))
                    .padding(.horizontal, 18)
            }

            // Format chips matching Android: Downloaded, All, Comics, Manga, Webtoons
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(["Downloaded", "All", "Comics", "Manga", "Webtoons"], id: \.self) { chip in
                        komnibusChip(label: chip, active: selectedFilter == chip, palette: palette) {
                            selectedFilter = chip
                        }
                    }
                }
                .padding(.horizontal, 18)
            }

            // + Shelf row
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    Button { showNewShelfDialog = true } label: {
                        Label("Shelf", systemImage: "plus")
                            .font(.system(size: 12, weight: .semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                            .foregroundStyle(palette.onBackground)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.28), lineWidth: 1))
                    }
                    .buttonStyle(.plain)

                    ForEach(prefs.customShelves, id: \.self) { shelf in
                        komnibusChip(label: shelf, active: selectedFilter == shelf, palette: palette) {
                            selectedFilter = shelf
                        }
                    }
                }
                .padding(.horizontal, 18)
            }

            ScrollView {
                if filteredWorks.isEmpty {
                    komnibusEmptyCard(
                        icon: "books.vertical.fill",
                        title: "Your Library Is Empty",
                        subtitle: "Comics, manga, and webtoons you add from local storage, self-hosted servers, or extension repos will appear here.",
                        buttonLabel: "Configure Sources",
                        palette: palette,
                        style: prefs.visualStyle,
                        onButton: onOpenSources
                    )
                    .padding(.horizontal, 18)
                    .padding(.top, 8)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 145), spacing: 14)], spacing: 14) {
                        ForEach(filteredWorks) { work in
                            Button { selectedWork = work } label: {
                                KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 10) {
                                    VStack(alignment: .leading, spacing: 6) {
                                        WorkCoverImage(work: work, palette: palette)
                                            .frame(height: 195)
                                            .clipShape(RoundedRectangle(cornerRadius: 8))
                                        Text(work.title)
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundStyle(palette.onBackground)
                                            .lineLimit(2)
                                    }
                                    .padding(8)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 24)
                }
            }
        }
    }

    @ViewBuilder
    private var libraryDetailPane: some View {
        if let selectedWork {
            WorkDetailView(work: selectedWork, palette: palette) { w, e, src in
                activeReaderItem = (w, e, src)
            }
        } else {
            VStack(spacing: 12) {
                Image(systemName: "books.vertical.fill")
                    .font(.system(size: 42))
                    .foregroundStyle(palette.onSurfaceVariant.opacity(0.65))
                Text("Select a comic to inspect details")
                    .font(.subheadline.bold())
                    .foregroundStyle(palette.onSurfaceVariant)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func smallBarIcon(_ name: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: name)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.onBackground)
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 3. Pull List Screen (1:1 Android PullListScreen.kt)

public struct PullListView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var modeIndex = 0 // 0 = Calendar, 1 = Following
    @State private var searchQuery = ""
    @State private var filterChip = "All Year"
    @State private var monthChip = "All Months"
    @State private var releases: [LivePullRelease] = PullListService.fallbackReleases()
    @State private var isLoading = false

    private var filteredReleases: [LivePullRelease] {
        releases.filter { item in
            if modeIndex == 1 && !prefs.pulledItemIds.contains(item.id) { return false }
            if filterChip == "My Pulls" && !prefs.pulledItemIds.contains(item.id) { return false }
            if !searchQuery.isEmpty && !item.title.localizedCaseInsensitiveContains(searchQuery) && !item.publisher.localizedCaseInsensitiveContains(searchQuery) {
                return false
            }
            return true
        }
    }

    private var groupedByDate: [(String, [LivePullRelease])] {
        let grouped = Dictionary(grouping: filteredReleases, by: \.releaseDate)
        return grouped.keys.sorted().map { ($0, grouped[$0] ?? []) }
    }

    public var body: some View {
        ZStack(alignment: .bottomTrailing) {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 14) {
                    KomnibusPageTitleBadge(title: "Pull List", tag: "WEEKLY", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Image(systemName: "bell")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(palette.onBackground)
                    Button { Task { await refresh() } } label: {
                        Image(systemName: "arrow.clockwise")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(palette.onBackground)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                // Mode pills: Calendar (N) | Following (N)
                HStack(spacing: 10) {
                    komnibusChip(label: "Calendar (\(releases.count))", active: modeIndex == 0, palette: palette) { modeIndex = 0 }
                    komnibusChip(label: "Following (\(prefs.pulledItemIds.count))", active: modeIndex == 1, palette: palette) { modeIndex = 1 }
                }
                .padding(.horizontal, 20)

                // Search bar
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(palette.onSurfaceVariant)
                    TextField("Search upcoming comics, manga, DC, Marvel...", text: $searchQuery)
                        .foregroundStyle(palette.onBackground)
                }
                .padding(12)
                .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.65), lineWidth: 1))
                .padding(.horizontal, 20)

                // Filter chip row 1
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(["All Year", "This Week", "Next Week", "Comics", "Manga", "My Pulls", "Alerts"], id: \.self) { c in
                            komnibusChip(label: c, active: filterChip == c, palette: palette) { filterChip = c }
                        }
                    }
                    .padding(.horizontal, 20)
                }

                // Filter chip row 2 (months)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(["All Months", "Dec 2026", "Jan 2027", "Feb 2027", "Mar 2027"], id: \.self) { m in
                            komnibusChip(label: m, active: monthChip == m, palette: palette) { monthChip = m }
                        }
                    }
                    .padding(.horizontal, 20)
                }

                if isLoading {
                    ProgressView().tint(palette.primary).padding(.horizontal, 20)
                }

                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) {
                        ForEach(groupedByDate, id: \.0) { dateKey, items in
                            KomnibusSectionHeader(
                                title: "\(dateKey) (\(items.count))",
                                palette: palette,
                                style: prefs.visualStyle
                            )
                            .padding(.horizontal, 20)
                            .padding(.top, 6)

                            ForEach(items) { item in
                                let pulled = prefs.pulledItemIds.contains(item.id)
                                HStack(spacing: 14) {
                                    ZStack {
                                        palette.elevated
                                        if let urlStr = item.coverUrl, let url = URL(string: urlStr) {
                                            AsyncImage(url: url) { phase in
                                                if case .success(let img) = phase {
                                                    img.resizable().scaledToFill()
                                                } else {
                                                    Image(systemName: "calendar").foregroundStyle(palette.secondary)
                                                }
                                            }
                                        } else {
                                            Image(systemName: "calendar").foregroundStyle(palette.secondary)
                                        }
                                    }
                                    .frame(width: 48, height: 68)
                                    .clipShape(RoundedRectangle(cornerRadius: 6))

                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(item.title)
                                            .font(.system(size: 15, weight: .bold))
                                            .foregroundStyle(palette.onBackground)
                                            .lineLimit(2)
                                        Text("\(item.publisher) • \(item.releaseDate)")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Spacer()
                                    Image(systemName: "bell")
                                        .foregroundStyle(palette.onSurfaceVariant)
                                    Button {
                                        var updated = prefs.pulledItemIds
                                        if pulled { updated.remove(item.id) } else { updated.insert(item.id) }
                                        prefs.pulledItemIds = updated
                                    } label: {
                                        Image(systemName: pulled ? "bookmark.fill" : "bookmark")
                                            .foregroundStyle(pulled ? palette.primary : palette.onSurfaceVariant)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(.horizontal, 20)
                                .padding(.vertical, 10)
                                .background(palette.surface.opacity(0.6))
                                Divider().overlay(palette.outline.opacity(0.18))
                            }
                        }
                    }
                    .padding(.bottom, 86)
                }
            }

            komnibusFab(palette: palette) { Task { await refresh() } }
                .padding(20)
        }
        .task { await refresh() }
    }

    private func refresh() async {
        isLoading = true
        releases = await PullListService.fetchThisWeek()
        isLoading = false
    }
}

// MARK: - 4. Guides Screen (1:1 Android GuidesScreen.kt Spotlight Hero!)

public struct ReadingGuidesView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var modeIndex = 0
    @State private var searchQuery = ""
    @State private var spotlightIndex = 0
    @State private var selectedVibe = "All Runs"

    private var spotlight: CuratedGuide {
        ReadingGuidesCatalog.all[spotlightIndex % ReadingGuidesCatalog.all.count]
    }

    private var movieGuides: [CuratedGuide] {
        ReadingGuidesCatalog.all.filter { $0.category == "Movies & TV" }
    }

    public var body: some View {
        ZStack(alignment: .bottomTrailing) {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    KomnibusPageTitleBadge(title: "Guides", tag: "DISCOVER", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(palette.onBackground)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                HStack(spacing: 10) {
                    komnibusChip(label: "Discover Runs (\(ReadingGuidesCatalog.all.count))", active: modeIndex == 0, palette: palette) { modeIndex = 0 }
                    komnibusChip(label: "My Guides (0)", active: modeIndex == 1, palette: palette) { modeIndex = 1 }
                }
                .padding(.horizontal, 20)

                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(palette.onSurfaceVariant)
                    TextField("Search Doomsday, Hickman, Batman, Supergirl, noir...", text: $searchQuery)
                        .foregroundStyle(palette.onBackground)
                }
                .padding(12)
                .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.outline.opacity(0.65), lineWidth: 1))
                .padding(.horizontal, 20)

                ScrollView {
                    VStack(alignment: .leading, spacing: 18) {
                        // Spotlight Hero Card matching Android!
                        VStack(alignment: .leading, spacing: 14) {
                            HStack(spacing: 8) {
                                Text(spotlight.badgeText)
                                    .font(.system(size: 10, weight: .black))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(Color(hex: 0xFFCC00), in: RoundedRectangle(cornerRadius: 4))
                                    .foregroundStyle(Color(hex: 0x101218))
                                Text("\(spotlight.publisher) • \(spotlight.category.uppercased())")
                                    .font(.system(size: 10, weight: .black))
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(Color(hex: spotlight.accentHex).opacity(0.75), in: RoundedRectangle(cornerRadius: 4))
                                    .foregroundStyle(.white)
                                Spacer()
                                Button {
                                    spotlightIndex = (spotlightIndex + 1) % ReadingGuidesCatalog.all.count
                                } label: {
                                    Label("NEXT", systemImage: "shuffle")
                                        .font(.system(size: 10, weight: .black))
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(.white.opacity(0.18), in: Capsule())
                                        .foregroundStyle(.white)
                                }
                                .buttonStyle(.plain)
                            }

                            HStack(alignment: .top, spacing: 14) {
                                RoundedRectangle(cornerRadius: 10)
                                    .fill(Color(hex: spotlight.accentHex).opacity(0.45))
                                    .frame(width: 82, height: 118)
                                    .overlay {
                                        Image(systemName: "sparkles")
                                            .font(.title2)
                                            .foregroundStyle(.white)
                                    }
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(spotlight.title)
                                        .font(.title3.bold())
                                        .foregroundStyle(.white)
                                    Text("\(spotlight.yearRange) • \(spotlight.issueCount) key issues")
                                        .font(.caption.bold())
                                        .foregroundStyle(Color(hex: 0xFFCC00))
                                    Text(spotlight.subtitle)
                                        .font(.subheadline)
                                        .foregroundStyle(.white.opacity(0.88))
                                }
                            }

                            VStack(alignment: .leading, spacing: 4) {
                                Text("WHY YOU SHOULD READ IT")
                                    .font(.system(size: 10, weight: .black))
                                    .foregroundStyle(Color(hex: 0xFFCC00))
                                Text(spotlight.whyReadIt)
                                    .font(.caption)
                                    .foregroundStyle(.white.opacity(0.92))
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(.white.opacity(0.10), in: RoundedRectangle(cornerRadius: 10))

                            Button {
                                // Marks guide started
                            } label: {
                                Label("ADD TO MY GUIDES & START", systemImage: "plus")
                                    .font(.system(size: 12, weight: .black))
                                    .tracking(0.6)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(Color(hex: 0xE62429), in: RoundedRectangle(cornerRadius: 8))
                                    .foregroundStyle(.white)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(16)
                        .background(
                            LinearGradient(
                                colors: [Color(hex: 0x0B1510), Color(hex: spotlight.accentHex).opacity(0.85)],
                                startPoint: .leading,
                                endPoint: .trailing
                            ),
                            in: RoundedRectangle(cornerRadius: 16)
                        )
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.black.opacity(0.6), lineWidth: 1.5))

                        // READ BEFORE THE MOVIE
                        KomnibusSectionHeader(title: "Read Before The Movie", palette: palette, style: prefs.visualStyle)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(movieGuides) { g in
                                    guideStripCard(g)
                                }
                            }
                            .padding(.trailing, 8)
                            .padding(.bottom, 6)
                        }

                        // BROWSE RUNS BY VIBE
                        KomnibusSectionHeader(title: "Browse Runs By Vibe", palette: palette, style: prefs.visualStyle)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(ReadingGuidesCatalog.vibes, id: \.self) { vibe in
                                    komnibusChip(label: vibe, active: selectedVibe == vibe, palette: palette) {
                                        selectedVibe = vibe
                                    }
                                }
                            }
                        }
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 14) {
                                ForEach(ReadingGuidesCatalog.all.filter { selectedVibe == "All Runs" || $0.vibeCategory == selectedVibe }) { g in
                                    guideStripCard(g)
                                }
                            }
                            .padding(.trailing, 8)
                            .padding(.bottom, 6)
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 86)
                }
            }

            komnibusFab(palette: palette) {}
                .padding(20)
        }
    }

    private func guideStripCard(_ g: CuratedGuide) -> some View {
        KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    RoundedRectangle(cornerRadius: 8)
                        .fill(.black.opacity(0.35))
                        .frame(width: 52, height: 74)
                        .overlay { Image(systemName: "book.fill").foregroundStyle(.white) }
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 4) {
                            Text(g.publisher)
                                .font(.system(size: 8, weight: .black))
                                .padding(.horizontal, 5)
                                .padding(.vertical, 2)
                                .background(Color(hex: 0x16A34A), in: RoundedRectangle(cornerRadius: 3))
                                .foregroundStyle(.white)
                            Text(g.badgeText)
                                .font(.system(size: 8, weight: .black))
                                .padding(.horizontal, 5)
                                .padding(.vertical, 2)
                                .background(Color(hex: 0xFFCC00), in: RoundedRectangle(cornerRadius: 3))
                                .foregroundStyle(Color(hex: 0x101218))
                        }
                        Text(g.title)
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(.white)
                            .lineLimit(2)
                    }
                }
                .padding(12)
                .frame(width: 268, alignment: .leading)
                .background(
                    LinearGradient(
                        colors: [Color(hex: 0x0B1510), Color(hex: g.accentHex)],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )

                VStack(alignment: .leading, spacing: 6) {
                    Text("WHY READ IT")
                        .font(.system(size: 9, weight: .black))
                        .foregroundStyle(palette.primary)
                    Text(g.whyReadIt)
                        .font(.caption2)
                        .foregroundStyle(palette.onSurfaceVariant)
                        .lineLimit(3)
                    HStack {
                        Text("\(g.category) • \(g.issueCount) issues")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(palette.onSurfaceVariant)
                        Spacer()
                        Text("+ ADD RUN")
                            .font(.system(size: 10, weight: .black))
                            .foregroundStyle(palette.primary)
                    }
                }
                .padding(12)
                .frame(width: 268, alignment: .leading)
                .background(palette.surface)
            }
        }
    }
}

// MARK: - 5. Sources Screen (1:1 Android ExtensionsScreen.kt!)

public struct SourcesView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @ObservedObject private var pluginManager = QuickJsPluginManager.shared
    @ObservedObject private var mihonEngine = EmbeddedMihonEngine.shared

    @State private var showAddServer = false
    @State private var showAddRepo = false
    @State private var repoUrlInput = ""
    @State private var repoError: String?
    @State private var isAddingRepo = false
    @State private var browsingSource: QuickJsComicSource?
    @State private var browsingMihonSource: SuwayomiSource?
    @State private var extSearch = ""
    @State private var serverName = ""
    @State private var serverUrl = ""
    @State private var serverKind: SelfHostedServerConfig.Kind = .komga
    @State private var testResult: String?

    public var body: some View {
        ZStack(alignment: .bottomTrailing) {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 14) {
                    KomnibusPageTitleBadge(title: "Sources", tag: "HUB", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Image(systemName: "arrow.triangle.2.circlepath")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(palette.onBackground)
                    Button {
                        Task {
                            await pluginManager.refreshRepos()
                            await mihonEngine.startIfNeeded()
                        }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(palette.onBackground)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                // Two wide yellow/secondary pill buttons matching Android!
                HStack(spacing: 12) {
                    Button { showAddServer = true } label: {
                        Label("Add Folder", systemImage: "folder.badge.plus")
                            .font(.subheadline.bold())
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(palette.secondary.opacity(palette.isDark ? 0.25 : 0.42), in: Capsule())
                            .foregroundStyle(palette.onBackground)
                    }
                    .buttonStyle(.plain)

                    Button { showAddServer = true } label: {
                        Label("Komga / OPDS", systemImage: "cloud.fill")
                            .font(.subheadline.bold())
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(palette.secondary.opacity(palette.isDark ? 0.25 : 0.42), in: Capsule())
                            .foregroundStyle(palette.onBackground)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)

                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        KomnibusSectionHeader(
                            title: "Active Sources (\(1 + prefs.selfHostedServers.count + pluginManager.installedSources.count + mihonEngine.sources.count))",
                            palette: palette,
                            style: prefs.visualStyle
                        )

                        // Local Comics row
                        HStack(spacing: 14) {
                            Image(systemName: "folder.fill")
                                .font(.title3)
                                .foregroundStyle(palette.onSurfaceVariant)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Local Comics")
                                    .font(.headline)
                                    .foregroundStyle(palette.onBackground)
                                Text("LOCAL • Tap to browse catalog")
                                    .font(.caption)
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .foregroundStyle(palette.onSurfaceVariant)
                        }
                        .padding(14)
                        .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))

                        ForEach(mihonEngine.sources) { src in
                            Button {
                                browsingMihonSource = src
                            } label: {
                                HStack(spacing: 14) {
                                    Image(systemName: "bolt.shield.fill")
                                        .font(.title3)
                                        .foregroundStyle(palette.primary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(src.name)
                                            .font(.headline)
                                            .foregroundStyle(palette.onBackground)
                                        Text("MIHON • \(src.lang.uppercased()) • Tap to browse catalog")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .foregroundStyle(palette.onSurfaceVariant)
                                }
                                .padding(14)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                            }
                            .buttonStyle(.plain)
                        }

                        ForEach(pluginManager.installedSources) { src in
                            Button {
                                browsingSource = src
                            } label: {
                                HStack(spacing: 14) {
                                    Image(systemName: "puzzlepiece.extension.fill")
                                        .font(.title3)
                                        .foregroundStyle(palette.primary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(src.name)
                                            .font(.headline)
                                            .foregroundStyle(palette.onBackground)
                                        Text("QUICKJS • \(src.language.uppercased()) • Tap to browse catalog")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Spacer()
                                    Button {
                                        pluginManager.uninstallPlugin(id: src.id)
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    .buttonStyle(.plain)
                                    Image(systemName: "chevron.right")
                                        .foregroundStyle(palette.onSurfaceVariant)
                                }
                                .padding(14)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                            }
                            .buttonStyle(.plain)
                        }

                        ForEach(prefs.selfHostedServers) { srv in
                            HStack(spacing: 14) {
                                Image(systemName: "server.rack")
                                    .font(.title3)
                                    .foregroundStyle(palette.secondary)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("\(srv.name) (\(srv.kind.rawValue))")
                                        .font(.headline)
                                        .foregroundStyle(palette.onBackground)
                                    Text(srv.baseUrl)
                                        .font(.caption)
                                        .foregroundStyle(palette.onSurfaceVariant)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                            .padding(14)
                            .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                        }

                        KomnibusSectionHeader(
                            title: "Subscribed Open Repositories",
                            palette: palette,
                            style: prefs.visualStyle
                        )

                        if let err = mihonEngine.lastError ?? pluginManager.lastError, !err.isEmpty {
                            Text(err)
                                .font(.caption)
                                .foregroundStyle(.white)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(Color.red.opacity(0.85), in: RoundedRectangle(cornerRadius: 8))
                        }

                        if prefs.subscribedQuickJsRepos.isEmpty && mihonEngine.extensionRepos.isEmpty {
                            komnibusEmptyCard(
                                icon: "circle.hexagongrid.fill",
                                title: "No Repositories Added Yet",
                                subtitle: "Add Mihon APK repos (Keiyoushi index.min.json) or QuickJS plugin repos using the + button.",
                                buttonLabel: "Add Repository URL",
                                palette: palette,
                                style: prefs.visualStyle,
                                onButton: {
                                    repoError = nil
                                    showAddRepo = true
                                }
                            )
                        } else {
                            ForEach(mihonEngine.extensionRepos, id: \.self) { repoUrl in
                                HStack(spacing: 12) {
                                    Image(systemName: "bolt.shield.fill")
                                        .font(.title3)
                                        .foregroundStyle(palette.primary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Mihon Extension Repo")
                                            .font(.headline)
                                            .foregroundStyle(palette.onBackground)
                                        Text(repoUrl)
                                            .font(.caption2)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    Button {
                                        Task { await mihonEngine.removeMihonRepo(repoUrl) }
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(14)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                            }

                            ForEach(prefs.subscribedQuickJsRepos) { repo in
                                HStack(spacing: 12) {
                                    Image(systemName: "circle.hexagongrid.fill")
                                        .font(.title3)
                                        .foregroundStyle(palette.secondary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(repo.name)
                                            .font(.headline)
                                            .foregroundStyle(palette.onBackground)
                                        Text(repo.indexUrl)
                                            .font(.caption2)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    Button {
                                        pluginManager.removeRepo(id: repo.id)
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(14)
                                .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                            }

                            if !pluginManager.availablePlugins.isEmpty {
                                KomnibusSectionHeader(
                                    title: "Available Plugins (\(pluginManager.availablePlugins.count))",
                                    palette: palette,
                                    style: prefs.visualStyle
                                )

                                ForEach(pluginManager.availablePlugins) { pkg in
                                    let installed = pluginManager.isInstalled(pluginId: pkg.id)
                                    HStack(spacing: 12) {
                                        Image(systemName: "puzzlepiece.extension")
                                            .font(.title3)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(pkg.name)
                                                .font(.subheadline.bold())
                                                .foregroundStyle(palette.onBackground)
                                            Text("v\(pkg.versionName) • \(pkg.languages.joined(separator: ", ").uppercased())")
                                                .font(.caption2)
                                                .foregroundStyle(palette.onSurfaceVariant)
                                        }
                                        Spacer()
                                        Button {
                                            Task {
                                                do {
                                                    try await pluginManager.installPlugin(pkg)
                                                } catch {
                                                    pluginManager.lastError = error.localizedDescription
                                                }
                                            }
                                        } label: {
                                            Text(installed ? "Installed" : "Install")
                                                .font(.caption.bold())
                                                .padding(.horizontal, 12)
                                                .padding(.vertical, 6)
                                                .background(
                                                    installed ? Color.green.opacity(0.25) : palette.primary,
                                                    in: Capsule()
                                                )
                                                .foregroundStyle(installed ? Color.green : palette.onPrimary)
                                        }
                                        .buttonStyle(.plain)
                                        .disabled(installed || pluginManager.isLoading)
                                    }
                                    .padding(12)
                                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                                }
                            }

                            if !mihonEngine.extensions.isEmpty {
                                let filtered = mihonEngine.extensions.filter { ext in
                                    extSearch.isEmpty ||
                                        ext.name.localizedCaseInsensitiveContains(extSearch) ||
                                        ext.pkgName.localizedCaseInsensitiveContains(extSearch)
                                }
                                KomnibusSectionHeader(
                                    title: "Mihon Extensions (\(filtered.count))",
                                    palette: palette,
                                    style: prefs.visualStyle
                                )
                                TextField("Filter extensions (e.g. BatCave)...", text: $extSearch)
                                    .padding(10)
                                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                    .foregroundStyle(palette.onBackground)

                                ForEach(filtered.prefix(60)) { ext in
                                    HStack(spacing: 12) {
                                        Image(systemName: ext.isInstalled ? "checkmark.shield.fill" : "shippingbox.fill")
                                            .font(.title3)
                                            .foregroundStyle(ext.isInstalled ? Color.green : palette.onSurfaceVariant)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(ext.name)
                                                .font(.subheadline.bold())
                                                .foregroundStyle(palette.onBackground)
                                            Text("v\(ext.versionName) • \(ext.lang.uppercased())")
                                                .font(.caption2)
                                                .foregroundStyle(palette.onSurfaceVariant)
                                        }
                                        Spacer()
                                        Button {
                                            Task {
                                                do {
                                                    if ext.isInstalled {
                                                        try await mihonEngine.uninstallExtension(ext)
                                                    } else {
                                                        try await mihonEngine.installExtension(ext)
                                                    }
                                                } catch {
                                                    mihonEngine.lastError = error.localizedDescription
                                                }
                                            }
                                        } label: {
                                            Text(ext.isInstalled ? "Uninstall" : "Install")
                                                .font(.caption.bold())
                                                .padding(.horizontal, 12)
                                                .padding(.vertical, 6)
                                                .background(
                                                    ext.isInstalled ? palette.surface : palette.primary,
                                                    in: Capsule()
                                                )
                                                .foregroundStyle(ext.isInstalled ? palette.onBackground : palette.onPrimary)
                                        }
                                        .buttonStyle(.plain)
                                        .disabled(mihonEngine.isBusy)
                                    }
                                    .padding(12)
                                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 86)
                }
            }

            komnibusFab(palette: palette) {
                repoError = nil
                showAddRepo = true
            }
            .padding(20)
        }
        .task {
            await mihonEngine.startIfNeeded()
            if ProcessInfo.processInfo.arguments.contains("--mihon-browse-first"),
               browsingMihonSource == nil,
               let first = mihonEngine.sources.first(where: { $0.name.localizedCaseInsensitiveContains("BatCave") }) ?? mihonEngine.sources.first {
                browsingMihonSource = first
            }
        }
        .fullScreenCover(item: $browsingMihonSource) { src in
            SuwayomiBrowseView(source: src, client: mihonEngine.client, palette: palette)
                .environmentObject(prefs)
        }
        .fullScreenCover(item: $browsingSource) { src in
            SourceBrowseView(source: src, palette: palette)
                .environmentObject(prefs)
        }
        .sheet(isPresented: $showAddRepo) {
            NavigationStack {
                Form {
                    Section("Extension Repository URL") {
                        TextField("https://.../index.pb or index.min.json", text: $repoUrlInput)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        Text("Supports Mihon/Keiyoushi index.pb / index.min.json repos (via the embedded Mihon engine) and Komnibus QuickJS index.json repos.")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Section("Mihon Engine Status") {
                        HStack {
                            Text("Local Engine")
                            Spacer()
                            Text(mihonEngine.state.label)
                                .foregroundStyle(mihonEngine.state == .running ? .green : .secondary)
                        }
                        TextField("Suwayomi URL (default localhost)", text: $mihonEngine.baseUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                    if let repoError {
                        Section {
                            Text(repoError)
                                .font(.caption)
                                .foregroundStyle(.red)
                        }
                    }
                    Section {
                        Button {
                            Task {
                                isAddingRepo = true
                                repoError = nil
                                do {
                                    if EmbeddedMihonEngine.looksLikeMihonRepoUrl(repoUrlInput) {
                                        try await mihonEngine.addMihonRepo(repoUrlInput)
                                    } else {
                                        do {
                                            try await pluginManager.addRepo(indexUrl: repoUrlInput)
                                        } catch QuickJsError.mihonApkRepoNotSupported {
                                            try await mihonEngine.addMihonRepo(repoUrlInput)
                                        }
                                    }
                                    repoUrlInput = ""
                                    showAddRepo = false
                                } catch {
                                    repoError = error.localizedDescription
                                }
                                isAddingRepo = false
                            }
                        } label: {
                            HStack {
                                if isAddingRepo {
                                    ProgressView()
                                }
                                Text(isAddingRepo ? "Validating..." : "Add Repository")
                            }
                        }
                        .disabled(isAddingRepo || repoUrlInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
                .navigationTitle("Add Plugin Repo")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showAddRepo = false }
                    }
                }
            }
        }
        .sheet(isPresented: $showAddServer) {
            NavigationStack {
                Form {
                    Picker("Type", selection: $serverKind) {
                        ForEach(SelfHostedServerConfig.Kind.allCases, id: \.self) { k in
                            Text(k.rawValue).tag(k)
                        }
                    }
                    TextField("Server Name", text: $serverName)
                    TextField("https://comics.example.com", text: $serverUrl)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Test & Save Server") {
                        Task {
                            let client = SelfHostedClient()
                            let ok = (try? await client.testConnection(baseUrl: serverUrl, authHeader: nil)) ?? false
                            let cfg = SelfHostedServerConfig(
                                name: serverName.isEmpty ? serverKind.rawValue : serverName,
                                kind: serverKind,
                                baseUrl: serverUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                                username: ""
                            )
                            prefs.selfHostedServers.append(cfg)
                            testResult = ok ? "Connected and saved!" : "Saved (server unreachable right now)."
                            showAddServer = false
                        }
                    }
                    .disabled(serverUrl.trimmingCharacters(in: .whitespaces).isEmpty)
                    if let testResult { Text(testResult).font(.caption) }
                }
                .navigationTitle("Add Server")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showAddServer = false }
                    }
                }
            }
        }
    }
}

// MARK: - Sheets

public struct GlobalSearchSheet: View {
    public let palette: KomnibusPaletteSpec
    public let works: [Work]
    public var onSelectWork: (Work) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    public var body: some View {
        NavigationStack {
            List {
                let matchingWorks = works.filter { query.isEmpty || $0.title.localizedCaseInsensitiveContains(query) }
                if !matchingWorks.isEmpty {
                    Section("Library") {
                        ForEach(matchingWorks) { w in
                            Button(w.title) { onSelectWork(w) }
                        }
                    }
                }
                let matchingGuides = ReadingGuidesCatalog.all.filter {
                    query.isEmpty || $0.title.localizedCaseInsensitiveContains(query) || $0.subtitle.localizedCaseInsensitiveContains(query)
                }
                if !matchingGuides.isEmpty {
                    Section("Reading Guides") {
                        ForEach(matchingGuides) { g in
                            VStack(alignment: .leading) {
                                Text(g.title).font(.subheadline.bold())
                                Text(g.subtitle).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: "Search comics, guides, pull list…")
            .navigationTitle("Global Search")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .preferredColorScheme(palette.isDark ? .dark : .light)
    }
}

public struct AppearanceSheet: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    public var body: some View {
        NavigationStack {
            Form {
                Section("Theme Mode") {
                    Picker("Mode", selection: $prefs.themeMode) {
                        ForEach(ThemeColorMode.allCases, id: \.self) { m in
                            Text(m.displayName).tag(m)
                        }
                    }
                    .pickerStyle(.segmented)
                    Picker("Visual Style", selection: $prefs.visualStyle) {
                        ForEach(AppVisualStyle.allCases, id: \.self) { s in
                            Text(s.displayName).tag(s)
                        }
                    }
                    .pickerStyle(.segmented)
                    Toggle("E-Ink Mode", isOn: $prefs.eInkModeEnabled)
                }
                Section("Dark Hero Palettes") {
                    ForEach(KomnibusPalettes.darkPalettes) { spec in
                        Button {
                            prefs.darkPaletteId = spec.id
                            prefs.themeMode = .dark
                        } label: {
                            HStack {
                                Circle().fill(spec.primary).frame(width: 18, height: 18)
                                Circle().fill(spec.secondary).frame(width: 14, height: 14)
                                VStack(alignment: .leading) {
                                    Text(spec.displayName).font(.subheadline.bold())
                                    Text(spec.subtitle).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if prefs.darkPaletteId == spec.id {
                                    Image(systemName: "checkmark").foregroundStyle(spec.primary)
                                }
                            }
                        }
                    }
                }
                Section("Light Hero Palettes") {
                    ForEach(KomnibusPalettes.lightPalettes) { spec in
                        Button {
                            prefs.lightPaletteId = spec.id
                            prefs.themeMode = .light
                        } label: {
                            HStack {
                                Circle().fill(spec.primary).frame(width: 18, height: 18)
                                Circle().fill(spec.secondary).frame(width: 14, height: 14)
                                VStack(alignment: .leading) {
                                    Text(spec.displayName).font(.subheadline.bold())
                                    Text(spec.subtitle).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if prefs.lightPaletteId == spec.id {
                                    Image(systemName: "checkmark").foregroundStyle(spec.primary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Appearance & Style")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

public struct AppHubSheet: View {
    public let palette: KomnibusPaletteSpec
    public var onOpenSync: () -> Void
    public var onOpenAppearance: () -> Void
    public var onOpenImport: () -> Void
    public var onOpenHistory: () -> Void = {}
    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    public var body: some View {
        NavigationStack {
            List {
                Section("Sync & Library") {
                    Button(action: onOpenSync) {
                        Label("Cross-Device Sync (Wi-Fi QR / GitHub)", systemImage: "arrow.triangle.2.circlepath")
                    }
                    Button(action: onOpenImport) {
                        Label("Import Comic (CBZ / PDF / Folder)", systemImage: "plus.circle")
                    }
                    Button(action: onOpenHistory) {
                        Label("History & Reading Stats", systemImage: "chart.bar.fill")
                    }
                }
                Section("Display & Privacy") {
                    Button(action: onOpenAppearance) {
                        Label("Appearance & Hero Palettes", systemImage: "paintpalette")
                    }
                    Toggle("Incognito Mode", isOn: $prefs.incognitoMode)
                    Toggle("Crisp Ink (Metal GPU Sharpening)", isOn: $prefs.crispInkShaderEnabled)
                    Toggle("AI Panel Upscaler", isOn: $prefs.panelAiUpscaleEnabled)
                }
            }
            .navigationTitle("Komnibus Settings")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
