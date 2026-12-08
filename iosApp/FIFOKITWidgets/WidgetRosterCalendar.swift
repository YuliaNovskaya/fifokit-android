import Foundation

struct WidgetRosterCalendar {
    struct Position {
        let period: RosterWidgetSnapshot.Period
        let day: Int
        var untilChange: Int { period.days - day + 1 }
    }

    struct MonthDay {
        let number: Int
        let shift: String?
        let isToday: Bool
        let isHoliday: Bool
    }

    let roster: RosterWidgetSnapshot.Roster
    let calendar: Calendar
    let start: Date
    let duration: Int
    let holidays: Set<String>

    static var localCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .autoupdatingCurrent
        return calendar
    }

    init?(_ roster: RosterWidgetSnapshot.Roster?, calendar: Calendar = WidgetRosterCalendar.localCalendar) {
        guard let roster, !roster.periods.isEmpty,
              roster.periods.allSatisfy({ (1...99).contains($0.days) && ["WORK", "DAY", "NIGHT", "OFF"].contains($0.type) })
        else { return nil }
        let parts = roster.start.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3, let start = calendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2]))
        else { return nil }
        self.roster = roster
        self.calendar = calendar
        self.start = calendar.startOfDay(for: start)
        duration = roster.periods.reduce(0) { $0 + $1.days }
        holidays = Set(roster.holidays)
    }

    func adding(_ days: Int, to date: Date) -> Date {
        calendar.date(byAdding: .day, value: days, to: calendar.startOfDay(for: date))!
    }

    func position(on date: Date) -> Position? {
        let day = calendar.startOfDay(for: date)
        guard let offset = calendar.dateComponents([.day], from: start, to: day).day, offset >= 0,
              !roster.shutdown || offset < duration else { return nil }
        var index = offset % duration
        for period in roster.periods {
            if index < period.days { return Position(period: period, day: index + 1) }
            index -= period.days
        }
        return nil
    }

    func month(containing today: Date) -> [[MonthDay?]] {
        let components = calendar.dateComponents([.year, .month], from: today)
        guard let year = components.year, let month = components.month, let first = calendar.date(from: components),
              let range = calendar.range(of: .day, in: .month, for: first) else { return [] }
        let leading = (calendar.component(.weekday, from: first) + 5) % 7
        var cells = [MonthDay?](repeating: nil, count: leading)
        for number in range {
            let date = adding(number - 1, to: first)
            let iso = String(format: "%04d-%02d-%02d", year, month, number)
            cells.append(MonthDay(number: number, shift: position(on: date)?.period.type,
                                  isToday: calendar.isDate(date, inSameDayAs: today), isHoliday: holidays.contains(iso)))
        }
        while cells.count % 7 != 0 { cells.append(nil) }
        return stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<($0 + 7)]) }
    }

    func dateLabel(_ date: Date, format: String) -> String {
        let formatter = DateFormatter()
        formatter.locale = .autoupdatingCurrent
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = format
        return formatter.string(from: date)
    }

    struct Swing {
        let title: String
        let period: String
        let change: String
        let next: String
    }

    func swing(on date: Date) -> Swing {
        if calendar.startOfDay(for: date) < start {
            return Swing(title: roster.shutdown ? "SHUTDOWN SOON" : "NOT STARTED",
                         period: roster.shutdown ? "Shutdown roster" : roster.name,
                         change: "Waiting to start", next: "Starts " + dateLabel(start, format: "d MMM"))
        }
        guard let position = position(on: date) else {
            return Swing(title: "SHUTDOWN ENDED", period: "Shutdown roster", change: "Roster inactive",
                         next: "Ended " + dateLabel(adding(duration - 1, to: start), format: "d MMM"))
        }
        let working = position.period.type != "OFF"
        let next = dateLabel(adding(position.untilChange, to: date), format: "d MMM")
        return Swing(title: working ? "ON SWING" : "OFF SWING",
                     period: "Day \(position.day) of \(position.period.days)",
                     change: "\(position.untilChange) days until change",
                     next: (working ? "R&R starts " : "Work starts ") + next)
    }
}
