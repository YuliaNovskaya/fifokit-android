import SwiftUI
import Foundation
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
                SharedMonthGrid(month: month, roster: partner, partner: nil)
                SharedCalendarLegend(compare: false)
                NavigationLink("Together") { TogetherCalendar(own: own, partner: partner) }
                    .buttonStyle(.bordered)
            }.padding()
        }.fifokitScreenTitle("Shared roster")
    }
}

// App calendar colours are deliberately separate from the widget/accent palette.
private struct SharedCalendarFill {
    let red: Double
    let green: Double
    let blue: Double

    init(_ hex: UInt32) {
        red = Double((hex >> 16) & 255) / 255
        green = Double((hex >> 8) & 255) / 255
        blue = Double(hex & 255) / 255
    }
    init(red: Double, green: Double, blue: Double) {
        self.red = red; self.green = green; self.blue = blue
    }
    var color: Color { Color(.sRGB, red: red, green: green, blue: blue, opacity: 1) }
    var ink: Color {
        func linear(_ value: Double) -> Double {
            value <= 0.04045 ? value / 12.92 : pow((value + 0.055) / 1.055, 2.4)
        }
        let luminance = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
        return luminance > 0.1791288 ? .black : .white
    }
    static let holiday = SharedCalendarFill(0xF48FB1)
    static func status(_ value: String, dark: Bool) -> SharedCalendarFill {
        switch value {
        case "WORK": return SharedCalendarFill(0xC4B5FD)
        case "DAY": return SharedCalendarFill(0x23AD23)
        case "NIGHT": return SharedCalendarFill(0x3949AB)
        case "OFF":
            // Match the Compose calendar: orange at 48% over the theme background.
            let base = Double(dark ? 17 : 248) / 255
            return SharedCalendarFill(
                red: (245.0 / 255) * 0.48 + base * 0.52,
                green: (166.0 / 255) * 0.48 + base * 0.52,
                blue: (35.0 / 255) * 0.48 + base * 0.52
            )
        default: return SharedCalendarFill(dark ? 0x1B1B1B : 0xFFFFFF)
        }
    }
}

private struct SharedCalendarRegion {
    let rect: CGRect
    let fill: SharedCalendarFill
}

private struct SharedCalendarDayCell: View {
    let date: Date
    let status: String
    let holiday: Bool
    let compare: Bool
    let partnerStatus: String
    let partnerHoliday: Bool
    @Environment(\.colorScheme) private var scheme

    private var merged: Bool {
        compare && !status.isEmpty && status == partnerStatus && holiday == partnerHoliday
    }
    private var description: String {
        var result = RosterDates.iso(date)
        if compare {
            result += ", Me: " + (status.isEmpty ? "outside roster" : status)
            if holiday { result += ", public holiday for me" }
            result += ", Them: " + (partnerStatus.isEmpty ? "outside roster" : partnerStatus)
            if partnerHoliday { result += ", public holiday for them" }
        } else {
            result += ", " + (status.isEmpty ? "outside roster" : status)
            if holiday { result += ", public holiday" }
        }
        return result
    }

    private func label(_ value: String, y: CGFloat, fontSize: CGFloat, weight: Font.Weight,
                       size: CGSize, context: GraphicsContext, regions: [SharedCalendarRegion]) {
        guard !value.isEmpty else { return }
        let text = Text(value).font(.system(size: fontSize, weight: weight))
        let measured = context.resolve(text).measure(in: CGSize(width: CGFloat.greatestFiniteMagnitude,
                                                                height: CGFloat.greatestFiniteMagnitude))
        let scale = min(1, max(1, size.width - 2) / max(1, measured.width))
        // Full words span the band; their ink changes at each background boundary.
        for region in regions {
            var clipped = context
            clipped.clip(to: Path(region.rect))
            clipped.translateBy(x: size.width / 2, y: size.height * y)
            clipped.scaleBy(x: scale, y: scale)
            clipped.draw(text.foregroundColor(region.fill.ink), at: .zero)
        }
    }

