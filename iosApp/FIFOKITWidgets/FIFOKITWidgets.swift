import Foundation
import SwiftUI
import WidgetKit

struct RosterWidgetEntry: TimelineEntry {
    let date: Date
    let snapshot: RosterWidgetSnapshot
}

struct RosterWidgetProvider: TimelineProvider {
    func placeholder(in context: Context) -> RosterWidgetEntry {
        let sample = RosterWidgetSnapshot.Roster(name: "My roster", start: "2026-01-01", shutdown: false,
            periods: [.init(type: "WORK", days: 14), .init(type: "OFF", days: 7)], holidays: [])
        return RosterWidgetEntry(date: .now, snapshot: .init(roster: sample, isPro: true, proUntil: nil))
    }

    func getSnapshot(in context: Context, completion: @escaping (RosterWidgetEntry) -> Void) {
        completion(.init(date: .now, snapshot: RosterWidgetSnapshot.read() ?? .empty))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<RosterWidgetEntry>) -> Void) {
        let snapshot = RosterWidgetSnapshot.read() ?? .empty
        let now = Date()
        let calendar = WidgetRosterCalendar.localCalendar
        let today = calendar.startOfDay(for: now)
        let midnights = (1...7).compactMap { calendar.date(byAdding: .day, value: $0, to: today) }
        var dates = Set([now] + midnights)
        if let expiry = snapshot.proUntil, expiry > now, let end = midnights.last, expiry <= end {
            dates.insert(expiry)
        }
        let entries = dates.sorted().map { RosterWidgetEntry(date: $0, snapshot: snapshot) }
        completion(Timeline(entries: entries, policy: .after(midnights.first ?? now.addingTimeInterval(86400))))
    }
}

struct WidgetPalette {
    let scheme: ColorScheme
    init(appearance: String?, system: ColorScheme) {
        switch appearance {
        case "light": scheme = .light
        case "dark": scheme = .dark
        default: scheme = system
        }
    }

    static let orange = FifokitPalette.work
    static let day = FifokitPalette.day
    static let night = FifokitPalette.night
    // Match IosCalendarColors: dark Material tertiaryContainer / onTertiaryContainer.
    static let holiday = Color(red: 99/255, green: 59/255, blue: 72/255)
    static let holidayText = Color(red: 255/255, green: 216/255, blue: 228/255)
    static let ink = FifokitPalette.ink

    var background: Color { scheme == .dark ? Self.ink : Color(white: 0.98) }
    var inactive: Color { scheme == .dark ? Color(white: 27/255) : .white }
    var off: Color { FifokitPalette.off }
    var foreground: Color { scheme == .dark ? .white : Self.ink }
    var secondary: Color { scheme == .dark ? Color(white: 0.78) : Color(white: 0.32) }
    var accent: Color { FifokitPalette.accent(for: scheme) }

    func shift(_ type: String?) -> Color {
        switch type {
        case "WORK": return Self.orange
        case "DAY": return Self.day
        case "NIGHT": return Self.night
        case "OFF": return off
        default: return inactive
        }
    }

    func shiftText(_ type: String?) -> Color {
        switch type {
        case "WORK", "DAY", "OFF": return Self.ink
        case "NIGHT": return .white
        default: return foreground
        }
    }
}

struct WidgetEmptyRoster: View {
    let palette: WidgetPalette
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("No active roster").font(.headline.bold())
            Text("Open FIFOKIT to create a roster").font(.caption).foregroundStyle(palette.secondary)
        }
    }
}

struct SwingWidgetView: View {
    let entry: RosterWidgetEntry
    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var systemColorScheme
    private var palette: WidgetPalette { WidgetPalette(appearance: entry.snapshot.appearance, system: systemColorScheme) }
    private var accent: Color {
        family == .systemSmall && palette.scheme == .light ? WidgetPalette.orange : palette.accent
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("FIFOKIT").font(.caption.bold()).foregroundStyle(accent)
            if let calendar = WidgetRosterCalendar(entry.snapshot.roster) {
                let swing = calendar.swing(on: entry.date)
                Text(swing.title).font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.65)
                Text(swing.period).lineLimit(1)
                Text(swing.change).lineLimit(1)
                Text(swing.next).fontWeight(.semibold).foregroundStyle(accent)
                    .lineLimit(1).minimumScaleFactor(0.70)
                Text(calendar.roster.name).font(.caption.bold()).foregroundStyle(palette.secondary).lineLimit(1)
            } else { WidgetEmptyRoster(palette: palette) }
        }
        .font(.subheadline).foregroundStyle(palette.foreground)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading).padding(12)
        .containerBackground(for: .widget) { palette.background }
        .environment(\.colorScheme, palette.scheme)
        .widgetURL(RosterWidgetSnapshot.openApp)
    }
}

struct SwingStatusWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: RosterWidgetSnapshot.swingKind, provider: RosterWidgetProvider()) { entry in
            SwingWidgetView(entry: entry)
        }
        .configurationDisplayName("Swing Status")
        .description("Current swing status and next roster change")
        .supportedFamilies([.systemSmall, .systemMedium])
        .contentMarginsDisabled()
    }
}

struct CompactRosterCalendarWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: RosterWidgetSnapshot.calendarKind, provider: RosterWidgetProvider()) { entry in
            CompactCalendarWidgetView(entry: entry)
        }
        .configurationDisplayName("Compact Roster Calendar")
        .description("Current month FIFO roster calendar")
        .supportedFamilies([.systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

@main
struct FIFOKITWidgets: WidgetBundle {
    var body: some Widget {
        SwingStatusWidget()
        CompactRosterCalendarWidget()
    }
}
