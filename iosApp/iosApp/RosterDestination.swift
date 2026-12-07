import SwiftUI
import FirebaseAuth
import StoreKit
import sharedKit

struct RosterDestination: View {
    @ObservedObject var services: RosterServices
    let page: String
    let own: IosRosterData?
    let month: String
    let invite: String
    var body: some View {
        if page == "annualEarningsPro" {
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
                    else if page == "account" { RosterAccount(services: services).navigationTitle("Account") }
                    else if page == "share", let own { ShareRosterView(services: services, roster: own) }
                    else if page == "received" { ReceivedRostersView(services: services, own: own) }
                    else if page == "accept" { AcceptRosterView(services: services, invite: invite) }
                }
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Back") { services.navigation.closePage() } } }
            }
            .id(services.user?.uid ?? "signed-out")
        }
    }
}

private struct RosterAccount: View {
    @ObservedObject var services: RosterServices
    @State private var problem: String?
    @State private var busy = false
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if let user = services.user {
                Text(user.email ?? user.displayName ?? "Signed in")
                Button("Sign out") {
                    do { try services.signOut() } catch { problem = error.localizedDescription }
                }
            } else {
                Button("Sign in with Google") {
                    busy = true
                    Task {
                        defer { busy = false }
                        do { try await services.signIn() } catch { problem = error.localizedDescription }
                    }
                }.buttonStyle(.borderedProminent).disabled(busy)
            }
            if let problem { Text(problem).foregroundStyle(.red) }
            if services.user != nil, let issue = services.financeSyncError {
                Text(issue).foregroundStyle(.red)
                Button("Retry finance sync") { services.requestFinanceSync() }
            }
            if let issue = services.syncError {
                Text(issue).foregroundStyle(.red)
                Button("Retry roster sync") { Task { await services.flush() } }
            }
        }.frame(maxWidth: .infinity, alignment: .leading).padding()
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
                                        let (cloud, _) = try services.cloud()
                                        try await cloud.remove(row); url = nil; try await refresh()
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
        }.navigationTitle("Share roster")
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
                            let (cloud, uid) = try services.cloud()
                            try await cloud.accept(invite, viewer: uid)
                            accepted = true; issue = nil
                        } catch { issue = error.localizedDescription }
                    }
                }.disabled(busy)
                if busy { ProgressView() }
                if let issue { Text(issue).foregroundStyle(.red) }
            }
        }.padding().navigationTitle("FIFOKIT roster invite")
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
        }.task(id: services.user?.uid) { await refresh() }.navigationTitle("Shared rosters")
    }
}

struct RosterProView: View {
    @ObservedObject var services: RosterServices
    var detail = "Share with up to 5 people and export 3-month, 6-month and annual PDFs."
    var onClose: (() -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var products: [Product] = []
    @State private var issue: String?
    @State private var busy = false
    private func close() { if let onClose { onClose() } else { dismiss() } }
    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                Text(detail)
                ForEach(products, id: \.id) { product in
                    Button(product.displayName + " · " + product.displayPrice) {
                        busy = true
                        Task {
                            defer { busy = false }
                            do {
                                switch try await product.purchase() {
                                case .success(.verified(let transaction)):
                                    await services.refreshPro(); await transaction.finish()
                                    if services.isPro { close() }
                                case .success(.unverified(_, _)): issue = "The purchase could not be verified."
                                case .pending: issue = "Purchase is pending approval."
                                case .userCancelled: break
                                @unknown default: break
                                }
                            } catch { issue = error.localizedDescription }
                        }
                    }.buttonStyle(.borderedProminent).disabled(busy)
                }
                Button("Restore purchases") {
                    Task {
                        do {
                            try await AppStore.sync(); await services.refreshPro()
                            if services.isPro { close() } else { issue = "No active FIFOKIT Pro subscription was found." }
                        } catch { issue = error.localizedDescription }
                    }
                }
                if let issue { Text(issue) }
            }.padding().navigationTitle("FIFOKIT Pro")
                .toolbar { Button("Close") { close() } }
        }.task {
            do {
                products = try await Product.products(for: services.productIDs).sorted { $0.price < $1.price }
                if products.isEmpty { issue = "FIFOKIT Pro subscriptions are not available in this build." }
            } catch { issue = error.localizedDescription }
        }
    }
}
