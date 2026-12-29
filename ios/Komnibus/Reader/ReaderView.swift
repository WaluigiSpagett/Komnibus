import SwiftUI

public struct ReaderView: View {
    public let work: Work
    public let entry: Entry
    public let source: ComicPageSource
    public var palette: KomnibusPaletteSpec?

    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    @State private var currentPage: Int
    @State private var decodedPage: DecodedPage?
    @State private var readingMode: ReadingMode = .singlePageLtr
    @State private var showHud = true
    @State private var showSettings = false
    @State private var placingStickyMode = false
    @State private var pageNotes: [PageNote] = []
    @State private var pageVisualHashes: [Int: Int64] = [:]
    @State private var activeInlineDraftPoint: CGPoint?
    @State private var inlineDraftStrokes: [InkStroke] = []
    @State private var selectedNoteThread: PageNote?
    @State private var panels: [PanelBox] = []
    @State private var panelStops: [SmartPanelStop] = [.fullPageOverview]
    @State private var currentStopIndex: Int = 0
    @State private var startAtLastStopOnLoad: Bool = false
    @State private var lastViewportSize: CGSize = CGSize(width: 1024, height: 768)
    @State private var pipeline: PageBitmapPipeline?

    public init(work: Work, entry: Entry, source: ComicPageSource, palette: KomnibusPaletteSpec? = nil) {
        self.work = work
        self.entry = entry
        self.source = source
        self.palette = palette
        self._currentPage = State(initialValue: max(0, min(entry.lastPageRead, max(0, source.pageCount - 1))))
    }

