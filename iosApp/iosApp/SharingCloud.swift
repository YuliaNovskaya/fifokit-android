import Foundation
import FirebaseFirestore
import sharedKit

struct SharingError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

struct CloudPeriod: Codable {
    let id: String
    let type: String
    let days: Int
}

struct RosterPublication: Codable, Equatable {
    let owner: String
    let key: String
    let fields: [String: String]
    let removed: Bool
    let revision: String
    let timestamp: Int64

    init(owner: String, roster: IosRosterData, updatedAt: Int64? = nil) {
        self.owner = owner
        key = roster.key
        fields = ["name": roster.name, "start": roster.start, "pattern": roster.pattern,
                  "sequence": roster.sequence, "states": roster.states]
        removed = false
        revision = UUID().uuidString
        timestamp = updatedAt ?? Int64(Date().timeIntervalSince1970 * 1000)
    }

    init(deleting key: String, owner: String) {
        self.key = key
        self.owner = owner
        fields = [:]
        removed = true
        revision = UUID().uuidString
        timestamp = Int64(Date().timeIntervalSince1970 * 1000)
    }

    func document() throws -> [String: Any] {
        var data: [String: Any] = [
            "id": key, "ownerId": owner, "schemaVersion": 4, "deviceId": "ios-" + key,
            "updatedAt": timestamp, "isDeleted": removed, "deletedAt": removed ? timestamp : 0
        ]
        if removed { return data }
        let source = fields["sequence"] ?? ""
        let periods: [CloudPeriod] = try source.dropFirst(2).split(separator: ",").enumerated().map { index, item in
            let pair = item.split(separator: ":")
            guard pair.count == 2, let days = Int(pair[1]), (1...99).contains(days) else {
                throw SharingError("This roster contains an invalid period.")
            }
            return CloudPeriod(id: "\(key)-\(index)", type: String(pair[0]), days: days)
        }
        let shutdown = source.hasPrefix("S:")
        data["name"] = fields["name"]
        data["pattern"] = fields["pattern"]
        data["startDate"] = fields["start"]
        data["isCustomRoster"] = !periods.isEmpty
        data["isShutdownRoster"] = shutdown
        data["scheduleSegmentsJson"] = String(decoding: try JSONEncoder().encode(periods), as: UTF8.self)
        data["customWorkDays"] = periods.first(where: { $0.type != "OFF" })?.days ?? 14
        data["customOffDays"] = periods.first(where: { $0.type == "OFF" })?.days ?? 7
        data["selectedStates"] = fields["states", default: ""].split(separator: ",").map(String.init)
        if shutdown, let start = RosterDates.date(fields["start"] ?? "") {
            data["endDate"] = RosterDates.iso(RosterDates.addDays(periods.reduce(0) { $0 + $1.days } - 1, to: start))
        } else { data["endDate"] = NSNull() }
        data["shutdownsJson"] = "[]"
        return data
    }
}

struct ViewerAccess: Identifiable {
    let id: String
    let viewer: String
    let roster: String
    let since: Int64
    let active: Bool
}

struct ReceivedRoster: Identifiable {
    let id: String
    let roster: IosRosterData
}

struct SharingCloud {
    let db: Firestore
    var now: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    private var shares: CollectionReference { db.collection("rosterShares") }
    private var invites: CollectionReference { db.collection("rosterInvites") }

    private func roster(_ owner: String, _ key: String) -> DocumentReference {
        db.collection("users").document(owner).collection("rosters").document(key)
    }
    private func validID(_ text: String) -> Bool { !text.isEmpty && !text.contains("/") && text != "." && text != ".." }

