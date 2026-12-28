import SwiftUI

public struct ReaderView: View {
    public let work: Work
    public let entry: Entry
    public let source: ComicPageSource

    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    @State private var currentPage: Int
    @State private var decodedPage: DecodedPage?
    @State private var readingMode: ReadingMode = .singlePageLtr
    @State private var showHud = true
    @State private var showSettings = false
    @State private var pageNotes: [PageNote] = []
    @State private var pageVisualHashes: [Int: Int64] = [:]
    @State private var activeInlineDraftPoint: CGPoint?
    @State private var inlineDraftStrokes: [InkStroke] = []
    @State private var panels: [PanelBox] = []
    @State private var currentPanelIndex: Int = 0
    @State private var pipeline: PageBitmapPipeline?

    public init(work: Work, entry: Entry, source: ComicPageSource) {
        self.work = work
        self.entry = entry
        self.source = source
        self._currentPage = State(initialValue: max(0, min(entry.lastPageRead, max(0, source.pageCount - 1))))
    }

    public var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if let page = decodedPage {
                GeometryReader { geo in
                    ZStack {
                        Image(uiImage: page.image)
                            .resizable()
                            .aspectRatio(contentMode: .fit)
                            .frame(width: geo.size.width, height: geo.size.height)
                            .modifier(CrispInkViewModifier(enabled: prefs.crispInkShaderEnabled))
                            .scaleEffect(smartPanelScale)
                            .offset(smartPanelOffset(in: geo.size))
                            .animation(.easeInOut(duration: 0.22), value: currentPanelIndex)
                            .onTapGesture { location in
                                handleTap(at: location, in: geo.size)
                            }
                            .onLongPressGesture(minimumDuration: 0.45) {
                                activeInlineDraftPoint = CGPoint(x: 0.5, y: 0.5)
                                inlineDraftStrokes = []
                            }

                        notesOverlay(in: geo.size)

                        if let draftPt = activeInlineDraftPoint {
                            inlineStylusStickyCard(at: draftPt, in: geo.size)
                        }
                    }
                }
            } else {
                ProgressView()
                    .tint(.white)
            }

