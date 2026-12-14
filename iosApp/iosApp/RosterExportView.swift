import SwiftUI
import UIKit
import UniformTypeIdentifiers
import sharedKit

enum RosterDates {
    static let calendar: Calendar = {
        var result = Calendar(identifier: .gregorian)
        result.timeZone = TimeZone(secondsFromGMT: 0)!
        return result
    }()
    static var today: Date {
        var local = Calendar(identifier: .gregorian)
        local.timeZone = .current
        return calendar.date(from: local.dateComponents([.year, .month, .day], from: Date()))!
    }
    static func components(_ date: Date) -> DateComponents { calendar.dateComponents([.year, .month, .day], from: date) }
    static func iso(_ date: Date) -> String {
        let d = components(date)
        return String(format: "%04d-%02d-%02d", d.year!, d.month!, d.day!)
    }
    static func date(_ iso: String) -> Date? {
        let v = iso.split(separator: "-").compactMap { Int($0) }
        guard v.count == 3, (1...9999).contains(v[0]), (1...12).contains(v[1]), (1...31).contains(v[2]),
            let result = calendar.date(from: DateComponents(year: v[0], month: v[1], day: v[2])),
            Self.iso(result) == iso else { return nil }
        return result
    }
    static func start(_ date: Date) -> Date { calendar.date(from: calendar.dateComponents([.year, .month], from: date))! }
    static func addDays(_ count: Int, to date: Date) -> Date { calendar.date(byAdding: .day, value: count, to: date)! }
    static func addMonths(_ count: Int, to date: Date) -> Date { calendar.date(byAdding: .month, value: count, to: date)! }
    static func title(_ date: Date) -> String {
        let d = components(date)
        return calendar.monthSymbols[d.month! - 1] + " " + String(d.year!)
    }
    static func days(_ month: Date) -> [Date] {
        (calendar.range(of: .day, in: .month, for: month) ?? 1..<1).map { addDays($0 - 1, to: start(month)) }
    }
    static func leading(_ month: Date) -> Int { (calendar.component(.weekday, from: start(month)) + 5) % 7 }
}

struct RosterMonthControls: View {
    @Binding var month: Date
    var body: some View {
        HStack {
            Button { month = RosterDates.addMonths(-1, to: month) } label: { Image(systemName: "chevron.left") }
                .accessibilityLabel("Previous month")
            Spacer()
            Text(RosterDates.title(month)).font(.headline)
            Spacer()
            Button { month = RosterDates.addMonths(1, to: month) } label: { Image(systemName: "chevron.right") }
                .accessibilityLabel("Next month")
        }
    }
}

enum RosterExportFormat: String, CaseIterable, Identifiable {
    case image = "Selected month image"
    case three = "3-month PDF"
    case six = "6-month PDF"
    case annual = "Annual PDF"
    var id: Self { self }
    var type: UTType { self == .image ? .png : .pdf }
    func months(from selected: Date) -> [Date] {
        if self == .annual {
            let january = RosterDates.calendar.date(from: DateComponents(year: RosterDates.components(selected).year, month: 1, day: 1))!
            return (0..<12).map { RosterDates.addMonths($0, to: january) }
        }
        let count = self == .six ? 6 : self == .three ? 3 : 1
        return (0..<count).map { RosterDates.addMonths($0, to: selected) }
    }
}

enum RosterCalendarFile {
    static let size = CGSize(width: 620, height: 877)
    static func draw(_ roster: IosRosterData, month: Date, context: CGContext) {
        let bounds = CGRect(origin: .zero, size: size)
        context.setFillColor(UIColor.white.cgColor); context.fill(bounds)
        func label(_ text: String, _ rect: CGRect, _ font: UIFont, center: Bool = false) {
            let paragraph = NSMutableParagraphStyle()
            paragraph.alignment = center ? .center : .left
            paragraph.lineBreakMode = .byTruncatingTail
            (text as NSString).draw(in: rect, withAttributes: [.font: font, .foregroundColor: UIColor.black, .paragraphStyle: paragraph])
        }
        label(roster.name, CGRect(x: 30, y: 42, width: 560, height: 40), .boldSystemFont(ofSize: 30))
        label(RosterDates.title(month), CGRect(x: 30, y: 92, width: 560, height: 36), .systemFont(ofSize: 25))
        let names = ["M","T","W","T","F","S","S"]
        for i in 0..<7 {
            label(names[i], CGRect(x: 30 + i * 80, y: 162, width: 78, height: 25), .boldSystemFont(ofSize: 17), center: true)
        }
        let leading = RosterDates.leading(month)
        for (i, date) in RosterDates.days(month).enumerated() {
            let pos = i + leading
            let box = CGRect(x: 30 + (pos % 7) * 80, y: 198 + (pos / 7) * 88, width: 77, height: 85)
            let iso = RosterDates.iso(date)
            let shift = roster.exportShift(iso: iso)
            let working = !shift.isEmpty && shift != "OFF"
            context.setFillColor((working ? UIColor(red: 1, green: 0.81, blue: 0.50, alpha: 1) : UIColor(white: 0.93, alpha: 1)).cgColor)
            context.fill(box)
            label(String(i + 1), box.insetBy(dx: 4, dy: 10), .boldSystemFont(ofSize: 19), center: true)
            label(roster.holiday(iso: iso) ? "PH" : working ? "W" : "O", box.insetBy(dx: 2, dy: 0).offsetBy(dx: 0, dy: 41),
                  .systemFont(ofSize: 15), center: true)
        }
        label("W = WORK    O = OFF    PH = Public holiday", CGRect(x: 30, y: 750, width: 560, height: 35), .systemFont(ofSize: 15))
        label("FIFOKIT", CGRect(x: 30, y: 816, width: 560, height: 35), .boldSystemFont(ofSize: 18))
    }
    static func image(_ roster: IosRosterData, month: Date) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2; format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format).image { draw(roster, month: month, context: $0.cgContext) }
    }
    static func render(_ roster: IosRosterData, month: Date, format: RosterExportFormat) throws -> Data {
        if format == .image {
            guard let data = image(roster, month: month).pngData() else { throw SharingError("Could not create the PNG.") }
            return data
        }
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size))
        return renderer.pdfData { pdf in
            for page in format.months(from: month) {
                pdf.beginPage()
                draw(roster, month: page, context: pdf.cgContext)
            }
        }
    }
}

