import CoreText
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
    /// A tajweed tip on a word that was right: brighter than the brown of a doubtful word.
    static let tip = adaptive(
        light: UIColor(red: 0.80, green: 0.53, blue: 0.0, alpha: 1),
        dark: UIColor(red: 1.0, green: 0.70, blue: 0.16, alpha: 1)
    )
    static let green = adaptive(
        light: UIColor(red: 0.122, green: 0.392, blue: 0.220, alpha: 1),
        dark: UIColor(red: 0.408, green: 0.741, blue: 0.518, alpha: 1)
    )
    /// Gold for text on the green card, which stays dark in light mode too.
    static let goldOnGreen = Color(red: 0.894, green: 0.749, blue: 0.443)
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
    /// Every second ayah in a long list, just apart from the canvas.
    static let stripe = adaptive(
        light: UIColor(red: 0.939, green: 0.927, blue: 0.897, alpha: 1),
        dark: UIColor(red: 0.075, green: 0.075, blue: 0.071, alpha: 1)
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
    var readable = true

    func body(content: Content) -> some View {
        content
            .scrollContentBackground(.hidden)
            .background(Palette.canvas.ignoresSafeArea())
            .modifier(ReadableWidth(enabled: readable))
    }
}

/// On a wide iPad window, keeps a screen's lists and text to a comfortable column in the middle by widening the
/// margins of its scroll views. On iPhone, and in narrow iPad windows, it leaves the margins as they were.
struct ReadableWidth: ViewModifier {
    var enabled = true
    var maxWidth: CGFloat = 760
    /// The margins to keep when the column is not narrowed; nil for the system's own.
    var fallback: CGFloat?
    @Environment(\.horizontalSizeClass) private var sizeClass
    /// The screen's width and the part of it under the sidebar or another bar.
    @State private var frame = Frame()

    private struct Frame: Equatable {
        var width: CGFloat = 0
        var leading: CGFloat = 0
        var trailing: CGFloat = 0
    }

    func body(content: Content) -> some View {
        content
            .contentMargins(.horizontal, narrowing == nil ? fallback : nil, for: .scrollContent)
            // Padding the safe area adds to it on both sides; a list's own leading margin gives way to the sidebar.
            .safeAreaPadding(.horizontal, narrowing ?? 0)
            .onGeometryChange(for: Frame.self) {
                // The sidebar's width is reported as a safe area even when the screen sits beside it rather than
                // under it, so only the part the screen actually reaches under counts.
                Frame(width: $0.size.width,
                      leading: max(0, $0.safeAreaInsets.leading - $0.frame(in: .global).minX),
                      trailing: $0.safeAreaInsets.trailing)
            } action: { frame = $0 }
    }

    /// How much to add on each side of the free width to keep the column to `maxWidth`, or nil to leave the margins.
    private var narrowing: CGFloat? {
        let free = frame.width - frame.leading - frame.trailing
        guard enabled, sizeClass == .regular, free > maxWidth + 48 else { return nil }
        return ((free - maxWidth) / 2).rounded()
    }
}

/// Keeps a bar along a screen's edge (players, controls) from stretching across a wide iPad window.
struct ReadableBar: ViewModifier {
    var maxWidth: CGFloat = 720
    @Environment(\.horizontalSizeClass) private var sizeClass

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: sizeClass == .regular ? maxWidth : nil)
            .frame(maxWidth: sizeClass == .regular ? .infinity : nil)
    }
}

/// What this device is called in the app's text, so an iPad isn't called an iPhone.
enum Device {
    static let isPad = UIDevice.current.userInterfaceIdiom == .pad
    static let name = isPad ? "iPad" : "iPhone"
}

extension View {
    /// Paper background behind a screen. Lists and forms drop their own grey so it shows through. On a wide iPad
    /// window the content keeps to a readable column unless `readable` is false.
    func dauraScreen(readable: Bool = true) -> some View { modifier(ScreenBackground(readable: readable)) }

    /// A readable column for one scroll view, with `fallback` margins where it is not narrowed.
    func readableWidth(_ maxWidth: CGFloat = 760, fallback: CGFloat? = nil) -> some View {
        modifier(ReadableWidth(maxWidth: maxWidth, fallback: fallback))
    }

