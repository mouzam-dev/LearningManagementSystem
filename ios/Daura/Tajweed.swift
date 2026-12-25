import ReciteEngine
import SwiftUI

// MARK: - Modes

/// How closely a recitation is checked. Tajweed tips never make a word wrong.
enum CheckMode: String, CaseIterable {
    case basic, tajweed

    var title: String {
        switch self {
        case .basic: "Basic"
        case .tajweed: "Tajweed"
        }
    }

    var about: String {
        switch self {
        case .basic: "Checks the words, letters and vowels."
        case .tajweed: "Also gives tips on tajweed. Tips do not lower the score."
        }
    }
}

/// What the student chose to have checked: a mode for each practice, and the rules of tajweed for both.
struct Checking {
    enum Practice {
        case nazra, hifz
        var key: String { self == .nazra ? "check.nazra" : "check.hifz" }
    }

    static let offKey = "check.tajweed.off"

    let mode: CheckMode
    let off: Set<String>

    init(_ practice: Practice) {
        mode = CheckMode(rawValue: UserDefaults.standard.string(forKey: practice.key) ?? "") ?? .basic
        off = Self.rules(UserDefaults.standard.string(forKey: Self.offKey) ?? "")
    }

    /// For a lesson, whose mode is part of the lesson.
    init(mode: CheckMode) {
        self.mode = mode
        off = Self.rules(UserDefaults.standard.string(forKey: Self.offKey) ?? "")
    }

    static func rules(_ saved: String) -> Set<String> { Set(saved.split(separator: ",").map(String.init)) }

    /// The word as this student should see it: a tip counts only in Tajweed, and only for the rules left on.
    func judge(_ word: Follower.Word) -> Follower.Word {
        guard word.level == .tip else { return word }
        var word = word
        let kept = zip(word.notes, word.rules).filter { mode == .tajweed && !off.contains($1.rawValue) }
        word.notes = kept.map(\.0)
        word.rules = kept.map(\.1)
        if kept.isEmpty { word.level = .ok }
        return word
    }
}

extension Follower.Level {
    /// Tajweed tips are for polish: the word itself was right.
    var isCorrect: Bool { self == .ok || self == .tip }

    var color: Color {
        switch self {
        case .ok: Palette.green
        case .tip: Palette.tip
        case .maybe: Palette.goldDeep
        case .likely: .red
        }
    }

    var title: String {
        switch self {
        case .ok: "Correct"
        case .tip: "Correct, with a tajweed tip"
        case .maybe: "Can be improved"
        case .likely: "Mistake or missed"
        }
    }
}

// MARK: - The rules, explained

extension Rule {
    var title: String {
        switch self {
        case .word: "Word"
        case .letter: "Letter"
        case .vowel: "Vowel"
        case .shadda: "Shadda"
        case .maddNatural: "Natural Madd"
        case .maddSeparated: "Madd Munfasil"
        case .maddJoined: "Madd Muttasil"
        case .maddNecessary: "Madd Lazim"
        case .maddAtStop: "Madd ʿArid"
        case .maddSoft: "Madd Lin"
        case .maddBadal: "Madd Badal"
        case .maddEven: "Even Madd"
        case .maddExtra: "Extra Madd"
        case .ghunnah: "Ghunnah"
        case .qalqalah: "Qalqalah"
        case .ikhfa: "Ikhfa"
        case .iqlab: "Iqlab"
        case .idghamGhunnah: "Idgham with Ghunnah"
        case .idgham: "Idgham without Ghunnah"
        }
    }

    var arabic: String {
        switch self {
        case .word: "كلمة"
        case .letter: "حرف"
        case .vowel: "حركة"
        case .shadda: "شدّة"
        case .maddNatural: "مدّ طبيعي"
        case .maddSeparated: "مدّ منفصل"
        case .maddJoined: "مدّ متّصل"
        case .maddNecessary: "مدّ لازم"
        case .maddAtStop: "مدّ عارض للسكون"
        case .maddSoft: "مدّ لين"
        case .maddBadal: "مدّ بدل"
        case .maddEven: "تسوية المدود"
        case .maddExtra: "مدّ زائد"
        case .ghunnah: "غنّة"
        case .qalqalah: "قلقلة"
        case .ikhfa: "إخفاء"
        case .iqlab: "إقلاب"
        case .idghamGhunnah: "إدغام بغنّة"
        case .idgham: "إدغام بلا غنّة"
        }
    }