            if showHud {
                hudOverlay
            }
        }
        .navigationBarBackButtonHidden(true)
        .task {
            readingMode = prefs.defaultReadingMode
            pipeline = PageBitmapPipeline(source: source)
            await loadCurrentPage()
            reloadNotes()
        }
        .onChange(of: currentPage) { _, _ in
            Task { await loadCurrentPage() }
        }
        .sheet(isPresented: $showSettings) {
            readerSettingsSheet
        }
    }

    private var smartPanelScale: CGFloat {
        guard readingMode.isSmartPanel, panels.indices.contains(currentPanelIndex) else { return 1.0 }
        let p = panels[currentPanelIndex].rect
        return min(2.8, max(1.0, 0.9 / max(p.width, p.height)))
    }

    private func smartPanelOffset(in size: CGSize) -> CGSize {
        guard readingMode.isSmartPanel, panels.indices.contains(currentPanelIndex) else { return .zero }
        let p = panels[currentPanelIndex].rect
        let cx = p.midX - 0.5
        let cy = p.midY - 0.5
        return CGSize(width: -cx * size.width * smartPanelScale, height: -cy * size.height * smartPanelScale)
    }

    private func handleTap(at point: CGPoint, in size: CGSize) {
        let ratio = point.x / max(1, size.width)
        if ratio < 0.28 {
            stepBackward()
        } else if ratio > 0.72 {
            stepForward()
        } else {
            withAnimation(.easeInOut(duration: 0.18)) {
                showHud.toggle()
            }
        }
    }

    private func stepForward() {
        if readingMode.isSmartPanel && currentPanelIndex + 1 < panels.count {
            currentPanelIndex += 1
            return
        }
        let next = readingMode.isRtl ? currentPage - 1 : currentPage + 1
        if next >= 0 && next < source.pageCount {
            currentPage = next
            currentPanelIndex = 0
        }
    }

    private func stepBackward() {
        if readingMode.isSmartPanel && currentPanelIndex > 0 {
            currentPanelIndex -= 1
            return
        }
        let prev = readingMode.isRtl ? currentPage + 1 : currentPage - 1
        if prev >= 0 && prev < source.pageCount {
            currentPage = prev
            currentPanelIndex = 0
        }
    }

    private func loadCurrentPage() async {
        guard let pipeline else { return }
        if let loaded = await pipeline.loadPage(at: currentPage) {
            decodedPage = loaded
            if let hash = PageVisualHasher.computeFullPageDHashOrNull(image: loaded.image) {
                pageVisualHashes[currentPage] = hash
            }
            if readingMode.isSmartPanel {
                panels = SmartPanelEngine.detectPanels(in: loaded.image, isRtl: readingMode.isRtl)
                currentPanelIndex = 0
            }
            if !prefs.incognitoMode {
                var updated = entry
                updated.lastPageRead = currentPage
                updated.pageCount = source.pageCount
                updated.isRead = currentPage >= max(0, source.pageCount - 1)
                updated.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
                try? AppDatabase.shared.upsertEntry(updated)
            }
        }
    }

    private func reloadNotes() {
        let all = (try? AppDatabase.shared.fetchNotes(canonicalIssueKey: entry.externalKey.isEmpty ? work.id : entry.externalKey)) ?? []
        pageNotes = all
    }

    @ViewBuilder
    private func notesOverlay(in size: CGSize) -> some View {
        let fp = source.computeFastFileFingerprint()
        let activeParty = try? AppDatabase.shared.fetchActiveParty()
        let myAuthorId = activeParty?.authorId ?? "local-reader"
        let currentNotes = pageNotes.filter { $0.pageIndex == currentPage }
        let matched = currentNotes.filter {
            PageVisualHasher.isNoteTrustedForPage(
                note: $0,
                currentPageIndex: currentPage,
                pageHashes: pageVisualHashes,
                myAuthorId: myAuthorId,
                activeFileFingerprint: fp
            )
        }
        ForEach(matched) { note in
            VStack(alignment: .leading, spacing: 4) {
                Text(note.authorName)
                    .font(.caption2.bold())
                    .foregroundStyle(.secondary)
                if !note.body.isEmpty {
                    Text(note.body)
                        .font(.caption)
                }
                if !note.inkStrokes.isEmpty {
                    InkStrokesPreview(strokes: note.inkStrokes)
                        .frame(width: 140, height: 80)
                }
            }
            .padding(8)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10))
            .position(x: CGFloat(note.xNorm) * size.width, y: CGFloat(note.yNorm) * size.height)
        }
    }

    @ViewBuilder
    private func inlineStylusStickyCard(at pt: CGPoint, in size: CGSize) -> some View {
        VStack(spacing: 8) {
            HStack {
                Text("Apple Pencil Note")
                    .font(.caption.bold())
                Spacer()
                Button("Cancel") { activeInlineDraftPoint = nil }
                    .font(.caption)
                Button("Save") {
                    saveInlineNote(at: pt)
                }
                .font(.caption.bold())
            }
            ApplePencilCanvasView(strokes: $inlineDraftStrokes)
                .frame(width: 240, height: 150)
                .background(Color.yellow.opacity(0.22), in: RoundedRectangle(cornerRadius: 8))
        }
        .padding(10)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14))
        .shadow(radius: 10)
        .position(x: pt.x * size.width, y: pt.y * size.height)
    }

    private func saveInlineNote(at pt: CGPoint) {
        let activeParty = try? AppDatabase.shared.fetchActiveParty()
        let note = PageNote(
            partyId: activeParty?.partyId ?? "local-party",
            comicSlug: work.id,
            canonicalIssueKey: entry.externalKey.isEmpty ? work.id : entry.externalKey,
            fileFingerprint: source.computeFastFileFingerprint(),
            seriesTitle: work.title,
            issueLabel: entry.title,
            pageIndex: currentPage,
            xNorm: Float(pt.x),
            yNorm: Float(pt.y),
            pageVisualHash: pageVisualHashes[currentPage],
            authorId: activeParty?.authorId ?? "local-reader",
            authorName: activeParty?.displayName ?? "You",
            authorColorHex: activeParty?.pinColorHex ?? 0xFFD92626,
            body: "",
            inkStrokes: inlineDraftStrokes
        )
        try? AppDatabase.shared.upsertNote(note)
        activeInlineDraftPoint = nil
        inlineDraftStrokes = []
        reloadNotes()
    }

    private var hudOverlay: some View {
        VStack {
            HStack {
                Button { dismiss() } label: {
                    Image(systemName: "chevron.left")
                        .padding(10)
                        .background(.ultraThinMaterial, in: Circle())
                }
                VStack(alignment: .leading) {
                    Text(work.title).font(.headline).lineLimit(1)
                    Text("Page \(currentPage + 1) of \(max(1, source.pageCount))")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Button { showSettings = true } label: {
                    Image(systemName: "slider.horizontal.3")
                        .padding(10)
                        .background(.ultraThinMaterial, in: Circle())
                }
            }
            .padding()
            .background(.ultraThinMaterial)

            Spacer()

            if source.pageCount > 1 {
                HStack {
                    Text("\(currentPage + 1)")
                        .font(.caption.monospacedDigit())
                    Slider(
                        value: Binding(
                            get: { Double(currentPage) },
                            set: { currentPage = Int($0.rounded()) }
                        ),
                        in: 0...Double(max(1, source.pageCount - 1)),
                        step: 1
                    )
                    Text("\(source.pageCount)")
                        .font(.caption.monospacedDigit())
                }
                .padding()
                .background(.ultraThinMaterial)
            }
        }
    }

    private var readerSettingsSheet: some View {
        NavigationStack {
            Form {
                Section("Reading Mode") {
                    Picker("Mode", selection: $readingMode) {
                        ForEach(ReadingMode.allCases, id: \.self) { mode in
                            Text(mode.displayName).tag(mode)
                        }
                    }
                }
                Section("Zoom Sharpness & AI Upscaling") {
                    Toggle("Crisp Ink (Metal GPU Sharpening)", isOn: $prefs.crispInkShaderEnabled)
                    Toggle("AI Panel Upscaler (Smart Panel)", isOn: $prefs.panelAiUpscaleEnabled)
                }
            }
            .navigationTitle("Reader Settings")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { showSettings = false }
                }
            }
        }
    }
}

private struct CrispInkViewModifier: ViewModifier {
    let enabled: Bool

    func body(content: Content) -> some View {
        if enabled {
            content.layerEffect(
                ShaderLibrary.crispInk(.float(0.65)),
                maxSampleOffset: CGSize(width: 2, height: 2)
            )
        } else {
            content
        }
    }
}
