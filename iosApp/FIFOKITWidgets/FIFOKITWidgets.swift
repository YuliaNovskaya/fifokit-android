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

enum WidgetPalette {
    static let background = Color(red: 17/255, green: 17/255, blue: 17/255)
    static let off = Color(red: 36/255, green: 36/255, blue: 36/255)
    static let orange = Color(red: 245/255, green: 166/255, blue: 35/255)
    static let day = Color(red: 35/255, green: 173/255, blue: 35/255)
    static let night = Color(red: 57/255, green: 73/255, blue: 171/255)
    static let holiday = Color(red: 245/255, green: 203/255, blue: 102/255)
    static let secondary = Color(white: 0.78)
}

struct WidgetEmptyRoster: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("No active roster").font(.headline.bold())
            Text("Open FIFOKIT to create a roster").font(.caption).foregroundStyle(WidgetPalette.secondary)
        }
    }
}

struct SwingWidgetView: View {
    let entry: RosterWidgetEntry
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("FIFOKIT").font(.caption.bold()).foregroundStyle(WidgetPalette.orange)
            if let calendar = WidgetRosterCalendar(entry.snapshot.roster) {
                let swing = calendar.swing(on: entry.date)
                Text(swing.title).font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.65)
                Text(swing.period).lineLimit(1)
                Text(swing.change).lineLimit(1)
                Text(swing.next).fontWeight(.semibold).foregroundStyle(WidgetPalette.orange)
                    .lineLimit(1).minimumScaleFactor(0.70)
                Text(calendar.roster.name).font(.caption.bold()).foregroundStyle(WidgetPalette.secondary).lineLimit(1)
            } else { WidgetEmptyRoster() }
        }
        .font(.subheadline).foregroundStyle(.white)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading).padding(12)
        .containerBackground(for: .widget) { WidgetPalette.background }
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
