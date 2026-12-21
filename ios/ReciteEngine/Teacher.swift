import Foundation

/// A remark on one word.
struct Remark {
    var clear: Bool       // a wrong letter, vowel or word; otherwise a fine point of tajweed
    var isWord = false    // the whole word was not heard
    var place: Int        // in the expected sounds
    var rule: Rule
    var text: String
}

/// Compares what was heard with what was expected, the way a teacher would. From the model's own imam.py (Hafs).
enum Teacher {
    static let onset = 3               // sounds at the start of a breath that are not judged: often clipped
    private static let unsureBelow: Float = 0.3

    /// place[i]: where in the heard sounds the expected sound i is.
    static func places(_ ref: [Sound], _ heard: [Sound], _ changes: [Change]) -> [Int] {
        var b = [Int](repeating: 0, count: ref.count + 1)
        for c in changes {
            for k in c.a.lowerBound...c.a.upperBound {
                b[k] = c.b.lowerBound + (c.a.isEmpty ? 0
                    : Int((Double((k - c.a.lowerBound) * c.b.count) / Double(c.a.count)).rounded(.toNearestOrEven)))
            }
        }
        b[ref.count] = heard.count
        return b
    }

    /// The run of a sound within heard[a..<b], grown over its neighbours.
    private static func run(_ heard: [Sound], _ a: Int, _ b: Int, _ sound: Sound) -> (n: Int, s: Int, e: Int) {
        guard a < min(b, heard.count), let k = (a..<min(b, heard.count)).first(where: { heard[$0] == sound }) else { return (0, a, a) }
        var s = k, e = k
        while s > 0, heard[s - 1] == sound { s -= 1 }
        while e < heard.count, heard[e] == sound { e += 1 }
        return (e - s, s, e)
    }

    /// Seconds a long vowel was held, its short vowel included.
    private static func held(_ h: Heard, _ s: Int, _ e: Int) -> Double {
        let from = s > 0 && Alphabet.vowels.contains(h.sounds[s - 1]) ? h.times[s - 1] : h.times[s]
        return max(0, h.times[min(e, h.times.count - 1)] - from)
    }

    /// Seconds per count, from this phrase's natural madds.
    private static func tempo(_ ref: Phrase, _ h: Heard, _ b: [Int]) -> Double? {
        var natural: [Double] = []
        for u in ref.units where u.kind == .madd && u.rule == .natural && !ref.ends.contains(u.word) {
            let r = run(h.sounds, max(0, b[u.s] - 1), min(h.sounds.count, b[u.e] + 1), u.sound)
            if (1...3).contains(r.n) { natural.append(held(h, r.s, r.e)) }
        }
        natural = natural.filter { $0 > 0.08 && $0 < 2 }.sorted()
        return natural.count >= 2 ? natural[natural.count / 2] / 2 : nil
    }

    /// A sound without its length.
    private static func core(_ sounds: some Sequence<Sound>) -> [Sound] {
        brief(sounds).filter { !Alphabet.long.contains($0) && !Alphabet.lengthMarks.contains($0) }
    }

    private static func vowelName(_ v: Sound) -> String {
        v == Alphabet.fatha ? "a (fatha)" : v == Alphabet.damma ? "u (damma)" : "i (kasra)"
    }

