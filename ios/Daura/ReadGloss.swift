import SwiftUI

/// The word being read in Reading Mode, behind its letters: a piece of clear glass with a bright rim, which glides whole from
/// word to word. On a new line it comes up at the first word.
struct ReadGloss: View, Animatable {
    var box: CGRect
    /// Half a blink, in seconds.
    static let blink = 0.24
    @Environment(\.colorScheme) private var scheme

    /// The room round the text that the box and its shadow may reach.
    static let margin: CGFloat = 24
    private static let deep = Color(red: 0.05, green: 0.27, blue: 0.16)
    private static let water = Color(red: 0.28, green: 0.69, blue: 0.53)

    var animatableData: AnimatablePair<AnimatablePair<CGFloat, CGFloat>, AnimatablePair<CGFloat, CGFloat>> {
        get { .init(.init(box.minX, box.minY), .init(box.width, box.height)) }
        set { box = CGRect(x: newValue.first.first, y: newValue.first.second, width: newValue.second.first, height: newValue.second.second) }
    }

    var body: some View {
        Canvas { context, _ in draw(box.offsetBy(dx: Self.margin, dy: Self.margin), in: context) }
            .padding(-Self.margin)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }

    private func draw(_ box: CGRect, in context: GraphicsContext) {
        guard box.width > 1, box.height > 1 else { return }
        let isDark = scheme == .dark, unit = box.height / 94
        func shape(_ inset: CGFloat) -> Path {
            let rect = box.insetBy(dx: inset, dy: inset)
            return Path(roundedRect: rect, cornerRadius: max(0, min(rect.width / 2, 28 * unit - inset)), style: .continuous)
        }
        func down(_ stops: [Gradient.Stop]) -> GraphicsContext.Shading {
            .linearGradient(Gradient(stops: stops), startPoint: CGPoint(x: 0, y: box.minY), endPoint: CGPoint(x: 0, y: box.maxY))
        }
        let whole = shape(0)

        var outside = context
        outside.clip(to: whole, options: .inverse)
        outside.addFilter(.shadow(color: Self.deep.opacity(isDark ? 0.25 : 0.11), radius: 5 * unit, y: unit))
        outside.fill(whole, with: .color(.black))

        // Almost no colour, so that the letters stay clear.
        context.fill(whole, with: down([.init(color: Self.water.opacity(isDark ? 0.067 : 0.058), location: 0),
                                        .init(color: Color(red: 0.15, green: 0.47, blue: 0.30).opacity(isDark ? 0.08 : 0.058), location: 1)]))
        // Light in the glass, which stays where it is while the box glides through it.
        var inside = context
        inside.clip(to: shape(2 * unit))
        let band = 115 * unit
        for step in Int((box.minX / band).rounded(.down)) - 1...Int((box.maxX / band).rounded(.up)) {
            let x = CGFloat(step) * band, light = Color.white.opacity(isDark ? 0.042 : 0.096)
            var stripe = Path()
            stripe.move(to: CGPoint(x: x + band * 0.75, y: box.minY))
            stripe.addLine(to: CGPoint(x: x + band * 1.75, y: box.minY))
            stripe.addLine(to: CGPoint(x: x + band, y: box.maxY))
            stripe.addLine(to: CGPoint(x: x, y: box.maxY))
            stripe.closeSubpath()
            // Across the stripe, so that its sides are soft.
            inside.fill(stripe, with: .linearGradient(Gradient(colors: [.clear, light, .clear]), startPoint: CGPoint(x: x + band * 0.24, y: box.midY - band * 0.17),
                                                      endPoint: CGPoint(x: x + band * 1.18, y: box.midY + band * 0.53)))
        }
        // Light gathered at the foot, and the gloss on top.
        inside.fill(shape(3 * unit), with: down([.init(color: Color(red: 0.80, green: 0.98, blue: 0.88).opacity(0), location: 0.60),
                                                 .init(color: Color(red: 0.80, green: 0.98, blue: 0.88).opacity(isDark ? 0.056 : 0.16), location: 0.97)]))
        inside.fill(shape(4 * unit), with: down([.init(color: .white.opacity(isDark ? 0.16 : 0.48), location: 0.04), .init(color: .white.opacity(isDark ? 0.128 : 0.416), location: 0.16),
                                                 .init(color: .white.opacity(0), location: 0.38)]))
        // Its edge: dark within, a bright line round it.
        context.stroke(shape(3 * unit), with: .color(Self.deep.opacity(0.025)), lineWidth: 4 * unit)
        context.stroke(shape(0.5 * unit), with: .color((isDark ? Self.water : Self.deep).opacity(0.16)), lineWidth: max(0.5, unit))
        context.stroke(shape(1.8 * unit), with: down([.init(color: .white.opacity(isDark ? 0.40 : 0.75), location: 0.25), .init(color: .white.opacity(isDark ? 0.14 : 0.35), location: 0.75)]),
                       lineWidth: max(0.6, 1.5 * unit))
    }
}

