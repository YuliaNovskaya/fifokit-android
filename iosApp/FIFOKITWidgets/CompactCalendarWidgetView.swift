import SwiftUI
import WidgetKit

struct CompactCalendarWidgetView: View {
    let entry: RosterWidgetEntry
    @Environment(\.widgetFamily) private var family
    private var unlocked: Bool { entry.snapshot.hasPro(at: entry.date) }
    private var large: Bool { family == .systemLarge }

    var body: some View {
        Group {
            if !unlocked {
                VStack(alignment: .leading, spacing: 5) {
                    Text("ROSTER CALENDAR").font(.headline.bold())
                    Text("FIFOKIT Pro · Tap to unlock").font(.subheadline.bold()).foregroundStyle(WidgetPalette.orange)
                }
            } else if let calendar = WidgetRosterCalendar(entry.snapshot.roster) {
                monthGrid(calendar)
            } else { WidgetEmptyRoster() }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: unlocked ? .topLeading : .leading)
        .padding(large ? 12 : 8)
        .foregroundStyle(.white)
        .containerBackground(for: .widget) { WidgetPalette.background }
        .widgetURL(unlocked ? RosterWidgetSnapshot.openApp : RosterWidgetSnapshot.openPro)
    }

    private func monthGrid(_ calendar: WidgetRosterCalendar) -> some View {
        let weeks = calendar.month(containing: entry.date)
        return VStack(alignment: .leading, spacing: large ? 4 : 1) {
            Text("FIFOKIT · " + calendar.dateLabel(entry.date, format: "MMMM yyyy"))
                .font(.system(size: large ? 18 : 14, weight: .bold)).lineLimit(1)
            Text(calendar.roster.name)
                .font(.system(size: large ? 14 : 11)).foregroundStyle(WidgetPalette.secondary).lineLimit(1)
            HStack(spacing: 2) {
                ForEach(0..<7, id: \.self) { index in
                    Text(["M", "T", "W", "T", "F", "S", "S"][index])
                        .font(.system(size: large ? 12 : 9, weight: .bold))
                        .foregroundStyle(WidgetPalette.secondary).frame(maxWidth: .infinity)
                }
            }
            ForEach(weeks.indices, id: \.self) { row in
                HStack(spacing: 2) {
                    ForEach(0..<7, id: \.self) { column in
                        if let day = weeks[row][column] {
                            CalendarWidgetDay(day: day, large: large)
                        } else { Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity) }
                    }
                }.frame(maxHeight: .infinity)
            }
            Text("Green DAY · Blue NIGHT · Orange WORK · PH Holiday")
                .font(.system(size: large ? 11 : 9)).foregroundStyle(WidgetPalette.secondary)
                .lineLimit(1).minimumScaleFactor(0.75)
        }
    }
}

private struct CalendarWidgetDay: View {
    let day: WidgetRosterCalendar.MonthDay
    let large: Bool
    private var background: Color {
        switch day.shift {
        case "DAY": return WidgetPalette.day
        case "NIGHT": return WidgetPalette.night
        case "WORK": return WidgetPalette.orange
        default: return WidgetPalette.off
        }
    }
    private var foreground: Color {
        switch day.shift {
        case "DAY", "WORK": return WidgetPalette.background
        case "NIGHT": return .white
        default: return day.isToday && !day.isHoliday ? WidgetPalette.orange : .white
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            Text(day.isToday ? "[\(day.number)]" : String(day.number))
                .font(.system(size: large ? 16 : 11, weight: day.isToday ? .bold : .regular))
                .foregroundStyle(foreground).lineLimit(1).minimumScaleFactor(0.65)
                .frame(maxWidth: .infinity, maxHeight: .infinity).background(background)
            if day.isHoliday {
                Text("PH").font(.system(size: large ? 9 : 7, weight: .bold))
                    .foregroundStyle(WidgetPalette.background)
                    .frame(maxWidth: .infinity).background(WidgetPalette.holiday)
            }
        }
    }
}
