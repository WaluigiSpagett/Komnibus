import SwiftUI

public struct NotesPartySheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var activeParty: NotesPartyMembership?
    @State private var partyName = "Reading Club"
    @State private var repoInput = ""
    @State private var tokenInput = ""
    @State private var displayName = "Reader"
    @State private var statusText: String?

    public init() {}

    public var body: some View {
        NavigationStack {
            Form {
                if let party = activeParty {
                    Section("Active Party") {
                        LabeledContent("Party", value: party.partyName)
                        LabeledContent("GitHub Repo", value: "\(party.repoOwner)/\(party.repoName)")
                        LabeledContent("Display Name", value: party.displayName)
                        LabeledContent("Token", value: party.githubToken.isEmpty ? "Missing" : "Connected")
                        Button("Leave Party", role: .destructive) {
                            try? AppDatabase.shared.deleteParty(partyId: party.partyId)
                            activeParty = nil
                        }
                    }
                } else {
                    Section("Start or Join a Notes Party") {
                        TextField("Party Name", text: $partyName)
                        TextField("GitHub Repo (owner/repo)", text: $repoInput)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        SecureField("GitHub Fine-Grained PAT", text: $tokenInput)
                        TextField("Your Display Name", text: $displayName)
                        Button("Save & Connect Party") {
                            saveParty()
                        }
                        .disabled(repoInput.trimmingCharacters(in: .whitespaces).isEmpty || tokenInput.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
                if let statusText {
                    Section {
                        Text(statusText).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle("Notes Party")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .onAppear {
                activeParty = try? AppDatabase.shared.fetchActiveParty()
            }
        }
    }

    private func saveParty() {
        let parts = repoInput.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "/")
        guard parts.count == 2 else {
            statusText = "Enter repo as owner/repo."
            return
        }
        let membership = NotesPartyMembership(
            partyName: partyName.isEmpty ? "Notes Party" : partyName,
            repoOwner: String(parts[0]),
            repoName: String(parts[1]),
            githubToken: tokenInput.trimmingCharacters(in: .whitespacesAndNewlines),
            displayName: displayName.isEmpty ? "Reader" : displayName
        )
        try? AppDatabase.shared.upsertParty(membership)
        activeParty = membership
        statusText = "Connected to \(membership.repoOwner)/\(membership.repoName)."
    }
}
