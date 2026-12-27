import Foundation
import SwiftUI
import Combine
import Network
import UIKit
import FirebaseCore
import FirebaseAppCheck
import FirebaseAuth
import FirebaseFirestore
import GoogleSignIn
import StoreKit
import WidgetKit
import OSLog
import sharedKit

@MainActor
final class RosterServices: NSObject, ObservableObject, @preconcurrency IosRosterActions {
    let navigation = IosRosterNavigation()
    @Published private(set) var user: User?
    @Published private(set) var isPro = false
    @Published private(set) var appearance = "system"
    var preferredColorScheme: ColorScheme? {
        switch appearance {
        case "light": return .light
        case "dark": return .dark
        default: return nil
        }
    }
    func setAppearance(_ value: String) {
        guard ["system", "light", "dark"].contains(value) else { return }
        preferences.appearance = value
        appearance = value
        navigation.updateAppearance(value: value)
        publishWidgets()
    }
    private var checkedPro = false
    private var widgetProUntil: Date?
    private var proRefreshRevision = 0
    private let widgetLog = Logger(subsystem: "com.fifokit.iosApp", category: "Widgets")
    @Published private(set) var syncError: String?
    let preferences = MorePreferences()
    lazy var reminders = RosterReminders(preferences)
    @Published private(set) var accountOperation: String?
    private let network = NWPathMonitor()
    private var online = false
    private var autoSyncRunning = false
    private var autoSyncRequested = false
    private var sharingWrites = 0
    private var receivedTask: Task<Void, Never>?
    private var deletionPending: Bool {
        user.map { defaults.bool(forKey: "com.fifokit.deleting." + $0.uid) } ?? false
    }
    private var listener: AuthStateDidChangeListenerHandle?
    private var updates: Task<Void, Never>?
    private let finance = FinanceStore()
    @Published private(set) var financeSyncError: String?
    private var financeSyncRunning = false
    private var financeSyncRequested = false
    private var draining = false
    private let defaults = UserDefaults.standard
    #if DEBUG
    private var isStoreKitTestRun: Bool {
        ProcessInfo.processInfo.arguments.contains("-FIFOKITStoreKitTesting")
    }
    #endif
    private let queueKey = "com.fifokit.sharing.outbox.v1"
    var productIDs: [String] { Bundle.main.object(forInfoDictionaryKey: "FIFOKITProProductIDs") as? [String] ?? [] }

    override init() {
        super.init()
        appearance = preferences.appearance
        navigation.updateAppearance(value: appearance)
        if FirebaseApp.app() == nil,
           let url = Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist"),
           let options = FirebaseOptions(contentsOfFile: url.path),
           options.bundleID == Bundle.main.bundleIdentifier {
            #if DEBUG
            AppCheck.setAppCheckProviderFactory(AppCheckDebugProviderFactory())
            #endif
            FirebaseApp.configure(options: options)
        }
        if FirebaseApp.app() != nil {
            reminders.changeAccount(Auth.auth().currentUser?.uid)
            network.pathUpdateHandler = { [weak self] path in
                let connected = path.status == .satisfied
                Task { @MainActor in
                    guard let self else { return }
                    let reconnected = connected && !self.online
                    self.online = connected
                    if reconnected { self.requestAccountSync() }
                }
            }
            network.start(queue: DispatchQueue(label: "com.fifokit.connectivity"))
            listener = Auth.auth().addStateDidChangeListener { [weak self] _, user in
                Task { @MainActor in
                    guard let self else { return }
                    self.finance.switchAccount(to: user?.uid)
                    self.navigation.changeFinanceSession(identifier: user?.uid ?? "")
                    self.receivedTask?.cancel()
                    if self.user?.uid != user?.uid {
                        self.syncError = nil
                        self.financeSyncError = nil
                    }
                    self.user = user
                    self.reminders.changeAccount(user?.uid)
                    if let uid = user?.uid { self.preferences.bindGuestSettings(to: uid) }
                    self.refreshReceivedReminders()
                    self.navigation.updateSession(authenticated: user != nil)
                    self.requestAccountSync()
                }
            }
        }
        updates = Task { [weak self] in
            await self?.refreshPro()
            for await update in StoreKit.Transaction.updates {
                guard let self else { return }
                if case .verified(let receipt) = update, self.productIDs.contains(receipt.productID) {
                    await self.refreshPro()
                    await receipt.finish()
                }
            }
        }
    }

