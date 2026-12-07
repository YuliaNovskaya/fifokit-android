import Foundation
import FirebaseFirestore

/// Each account has its own local copy. Documents use the same paths, IDs,
/// timestamps and goal deletion flags as the Android finance sync.
@MainActor
final class FinanceStore {
    typealias Document = [String: Any]
    private typealias Records = [String: Document]
    private let defaults = UserDefaults.standard
    private var owner: String?
    private let guestKey = "com.fifokit.finance.guest.v2"
    private let migrationKey = "com.fifokit.finance.migrated.v2"
    private let deviceKey = "com.fifokit.finance.device"
    private var storageKey: String { owner.map { "com.fifokit.finance.user.v2." + $0 } ?? guestKey }

    init() { migrateLegacyInputs() }

    private func records(_ key: String) -> Records {
        guard let data = defaults.data(forKey: key) else { return [:] }
        return (try? JSONSerialization.jsonObject(with: data)) as? Records ?? [:]
    }

    private func persist(_ items: Records, key: String) {
        if let data = try? JSONSerialization.data(withJSONObject: items) { defaults.set(data, forKey: key) }
    }

    private func migrateLegacyInputs() {
        guard !defaults.bool(forKey: migrationKey) else { return }
        let prefix = "com.fifokit.finance."
        var items = records(guestKey)
        if let rate = defaults.string(forKey: prefix + "rate").flatMap(Double.init), rate > 0 {
            items["payInput"] = ["rate": rate, "rateType": defaults.string(forKey: prefix + "rateType") ?? "HOURLY",
                                "hoursPerWorkDay": defaults.string(forKey: prefix + "hours").flatMap(Double.init) ?? 12,
                                "allowancePerWorkDay": defaults.string(forKey: prefix + "allowance").flatMap(Double.init) ?? 0,
                                "updatedAt": 1, "schemaVersion": 4]
        }
        if let target = defaults.string(forKey: prefix + "goal.target").flatMap(Double.init), target > 0 {
            items["goal/primary"] = ["id": "primary", "name": "My goal", "targetAmount": target,
                                     "currentAmount": defaults.string(forKey: prefix + "goal.current").flatMap(Double.init) ?? 0,
                                     "contributionPerPay": defaults.string(forKey: prefix + "goal.contribution").flatMap(Double.init) ?? 0,
                                     "payFrequencyDays": defaults.string(forKey: prefix + "goal.frequency").flatMap(Int.init) ?? 14,
                                     "contributionTiming": "FIXED_DAYS", "updatedAt": 1, "createdAt": 1, "schemaVersion": 3]
        }
        persist(items, key: guestKey)
        defaults.set(true, forKey: migrationKey)
    }

    func eraseAccount(_ uid: String) {
        defaults.removeObject(forKey: "com.fifokit.finance.user.v2." + uid)
    }

    func switchAccount(to next: String?) {
        guard next != owner else { return }
        owner = next
        guard next != nil else { return }
        let guest = records(guestKey)
        guard !guest.isEmpty else { return }
        var account = records(storageKey)
        for (key, item) in guest where Self.newer(item, than: account[key]) {
            account[key] = item
        }
        persist(account, key: storageKey)
        defaults.removeObject(forKey: guestKey)
    }

    nonisolated private static func time(_ doc: Document?) -> Int64 {
        (doc?["updatedAt"] as? NSNumber)?.int64Value ?? 0
    }

    nonisolated private static func deleted(_ doc: Document?) -> Bool {
        doc?["isDeleted"] as? Bool == true || doc?["deleted"] as? Bool == true
    }

    nonisolated private static func newer(_ candidate: Document, than previous: Document?) -> Bool {
        guard let previous else { return true }
        let candidateTime = time(candidate)
        let previousTime = time(previous)
        return candidateTime > previousTime ||
            (candidateTime == previousTime && deleted(candidate) && !deleted(previous))
    }

    private var deviceID: String {
        if let value = defaults.string(forKey: deviceKey) { return value }
        let id = UUID().uuidString
        defaults.set(id, forKey: deviceKey)
        return id
    }

