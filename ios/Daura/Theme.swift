import SwiftUI
import UIKit

// MARK: - Colours

/// Daura's brand colours: a deep green and a warm gold on soft paper. Every colour adapts to dark mode.
enum Palette {
    static let gold = adaptive(
        light: UIColor(red: 0.635, green: 0.463, blue: 0.110, alpha: 1),
        dark: UIColor(red: 0.851, green: 0.682, blue: 0.333, alpha: 1)
    )
    static let goldDeep = adaptive(
        light: UIColor(red: 0.514, green: 0.365, blue: 0.094, alpha: 1),
        dark: UIColor(red: 0.894, green: 0.749, blue: 0.443, alpha: 1)
    )
    static let green = adaptive(
        light: UIColor(red: 0.122, green: 0.392, blue: 0.220, alpha: 1),
        dark: UIColor(red: 0.408, green: 0.741, blue: 0.518, alpha: 1)
    )
    static let greenDeep = Color(red: 0.075, green: 0.235, blue: 0.161)
    static let ink = adaptive(
        light: UIColor(red: 0.137, green: 0.161, blue: 0.188, alpha: 1),
        dark: UIColor(red: 0.95, green: 0.93, blue: 0.89, alpha: 1)
    )
    /// The screen behind grouped content.
    static let canvas = adaptive(
        light: UIColor(red: 0.965, green: 0.957, blue: 0.937, alpha: 1),
        dark: .black
    )
    /// Cards and list rows on the canvas.
    static let card = adaptive(
        light: .white,
        dark: UIColor(red: 0.110, green: 0.110, blue: 0.106, alpha: 1)
    )
    static let line = adaptive(
        light: UIColor(red: 0.886, green: 0.863, blue: 0.812, alpha: 1),
        dark: UIColor(red: 0.235, green: 0.231, blue: 0.216, alpha: 1)
    )
    static let muted = Color(uiColor: .secondaryLabel)

    static func adaptive(light: UIColor, dark: UIColor) -> Color {
        Color(uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark ? dark : light
        })
    }
}

// MARK: - Screen and list backgrounds

struct ScreenBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .scrollContentBackground(.hidden)
            .background(Palette.canvas.ignoresSafeArea())
    }
}

extension View {
    /// Paper background behind a screen. Lists and forms drop their own grey so it shows through.
    func dauraScreen() -> some View { modifier(ScreenBackground()) }

    /// A rounded card on the canvas.
    func card(padding: CGFloat = 16, radius: CGFloat = 22) -> some View {
        self
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
    }

    /// Liquid Glass where the system has it, otherwise a material.
    @ViewBuilder
    func glassBackground(in shape: some Shape = Capsule(), interactive: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(interactive ? .regular.interactive() : .regular, in: shape)
        } else {
            self.background(.regularMaterial, in: shape)
        }
    }

    /// The large, filled button style used for a screen's main action.
    @ViewBuilder
    func primaryActionStyle() -> some View {
        if #available(iOS 26.0, *) {
            self.buttonStyle(.glassProminent).controlSize(.large)
        } else {
            self.buttonStyle(.borderedProminent).controlSize(.large)
        }
    }

    @ViewBuilder
    func secondaryActionStyle() -> some View {
        if #available(iOS 26.0, *) {
            self.buttonStyle(.glass)
        } else {
            self.buttonStyle(.bordered)
        }
    }
}

// MARK: - Building blocks

/// The green gradient card used for the most important thing on a screen.
struct HeroCard<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            content
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            ZStack {
                LinearGradient(
                    colors: [Color(red: 0.137, green: 0.353, blue: 0.247), Palette.greenDeep],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                GeometricPattern()
                    .stroke(.white.opacity(0.07), lineWidth: 1)
                    .frame(width: 220, height: 220)
                    .offset(x: 120, y: -40)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        .foregroundStyle(.white)
    }
}

/// An eight-pointed star, the khatam, drawn as overlapping squares.
struct GeometricPattern: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let center = CGPoint(x: rect.midX, y: rect.midY)
        for ring in stride(from: 0.35, through: 1.0, by: 0.22) {
            let side = min(rect.width, rect.height) * ring / sqrt(2)
            for angle in [0.0, .pi / 4] {
                var square = Path(CGRect(x: -side / 2, y: -side / 2, width: side, height: side))
                square = square.applying(CGAffineTransform(rotationAngle: angle))
                square = square.applying(CGAffineTransform(translationX: center.x, y: center.y))
                path.addPath(square)
            }
        }
        return path
    }
}

