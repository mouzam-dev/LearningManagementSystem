import ReciteEngine
import SwiftUI

// Tajweed colours in Ayah by Ayah: each letter a rule falls on is drawn in the rule's colour. Which letters those are comes
// with the app (tajweed.json, made and checked by tools/tajweed.py), for the Indo-Pak and the Madinah spelling. Off until
// switched on.

/// Whose colours are used. Each profile colours the same rules, in its own way.
enum TajweedProfile: String, CaseIterable, Identifiable {
    case tarteel, mushaf, qamar

    static let key = "quran.tajweed.profile"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .tarteel: "Tarteel"
        case .mushaf: "Mushaf"
        case .qamar: "Qamar"
        }
    }

    static func resolve(_ stored: String) -> TajweedProfile { TajweedProfile(rawValue: stored) ?? .tarteel }
}

/// The rules that have a colour, in the order the guide lists them.
enum TajweedColour: String, CaseIterable, Identifiable {
    case necessary, joined, separated, natural, nasal, merged, mergedPlain, hidden, turned, qalqalah, heavy, silent

    static let onKey = "quran.tajweed"
    var id: String { rawValue }

    func color(in profile: TajweedProfile) -> Color {
        switch profile {
        // Tarteel publishes its colours by name: dark red, orange-red, light orange, yellow, green, light blue, dark blue, grey.
        case .tarteel:
            switch self {
            case .necessary: Self.ink(light: (0.60, 0.04, 0.12), dark: (0.88, 0.27, 0.34))
            case .joined: Self.ink(light: (0.93, 0.26, 0.07), dark: (1.0, 0.44, 0.27))
            case .separated: Self.ink(light: (0.89, 0.49, 0.06), dark: (1.0, 0.68, 0.32))
            case .natural: Self.ink(light: (0.67, 0.55, 0.0), dark: (0.98, 0.90, 0.38))
            case .nasal, .merged, .hidden, .turned: Self.ink(light: (0.05, 0.52, 0.24), dark: (0.30, 0.83, 0.47))
            case .qalqalah: Self.ink(light: (0.0, 0.57, 0.88), dark: (0.45, 0.80, 1.0))
            case .heavy: Self.ink(light: (0.10, 0.20, 0.60), dark: (0.48, 0.55, 1.0))
            case .mergedPlain, .silent: Self.grey
            }
        // As Quran.com publishes them, a little darker where they were hard to read. It has none for heavy letters.
        case .mushaf:
            switch self {
            case .necessary: Self.ink(light: (0.0, 0.05, 0.74), dark: (0.36, 0.45, 1.0))
            case .joined: Self.ink(light: (0.13, 0.27, 0.76), dark: (0.42, 0.60, 1.0))
            case .separated: Self.ink(light: (0.25, 0.31, 1.0), dark: (0.55, 0.60, 1.0))
            case .natural: Self.ink(light: (0.33, 0.50, 1.0), dark: (0.60, 0.76, 1.0))
            case .nasal: Self.ink(light: (0.90, 0.42, 0.05), dark: (1.0, 0.58, 0.24))
            case .merged: Self.ink(light: (0.09, 0.57, 0.0), dark: (0.36, 0.82, 0.28))
            case .mergedPlain: Self.ink(light: (0.0, 0.42, 0.33), dark: (0.24, 0.74, 0.62))
            case .hidden: Self.ink(light: (0.58, 0.0, 0.66), dark: (0.86, 0.50, 0.96))
            case .turned: Self.ink(light: (0.0, 0.58, 0.72), dark: (0.24, 0.82, 0.95))
            case .qalqalah: Self.ink(light: (0.87, 0.0, 0.03), dark: (1.0, 0.36, 0.34))
            case .heavy: Self.ink(light: (0.48, 0.28, 0.10), dark: (0.82, 0.64, 0.44))
            case .silent: Self.grey
            }
        // Red, pink, blue and green are from the pages of Qamar Apps' 16-line Qur'an, which leaves the other rules plain. The
        // madds are in purples, which neither of the other profiles has for them, so that a page looks its own.
        case .qamar:
            switch self {
            case .necessary: Self.ink(light: (0.28, 0.02, 0.32), dark: (0.62, 0.25, 0.68))
            case .joined: Self.ink(light: (0.46, 0.06, 0.54), dark: (0.72, 0.41, 0.90))
            case .separated: Self.ink(light: (0.62, 0.26, 0.72), dark: (0.78, 0.55, 1.0))
            case .natural: Self.ink(light: (0.70, 0.47, 0.80), dark: (0.88, 0.71, 1.0))
            case .nasal, .merged: Self.ink(light: (0.90, 0.08, 0.11), dark: (1.0, 0.38, 0.36))
            case .mergedPlain: Self.ink(light: (0.55, 0.34, 0.12), dark: (0.86, 0.66, 0.42))
            case .hidden, .turned: Self.ink(light: (0.80, 0.13, 0.55), dark: (0.98, 0.52, 0.82))
            case .qalqalah: Self.ink(light: (0.01, 0.51, 0.81), dark: (0.36, 0.74, 1.0))
            case .heavy: Self.ink(light: (0.04, 0.48, 0.22), dark: (0.30, 0.83, 0.47))
            case .silent: Self.grey
            }
        }
    }