/// Keeps the box at the word. It glides within a `line`; on another one it fades out and in.
private struct ReadGlossPlace: View {
    struct Place: Equatable {
        var box: CGRect
        var line = 0
    }
    let place: Place?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.readingGlow) private var glow

    var body: some View {
        ZStack {
            if let place { ReadGloss(box: place.box).id(place.line).transition(.opacity) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .animation(reduceMotion ? nil : .spring(duration: 0.42, bounce: 0.1), value: place)
        .opacity(glow)
        .animation(.easeInOut(duration: ReadGloss.blink), value: glow)
        .environment(\.layoutDirection, .leftToRight)
    }
}

/// The word of a text that is being read.
struct ReadWord: TextAttribute {}

private struct ReadWordBounds: PreferenceKey {
    static let defaultValue: [Anchor<CGRect>] = []
    static func reduce(value: inout [Anchor<CGRect>], nextValue: () -> [Anchor<CGRect>]) { value += nextValue() }
}

extension Text {
    /// The words before the one being read, it, and those after it.
    init(before: AttributedString, reading: AttributedString, after: AttributedString) {
        self = reading.characters.isEmpty ? Text(before + after) : Text("\(Text(before))\(Text(reading).customAttribute(ReadWord()))\(Text(after))")
    }
}

extension View {
    /// Tells the line where the word being read is. A few words together have one gloss.
    func readWord(_ isRead: Bool) -> some View { anchorPreference(key: ReadWordBounds.self, value: .bounds) { isRead ? [$0] : [] } }

    /// The gloss behind the `readWord` of this line.
    func readWordGloss(wider: CGFloat, taller: CGFloat = 0) -> some View {
        backgroundPreferenceValue(ReadWordBounds.self) { words in
            GeometryReader { geo in
                let box = words.map { geo[$0] }.reduce(CGRect.null) { $0.union($1) }
                ReadGlossPlace(place: words.isEmpty ? nil : .init(box: box.insetBy(dx: -wider, dy: -taller)))
            }
        }
    }

    /// The gloss behind the `ReadWord` of a text, whose lines are drawn `tighter` than they are laid out.
    func readTextGloss(tighter: CGFloat = 0) -> some View {
        backgroundPreferenceValue(Text.LayoutKey.self) { texts in
            GeometryReader { geo in
                ReadGlossPlace(place: place(in: texts, geo, tighter: tighter))
                    .background { ReadTextLines(texts: texts, geo: geo, tighter: tighter) }
            }
        }
    }

    /// Where each word begins, in a text of these words with a space between them.
    func readStarts(_ words: [String], skipsEmpty: Bool = false) -> some View {
        var starts: [ReadStart] = [], at = 0
        for (index, word) in words.enumerated() where !(skipsEmpty && word.isEmpty) {
            starts.append(ReadStart(word: index, at: at))
            at += word.utf16.count + 1
        }
        return environment(\.readStarts, starts)
    }

    private func place(in texts: Text.LayoutKey.Value, _ geo: GeometryProxy, tighter: CGFloat) -> ReadGlossPlace.Place? {
        for text in texts {
            let origin = geo[text.origin]
            for (index, line) in text.layout.enumerated() {
                let runs = line.filter { $0[ReadWord.self] != nil }.map(\.typographicBounds.rect)
                guard let first = runs.first else { continue }
                let word = runs.dropFirst().reduce(first) { $0.union($1) }
                return .init(box: word.offsetBy(dx: origin.x, dy: origin.y - tighter * CGFloat(index)).insetBy(dx: -4, dy: 0), line: index)
            }
        }
        return nil
    }
}

/// Tells Reading Mode where the words of a text are, for a finger that is held on one.
private struct ReadTextLines: View {
    let texts: Text.LayoutKey.Value
    let geo: GeometryProxy
    let tighter: CGFloat
    @Environment(\.readingRows) private var rows
    @Environment(\.readStarts) private var starts

    var body: some View {
        if let rows, !starts.isEmpty, let text = texts.first {
            ReadTextMark(rows: rows, starts: starts, layout: text.layout, origin: geo[text.origin], tighter: tighter)
        }
    }
}

/// Lies behind a text, as large as it is.
struct ReadTextMark: UIViewRepresentable {
    let rows: ReadingRows
    let starts: [ReadStart]
    let layout: Text.Layout
    let origin: CGPoint
    let tighter: CGFloat

    final class Mark: UIView {
        fileprivate var text: ReadTextMark?

        /// The word at a point or nearest to it, and those in its line, by their places in the ayah.
        func word(at point: CGPoint) -> (word: Int, line: [Int])? {
            guard let text else { return nil }
            let lines = text.layout.enumerated().map { index, line in
                (line, line.typographicBounds.rect.offsetBy(dx: text.origin.x, dy: text.origin.y - text.tighter * CGFloat(index)))
            }
            let zero = text.layout.flatMap { $0.flatMap(\.characterIndices) }.min()
            guard let zero, let (line, _) = lines.min(by: { abs($0.1.midY - point.y) < abs($1.1.midY - point.y) }) else { return nil }
            func word(_ letter: Text.Layout.CharacterIndex) -> Int { text.starts.last { $0.at <= zero.distance(to: letter) }?.word ?? 0 }
            var words = Set<Int>(), best: (Int, CGFloat)?
            for piece in line.flatMap({ run in run.indices.map { run[$0] } }) {
                guard let letter = piece.characterIndices.min() else { continue }
                let box = piece.typographicBounds.rect.offsetBy(dx: text.origin.x, dy: 0), here = word(letter)
                // A space at a line's end belongs to the word before it, and so does the one between two words.
                let away = max(0, box.minX - point.x, point.x - box.maxX)
                words.insert(here)
                if best.map({ away < $0.1 }) ?? true { best = (here, away) }
            }
            return best.map { ($0.0, words.sorted()) }
        }
    }

    func makeUIView(context: Context) -> Mark {
        let view = Mark()
        view.isUserInteractionEnabled = false
        view.isAccessibilityElement = false
        view.text = self
        rows.texts.add(view)
        return view
    }

    func updateUIView(_ view: Mark, context: Context) { view.text = self }
}
