import SwiftUI

public struct CrossDeviceSyncSheet: View {
    public var palette: KomnibusPaletteSpec?

    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    @State private var tabIndex = 0
    @State private var repo = ""
    @State private var token = ""
    @State private var subfolder = "komnibus-sync"
    @State private var autoEnabled = false
    @State private var qrInput = ""
    @State private var isWorking = false
    @State private var statusText: String?
    @State private var activeHostSession: ActiveWifiSyncSession?
    @State private var showScanner = false
    @State private var pendingAutoSyncOffer: AutoSyncOffer?

    public init(palette: KomnibusPaletteSpec? = nil) {
        self.palette = palette
    }

    private var activePalette: KomnibusPaletteSpec {
        palette ?? KomnibusPalettes.resolve(
            isDark: true,
            lightId: prefs.lightPaletteId,
            darkId: prefs.darkPaletteId,
            eInkMode: prefs.eInkModeEnabled
        )
    }

    private var activeParty: NotesPartyMembership? {
        try? AppDatabase.shared.fetchActiveParty()
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                activePalette.background.ignoresSafeArea()
                VStack(spacing: 0) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Two-way progress, bookmarks, shelves & metadata sync. Locked hidden shelves & raw tokens are never uploaded.")
                            .font(.caption)
                            .foregroundStyle(activePalette.onSurfaceVariant)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 8)

                    Picker("Sync Mode", selection: $tabIndex) {
                        Text("GitHub Repo").tag(0)
                        Text("Wi-Fi QR").tag(1)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 18)
                    .padding(.bottom, 10)

                    ScrollView {
                        VStack(spacing: 12) {
                            if isWorking {
                                ProgressView()
                                    .tint(activePalette.primary)
                            }
                            if let statusText {
                                Text(statusText)
                                    .font(.caption)
                                    .foregroundStyle(activePalette.onBackground)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(12)
                                    .background(activePalette.elevated, in: RoundedRectangle(cornerRadius: 10))
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.primary.opacity(0.45), lineWidth: 1))
                            }