    /// When the rule applies.
    var meaning: String {
        switch self {
        case .word: "The word was left out or not heard."
        case .letter: "A letter did not sound right, or one was dropped or added."
        case .vowel: "A short vowel (fatha, kasra or damma) did not sound right."
        case .shadda: "A letter with a shadda is said twice, joined together."
        case .maddNatural: "A long vowel with no hamza or sukun after it."
        case .maddSeparated: "A long vowel ends a word and the next word begins with a hamza."
        case .maddJoined: "A long vowel with a hamza after it in the same word."
        case .maddNecessary: "A long vowel before a letter that always has a sukun or shadda."
        case .maddAtStop: "A long vowel before the last letter, when you stop on the word."
        case .maddSoft: "A وْ or يْ after a fatha, before the last letter when you stop."
        case .maddBadal: "A long vowel straight after a hamza."
        case .maddEven: "Every madd of the same kind is held equally long in one recitation."
        case .maddExtra: "A short vowel was stretched where there is no madd."
        case .ghunnah: "The nasal sound of نّ and مّ."
        case .qalqalah: "The letters ق ط ب ج د bounce lightly when they have a sukun."
        case .ikhfa: "A نْ or tanwin before one of 15 letters is hidden, between clear and merged."
        case .iqlab: "A نْ or tanwin before ب turns into a hidden م."
        case .idghamGhunnah: "A نْ or tanwin merges into ي ن م و with a nasal sound."
        case .idgham: "A نْ or tanwin merges into ل or ر with no nasal sound."
        }
    }

    /// What to do about it.
    var tip: String {
        switch self {
        case .word: "Listen to the word, then recite the ayah again without a gap."
        case .letter: "Listen to the word and copy where each letter comes from."
        case .vowel: "Listen for the vowel, then say the word slowly."
        case .shadda: "Rest on the letter for a moment before you go on."
        case .maddNatural: "Hold it for 2 counts, no more and no less."
        case .maddSeparated: "Hold it for 4 or 5 counts. Some ways of reciting use 2."
        case .maddJoined: "Hold it for 4 or 5 counts, never as short as 2."
        case .maddNecessary: "Hold it for a full 6 counts."
        case .maddAtStop: "Hold it for 2, 4 or 6 counts, and keep to one of them."
        case .maddSoft: "Hold it softly for 2, 4 or 6 counts when you stop."
        case .maddBadal: "Hold it for 2 counts, like a natural madd."
        case .maddEven: "Pick one length for this kind of madd and keep it to the end."
        case .maddExtra: "Keep the vowel short and go straight to the next letter."
        case .ghunnah: "Hold the sound in your nose for 2 counts."
        case .qalqalah: "Let the letter bounce, without adding a vowel."
        case .ikhfa: "Keep your tongue off the ن and hold the sound in your nose for 2 counts."
        case .iqlab: "Close your lips lightly and hold the sound in your nose for 2 counts."
        case .idghamGhunnah: "Do not say the ن. Go into the next letter and hold it in your nose for 2 counts."
        case .idgham: "Do not say the ن. Go straight into the ل or ر."
        }
    }

    /// Checked in both modes; the others only in Tajweed.
    static let basic: [Rule] = [.word, .letter, .vowel, .shadda]

    /// What is checked, for the rules that are always on.
    var checked: String {
        switch self {
        case .word: "Every word is recited, and in order."
        case .letter: "Each letter sounds right, with none dropped or added."
        case .vowel: "Fatha, kasra, damma and sukun."
        case .shadda: "The letter with a shadda is doubled."
        default: meaning
        }
    }

    static let groups: [(title: String, arabic: String, rules: [Rule])] = [
        ("Madd", "مدّ", tajweed.filter { $0.rawValue.hasPrefix("madd") }),
        ("Nun, Mim and Tanwin", "نون وميم وتنوين", [.ghunnah, .ikhfa, .iqlab, .idghamGhunnah, .idgham]),
        ("Letters", "حروف", [.qalqalah]),
    ]
}

/// A rule's name in Arabic, with the English before it unless rules are explained in Urdu.
struct RuleName: View {
    let rule: Rule
    var size: CGFloat = 16
    @ExplainsInUrdu private var inUrdu

    var body: some View {
        HStack(spacing: 8) {
            if !inUrdu { Text(rule.title).font(.system(size: size, weight: .semibold)) }
            Text(rule.arabic)
                .font(.system(size: inUrdu ? size + 3 : size + 1, weight: inUrdu ? .semibold : .medium))
                .typesettingLanguage(.init(languageCode: .arabic))
                .foregroundStyle(inUrdu ? Palette.ink : Palette.green)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
    }
}

// MARK: - Choosing

/// The mode, among a practice's settings.
struct CheckModeRow: View {
    let practice: Checking.Practice
    /// Before the rules cover the screen.
    var opening: () -> Void = {}
    @AppStorage private var mode: CheckMode
    @AppStorage(Checking.offKey) private var off = ""
    @State private var showRules = false