    func refreshPro() async {
        proRefreshRevision += 1
        let revision = proRefreshRevision
        var found = false
        var latestExpiry: Date?
        var hasOpenEndedAccess = false
        for await value in StoreKit.Transaction.currentEntitlements {
            guard case .verified(let receipt) = value, productIDs.contains(receipt.productID),
                  receipt.revocationDate == nil, !receipt.isUpgraded else { continue }
            found = true
            var expiry = receipt.expirationDate
            if let end = expiry, end <= Date(), let status = await receipt.subscriptionStatus,
               status.state == .inGracePeriod, case .verified(let renewal) = status.renewalInfo {
                expiry = renewal.gracePeriodExpirationDate
            }
            if let expiry { latestExpiry = max(expiry, latestExpiry ?? expiry) }
            else { hasOpenEndedAccess = true }
        }
        guard revision == proRefreshRevision else { return }
        #if DEBUG
        if !isStoreKitTestRun,
           let override = defaults.object(forKey: "com.fifokit.debug.pro") as? Bool {
            found = override
            hasOpenEndedAccess = true
        }
        #endif
        checkedPro = true
        widgetProUntil = found && !hasOpenEndedAccess ? latestExpiry : nil
        isPro = found
        navigation.updatePro(active: found)
        publishWidgets()
    }

    #if DEBUG
    func toggleDebugPro() {
        guard !isStoreKitTestRun else {
            Task { await refreshPro() }
            return
        }
        let active = !isPro
        defaults.set(active, forKey: "com.fifokit.debug.pro")
        proRefreshRevision += 1
        checkedPro = true
        widgetProUntil = nil
        isPro = active
        navigation.updatePro(active: active)
        publishWidgets()
    }
    #endif

    private func googleCredential() async throws -> AuthCredential {
        guard let options = FirebaseApp.app()?.options, let clientID = options.clientID else {
            throw SharingError("Google sign-in is not configured for this iOS build.")
        }
        let expected = clientID.components(separatedBy: ".").reversed().joined(separator: ".")
        let types = Bundle.main.object(forInfoDictionaryKey: "CFBundleURLTypes") as? [[String: Any]] ?? []
        guard types.contains(where: { ($0["CFBundleURLSchemes"] as? [String])?.contains(expected) == true }) else {
            throw SharingError("The Google sign-in callback is missing from this iOS build.")
        }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
            var presenter = scene.windows.first(where: \.isKeyWindow)?.rootViewController else {
            throw SharingError("Sign-in could not open.")
        }
        while let modal = presenter.presentedViewController { presenter = modal }
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
        let result = try await GIDSignIn.sharedInstance.signIn(withPresenting: presenter)
        guard let token = result.user.idToken?.tokenString else { throw SharingError("Google sign-in did not finish.") }
        return GoogleAuthProvider.credential(withIDToken: token, accessToken: result.user.accessToken.tokenString)
    }

    func signIn() async throws {
        do {
            let credential = try await googleCredential()
            _ = try await Auth.auth().signIn(with: credential)
            #if DEBUG
            print("FIFOKIT_AUTH: Firebase sign-in completed")
            #endif
        } catch {
            #if DEBUG
            var current: NSError? = error as NSError
            for _ in 0..<5 {
                guard let detail = current else { break }
                print("FIFOKIT_AUTH:", detail.domain, detail.code, detail.localizedDescription)
                if let response = detail.userInfo["FIRAuthErrorUserInfoDeserializedResponseKey"] as? [String: Any] {
                    let payload = response["error"] as? [String: Any] ?? response
                    if let message = payload["message"] as? String {
                        print("FIFOKIT_AUTH_SERVER:", message)
                    }
                }
                current = detail.userInfo[NSUnderlyingErrorKey] as? NSError
            }
            #endif
            throw error
        }
    }

    func signOut() throws {
        guard accountOperation == nil else { throw SharingError("An account operation is in progress.") }
        try Auth.auth().signOut()
        GIDSignIn.sharedInstance.signOut()
        reminders.changeAccount(nil)
    }