    private static let grey = ink(light: (0.62, 0.62, 0.62), dark: (0.46, 0.46, 0.46))

    private static func ink(light: (CGFloat, CGFloat, CGFloat), dark: (CGFloat, CGFloat, CGFloat)) -> Color {
        Palette.adaptive(light: UIColor(red: light.0, green: light.1, blue: light.2, alpha: 1),
                         dark: UIColor(red: dark.0, green: dark.1, blue: dark.2, alpha: 1))
    }

    var title: String {
        switch self {
        case .necessary: "Longest Madd"
        case .joined: "Joined Madd"
        case .separated: "Madd of Choice"
        case .natural: "Natural Madd"
        case .nasal: "Ghunnah"
        case .merged: "Idgham with Ghunnah"
        case .mergedPlain: "Idgham without Ghunnah"
        case .hidden: "Ikhfa"
        case .turned: "Iqlab"
        case .qalqalah: "Qalqalah"
        case .heavy: "Heavy Letters"
        case .silent: "Not Said"
        }
    }

    var about: String {
        switch self {
        case .necessary: "Madd lazim: hold it for 6 counts."
        case .joined: "Madd muttasil: hold it for 4 or 5 counts."
        case .separated: "Madd munfasil, 4 or 5 counts, and the madd before you stop at the end of an ayah, 2, 4 or 6."
        case .natural: "An ordinary long vowel: 2 counts. It is in nearly every line."
        case .nasal: "A doubled ن or م: hold the sound in your nose for 2 counts."
        case .merged: "A نْ or tanwin goes into ي ن م و, or a مْ into م: hold it in your nose for 2 counts."
        case .mergedPlain: "A نْ or tanwin goes straight into ل or ر, with no sound in your nose."
        case .hidden: "Hide the نْ, tanwin or مْ before the next letter and hold it in your nose for 2 counts."
        case .turned: "A نْ or tanwin before ب is said as a hidden م, for 2 counts."
        case .qalqalah: "The letters ق ط ب ج د without a vowel: let the letter bounce."
        case .heavy: "Tafkhim: خ ص ض غ ط ق ظ, a heavy ر, and the ل of Allah after a fatha or damma. Say them with a full mouth."
        case .silent: "Letters that are written but not said when you read on."
        }
    }

    var arabic: String {
        switch self {
        case .necessary: Rule.maddNecessary.arabic
        case .joined: Rule.maddJoined.arabic
        case .separated: "مدّ منفصل وعارض"
        case .natural: Rule.maddNatural.arabic
        case .nasal: Rule.ghunnah.arabic
        case .merged: Rule.idghamGhunnah.arabic
        case .mergedPlain: Rule.idgham.arabic
        case .hidden: Rule.ikhfa.arabic
        case .turned: Rule.iqlab.arabic
        case .qalqalah: Rule.qalqalah.arabic
        case .heavy: TajweedRule.heavy.arabic
        case .silent: TajweedRule.silent.arabic
        }
    }

    /// A word that shows it, by its number in the mushaf.
    var example: Int {
        switch self {
        case .necessary: 35
        case .joined: 81
        case .separated: 58
        case .natural: 14
        case .nasal: 78
        case .merged: 105
        case .mergedPlain: 72
        case .hidden: 122
        case .turned: 437
        case .qalqalah: 97
        case .heavy: 27
        case .silent: 49
        }
    }
}

/// How words are coloured: a profile, and which of its colours are switched on.
struct TajweedLook: Equatable {
    let profile: TajweedProfile
    let shown: Set<TajweedColour>

    init(profile: TajweedProfile, shown: Set<TajweedColour>) {
        self.profile = profile
        self.shown = shown
    }

