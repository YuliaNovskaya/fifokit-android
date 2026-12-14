import SwiftUI

// Matches Edit roster: the system font, 22 points, semibold.
private struct FifokitScreenTitle: ViewModifier {
    let title: String
    let onBack: (() -> Void)?
    let backDisabled: Bool
    let backLabel: String
    @Environment(\.dismiss) private var dismiss
    @ScaledMetric(relativeTo: .title2) private var size: CGFloat = 22

    private func goBack() {
        if let onBack { onBack() } else { dismiss() }
    }

    private var backItem: some ToolbarContent {
        ToolbarItem(placement: .topBarTrailing) {
            FifokitBackButton(label: backLabel, action: goBack)
                .disabled(backDisabled)
        }
    }

    func body(content: Content) -> some View {
        content
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .navigationBarBackButtonHidden(true)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text(title)
                        .font(.system(size: size, weight: .semibold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .accessibilityAddTraits(.isHeader)
                }
                if #available(iOS 26.0, *) {
                    backItem.sharedBackgroundVisibility(.hidden)
                } else {
                    backItem
                }
            }
    }
}

extension View {
    func fifokitScreenTitle(
        _ title: String,
        onBack: (() -> Void)? = nil,
        backDisabled: Bool = false,
        backLabel: String = "Back"
    ) -> some View {
        modifier(FifokitScreenTitle(title: title, onBack: onBack,
                                    backDisabled: backDisabled, backLabel: backLabel))
    }
}
