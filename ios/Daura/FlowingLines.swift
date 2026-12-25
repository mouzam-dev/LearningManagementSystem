import SwiftUI

// How Ayah by Ayah looks: the size of its text, the room between its lines, and whether each ayah starts a line of its own
// or the text runs on as in a mushaf. And that running text, set in lines of the screen's width.

enum FlowingLook {
    /// A round number above each ayah; the ayah-end sign has it too.
    static let numbersKey = "flowing.ayahNumbers"
    /// The translation under each ayah, also set by the player's picker.
    static let translationKey = "quran.showTranslation"
    static let lineHeightKey = "flowing.lineHeight"
    static let continuousKey = "flowing.continuous"
    static let standard = 3
    private static let heights: [CGFloat] = [0.7, 0.85, 1, 1.2, 1.45]
    static let steps = 1...heights.count

    /// The height of a line for a step, in a font that would have `base` as extra room between its lines.
    static func lineHeight(_ step: Int, face: ArabicFont, size: CGFloat, base: CGFloat? = nil) -> CGFloat {
        (face.uiFont(size: size).lineHeight + (base ?? size * face.lineSpacing)) * heights[min(max(step, steps.lowerBound), steps.upperBound) - 1]
    }

    /// The same as extra room between the lines, less than nothing for the lower steps.
    static func lineSpacing(_ step: Int, face: ArabicFont, size: CGFloat, base: CGFloat? = nil) -> CGFloat {
        lineHeight(step, face: face, size: size, base: base) - face.uiFont(size: size).lineHeight
    }

    /// The ayah-end sign for the fonts whose text has none.
    static func endSign(_ ayah: Int) -> String {
        "﴿" + ayah.formatted(.number.grouping(.never).locale(Locale(identifier: "ar@numbers=arab"))) + "﴾"
    }
    static func endSignFont(_ size: CGFloat) -> UIFont { ArabicFont.geeza.uiFont(size: size * 0.8) }
}

/// Draws a word with the marks that reach outside it, such as the pause mark after it, which would be cut off.
struct WordInk: TextRenderer {
    /// How far the marks may reach.
    let reach: CGFloat

    var displayPadding: EdgeInsets { EdgeInsets(top: reach, leading: reach, bottom: reach, trailing: reach) }

    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        for line in layout {
            var moved = context
            // iOS places text that runs from the right as if the room for the marks were on its left twice.
            if line.typographicBounds.rect.minX > reach { moved.translateBy(x: -2 * reach, y: 0) }
            moved.draw(line)
        }
    }
}

/// Draws the lines of a text closer than its font has them, which `lineSpacing` cannot. The text itself is laid out in
/// full, so that nothing is cut; `TightLines` takes away the room that is left under it.
private struct TightInk: TextRenderer {
    let tighter: CGFloat

    func draw(layout: Text.Layout, in context: inout GraphicsContext) {
        for (index, line) in layout.enumerated() {
            var moved = context
            moved.translateBy(x: 0, y: -tighter * CGFloat(index))
            moved.draw(line)
        }
    }
}

private struct TightLines: Layout {
    let tighter: CGFloat
    /// The font's own height of a line.
    let natural: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        var size = subviews[0].sizeThatFits(ProposedViewSize(width: proposal.width, height: nil))
        size.height -= tighter * max(0, (size.height / natural).rounded() - 1)
        return size
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let full = subviews[0].sizeThatFits(ProposedViewSize(width: bounds.width, height: nil))
        subviews[0].place(at: bounds.origin, proposal: ProposedViewSize(full))
    }
}

extension View {
    /// `lineSpacing` that may be less than nothing. A `ReadWord` in the text has its gloss.
    @ViewBuilder func arabicLineSpacing(_ spacing: CGFloat, face: ArabicFont, size: CGFloat) -> some View {
        if spacing >= 0 {
            lineSpacing(spacing).readTextGloss()
        } else {
            TightLines(tighter: -spacing, natural: face.uiFont(size: size).lineHeight) { textRenderer(TightInk(tighter: -spacing)).readTextGloss(tighter: -spacing) }
        }
    }
}