    /// A bar that keeps to `maxWidth` on a wide iPad window.
    func readableBar(_ maxWidth: CGFloat = 720) -> some View { modifier(ReadableBar(maxWidth: maxWidth)) }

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
    var patternSize: CGFloat = 220
    var patternOffset = CGSize(width: 120, height: -40)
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
                    .frame(width: patternSize, height: patternSize)
                    .offset(patternOffset)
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
    /// Shows its name in the supporting language after the title.
    var section: LearnSection?
    var subtitle: String?
    var symbol: String
    var tint: Color

    var body: some View {
        HStack(spacing: 14) {
            IconTile(symbol: symbol, tint: tint, size: 34)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    Text(title).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    if let section { SupportTitle(section: section) }
                }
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

/// The typeface for all Arabic in the app, chosen in Settings or in Flowing Text. (The 15- and 16-line mushafs keep
/// their own, as their pages are laid out for it.) Without one, iOS falls back to whichever Arabic font it
/// likes, which differs between iPhones, so the reader always names one. Only fonts that load are offered.
enum ArabicFont: String, CaseIterable, Identifiable {
    case indopak, madinah, mishafi, geeza, nile, damascus, system

    static let storageKey = "arabic.font"
    static let standard = ArabicFont.indopak

    /// The two Qur'an fonts come with the app.
    private static let registered: Void = {
        MushafFont.register()
        if let url = Bundle.main.url(forResource: "UthmanicHafs", withExtension: "ttf") {
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }()

    var id: String { rawValue }

    var title: String {
        switch self {
        case .indopak: "Indo-Pak"
        case .madinah: "Madinah Mushaf"
        case .mishafi: "Mishafi"
        case .geeza: "Geeza Pro"
        case .nile: "Al Nile"
        case .damascus: "Damascus"
        case .system: "System"
        }
    }

    var detail: String {
        switch self {
        case .indopak: "As in mushafs from Pakistan and India"
        case .madinah: "As in the Madinah Mushaf and Quran.com"
        case .mishafi: "Calligraphic, like a printed mushaf"
        case .geeza: "Clear and traditional"
        case .nile: "Rounded and open"
        case .damascus: "Modern and light"
        case .system: "\(Device.name)'s own Arabic font"
        }
    }

    private var fontName: String? {
        switch self {
        case .indopak: MushafFont.name
        case .madinah: "KFGQPCHAFSUthmanicScript-Regula"
        case .mishafi: "DiwanMishafi"
        case .geeza: "GeezaPro"
        case .nile: "AlNile"
        case .damascus: "Damascus"
        case .system: nil
        }
    }

    var isAvailable: Bool {
        Self.available.contains(self)
    }

    /// Looked up once: long surahs ask for every word.
    static let available: [ArabicFont] = {
        _ = registered
        return allCases.filter { face in face.fontName.map { UIFont(name: $0, size: 20) != nil } ?? true }
    }()

    /// What a stored choice resolves to on this iPhone.
    static func resolve(_ raw: String) -> ArabicFont {
        let chosen = ArabicFont(rawValue: raw) ?? standard
        return chosen.isAvailable ? chosen : .geeza
    }

    func font(size: CGFloat) -> Font {
        guard let fontName, isAvailable else { return .system(size: size) }
        return .custom(fontName, fixedSize: size)
    }

    /// The same, for measuring.
    func uiFont(size: CGFloat) -> UIFont {
        _ = Self.available
        return fontName.flatMap { UIFont(name: $0, size: size) } ?? .systemFont(ofSize: size)
    }

    /// The same without the font's joined pairs, such as فی, each of which is one shape and could only have one colour.
    func apart(size: CGFloat) -> Font { Font(uiFontApart(size: size)) }

    func uiFontApart(size: CGFloat) -> UIFont {
        let face = uiFont(size: size)
        let feature: [UIFontDescriptor.FeatureKey: Any] = [.init(rawValue: kCTFontOpenTypeFeatureTag as String): "liga", .init(rawValue: kCTFontOpenTypeFeatureValue as String): 0]
        return UIFont(descriptor: face.fontDescriptor.addingAttributes([.featureSettings: [feature]]), size: size)
    }

    /// `text` in this face. The two Qur'an fonts hold little beyond the Qur'an's own letters: for the rest they have blank
    /// glyphs (Indo-Pak) or black dots (Madinah), which iOS shows instead of falling back. So digits and punctuation, and
    /// any word with a letter they lack, are set in a plain Arabic font.
    func styled(_ text: String, size: CGFloat) -> AttributedString {
        guard self == .indopak || self == .madinah else {
            var whole = AttributedString(text)
            whole.font = font(size: size)
            return whole
        }
        var result = AttributedString()
        var run = String.UnicodeScalarView()
        func flush() {
            guard !run.isEmpty else { return }
            let lacking = run.contains { self == .indopak ? Self.blankInIndoPak.contains($0.value) : Self.dotInMadinah.contains($0.value) }
            var piece = AttributedString(String(run))
            piece.font = lacking ? ArabicFont.geeza.font(size: size * 0.9) : font(size: size)
            result += piece
            run = .init()
        }
        for scalar in text.unicodeScalars {
            if scalar.properties.isWhitespace || Self.isPlain(scalar) {
                flush()
                var piece = AttributedString(String(scalar))
                piece.font = Self.isPlain(scalar) ? ArabicFont.geeza.font(size: size * 0.8) : font(size: size)
                result += piece
            } else if self == .madinah, scalar.value == 0x652 {
                run.append("\u{06E1}") // this font's sukoon
            } else if self == .madinah, scalar.value == 0x6DF {
                run.append("\u{0652}") // this font's mark for a silent letter
            } else {
                run.append(scalar)
            }
        }
        flush()
        return result
    }

    /// Digits and everyday punctuation.
    private static func isPlain(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.value {
        case 0x21...0x7E, 0xAB, 0xBB, 0x60C, 0x61B, 0x61F, 0x660...0x66D, 0x6D4, 0x6F0...0x6F9, 0x2010...0x2026, 0xFD3E, 0xFD3F, 0xFDFA: true
        default: false
        }
    }

    private static let blankInIndoPak: Set<UInt32> = [
        0x679, 0x67C, 0x67E, 0x685, 0x686, 0x688, 0x689, 0x691, 0x693, 0x696, 0x698, 0x69A, 0x6A4, 0x6AB, 0x6BC, 0x6CD, 0x6D0,
    ]
    private static let dotInMadinah = Set<UInt32>([
        Array(0x600...0x60B), Array(0x60D...0x61A), [0x620], Array(0x63B...0x63F), Array(0x658...0x65D), [0x65F, 0x66F],
        Array(0x672...0x6D5), [0x6E3, 0x6EB, 0x6EE, 0x6EF], Array(0x6FA...0x6FF),
    ].joined())

    /// Calligraphic faces stack their marks higher, so they need more room between lines.
    var lineSpacing: CGFloat {
        switch self {
        case .mishafi: 0.55
        case .indopak: 0.25 // already tall
        default: 0.35
        }
    }

    /// The Bismillah in the spelling each font is made for.
    var bismillah: String {
        self == .indopak ? "بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِیْمِ" : "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"
    }
}

/// The chosen Arabic font, growing with Dynamic Type.
private struct ArabicFontModifier: ViewModifier {
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(size: CGFloat, relativeTo style: Font.TextStyle) {
        _size = ScaledMetric(wrappedValue: size, relativeTo: style)
    }

    func body(content: Content) -> some View {
        content.font(ArabicFont.resolve(choice).font(size: size))
    }
}

extension View {
    /// Urdu in Nastaliq. Without this, iOS does so only if Urdu is among the iPhone's languages, and otherwise uses
    /// its plain Arabic font.
    func urdu(_ isUrdu: Bool = true) -> some View {
        typesettingLanguage(.init(languageCode: .urdu), isEnabled: isUrdu)
    }

    /// For short Arabic labels: names, titles, single words.
    func arabicFont(size: CGFloat, relativeTo style: Font.TextStyle = .body) -> some View {
        modifier(ArabicFontModifier(size: size, relativeTo: style))
    }
}

/// A short piece of Arabic that comes from data, so may hold digits or letters the chosen font cannot show.
struct ArabicLabel: View {
    var text: String
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(_ text: String, size: CGFloat, relativeTo style: Font.TextStyle = .body) {
        self.text = text
        _size = ScaledMetric(wrappedValue: size, relativeTo: style)
    }

    var body: some View {
        Text(ArabicFont.resolve(choice).styled(text, size: size))
    }
}

/// Arabic text that grows with Dynamic Type and reads right to left.
struct ArabicVerseText: View {
    var text: String
    @ScaledMetric private var size: CGFloat
    @AppStorage(ArabicFont.storageKey) private var fontChoice = ArabicFont.standard.rawValue
    var alignment: TextAlignment

    init(_ text: String, size: CGFloat = 26, relativeTo style: Font.TextStyle = .title, alignment: TextAlignment = .trailing) {
        self.text = text
        self.alignment = alignment
        _size = ScaledMetric(wrappedValue: size, relativeTo: style)
    }

    var body: some View {
        let face = ArabicFont.resolve(fontChoice)
        Text(face.styled(text, size: size))
            .lineSpacing(size * face.lineSpacing)
            // Inside a right-to-left layout, leading is the right-hand edge.
            .multilineTextAlignment(alignment == .center ? .center : .leading)
            .fixedSize(horizontal: false, vertical: true) // tall fonts were cut to fewer lines in lists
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

/// Opens Daura's page in the Settings app, where a permission that was turned off can be turned on again.
struct OpenSettingsButton: View {
    var body: some View {
        Button("Open Settings") {
            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
        }
    }
}

/// Finds the phone's location again for prayer times and the Qibla, and says how it went.
struct UpdateLocationButton: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button { model.locate(asked: true) } label: {
                HStack(spacing: 10) {
                    if model.isLocating {
                        ProgressView()
                        Text("Finding your location…")
                    } else {
                        Image(systemName: "location")
                        Text("Update Location")
                    }
                }
            }
            .disabled(model.isLocating)
            if let news = model.locationNews {
                // Not a Label: a list spreads its icon and text apart.
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Image(systemName: "checkmark.circle.fill").accessibilityHidden(true)
                    Text(news).fixedSize(horizontal: false, vertical: true)
                }
                .font(.footnote)
                .foregroundStyle(Palette.green)
            }
        }
        .animation(.default, value: model.isLocating)
        .animation(.default, value: model.locationNews)
        .sensoryFeedback(.success, trigger: model.locationNews) { _, news in news != nil }
    }
}

/// Tells the user why the location they asked for could not be found, and how to turn it on if it is off.
private struct LocationFailedAlert: ViewModifier {
    @Environment(AppModel.self) private var model

