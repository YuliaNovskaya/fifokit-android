import SwiftUI

// Matches Edit roster: the system font, 22 points, semibold.
private struct FifokitScreenTitle: ViewModifier {
    let title: String
    @ScaledMetric(relativeTo: .title2) private var size: CGFloat = 22

    func body(content: Content) -> some View {
        content
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text(title)
                        .font(.system(size: size, weight: .semibold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .accessibilityAddTraits(.isHeader)
                }
            }
    }
}

extension View {
    func fifokitScreenTitle(_ title: String) -> some View {
        modifier(FifokitScreenTitle(title: title))
    }
}
