import Foundation

// Checking everyday Arabic, such as a line of a dialogue, with the model that was made for recitation. The words need their
// vowel signs. It is lenient where people speak differently: endings may be dropped, lengths do not count, and a word may
// run into the next one.

/// How a word of a line was said.
public enum SaidWord: String, Sendable { case right, doubtful, wrong }

enum Talk {
    private static let marks = Set("\u{064B}\u{064C}\u{064D}\u{064E}\u{064F}\u{0650}\u{0651}\u{0652}\u{0670}\u{0653}".unicodeScalars)
    private static let sun = Set("تثدذرزسشصضطظلن".unicodeScalars)

    /// The ways a word may sound, or none if there is nothing to say in it (a dash, a number).
    static func forms(_ word: String) -> [[Sound]] {
        var letters: [(letter: Unicode.Scalar, signs: Set<Unicode.Scalar>)] = []
        for scalar in word.precomposedStringWithCanonicalMapping.unicodeScalars {
            if marks.contains(scalar) {
                if !letters.isEmpty { letters[letters.count - 1].signs.insert(scalar) }
            } else if ("\u{0621}"..."\u{064A}").contains(scalar) && scalar != "\u{0640}" || scalar == "\u{0671}" {
                letters.append((scalar, []))
            }
        }
        guard !letters.isEmpty else { return [] }

        // Allah is written without its long vowel.
        let plain = letters.map(\.letter)
        if plain.count >= 3, plain.suffix(3) == ["ل", "ل", "ه"] {
            letters[letters.count - 3].signs = [letters.count == 3 ? "\u{0650}" : "\u{0652}"] // لله and الله
            letters[letters.count - 2].signs = ["\u{064E}"]
            letters.insert(("ا", []), at: letters.count - 1)
        }

        // The article, also after a one-letter word: وَال، بِال، كَال، فَال. After لِ its alif is not written.
        var start = 0, drops = Set<Int>()
        if letters.count > 3, "وبكف".unicodeScalars.contains(plain[0]), isAlif(plain[1]), letters[1].signs.isEmpty { drops.insert(1) }
        let article = letters.count > 2 && isAlif(plain[0]) && plain[1] == "ل" && letters[0].signs.isEmpty ? 0 : drops.contains(1) && plain[2] == "ل" ? 1 : nil
        if let article, article + 2 < letters.count, letters[article + 2].signs.contains("\u{0651}"), sun.contains(plain[article + 2]) { drops.insert(article + 1) }

        // A word beginning with a bare alif has a vowel only after a pause.
        var openings: [String] = [""]
        if isAlif(plain[0]) {
            start = 1
            if article == 0 {
                openings = ["", "ءَ"]
            } else if let sign = letters[0].signs.first(where: { "\u{064E}\u{064F}\u{0650}".unicodeScalars.contains($0) }) {
                openings = ["", "ء" + String(sign)]
            } else {
                let isU = letters.count > 2 && letters[2].signs.contains("\u{064F}")
                openings = ["", isU ? "ءُ" : "ءِ"]
            }
        }

        var body = "", endings: [String] = [""]
        for i in start..<letters.count where !drops.contains(i) {
            let (letter, signs) = letters[i], isLast = i == letters.count - 1
            let before = i > 0 ? letters[i - 1] : nil
            func sign(_ x: Unicode.Scalar) -> Bool { signs.contains(x) }
            let bare = signs.isEmpty
            // The vowel a long letter needs before it, where it is not written.
            func long(_ vowel: String, _ letter: String) {
                if !body.hasSuffix(vowel) { body += vowel }
                body += letter
            }
            // Between vowels و and ي are letters: الرِّياض, الآيات. Not before an alif that is only written: ذَهَبوا.
            let after = i + 1 < letters.count ? letters[i + 1] : nil
            let isLetter = after.map { (isAlif($0.letter) || $0.letter == "ى" || $0.letter == "ة") && !(letter == "و" && i + 2 == letters.count && $0.letter == "ا") } == true
                || before.map { "اآى\u{0671}".unicodeScalars.contains($0.letter) } == true
            let hasVowel = !(before?.signs.isDisjoint(with: ["\u{064E}", "\u{064F}", "\u{0650}"]) ?? true)
            switch letter {
            case "ا", "ى":
                // After -an an alif is only written; after و at the end it is silent.
                if before?.signs.contains("\u{064B}") == true || sign("\u{064B}") {
                    if sign("\u{064B}") { endings = ["َن", "َا", "َ"] }
                    continue
                }
                if isLast, letter == "ا", before?.letter == "و", before?.signs.isEmpty == true || before?.signs.contains("\u{0652}") == true { continue }
                long("َ", "ا")
                continue
            case "آ":
                body += "ءَا"
                continue
            case "و" where bare && !isLetter && i > 0 && (!hasVowel && before?.signs.contains("\u{0652}") != true || before?.signs.contains("\u{064F}") == true):
                long("ُ", "\u{06E5}")
                continue
            case "ي" where bare && !isLetter && i > 0 && (!hasVowel && before?.signs.contains("\u{0652}") != true || before?.signs.contains("\u{0650}") == true):
                long("ِ", "\u{06E6}")
                continue
            case "ة":
                if !body.hasSuffix("َ"), !body.hasSuffix("ا") { body += "َ" }
                endings = ["ه", "", "ت"] + (sign("\u{064B}") ? ["تَن"] : sign("\u{064C}") ? ["تُن"] : sign("\u{064D}") ? ["تِن"]
                    : sign("\u{064E}") ? ["تَ"] : sign("\u{064F}") ? ["تُ"] : sign("\u{0650}") ? ["تِ"] : [])
                continue
            case "أ", "إ", "ؤ", "ئ", "ء": body += "ء"
            default: body.unicodeScalars.append(letter)
            }
            if letter == "إ", !sign("\u{0650}") { body += "ِ" }
            if sign("\u{0670}") { body += "َا"; continue }
            for (mark, vowel) in [("\u{064E}", "َ"), ("\u{064F}", "ُ"), ("\u{0650}", "ِ")] as [(Unicode.Scalar, String)] where sign(mark) {
                if isLast { endings = [vowel, ""] } else { body += vowel }
            }
            for (mark, vowel) in [("\u{064B}", "َ"), ("\u{064C}", "ُ"), ("\u{064D}", "ِ")] as [(Unicode.Scalar, String)] where sign(mark) {
                endings = [vowel + "ن", vowel, ""] + (mark == "\u{064B}" ? ["َا"] : [])
            }
        }
        var forms: [[Sound]] = []
        for opening in openings { for ending in endings {
            let form = brief(Alphabet.sounds(opening + body + ending))
            if !form.isEmpty, !forms.contains(form) { forms.append(form) }
        } }
        return forms
    }

