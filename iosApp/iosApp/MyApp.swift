import SwiftUI
import BackgroundTasks

@main struct MyApp: App {
    private let services: RosterServices

    init() {
        let services = RosterServices()
        self.services = services
        BGTaskScheduler.shared.register(forTaskWithIdentifier: RosterReminders.refreshID, using: .main) { task in
            Task { @MainActor in
                let run = Task {
                    services.reminders.scheduleBackgroundRefresh()
                    await services.reminders.refresh().value
                    if !Task.isCancelled { await services.refreshPro() }
                    return !Task.isCancelled && services.reminders.lastError == nil
                }
                task.expirationHandler = { run.cancel() }
                task.setTaskCompleted(success: await run.value)
            }
        }
    }

    var body: some Scene {
        WindowGroup { ContentView(services: services) }
    }
}