/// A Settings-style coloured square with a white symbol.
struct IconTile: View {
    var symbol: String
    var tint: Color
    var size: CGFloat = 30

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: size * 0.5, weight: .semibold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(tint.gradient, in: RoundedRectangle(cornerRadius: size * 0.27, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// A list row with an icon tile, a title and an optional subtitle.
struct FeatureRow: View {
    var title: String
    var subtitle: String?
    var symbol: String
    var tint: Color

    var body: some View {
        HStack(spacing: 14) {
            IconTile(symbol: symbol, tint: tint, size: 34)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                if let subtitle {
                    Text(subtitle).font(.footnote).foregroundStyle(Palette.muted)
                }
            }
        }
        .padding(.vertical, 2)
    }
}

/// A section title above cards on a scrolling screen.
struct SectionTitle: View {
    var title: String
    var body: some View {
        Text(title)
            .font(.title3.weight(.bold))
            .foregroundStyle(Palette.ink)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 8)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Arabic text that grows with Dynamic Type and reads right to left.
/// The typeface for Qur'an and other Arabic text. Without one, iOS falls back to whichever Arabic font it
/// likes, which differs between iPhones, so the reader always names one. Only fonts that load are offered.
enum ArabicFont: String, CaseIterable, Identifiable {
    case mishafi, geeza, nile, damascus, system

    static let storageKey = "quran.font"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .mishafi: "Mishafi"
        case .geeza: "Geeza Pro"
        case .nile: "Al Nile"
        case .damascus: "Damascus"
        case .system: "System"
        }
    }

    var detail: String {
        switch self {
        case .mishafi: "Calligraphic, like a printed mushaf"
        case .geeza: "Clear and traditional"
        case .nile: "Rounded and open"
        case .damascus: "Modern and light"
        case .system: "iPhone's own Arabic font"
        }
    }

    private var fontName: String? {
        switch self {
        case .mishafi: "DiwanMishafi"
        case .geeza: "GeezaPro"
        case .nile: "AlNile"
        case .damascus: "Damascus"
        case .system: nil
        }
    }

    var isAvailable: Bool {
        guard let fontName else { return true }
        return UIFont(name: fontName, size: 20) != nil
    }

    static var available: [ArabicFont] { allCases.filter(\.isAvailable) }

    /// What a stored choice resolves to on this iPhone.
    static func resolve(_ raw: String) -> ArabicFont {
        let chosen = ArabicFont(rawValue: raw) ?? .mishafi
        return chosen.isAvailable ? chosen : (ArabicFont.mishafi.isAvailable ? .mishafi : .geeza)
    }

    func font(size: CGFloat) -> Font {
        guard let fontName, isAvailable else { return .system(size: size) }
        return .custom(fontName, fixedSize: size)
    }

    /// Calligraphic faces stack their marks higher, so they need more room between lines.
    var lineSpacing: CGFloat { self == .mishafi ? 0.55 : 0.35 }
}

struct ArabicVerseText: View {
    var text: String
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var fontChoice = ArabicFont.mishafi.rawValue
    var alignment: TextAlignment

    init(_ text: String, size: CGFloat = 26, relativeTo style: Font.TextStyle = .title, alignment: TextAlignment = .trailing) {
        self.text = text
        self.alignment = alignment
        _size = ScaledMetric(wrappedValue: size, relativeTo: style)
    }

    var body: some View {
        let face = ArabicFont.resolve(fontChoice)
        Text(text)
            .font(face.font(size: size))
            .lineSpacing(size * face.lineSpacing)
            // Inside a right-to-left layout, leading is the right-hand edge.
            .multilineTextAlignment(alignment == .center ? .center : .leading)
            .frame(maxWidth: .infinity, alignment: alignment == .center ? .center : .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }
}

/// A small rounded label, for grades, counts and places.
struct Badge: View {
    var text: String
    var tint: Color = Palette.green

    var body: some View {
        Text(text)
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .foregroundStyle(tint)
            .background(tint.opacity(0.14), in: Capsule())
    }
}

/// The ayah number in a ring.
struct AyahNumber: View {
    var number: Int
    @ScaledMetric private var size: CGFloat = 30

    var body: some View {
        Text("\(number)")
            .font(.caption.weight(.bold).monospacedDigit())
            .foregroundStyle(Palette.goldDeep)
            .frame(width: size, height: size)
            .background(Circle().strokeBorder(Palette.gold.opacity(0.6), lineWidth: 1.5))
            .accessibilityLabel("Ayah \(number)")
    }
}

/// A loading, error or empty state that fills the screen.
struct LoadingState: View {
    var text: String
    var body: some View {
        VStack(spacing: 12) {
            ProgressView().controlSize(.large)
            Text(text).font(.subheadline).foregroundStyle(Palette.muted)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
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
