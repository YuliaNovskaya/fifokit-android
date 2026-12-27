import Foundation
import SwiftUI
import FirebaseAuth
import StoreKit
import sharedKit

struct RosterDestination: View {
    @ObservedObject var services: RosterServices
    @Environment(\.colorScheme) private var systemColorScheme
    let page: String
    let own: IosRosterData?
    let month: String
    let invite: String
    var body: some View {
        destination
            .preferredColorScheme(services.preferredColorScheme)
            .tint(FifokitPalette.accent(for: services.preferredColorScheme ?? systemColorScheme))
    }

    @ViewBuilder
    private var destination: some View {
        if page == "yearRosterPro" {
            RosterProView(services: services,
                          detail: "See your full roster year with FIFOKIT Pro.",
                          onClose: { services.navigation.closePage() })
        } else if page == "widgetPro" {
            RosterProView(services: services, settings: true, onClose: { services.navigation.closePage() })
        } else if page == "settings" {
            MoreSettingsView(services: services)
        } else if page == "annualEarningsPro" {
            RosterProView(services: services,
                          detail: "Estimate yearly work days, hours and gross earnings with FIFOKIT Pro.",
                          onClose: { services.navigation.openPay() })
        } else if page == "financePro" {
            RosterProView(services: services,
                          detail: "Save and edit additional financial goals with FIFOKIT Pro.",
                          onClose: { services.navigation.closePage() })
        } else {
            NavigationStack {
                Group {
                    if page == "export", let own { RosterExportView(roster: own, month: month, services: services) }
                    else if page == "account" {
                        RosterAccount(services: services)
                            .fifokitScreenTitle("Account", onBack: { services.navigation.closePage() },
                                               backDisabled: services.accountOperation != nil)
                    }
                    else if page == "share", let own { ShareRosterView(services: services, roster: own) }
                    else if page == "received" { ReceivedRostersView(services: services, own: own) }
                    else if page == "accept" { AcceptRosterView(services: services, invite: invite) }
                }
            }
            .id(services.user?.uid ?? "signed-out")
        }
    }
}

struct RosterAccount: View {
    @ObservedObject var services: RosterServices
    var onSignedIn: (() -> Void)? = nil
    @State private var problem: String?
    @State private var signingIn = false
    @State private var confirmDelete = false

