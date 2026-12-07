import Foundation
import Combine
import BackgroundTasks
import UIKit
import UserNotifications
import sharedKit

@MainActor
final class RosterReminders: ObservableObject {
    static let refreshID = "com.fifokit.iosApp.roster-reminders"
    private let center = UNUserNotificationCenter.current()
    private let prefix = "fifokit.reminder."
    private let preferences: MorePreferences
    private var owner: String?
    private var revision = 0
    private var worker: Task<Void, Never>?
    private var rows: [IosRosterData] = []
    private var calendar: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = .current; return c }
    @Published private(set) var lastError: String?
    init(_ preferences: MorePreferences) { self.preferences = preferences }

    func changeAccount(_ next: String?) {
        guard next != owner else { return }
        owner = next
        rows = []
        if let next, let cache = UserDefaults.standard.array(forKey: prefix + next) as? [[String: String]] {
            rows = cache.compactMap { d in
                guard let key = d["key"], let name = d["name"], let start = d["start"], let pattern = d["pattern"],
                      let sequence = d["sequence"] else { return nil }
                let roster = IosRosterData(key: key, name: name, start: start, pattern: pattern, sequence: sequence, states: "")
                return roster.valid ? roster : nil
            }
        }
        refresh()
    }
    func received(_ values: [ReceivedRoster], owner expected: String) {
        guard expected == owner else { return }
        rows = values.map(\.roster)
        let data = rows.map { ["key": $0.key, "name": $0.name, "start": $0.start, "pattern": $0.pattern, "sequence": $0.sequence] }
        UserDefaults.standard.set(data, forKey: prefix + expected)
        refresh()
    }
    func clear(owner: String) {
        UserDefaults.standard.removeObject(forKey: prefix + owner)
        changeAccount(nil)
    }
    func scheduleBackgroundRefresh() {
        let request = BGAppRefreshTaskRequest(identifier: Self.refreshID)
        request.earliestBeginDate = Date().addingTimeInterval(24 * 3600)
        try? BGTaskScheduler.shared.submit(request)
    }

    @discardableResult func refresh() -> Task<Void, Never> {
        revision += 1
        if let worker { return worker }
        let task = Task { @MainActor in
            while true {
                let requested = revision
                await update(requested)
                if requested == revision { break }
            }
            worker = nil
        }
        worker = task
        return task
    }
    func status() async -> UNAuthorizationStatus { await center.notificationSettings().authorizationStatus }
    static func enabled(_ status: UNAuthorizationStatus) -> Bool {
        [.authorized, .provisional, .ephemeral].contains(status)
    }
    func openSettings() async throws {
        if await status() == .notDetermined {
            _ = try await center.requestAuthorization(options: [.alert, .sound])
        } else if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
            await UIApplication.shared.open(url)
        }
        refresh()
    }

    private func update(_ version: Int) async {
        let permission = await status()
        let pending = await center.pendingNotificationRequests()
        guard version == revision else { return }
        let ours = pending.filter { $0.identifier.hasPrefix(prefix) }
        let capacity = max(0, 64 - (pending.count - ours.count))
        let options = preferences.reminders
        var desired: [UNNotificationRequest] = []
        let active = preferences.store.activeKey()
        if Self.enabled(permission), options.enabled, capacity > 0, options.work || options.off || options.shared,
           let roster = preferences.store.rosters().first(where: { $0.key == active }) {
            desired = requests(for: roster, options: options, capacity: capacity)
        }
        let wanted = Set(desired.map(\.identifier))
        let stale = ours.map(\.identifier).filter { !wanted.contains($0) }
        if !stale.isEmpty { center.removePendingNotificationRequests(withIdentifiers: stale) }
        let existing = Dictionary(uniqueKeysWithValues: ours.map { ($0.identifier, $0) })
        lastError = nil
        for item in desired {
            guard version == revision else { return }
            if let old = existing[item.identifier],
               let a = old.trigger as? UNCalendarNotificationTrigger, let b = item.trigger as? UNCalendarNotificationTrigger,
               a.dateComponents == b.dateComponents, old.content.body == item.content.body { continue }
            do { try await center.add(item) } catch { lastError = error.localizedDescription; break }
        }
    }
    private func requests(for roster: IosRosterData, options: ReminderOptions, capacity: Int) -> [UNNotificationRequest] {
        let now = Date()
        let today = RosterDates.today
        let local = calendar
        var values: [UNNotificationRequest] = []
        func works(_ roster: IosRosterData, _ iso: String) -> Bool {
            let shift = roster.shift(iso: iso)
            return !shift.isEmpty && shift != "OFF"
        }
        for offset in 0..<366 {
            let date = RosterDates.addDays(offset, to: today)
            var components = RosterDates.components(date)
            components.hour = options.hour
            components.minute = options.minute
            guard let fire = local.date(from: components), fire > now else { continue }
            let iso = RosterDates.iso(date)
            let next = RosterDates.iso(RosterDates.addDays(1, to: date))
            let workToday = works(roster, iso)
            let workTomorrow = works(roster, next)
            func append(_ kind: String, _ title: String, _ body: String) {
                guard values.count < capacity else { return }
                let content = UNMutableNotificationContent()
                content.title = title
                content.body = body
                content.sound = .default
                let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
                values.append(UNNotificationRequest(identifier: prefix + kind + "." + iso, content: content, trigger: trigger))
            }
            if workToday != workTomorrow, workTomorrow ? options.work : options.off {
                append("shift", "FIFOKIT roster", workTomorrow ? "Tomorrow is your first WORK day" : "Tomorrow is your first day OFF")
            }
            if options.shared, !workTomorrow,
               let partner = rows.first(where: { !works($0, next) && (workToday || works($0, iso)) }) {
                append("shared", "Shared time off tomorrow", "You and " + partner.name + " are both off tomorrow.")
            }
            if values.count >= capacity { break }
        }
        return values
    }
}
