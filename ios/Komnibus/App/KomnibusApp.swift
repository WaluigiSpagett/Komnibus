import SwiftUI

@main
public struct KomnibusApp: App {
    @StateObject private var prefs = PreferencesStore.shared

    public init() {}

    public var body: some Scene {
        WindowGroup {
            RootNavigationView()
                .environmentObject(prefs)
        }
    }
}
