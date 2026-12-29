import SwiftUI

@main
public struct KomnibusApp: App {
    @StateObject private var prefs = PreferencesStore.shared

    public init() {}

    public var body: some Scene {
        WindowGroup {
            RootNavigationView()
                .environmentObject(prefs)
                .task {
                    if !prefs.incognitoMode,
                       let party = try? AppDatabase.shared.fetchActiveParty(),
                       !party.githubToken.isEmpty {
                        _ = try? await GitHubNotesTransport.shared.syncActiveParty(alertsEnabled: prefs.partyAlertsEnabled)
                    }
                }
        }
    }
}
