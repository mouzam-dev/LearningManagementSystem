import SwiftUI

enum Palette {
    static let gold = Color(red: 0.635, green: 0.463, blue: 0.110)
    static let goldDeep = Color(red: 0.514, green: 0.365, blue: 0.094)
    static let green = Color(red: 0.122, green: 0.392, blue: 0.220)
    static let ink = Color(red: 0.173, green: 0.208, blue: 0.251)
    static let canvas = Color(red: 0.976, green: 0.969, blue: 0.949)
    static let card = Color.white
    static let line = Color(red: 0.90, green: 0.87, blue: 0.80)
    static let muted = Color(red: 0.42, green: 0.40, blue: 0.36)
}

struct HeroCard<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            content
        }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                LinearGradient(
                    colors: [Color(red: 0.16, green: 0.32, blue: 0.24), Color(red: 0.10, green: 0.22, blue: 0.18)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            )
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .foregroundStyle(.white)
    }
}

struct ScreenBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .background(Palette.canvas.ignoresSafeArea())
    }
}

extension View {
    func dauraScreen() -> some View { modifier(ScreenBackground()) }
}

func stripHTML(_ html: String) -> String {
    html
        .replacingOccurrences(of: "<sup[^>]*>.*?</sup>", with: "", options: .regularExpression)
        .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        .replacingOccurrences(of: "&nbsp;", with: " ")
        .replacingOccurrences(of: "&amp;", with: "&")
        .replacingOccurrences(of: "&quot;", with: "\"")
        .replacingOccurrences(of: "&#39;", with: "'")
        .replacingOccurrences(of: "\n", with: " ")
        .replacingOccurrences(of: "  +", with: " ", options: .regularExpression)
        .trimmingCharacters(in: .whitespacesAndNewlines)
}
