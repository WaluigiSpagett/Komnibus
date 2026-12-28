import SwiftUI

public struct CrossDeviceSyncSheet: View {
    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    @State private var repo = ""
    @State private var token = ""
    @State private var subfolder = "komnibus-sync"
    @State private var autoEnabled = false
    @State private var qrInput = ""
    @State private var isWorking = false
    @State private var statusText: String?
    @State private var pendingAutoSyncOffer: AutoSyncOffer?

    public init() {}

    public var body: some View {
        NavigationStack {
            Form {
                if let statusText {
                    Section {
                        Text(statusText).font(.caption)
                    }
                }
                Section("Wi-Fi QR Sync (Same Network)") {
                    TextField("Paste Wi-Fi Sync QR payload", text: $qrInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button {
                        Task { await runWifiQrSync() }
                    } label: {
                        Label("Sync with Peer QR", systemImage: "qrcode.viewfinder")
                    }
                    .disabled(isWorking || qrInput.trimmingCharacters(in: .whitespaces).isEmpty)
                }

                Section("GitHub Repo Cross-Device Sync") {
                    TextField("Repository (owner/repo)", text: $repo)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField("GitHub Fine-Grained PAT", text: $token)
                    TextField("Subfolder", text: $subfolder)
                        .textInputAutocapitalization(.never)
                    Toggle("Auto-Sync in Background", isOn: $autoEnabled)
                    Button("Save GitHub Sync Config") {
                        prefs.saveGitHubSyncConfig(repo: repo, token: token, subfolder: subfolder, autoEnabled: autoEnabled)
                        statusText = "Saved GitHub sync config for \(repo)."
                    }
                    .disabled(repo.trimmingCharacters(in: .whitespaces).isEmpty || token.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .navigationTitle("Cross-Device Sync")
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
                    prefs.saveGitHubSyncConfig(repo: offer.repo, token: offer.token, subfolder: offer.subfolder, autoEnabled: true)
                    statusText = "Auto-sync enabled with \(offer.repo)."
                    pendingAutoSyncOffer = nil
                }
                Button("Not Now", role: .cancel) {
                    pendingAutoSyncOffer = nil
                }
            } message: { offer in
                Text("GitHub repo \(offer.repo) is already connected via your Notes Party or sync setup. Enable automatic background cross-device sync using this repo?")
            }
        }
    }

    private func runWifiQrSync() async {
        isWorking = true
        statusText = "Merging with host device over Wi-Fi…"
        do {
            let result = try await SyncManager.shared.syncWithLocalWifiQr(qrInput)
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