    /// Every colour of the profile as stored in the settings.
    init(profile: String) {
        self.init(profile: .resolve(profile), shown: Set(TajweedColour.allCases))
    }

    func only(_ colour: TajweedColour) -> TajweedLook { TajweedLook(profile: profile, shown: [colour]) }

    /// The colour a rule is drawn in, or nil when it stays plain.
    func colour(of rule: TajweedRule) -> TajweedColour? {
        let colour = rule.colour
        return shown.contains(colour) ? colour : nil
    }
}

/// A rule as tajweed.json names it.
enum TajweedRule: Character, CaseIterable {
    case necessary = "N", joined = "J", separated = "S", atStop = "A", natural = "R"
    case ghunnah = "G", ikhfa = "I", iqlab = "B", idghamGhunnah = "W", idgham = "D", qalqalah = "Q", silent = "H"
    case mimIkhfa = "K", mimIdgham = "V", letterIdgham = "M"
    case heavy = "T", heavyRa = "E", heavyLam = "L"

    var colour: TajweedColour {
        switch self {
        case .necessary: .necessary
        case .joined: .joined
        case .separated, .atStop: .separated
        case .natural: .natural
        case .ghunnah: .nasal
        case .ikhfa, .mimIkhfa: .hidden
        case .iqlab: .turned
        case .idghamGhunnah, .mimIdgham: .merged
        case .heavy, .heavyRa, .heavyLam: .heavy
        case .qalqalah: .qalqalah
        case .idgham: .mergedPlain
        case .letterIdgham, .silent: .silent
        }
    }

    var isMadd: Bool { [.necessary, .joined, .separated, .atStop, .natural].contains(self) }

    /// The same rule where recitations are checked, which has its name and explanation.
    private var checked: Rule? {
        switch self {
        case .necessary: .maddNecessary
        case .joined: .maddJoined
        case .separated: .maddSeparated
        case .atStop: .maddAtStop
        case .natural: .maddNatural
        case .ghunnah: .ghunnah
        case .ikhfa: .ikhfa
        case .iqlab: .iqlab
        case .idghamGhunnah: .idghamGhunnah
        case .idgham: .idgham
        case .qalqalah: .qalqalah
        case .silent, .mimIkhfa, .mimIdgham, .letterIdgham, .heavy, .heavyRa, .heavyLam: nil
        }
    }

    var title: String {
        switch self {
        case .silent: "Not Said"
        case .mimIkhfa: "Ikhfa of Mim"
        case .mimIdgham: "Idgham of Mim"
        case .letterIdgham: "Idgham of Letters"
        case .heavy: "Heavy Letters"
        case .heavyRa: "Heavy Ra"
        case .heavyLam: "Heavy Lam of Allah"
        default: checked?.title ?? ""
        }
    }

    var arabic: String {
        switch self {
        case .silent: "لا يُنطق"
        case .mimIkhfa: "إخفاء شفوي"
        case .mimIdgham: "إدغام شفوي"
        case .letterIdgham: "إدغام"
        case .heavy: "تفخيم"
        case .heavyRa: "تفخيم الراء"
        case .heavyLam: "تفخيم لام الجلالة"
        default: checked?.arabic ?? ""
        }
    }

    var meaning: String {
        switch self {
        case .silent: "A letter that is written but not said when you read on."
        case .mimIkhfa: "A مْ before ب is hidden lightly."
        case .mimIdgham: "A مْ merges into the م after it."
        case .letterIdgham: "A letter without a vowel merges into the same or a close letter after it."
        case .heavy: "The letters خ ص ض غ ط ق ظ are always heavy: the back of the tongue is raised."
        case .heavyRa: "A ر is heavy with a fatha or damma, and mostly when it has no vowel and follows one of them."
        case .heavyLam: "The ل of Allah is heavy after a fatha or damma, and light after a kasra."
        // A soft madd at a stop is held the same way.
        case .atStop: "A long vowel, or a وْ or يْ after a fatha, before the last letter when you stop on the word."
        default: checked?.meaning ?? ""
        }
    }

    var tip: String {
        switch self {
        case .silent: "Pass over it to the next letter."
        case .mimIkhfa: "Close your lips lightly and hold the sound in your nose for 2 counts."
        case .mimIdgham: "Say one doubled م and hold it in your nose for 2 counts."
        case .letterIdgham: "Go straight into the next letter and double it."
        case .heavy: "Fill your mouth with the sound. It is fullest with a fatha and least with a kasra."
        case .heavyRa: "Raise the back of your tongue, and do not let the ر roll on."
        case .heavyLam: "Raise the back of your tongue for the ل only, and keep the ه light."
        default: checked?.tip ?? ""
        }
    }
}