    private static func isAlif(_ letter: Unicode.Scalar) -> Bool { letter == "ا" || letter == "\u{0671}" }

    // MARK: Comparing

    /// What the model marks for tajweed is an ordinary letter here.
    static func simple(_ heard: [Sound]) -> [Sound] { brief(heard.compactMap(plain)) }

    private static func plain(_ sound: Sound) -> Sound? {
        sound == Alphabet.qalqalah ? nil : sound == Alphabet.ikhfa ? Alphabet.nun : sound == Alphabet.iqlab ? Alphabet.one("م") : sound
    }

    /// The same, with when each was heard first and last.
    static func timed(_ heard: Heard) -> [(sound: Sound, first: Double, last: Double)] {
        var out: [(sound: Sound, first: Double, last: Double)] = []
        for (sound, time) in zip(heard.sounds, heard.times) {
            guard let sound = plain(sound) else { continue }
            if out.last?.sound == sound { out[out.count - 1].last = time } else { out.append((sound, time, time)) }
        }
        return out
    }

    private static let near: [Set<Sound>] = ["سصث", "تط", "دض", "ذظز", "هح", "قك", "ءع", "نم", "حخ", "غخ", "ضظ"].map { Set(Alphabet.sounds($0)) }
    private static let weak: Set<Sound> = Alphabet.long.union(Alphabet.vowels)

    /// How much one sound counts when it is left out or added: a vowel less than a letter, and a length hardly at all.
    private static let weight: [Float] = (0...Ear.labels).map { index in
        let sound = Sound(index)
        return Alphabet.long.contains(sound) ? 0.25 : Alphabet.vowels.contains(sound) ? 0.5
            : [Alphabet.nun, Alphabet.one("ء"), Alphabet.one("ه")].contains(sound) ? 0.7 : 1
    }
    private static let swap: [[Float]] = (0...Ear.labels).map { x in
        (0...Ear.labels).map { y in
            let a = Sound(x), b = Sound(y)
            if a == b { return 0 }
            if weak.contains(a), weak.contains(b) { return 0.5 }
            if weak.contains(a) != weak.contains(b) { return 1.2 }
            return near.contains { $0.contains(a) && $0.contains(b) } ? 0.6 : 1
        }
    }

    /// How far each word is from what was heard, from 0; nil for a word with nothing to say.
    static func distances(_ words: [String], _ heard: [Sound]) -> [Float?] { compare(words, heard, whole: true).distances }

    /// The same while the line is still being said: only for its first words, as many as fit what was heard so far, and how
    /// many those are.
    static func follow(_ words: [String], _ heard: [Sound]) -> (said: Int, distances: [Float?]) {
        let all = compare(words, heard, whole: false)
        return (all.said, all.distances)
    }

    /// Which of the sounds heard belong to each word; nil for a word that was not heard.
    static func spans(_ words: [String], _ heard: [Sound]) -> [Range<Int>?] { compare(words, heard, whole: true).spans }

