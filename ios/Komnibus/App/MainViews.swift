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
                // 1:1 Android expanded NavigationRail on iPad
                HStack(spacing: 0) {
                    VStack(spacing: 10) {
                        Spacer().frame(height: 18)
                        ForEach(AppTab.allCases) { tab in
                            let isSelected = selectedTab == tab
                            Button {
                                selectedTab = tab
                            } label: {
                                VStack(spacing: 5) {
                                    ZStack {
                                        if isSelected {
                                            Capsule()
                                                .fill(palette.primary.opacity(palette.isDark ? 0.28 : 0.16))
                                                .frame(width: 58, height: 34)
                                                .overlay(
                                                    Capsule()
                                                        .stroke(
                                                            prefs.visualStyle == .comicHero
                                                                ? (palette.isDark ? palette.secondary.opacity(0.8) : palette.primary)
                                                                : Color.clear,
                                                            lineWidth: 1.4
                                                        )
                                                )
                                        }
                                        Image(systemName: tab.icon)
                                            .font(.system(size: 18, weight: isSelected ? .bold : .medium))
                                            .foregroundStyle(isSelected ? (palette.isDark ? palette.secondary : palette.primary) : palette.onSurfaceVariant)
                                    }
                                    .frame(width: 58, height: 34)
                                    Text(tab.rawValue)
                                        .font(.system(size: 11, weight: isSelected ? .black : .semibold))
                                        .foregroundStyle(isSelected ? palette.onBackground : palette.onSurfaceVariant)
                                }
                                .padding(.vertical, 6)
                                .frame(width: 78)
                            }
                            .buttonStyle(.plain)
                        }
                        Spacer()
                    }
                    .frame(width: 86)
                    .background(palette.surface.ignoresSafeArea())
                    .overlay(alignment: .trailing) {
                        Rectangle()
                            .fill(palette.outline.opacity(palette.isDark ? 0.8 : 0.25))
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
                                        .font(.system(size: 18, weight: isSelected ? .bold : .medium))
                                        .foregroundStyle(isSelected ? (palette.isDark ? palette.secondary : palette.primary) : palette.onSurfaceVariant)
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 5)
                                        .background(
                                            isSelected ? palette.primary.opacity(palette.isDark ? 0.28 : 0.14) : Color.clear,
                                            in: Capsule()
                                        )
                                    Text(tab.rawValue)
                                        .font(.system(size: 10, weight: isSelected ? .black : .medium))
                                        .foregroundStyle(isSelected ? palette.onBackground : palette.onSurfaceVariant)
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
                            .fill(palette.outline.opacity(palette.isDark ? 0.8 : 0.25))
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
            LibraryView(palette: palette)
        case .pullList:
            PullListView(palette: palette)
        case .guides:
            ReadingGuidesView(palette: palette)
        case .sources:
            SourcesView(palette: palette)
        }
    }
}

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
                .padding(.vertical, 14)

                ScrollView {
                    VStack(alignment: .leading, spacing: 22) {
                        // Section 1: Continue Reading
                        VStack(alignment: .leading, spacing: 10) {
                            KomnibusSectionHeader(
                                title: "Continue Reading",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "Import",
                                onAction: { showImporter = true }
                            )

                            if works.isEmpty {
                                KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 14) {
                                    HStack(spacing: 18) {
                                        RoundedRectangle(cornerRadius: 10)
                                            .fill(palette.primary.opacity(0.18))
                                            .frame(width: 78, height: 108)
                                            .overlay {
                                                Image(systemName: "book.closed.fill")
                                                    .font(.system(size: 28))
                                                    .foregroundStyle(palette.secondary)
                                            }
                                            .overlay(
                                                RoundedRectangle(cornerRadius: 10)
                                                    .stroke(palette.primary.opacity(0.5), lineWidth: 1)
                                            )
                                        VStack(alignment: .leading, spacing: 6) {
                                            Text("YOUR LIBRARY IS READY")
                                                .font(.system(size: 14, weight: .black))
                                                .tracking(0.6)
                                                .foregroundStyle(palette.onBackground)
                                            Text("Import CBZ / PDF comics from Files or sync directly from your Android device via Wi-Fi QR.")
                                                .font(.subheadline)
                                                .foregroundStyle(palette.onSurfaceVariant)
                                            HStack(spacing: 10) {
                                                Button {
                                                    showImporter = true
                                                } label: {
                                                    Label("Import Comic", systemImage: "plus")
                                                        .font(.system(size: 12, weight: .bold))
                                                        .padding(.horizontal, 14)
                                                        .padding(.vertical, 8)
                                                        .background(palette.primary, in: RoundedRectangle(cornerRadius: 8))
                                                        .foregroundStyle(palette.onPrimary)
                                                }
                                                .buttonStyle(.plain)

                                                Button {
                                                    showCrossDeviceSheet = true
                                                } label: {
                                                    Label("Sync QR", systemImage: "qrcode.viewfinder")
                                                        .font(.system(size: 12, weight: .bold))
                                                        .padding(.horizontal, 14)
                                                        .padding(.vertical, 8)
                                                        .background(palette.elevated, in: RoundedRectangle(cornerRadius: 8))
                                                        .foregroundStyle(palette.secondary)
                                                        .overlay(
                                                            RoundedRectangle(cornerRadius: 8)
                                                                .stroke(palette.secondary.opacity(0.5), lineWidth: 1)
                                                        )
                                                }
                                                .buttonStyle(.plain)
                                            }
                                            .padding(.top, 4)
                                        }
                                        Spacer()
                                    }
                                    .padding(16)
                                }
                            } else {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(works) { work in
                                            Button {
                                                selectedWorkDetail = work
                                            } label: {
                                                KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                                    VStack(alignment: .leading, spacing: 8) {
                                                        WorkCoverImage(work: work, palette: palette)
                                                            .frame(width: 146, height: 196)
                                                            .clipShape(RoundedRectangle(cornerRadius: 8))
                                                        Text(work.title)
                                                            .font(.system(size: 13, weight: .bold))
                                                            .foregroundStyle(palette.onBackground)
                                                            .lineLimit(2)
                                                            .frame(width: 146, alignment: .leading)
                                                    }
                                                    .padding(10)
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

                        // Section 2: This Week on Your Pull List
                        VStack(alignment: .leading, spacing: 10) {
                            KomnibusSectionHeader(
                                title: "This Week on Your Pull List",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "See All",
                                onAction: { onSwitchTab(.pullList) }
                            )
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 14) {
                                    ForEach(livePullReleases.prefix(10)) { item in
                                        let pulled = prefs.pulledItemIds.contains(item.id)
                                        KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                            VStack(alignment: .leading, spacing: 8) {
                                                ZStack(alignment: .topLeading) {
                                                    if let urlStr = item.coverUrl, let url = URL(string: urlStr) {
                                                        AsyncImage(url: url) { phase in
                                                            switch phase {
                                                            case .success(let img):
                                                                img.resizable().scaledToFill()
                                                            default:
                                                                LinearGradient(
                                                                    colors: [palette.primary.opacity(0.45), palette.elevated],
                                                                    startPoint: .topLeading,
                                                                    endPoint: .bottomTrailing
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        LinearGradient(
                                                            colors: [palette.primary.opacity(0.45), palette.elevated],
                                                            startPoint: .topLeading,
                                                            endPoint: .bottomTrailing
                                                        )
                                                    }
                                                    HStack {
                                                        Text(item.publisher.uppercased())
                                                            .font(.system(size: 9, weight: .black))
                                                            .tracking(0.8)
                                                            .foregroundStyle(palette.onSecondary)
                                                            .padding(.horizontal, 6)
                                                            .padding(.vertical, 3)
                                                            .background(palette.secondary, in: RoundedRectangle(cornerRadius: 4))
                                                        Spacer()
                                                        if pulled {
                                                            Image(systemName: "checkmark.circle.fill")
                                                                .foregroundStyle(palette.secondary)
                                                        }
                                                    }
                                                    .padding(8)
                                                }
                                                .frame(width: 148, height: 140)
                                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                                Text(item.title)
                                                    .font(.system(size: 13, weight: .bold))
                                                    .foregroundStyle(palette.onBackground)
                                                    .lineLimit(1)
                                                    .frame(width: 148, alignment: .leading)
                                                Text(item.releaseDate.uppercased())
                                                    .font(.system(size: 10, weight: .bold))
                                                    .foregroundStyle(palette.secondary)
                                            }
                                            .padding(10)
                                        }
                                    }
                                }
                                .padding(.trailing, 8)
                                .padding(.bottom, 6)
                            }
                        }

                        // Section 3: Active Reading Guides
                        VStack(alignment: .leading, spacing: 10) {
                            KomnibusSectionHeader(
                                title: "Active Reading Guides",
                                palette: palette,
                                style: prefs.visualStyle,
                                actionLabel: "All Guides",
                                onAction: { onSwitchTab(.guides) }
                            )
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 290), spacing: 14)], spacing: 14) {
                                ForEach(ReadingGuidesCatalog.all) { guide in
                                    let doneCount = guide.steps.indices.filter { prefs.completedGuideSteps.contains("\(guide.id)_\($0)") }.count
                                    let progress = guide.steps.isEmpty ? 0.0 : Double(doneCount) / Double(guide.steps.count)
                                    Button {
                                        onSwitchTab(.guides)
                                    } label: {
                                        KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                            VStack(alignment: .leading, spacing: 8) {
                                                HStack {
                                                    Text(guide.category.uppercased())
                                                        .font(.system(size: 9, weight: .black))
                                                        .tracking(0.8)
                                                        .foregroundStyle(palette.secondary)
                                                        .padding(.horizontal, 6)
                                                        .padding(.vertical, 3)
                                                        .background(palette.elevated, in: RoundedRectangle(cornerRadius: 4))
                                                    Spacer()
                                                    Text("\(doneCount)/\(guide.steps.count) STEPS")
                                                        .font(.system(size: 10, weight: .black))
                                                        .foregroundStyle(palette.onSurfaceVariant)
                                                }
                                                Text(guide.title)
                                                    .font(.system(size: 15, weight: .black))
                                                    .foregroundStyle(palette.onBackground)
                                                    .multilineTextAlignment(.leading)
                                                Text(guide.subtitle)
                                                    .font(.caption)
                                                    .foregroundStyle(palette.onSurfaceVariant)
                                                    .lineLimit(2)
                                                    .multilineTextAlignment(.leading)
                                                ProgressView(value: progress)
                                                    .tint(palette.primary)
                                            }
                                            .padding(14)
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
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
            AppearanceSheet(palette: palette)
                .environmentObject(prefs)
        }
        .sheet(isPresented: $showNotesPartySheet) {
            NotesPartySheet(palette: palette)
                .environmentObject(prefs)
        }
        .sheet(isPresented: $showCrossDeviceSheet) {
            CrossDeviceSyncSheet(palette: palette)
                .environmentObject(prefs)
        }
        .sheet(isPresented: $showHubSheet) {
            AppHubSheet(
                palette: palette,
                onOpenSync: { showHubSheet = false; showCrossDeviceSheet = true },
                onOpenAppearance: { showHubSheet = false; showAppearanceSheet = true },
                onOpenImport: { showHubSheet = false; showImporter = true },
                onOpenHistory: { showHubSheet = false; showHistorySheet = true }
            )
            .environmentObject(prefs)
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
            }
            .environmentObject(prefs)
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
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.onBackground)
                .frame(width: 38, height: 38)
                .background(palette.surface.opacity(0.9), in: Circle())
                .overlay(Circle().stroke(palette.outline.opacity(0.6), lineWidth: 1))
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

public struct LibraryView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var works: [Work] = []
    @State private var selectedFilter = "All"
    @State private var query = ""
    @State private var showHidden = false
    @State private var selectedWorkDetail: Work?
    @State private var activeReaderItem: (Work, Entry, ComicPageSource)?

    private var filteredWorks: [Work] {
        works.filter { w in
            let wShelves = prefs.workShelves[w.id] ?? []
            if !showHidden && wShelves.contains(where: { prefs.lockedShelves.contains($0) }) {
                return false
            }
            if !query.isEmpty && !w.title.localizedCaseInsensitiveContains(query) {
                return false
            }
            switch selectedFilter {
            case "All": return true
            case "Reading": return prefs.workReadingStatuses[w.id] == .reading
            case "Completed": return prefs.workReadingStatuses[w.id] == .completed
            case "Plan to Read": return prefs.workReadingStatuses[w.id] == .planToRead
            case "On Hold": return prefs.workReadingStatuses[w.id] == .onHold
            default: return wShelves.contains(selectedFilter)
            }
        }
    }

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    KomnibusPageTitleBadge(title: "Library", tag: "VAULT", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Button { showHidden.toggle() } label: {
                        Image(systemName: showHidden ? "lock.open.fill" : "lock.fill")
                            .foregroundStyle(showHidden ? palette.secondary : palette.onSurfaceVariant)
                            .padding(8)
                            .background(palette.surface, in: Circle())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                TextField("Filter library…", text: $query)
                    .padding(10)
                    .background(palette.surface, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.outline, lineWidth: 1))
                    .foregroundStyle(palette.onBackground)
                    .padding(.horizontal, 20)

                ScrollView(.horizontal, showsIndicators: false) {
                    let baseChips = ["All", "Reading", "Completed", "Plan to Read", "On Hold"]
                    let extraShelves = prefs.customShelves.filter { shelf in
                        !baseChips.contains { $0.caseInsensitiveCompare(shelf) == .orderedSame }
                    }
                    let chips = baseChips + extraShelves
                    HStack(spacing: 8) {
                        ForEach(chips, id: \.self) { chip in
                            let active = selectedFilter == chip
                            Button { selectedFilter = chip } label: {
                                Text(chip.uppercased())
                                    .font(.system(size: 10, weight: .black))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(active ? palette.primary : palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                    .foregroundStyle(active ? palette.onPrimary : palette.onSurfaceVariant)
                                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(active ? palette.secondary : palette.outline, lineWidth: 1.2))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                }

                ScrollView {
                    if filteredWorks.isEmpty {
                        Text(works.isEmpty ? "Import comics from Home to build your library." : "No comics match this filter.")
                            .foregroundStyle(palette.onSurfaceVariant)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 20)
                            .padding(.top, 24)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 14)], spacing: 14) {
                            ForEach(filteredWorks) { work in
                                Button {
                                    selectedWorkDetail = work
                                } label: {
                                    KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                        VStack(alignment: .leading, spacing: 8) {
                                            WorkCoverImage(work: work, palette: palette)
                                                .frame(height: 190)
                                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                            Text(work.title)
                                                .font(.system(size: 13, weight: .bold))
                                                .foregroundStyle(palette.onBackground)
                                                .lineLimit(2)
                                        }
                                        .padding(10)
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 20)
                        .padding(.bottom, 24)
                    }
                }
            }
        }
        .onAppear { works = (try? AppDatabase.shared.fetchAllWorks()) ?? [] }
        .sheet(item: $selectedWorkDetail) { work in
            WorkDetailView(work: work, palette: palette) { w, e, src in
                activeReaderItem = (w, e, src)
            }
            .environmentObject(prefs)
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
}

public struct PullListView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var publisherFilter = "All"
    @State private var releases: [LivePullRelease] = PullListService.fallbackReleases()
    @State private var isLoading = false

    private var items: [LivePullRelease] {
        if publisherFilter == "All" { return releases }
        return releases.filter { $0.publisher.caseInsensitiveCompare(publisherFilter) == .orderedSame }
    }

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    KomnibusPageTitleBadge(title: "Pull List", tag: "WEEKLY", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Button {
                        Task { await refresh() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .foregroundStyle(palette.onBackground)
                            .padding(8)
                            .background(palette.surface, in: Circle())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(["All", "Marvel", "DC", "Image", "Indie"], id: \.self) { pub in
                            let active = publisherFilter == pub
                            Button { publisherFilter = pub } label: {
                                Text(pub.uppercased())
                                    .font(.system(size: 10, weight: .black))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(active ? palette.primary : palette.surface, in: RoundedRectangle(cornerRadius: 8))
                                    .foregroundStyle(active ? palette.onPrimary : palette.onSurfaceVariant)
                                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(active ? palette.secondary : palette.outline, lineWidth: 1.2))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                }

                if isLoading {
                    ProgressView()
                        .tint(palette.primary)
                        .padding(.horizontal, 20)
                }

                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 280), spacing: 14)], spacing: 14) {
                        ForEach(items) { item in
                            let pulled = prefs.pulledItemIds.contains(item.id)
                            KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                HStack(spacing: 14) {
                                    ZStack {
                                        palette.primary.opacity(0.25)
                                        if let urlStr = item.coverUrl, let url = URL(string: urlStr) {
                                            AsyncImage(url: url) { phase in
                                                switch phase {
                                                case .success(let img):
                                                    img.resizable().scaledToFill()
                                                default:
                                                    Image(systemName: "calendar").foregroundStyle(palette.secondary)
                                                }
                                            }
                                        } else {
                                            Image(systemName: "calendar").foregroundStyle(palette.secondary)
                                        }
                                    }
                                    .frame(width: 56, height: 78)
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(item.publisher.uppercased())
                                            .font(.system(size: 9, weight: .black))
                                            .foregroundStyle(palette.secondary)
                                        Text(item.title)
                                            .font(.system(size: 15, weight: .bold))
                                            .foregroundStyle(palette.onBackground)
                                            .lineLimit(2)
                                        Text(item.releaseDate)
                                            .font(.caption)
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Spacer()
                                    Button {
                                        var updated = prefs.pulledItemIds
                                        if pulled { updated.remove(item.id) } else { updated.insert(item.id) }
                                        prefs.pulledItemIds = updated
                                    } label: {
                                        Image(systemName: pulled ? "checkmark.circle.fill" : "plus.circle")
                                            .font(.title3)
                                            .foregroundStyle(pulled ? palette.secondary : palette.onSurfaceVariant)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 24)
                }
            }
        }
        .task { await refresh() }
    }

    private func refresh() async {
        isLoading = true
        releases = await PullListService.fetchThisWeek()
        isLoading = false
    }
}