/// Which letters of every word are coloured.
@Observable @MainActor
final class TajweedLetters {
    static let shared = TajweedLetters()

    struct Run: Sendable {
        let rule: TajweedRule
        /// Places in the word, counted in Unicode characters.
        let range: Range<Int>
    }

    private struct File: Decodable {
        let ways: [String]
        let hafs: [Int]
        let indopak: [Int]
    }

    private struct Table: Sendable {
        let ways: [[Run]]
        let hafs: [Int]
        let indopak: [Int]
    }

    private var table: Table?

    /// The two spellings the letters are known for; other fonts also change shape when a letter alone is coloured.
    static func covers(_ face: ArabicFont) -> Bool { face == .indopak || face == .madinah }

    var isLoaded: Bool { table != nil && MushafModel.shared.madinah != nil }

    func load() async {
        if table == nil { table = await Task.detached(priority: .userInitiated) { Self.read() }.value }
        await MushafModel.shared.loadText()
        await MushafModel.shared.loadMadinahWords()
    }

    private nonisolated static func read() -> Table? {
        guard let url = Bundle.main.url(forResource: "tajweed", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return nil }
        let ways = file.ways.map { way in
            way.split(separator: " ").compactMap { part -> Run? in
                let numbers = part.dropFirst().split(separator: ":").compactMap { Int($0) }
                guard let rule = part.first.flatMap(TajweedRule.init), numbers.count == 2 else { return nil }
                return Run(rule: rule, range: numbers[0]..<numbers[0] + numbers[1])
            }
        }
        return Table(ways: ways, hafs: file.hafs, indopak: file.indopak)
    }

    /// A word by its number in the mushaf, and what is coloured in it. Nil until everything is loaded.
    func word(_ id: Int, face: ArabicFont) -> (text: String, runs: [Run])? {
        guard let table, Self.covers(face), table.hafs.indices.contains(id - 1), table.indopak.indices.contains(id - 1) else { return nil }
        if face == .indopak {
            return MushafModel.shared.text.map { ($0.word(id), table.ways[table.indopak[id - 1]]) }
        }
        return MushafModel.shared.madinah.map { ($0.hafs(id), table.ways[table.hafs[id - 1]]) }
    }

    /// The word with its letters coloured. `faded` draws it back, behind the word being recited.
    ///
    /// The Indo-Pak font joins some pairs of letters into one shape, which takes the first letter's colour. Those are set
    /// apart, except لا, which would look wrong: there both letters take the colour of a madd on the alif.
    /// Android has the same rule in tools/tajweed_shapes.py.
    func coloured(_ id: Int, face: ArabicFont, size: CGFloat, look: TajweedLook, faded: Bool = false) -> AttributedString? {
        guard let (text, runs) = word(id, face: face) else { return nil }
        let scalars = Array(text.unicodeScalars)
        let pairs = face == .indopak ? Self.lamAlifs(scalars) : [:]
        // Heavy letters come first in the file: where one also has another rule, that rule's colour is drawn over it.
        var colours = [TajweedColour?](repeating: nil, count: scalars.count)
        for run in runs where run.range.upperBound <= scalars.count {
            guard let colour = look.colour(of: run.rule) else { continue }
            for i in run.range {
                colours[i] = colour
                if let lam = pairs[i], run.rule.isMadd { colours[lam] = colour }
            }
        }
        var line = AttributedString()
        var at = 0
        while at < scalars.count {
            let end = colours[at...].firstIndex { $0 != colours[at] } ?? scalars.count
            var piece = String.UnicodeScalarView()
            piece.append(contentsOf: scalars[at..<end])
            var part = AttributedString(String(piece))
            let color = colours[at]?.color(in: look.profile) ?? Palette.ink
            part.foregroundColor = faded ? color.opacity(0.35) : color
            line += part
            at = end
        }
        if face == .indopak, pairs.isEmpty { line.font = face.apart(size: size) }
        return line
    }