struct RosterFileDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.png, .pdf] }
    let data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        guard let content = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        data = content
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}

private struct ShareFile: Identifiable { let id: URL }
struct ShareActivity: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

struct RosterExportView: View {
    let roster: IosRosterData
    @ObservedObject var services: RosterServices
    @State private var month: Date
    @State private var choice: RosterExportFormat = .image
    @State private var showingActions = false
    @State private var paywall = false
    @State private var file: RosterFileDocument?
    @State private var exporting = false
    @State private var shared: ShareFile?
    @State private var temporaryFolder: URL?
    @State private var error: String?
    init(roster: IosRosterData, month: String, services: RosterServices) {
        self.roster = roster; self.services = services
        _month = State(initialValue: RosterDates.start(RosterDates.date(month) ?? RosterDates.today))
    }
    var filename: String {
        let safe = roster.name.components(separatedBy: CharacterSet.alphanumerics.inverted).filter { !$0.isEmpty }.joined(separator: "-")
        return String(safe.prefix(60)) + "-" + String(RosterDates.iso(choice.months(from: month)[0]).prefix(7)) + "-" + choice.rawValue
    }
    func output(share: Bool) {
        do {
            let data = try RosterCalendarFile.render(roster, month: month, format: choice)
            if share {
                let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
                try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
                temporaryFolder = dir
                let url = dir.appendingPathComponent(filename).appendingPathExtension(choice == .image ? "png" : "pdf")
                try data.write(to: url, options: .atomic)
                shared = ShareFile(id: url)
            } else { file = RosterFileDocument(data: data); exporting = true }
        } catch { self.error = error.localizedDescription }
    }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Roster: " + roster.name)
                Text("Choose month").font(.headline)
                RosterMonthControls(month: $month)
                Image(uiImage: RosterCalendarFile.image(roster, month: month)).resizable().scaledToFit()
                    .frame(maxHeight: 300).accessibilityLabel("Preview for " + RosterDates.title(month))
                    .gesture(DragGesture(minimumDistance: 35).onEnded { gesture in
                        if abs(gesture.translation.width) > abs(gesture.translation.height) {
                            month = RosterDates.addMonths(gesture.translation.width < 0 ? 1 : -1, to: month)
                        }
                    })
                ForEach(RosterExportFormat.allCases) { format in
                    if format == .three { Text("FIFOKIT Pro").font(.headline) }
                    Button(format.rawValue + (format == .image ? "" : " · PRO")) {
                        choice = format
                        if format == .image || services.isPro { showingActions = true } else { paywall = true }
                    }.buttonStyle(.bordered)
                }
                if let error { Text(error).foregroundStyle(.red) }
            }.padding()
        }
        .fifokitScreenTitle("Export roster", onBack: { services.navigation.closePage() },
                            backDisabled: services.accountOperation != nil)
        .confirmationDialog(choice.rawValue, isPresented: $showingActions, titleVisibility: .visible) {
            Button("Save") { output(share: false) }
            Button("Share") { output(share: true) }
            Button("Cancel", role: .cancel) {}
        } message: {
            let pages = choice.months(from: month)
            Text(pages.count == 1 ? RosterDates.title(month) : RosterDates.title(pages.first!) + " – " + RosterDates.title(pages.last!))
        }
        .fileExporter(isPresented: $exporting, document: file, contentType: choice.type, defaultFilename: filename) { result in
            if case .failure(let problem) = result { error = problem.localizedDescription }
            file = nil
        }
        .sheet(item: $shared, onDismiss: {
            if let temporaryFolder { try? FileManager.default.removeItem(at: temporaryFolder) }
            temporaryFolder = nil
        }) { ShareActivity(items: [$0.id]) }
        .sheet(isPresented: $paywall) { RosterProView(services: services) }
    }
}