    init(_ practice: Checking.Practice, opening: @escaping () -> Void = {}) {
        self.practice = practice
        self.opening = opening
        _mode = AppStorage(wrappedValue: .basic, practice.key)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Mode").font(.subheadline).frame(width: 64, alignment: .leading)
                Picker("Mode", selection: $mode) {
                    ForEach(CheckMode.allCases, id: \.self) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
            }
            ExplanationText(mode.about, urdu: mode.aboutUrdu)
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .fixedSize(horizontal: false, vertical: true)
            if mode == .tajweed {
                Button {
                    opening()
                    showRules = true
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "slider.horizontal.3")
                        Text("Tajweed Rules")
                        Spacer(minLength: 8)
                        Text(count).foregroundStyle(Palette.muted).monospacedDigit()
                        Image(systemName: "chevron.right").font(.caption.weight(.semibold)).foregroundStyle(Color(uiColor: .tertiaryLabel))
                    }
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Palette.green)
                    .frame(minHeight: 32)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .sheet(isPresented: $showRules) {
            NavigationStack {
                TajweedRulesView(modes: false)
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showRules = false } } }
            }
            .tint(Palette.green)
        }
    }

    private var count: String {
        let on = Rule.tajweed.count - Checking.rules(off).count
        return on == Rule.tajweed.count ? "All on" : "\(on) of \(Rule.tajweed.count) on"
    }
}

/// The modes, and a switch for every rule of tajweed the checker listens for.
struct TajweedRulesView: View {
    /// With the mode of each practice, as in Settings.
    var modes = true
    @ExplainsInUrdu private var inUrdu
    @AppStorage(Checking.Practice.nazra.key) private var nazra = CheckMode.basic
    @AppStorage(Checking.Practice.hifz.key) private var hifz = CheckMode.basic
    @AppStorage(Checking.offKey) private var saved = ""

    private var off: Set<String> { Checking.rules(saved) }

    var body: some View {
        Form {
            if modes {
                Section {
                    mode("Nazra Quran", $nazra)
                    mode("Practice Hifz", $hifz)
                } header: {
                    Text("Mode")
                } footer: {
                    ExplanationText("Choose what is checked when you recite. Tajweed includes everything in Basic.",
                                    urdu: "منتخب کریں کہ تلاوت میں کیا جانچا جائے۔ تجوید میں بنیادی جانچ بھی شامل ہے۔")
                }
                Section {
                    ForEach(Rule.basic, id: \.self) { rule in
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                RuleName(rule: rule)
                                ExplanationText(rule.checked, urdu: rule.checkedUrdu).font(.footnote).foregroundStyle(Palette.muted)
                            }
                            .explained(inUrdu: inUrdu)
                            Spacer(minLength: 8)
                            Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(Palette.green)
                        }
                        .accessibilityElement(children: .combine)
                    }
                } header: {
                    Text("Basic Rules")
                } footer: {
                    ExplanationText("Always checked, in both modes. These make up the score.",
                                    urdu: "یہ دونوں طریقوں میں ہمیشہ جانچے جاتے ہیں، اور نمبر انہی سے بنتے ہیں۔")
                }
            }
            Section {
                Button(off.isEmpty ? "Turn All Rules Off" : "Turn All Rules On") {
                    withAnimation { saved = off.isEmpty ? Rule.tajweed.map(\.rawValue).joined(separator: ",") : "" }
                }
            } header: {
                if modes { Text("Tajweed Rules") }
            } footer: {
                ExplanationText("Checked in Tajweed mode only. They give tips and do not lower the score. Tips can be wrong, so ask your teacher when you are unsure.",
                                urdu: "یہ صرف تجوید کے طریقے میں جانچے جاتے ہیں۔ ان سے مشورے ملتے ہیں، نمبر کم نہیں ہوتے۔ مشورے غلط بھی ہو سکتے ہیں، اس لیے شک ہو تو اپنے استاد سے پوچھیں۔")
            }
            ForEach(Rule.groups, id: \.title) { group in
                Section {
                    ForEach(group.rules, id: \.self) { rule in
                        Toggle(isOn: on(rule)) {
                            VStack(alignment: .leading, spacing: 3) {
                                RuleName(rule: rule)
                                ExplanationText(rule.meaning, urdu: rule.urdu.meaning).font(.footnote).foregroundStyle(Palette.muted)
                            }
                            .explained(inUrdu: inUrdu)
                        }
                        .tint(Palette.green)
                    }
                } header: {
                    HStack(spacing: 8) {
                        Text(group.title)
                        Text(group.arabic).typesettingLanguage(.init(languageCode: .arabic))
                    }
                }
            }
        }
        .dauraScreen()
        .navigationTitle(modes ? "Recitation Checking" : "Tajweed Rules")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func mode(_ title: String, _ value: Binding<CheckMode>) -> some View {
        Picker(title, selection: value) {
            ForEach(CheckMode.allCases, id: \.self) { Text($0.title).tag($0) }
        }
    }

    private func on(_ rule: Rule) -> Binding<Bool> {
        Binding {
            !off.contains(rule.rawValue)
        } set: { on in
            var next = off
            if on { next.remove(rule.rawValue) } else { next.insert(rule.rawValue) }
            saved = Rule.tajweed.map(\.rawValue).filter(next.contains).joined(separator: ",")
        }
    }
}