    /// The places of the alif of every لا, each with its lam's.
    private static func lamAlifs(_ scalars: [Unicode.Scalar]) -> [Int: Int] {
        var pairs: [Int: Int] = [:]
        var lam: Int?
        for (i, scalar) in scalars.enumerated() where scalar.properties.generalCategory != .nonspacingMark {
            if let lam, "اأإآٱ".unicodeScalars.contains(scalar) { pairs[i] = lam }
            lam = scalar == "ل" ? i : nil
        }
        return pairs
    }
}

/// An ayah with its letters coloured. While it is recited, the other words are drawn back.
struct TajweedVerseText: View {
    let words: Range<Int>
    let face: ArabicFont
    let size: CGFloat
    /// The word being recited, counted from 1.
    let current: Int?
    let look: TajweedLook
    var spacing: CGFloat?
    @Environment(\.isReadingAloud) private var isReadingAloud
    @Environment(\.readingSpan) private var span

    var body: some View {
        line
            .font(face.font(size: size))
            .arabicLineSpacing(spacing ?? size * face.lineSpacing, face: face, size: size)
            .readStarts(isReadingAloud ? words.map { TajweedLetters.shared.coloured($0, face: face, size: size, look: look).map { String($0.characters) } ?? "" } : [], skipsEmpty: true)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }

    private var line: Text {
        // The words before the one being read, it, and those after it.
        var parts = [AttributedString(), AttributedString(), AttributedString()], isFirst = true
        for id in words {
            let isCurrent = current.map { ($0..<$0 + (isReadingAloud ? span : 1)).contains(id - words.lowerBound + 1) } ?? false
            guard let word = TajweedLetters.shared.coloured(id, face: face, size: size, look: look,
                                                           faded: current != nil && !isCurrent && !isReadingAloud),
                  !word.characters.isEmpty else { continue }
            let isRead = isCurrent && isReadingAloud, isAfter = !parts[1].characters.isEmpty
            if !isFirst { parts[isRead && isAfter ? 1 : isAfter ? 2 : 0] += AttributedString(" ") }
            isFirst = false
            parts[isRead ? 1 : isAfter ? 2 : 0] += word
        }
        return Text(before: parts[0], reading: parts[1], after: parts[2])
    }
}

// MARK: - The guide

/// The switch, and what each colour means with a switch of its own. In Settings and from Ayah by Ayah.
struct TajweedColoursView: View {
    @AppStorage(TajweedColour.onKey) private var on = false
    @AppStorage(TajweedProfile.key) private var stored = TajweedProfile.tarteel.rawValue
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @ExplainsInUrdu private var inUrdu

    private var face: ArabicFont { .resolve(arabicFont) }
    private var covered: Bool { TajweedLetters.covers(face) }
    private var profile: TajweedProfile { .resolve(stored) }

    var body: some View {
        Form {
            Section {
                Toggle("Tajweed Colours", isOn: $on).tint(Palette.green)
                if !covered {
                    Button("Use the Indo-Pak Font") { arabicFont = ArabicFont.indopak.rawValue }.disabled(!on)
                }
            } footer: {
                ExplanationText(covered
                                ? "Colours the letters where a rule of tajweed applies, when you read ayah by ayah."
                                : "The colours need the Indo-Pak or Madinah Mushaf font. Your Arabic font is \(face.title), which stays plain.",
                                urdu: covered
                                ? "آیت بہ آیت پڑھتے ہوئے ان حروف کو رنگ دیتا ہے جن پر تجوید کا کوئی قاعدہ لاگو ہوتا ہے۔"
                                : "رنگوں کے لیے انڈو پاک یا مدینہ مصحف کا فونٹ چاہیے۔ آپ کے موجودہ فونٹ میں رنگ نہیں آتے۔")
            }
            Section {
                Picker("Colour Profile", selection: $stored) {
                    ForEach(TajweedProfile.allCases) { Text($0.title).tag($0.rawValue) }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
            } header: {
                Text("Colour Profile")
            }
            .disabled(!on)
            Section {
                ForEach(TajweedColour.allCases) { colour in
                    row(colour).opacity(on ? 1 : 0.4)
                }
            } header: {
                Text("Colours")
            } footer: {
                ExplanationText("The colours take each ayah as read in one breath, stopping only at its end. If you stop earlier, the last word changes. Printed mushafs may use other colours. Learn the rules with a teacher.",
                                urdu: "رنگ یہ مان کر دیے گئے ہیں کہ ہر آیت ایک سانس میں پڑھی جائے اور صرف آخر میں وقف ہو۔ پہلے وقف کریں تو آخری لفظ کا قاعدہ بدل جاتا ہے۔ چھپے ہوئے مصاحف کے رنگ مختلف ہو سکتے ہیں۔ قواعد استاد سے سیکھیں۔")
            }
            .disabled(!on)
        }
        .dauraScreen()
        .navigationTitle("Tajweed Colours")
        .navigationBarTitleDisplayMode(.inline)
        .task { await TajweedLetters.shared.load() }
    }

    private func row(_ colour: TajweedColour) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 8) {
                    Circle().fill(colour.color(in: profile)).frame(width: 12, height: 12)
                    ArabicRuleTitle(colour.arabic)
                }
                if !inUrdu { Text(colour.title).font(.subheadline.weight(.medium)) }
                ExplanationText(colour.about, urdu: colour.aboutUrdu).font(.footnote).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 0)
            if let word = TajweedLetters.shared.coloured(colour.example, face: covered ? face : .indopak, size: 26,
                                                             look: TajweedLook(profile: profile, shown: [colour])) {
                Text(word)
                    .font((covered ? face : .indopak).font(size: 26))
                    .fixedSize()
                    .accessibilityHidden(true)
            }
        }
        .explained(inUrdu: inUrdu)
    }
}