    func open(_ url: URL) {
        if url == RosterWidgetSnapshot.openApp { return }
        if url == RosterWidgetSnapshot.openPro { navigation.openWidgetPro(); return }
        if url.scheme?.lowercased() == "fifokit" {
            guard accountOperation == nil, url.host?.lowercased() == "invite",
                  url.user == nil, url.password == nil, url.port == nil,
                  url.query == nil, url.fragment == nil else { return }
            let parts = url.path.split(separator: "/")
            guard parts.count == 1, UUID(uuidString: String(parts[0])) != nil else { return }
            navigation.openInvite(identifier: String(parts[0]).lowercased())
            return
        }
        if url.scheme?.lowercased() != "https" {
            if FirebaseApp.app() != nil { _ = GIDSignIn.sharedInstance.handle(url) }
            return
        }
        guard accountOperation == nil else { return }
        let parts = url.path.split(separator: "/")
        guard url.host?.lowercased() == "fifokit.com" else { return }
        if parts == ["app", "finance"] { navigation.openPay(); return }
        guard parts.count == 2, parts[0] == "invite", UUID(uuidString: String(parts[1])) != nil else { return }
        navigation.openInvite(identifier: String(parts[1]))
    }

    func screen(page: String, roster: IosRosterData?, month: String, invite: String) -> UIViewController {
        UIHostingController(rootView: RosterDestination(services: self, page: page, own: roster, month: month, invite: invite))
    }

    func readFinance(kind: String) -> String { finance.read(kind) }

    func writeFinance(kind: String, json: String) {
        finance.write(kind, json: json)
        navigation.financeChanged()
        requestFinanceSync()
    }

    func requestFinanceSync() {
        guard !deletionPending, accountOperation != "delete" else { return }
        financeSyncRequested = true
        guard !financeSyncRunning, !autoSyncRunning, user != nil, accountOperation == nil else { return }
        financeSyncRunning = true
        Task {
            defer { financeSyncRunning = false }
            while financeSyncRequested, accountOperation == nil, !deletionPending, let owner = user?.uid {
                financeSyncRequested = false
                do {
                    try await finance.sync(owner: owner, db: Firestore.firestore())
                    if user?.uid == owner { financeSyncError = nil }
                } catch {
                    if user?.uid == owner { financeSyncError = error.localizedDescription }
                }
                navigation.financeChanged()
            }
        }
    }

    func cloud() throws -> (SharingCloud, String) {
        guard let user, FirebaseApp.app() != nil else { throw SharingError("Sign in before sharing a roster.") }
        return (SharingCloud(db: Firestore.firestore()), user.uid)
    }

    private func ownerKey(_ key: String) -> String { "com.fifokit.sharing.owner." + key }
    private var outbox: [String: RosterPublication] {
        get { (try? JSONDecoder().decode([String: RosterPublication].self, from: defaults.data(forKey: queueKey) ?? Data())) ?? [:] }
        set { if let data = try? JSONEncoder().encode(newValue) { defaults.set(data, forKey: queueKey) } }
    }

    func createInvite(_ roster: IosRosterData) async throws -> URL {
        guard accountOperation == nil, !deletionPending else { throw SharingError("An account operation is in progress.") }
        sharingWrites += 1
        defer { sharingWrites -= 1 }
        let (cloud, owner) = try self.cloud()
        if let existing = defaults.string(forKey: ownerKey(roster.key)), existing != owner {
            throw SharingError("Sign in to the account that originally shared this roster.")
        }
        await refreshPro()
        guard user?.uid == owner else { throw SharingError("Your account changed. Please try again.") }
        defaults.set(owner, forKey: ownerKey(roster.key))
        let publication = RosterPublication(owner: owner, roster: roster)
        preferences.record("roster." + roster.key, at: publication.timestamp)
        outbox[roster.key] = publication
        // Await publication before granting anyone access to this roster.
        await flush()
        guard outbox[roster.key] == nil, user?.uid == owner else {
            throw SharingError(syncError ?? "Roster sync is in progress. Please try again.")
        }
        return try await cloud.createInvite(roster, owner: owner, limit: isPro ? 5 : 1)
    }