    /// The remarks for each word of `ref`.
    static func listen(_ ref: Phrase, _ h: Heard, _ diff: [Change], _ b: [Int]) -> [[Remark]] {
        let heard = h.sounds
        var remarks = [[Remark]](repeating: [], count: ref.spans.count)
        var covered = [Bool](repeating: false, count: ref.sounds.count)

        func unsure(_ s: Int, _ e: Int) -> Bool {
            (h.sure.cut(max(0, s - 1), min(h.sure.count, e + 1)).min() ?? 1) < unsureBelow
        }
        func letter(_ s: Sound) -> String { Alphabet.text([s]) }
        func moreNun(_ u: Unit, _ s: Int, _ e: Int) -> Bool {
            heard.cut(max(0, s - 2), e).filter { $0 == Alphabet.nun }.count > ref.sounds.cut(max(0, u.s - 2), u.e).filter { $0 == Alphabet.nun }.count
        }

        var seen: [(rule: Madd, lengths: [(word: Int, n: Int)])] = []
        let unit = tempo(ref, h, b)
        for u in ref.units {
            // Lengths and qalqalah are fine points: they never excuse another letter.
            let fine = u.kind == .qalqalah || u.kind == .madd && Alphabet.long.contains(u.sound)
            if !fine { for x in u.s..<u.e { covered[x] = true } }
            let s = b[u.s], e = b[u.e]
            func add(_ word: Int, _ clear: Bool, _ rule: Rule, _ text: String) {
                if !unsure(s, e) { remarks[word].append(Remark(clear: clear, place: u.s, rule: rule, text: text)) }
            }
            let near = run(heard, max(0, s - 1), min(heard.count, e + 1), u.sound)
            switch u.kind {
            case .madd:
                var n = near.n
                if u.rule.isSoft, n > 0 { n += 1 }
                if let i = seen.firstIndex(where: { $0.rule == u.rule }) { seen[i].lengths.append((u.word, n)) } else { seen.append((u.rule, [(u.word, n)])) }
                if let unit, n == 4 || n == 5 { // the model stops at 4: the clock says 4, 5 or 6
                    let counted = held(h, near.s, near.e) / unit
                    n = counted >= 8.3 ? 6 : counted >= 7 ? 5 : 4
                }
                // Written as 3 or 4 even when good reciters hold all 6 (measured), so only a clearly short one is remarked on.
                if u.rule == .necessary, near.n >= 3 { n = 6 }
                let closest = u.rule.allowed.min { abs($0 - n) < abs($1 - n) }!
                if n == 0, !u.rule.isSoft {
                    add(u.word, false, u.rule.teaches, "\(u.rule.name) dropped: the vowel must be lengthened")
                } else if abs(n - closest) > 1, !unsure(s, e) {
                    let want = u.rule.allowed.contains(u.golden) ? u.golden : closest
                    remarks[u.word].append(Remark(clear: false, place: u.s, rule: u.rule.teaches,
                        text: "\(u.rule.name) too \(n > closest ? "long" : "short"): \(n) counts instead of \(want) counts"))
                }
            case .qalqalah:
                if !heard.cut(max(0, s - 1), e + 1).contains(Alphabet.qalqalah) {
                    add(u.word, false, .qalqalah, "qalqalah missing on \(u.s > 0 ? letter(ref.sounds[u.s - 1]) : ""): let it bounce")
                }
            case .ikhfa:
                let n = run(heard, s, max(e, s + 1), Alphabet.ikhfa).n
                if n == 0, heard.cut(s, e + 1).contains(Alphabet.nun) {
                    add(u.word, false, .ikhfa, "ikhfaʾ: the nun was pronounced clearly; hide it with ghunnah")
                } else if n > 0, n < u.golden - 1 {
                    add(u.word, false, .ikhfa, "ikhfaʾ: the ghunnah is too short")
                }
            case .iqlab:
                if !heard.cut(max(0, s - 1), e + 1).contains(Alphabet.iqlab) {
                    add(u.word, false, .iqlab, "iqlab: the nun becomes a hidden mim with ghunnah before ب")
                }
            case .ghunnah, .idghamGhunnah:
                if u.kind == .idghamGhunnah, u.sound != Alphabet.nun, moreNun(u, s, e) {
                    add(u.word, false, .idghamGhunnah, "idgham: the nun was pronounced; merge it into \(letter(u.sound))")
                } else if near.n < u.golden {
                    add(u.word, false, u.kind == .ghunnah ? .ghunnah : .idghamGhunnah, u.kind == .ghunnah ? "ghunnah too short: hold the nasal sound for 2 counts" : "idgham with ghunnah: the ghunnah is missing")
                }
            case .shadda, .idgham:
                if u.kind == .idgham, moreNun(u, s, e) {
                    add(u.word, false, .idgham, "idgham: the nun was pronounced; merge it into \(letter(u.sound))")
                } else if near.n == 1 {
                    add(u.word, true, .shadda, "the shadda on \(letter(u.sound)) was not pronounced")
                }
            }
        }

        // Whatever the rules did not explain: other letters, other vowels, dropped or added sounds.
        for c in diff where c.kind != .equal {
            let want = Array(ref.sounds[c.a]), got = Array(heard[c.b])
            if !want.isEmpty, covered[c.a].allSatisfy({ $0 }), Set(got).isSubset(of: Alphabet.explained.union(want)) { continue }
            let at = c.a.lowerBound
            if c.kind == .insert, ref.units.contains(where: { $0.kind == .madd && $0.s <= at && at <= $0.e && Set(got).isSubset(of: [$0.sound]) }) { continue }
            if at < onset { continue }
            let wantCore = core(want), gotCore = core(got)
            if wantCore == gotCore || unsure(c.b.lowerBound, c.b.upperBound) { continue }
            let word = ref.spans.firstIndex { $0.s <= at && at < $0.e } ?? ref.spans.count - 1
            func add(_ clear: Bool, _ rule: Rule, _ text: String) { remarks[word].append(Remark(clear: clear, place: at, rule: rule, text: text)) }
            switch c.kind {
            case .replace:
                if wantCore.count == 1, gotCore.count == 1, Alphabet.vowels.contains(wantCore[0]), Alphabet.vowels.contains(gotCore[0]) {
                    add(true, .vowel, "wrong vowel: \(vowelName(gotCore[0])) instead of \(vowelName(wantCore[0]))")
                } else {
                    add(true, .letter, "pronounced \(Alphabet.text(got)) instead of \(Alphabet.text(want))")
                }
            case .delete:
                if want.count == 1, Alphabet.long.contains(want[0]) || Alphabet.vowels.contains(want[0]) { continue }
                add(true, .letter, "a sound was dropped: \(Alphabet.text(want))")
            case .insert:
                if at == 0 || at == ref.sounds.count { continue }
                if Set(got).isSubset(of: Alphabet.long) {
                    if got.count >= 2 { add(false, .maddExtra, "a vowel lengthened where there is no madd") }
                } else if !(got.count == 1 && Alphabet.vowels.contains(got[0])) {
                    add(true, .letter, "an extra sound: \(Alphabet.text(got))")
                }
            case .equal: break
            }
        }

        // A word whose sounds are almost all missing was skipped.
        for (k, span) in ref.spans.enumerated() where span.e > span.s && b[span.e] - b[span.s] <= max(0, (span.e - span.s) / 4) {
            remarks[k] = [Remark(clear: true, isWord: true, place: span.s, rule: .word, text: "this word was not heard")]
        }

        // The same kind of madd must keep the same length.
        for (rule, lengths) in seen where [.separated, .joined, .beforeStop, .badal].contains(rule) && lengths.count >= 2 {
            let said = lengths.map(\.n).filter { $0 > 0 }
            guard let high = said.max(), let low = said.min(), high - low >= 2 else { continue }
            let usual = Int((Double(said.reduce(0, +)) / Double(said.count)).rounded(.toNearestOrEven))
            let far = lengths.map { abs($0.n - usual) }.max()!
            let word = lengths.first { abs($0.n - usual) == far }!.word
            remarks[word].append(Remark(clear: false, place: 0, rule: .maddEven,
                text: "\(rule.name): keep the same length every time (\(said.map(String.init).joined(separator: " / ")))"))
        }
        return remarks
    }
}
