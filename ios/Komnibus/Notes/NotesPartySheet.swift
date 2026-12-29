import SwiftUI
import UserNotifications

public struct NotesPartySheet: View {
    public var palette: KomnibusPaletteSpec?

    @EnvironmentObject private var prefs: PreferencesStore
    @Environment(\.dismiss) private var dismiss

    @State private var activeParty: NotesPartyMembership?
    @State private var tabIndex = 0
    @State private var partyName = "Reading Club"
    @State private var repoInput = ""
    @State private var tokenInput = ""
    @State private var displayName = "Reader"
    @State private var selectedColorHex: Int64 = 0xFFD92626
    @State private var inviteInput = ""
    @State private var rejoinCodeInput = ""
    @State private var newTokenInput = ""
    @State private var partnerProgress: [PartnerProgressRecord] = []
    @State private var isSyncing = false
    @State private var statusText: String?

    private let colorSwatches: [Int64] = [
        0xFFD92626, 0xFF0476F2, 0xFF38BDF8, 0xFFFACC15, 0xFF22C55E, 0xFFA855F7, 0xFFEA580C
    ]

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

    public var body: some View {
        NavigationStack {
            ZStack {
                activePalette.background.ignoresSafeArea()
                ScrollView {
                    VStack(spacing: 14) {
                        if let statusText {
                            Text(statusText)
                                .font(.caption)
                                .foregroundStyle(activePalette.onBackground)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(activePalette.elevated, in: RoundedRectangle(cornerRadius: 10))
                        }

                        if let party = activeParty {
                            activePartyDashboard(party)
                        } else {
                            setupPartyView
                        }
                    }
                    .padding(18)
                }
            }
            .navigationTitle("Notes Party")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                activeParty = try? AppDatabase.shared.fetchActiveParty()
            }
        }
        .preferredColorScheme(activePalette.isDark ? .dark : .light)
    }

    @ViewBuilder
    private func activePartyDashboard(_ party: NotesPartyMembership) -> some View {
        let tokenMissing = party.githubToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        if tokenMissing {
            VStack(alignment: .leading, spacing: 8) {
                Label("Finish Connecting GitHub Token", systemImage: "exclamationmark.triangle.fill")
                    .font(.subheadline.bold())
                    .foregroundStyle(.orange)
                Text("This device has the party profile, but no GitHub token yet. Paste the fine-grained PAT to enable syncing.")
                    .font(.caption)
                    .foregroundStyle(activePalette.onSurfaceVariant)
                SecureField("github_pat_...", text: $newTokenInput)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(10)
                    .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 8))
                    .foregroundStyle(activePalette.onBackground)
                Button("Update Token") {
                    var updated = party
                    updated.githubToken = newTokenInput.trimmingCharacters(in: .whitespacesAndNewlines)
                    try? AppDatabase.shared.upsertParty(updated)
                    activeParty = updated
                    newTokenInput = ""
                    statusText = "Party GitHub token updated."
                }
                .font(.caption.bold())
                .disabled(newTokenInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .padding(14)
            .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.orange.opacity(0.6), lineWidth: 1.4))
        }

        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Circle()
                    .fill(Color(hex: UInt32(truncatingIfNeeded: party.pinColorHex)))
                    .frame(width: 12, height: 12)
                Text(party.partyName)
                    .font(.title3.bold())
                    .foregroundStyle(activePalette.onBackground)
                Spacer()
                Text(tokenMissing ? "TOKEN NEEDED" : "CONNECTED")
                    .font(.system(size: 10, weight: .black))
                    .padding(.horizontal, 6)
                    .padding(.vertical, 3)
                    .background(tokenMissing ? Color.orange.opacity(0.2) : activePalette.primary.opacity(0.2), in: RoundedRectangle(cornerRadius: 4))
                    .foregroundStyle(tokenMissing ? Color.orange : activePalette.secondary)
            }
            LabeledContent("Repo", value: "\(party.repoOwner)/\(party.repoName)")
                .font(.caption)
                .foregroundStyle(activePalette.onSurfaceVariant)
            LabeledContent("Member", value: party.displayName)
                .font(.caption)
                .foregroundStyle(activePalette.onSurfaceVariant)
            if !party.rejoinCode.isEmpty {
                HStack {
                    Text("Rejoin Code: \(party.rejoinCode)")
                        .font(.caption.monospaced().bold())
                        .foregroundStyle(activePalette.secondary)
                    Spacer()
                    Button {
                        UIPasteboard.general.string = party.rejoinCode
                        statusText = "Copied rejoin code."
                    } label: {
                        Image(systemName: "doc.on.doc")
                            .font(.caption)
                    }
                }
            }
        }
        .padding(14)
        .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(activePalette.outline, lineWidth: 1))

        // Invite QR
        let invitePayload = "komnibus://party?repo=\(party.repoOwner)/\(party.repoName)&name=\(party.partyName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "Party")"
        if let qrImg = LocalWifiSyncServer.renderQrImage(from: invitePayload) {
            VStack(spacing: 8) {
                Text("SHARE PARTY INVITE QR")
                    .font(.system(size: 10, weight: .black))
                    .foregroundStyle(activePalette.onSurfaceVariant)
                Image(uiImage: qrImg)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 170, height: 170)
                    .padding(8)
                    .background(.white, in: RoundedRectangle(cornerRadius: 10))
            }
            .frame(maxWidth: .infinity)
            .padding(14)
            .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 12))
        }

        // Spoiler-free Party Alerts toggle
        Toggle(isOn: $prefs.partyAlertsEnabled) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Spoiler-Free Note Alerts")
                    .font(.subheadline.bold())
                    .foregroundStyle(activePalette.onBackground)
                Text("Notifies you of new notes & replies without showing spoilers.")
                    .font(.caption2)
                    .foregroundStyle(activePalette.onSurfaceVariant)
            }
        }
        .padding(12)
        .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
        .onChange(of: prefs.partyAlertsEnabled) { _, enabled in
            if enabled {
                UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound]) { _, _ in }
            }
        }

        Button {
            Task {
                isSyncing = true
                statusText = "Syncing notes & partner progress…"
                do {
                    let result = try await GitHubNotesTransport.shared.syncActiveParty(alertsEnabled: prefs.partyAlertsEnabled)
                    partnerProgress = result.partnerProgress
                    statusText = "Synced \(result.notesSynced) notes (\(result.newPartnerNotes) new)."
                } catch {
                    statusText = "Sync failed: \(error.localizedDescription)"
                }
                isSyncing = false
            }
        } label: {
            Label(isSyncing ? "Syncing…" : "Sync Now", systemImage: "arrow.triangle.2.circlepath")
                .font(.subheadline.bold())
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                .foregroundStyle(activePalette.onPrimary)
        }
        .buttonStyle(.plain)
        .disabled(isSyncing || tokenMissing)

        if !partnerProgress.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text("PARTNER READING PROGRESS")
                    .font(.system(size: 10, weight: .black))
                    .foregroundStyle(activePalette.onSurfaceVariant)
                ForEach(partnerProgress.prefix(8)) { prog in
                    HStack {
                        Circle()
                            .fill(Color(hex: UInt32(truncatingIfNeeded: prog.authorColorHex)))
                            .frame(width: 8, height: 8)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(prog.authorName) • \(prog.seriesTitle)")
                                .font(.caption.bold())
                                .foregroundStyle(activePalette.onBackground)
                            Text(prog.issueLabel)
                                .font(.caption2)
                                .foregroundStyle(activePalette.onSurfaceVariant)
                        }
                        Spacer()
                        Text(prog.pageCount > 0 ? "P. \(prog.lastPageRead + 1)/\(prog.pageCount)" : "P. \(prog.lastPageRead + 1)")
                            .font(.caption2.bold())
                            .foregroundStyle(activePalette.secondary)
                    }
                    .padding(10)
                    .background(activePalette.elevated, in: RoundedRectangle(cornerRadius: 8))
                }
            }
            .padding(14)
            .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 12))
        }

        Button("Leave Party", role: .destructive) {
            try? AppDatabase.shared.deleteParty(partyId: party.partyId)
            activeParty = nil
            statusText = "Left Notes Party."
        }
        .font(.subheadline.bold())
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
    }

    @ViewBuilder
    private var setupPartyView: some View {
        Picker("Action", selection: $tabIndex) {
            Text("Create").tag(0)
            Text("Join").tag(1)
            Text("Rejoin").tag(2)
        }
        .pickerStyle(.segmented)

        if tabIndex == 0 {
            partyField("Party Name", text: $partyName, placeholder: "Reading Club")
            partyField("Your Display Name", text: $displayName, placeholder: "Reader")
            colorSwatchPicker
            partyField("GitHub Repo (owner/repo)", text: $repoInput, placeholder: "username/komnibus-notes")
            partySecureField("GitHub Fine-Grained PAT", text: $tokenInput)
            Button {
                createParty()
            } label: {
                Text("Create Notes Party")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(activePalette.onPrimary)
            }
            .buttonStyle(.plain)
            .disabled(repoInput.trimmingCharacters(in: .whitespaces).isEmpty || tokenInput.trimmingCharacters(in: .whitespaces).isEmpty)
        } else if tabIndex == 1 {
            partyField("Invite Code / URL", text: $inviteInput, placeholder: "komnibus://party?repo=...")
            partyField("Your Display Name", text: $displayName, placeholder: "Reader")
            colorSwatchPicker
            partySecureField("GitHub Fine-Grained PAT", text: $tokenInput)
            Button {
                joinParty()
            } label: {
                Text("Join Notes Party")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(activePalette.onPrimary)
            }
            .buttonStyle(.plain)
        } else {
            partyField("GitHub Repo (owner/repo)", text: $repoInput, placeholder: "username/komnibus-notes")
            partyField("Rejoin Code", text: $rejoinCodeInput, placeholder: "READER-1234")
            partySecureField("GitHub Fine-Grained PAT", text: $tokenInput)
            Button {
                rejoinParty()
            } label: {
                Text("Rejoin Party")
                    .font(.subheadline.bold())
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(activePalette.primary, in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(activePalette.onPrimary)
            }
            .buttonStyle(.plain)
        }
    }

    private var colorSwatchPicker: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("PIN COLOR")
                .font(.caption.bold())
                .foregroundStyle(activePalette.onSurfaceVariant)
            HStack(spacing: 10) {
                ForEach(colorSwatches, id: \.self) { hex in
                    Circle()
                        .fill(Color(hex: UInt32(truncatingIfNeeded: hex)))
                        .frame(width: 28, height: 28)
                        .overlay(
                            Circle()
                                .stroke(Color.white, lineWidth: selectedColorHex == hex ? 3 : 0)
                        )
                        .onTapGesture { selectedColorHex = hex }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func partyField(_ label: String, text: Binding<String>, placeholder: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption.bold()).foregroundStyle(activePalette.onSurfaceVariant)
            TextField(placeholder, text: text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(11)
                .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.outline, lineWidth: 1))
                .foregroundStyle(activePalette.onBackground)
        }
    }

    private func partySecureField(_ label: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption.bold()).foregroundStyle(activePalette.onSurfaceVariant)
            SecureField("github_pat_...", text: text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(11)
                .background(activePalette.surface, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(activePalette.outline, lineWidth: 1))
                .foregroundStyle(activePalette.onBackground)
        }
    }

    private func createParty() {
        let parts = repoInput.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "/")
        guard parts.count == 2 else {
            statusText = "Enter repo as owner/repo."
            return
        }
        let code = "READER-\(Int.random(in: 1000...9999))"
        let membership = NotesPartyMembership(
            partyName: partyName.isEmpty ? "Notes Party" : partyName,
            repoOwner: String(parts[0]),
            repoName: String(parts[1]),
            githubToken: tokenInput.trimmingCharacters(in: .whitespacesAndNewlines),
            displayName: displayName.isEmpty ? "Reader" : displayName,
            pinColorHex: selectedColorHex,
            rejoinCode: code
        )
        try? AppDatabase.shared.upsertParty(membership)
        activeParty = membership
        statusText = "Connected to \(membership.repoOwner)/\(membership.repoName)."
    }

    private func joinParty() {
        let raw = inviteInput.trimmingCharacters(in: .whitespacesAndNewlines)
        let repoSpec = raw.contains("repo=") ? (raw.components(separatedBy: "repo=").last?.components(separatedBy: "&").first ?? raw) : raw
        let parts = repoSpec.split(separator: "/")
        guard parts.count == 2 else {
            statusText = "Invalid invite repo — use owner/repo or a komnibus://party link."
            return
        }
        let membership = NotesPartyMembership(
            partyName: "Notes Party",
            repoOwner: String(parts[0]),
            repoName: String(parts[1]),
            githubToken: tokenInput.trimmingCharacters(in: .whitespacesAndNewlines),
            displayName: displayName.isEmpty ? "Reader" : displayName,
            pinColorHex: selectedColorHex
        )
        try? AppDatabase.shared.upsertParty(membership)
        activeParty = membership
        statusText = "Joined party at \(membership.repoOwner)/\(membership.repoName)."
    }

    private func rejoinParty() {
        let parts = repoInput.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "/")
        guard parts.count == 2, !rejoinCodeInput.trimmingCharacters(in: .whitespaces).isEmpty else {
            statusText = "Enter repo (owner/repo) and your rejoin code."
            return
        }
        let membership = NotesPartyMembership(
            partyName: "Notes Party",
            repoOwner: String(parts[0]),
            repoName: String(parts[1]),
            githubToken: tokenInput.trimmingCharacters(in: .whitespacesAndNewlines),
            displayName: displayName.isEmpty ? "Reader" : displayName,
            pinColorHex: selectedColorHex,
            rejoinCode: rejoinCodeInput.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        try? AppDatabase.shared.upsertParty(membership)
        activeParty = membership
        statusText = "Rejoined party \(membership.repoOwner)/\(membership.repoName)."
    }
}