/// What the colours of the words mean.
struct MarkLegend: View {
    let mode: CheckMode
    var mistake = "Mistake or missed"

    private var items: [(String, Color)] {
        [("Correct", Palette.green)] + (mode == .tajweed ? [("Tajweed tip", Palette.tip)] : [])
            + [("Can be improved", Palette.goldDeep), (mistake, .red)]
    }

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 14) { ForEach(items, id: \.0) { item($0) } }
            Grid(alignment: .leading, horizontalSpacing: 18, verticalSpacing: 6) {
                ForEach(Array(stride(from: 0, to: items.count, by: 2)), id: \.self) { row in
                    GridRow { ForEach(items[row..<min(row + 2, items.count)], id: \.0) { item($0) } }
                }
            }
        }
        .font(.caption)
        .foregroundStyle(Palette.muted)
        .accessibilityElement(children: .combine)
    }

    private func item(_ item: (String, Color)) -> some View {
        HStack(spacing: 5) {
            Circle().fill(item.1).frame(width: 8, height: 8)
            Text(item.0).lineLimit(1)
        }
    }
}

// MARK: - Help

/// Why a word was marked, and what to do about it.
struct WordHelp: View {
    let word: Follower.Word
    @ExplainsInUrdu private var inUrdu

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(rules, id: \.rule) { item in
                VStack(alignment: .leading, spacing: 4) {
                    RuleName(rule: item.rule)
                    if let heard = item.heard { ExplanationText(heard.english, urdu: heard.urdu).font(.footnote.weight(.medium)).foregroundStyle(word.level.color) }
                    ExplanationText(item.rule.meaning, urdu: item.rule.urdu.meaning).font(.footnote).foregroundStyle(Palette.muted)
                    Label { ExplanationText(item.rule.tip, urdu: item.rule.urdu.tip) } icon: { Image(systemName: "lightbulb.fill") }.font(.footnote).foregroundStyle(Palette.ink)
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            if word.level == .tip {
                ExplanationText("Tips can be wrong. Ask your teacher when you are unsure.", urdu: "مشورے غلط بھی ہو سکتے ہیں۔ شک ہو تو اپنے استاد سے پوچھیں۔").font(.caption2).foregroundStyle(Palette.muted)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .explained(inUrdu: inUrdu)
        .card(padding: 14)
    }

    /// Each rule once, with what was heard where the checker can say it in plain words.
    private var rules: [(rule: Rule, heard: (english: String, urdu: String)?)] {
        var seen: Set<Rule> = []
        return zip(word.rules, word.notes).filter { seen.insert($0.0).inserted }.map { rule, note in
            if note.contains("dropped") { return (rule, ("The vowel was not lengthened", "مد کے حرف کو کھینچا نہیں گیا")) }
            guard rule.rawValue.hasPrefix("madd"), let counts = note.range(of: #"\d+ counts instead of \d+ counts"#, options: .regularExpression) else { return (rule, nil) }
            let numbers = note[counts].split(separator: " ")
            return (rule, ("Held for about \(numbers[0]) \(numbers[0] == "1" ? "count" : "counts") instead of \(numbers[4])",
                           "تقریباً \(numbers[0]) \(numbers[0] == "1" ? "حرکت" : "حرکات") کے برابر کھینچا گیا، \(numbers[4]) ہونی چاہییں"))
        }
    }
}