/// The options, over the text they change.
struct FlowingLookView: View {
    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(FlowingLook.lineHeightKey) private var lineHeight = FlowingLook.standard
    @AppStorage(FlowingLook.continuousKey) private var continuous = false
    @AppStorage(FlowingLook.numbersKey) private var numbers = false
    @AppStorage(FlowingLook.translationKey) private var translation = false
    @Environment(\.dismiss) private var dismiss
    @ScaledMetric private var labelWidth: CGFloat = 92

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack(spacing: 12) {
                        Text("Font Size").frame(width: labelWidth, alignment: .leading)
                        Slider(value: $arabicSize, in: 20...52) { Text("Font Size") } minimumValueLabel: {
                            Text("ع").arabicFont(size: 15)
                        } maximumValueLabel: {
                            Text("ع").arabicFont(size: 24)
                        }
                        .accessibilityValue("\(Int(arabicSize)) points")
                    }
                    HStack(spacing: 12) {
                        Text("Line Height").frame(width: labelWidth, alignment: .leading)
                        Slider(value: Binding(get: { Double(lineHeight) }, set: { lineHeight = Int($0) }),
                               in: Double(FlowingLook.steps.lowerBound)...Double(FlowingLook.steps.upperBound), step: 1) { Text("Line Height") } minimumValueLabel: {
                            Image(systemName: "arrow.down.and.line.horizontal.and.arrow.up")
                        } maximumValueLabel: {
                            Image(systemName: "arrow.up.and.line.horizontal.and.arrow.down")
                        }
                        .accessibilityValue("\(lineHeight) of \(FlowingLook.steps.upperBound)")
                    }
                    Picker("Ayat", selection: $continuous) {
                        Text("Continuous").tag(true)
                        Text("New Line").tag(false)
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    if !continuous {
                        Toggle("Roman Ayah Number", isOn: $numbers)
                        Toggle("Translation", isOn: $translation)
                    }
                } footer: {
                    if continuous { Text("The ayat follow one another as in a mushaf, without the translation.") }
                }
            }
            .tint(Palette.green)
            .animation(.snappy, value: continuous)
            .navigationTitle("View Options")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.height(400), .large])
        .presentationBackgroundInteraction(.enabled(upThrough: .height(400)))
    }
}

// MARK: - The running text

/// One line of the running text.
struct FlowingLine: Identifiable, Sendable {
    struct Word: Sendable {
        let ayah: Int
        /// The word's place in the ayah, from 1, as the reciters' timings count.
        let position: Int
        /// The word's place in the Qur'an.
        let id: Int
        let text: String
        /// The ayah-end sign.
        var isSign = false
        /// The sign is not in the font's own text.
        var isPlainSign = false
        var width: CGFloat = 0
    }
    /// The words of one ayah in the line.
    struct Part: Identifiable, Sendable {
        let ayah: Int
        var words: [Word]
        var id: Int { ayah }
    }
    let parts: [Part]
    /// The room between two words, which fills the line.
    let gap: CGFloat
    /// The place of its first word in the Qur'an.
    let id: Int

    /// The ayah to come back to: the last one that starts here, or else the one that goes on.
    var place: Int { parts.last { $0.words[0].position == 1 }?.ayah ?? parts[0].ayah }
    /// The word at a distance from the line's right edge. The words have half of the gap on each side.
    func word(at x: CGFloat) -> Word {
        var end: CGFloat = 0
        for part in parts {
            for word in part.words {
                end += word.width + gap
                if x < end - gap / 2 { return word }
            }
        }
        return parts[parts.count - 1].words.last!
    }
    var text: String { parts.map { $0.words.map(\.text).joined(separator: " ") }.joined(separator: " ") }

    @MainActor static func words(_ verses: [FlowingVerse], surah: Int, text: MushafText, face: ArabicFont) -> [Word] {
        verses.flatMap { verse -> [Word] in
            guard let index = text.verseIndex(surah: surah, ayah: verse.ayah) else { return [] }
            let range = text.wordRange(index)
            let spelled = face == .indopak ? text.verseWords(index) : face == .madinah ? verse.hafs : verse.words
            let hasSign = face == .indopak || face == .madinah
            var words = spelled.enumerated().map { place, word in
                Word(ayah: verse.ayah, position: place + 1, id: min(range.lowerBound + place, range.upperBound - 1), text: word, isSign: hasSign && place == spelled.count - 1)
            }
            if !hasSign {
                words.append(Word(ayah: verse.ayah, position: words.count + 1, id: range.upperBound - 1, text: FlowingLook.endSign(verse.ayah), isSign: true, isPlainSign: true))
            }
            return words.filter { !$0.text.isEmpty }
        }
    }

    /// Fills lines of `width` with words. Every line but the last reaches both edges.
    nonisolated static func set(_ words: [Word], font: UIFont, signFont: UIFont, width: CGFloat) -> [FlowingLine] {
        let least = font.pointSize * 0.16
        var measured: [String: CGFloat] = [:]
        var lines: [FlowingLine] = []
        var line: [Word] = []
        var filled: CGFloat = 0
        func close(_ gap: CGFloat) {
            guard let first = line.first else { return }
            var parts: [Part] = []
            for word in line {
                if parts.last?.ayah == word.ayah { parts[parts.count - 1].words.append(word) } else { parts.append(Part(ayah: word.ayah, words: [word])) }
            }
            lines.append(FlowingLine(parts: parts, gap: gap, id: first.id))
            line = []
            filled = 0
        }
        for var word in words {
            word.width = measured[word.text] ?? {
                let line = CTLineCreateWithAttributedString(NSAttributedString(string: word.text, attributes: [.font: word.isPlainSign ? signFont : font]))
                // A pause mark hangs over the word's left edge. It is kept off the next word.
                let hangs = max(0, -CTLineGetImageBounds(line, nil).minX - least)
                let wide = ceil(CTLineGetTypographicBounds(line, nil, nil, nil) + hangs)
                measured[word.text] = wide
                return wide
            }()
            if !line.isEmpty, filled + CGFloat(line.count) * least + word.width > width {
                close(line.count > 1 ? (width - filled) / CGFloat(line.count - 1) : 0)
            }
            line.append(word)
            filled += word.width
        }
        close(font.pointSize * 0.3)
        return lines
    }
}

