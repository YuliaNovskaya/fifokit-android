import SwiftUI
import sharedKit

struct RosterComposeView: UIViewControllerRepresentable {
    let services: RosterServices
    func makeUIViewController(context: Context) -> UIViewController {
        RosterComposeViewControllerKt.rosterComposeViewController(navigation: services.navigation, actions: services)
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @StateObject private var services = RosterServices()
    @Environment(\.scenePhase) private var scenePhase
    var body: some View {
        RosterComposeView(services: services)
            .onOpenURL { services.open($0) }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { if let url = $0.webpageURL { services.open(url) } }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { Task { await services.refreshPro(); await services.flush() } }
            }
    }
}