    private func perform(_ operation: String) {
        problem = nil
        Task {
            do { try await services.performAccountOperation(operation) }
            catch { problem = error.localizedDescription }
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let user = services.user {
                Text("Signed in").font(.headline)
                if let name = user.displayName, !name.isEmpty { Text(name) }
                if let email = user.email { Text(email) }
                Button(services.accountOperation == "sync" ? "Syncing..." : "Sync now") { perform("sync") }
                    .frame(maxWidth: .infinity, alignment: .center)
                if let time = services.preferences.date("sync", owner: user.uid) {
                    Text("Last sync: " + time.formatted(date: .abbreviated, time: .shortened))
                }
                Button(services.accountOperation == "backup" ? "Backing up..." : "Back up now") { perform("backup") }
                    .frame(maxWidth: .infinity, alignment: .center)
                if let time = services.preferences.date("backup", owner: user.uid) {
                    Text("Last backup: " + time.formatted(date: .abbreviated, time: .shortened))
                }
                Button("Sign out") {
                    do {
                        try services.signOut()
                        problem = nil
                        if onSignedIn == nil { services.navigation.closePage() }
                    }
                    catch { problem = error.localizedDescription }
                }.frame(maxWidth: .infinity, alignment: .center)
                Button(services.accountOperation == "delete" ? "Deleting account..." : "Delete account", role: .destructive) {
                    confirmDelete = true
                }.frame(maxWidth: .infinity, alignment: .center)
            } else {
                Text("Sign in to back up and sync your FIFOKIT data")
                Button("Sign in to continue") {
                    signingIn = true
                    problem = nil
                    Task {
                        do { try await services.signIn(); onSignedIn?() } catch { problem = error.localizedDescription }
                        signingIn = false
                    }
                }.buttonStyle(.borderedProminent).disabled(signingIn)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
            if let issue = problem ?? services.syncError ?? services.financeSyncError { Text(issue).foregroundStyle(.red) }
        }
        .frame(maxWidth: .infinity, alignment: .leading).padding()
        .disabled(services.accountOperation != nil)
        .alert("Delete account?", isPresented: $confirmDelete) {
            Button("Delete", role: .destructive) { perform("delete") }
            Button("Cancel", role: .cancel) {}
        } message: { Text("This permanently deletes your FIFOKIT cloud data and account.") }
    }
}

private struct ShareRosterView: View {
    @ObservedObject var services: RosterServices
    let roster: IosRosterData
    @State private var access: [ViewerAccess] = []
    @State private var url: URL?
    @State private var sharing = false
    @State private var paywall = false
    @State private var busy = false
    @State private var issue: String?
    private var count: Int { Set(access.filter(\.active).map(\.viewer)).count }
    private func refresh() async throws {
        let (cloud, owner) = try services.cloud()
        let result = try await cloud.viewers(owner)
        guard services.user?.uid == owner else { return }
        access = result
    }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(roster.name).font(.title2)
                if services.user == nil {
                    RosterAccount(services: services)
                } else {
                    Text(services.isPro ? "Pro sharing: \(count) of 5 people used." : "Free sharing: \(count) of 1 person used.")
                    if let url {
                        Text("Invite created").font(.headline)
                        Text(url.absoluteString).textSelection(.enabled)
                        Button("Share invite") { sharing = true }
                    } else if count >= (services.isPro ? 5 : 1) {
                        if services.isPro { Text("Remove access before sharing with another person.") }
                        else { Button("Upgrade to Pro") { paywall = true } }
                    } else {
                        Button("Create invite") {
                            busy = true; issue = nil
                            Task {
                                defer { busy = false }
                                do { url = try await services.createInvite(roster); try await refresh() }
                                catch { issue = error.localizedDescription }
                            }
                        }.disabled(busy)
                    }
                    let viewers = access.filter { $0.roster == roster.key }
                    if !viewers.isEmpty { Text("Shared access").font(.headline) }
                    ForEach(viewers) { row in
                        HStack {
                            Text(row.active ? "Viewer" : "Viewer · Paused")
                            Spacer()
                            Button("Remove access") {
                                busy = true
                                Task {
                                    defer { busy = false }
                                    do {
                                        try await services.removeAccess(row); url = nil; try await refresh()
                                    } catch { issue = error.localizedDescription }
                                }
                            }.disabled(busy)
                        }
                    }
                    if busy { ProgressView() }
                    if let issue {
                        Text(issue).foregroundStyle(.red)
                        Button("Try again") {
                            Task { do { try await refresh(); self.issue = nil } catch { self.issue = error.localizedDescription } }
                        }
                    }
                }
            }.padding().frame(maxWidth: .infinity, alignment: .leading)
        }.fifokitScreenTitle("Share roster", onBack: { services.navigation.closePage() },
                                   backDisabled: services.accountOperation != nil)
        .task(id: services.user?.uid) {
            access = []; url = nil; issue = nil
            if services.user != nil { do { try await refresh() } catch { issue = error.localizedDescription } }
        }
        .sheet(isPresented: $sharing) { if let url { ShareActivity(items: [url]) } }
        .sheet(isPresented: $paywall) { RosterProView(services: services) }
    }
}

private struct AcceptRosterView: View {
    @ObservedObject var services: RosterServices
    let invite: String
    @State private var busy = false
    @State private var accepted = false
    @State private var issue: String?
    var body: some View {
        VStack(spacing: 16) {
            if services.user == nil { RosterAccount(services: services) }
            else if accepted {
                Text("Roster added")
                Button("View roster") { services.navigation.showReceived() }
            } else {
                Text("A FIFOKIT user has shared their roster with you.")
                Button("Accept invite") {
                    busy = true
                    Task {
                        defer { busy = false }
                        do {
                            try await services.acceptInvite(invite)
                            accepted = true; issue = nil
                        } catch { issue = error.localizedDescription }
                    }
                }.disabled(busy)
                if busy { ProgressView() }
                if let issue { Text(issue).foregroundStyle(.red) }
            }
        }.padding().fifokitScreenTitle("FIFOKIT roster invite", onBack: { services.navigation.closePage() },
                                   backDisabled: services.accountOperation != nil)
    }
}

