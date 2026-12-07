import SwiftUI
import Combine
import UIKit
import FirebaseCore
import FirebaseAuth
import FirebaseFirestore
import GoogleSignIn
import StoreKit
import sharedKit

@MainActor
final class RosterServices: NSObject, ObservableObject, @preconcurrency IosRosterActions {
    let navigation = IosRosterNavigation()
    @Published private(set) var user: User?
    @Published private(set) var isPro = false
    @Published private(set) var syncError: String?
    private var listener: AuthStateDidChangeListenerHandle?
    private var updates: Task<Void, Never>?
    private let finance = FinanceStore()
    @Published private(set) var financeSyncError: String?
    private var financeSyncRunning = false
    private var financeSyncRequested = false
    private var draining = false
    private let defaults = UserDefaults.standard
    private let queueKey = "com.fifokit.sharing.outbox.v1"
    var productIDs: [String] { Bundle.main.object(forInfoDictionaryKey: "FIFOKITProProductIDs") as? [String] ?? [] }

    override init() {
        super.init()
        if FirebaseApp.app() == nil,
           let url = Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist"),
           let options = FirebaseOptions(contentsOfFile: url.path),
           options.bundleID == Bundle.main.bundleIdentifier {
            FirebaseApp.configure(options: options)
        }
        if FirebaseApp.app() != nil {
            listener = Auth.auth().addStateDidChangeListener { [weak self] _, user in
                Task { @MainActor in
                    guard let self else { return }
                    self.finance.switchAccount(to: user?.uid)
                    self.navigation.changeFinanceSession(identifier: user?.uid ?? "")
                    self.user = user
                    self.navigation.updateSession(authenticated: user != nil)
                    self.requestFinanceSync()
                    await self.flush()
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
        var found = false
        for await value in StoreKit.Transaction.currentEntitlements {
            if case .verified(let receipt) = value, productIDs.contains(receipt.productID),
               receipt.revocationDate == nil, !receipt.isUpgraded { found = true }
        }
        isPro = found
        navigation.updatePro(active: found)
    }

    func signIn() async throws {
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
        let credential = GoogleAuthProvider.credential(withIDToken: token, accessToken: result.user.accessToken.tokenString)
        _ = try await Auth.auth().signIn(with: credential)
    }

    func signOut() throws {
        try Auth.auth().signOut()
        GIDSignIn.sharedInstance.signOut()
        navigation.closePage()
    }

    func open(_ url: URL) {
        if url.scheme?.lowercased() != "https" {
            if FirebaseApp.app() != nil { _ = GIDSignIn.sharedInstance.handle(url) }
            return
        }
        let parts = url.path.split(separator: "/")
        guard url.host?.lowercased() == "fifokit.com" else { return }
        if parts == ["app", "finance"] { navigation.openPay(); return }
        guard parts.count == 2, parts[0] == "invite", UUID(uuidString: String(parts[1])) != nil else { return }
        navigation.openInvite(identifier: String(parts[1]))
    }

    func screen(page: String, roster: IosRosterData?, month: String, invite: String) -> UIViewController {
        UIHostingController(rootView: RosterDestination(services: self, page: page, own: roster, month: month, invite: invite)
            .tint(.orange).preferredColorScheme(.dark))
    }

    func readFinance(kind: String) -> String { finance.read(kind) }

    func writeFinance(kind: String, json: String) {
        finance.write(kind, json: json)
        navigation.financeChanged()
        requestFinanceSync()
    }

    func requestFinanceSync() {
        financeSyncRequested = true
        guard !financeSyncRunning, user != nil else { return }
        financeSyncRunning = true
        Task {
            defer { financeSyncRunning = false }
            while financeSyncRequested, let owner = user?.uid {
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
        let (cloud, owner) = try self.cloud()
        if let existing = defaults.string(forKey: ownerKey(roster.key)), existing != owner {
            throw SharingError("Sign in to the account that originally shared this roster.")
        }
        await refreshPro()
        guard user?.uid == owner else { throw SharingError("Your account changed. Please try again.") }
        defaults.set(owner, forKey: ownerKey(roster.key))
        let publication = RosterPublication(owner: owner, roster: roster)
        outbox[roster.key] = publication
        // Await publication before granting anyone access to this roster.
        await flush()
        guard outbox[roster.key] == nil, user?.uid == owner else {
            throw SharingError(syncError ?? "Roster sync is in progress. Please try again.")
        }
        return try await cloud.createInvite(roster, owner: owner, limit: isPro ? 5 : 1)
    }

    func rosterSaved(roster: IosRosterData) {
        guard let owner = defaults.string(forKey: ownerKey(roster.key)) else { return }
        outbox[roster.key] = RosterPublication(owner: owner, roster: roster)
        Task { await flush() }
    }

    func rosterDeleted(key: String) {
        guard let owner = defaults.string(forKey: ownerKey(key)) else { return }
        outbox[key] = RosterPublication(deleting: key, owner: owner)
        Task { await flush() }
    }

    func flush() async {
        guard !draining, let (cloud, owner) = try? self.cloud() else { return }
        draining = true
        defer {
            draining = false
            if let next = user?.uid, next != owner { Task { await self.flush() } }
        }
        var failed = Set<String>()
        syncError = nil
        while user?.uid == owner, let change = outbox.values.first(where: { $0.owner == owner && !failed.contains($0.key) }) {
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