    func body(content: Content) -> some View {
        content.alert(model.locationDenied ? "Location is off" : "Location not found",
                      isPresented: Binding(get: { model.locationFailed }, set: { model.locationFailed = $0 })) {
            if model.locationDenied {
                Button("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
                Button("Not Now", role: .cancel) {}
            } else {
                Button("Try Again") { model.locate(asked: true) }
                Button("Cancel", role: .cancel) {}
            }
        } message: {
            let kept = model.location == nil || model.placeName == AppModel.unnamedPlace ? ""
                : "\n\nPrayer times are still for \(model.placeName)."
            Text((model.locationError ?? "") + kept)
        }
    }
}

extension View {
    func locationFailedAlert() -> some View { modifier(LocationFailedAlert()) }
}

/// Tells the user why the Prayer Reminders switch went back off: notifications are not allowed for Daura.
private struct RemindersBlockedAlert: ViewModifier {
    @Environment(AppModel.self) private var model

    func body(content: Content) -> some View {
        content.alert("Notifications are off", isPresented: Binding(get: { model.remindersBlocked }, set: { model.remindersBlocked = $0 })) {
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            Button("Not Now", role: .cancel) {}
        } message: {
            Text("Prayer reminders need notifications. Allow notifications for Daura in Settings, then turn reminders on.")
        }
    }
}

extension View {
    func remindersBlockedAlert() -> some View { modifier(RemindersBlockedAlert()) }
}
