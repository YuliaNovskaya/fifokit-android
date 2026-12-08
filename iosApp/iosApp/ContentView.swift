import SwiftUI
import UIKit
import Combine
import sharedKit

struct RosterComposeView: UIViewControllerRepresentable {
    let services: RosterServices
    func makeUIViewController(context: Context) -> UIViewController {
        RosterComposeViewControllerKt.rosterComposeViewController(navigation: services.navigation, actions: services)
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @ObservedObject var services: RosterServices
    @Environment(\.scenePhase) private var scenePhase
    var body: some View {
        RosterComposeView(services: services)
            .task {
                services.publishWidgets()
                await services.reminders.refresh().value
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)
                .merge(with: NotificationCenter.default.publisher(for: .NSSystemTimeZoneDidChange))) { _ in
                services.publishWidgets(forceReload: true)
            }
            .onOpenURL { services.open($0) }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { if let url = $0.webpageURL { services.open(url) } }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active {
                    services.refreshReceivedReminders()
                    Task { await services.refreshPro(); await services.flush() }
                } else if phase == .background {
                    services.reminders.scheduleBackgroundRefresh()
                }
            }
    }
}
