import SwiftUI

// Nazra and Hifz on a wide iPad window: the Qur'an's words on a large page, and beside them a panel with what to
// practise, how, and the microphone. Narrow windows and iPhones keep one column with a bar at the bottom.

extension EnvironmentValues {
    /// The words have a page to themselves, so they are drawn larger.
    @Entry var practiceWide = false
}

struct PracticeSplit<Page: View, Panel: View, Controls: View>: View {
    @ViewBuilder var page: Page
    @ViewBuilder var panel: Panel
    @ViewBuilder var controls: Controls

    var body: some View {
        HStack(alignment: .top, spacing: 20) {
            page
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                .environment(\.practiceWide, true)
            VStack(spacing: 14) {
                ScrollView {
                    VStack(spacing: 14) { panel }
                }
                .scrollIndicators(.hidden)
                .scrollBounceBehavior(.basedOnSize)
                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                VStack(spacing: 10) { controls }
                    .frame(maxWidth: .infinity)
                    .card()
            }
            .frame(width: 360)
        }
        .padding(.horizontal, 20)
        .padding(.top, 8)
        .padding(.bottom, 16)
        .ignoresSafeArea(.keyboard) // typing happens in the sheets above
    }
}

extension View {
    /// Whether there is room for `PracticeSplit`.
    func practiceWidth(_ wide: Binding<Bool>) -> some View {
        onGeometryChange(for: Bool.self) {
            // The sidebar counts as a safe area even when the screen sits beside it (see ReadableWidth).
            $0.size.width - max(0, $0.safeAreaInsets.leading - $0.frame(in: .global).minX) - $0.safeAreaInsets.trailing >= 860
        } action: { wide.wrappedValue = $0 }
    }

    /// The controls of a practice as a bar at the bottom of a narrow screen.
    func practiceBar() -> some View {
        padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 8)
            .readableBar()
            .frame(maxWidth: .infinity)
            .background(alignment: .top) { Rectangle().fill(.bar).ignoresSafeArea() }
    }
}