    func publish(_ change: RosterPublication) async throws {
        let ref = roster(change.owner, change.key)
        let payload = try change.document()
        _ = try await db.runTransaction { transaction, errorPointer -> Any? in
            do {
                let previous = try transaction.getDocument(ref)
                let existing = previous.data() ?? [:]
                // A delayed retry must not resurrect a deleted roster or replace a newer edit.
                if !change.removed && ((existing["isDeleted"] as? Bool ?? existing["deleted"] as? Bool ?? false)
                    || (existing["updatedAt"] as? NSNumber)?.int64Value ?? 0 > change.timestamp) { return true }
                var fields = payload
                if existing["shutdownsJson"] != nil { fields.removeValue(forKey: "shutdownsJson") }
                if change.removed { fields["isActive"] = false }
                if !previous.exists {
                    fields["createdAt"] = change.timestamp
                    fields["isActive"] = !change.removed
                }
                transaction.setData(fields, forDocument: ref, merge: true)
                return true
            } catch { errorPointer?.pointee = error as NSError; return nil }
        }
        if change.removed {
            // Mark deleted first. Clearing pending invitations and access is safe to retry.
            for collection in [invites, shares] {
                let result = try await collection.whereField("ownerId", isEqualTo: change.owner).getDocuments(source: .server)
                for doc in result.documents where doc.data()["rosterId"] as? String == change.key {
                    try await doc.reference.delete()
                }
            }
        }
    }

    func viewers(_ owner: String) async throws -> [ViewerAccess] {
        let snapshot = try await shares.whereField("ownerId", isEqualTo: owner).getDocuments(source: .server)
        return snapshot.documents.compactMap { doc in
            let d = doc.data()
            guard let viewer = d["userId"] as? String, !viewer.isEmpty else { return nil }
            return ViewerAccess(id: doc.documentID, viewer: viewer, roster: String(describing: d["rosterId"] ?? ""),
                since: (d["createdAt"] as? NSNumber)?.int64Value ?? 0,
                active: d["isActive"] as? Bool ?? d["active"] as? Bool ?? true)
        }
    }

    func createInvite(_ data: IosRosterData, owner: String, limit: Int) async throws -> URL {
        let records = try await viewers(owner)
        let people = Dictionary(grouping: records, by: \.viewer).mapValues { $0.map(\.since).min() ?? 0 }
        let allowed = Set(people.sorted { ($0.value, $0.key) < ($1.value, $1.key) }.prefix(limit).map(\.key))
        for row in records where row.active != allowed.contains(row.viewer) {
            let enabled = allowed.contains(row.viewer)
            try await shares.document(row.id).updateData(["isActive": enabled, "pausedAt": enabled ? 0 : now])
        }
        guard allowed.count < limit else {
            throw SharingError(limit == 1 ? "Your free sharing slot is in use." : "All 5 sharing slots are in use.")
        }
        let key = UUID().uuidString.lowercased()
        let created = now
        try await invites.document(key).setData([
            "inviteId": key, "rosterId": data.key, "ownerId": owner, "rosterName": data.name, "role": "VIEWER",
            "createdAt": created, "expiresAt": created + 604_800_000, "status": "PENDING", "recipientLimit": limit,
            "acceptedBy": "", "acceptedAt": 0
        ])
        return URL(string: "https://fifokit.com/invite/" + key)!
    }

    func remove(_ access: ViewerAccess) async throws { try await shares.document(access.id).delete() }