/// A rule's name in Arabic, whichever language it is explained in.
private struct ArabicRuleTitle: View {
    let name: String
    init(_ name: String) { self.name = name }

    var body: some View {
        Text(name).font(.title3.weight(.semibold)).typesettingLanguage(.init(languageCode: .arabic))
    }
}

/// The rules in one ayah, each with the words it is in.
struct TajweedAyahSheet: View {
    struct Ayah: Identifiable {
        let title: String
        let words: Range<Int>
        var id: Int { words.lowerBound }
    }

    let ayah: Ayah
    let face: ArabicFont
    let look: TajweedLook
    @Environment(\.dismiss) private var dismiss
    @ExplainsInUrdu private var inUrdu

    private struct Found: Identifiable {
        let rule: TajweedRule
        var words: [Int]
        var id: Character { rule.rawValue }
    }

    /// In the order the ayah meets them.
    private var found: [Found] {
        var found: [Found] = []
        for id in ayah.words {
            for run in TajweedLetters.shared.word(id, face: face)?.runs ?? [] where look.colour(of: run.rule) != nil {
                if let at = found.firstIndex(where: { $0.rule == run.rule }) {
                    if found[at].words.last != id { found[at].words.append(id) }
                } else {
                    found.append(Found(rule: run.rule, words: [id]))
                }
            }
        }
        // Heavy letters are in most words, so they come later. Silent letters last: they are not something to do.
        func place(_ rule: TajweedRule) -> Int {
            switch rule {
            case .silent: 2
            case .heavy, .heavyRa, .heavyLam: 1
            default: 0
            }
        }
        return (0...2).flatMap { at in found.filter { place($0.rule) == at } }
    }

    var body: some View {
        NavigationStack {
            List(found) { item in
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 8) {
                        Circle().fill(item.rule.colour.color(in: look.profile)).frame(width: 12, height: 12)
                        if !inUrdu { Text(item.rule.title).font(.body.weight(.semibold)) }
                        ArabicRuleTitle(item.rule.arabic).foregroundStyle(inUrdu ? Palette.ink : Palette.green)
                    }
                    Text(words(item))
                        .font(face.font(size: 26))
                        .lineSpacing(8)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .environment(\.layoutDirection, .rightToLeft)
                    ExplanationText(item.rule.meaning, urdu: item.rule.urdu.meaning).font(.footnote).foregroundStyle(Palette.muted)
                    ExplanationText(item.rule.tip, urdu: item.rule.urdu.tip).font(.footnote)
                }
                .explained(inUrdu: inUrdu)
                .padding(.vertical, 4)
            }
            .overlay {
                if found.isEmpty {
                    ContentUnavailableView("No coloured letters", systemImage: "paintpalette",
                                           description: Text("No rule with a colour is in this ayah."))
                }
            }
            .dauraScreen()
            .navigationTitle(ayah.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .tint(Palette.green)
        .presentationDetents([.medium, .large])
    }

    /// The rule's words, with only this rule's colour.
    private func words(_ item: Found) -> AttributedString {
        var line = AttributedString()
        for id in item.words {
            guard let word = TajweedLetters.shared.coloured(id, face: face, size: 26, look: look.only(item.rule.colour)) else { continue }
            if !line.characters.isEmpty { line += AttributedString("   ") }
            line += word
        }
        return line
    }
}