public struct ReadingGuidesView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 14) {
                KomnibusPageTitleBadge(title: "Guides", tag: "DISCOVER", palette: palette, style: prefs.visualStyle)
                    .padding(.horizontal, 20)
                    .padding(.top, 14)
                ScrollView {
                    VStack(spacing: 14) {
                        ForEach(ReadingGuidesCatalog.all) { guide in
                            let doneCount = guide.steps.indices.filter { prefs.completedGuideSteps.contains("\(guide.id)_\($0)") }.count
                            let progress = guide.steps.isEmpty ? 0.0 : Double(doneCount) / Double(guide.steps.count)
                            KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
                                VStack(alignment: .leading, spacing: 8) {
                                    HStack {
                                        Text(guide.category.uppercased())
                                            .font(.system(size: 10, weight: .black))
                                            .foregroundStyle(palette.secondary)
                                        Spacer()
                                        Text("\(doneCount)/\(guide.steps.count) DONE")
                                            .font(.system(size: 10, weight: .black))
                                            .foregroundStyle(palette.onSurfaceVariant)
                                    }
                                    Text(guide.title)
                                        .font(.title3.bold())
                                        .foregroundStyle(palette.onBackground)
                                    Text(guide.subtitle)
                                        .font(.caption)
                                        .foregroundStyle(palette.onSurfaceVariant)
                                    ProgressView(value: progress)
                                        .tint(palette.primary)
                                    Divider().overlay(palette.outline)
                                    ForEach(Array(guide.steps.enumerated()), id: \.offset) { idx, step in
                                        let key = "\(guide.id)_\(idx)"
                                        let done = prefs.completedGuideSteps.contains(key)
                                        Button {
                                            var updated = prefs.completedGuideSteps
                                            if done { updated.remove(key) } else { updated.insert(key) }
                                            prefs.completedGuideSteps = updated
                                        } label: {
                                            HStack(spacing: 10) {
                                                Image(systemName: done ? "checkmark.circle.fill" : "circle")
                                                    .foregroundStyle(done ? palette.secondary : palette.primary)
                                                Text(step)
                                                    .font(.subheadline)
                                                    .strikethrough(done)
                                                    .foregroundStyle(done ? palette.onSurfaceVariant : palette.onBackground)
                                                Spacer()
                                            }
                                            .padding(.vertical, 2)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(14)
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 24)
                }
            }
        }
    }
}

public struct SourcesView: View {
    public let palette: KomnibusPaletteSpec
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var showAddServer = false
    @State private var serverName = ""
    @State private var serverUrl = ""
    @State private var serverKind: SelfHostedServerConfig.Kind = .komga
    @State private var testResult: String?