private struct ReceivedRostersView: View {
    @ObservedObject var services: RosterServices
    let own: IosRosterData?
    @State private var rows: [ReceivedRoster] = []
    @State private var busy = true
    @State private var issue: String?
    private func refresh() async {
        busy = true; issue = nil
        defer { busy = false }
        guard services.user != nil else { rows = []; return }
        do {
            let (cloud, uid) = try services.cloud()
            let result = try await cloud.received(uid)
            guard services.user?.uid == uid else { rows = []; return }
            rows = result
        } catch { rows = []; issue = error.localizedDescription }
    }
    var body: some View {
        Group {
            if services.user == nil { RosterAccount(services: services) }
            else if busy { ProgressView() }
            else if let issue {
                VStack { Text(issue); Button("Try again") { Task { await refresh() } } }
            } else if rows.isEmpty { Text("No shared rosters") }
            else {
                List(rows) { row in
                    NavigationLink {
                        ReceivedCalendar(partner: row.roster, own: own)
                    } label: {
                        VStack(alignment: .leading) { Text(row.roster.name); Text(row.roster.label).font(.subheadline) }
                    }
                }.refreshable { await refresh() }
            }
        }.task(id: services.user?.uid) { await refresh() }.fifokitScreenTitle("Shared rosters", onBack: { services.navigation.closePage() },
                                   backDisabled: services.accountOperation != nil)
    }
}

struct RosterProView: View {
    @ObservedObject var services: RosterServices
    var detail = "Share with up to 5 people and export 3-month, 6-month and annual PDFs."
    var settings = false
    var onClose: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var products: [Product] = []
    @State private var issue: String?
    @State private var busy = false
    @State private var manage = false
    private var showRestorePurchases: Bool {
        #if DEBUG
        return !services.isPro ||
            ProcessInfo.processInfo.arguments.contains("-FIFOKITStoreKitTesting")
        #else
        return !services.isPro
        #endif
    }
    private func close() { if let onClose { onClose() } else { dismiss() } }

    private func buy(_ product: Product) {
        busy = true
        issue = nil
        Task {
            defer { busy = false }
            do {
                switch try await product.purchase() {
                case .success(.verified(let transaction)):
                    await services.refreshPro()
                    await transaction.finish()
                    if services.isPro && !settings { close() }
                case .success(.unverified(_, _)): issue = "The purchase could not be verified."
                case .pending: issue = "Purchase pending"
                case .userCancelled: issue = "Purchase cancelled"
                @unknown default: break
                }
            } catch { issue = error.localizedDescription }
        }
    }
    private func plan(_ title: String, unit: Product.SubscriptionPeriod.Unit) -> some View {
        let product = products.first { $0.subscription?.subscriptionPeriod.unit == unit && $0.subscription?.subscriptionPeriod.value == 1 }
        return Button { if let product { buy(product) } } label: {
            Text(product.map { title + " - " + $0.displayPrice } ?? title)
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.borderedProminent)
        .controlSize(.large)
        .disabled(product == nil || busy)
    }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    if settings {
                        Text("Upgrade to FIFOKIT Pro")
                            .font(.title2.weight(.semibold))
                            .multilineTextAlignment(.center)
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Unlock Pro features:").font(.headline)
                            ForEach(["Multiple rosters", "Yearly roster view", "Advanced reminders", "Detailed financial tools",
                                     "Job and pay comparison", "Saved financial scenarios"], id: \.self) { Text($0) }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(16)
                        .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 16))
                    } else { Text(detail).multilineTextAlignment(.center) }
                    if services.isPro {
                        Text("FIFOKIT Pro is active").font(.headline)
                        Button("Manage subscription") { manage = true }
                            .buttonStyle(.bordered)
                            .controlSize(.large)
                    } else {
                        plan("Monthly", unit: .month)
                        plan("Annual", unit: .year)
                    }
                    if showRestorePurchases {
                        Button("Restore purchases") {
                            busy = true
                            Task {
                                defer { busy = false }
                                do {
                                    try await AppStore.sync()
                                    await services.refreshPro()
                                    if services.isPro {
                                        issue = nil
                                        if !settings { close() }
                                    } else { issue = "No active FIFOKIT Pro subscription was found." }
                                } catch { issue = error.localizedDescription }
                            }
                        }.disabled(busy)
                    }
                    if let issue { Text(issue).multilineTextAlignment(.center) }
                }.frame(maxWidth: .infinity).padding(20)
            }.fifokitScreenTitle("FIFOKIT Pro", onBack: close, backLabel: settings ? "Back" : "Close")
        }
        .manageSubscriptionsSheet(isPresented: $manage)
        .onChange(of: services.isPro) { _, active in if active { issue = nil } }
        .task {
            do {
                products = try await Product.products(for: services.productIDs)
                if products.isEmpty && !services.isPro { issue = "FIFOKIT Pro subscriptions are not available in this build." }
            } catch { issue = error.localizedDescription }
        }
    }
}