    func rosterSaved(roster: IosRosterData) {
        preferences.rosterEdited()
        preferences.record("roster." + roster.key)
        selectionChanged()
        guard let owner = defaults.string(forKey: ownerKey(roster.key)) ?? user?.uid else { return }
        bindRoster(roster.key, owner: owner)
        outbox[roster.key] = RosterPublication(owner: owner, roster: roster, updatedAt: preferences.stamp("roster." + roster.key))
        Task { await flush() }
    }

    func rosterDeleted(key: String) {
        preferences.record("roster." + key)
        selectionChanged()
        guard let owner = defaults.string(forKey: ownerKey(key)) ?? user?.uid else { return }
        outbox[key] = RosterPublication(deleting: key, owner: owner)
        Task { await flush() }
    }

    func pendingRemoval(_ key: String, owner: String) -> Bool {
        outbox[key].map { $0.owner == owner && $0.removed } ?? false
    }

    private func requestAccountSync() {
        guard user != nil, !deletionPending else { return }
        autoSyncRequested = true
        guard accountOperation == nil, !autoSyncRunning else { return }
        autoSyncRunning = true
        Task {
            defer {
                autoSyncRunning = false
                if financeSyncRequested { requestFinanceSync() }
            }
            while autoSyncRequested, let account = user, accountOperation == nil, !deletionPending {
                autoSyncRequested = false
                let uid = account.uid
                do {
                    while financeSyncRunning || draining { try await Task.sleep(nanoseconds: 40_000_000) }
                    try checkSession(uid)
                    if accountOperation != nil { break }
                    try await syncAccountProfile(account)
                    await flush()
                    try checkSession(uid)
                    if let syncError { throw SharingError(syncError) }
                    try await syncSettingsAndRosters(owner: uid, backup: false)
                    try checkSession(uid)
                    try await finance.sync(owner: uid, db: Firestore.firestore())
                    try checkSession(uid)
                    preferences.finished("sync", owner: uid)
                    financeSyncError = nil
                    navigation.financeChanged()
                    refreshReceivedReminders()
                } catch {
                    if user?.uid == uid { syncError = error.localizedDescription }
                }
                navigation.settingsChanged()
                publishWidgets()
                objectWillChange.send()
            }
        }
    }

    func canSync(_ key: String, owner: String) -> Bool {
        defaults.string(forKey: ownerKey(key)).map { $0 == owner } ?? true
    }

    func bindRoster(_ key: String, owner: String) { defaults.set(owner, forKey: ownerKey(key)) }

    func publishWidgets(forceReload: Bool = false) {
        let previous = RosterWidgetSnapshot.read()
        let roster = preferences.store.widgetRoster().map { data in
            RosterWidgetSnapshot.Roster(
                name: data.name, start: data.start, shutdown: data.shutdown,
                periods: data.periods.map { .init(type: $0.type.name, days: Int($0.days)) },
                holidays: data.holidays
            )
        }
        let snapshot = RosterWidgetSnapshot(roster: roster,
            isPro: checkedPro ? isPro : previous?.isPro ?? false,
            proUntil: checkedPro ? widgetProUntil : previous?.proUntil,
            appearance: appearance)
        if snapshot != previous {
            do { try snapshot.save() }
            catch { widgetLog.error("Could not publish widget roster: \(error.localizedDescription, privacy: .public)"); return }
        } else if !forceReload { return }
        WidgetCenter.shared.reloadTimelines(ofKind: RosterWidgetSnapshot.swingKind)
        WidgetCenter.shared.reloadTimelines(ofKind: RosterWidgetSnapshot.calendarKind)
    }

    func selectionChanged() {
        publishWidgets()
        preferences.record(preferences.settingsKey(user?.uid))
        reminders.refresh()
    }

    func updateReminders(_ options: ReminderOptions) {
        let previous = preferences.reminders
        preferences.reminders = options
        selectionChanged()
        if options.enabled && options.shared && (!previous.enabled || !previous.shared) { refreshReceivedReminders() }
        objectWillChange.send()
    }

    func updateRegions(_ values: Set<String>) {
        preferences.store.setRegions(codes: values.sorted().joined(separator: ","))
        selectionChanged()
        navigation.settingsChanged()
        objectWillChange.send()
        let active = preferences.store.activeKey()
        guard let roster = preferences.store.rosters().first(where: { $0.key == active }),
              let owner = defaults.string(forKey: ownerKey(roster.key)) else { return }
        preferences.record("roster." + roster.key)
        outbox[roster.key] = RosterPublication(owner: owner, roster: roster, updatedAt: preferences.stamp("roster." + roster.key))
        Task { await flush() }
    }