    func read(_ kind: String) -> String {
        let items = records(storageKey)
        if kind == "advancedPayProfile" { return items[kind]?["json"] as? String ?? "{}" }
        let value: Any
        if kind == "goals" {
            value = items.filter { $0.key.hasPrefix("goal/") }.map(\.value)
        } else {
            value = items[kind] ?? [:]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: value) else { return kind == "goals" ? "[]" : "{}" }
        return String(decoding: data, as: UTF8.self)
    }

    func write(_ kind: String, json: String) {
        var items = records(storageKey)
        let key: String
        var fields: Document
        if kind == "deleteGoal" {
            key = "goal/" + json
            guard let existing = items[key] else { return }
            fields = existing
            fields["isDeleted"] = true
            fields["deleted"] = true
        } else {
            guard let parsed = (try? JSONSerialization.jsonObject(with: Data(json.utf8))) as? Document else { return }
            switch kind {
            case "goal":
                guard let id = parsed["id"] as? String, !id.isEmpty, !id.contains("/") else { return }
                key = "goal/" + id
                fields = parsed
                fields["isDeleted"] = false
                fields["deleted"] = false
                fields["schemaVersion"] = 3
            case "payInput":
                key = kind
                fields = parsed
                fields["schemaVersion"] = 4
            case "advancedPayProfile":
                key = kind
                fields = ["json": json, "schemaVersion": 1]
            default: return
            }
        }

        let now = max(Int64(Date().timeIntervalSince1970 * 1000), Self.time(items[key]) + 1)
        fields["updatedAt"] = now
        fields["deviceId"] = deviceID
        if key.hasPrefix("goal/") {
            let created = (items[key]?["createdAt"] as? NSNumber)?.int64Value ?? 0
            fields["createdAt"] = created > 0 ? created : now
            fields["deletedAt"] = kind == "deleteGoal" ? now : 0
        }
        items[key] = fields
        persist(items, key: storageKey)
    }

    func sync(owner expected: String, db: Firestore) async throws {
        guard owner == expected else { return }
        let user = db.collection("users").document(expected)
        let goals = user.collection("financialGoals")
        let remoteGoals = try await goals.getDocuments(source: .server)
        guard owner == expected else { return }
        let local = records(storageKey)
        let goalIDs = Set(remoteGoals.documents.map(\.documentID))
            .union(local.keys.filter { $0.hasPrefix("goal/") }.map { String($0.dropFirst(5)) })
        let finance = user.collection("finance")
        var documents = [("payInput", finance.document("payInput")),
                         ("advancedPayProfile", finance.document("advancedPayProfile"))]
        documents += goalIDs.sorted().map { ("goal/" + $0, goals.document($0)) }
        for (key, ref) in documents {
            guard owner == expected else { return }
            let candidate = records(storageKey)[key]
            let result = try await db.runTransaction { transaction, pointer -> Any? in
                do {
                    let remote = try transaction.getDocument(ref).data()
                    if let candidate, Self.newer(candidate, than: remote) {
                        transaction.setData(candidate, forDocument: ref, merge: true)
                        return candidate
                    }
                    return remote ?? [:]
                } catch { pointer?.pointee = error as NSError; return nil }
            }
            guard owner == expected else { return }
            guard var winner = result as? Document, !winner.isEmpty else { continue }
            if key.hasPrefix("goal/") {
                winner["id"] = String(key.dropFirst(5))
                winner["isDeleted"] = Self.deleted(winner)
            }
            guard JSONSerialization.isValidJSONObject(winner) else { continue }
            if key == "advancedPayProfile" {
                guard let raw = winner["json"] as? String,
                      let profile = (try? JSONSerialization.jsonObject(with: Data(raw.utf8))) as? Document,
                      profile["schemaVersion"] as? Int == 1 else { continue }
            }
            var latest = records(storageKey)
            if Self.newer(winner, than: latest[key]) {
                if key == "payInput", let local = latest[key] {
                    for field in ["localSaturdayExtraHours", "localSaturdayExtraRate",
                                  "localSundayExtraHours", "localSundayExtraRate"] where winner[field] == nil {
                        winner[field] = local[field]
                    }
                }
                latest[key] = winner
                persist(latest, key: storageKey)
            }
        }
    }
}
