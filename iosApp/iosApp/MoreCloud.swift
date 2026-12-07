import Foundation
import FirebaseAuth
import FirebaseFirestore
import sharedKit

extension RosterServices {
    func checkSession(_ owner: String) throws {
        guard user?.uid == owner, Auth.auth().currentUser?.uid == owner else {
            throw SharingError("Your account changed. Please try again.")
        }
    }

    func syncAccountProfile(_ account: User) async throws {
        let db = Firestore.firestore()
        let uid = account.uid
        let ref = db.collection("users").document(uid)
        let email = account.email ?? ""
        let name = account.displayName ?? ""
        let time = Int64(Date().timeIntervalSince1970 * 1000)
        _ = try await db.runTransaction { transaction, pointer -> Any? in
            do {
                let data = try transaction.getDocument(ref).data()
                if data?["uid"] as? String == uid, data?["email"] as? String == email,
                   data?["displayName"] as? String == name { return true }
                transaction.setData(["uid": uid, "email": email, "displayName": name, "updatedAt": time,
                                     "createdAt": data?["createdAt"] ?? time, "schemaVersion": 1],
                                    forDocument: ref, merge: true)
                return true
            } catch { pointer?.pointee = error as NSError; return nil }
        }
    }

    func syncSettingsAndRosters(owner: String, backup: Bool) async throws {
        let db = Firestore.firestore()
        let account = db.collection("users").document(owner)
        let collection = account.collection("rosters")
        let store = preferences.store
        var keys = Set(store.rosters().filter { canSync($0.key, owner: owner) }.map(\.key))
        if !backup {
            let snapshot = try await collection.getDocuments(source: .server)
            keys.formUnion(snapshot.documents.map(\.documentID))
        }
        var activeFlags: [String: Bool] = [:]
        for key in keys.sorted() {
            try checkSession(owner)
            guard canSync(key, owner: owner) else { continue }
            let ref = collection.document(key)
            let stampKey = "roster." + key
            let editTime = preferences.stamp(stampKey)
            let last = max(1, editTime)
            let item = store.rosters().first { $0.key == key }
            if pendingRemoval(key, owner: owner) { continue }
            let candidate = try item.map { try RosterPublication(owner: owner, roster: $0, updatedAt: last).document() }
            let active = store.activeKey() == key
            let result = try await db.runTransaction { transaction, pointer -> Any? in
                do {
                    let remote = try transaction.getDocument(ref).data()
                    let removed = remote?["isDeleted"] as? Bool ?? remote?["deleted"] as? Bool ?? false
                    let remoteTime = (remote?["updatedAt"] as? NSNumber)?.int64Value ?? 0
                    if backup, candidate != nil, removed || remoteTime > last {
                        throw SharingError("A roster changed in the cloud. Use Sync now before backing up.")
                    }
                    if var fields = candidate, !removed, remote == nil || last > remoteTime {
                        fields["isActive"] = active
                        if remote == nil { fields["createdAt"] = last }
                        if remote?["shutdownsJson"] != nil { fields.removeValue(forKey: "shutdownsJson") }
                        transaction.setData(fields, forDocument: ref, merge: true)
                        return fields
                    }
                    return remote ?? [:]
                } catch { pointer?.pointee = error as NSError; return nil }
            }
            try checkSession(owner)
            guard !pendingRemoval(key, owner: owner), let fields = result as? [String: Any], !fields.isEmpty else { continue }
            let removed = fields["isDeleted"] as? Bool ?? fields["deleted"] as? Bool ?? false
            let time = (fields["updatedAt"] as? NSNumber)?.int64Value ?? 0
            if removed {
                store.remove(key: key)
                preferences.record(stampKey, at: time)
            } else if preferences.stamp(stampKey) == editTime {
                if !backup, item == nil || time > last {
                    guard let data = SharingCloud.decode(fields, key: key) else {
                        throw SharingError("Could not read cloud roster " + (fields["name"] as? String ?? key) + ".")
                    }
                    store.install(roster: data)
                }
                preferences.record(stampKey, at: time)
            }
            if !removed { activeFlags[key] = fields["isActive"] as? Bool ?? fields["active"] as? Bool ?? false }
            bindRoster(key, owner: owner)
        }

        try checkSession(owner)
        let active = store.activeKey()
        let candidate = preferences.settingsDocument(owner: owner, active: canSync(active, owner: owner) ? active : "")
        let localTime = preferences.settingsStamp(owner)
        let ref = account.collection("settings").document("app")
        let result = try await db.runTransaction { transaction, pointer -> Any? in
            do {
                let remote = try transaction.getDocument(ref).data()
                let remoteTime = (remote?["updatedAt"] as? NSNumber)?.int64Value ?? 0
                if backup && remoteTime > localTime {
                    throw SharingError("Settings changed in the cloud. Use Sync now before backing up.")
                }
                if remote == nil || localTime > remoteTime {
                    transaction.setData(candidate, forDocument: ref, merge: true)
                    return candidate
                }
                return remote ?? [:]
            } catch { pointer?.pointee = error as NSError; return nil }
        }
        try checkSession(owner)
        if let fields = result as? [String: Any], preferences.settingsStamp(owner) == localTime {
            preferences.applySettings(fields, owner: owner)
            let selected = fields["activeRosterCloudId"] as? String ?? ""
            for (key, markedActive) in activeFlags where markedActive != (key == selected) {
                try checkSession(owner)
                let roster = collection.document(key)
                _ = try await db.runTransaction { transaction, pointer -> Any? in
                    do {
                        let settings = try transaction.getDocument(ref).data()
                        guard settings?["activeRosterCloudId"] as? String == selected,
                              let current = try transaction.getDocument(roster).data(),
                              !(current["isDeleted"] as? Bool ?? current["deleted"] as? Bool ?? false) else { return true }
                        transaction.updateData(["isActive": key == selected], forDocument: roster)
                        return true
                    } catch { pointer?.pointee = error as NSError; return nil }
                }
            }
        }
    }

    func deleteCloudData(owner: String) async throws {
        let db = Firestore.firestore()
        let account = db.collection("users").document(owner)
        let shares = db.collection("rosterShares")
        let invites = db.collection("rosterInvites")
        let queries: [Query] = [shares.whereField("ownerId", isEqualTo: owner), shares.whereField("userId", isEqualTo: owner),
                                invites.whereField("ownerId", isEqualTo: owner), invites.whereField("acceptedBy", isEqualTo: owner)]
            + ["rosters", "settings", "finance", "financialGoals", "savedCalculations"].map { account.collection($0) as Query }
        for query in queries {
            while true {
                try checkSession(owner)
                let docs = try await query.limit(to: 400).getDocuments(source: .server).documents
                guard !docs.isEmpty else { break }
                try checkSession(owner)
                let batch = db.batch()
                for doc in docs { batch.deleteDocument(doc.reference) }
                try await batch.commit()
            }
        }
        try checkSession(owner)
        try await account.delete()
    }
}