    func reviewEligible() -> Bool { preferences.reviewEligible() }
    func reviewAnswered(accepted: Bool) { preferences.reviewAnswered(accepted) }

    func refreshReceivedReminders() {
        reminders.refresh()
        receivedTask?.cancel()
        guard !deletionPending, preferences.reminders.enabled, preferences.reminders.shared,
              let (cloud, uid) = try? cloud() else { return }
        receivedTask = Task {
            do {
                let values = try await cloud.received(uid)
                guard !Task.isCancelled, user?.uid == uid else { return }
                reminders.received(values, owner: uid)
            } catch {
                // Use the last successfully fetched rosters when the device is offline.
            }
        }
    }

    func acceptInvite(_ id: String) async throws {
        guard accountOperation == nil, !deletionPending else { throw SharingError("An account operation is in progress.") }
        sharingWrites += 1
        defer { sharingWrites -= 1 }
        let (cloud, uid) = try cloud()
        try await cloud.accept(id, viewer: uid)
        refreshReceivedReminders()
    }

    func removeAccess(_ row: ViewerAccess) async throws {
        guard accountOperation == nil, !deletionPending else { throw SharingError("An account operation is in progress.") }
        sharingWrites += 1
        defer { sharingWrites -= 1 }
        let (cloud, _) = try cloud()
        try await cloud.remove(row)
    }

    func performAccountOperation(_ operation: String) async throws {
        guard let account = user, accountOperation == nil else { throw SharingError("Sign in and try again.") }
        if deletionPending && operation != "delete" {
            throw SharingError("Account deletion was interrupted. Choose Delete account to finish.")
        }
        let uid = account.uid
        accountOperation = operation
        navigation.setAccountOperation(running: true)
        defer {
            accountOperation = nil
            navigation.setAccountOperation(running: false)
            navigation.settingsChanged()
            publishWidgets()
            refreshReceivedReminders()
            if autoSyncRequested { requestAccountSync() }
            if financeSyncRequested { requestFinanceSync() }
        }
        while autoSyncRunning || draining || financeSyncRunning || sharingWrites > 0 {
            try await Task.sleep(nanoseconds: 40_000_000)
        }
        try checkSession(uid)
        if operation == "delete" {
            let credential = try await googleCredential()
            _ = try await account.reauthenticate(with: credential)
            try checkSession(uid)
            defaults.set(true, forKey: "com.fifokit.deleting." + uid)
            try await deleteCloudData(owner: uid)
            try checkSession(uid)
            try await account.delete()
            receivedTask?.cancel()
            outbox = outbox.filter { $0.value.owner != uid }
            reminders.clear(owner: uid)
            finance.eraseAccount(uid)
            defaults.removeObject(forKey: "com.fifokit.deleting." + uid)
            GIDSignIn.sharedInstance.signOut()
            return
        }
        try await syncAccountProfile(account)
        await flush()
        try checkSession(uid)
        if let failed = syncError { throw SharingError(failed) }
        try await syncSettingsAndRosters(owner: uid, backup: operation == "backup")
        if operation == "sync" {
            try await finance.sync(owner: uid, db: Firestore.firestore())
            financeSyncError = nil
            navigation.financeChanged()
        }
        try checkSession(uid)
        preferences.finished(operation, owner: uid)
    }

    func flush() async {
        guard !draining, !deletionPending, accountOperation != "delete", let (cloud, owner) = try? self.cloud() else { return }
        draining = true
        defer {
            draining = false
            if let next = user?.uid, next != owner { Task { await self.flush() } }
        }
        var failed = Set<String>()
        syncError = nil
        while user?.uid == owner, !deletionPending, accountOperation != "delete", let change = outbox.values.first(where: { $0.owner == owner && !failed.contains($0.key) }) {
            do {
                try await cloud.publish(change)
                if outbox[change.key]?.revision == change.revision {
                    outbox.removeValue(forKey: change.key)
                    if change.removed { defaults.removeObject(forKey: ownerKey(change.key)) }
                }
            } catch { syncError = error.localizedDescription; failed.insert(change.key) }
        }
    }
}
