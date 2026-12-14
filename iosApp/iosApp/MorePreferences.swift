import Foundation
import StoreKit
import UIKit
import sharedKit

struct ReminderOptions: Codable, Equatable {
    var enabled = true
    var work = true
    var off = true
    var shared = true
    var hour = 19
    var minute = 0
}

@MainActor
final class MorePreferences {
    let store = IosSettingsStore()
    let defaults = UserDefaults.standard
    private let prefix = "com.fifokit.settings."
    private let reviewPrefix = "com.fifokit.review."
    private var now: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    init() {
        if defaults.object(forKey: reviewPrefix + "first") == nil {
            defaults.set(Date(), forKey: reviewPrefix + "first")
        }
    }

    var appearance: String {
        get {
            let value = defaults.string(forKey: prefix + "appearance") ?? "system"
            return ["system", "light", "dark"].contains(value) ? value : "system"
        }
        set { defaults.set(newValue, forKey: prefix + "appearance") }
    }

    var reminders: ReminderOptions {
        get {
            guard let data = defaults.data(forKey: prefix + "reminders"),
                  let value = try? JSONDecoder().decode(ReminderOptions.self, from: data) else { return ReminderOptions() }
            return value
        }
        set { defaults.set(try? JSONEncoder().encode(newValue), forKey: prefix + "reminders") }
    }
    func stamp(_ key: String) -> Int64 { (defaults.object(forKey: prefix + key) as? NSNumber)?.int64Value ?? 0 }
    func record(_ key: String, at value: Int64? = nil) { defaults.set(value ?? max(now, stamp(key) + 1), forKey: prefix + key) }
    func settingsKey(_ owner: String?) -> String { "changed." + (owner ?? "guest") }
    func settingsStamp(_ owner: String) -> Int64 { stamp(settingsKey(owner)) }
    func bindGuestSettings(to owner: String) {
        let guest = settingsKey(nil)
        if stamp(guest) > settingsStamp(owner) { record(settingsKey(owner), at: stamp(guest)) }
        defaults.removeObject(forKey: prefix + guest)
    }
    func settingsDocument(owner: String, active: String) -> [String: Any] {
        let r = reminders
        return ["activeRosterCloudId": active, "selectedStates": store.regions().split(separator: ",").map(String.init),
                "remindersEnabled": r.enabled, "workRemindersEnabled": r.work, "offRemindersEnabled": r.off,
                "sharedTimeRemindersEnabled": r.shared, "reminderHour": r.hour, "reminderMinute": r.minute,
                "schemaVersion": 1, "deviceId": deviceID, "updatedAt": max(1, settingsStamp(owner))]
    }
    private var deviceID: String {
        if let value = defaults.string(forKey: prefix + "device") { return value }
        let value = UUID().uuidString
        defaults.set(value, forKey: prefix + "device")
        return value
    }
    func applySettings(_ d: [String: Any], owner: String) {
        let updated = (d["updatedAt"] as? NSNumber)?.int64Value ?? 0
        guard updated >= settingsStamp(owner) else { return }
        if let codes = d["selectedStates"] as? [String] { store.setRegions(codes: codes.joined(separator: ",")) }
        var r = reminders
        r.enabled = d["remindersEnabled"] as? Bool ?? true
        r.work = d["workRemindersEnabled"] as? Bool ?? true
        r.off = d["offRemindersEnabled"] as? Bool ?? true
        r.shared = d["sharedTimeRemindersEnabled"] as? Bool ?? r.shared
        r.hour = min(23, max(0, d["reminderHour"] as? Int ?? 19))
        r.minute = min(59, max(0, d["reminderMinute"] as? Int ?? 0))
        reminders = r
        if let active = d["activeRosterCloudId"] as? String { store.activate(key: active) }
        record(settingsKey(owner), at: updated)
    }
    func date(_ operation: String, owner: String) -> Date? {
        defaults.object(forKey: prefix + operation + "." + owner) as? Date
    }
    func finished(_ operation: String, owner: String) { defaults.set(Date(), forKey: prefix + operation + "." + owner) }

    func rosterEdited() {
        defaults.set(defaults.integer(forKey: reviewPrefix + "count") + 1, forKey: reviewPrefix + "count")
    }
    func reviewEligible() -> Bool {
        guard !defaults.bool(forKey: reviewPrefix + "accepted"),
              defaults.integer(forKey: reviewPrefix + "count") >= 4,
              let first = defaults.object(forKey: reviewPrefix + "first") as? Date,
              Date().timeIntervalSince(first) >= 3 * 86400,
              (defaults.object(forKey: reviewPrefix + "next") as? Date ?? .distantPast) <= Date() else { return false }
        defaults.set(Date().addingTimeInterval(7 * 86400), forKey: reviewPrefix + "next")
        return true
    }
    func reviewAnswered(_ accepted: Bool) {
        if accepted {
            defaults.set(true, forKey: reviewPrefix + "accepted")
            if let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }) { SKStoreReviewController.requestReview(in: scene) }
        } else { defaults.set(Date().addingTimeInterval(60 * 86400), forKey: reviewPrefix + "next") }
    }
    #if DEBUG
    func makeReviewEligible() {
        defaults.set(Date().addingTimeInterval(-3 * 86400 - 1), forKey: reviewPrefix + "first")
        defaults.set(4, forKey: reviewPrefix + "count")
        defaults.removeObject(forKey: reviewPrefix + "accepted")
        defaults.removeObject(forKey: reviewPrefix + "next")
    }
    #endif
}