    private var activePalette: KomnibusPaletteSpec {
        palette ?? KomnibusPalettes.resolve(
            isDark: true,
            lightId: prefs.lightPaletteId,
            darkId: prefs.darkPaletteId,
            eInkMode: prefs.eInkModeEnabled
        )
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
                            .modifier(ReaderColorFilterModifier(filter: prefs.readerColorFilter))
                            .modifier(CrispInkViewModifier(enabled: prefs.crispInkShaderEnabled))
                            .scaleEffect(smartPanelPose.scale)
                            .offset(x: smartPanelPose.tx, y: smartPanelPose.ty)
                            .animation(.easeInOut(duration: 0.22), value: currentStopIndex)
                            .onAppear {
                                lastViewportSize = geo.size
                                recomputeStops()
                            }
                            .onChange(of: geo.size) { _, newSize in
                                lastViewportSize = newSize
                                recomputeStops()
                            }
                            .onTapGesture { location in
                                if placingStickyMode {
                                    activeInlineDraftPoint = CGPoint(
                                        x: max(0.08, min(0.92, location.x / max(1, geo.size.width))),
                                        y: max(0.08, min(0.92, location.y / max(1, geo.size.height)))
                                    )
                                    inlineDraftStrokes = []
                                    placingStickyMode = false
                                } else {
                                    handleTap(at: location, in: geo.size)
                                }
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
                ProgressView().tint(.white)
            }

            if readingMode.isSmartPanel && !showHud && !panelStops.isEmpty {
                VStack {
                    Spacer()
                    HStack(spacing: 6) {
                        Image(systemName: "sparkles")
                            .font(.caption2)
                        let label = currentStopIndex == 0 ? "Page" : "Panel \(currentStopIndex) / \(max(1, panelStops.count - 1))"
                        Text("\(label) • \(prefs.panelAiUpscaleEnabled ? "AI HD" : "HD")")
                            .font(.caption2.bold())
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(.black.opacity(0.72), in: Capsule())
                    .overlay(Capsule().stroke(activePalette.secondary.opacity(0.6), lineWidth: 1))
                    .padding(.bottom, 18)
                }
            }

            if placingStickyMode {
                VStack {
                    Text("Tap anywhere on the page to drop a sticky note")
                        .font(.caption.bold())
                        .foregroundStyle(.white)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(activePalette.primary, in: Capsule())
                        .padding(.top, 76)
                    Spacer()
                }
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
        .sheet(item: $selectedNoteThread) { note in
            NoteThreadSheet(note: note, palette: activePalette) {
                reloadNotes()
            }
        }
    }

    private var smartPanelPose: SmartPanelCameraPose {
        guard readingMode.isSmartPanel, panelStops.indices.contains(currentStopIndex) else {
            return .fullPage
        }
        return panelStops[currentStopIndex].pose
    }

    private func recomputeStops() {
        guard let img = decodedPage?.image, let cg = img.cgImage else {
            panelStops = [.fullPageOverview]
            currentStopIndex = 0
            return
        }
        panelStops = SmartPanelNavigationPlanner.planStops(
            panels: panels,
            imageWidth: CGFloat(cg.width),
            imageHeight: CGFloat(cg.height),
            viewportWidth: lastViewportSize.width,
            viewportHeight: lastViewportSize.height
        )
        if startAtLastStopOnLoad {
            currentStopIndex = max(0, panelStops.count - 1)
            startAtLastStopOnLoad = false
        } else {
            currentStopIndex = min(currentStopIndex, max(0, panelStops.count - 1))
        }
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
        if readingMode.isSmartPanel {
            let result = SmartPanelNavigationPlanner.resolveStepNavigation(
                currentPage: currentPage,
                pageCount: source.pageCount,
                stopIndex: currentStopIndex,
                stopCount: panelStops.count,
                delta: 1
            )
            applyStepResult(result)
            return
        }
        let next = readingMode.isRtl ? currentPage - 1 : currentPage + 1
        if next >= 0 && next < source.pageCount {
            currentPage = next
        }
    }

    private func stepBackward() {
        if readingMode.isSmartPanel {
            let result = SmartPanelNavigationPlanner.resolveStepNavigation(
                currentPage: currentPage,
                pageCount: source.pageCount,
                stopIndex: currentStopIndex,
                stopCount: panelStops.count,
                delta: -1
            )
            applyStepResult(result)
            return
        }
        let prev = readingMode.isRtl ? currentPage + 1 : currentPage - 1
        if prev >= 0 && prev < source.pageCount {
            currentPage = prev
        }
    }

    private func applyStepResult(_ result: SmartPanelStepResult) {
        switch result {
        case .moveStop(let idx):
            currentStopIndex = idx
        case .changePage(let pageIdx, let atLast):
            startAtLastStopOnLoad = atLast
            currentPage = pageIdx
        case .noOp:
            break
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
                panels = SmartPanelEngine.detectPanels(in: loaded.image, pageIndex: currentPage, isRtl: readingMode.isRtl)
                recomputeStops()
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
        let key = entry.externalKey.isEmpty ? work.id : entry.externalKey
        pageNotes = (try? AppDatabase.shared.fetchNotes(canonicalIssueKey: key)) ?? []
    }

    @ViewBuilder
    private func notesOverlay(in size: CGSize) -> some View {
        if prefs.stickyNoteVisibilityMode != .hidden {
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
            let unmatched = currentNotes.filter { n in !matched.contains(where: { $0.id == n.id }) }

            ForEach(matched) { note in
                Button {
                    selectedNoteThread = note
                } label: {
                    if prefs.stickyNoteVisibilityMode == .pinsOnly {
                        Circle()
                            .fill(Color(hex: UInt32(truncatingIfNeeded: note.authorColorHex)))
                            .frame(width: 22, height: 22)
                            .overlay(Circle().stroke(.white, lineWidth: 2))
                            .shadow(radius: 4)
                    } else {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(note.authorName)
                                .font(.caption2.bold())
                                .foregroundStyle(.secondary)
                            if !note.body.isEmpty {
                                Text(note.body)
                                    .font(.caption)
                                    .lineLimit(3)
                            }
                            if !note.inkStrokes.isEmpty {
                                InkStrokesPreview(strokes: note.inkStrokes)
                                    .frame(width: 140, height: 80)
                            }
                        }
                        .padding(8)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(Color(hex: UInt32(truncatingIfNeeded: note.authorColorHex)).opacity(0.8), lineWidth: 1.4)
                        )
                    }
                }
                .buttonStyle(.plain)
                .position(x: CGFloat(note.xNorm) * size.width, y: CGFloat(note.yNorm) * size.height)
            }

            if !unmatched.isEmpty {
                VStack {
                    Spacer()
                    HStack(spacing: 8) {
                        ForEach(unmatched.prefix(3)) { note in
                            Button {
                                selectedNoteThread = note
                            } label: {
                                Text("Unmatched note (\(String(note.authorName.prefix(6))))")
                                    .font(.caption2.bold())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(.black.opacity(0.75), in: Capsule())
                                    .overlay(Capsule().stroke(.orange.opacity(0.8), lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.bottom, showHud ? 78 : 18)
                }
            }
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
                Button("Save") { saveInlineNote(at: pt) }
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
            HStack(spacing: 10) {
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
                Button { cycleVisibilityMode() } label: {
                    Image(systemName: visibilityIcon)
                        .padding(10)
                        .background(.ultraThinMaterial, in: Circle())
                }
                Button { placingStickyMode.toggle() } label: {
                    Image(systemName: "note.text.badge.plus")
                        .padding(10)
                        .background(placingStickyMode ? activePalette.primary : Color.clear, in: Circle())
                        .background(.ultraThinMaterial, in: Circle())
                }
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

    private var visibilityIcon: String {
        switch prefs.stickyNoteVisibilityMode {
        case .fullStickies: return "note.text"
        case .pinsOnly: return "mappin.circle.fill"
        case .hidden: return "eye.slash"
        }
    }

    private func cycleVisibilityMode() {
        switch prefs.stickyNoteVisibilityMode {
        case .fullStickies: prefs.stickyNoteVisibilityMode = .pinsOnly
        case .pinsOnly: prefs.stickyNoteVisibilityMode = .hidden
        case .hidden: prefs.stickyNoteVisibilityMode = .fullStickies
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
                    .onChange(of: readingMode) { _, newMode in
                        prefs.defaultReadingMode = newMode
                        if newMode.isSmartPanel, let img = decodedPage?.image {
                            panels = SmartPanelEngine.detectPanels(in: img, pageIndex: currentPage, isRtl: newMode.isRtl)
                            recomputeStops()
                        }
                    }
                }
                Section("Zoom Sharpness & AI Upscaling") {
                    Toggle("Crisp Ink (Metal GPU Sharpening)", isOn: $prefs.crispInkShaderEnabled)
                    Toggle("AI Panel Upscaler (Smart Panel)", isOn: $prefs.panelAiUpscaleEnabled)
                }
                Section("Color Filter") {
                    Picker("Filter", selection: $prefs.readerColorFilter) {
                        Text("Normal").tag("NORMAL")
                        Text("Sepia").tag("SEPIA")
                        Text("Warm Night").tag("WARM")
                        Text("Dim").tag("DIM")
                        Text("Invert").tag("INVERT")
                    }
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

private struct ReaderColorFilterModifier: ViewModifier {
    let filter: String

    func body(content: Content) -> some View {
        switch filter {
        case "SEPIA":
            content.colorMultiply(Color(hex: 0xF5E6C8))
        case "WARM":
            content.colorMultiply(Color(hex: 0xFFD9B3))
        case "DIM":
            content.brightness(-0.22)
        case "INVERT":
            content.colorInvert()
        default:
            content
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