/// How the running text is set. When any of it changes, the lines are set again.
struct FlowingSetting: Equatable {
    let isContinuous: Bool
    var surah = 0
    var version = 0
    let face: ArabicFont
    let size: CGFloat
    let width: CGFloat
    let colouring: Bool

    @MainActor func lines(_ verses: [FlowingVerse], surah: Int, text: MushafText) async -> [FlowingLine] {
        let words = FlowingLine.words(verses, surah: surah, text: text, face: face)
        // Coloured Indo-Pak letters are drawn without the font's joined pairs.
        let font = colouring && face == .indopak ? face.uiFontApart(size: size) : face.uiFont(size: size)
        let sign = FlowingLook.endSignFont(size)
        let width = width
        return await Task.detached(priority: .userInitiated) { FlowingLine.set(words, font: font, signFont: sign, width: width) }.value
    }
}

struct FlowingLineView<Actions: View>: View {
    let line: FlowingLine
    let setting: FlowingSetting
    let height: CGFloat
    /// The word being recited.
    var current: (ayah: Int, position: Int)?
    /// The ayah that was chosen.
    var chosen: Int?
    var isBookmarked: (Int) -> Bool = { _ in false }
    var onTap: ((Int) -> Void)?
    @ViewBuilder var actions: (Int) -> Actions
    @AppStorage(TajweedProfile.key) private var tajweedProfile = TajweedProfile.tarteel.rawValue
    @Environment(\.isReadingAloud) private var isReadingAloud
    @Environment(\.readingSpan) private var span

    var body: some View {
        HStack(spacing: 0) {
            ForEach(line.parts) { part in
                let words = HStack(spacing: 0) {
                    ForEach(Array(part.words.enumerated()), id: \.offset) { index, word in
                        drawn(word)
                            .textRenderer(WordInk(reach: setting.size))
                            .fixedSize()
                            .frame(width: word.width, alignment: .leading)
                            .frame(height: height)
                            .readWord(isReadingAloud && isCurrent(word))
                            .padding(.trailing, index == part.words.count - 1 && part.id == line.parts.last?.id ? 0 : line.gap)
                    }
                }
                .frame(height: height)
                .background { shade(part.ayah) }
                .contentShape(Rectangle())
                if let onTap {
                    words.onTapGesture { onTap(part.ayah) }.contextMenu { actions(part.ayah) }
                } else {
                    words
                }
            }
            Spacer(minLength: 0)
        }
        .readWordGloss(wider: 4)
        .environment(\.layoutDirection, .rightToLeft)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(line.text)
    }

    @ViewBuilder private func shade(_ ayah: Int) -> some View {
        if isReadingAloud { EmptyView() } else if current?.ayah == ayah { Palette.gold.opacity(0.1) } else if chosen == ayah { Palette.gold.opacity(0.18) }
    }

    private func isCurrent(_ word: FlowingLine.Word) -> Bool {
        guard let current, current.ayah == word.ayah else { return false }
        return (current.position..<current.position + (isReadingAloud ? span : 1)).contains(word.position)
    }

    private func drawn(_ word: FlowingLine.Word) -> Text {
        let isCurrent = isCurrent(word) && !isReadingAloud
        // As in the mushafs, a bookmarked ayah has its sign in gold.
        if word.isSign, isBookmarked(word.ayah), !word.isPlainSign {
            return Text(word.text).font(setting.face.font(size: setting.size)).bold().foregroundStyle(Palette.goldDeep)
        }
        if word.isPlainSign { return Text(word.text).font(Font(FlowingLook.endSignFont(setting.size))).foregroundStyle(isBookmarked(word.ayah) ? Palette.gold : Palette.goldDeep) }
        if setting.colouring, let coloured = TajweedLetters.shared.coloured(word.id, face: setting.face, size: setting.size, look: TajweedLook(profile: tajweedProfile),
                                                                          faded: current?.ayah == word.ayah && !isCurrent && !isReadingAloud) {
            return Text(coloured).font(setting.face.font(size: setting.size))
        }
        return Text(word.text).font(setting.face.font(size: setting.size)).foregroundStyle(isCurrent ? Palette.green : Palette.ink)
    }
}