    var body: some View {
        Canvas { context, size in
            let width = size.width
            let height = size.height
            let half = height / 2
            let dark = scheme == .dark
            var regions: [SharedCalendarRegion] = []
            func region(_ left: CGFloat, _ top: CGFloat, _ right: CGFloat, _ bottom: CGFloat,
                        _ fill: SharedCalendarFill) {
                regions.append(SharedCalendarRegion(
                    rect: CGRect(x: left, y: top, width: right - left, height: bottom - top),
                    fill: fill
                ))
            }
            func band(_ top: CGFloat, _ bottom: CGFloat, _ value: String, _ isHoliday: Bool) {
                let fill = SharedCalendarFill.status(value, dark: dark)
                if isHoliday {
                    region(0, top, width / 2, bottom, fill)
                    region(width / 2, top, width, bottom, .holiday)
                } else {
                    region(0, top, width, bottom, fill)
                }
            }
            if !compare || merged {
                let fill = SharedCalendarFill.status(status, dark: dark)
                region(0, 0, width, half, holiday ? .holiday : fill)
                region(0, half, width, height, fill)
            } else {
                band(0, half, status, holiday)
                band(half, height, partnerStatus, partnerHoliday)
            }
            for region in regions { context.fill(Path(region.rect), with: .color(region.fill.color)) }
            let number = String(RosterDates.components(date).day!)
            if merged {
                label(number, y: 0.25, fontSize: 14, weight: .bold, size: size, context: context, regions: regions)
                label("BOTH", y: 0.60, fontSize: 8, weight: .semibold, size: size, context: context, regions: regions)
                label(status, y: 0.83, fontSize: 12, weight: .semibold, size: size, context: context, regions: regions)
            } else if compare {
                label(number, y: 0.14, fontSize: 12, weight: .bold, size: size, context: context, regions: regions)
                label(status, y: 0.38, fontSize: 12, weight: .semibold, size: size, context: context, regions: regions)
                label(partnerStatus, y: 0.75, fontSize: 12, weight: .semibold, size: size, context: context, regions: regions)
            } else {
                label(number, y: 0.25, fontSize: 14, weight: .bold, size: size, context: context, regions: regions)
                label(status, y: 0.75, fontSize: 12, weight: .semibold, size: size, context: context, regions: regions)
            }
        }
        .frame(maxWidth: .infinity).aspectRatio(1, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 5))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }
}

private struct SharedCalendarLegend: View {
    let compare: Bool
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if compare {
                Text("Top = Me · Bottom = Them · BOTH = matching states").font(.caption2)
            }
            HStack(spacing: 6) {
                ForEach(["WORK", "DAY", "NIGHT", "OFF", "PH"], id: \.self) { label in
                    let fill = label == "PH" ? SharedCalendarFill.holiday :
                        SharedCalendarFill.status(label, dark: scheme == .dark)
                    Text(label).font(.caption2.bold()).foregroundColor(fill.ink)
                        .padding(.horizontal, 7).padding(.vertical, 4)
                        .background(fill.color).clipShape(RoundedRectangle(cornerRadius: 4))
                }
            }
            Text("PH = public holiday · Blank = outside roster").font(.caption2).foregroundStyle(.secondary)
        }
    }
}

private struct SharedMonthGrid: View {
    let month: Date
    let roster: IosRosterData
    let partner: IosRosterData?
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
                    SharedCalendarDayCell(
                        date: day,
                        status: roster.shift(iso: iso),
                        holiday: roster.holiday(iso: iso),
                        compare: partner != nil,
                        partnerStatus: partner?.shift(iso: iso) ?? "",
                        partnerHoliday: partner?.holiday(iso: iso) == true
                    )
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
                    SharedCalendarLegend(compare: !mineOnly)
                }.padding()
            } else { Text("Create your own roster to compare it with " + partner.name + ".").padding() }
        }.fifokitScreenTitle("Together")
    }
}
