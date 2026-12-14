import SwiftUI
import sharedKit

struct ReceivedCalendar: View {
    let partner: IosRosterData
    let own: IosRosterData?
    @State private var month = RosterDates.start(RosterDates.today)
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(partner.name).font(.title2)
                Text(partner.label + " · " + partner.start)
                RosterMonthControls(month: $month)
                SharedMonthGrid(month: month, roster: partner, partner: nil, receivedOnly: true)
                NavigationLink("Together") { TogetherCalendar(own: own, partner: partner) }
                    .buttonStyle(.bordered)
            }.padding()
        }.fifokitScreenTitle("Shared roster")
    }
}

private struct SharedMonthGrid: View {
    let month: Date
    let roster: IosRosterData
    let partner: IosRosterData?
    var receivedOnly = false
    private let headers = ["M","T","W","T","F","S","S"]
    var body: some View {
        let days = RosterDates.days(month)
        let leading = RosterDates.leading(month)
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 3), count: 7), spacing: 4) {
            ForEach(0..<7, id: \.self) { Text(headers[$0]).font(.caption.bold()) }
            ForEach(0..<(leading + days.count), id: \.self) { index in
                if index < leading { Color.clear.aspectRatio(1, contentMode: .fit) }
                else {
                    let day = days[index - leading]
                    let iso = RosterDates.iso(day)
                    let shift = receivedOnly ? roster.exportShift(iso: iso) : roster.shift(iso: iso)
                    let mine = !shift.isEmpty && shift != "OFF"
                    let theirs = partner?.exportShift(iso: iso)
                    let otherWorks = !(theirs ?? "").isEmpty && theirs != "OFF"
                    let code = partner == nil ? shift :
                        mine ? (otherWorks ? "Both work" : "Me") : (otherWorks ? "Partner" : "Both off")
                    let color: Color = if partner != nil {
                        !mine && !otherWorks ? FifokitPalette.off :
                            mine ? FifokitPalette.work.opacity(0.48) : .gray.opacity(0.24)
                    } else {
                        switch shift {
                        case "WORK": FifokitPalette.work
                        case "DAY": FifokitPalette.day
                        case "NIGHT": FifokitPalette.night
                        case "OFF": FifokitPalette.off
                        default: Color.clear
                        }
                    }
                    let foreground: Color = partner != nil ?
                        (!mine && !otherWorks ? FifokitPalette.ink : .primary) :
                        shift.isEmpty ? .primary : shift == "NIGHT" ? .white : FifokitPalette.ink
                    let holiday = roster.holiday(iso: iso) || partner?.holiday(iso: iso) == true
                    VStack(spacing: 0) {
                        HStack(spacing: 2) {
                            Text(String(index - leading + 1)).font(.caption.bold())
                            if holiday { Text("PH").font(.system(size: 8, weight: .bold)) }
                        }
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .foregroundStyle(holiday ? FifokitPalette.ink : foreground)
                        .background(holiday ? FifokitPalette.holiday : color)
                        Text(code).font(.system(size: 8)).lineLimit(1).minimumScaleFactor(0.6)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .foregroundStyle(foreground).background(color)
                    }.frame(maxWidth: .infinity).aspectRatio(1, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 5))
                }
            }
        }
    }
}

private struct SharedTime {
    var inMonth = 0
    var inQuarter = 0
    var periods: [(Date, Date, Int)] = []
    var weekend: (Date, Date)?
    init(month: Date, own: IosRosterData, partner: IosRosterData) {
        let end = RosterDates.addMonths(3, to: month)
        let next = RosterDates.addMonths(1, to: month)
        func shared(_ date: Date) -> Bool {
            let iso = RosterDates.iso(date)
            let mine = own.shift(iso: iso), other = partner.exportShift(iso: iso)
            return (mine.isEmpty || mine == "OFF") && (other.isEmpty || other == "OFF")
        }
        var date = month, first: Date?, count = 0
        while date < end {
            if shared(date) {
                if first == nil { first = date }
                count += 1; inQuarter += 1
                if date < next { inMonth += 1 }
            } else if let start = first {
                periods.append((start, RosterDates.addDays(-1, to: date), count)); first = nil; count = 0
            }
            date = RosterDates.addDays(1, to: date)
        }
        if let start = first { periods.append((start, RosterDates.addDays(-1, to: end), count)) }
        for index in 0..<100 {
            let day = RosterDates.addDays(index, to: month)
            if RosterDates.calendar.component(.weekday, from: day) == 7, shared(day), shared(RosterDates.addDays(1, to: day)) {
                weekend = (day, RosterDates.addDays(1, to: day)); break
            }
        }
    }
}

private struct TogetherCalendar: View {
    let own: IosRosterData?
    let partner: IosRosterData
    @State private var mineOnly = false
    @State private var month = RosterDates.start(RosterDates.today)
    private func range(_ a: Date, _ b: Date) -> String {
        RosterDates.iso(a) + (a == b ? "" : " – " + RosterDates.iso(b))
    }
    var body: some View {
        ScrollView {
            if let own {
                VStack(alignment: .leading, spacing: 16) {
                    Text(own.name + " + " + partner.name).font(.title2)
                    Picker("Calendar", selection: $mineOnly) { Text("My roster").tag(true); Text("Together").tag(false) }
                        .pickerStyle(.segmented)
                    if !mineOnly {
                        let summary = SharedTime(month: month, own: own, partner: partner)
                        Text("Shared time").font(.headline)
                        Text("\(summary.inMonth) shared days off in \(RosterDates.title(month))")
                        Text("\(summary.inQuarter) shared days off in the next 3 months")
                        if let weekend = summary.weekend { Text("Next free weekend: " + range(weekend.0, weekend.1)) }
                        if let longest = summary.periods.max(by: { $0.2 < $1.2 }) {
                            Text("Longest break: " + range(longest.0, longest.1))
                        }
                        if let first = summary.periods.first {
                            Button("Upcoming shared time: " + range(first.0, first.1)) { month = RosterDates.start(first.0) }
                        }
                    }
                    RosterMonthControls(month: $month)
                    SharedMonthGrid(month: month, roster: own, partner: mineOnly ? nil : partner)
                }.padding()
            } else { Text("Create your own roster to compare it with " + partner.name + ".").padding() }
        }.fifokitScreenTitle("Together")
    }
}
