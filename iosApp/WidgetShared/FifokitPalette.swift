import SwiftUI

// Keep calendar meanings identical in the app and every widget size.
enum FifokitPalette {
    static let lightAccent = Color(red: 102/255, green: 80/255, blue: 164/255)
    static let work = Color(red: 245/255, green: 166/255, blue: 35/255)
    static let day = Color(red: 35/255, green: 173/255, blue: 35/255)
    static let night = Color(red: 57/255, green: 73/255, blue: 171/255)
    static let off = Color(red: 196/255, green: 181/255, blue: 253/255)
    static let holiday = Color(red: 244/255, green: 143/255, blue: 177/255)
    static let ink = Color(white: 17/255)

    static func accent(for scheme: ColorScheme) -> Color {
        scheme == .dark ? work : lightAccent
    }
}