                            if tabIndex == 0 {
                                githubTabContent
                            } else {
                                wifiQrTabContent
                            }
                        }
                        .padding(.horizontal, 18)
                        .padding(.bottom, 24)
                    }
                }
            }
            .navigationTitle("Cross-Device Sync")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                repo = prefs.githubSyncRepo
                token = prefs.githubSyncToken
                subfolder = prefs.githubSyncSubfolder
                autoEnabled = prefs.githubSyncAutoEnabled
            }
            .onDisappear {
                activeHostSession?.stop()
                activeHostSession = nil
            }
            .sheet(isPresented: $showScanner) {
                NavigationStack {
                    CameraQrScannerView { decoded in
                        qrInput = decoded
                        Task { await runWifiQrSync(payload: decoded) }
                    }
                    .navigationTitle("Scan Wi-Fi Sync QR")
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Cancel") { showScanner = false }
                        }
                    }
                }
            }
            .alert(
                "Enable Cross-Device Auto-Sync?",
                isPresented: Binding(
                    get: { pendingAutoSyncOffer != nil },
                    set: { if !$0 { pendingAutoSyncOffer = nil } }
                ),
                presenting: pendingAutoSyncOffer
            ) { offer in
                Button("Enable Auto-Sync") {
                    repo = offer.repo
                    token = offer.token
                    subfolder = offer.subfolder
                    autoEnabled = true
                    Task {
                        isWorking = true
                        statusText = "Enabling cross-device auto-sync with \(offer.repo)…"
                        do {
                            let summary = try await SyncManager.shared.syncWithGitHubRepo(
                                repo: offer.repo,
                                token: offer.token,
                                subfolder: offer.subfolder,
                                autoEnabled: true
                            )
                            statusText = "Auto-sync enabled. Synced \(summary.worksCount) series & \(summary.entriesCount) entries."
                        } catch {
                            statusText = "Could not enable auto-sync: \(error.localizedDescription)"
                        }
                        isWorking = false
                    }
                    pendingAutoSyncOffer = nil
                }
                Button("Not Now", role: .cancel) {
                    pendingAutoSyncOffer = nil
                }
            } message: { offer in
                Text("GitHub repo \(offer.repo) is already connected via your Notes Party or sync setup. Enable automatic background cross-device sync using this repo?")
            }
        }
        .preferredColorScheme(activePalette.isDark ? .dark : .light)
    }

    @ViewBuilder
    private var githubTabContent: some View {
        if let party = activeParty, !party.repoOwner.isEmpty, !party.repoName.isEmpty, !party.githubToken.isEmpty {
            let hintRepo = "\(party.repoOwner)/\(party.repoName)"
            Button {
                repo = hintRepo
                token = party.githubToken
                subfolder = "komnibus-sync"
                statusText = "Filled Notes Party repo. Tip: use a personal private repo if sharing your party repo with someone else."
            } label: {
                Text("Use Notes Party Repo (\(hintRepo))")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.secondary, lineWidth: 1.2))
            }
            .buttonStyle(.plain)
        }

        styledField("Private Repo (owner/repo)", text: $repo, placeholder: "username/komnibus-sync")
        styledSecureField("Fine-Grained PAT (Contents: Read & write)", text: $token)
        styledField("Repo Subfolder", text: $subfolder, placeholder: "komnibus-sync")

        Toggle(isOn: $autoEnabled) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Auto-Sync on Open & Close")
                    .font(.subheadline.bold())
                    .foregroundStyle(activePalette.onBackground)
                Text("Paused automatically in Incognito Mode (5-min cooldown).")
                    .font(.caption2)
                    .foregroundStyle(activePalette.onSurfaceVariant)
            }
        }
        .padding(12)
        .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))

        if prefs.githubSyncLastAtEpochMs > 0 {
            let date = Date(timeIntervalSince1970: TimeInterval(prefs.githubSyncLastAtEpochMs) / 1000.0)
            Text("Last synced: \(date.formatted(date: .abbreviated, time: .shortened))")
                .font(.caption2)
                .foregroundStyle(activePalette.onSurfaceVariant)
                .frame(maxWidth: .infinity, alignment: .leading)
        }

        Button {
            Task {
                isWorking = true
                statusText = "Syncing with GitHub…"
                do {
                    let summary = try await SyncManager.shared.syncWithGitHubRepo(
                        repo: repo,
                        token: token,
                        subfolder: subfolder,
                        autoEnabled: autoEnabled
                    )
                    statusText = "Synced \(summary.worksCount) series & \(summary.entriesCount) entries."
                } catch {
                    statusText = "Sync failed: \(error.localizedDescription)"
                }
                isWorking = false
            }
        } label: {
            Label("Save & Sync Now", systemImage: "arrow.triangle.2.circlepath")
                .font(.subheadline.bold())
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                .foregroundStyle(activePalette.onPrimary)
        }
        .buttonStyle(.plain)
        .disabled(isWorking || repo.trimmingCharacters(in: .whitespaces).isEmpty || token.trimmingCharacters(in: .whitespaces).isEmpty)
    }

    @ViewBuilder
    private var wifiQrTabContent: some View {
        Text("Instant zero-account sync between your phone & iPad on the same Wi-Fi. Furthest page & latest status win.")
            .font(.caption)
            .foregroundStyle(activePalette.onSurfaceVariant)
            .frame(maxWidth: .infinity, alignment: .leading)

        HStack(spacing: 10) {
            Button {
                Task { await startHosting() }
            } label: {
                Label("Host QR", systemImage: "qrcode")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(activePalette.onPrimary)
            }
            .buttonStyle(.plain)
            .disabled(isWorking)

            Button {
                showScanner = true
            } label: {
                Label("Scan QR", systemImage: "qrcode.viewfinder")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(activePalette.secondary)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.secondary, lineWidth: 1.2))
            }
            .buttonStyle(.plain)
            .disabled(isWorking)
        }

        if let session = activeHostSession {
            VStack(spacing: 10) {
                Label("Listening on local Wi-Fi", systemImage: "wifi")
                    .font(.subheadline.bold())
                    .foregroundStyle(activePalette.secondary)
                if let img = LocalWifiSyncServer.renderQrImage(from: session.qrPayload) {
                    Image(uiImage: img)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 210, height: 210)
                        .padding(8)
                        .background(.white, in: RoundedRectangle(cornerRadius: 12))
                }
                Button("Stop Hosting", role: .destructive) {
                    session.stop()
                    activeHostSession = nil
                }
                .font(.caption.bold())
            }
            .frame(maxWidth: .infinity)
            .padding(16)
            .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(activePalette.outline, lineWidth: 1))
        }

        styledField("Or paste QR payload", text: $qrInput, placeholder: "komnibus://sync?url=...")
        Button("Sync with Pasted QR") {
            Task { await runWifiQrSync(payload: qrInput) }
        }
        .font(.caption.bold())
        .foregroundStyle(activePalette.secondary)
        .disabled(isWorking || qrInput.trimmingCharacters(in: .whitespaces).isEmpty)
    }

    private func styledField(_ label: String, text: Binding<String>, placeholder: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption.bold())
                .foregroundStyle(activePalette.onSurfaceVariant)
            TextField(placeholder, text: text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(11)
                .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.outline, lineWidth: 1))
                .foregroundStyle(activePalette.onBackground)
        }
    }

    private func styledSecureField(_ label: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption.bold())
                .foregroundStyle(activePalette.onSurfaceVariant)
            SecureField("github_pat_...", text: text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(11)
                .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.outline, lineWidth: 1))
                .foregroundStyle(activePalette.onBackground)
        }
    }

    private func startHosting() async {
        isWorking = true
        activeHostSession?.stop()
        do {
            let session = try await SyncManager.shared.startLocalWifiSyncHost { res in
                activeHostSession = nil
                statusText = "Merged \(res.summary.worksCount) series & \(res.summary.entriesCount) entries over Wi-Fi."
                if let offer = res.autoSyncOffer {
                    pendingAutoSyncOffer = offer
                }
            }
            activeHostSession = session
            statusText = "Scan this QR on your other device to merge both libraries."
        } catch {
            statusText = "Could not start Wi-Fi host: \(error.localizedDescription)"
        }
        isWorking = false
    }

    private func runWifiQrSync(payload: String) async {
        isWorking = true
        statusText = "Merging with host device over Wi-Fi…"
        do {
            let result = try await SyncManager.shared.syncWithLocalWifiQr(payload)
            statusText = "Merged \(result.summary.worksCount) series & \(result.summary.entriesCount) entries over Wi-Fi."
            if let offer = result.autoSyncOffer {
                pendingAutoSyncOffer = offer
            }
        } catch {
            statusText = "Wi-Fi sync failed: \(error.localizedDescription)"
        }
        isWorking = false
    }
}