    public var body: some View {
        ZStack {
            ComicPaperBackdrop(palette: palette, style: prefs.visualStyle, eInkMode: prefs.eInkModeEnabled)
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    KomnibusPageTitleBadge(title: "Sources", tag: "EXTENSIONS", palette: palette, style: prefs.visualStyle)
                    Spacer()
                    Button { showAddServer = true } label: {
                        Label("Add Server", systemImage: "plus")
                            .font(.caption.bold())
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(palette.primary, in: RoundedRectangle(cornerRadius: 8))
                            .foregroundStyle(palette.onPrimary)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 14)

                ScrollView {
                    VStack(spacing: 12) {
                        sourceCard(title: "Local Storage (Files.app)", subtitle: "CBZ, PDF, and image folders with non-destructive bookmarks", icon: "folder.fill")
                        sourceCard(title: "Komnibus JS Extensions", subtitle: "JavaScriptCore sandbox ready for Komnibus JS plugins", icon: "puzzlepiece.extension.fill")

                        if !prefs.selfHostedServers.isEmpty {
                            KomnibusSectionHeader(title: "Self-Hosted Servers", palette: palette, style: prefs.visualStyle)
                            ForEach(prefs.selfHostedServers) { srv in
                                sourceCard(title: "\(srv.name) (\(srv.kind.rawValue))", subtitle: srv.baseUrl, icon: "server.rack")
                            }
                        }
                    }
                    .padding(.horizontal, 20)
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

    private func sourceCard(title: String, subtitle: String, icon: String) -> some View {
        KomnibusCard(palette: palette, style: prefs.visualStyle, cornerRadius: 12) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.title2)
                    .foregroundStyle(palette.secondary)
                    .frame(width: 44, height: 44)
                    .background(palette.elevated, in: RoundedRectangle(cornerRadius: 10))
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.headline).foregroundStyle(palette.onBackground)
                    Text(subtitle).font(.caption).foregroundStyle(palette.onSurfaceVariant)
                }
                Spacer()
            }
            .padding(14)
        }
    }
}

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
