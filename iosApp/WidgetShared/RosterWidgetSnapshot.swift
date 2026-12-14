import Foundation

// Only the containing app writes this file. Each widget reads one atomic snapshot.
nonisolated struct RosterWidgetSnapshot: Codable, Equatable, Sendable {
    static let group = "group.com.fifokit.iosApp"
    static let swingKind = "FIFOKITSwingStatus"
    static let calendarKind = "FIFOKITCompactCalendar"
    static let openApp = URL(string: "fifokit-widget://open/app")!
    static let openPro = URL(string: "fifokit-widget://open/pro")!

    struct Period: Codable, Equatable, Sendable {
        var type: String
        var days: Int
    }

    struct Roster: Codable, Equatable, Sendable {
        var name: String
        var start: String
        var shutdown: Bool
        var periods: [Period]
        var holidays: [String]
    }

    var roster: Roster?
    var isPro: Bool
    var proUntil: Date?
    // Optional so snapshots saved before appearance settings still decode.
    var appearance: String? = nil
    // A relaunch after travel invalidates entries scheduled in the previous time zone.
    var timeZoneID = TimeZone.current.identifier
    static let empty = Self(roster: nil, isPro: false, proUntil: nil)

    func hasPro(at date: Date) -> Bool { isPro && (proUntil.map { date < $0 } ?? true) }

    private static var file: URL? {
        guard let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else { return nil }
        return container.appendingPathComponent("roster-widgets-v1.json")
    }

    static func read() -> Self? {
        guard let file, let bytes = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(Self.self, from: bytes)
    }

    func save() throws {
        guard let file = Self.file else { throw CocoaError(.fileNoSuchFile) }
        let data = try JSONEncoder().encode(self)
        try data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}
