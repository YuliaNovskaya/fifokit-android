import SwiftUI

struct FifokitBackButton: View {
    var label = "Back"
    let action: () -> Void

    var body: some View {
        Button(action: action) { Text(label) }
            .buttonStyle(FifokitBackButtonStyle())
    }
}

// Matches Edit roster's Material OutlinedButton in both themes.
private struct FifokitBackButtonStyle: ButtonStyle {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.isEnabled) private var enabled
    @ScaledMetric(relativeTo: .callout) private var textSize: CGFloat = 14

    func makeBody(configuration: Configuration) -> some View {
        let accent = FifokitPalette.accent(for: scheme)
        let onSurface: Color = scheme == .dark ? .white : FifokitPalette.ink
        let outline = enabled ? Color(white: scheme == .dark ? 133/255 : 112/255) : onSurface.opacity(0.12)
        return configuration.label
            .font(.system(size: textSize, weight: .medium))
            .foregroundStyle(enabled ? accent : onSurface.opacity(0.38))
            .lineLimit(1)
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            .frame(minWidth: 58, minHeight: 40)
            .background(enabled && configuration.isPressed ? accent.opacity(0.12) : Color.clear, in: Capsule())
            .overlay { Capsule().strokeBorder(outline, lineWidth: 1) }
            .frame(minHeight: 48)
            .contentShape(Rectangle())
    }
}
