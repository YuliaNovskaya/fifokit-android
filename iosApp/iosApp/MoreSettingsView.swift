import SwiftUI
import UIKit
import UserNotifications
import sharedKit

struct MoreSettingsView: View {
    @ObservedObject var services: RosterServices
    @ObservedObject private var reminders: RosterReminders
    init(services: RosterServices) {
        self.services = services
        self.reminders = services.reminders
    }
    @Environment(\.scenePhase) private var scene
    @State private var page = "settings"
    @State private var status: UNAuthorizationStatus = .notDetermined
    @State private var sharing = false
    @State private var problem: String?
    private let regions = ["WA", "NSW", "VIC", "QLD", "SA", "TAS", "ACT", "NT"]
    private var options: ReminderOptions { services.preferences.reminders }
    private var selected: Set<String> { Set(services.preferences.store.regions().split(separator: ",").map(String.init)) }
    private func toggle(_ key: WritableKeyPath<ReminderOptions, Bool>) -> Binding<Bool> {
        Binding(get: { options[keyPath: key] }, set: { value in
            var updated = options
            updated[keyPath: key] = value
            services.updateReminders(updated)
        })
    }
    private var reminderTime: Binding<Date> {
        Binding(get: {
            Calendar.current.date(bySettingHour: options.hour, minute: options.minute, second: 0, of: Date()) ?? Date()
        }, set: { date in
            var updated = options
            let time = Calendar.current.dateComponents([.hour, .minute], from: date)
            updated.hour = time.hour ?? 19
            updated.minute = time.minute ?? 0
            services.updateReminders(updated)
        })
    }
    private var appURL: String {
        if let value = Bundle.main.object(forInfoDictionaryKey: "FIFOKITAppStoreURL") as? String,
           let url = URL(string: value), url.scheme == "https", url.host == "apps.apple.com" { return value }
        return "https://fifokit.com"
    }
    var body: some View {
        if page == "pro" {
            RosterProView(services: services, settings: true, onClose: { page = "settings" })
        } else {
            NavigationStack {
                Group {
                    if page == "account" {
                        ScrollView { RosterAccount(services: services, onSignedIn: { page = "settings" }) }
                    } else {
                        List {
                            Section {
                                Button(services.isPro ? "FIFOKIT Pro - Active" : "FIFOKIT Pro") { page = "pro" }
                                Button("Account & cloud sync") { page = "account" }
                                Button("Share FIFOKIT") { sharing = true }
                                #if DEBUG
                                Button(services.isPro ? "Debug: Set Free" : "Debug: Set Pro") { services.toggleDebugPro() }
                                Button("Debug: Make review eligible") { services.preferences.makeReviewEligible() }
                                #endif
                            }
                            Section("Notifications") {
                                let enabled = RosterReminders.enabled(status)
                                Text(enabled ? "System notifications: enabled" : "System notifications: disabled")
                                Button(enabled ? "Open notification settings" : "Enable notifications") {
                                    Task {
                                        do { try await services.reminders.openSettings(); status = await services.reminders.status() }
                                        catch { problem = error.localizedDescription }
                                    }
                                }
                                if let problem { Text(problem).foregroundStyle(.red) }
                            }
                            Section("Roster reminders") {
                                Toggle("Enable roster reminders", isOn: toggle(\.enabled))
                                if options.enabled {
                                    Toggle("First WORK day reminder", isOn: toggle(\.work))
                                    Toggle("First OFF day reminder", isOn: toggle(\.off))
                                    Toggle("Shared time off reminder", isOn: toggle(\.shared))
                                    DatePicker("Reminder time", selection: reminderTime, displayedComponents: .hourAndMinute)
                                        .environment(\.locale, Locale(identifier: "en_GB"))
                                }
                                if let error = reminders.lastError { Text(error).foregroundStyle(.red) }
                            }
                            Section("Public holidays") {
                                Text("Show public holidays for:")
                                LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 4)) {
                                    ForEach(regions, id: \.self) { region in
                                        let active = selected.contains(region)
                                        Button(region) {
                                            var values = selected
                                            if active { values.remove(region) } else { values.insert(region) }
                                            services.updateRegions(values)
                                        }
                                        .buttonStyle(.bordered).tint(active ? Color.orange : Color.secondary)
                                        .accessibilityAddTraits(active ? .isSelected : [])
                                    }
                                }
                            }
                        }
                    }
                }
                .navigationTitle(page == "account" ? "Account & cloud sync" : "Settings")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Back") {
                            if page == "settings" { services.navigation.closePage() } else { page = "settings" }
                        }.disabled(services.accountOperation != nil)
                    }
                }
            }
            .sheet(isPresented: $sharing) { ShareActivity(items: ["Plan your FIFO roster with FIFOKIT: " + appURL]) }
            .task(id: scene) { if scene == .active { status = await services.reminders.status() } }
        }
    }
}