    private static func compare(_ words: [String], _ heard: [Sound], whole: Bool) -> (said: Int, distances: [Float?], spans: [Range<Int>?]) {
        let forms = words.map(forms), n = heard.count
        let spoken = forms.indices.filter { !forms[$0].isEmpty }
        // Sounds before the first word and after the last one cost little: a cough, or a word said again.
        var cost = (0...n).map { Float($0) * 0.3 }
        var from: [[Int]] = [], price: [[Float]] = []
        // How well the words so far fit all that was heard, and where the last of them ends.
        func rest(_ cost: [Float]) -> (cost: Float, end: Int) {
            // While the line is being said, sounds after the last word are more likely the next word than a cough.
            let extra: Float = whole ? 0.3 : 0.6
            let end = (0...n).min { cost[$0] + Float(n - $0) * extra < cost[$1] + Float(n - $1) * extra } ?? n
            return (cost[end] + Float(n - end) * extra, end)
        }
        var best = (count: 0, cost: rest(cost).cost, end: 0)
        for index in spoken {
            var next = [Float](repeating: .infinity, count: n + 1), start = [Int](repeating: 0, count: n + 1), own = next
            for form in forms[index] {
                let reach = form.count * 2 + 6
                for i in 0...n where cost[i] < .infinity {
                    let width = min(n - i, reach)
                    var row = [Float](repeating: 0, count: width + 1)
                    if width > 0 { for j in 1...width { row[j] = row[j - 1] + weight[Int(heard[i + j - 1])] } }
                    for sound in form {
                        var corner = row[0]
                        row[0] += weight[Int(sound)]
                        if width > 0 { for j in 1...width {
                            let above = row[j], other = heard[i + j - 1]
                            row[j] = min(corner + swap[Int(sound)][Int(other)], above + weight[Int(sound)], row[j - 1] + weight[Int(other)])
                            corner = above
                        } }
                    }
                    for j in 0...width where cost[i] + row[j] < next[i + j] { (next[i + j], start[i + j], own[i + j]) = (cost[i] + row[j], i, row[j]) }
                }
            }
            from.append(start)
            price.append(own)
            cost = next
            let fit = rest(cost)
            if whole || fit.cost < best.cost { best = (from.count, fit.cost, fit.end) }
        }
        var out = [Float?](repeating: nil, count: words.count), spans = [Range<Int>?](repeating: nil, count: words.count)
        var end = best.end
        for (k, index) in spoken.prefix(best.count).enumerated().reversed() {
            let size = forms[index].map { $0.reduce(Float(0)) { $0 + weight[Int($1)] } }.min() ?? 1
            out[index] = price[k][end] / max(2.2, size)
            if from[k][end] < end { spans[index] = from[k][end]..<end }
            end = from[k][end]
        }
        // A dash or a number after a word is passed with it.
        let said = best.count == spoken.count ? words.count : spoken[best.count]
        return (best.count == 0 ? 0 : said, out, spans)
    }
}

/// How far someone is with their line, while they say it.
public struct LineProgress: Equatable, Sendable {
    /// Words said so far. The one after them is being said, or comes next.
    public var said = 0
    /// How each word was said; nil for those still to come.
    public var marks: [SaidWord?] = []
    public init() {}
}

extension Listening {
    /// How each word of a line was said; nil for one with nothing to say. All nil when nothing was heard.
    public func judge(_ words: [String]) -> [SaidWord?] {
        let sounds = Talk.simple(heard.sounds)
        guard !sounds.isEmpty else { return words.map { _ in nil } }
        return Talk.distances(words, sounds).map(Talk.mark)
    }
}

extension Listening {
    /// Where each word of a line is in the 16 kHz sound of `count` samples that was listened to, to hear it by itself; nil for
    /// one that was not heard. Words run into each other, so each gets a little of its neighbours.
    ///
    /// Measured on 1,483 words of the course's own clips that were right in their line: by themselves the model finds 75%
    /// right, 16% doubtful and 7% wrong, mostly very short ones, and 4% bring more than one sound of a neighbour. Parting them
    /// where it is quietest was no better.
    public func parts(_ words: [String], count: Int) -> [Range<Int>?] {
        let heard = Talk.timed(heard), rate = Double(Ear.rate)
        // The model hears a sound near its beginning, so a word ends closer to the next one.
        func between(_ a: Double, _ b: Double) -> Double { a + (b - a) * 0.7 }
        return Talk.spans(words, heard.map(\.sound)).map { span in
            guard let span else { return nil }
            var from = heard[span.lowerBound].first, to = heard[span.upperBound - 1].last
            from = span.lowerBound > 0 ? max(from - 0.3, between(heard[span.lowerBound - 1].last, from) - 0.03) : from - 0.3
            to = span.upperBound < heard.count ? min(to + 0.4, between(to, heard[span.upperBound].first) + 0.03) : to + 0.4
            let start = max(0, Int(from * rate)), end = min(count, Int(to * rate))
            return end - start > 800 ? start..<end : nil
        }
    }
}

extension Talk {
    static func mark(_ distance: Float?) -> SaidWord? {
        distance.map { $0 <= right ? .right : $0 <= doubtful ? .doubtful : .wrong }
    }

    /// Measured on the course's own clips, 8,053 words of 1,131 lines: of words said as written 94% are right, 5% doubtful and
    /// 1% wrong (85%, 11% and 4% with loud noise); of words swapped for another 1%, 7% and 92%; of words left out 1% are right.
    /// Those are computer voices: learners' voices were not measured.
    static let right: Float = 0.4, doubtful: Float = 0.6
}
