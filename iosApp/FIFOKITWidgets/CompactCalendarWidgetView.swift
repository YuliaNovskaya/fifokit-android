import SwiftUI
import WidgetKit

struct CompactCalendarWidgetView: View {
    let entry: RosterWidgetEntry
    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var systemColorScheme
    private var unlocked: Bool { entry.snapshot.hasPro(at: entry.date) }
    private var large: Bool { family == .systemLarge }
    private var palette: WidgetPalette { WidgetPalette(appearance: entry.snapshot.appearance, system: systemColorScheme) }

    var body: some View {
        Group {
            if !unlocked {
                VStack(alignment: .leading, spacing: 5) {
                    Text("ROSTER CALENDAR").font(.headline.bold())
                    Text("FIFOKIT Pro · Tap to unlock").font(.subheadline.bold()).foregroundStyle(palette.accent)
                }
            } else if let calendar = WidgetRosterCalendar(entry.snapshot.roster) {
                monthGrid(calendar)
            } else { WidgetEmptyRoster(palette: palette) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: unlocked ? .topLeading : .leading)
        .padding(large ? 12 : 8)
        .foregroundStyle(palette.foreground)
        .containerBackground(for: .widget) { palette.background }
        .environment(\.colorScheme, palette.scheme)
        .widgetURL(unlocked ? RosterWidgetSnapshot.openApp : RosterWidgetSnapshot.openPro)
    }

    private func monthGrid(_ calendar: WidgetRosterCalendar) -> some View {
        let weeks = calendar.month(containing: entry.date)
        return VStack(alignment: .leading, spacing: large ? 5 : 2) {
            HStack(spacing: 6) {
                Text("FIFOKIT").foregroundStyle(WidgetPalette.orange)
                Text(calendar.dateLabel(entry.date, format: "MMMM yyyy"))
            }
            .font(.system(size: large ? 17 : 13, weight: .bold)).lineLimit(1).minimumScaleFactor(0.8)
            Text(calendar.roster.name)
                .font(.system(size: large ? 12 : 10)).foregroundStyle(palette.secondary).lineLimit(1)
            HStack(spacing: 2) {
                ForEach(0..<7, id: \.self) { index in
                    Text(["M", "T", "W", "T", "F", "S", "S"][index])
                        .font(.system(size: large ? 11 : 8, weight: .bold))
                        .foregroundStyle(palette.secondary).frame(maxWidth: .infinity)
                }
            }
            VStack(spacing: large ? 3 : 2) {
                ForEach(weeks.indices, id: \.self) { row in
                    HStack(spacing: large ? 3 : 2) {
                        ForEach(0..<7, id: \.self) { column in
                            if let day = weeks[row][column] {
                                CalendarWidgetDay(day: day, large: large, palette: palette)
                            } else { Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity) }
                        }
                    }.frame(maxHeight: .infinity)
                }
            }.frame(maxHeight: .infinity).layoutPriority(1)
            legend(calendar.roster)
        }
    }

    private func legend(_ roster: RosterWidgetSnapshot.Roster) -> some View {
        let types = Set(roster.periods.map(\.type))
        let labels = ["DAY", "NIGHT", "WORK", "OFF"].filter { types.contains($0) } + ["PH"]
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: large ? 6 : 4) {
                ForEach(labels, id: \.self) { label in
                    Text(label).font(.system(size: large ? 10 : 8, weight: .semibold))
                        .foregroundStyle(label == "PH" ? WidgetPalette.holidayText : palette.shiftText(label))
                        .padding(.horizontal, large ? 6 : 4).padding(.vertical, large ? 3 : 2)
                        .background(label == "PH" ? WidgetPalette.holiday : palette.shift(label),
                                    in: RoundedRectangle(cornerRadius: 3))
                }
            }.lineLimit(1).minimumScaleFactor(0.8)
            if large {
                Text("Bold outline = today · PH = public holiday")
                    .font(.system(size: 10)).foregroundStyle(palette.secondary).lineLimit(1).minimumScaleFactor(0.8)
            }
        }.padding(.top, large ? 3 : 1)
    }
}

private struct CalendarWidgetDay: View {
    let day: WidgetRosterCalendar.MonthDay
    let large: Bool
    let palette: WidgetPalette
    private var topColor: Color { day.isHoliday ? WidgetPalette.holiday : palette.shift(day.shift) }
    private var topText: Color { day.isHoliday ? WidgetPalette.holidayText : palette.shiftText(day.shift) }
    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: large ? 5 : 2) }

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                VStack(spacing: 0) {
                    topColor.frame(height: geometry.size.height / 2)
                    palette.shift(day.shift).frame(height: geometry.size.height / 2)
                }
                if large {
                    VStack(spacing: 0) {
                        HStack(spacing: 3) {
                            dateNumber(size: 14)
                            if day.isHoliday {
                                Text("PH").font(.system(size: 7, weight: .bold)).foregroundStyle(topText)
                            }
                        }.frame(maxWidth: .infinity).frame(height: geometry.size.height / 2)
                        Text(day.shift ?? "")
                            .font(.system(size: 9, weight: .semibold)).foregroundStyle(palette.shiftText(day.shift))
                            .lineLimit(1).minimumScaleFactor(0.7)
                            .frame(maxWidth: .infinity).frame(height: geometry.size.height / 2)
                    }
                } else {
                    dateNumber(size: 10)
                }
            }
            .frame(width: geometry.size.width, height: geometry.size.height)
            .clipShape(shape)
            .overlay {
                if day.isToday { shape.strokeBorder(palette.foreground, lineWidth: large ? 2.5 : 1.5) }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(day.number), \(day.shift ?? "Outside roster")" +
                            (day.isHoliday ? ", public holiday" : "") + (day.isToday ? ", today" : ""))
    }

    private func dateNumber(size: CGFloat) -> some View {
        Text(String(day.number))
            .font(.system(size: size, weight: day.isToday ? .heavy : .semibold))
            .foregroundStyle(day.isToday ? palette.background : topText)
            .lineLimit(1).minimumScaleFactor(0.75)
            .padding(.horizontal, day.isToday ? (large ? 4 : 3) : 1)
            .background {
                if day.isToday { RoundedRectangle(cornerRadius: 3).fill(palette.foreground) }
                else if day.isHoliday && !large { RoundedRectangle(cornerRadius: 2).fill(WidgetPalette.holiday) }
            }
    }
}
