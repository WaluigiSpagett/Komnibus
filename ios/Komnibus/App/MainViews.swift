import SwiftUI
import UniformTypeIdentifiers

public enum AppTab: String, CaseIterable, Identifiable {
    case home = "Home"
    case library = "Library"
    case pullList = "Pull List"
    case guides = "Guides"
    case sync = "Sync & Party"

    public var id: String { rawValue }
    public var icon: String {
        switch self {
        case .home: return "house.fill"
        case .library: return "books.vertical.fill"
        case .pullList: return "calendar"
        case .guides: return "map.fill"
        case .sync: return "arrow.triangle.2.circlepath"
        }
    }
}

public struct RootNavigationView: View {
    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var selectedTab: AppTab? = .home

    public var body: some View {
        Group {
            if sizeClass == .regular {
                NavigationSplitView {
                    List(AppTab.allCases, selection: $selectedTab) { tab in
                        Label(tab.rawValue, systemImage: tab.icon)
                            .tag(tab)
                    }
                    .navigationTitle("Komnibus")
                } detail: {
                    tabContent(for: selectedTab ?? .home)
                }
            } else {
                TabView(selection: Binding(
                    get: { selectedTab ?? .home },
                    set: { selectedTab = $0 }
                )) {
                    ForEach(AppTab.allCases) { tab in
                        NavigationStack {
                            tabContent(for: tab)
                        }
                        .tabItem {
                            Label(tab.rawValue, systemImage: tab.icon)
                        }
                        .tag(tab)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func tabContent(for tab: AppTab) -> some View {
        switch tab {
        case .home: HomeView()
        case .library: LibraryView()
        case .pullList: PullListView()
        case .guides: ReadingGuidesView()
        case .sync: SyncAndPartyHubView()
        }
    }
}

public struct HomeView: View {
    @EnvironmentObject private var prefs: PreferencesStore
    @State private var works: [Work] = []
    @State private var showImporter = false
    @State private var activeReaderItem: (Work, Entry, ComicPageSource)?

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                HStack {
                    VStack(alignment: .leading) {
                        Text("Komnibus")
                            .font(.largeTitle.bold())
                        Text(prefs.incognitoMode ? "Incognito Mode Active" : "Your Comics, Your Devices")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Toggle("Incognito", isOn: $prefs.incognitoMode)
                        .labelsHidden()
                    Button {
                        showImporter = true
                    } label: {
                        Label("Import Comic", systemImage: "plus.circle.fill")
                    }
                    .buttonStyle(.borderedProminent)
                }

                if !works.isEmpty {
                    Text("Continue Reading")
                        .font(.title3.bold())
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 150))], spacing: 14) {
                        ForEach(works) { work in
                            Button {
                                openWork(work)
                            } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    RoundedRectangle(cornerRadius: 12)
                                        .fill(Color.accentColor.opacity(0.18))
                                        .frame(height: 180)
                                        .overlay {
                                            Image(systemName: "book.closed.fill")
                                                .font(.largeTitle)
                                                .foregroundStyle(Color.accentColor)
                                        }
                                    Text(work.title)
                                        .font(.headline)
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                } else {
                    ContentUnavailableView(
                        "No Comics Imported Yet",
                        systemImage: "books.vertical",
                        description: Text("Tap Import Comic to open a CBZ or PDF from Files, or sync from your Android device via Wi-Fi QR.")
                    )
                }
            }
            .padding()
        }
        .navigationTitle("Home")
        .onAppear { reloadWorks() }
        .fileImporter(
            isPresented: $showImporter,
            allowedContentTypes: [.zip, .pdf, .folder],
            allowsMultipleSelection: true
        ) { result in
            if case .success(let urls) = result {
                importLocalFiles(urls)
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { activeReaderItem != nil },
            set: { if !$0 { activeReaderItem = nil } }
        )) {
            if let item = activeReaderItem {
                ReaderView(work: item.0, entry: item.1, source: item.2)
                    .environmentObject(prefs)
            }
        }
    }

    private func reloadWorks() {
        works = (try? AppDatabase.shared.fetchAllWorks()) ?? []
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

    private func openWork(_ work: Work) {
        let entries = (try? AppDatabase.shared.fetchEntries(forWorkId: work.id)) ?? []
        let entry = entries.first ?? Entry(workId: work.id, title: work.title, localBookmarkData: work.localBookmarkData)
        guard let bm = entry.localBookmarkData ?? work.localBookmarkData else { return }
        var isStale = false
        guard let url = try? URL(resolvingBookmarkData: bm, options: [], relativeTo: nil, bookmarkDataIsStale: &isStale) else { return }
        _ = url.startAccessingSecurityScopedResource()
        if let source = try? LocalArchivePageSource(url: url) {
            activeReaderItem = (work, entry, source)
        }
    }
}

public struct LibraryView: View {
    @State private var works: [Work] = []

    public var body: some View {
        List(works) { work in
            VStack(alignment: .leading) {
                Text(work.title).font(.headline)
                Text(work.format.rawValue).font(.caption).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("Library")
        .onAppear {
            works = (try? AppDatabase.shared.fetchAllWorks()) ?? []
        }
    }
}

public struct PullListView: View {
    public var body: some View {
        List(PullListCatalog.defaultMainstream) { item in
            HStack {
                VStack(alignment: .leading) {
                    Text(item.title).font(.headline)
                    Text(item.publisher).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Text(item.releaseDate).font(.caption).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("This Week's Pull List")
    }
}

public struct ReadingGuidesView: View {
    public var body: some View {
        List(ReadingGuidesCatalog.all) { guide in
            Section {
                ForEach(Array(guide.steps.enumerated()), id: \.offset) { idx, step in
                    Text("\(idx + 1). \(step)")
                }
            } header: {
                VStack(alignment: .leading) {
                    Text(guide.title).font(.headline)
                    Text(guide.subtitle).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("Reading Guides")
    }
}

public struct SyncAndPartyHubView: View {
    @State private var showCrossDeviceSheet = false
    @State private var showNotesPartySheet = false

    public var body: some View {
        List {
            Section("Cross-Device Sync") {
                Button {
                    showCrossDeviceSheet = true
                } label: {
                    Label("Wi-Fi QR & GitHub Sync", systemImage: "qrcode.viewfinder")
                }
            }
            Section("Notes Party") {
                Button {
                    showNotesPartySheet = true
                } label: {
                    Label("Manage Notes Party", systemImage: "note.text")
                }
            }
        }
        .navigationTitle("Sync & Party")
        .sheet(isPresented: $showCrossDeviceSheet) {
            CrossDeviceSyncSheet()
        }
        .sheet(isPresented: $showNotesPartySheet) {
            NotesPartySheet()
        }
    }
}