    func accept(_ id: String, viewer: String) async throws {
        guard UUID(uuidString: id) != nil else { throw SharingError("Invalid invite link.") }
        let ref = invites.document(id)
        let collection = shares
        _ = try await db.runTransaction { transaction, pointer -> Any? in
            do {
                let snap = try transaction.getDocument(ref)
                guard let d = snap.data(), let owner = d["ownerId"] as? String,
                      let key = d["rosterId"] as? String, !key.isEmpty, !key.contains("/"), !owner.isEmpty,
                      !owner.contains("/"), owner != viewer else { throw SharingError("This invitation cannot be accepted.") }
                if d["status"] as? String == "ACCEPTED", d["acceptedBy"] as? String == viewer { return true }
                let now = Int64(Date().timeIntervalSince1970 * 1000)
                guard d["status"] as? String == "PENDING", (d["expiresAt"] as? NSNumber)?.int64Value ?? 0 > now
                else { throw SharingError("This invite has expired or was already used.") }
                let access = collection.document(owner + "_" + key + "_" + viewer)
                transaction.setData(["ownerId": owner, "rosterId": key, "userId": viewer, "role": "VIEWER",
                    "inviteId": id, "createdAt": now, "isActive": true, "pausedAt": 0], forDocument: access)
                transaction.updateData(["status": "ACCEPTED", "acceptedBy": viewer, "acceptedAt": now], forDocument: ref)
                return true
            } catch { pointer?.pointee = error as NSError; return nil }
        }
    }

    func received(_ user: String) async throws -> [ReceivedRoster] {
        let result = try await shares.whereField("userId", isEqualTo: user).getDocuments(source: .server)
        var rows: [ReceivedRoster] = []
        for doc in result.documents {
            let d = doc.data()
            guard (d["isActive"] as? Bool ?? d["active"] as? Bool ?? true), d["role"] as? String == "VIEWER",
                let owner = d["ownerId"] as? String, validID(owner),
                let rawKey = d["rosterId"] else { continue }
            let key = String(describing: rawKey)
            guard validID(key) else { continue }
            let snapshot = try await roster(owner, key).getDocument(source: .server)
            guard let fields = snapshot.data(), !(fields["isDeleted"] as? Bool ?? fields["deleted"] as? Bool ?? false),
                  let data = Self.decode(fields, key: key) else { continue }
            rows.append(ReceivedRoster(id: doc.documentID, roster: data))
        }
        return rows.sorted { $0.roster.name.localizedCaseInsensitiveCompare($1.roster.name) == .orderedAscending }
    }

    static func decode(_ d: [String: Any], key: String) -> IosRosterData? {
        guard let start = d["startDate"] as? String else { return nil }
        let custom = d["isCustomRoster"] as? Bool ?? d["customRoster"] as? Bool ?? false
        let finite = d["isShutdownRoster"] as? Bool ?? d["shutdownRoster"] as? Bool ?? false
        var sequence = ""
        if custom {
            let raw = (d["scheduleSegmentsJson"] as? String ?? "[]").data(using: .utf8) ?? Data()
            var periods = (try? JSONSerialization.jsonObject(with: raw)) as? [[String: Any]] ?? []
            if periods.isEmpty {
                let work = max(1, d["customWorkDays"] as? Int ?? 14)
                let off = max(1, d["customOffDays"] as? Int ?? 7)
                if finite {
                    guard let end = d["endDate"] as? String, let last = RosterDates.date(end),
                          let first = RosterDates.date(start) else { return nil }
                    var left = RosterDates.calendar.dateComponents([.day], from: first, to: last).day.map { $0 + 1 } ?? 0
                    var working = true
                    while left > 0 {
                        let length = min(left, working ? work : off)
                        periods.append(["type": working ? "WORK" : "OFF", "days": length])
                        left -= length; working.toggle()
                    }
                } else { periods = [["type": "WORK", "days": work], ["type": "OFF", "days": off]] }
            }
            let values = periods.compactMap { period -> String? in
                guard let t = period["type"] as? String, let n = period["days"] as? Int else { return nil }
                return "\(t):\(n)"
            }
            guard !values.isEmpty, values.count == periods.count else { return nil }
            sequence = (finite ? "S:" : "C:") + values.joined(separator: ",")
        }
        let data = IosRosterData(key: key, name: d["name"] as? String ?? "Unnamed roster", start: start,
            pattern: d["pattern"] as? String ?? "TWO_ONE", sequence: sequence,
            states: (d["selectedStates"] as? [String] ?? ["WA"]).joined(separator: ","))
        return data.valid ? data : nil
    }
}
