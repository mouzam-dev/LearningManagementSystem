import Foundation

/// Follows a continuous recitation word by word and stops at the first clear mistake. Give it sound as it arrives.
/// The same decisions as the server's recite/follower.py, which explains how the limits were measured.
///
/// Unlike the server, it waits through background noise until the recitation begins, however long that takes.
///
/// With `keepGoing` it never stops: a wrong word is marked, and when the reciter leaves words or whole ayat out it
/// finds where they are now and marks what they missed. Going back to recite a missed part clears its marks.
public final class Follower {
    public enum State: String, Sendable { case listening, mistake, lost, finished }
    public enum Level: String, Sendable { case ok, tip, maybe, likely }

    public struct Word: Sendable, Equatable {
        public var index: Int
        public var level: Level
        public var notes: [String]
        /// What each note is about.
        public var rules: [Rule]
        /// When it was said, in seconds of all the sound given; nil if it was not heard.
        public var time: ClosedRange<Double>?

        public init(index: Int, level: Level, notes: [String], rules: [Rule] = [], time: ClosedRange<Double>? = nil) {
            self.index = index
            self.level = level
            self.notes = notes
            self.rules = rules
            self.time = time
        }
    }

    public struct Answer: Sendable {
        public var state: State
        /// Words judged so far; after a mistake or when lost, the word to go on from.
        public var done: Int
        /// The word being recited now, a little ahead of `done`.
        public var at: Int
        public var words: [Word]
        /// Whether the recitation was recognized yet; until then there may only be background noise.
        public var begun: Bool
    }

    private static let likely = 30.0, maybe = 12.0 // how much better the audio must fit the mistake than the right word
    private static let after = 4       // sounds heard after a word before it is judged, so it is never judged half-said
    private static let quiet = 0.8     // seconds of silence that end the last word
    private static let back = 10       // words a reciter may go back to repeat
    private static let window = 10     // seconds kept before older, finished words are dropped
    private static let longest = 28    // seconds the model can take in, less a margin
    private static let keep = 2        // finished words kept in front, so the next word is heard in context
    private static let sure = 8        // how well the first sounds must fit before the recitation has begun
    private static let lost = 0.5      // share of sounds that may differ before we say we cannot follow

    private static let leaping = 1.0   // how many sounds must fit better before an ayah counts as left out

    private typealias Part = (a: Int, b: Int)
    private let ear: Ear, passage: Passage, strict: Bool, keepGoing: Bool
    private let before: Int
    private var done: Int, at: Int
    private var starts: [Int]
    private var audio: [Float] = []
    /// Where in all the sound given so far each stretch of `audio` is from.
    private var origins: [(at: Int, real: Int)] = [(0, 0)]
    private var given = 0
    private var suspect: Int?
    private var leap: Int?
    private var misses = 0
    private var begun: Bool
    private var missed: Set<Int> = [] // words left out, when keeping going

    /// - Parameters:
    ///   - start: the word to begin from. At the start of an ayah the isti'adha and basmala may come first;
    ///     elsewhere a reciter may go on from the start of that ayah or a few words back.
    ///   - strict: also stop at words that are only doubtful.
    ///   - keepGoing: mark mistakes and missed words, and never stop for them.
    public init(_ surah: SurahSounds, ear: Ear, start: Int = 0, strict: Bool = false, keepGoing: Bool = false) {
        var first = 0, skipped = 0
        while start >= skipped + surah.ayat[first].count { skipped += surah.ayat[first].count; first += 1 }
        self.ear = ear
        self.strict = strict
        self.keepGoing = keepGoing
        begun = keepGoing // which finds the reciter by itself
        passage = Passage(surah, from: first)
        let intro = passage.intro
        before = skipped - intro
        done = start - before
        at = done
        starts = start == skipped ? Array(Set([0, Passage.istiadha, intro])).sorted()
            : Array(Set([intro] + Array(max(intro, done - Self.back)...done))).sorted()
    }

    /// 16 kHz mono sound, from -1 to 1.
    public func feed(_ chunk: [Float]) throws -> Answer {
        audio += chunk
        given += chunk.count
        let (state, words) = audio.count >= Ear.rate ? try judge() : (.listening, [])
        return Answer(state: state, done: done + before, at: max(at, passage.intro) + before,
                      words: words.map { Word(index: $0.index + before, level: $0.level, notes: $0.notes, rules: $0.rules, time: $0.time) }, begun: begun)
    }

    private func drop(_ count: Int) {
        let count = min(max(0, count), audio.count), first = origins.last { $0.at <= count }!
        origins = [(0, first.real + count - first.at)] + origins.filter { $0.at > count }.map { ($0.at - count, $0.real) }
        audio.removeFirst(count)
    }

    private func keepLast(_ count: Int) { drop(audio.count - count) }

    private func keepFirst(_ count: Int) {
        guard count < audio.count else { return }
        audio = Array(audio.prefix(count))
        origins = origins.filter { $0.at < count } + [(count, given)]
        if origins[0].at > 0 { origins = [(0, given)] }
    }

    /// A time in `audio`, as a time in all the sound given.
    private func real(_ seconds: Double) -> Double {
        let place = Int(max(0, seconds) * Double(Ear.rate)), origin = origins.last { $0.at <= place }!
        return Double(origin.real + place - origin.at) / Double(Ear.rate)
    }

    private func judge() throws -> (State, [Word]) {
        if begun { return try follow() }
        // Nothing is marked, and nobody is told they were lost, before it is clear that someone is reciting.
        let h = try ear.hear(audio)
        guard h.sounds.count >= Self.after else {
            keepLast(2 * Ear.rate)
            return (.listening, [])
        }
        let runs = starts(of: h.sounds), opening = opening(runs.map { h.sounds[$0] })
        if opening.score < Self.sure {
            let seconds = audio.count / Ear.rate
            if seconds >= 20 || seconds >= 8 && opening.score < 4 { keepLast(4 * Ear.rate) }
            return (.listening, [])
        }
        if opening.heard >= 3 { // leave out the noise before it
            drop(Int(max(0, h.times[runs[opening.heard]] - 0.1) * Double(Ear.rate)))
        }
        begun = true
        return audio.count >= Ear.rate ? try follow() : (.listening, [])
    }

    /// How well the last sounds heard fit the beginning of the recitation (+1 for each that matches, -1 for each that
    /// does not), and where in them it begins.
    private func opening(_ heard: [Sound]) -> (score: Int, heard: Int) {
        var best = (score: 0, heard: heard.count)
        for a in starts {
            let ref = brief(passage.sounds(a, min(passage.count, a + 25)))
            var row = heard.indices.map { (score: 0, from: $0) } + [(score: 0, from: heard.count)]
            for sound in ref {
                var diagonal = row[0]
                row[0].score -= 1
                for j in heard.indices {
                    var cell = diagonal
                    cell.score += sound == heard[j] ? 1 : -1
                    if row[j + 1].score - 1 > cell.score { cell = row[j + 1]; cell.score -= 1 }
                    if row[j].score - 1 > cell.score { cell = row[j]; cell.score -= 1 }
                    diagonal = row[j + 1]
                    row[j + 1] = cell
                }
                if row[heard.count].score > best.score { best = (row[heard.count].score, row[heard.count].from) }
            }
        }
        return best
    }

    private func follow() throws -> (State, [Word]) {
        if audio.count > Self.longest * Ear.rate {
            guard keepGoing else { return (.lost, []) }
            keepLast(15 * Ear.rate) // nothing could be judged for long: look for the reciter afresh
            misses = 0
            let h = try ear.hear(audio)
            if let found = locate(h) { return (.listening, jump(to: found, h)) }
            keepLast(4 * Ear.rate)
            return (.listening, [])
        }
        let h = try ear.hear(audio)
        if h.sounds.count < Self.after {
            keepLast(2 * Ear.rate) // nothing recited yet
            return (.listening, [])
        }
        let silent = silences(), short = brief(h.sounds)
        let (parts, differ) = align(short, pauses(h, silent))
        if h.sounds.count >= 12, differ > Self.lost {
            misses += 1
            if keepGoing {
                if misses >= 2, let found = locate(h) {
                    let end = lastSaid(before: found, h, upTo: done + 12), from = done
                    return (.listening, (from..<max(from, end)).map { Word(index: $0, level: .ok, notes: []) } + jump(to: found, h, from: end))
                }
                return (.listening, [])
            }
            return (misses >= 4 ? .lost : .listening, [])
        }
        misses = 0
        let reached = parts.last!.b - 1
        if !(at - 2 <= reached && reached < at) { at = reached } // a word or two back is doubt, not a repeat
        let ref = Phrase.joined(parts.map { (passage.phrase($0.a, $0.b), $0.a) })
        let diff = changes(ref.sounds, h.sounds), place = Teacher.places(ref.sounds, h.sounds, diff)
        let said = Teacher.listen(ref, h, diff, place)

        let unheard = Double(audio.count) / Double(Ear.rate) - h.times.last!
        let last8 = silent.suffix(8)
        let quiet = unheard >= Self.quiet && (unheard > 3 || Double(last8.filter { $0 }.count) / Double(max(1, last8.count)) > 0.7)
        if quiet { keepFirst(max(0, Int((h.times.last! + 2) * Double(Ear.rate)))) } // a long pause must not fill the window

        var judged: [Word] = [], doubt: Int?
        for k in ref.spans.indices {
            let span = ref.spans[k], index = ref.index[k]
            if keepGoing, index > done, k > 0, ref.index[k - 1] + 1 == done { // went on with a later ayah
                guard k == ref.spans.count - 1 ? quiet : h.sounds.count - place[span.e] >= Self.after else { break }
                guard leap == index else { // heard once: make sure with a little more audio
                    leap = index
                    return (.listening, judged)
                }
                return (.listening, judged + jump(to: Place(word: index, heard: min(place[span.s], h.times.count - 1)), h))
            }
            // Already judged, or said again later: judge the last time.
            let again = index != done && missed.contains(index)
            if index != done && !again || ref.index[(k + 1)...].contains(index) { continue }
            let complete = Double(brief(h.sounds.cut(place[span.s], place[span.e])).count) >= 0.7 * Double(brief(ref.sounds[span.s..<span.e]).count)
            // The last word may still be going on, and the first sounds of the next one can look like its mistakes.
            guard k == ref.spans.count - 1 ? quiet && complete : h.sounds.count - place[span.e] >= Self.after else { break }
            let word = rate(index, said[k], ref, span, place, h, breath: k == 0 || ref.ends.contains(k - 1))
            if again { // went back to recite what was missed
                if word.level != .likely {
                    missed.remove(index)
                    judged.append(word)
                }
                continue
            }
            if word.level == .likely {
                if suspect != index { // heard once: make sure with a little more audio
                    doubt = index
                    break
                }
                if keepGoing {
                    if let gap = gap(parts, short, differ) {
                        let found = Place(word: gap.q, heard: starts(of: h.sounds)[min(gap.heard, short.count - 1)])
                        return (.listening, judged.filter { $0.index < gap.p } + jump(to: found, h, from: gap.p))
                    }
                    if let found = locate(h, unlessAt: index) { return (.listening, judged + jump(to: found, h, from: lastSaid(before: found, h, upTo: done))) }
                    judged.append(word)
                    done += 1
                    continue
                }
                if let skipped = skipped(parts, short, differ) { return (.mistake, judged.filter { $0.index < skipped.index } + [skipped]) }
                return (.mistake, judged + [word])
            }
            judged.append(word)
            done += 1
        }
        suspect = doubt
        if done == passage.count { return (.finished, judged) }
        if keepGoing, quiet, done < parts.last!.b {
            // They have stopped, and the last words do not fit: no more sound may come to prove that some were left out.
            if let gap = gap(parts, short, differ) {
                let found = Place(word: gap.q, heard: starts(of: h.sounds)[min(gap.heard, short.count - 1)])
                return (.listening, judged.filter { $0.index < gap.p } + jump(to: found, h, from: gap.p))
            }
            if let found = locate(h, unlessAt: done) { return (.listening, judged + jump(to: found, h, from: lastSaid(before: found, h, upTo: done))) }
        }
        trim(ref, place, h, reached: parts.last!.b)
        return (.listening, judged)
    }

    /// Which words were recited so far, with stops and repeats, and the share of sounds that differ.
    private func align(_ heard: [Sound], _ pauses: [Int]) -> ([Part], Double) {
        let limit = min(passage.count, starts.max()! + heard.count / 3 + 3)
        let order = keepGoing ? passage.stops.sorted() : []
        var text: [Sound] = []

        func cost(_ parts: [Part]) -> Double {
            var penalty = 0.0, length = 0
            text.removeAll(keepingCapacity: true)
            for (n, part) in parts.enumerated() {
                if n > 0 {
                    // Going back: the nearest place with these words. Stopping at the end of an ayah is usual;
                    // elsewhere we need to hear the silence, or 3 sounds must prove it.
                    let k = parts[n - 1].b
                    if part.a > k { penalty += Self.leaping + 0.3 * Double(order.filter { k < $0 && $0 < part.a }.count) }
                    else if part.a < k { penalty += 3 + 0.1 * Double(k - part.a) }
                    else if passage.stops.contains(k) { penalty -= 1 }
                    else { penalty += pauses.contains { abs(length - $0) <= 4 } ? 0.5 : 3 }
                }
                let sounds = passage.sounds(part.a, part.b)
                length += sounds.count
                if let first = sounds.first { text += text.last == first ? sounds.dropFirst() : sounds[...] }
            }
            return Double(apart(text, heard)) + penalty
        }

        var best: [Part] = [], bestCost = Double.infinity
        for a in starts where a < limit {
            for b in (a + 1)...limit {
                let c = cost([(a, b)])
                if c < bestCost { best = [(a, b)]; bestCost = c }
            }
        }
        while true {
            var new = best, newCost = Double.infinity
            for i in best.indices {
                let (a, b) = best[i], last = i == best.count - 1
                for k in (a + 1)..<(b + 1) {
                    // At the end of an ayah they may also go on with a later one, having forgotten what comes between.
                    let later = passage.stops.contains(k) && k > passage.intro ? order.filter { k < $0 && $0 < passage.count }.prefix(3) : []
                    for j in Array(max(0, k - Self.back)...k) + later {
                        let reach = j > k ? min(passage.count, j + heard.count / 3 + 3) : limit
                        for end in last ? Array((j + 1)..<max(j + 1, reach + 1)) : [b] where j < end {
                            var option = best
                            option[i] = (a, k)
                            option.insert((j, end), at: i + 1)
                            let c = cost(option)
                            if c < newCost { new = option; newCost = c }
                        }
                    }
                }
            }
            if newCost >= bestCost {
                _ = cost(best)
                return (best, Double(apart(text, heard)) / Double(heard.count * 1))
            }
            best = new
            bestCost = newCost
        }
    }

    /// If leaving words out explains the audio clearly better, the first missing word.
    private func skipped(_ parts: [Part], _ heard: [Sound], _ differ: Double) -> Word? {
        guard let gap = gap(parts, heard, differ) else { return nil }
        done = gap.p
        return Word(index: gap.p, level: .likely, notes: ["skipped"], rules: [.word])
    }

    /// The words p..<q left out, if that explains the audio clearly better, and where q starts in `heard`.
    private func gap(_ parts: [Part], _ heard: [Sound], _ differ: Double) -> (p: Int, q: Int, heard: Int)? {
        let a = parts.last!.a
        let before = parts.dropLast().flatMap { passage.sounds($0.a, $0.b) }
        var best = (cost: heard.count, p: 0, q: 0, end: 0)
        var found = false
        // After a stop, the first word of the next part can be the one left out.
        let low = max(keepGoing && parts.count > 1 ? a : a + 1, done - 1, passage.intro)
        for p in low..<max(low, done + 2) {
            for q in (p + 1)..<max(p + 1, min(passage.count, p + 11)) {
                for end in (q + 1)..<max(q + 1, min(passage.count, q + 8) + 1) {
                    let c = apart(brief(before + passage.sounds(a, p) + passage.sounds(q, end)), heard)
                    if !found || (c, p, q) < (best.cost, best.p, best.q) { best = (c, p, q, end); found = true }
                }
            }
        }
        if !found || Double(best.cost) > differ * Double(heard.count) - 2 { return nil }
        guard keepGoing else { return (best.p, best.q, 0) }
        let first = brief(before + passage.sounds(a, best.p)), all = brief(first + passage.sounds(best.q, best.end))
        return (best.p, best.q, Teacher.places(all, heard, changes(all, heard))[first.count])
    }

    // MARK: Finding the reciter again

    /// A word of the passage, and where it starts in the heard sounds.
    private struct Place { var word: Int, heard: Int }

    /// The whole surah's sounds without lengths, and the word each belongs to.
    private lazy var track: (sounds: [Sound], word: [Int]) = {
        var sounds: [Sound] = [], word: [Int] = []
        var from = passage.intro
        for stop in passage.stops.sorted() where stop > from { // reciters usually stop at the end of an ayah
            let phrase = passage.phrase(from, stop)
            for (k, span) in phrase.spans.enumerated() {
                for sound in phrase.sounds[span.s..<span.e] where sounds.last != sound {
                    sounds.append(sound)
                    word.append(from + k)
                }
            }
            from = stop
        }
        return (sounds, word)
    }()

    /// Where in `sounds` each run of the same sound starts.
    private func starts(of sounds: [Sound]) -> [Int] {
        sounds.indices.filter { $0 == 0 || sounds[$0] != sounds[$0 - 1] }
    }

    /// Finds what was recited last anywhere in the surah. The Quran repeats phrases, so the further away a place is,
    /// the more sounds must match. `unlessAt`: nil if the reciter simply went on through this word.
    private func locate(_ h: Heard, unlessAt word: Int? = nil) -> Place? {
        let runs = Array(starts(of: h.sounds).suffix(80)), heard = runs.map { h.sounds[$0] }, m = heard.count
        let (ref, words) = track
        guard m >= 12, !ref.isEmpty else { return nil }
        // Local alignment: +1 for a sound that matches, -1 for one that differs, is extra or is missing.
        struct Cell { var score: Int32 = 0, ref: Int32 = 0, heard: Int32 = 0 }
        var row = (0...m).map { Cell(score: 0, ref: 0, heard: Int32($0)) }
        var best: (rank: Double, start: Cell, end: Int)?
        for i in ref.indices {
            var diagonal = row[0]
            row[0] = Cell(score: 0, ref: Int32(i + 1), heard: 0)
            for j in 1...m {
                var cell = diagonal
                cell.score += ref[i] == heard[j - 1] ? 1 : -1
                if row[j].score - 1 > cell.score { cell = row[j]; cell.score -= 1 }
                if row[j - 1].score - 1 > cell.score { cell = row[j - 1]; cell.score -= 1 }
                if cell.score <= 0 { cell = Cell(score: 0, ref: Int32(i + 1), heard: Int32(j)) }
                diagonal = row[j]
                row[j] = cell
                // It must reach what was said last; the final sounds may still be unclear.
                if j >= m - 2, cell.score >= 12 {
                    let away = words[Int(cell.ref)] - done
                    let rank = Double(cell.score) - min(10, Double(abs(away)) / 12) - (away < 0 ? 2 : 0)
                    if rank >= 12, rank > best?.rank ?? 0 { best = (rank, cell, i) }
                }
            }
        }
        guard let best else { return nil }
        var start = Int(best.start.ref), from = Int(best.start.heard)
        if let word, words[start] <= word, word <= words[best.end] + 1 { return nil }
        let into = start - (words[..<start].lastIndex { $0 != words[start] }.map { $0 + 1 } ?? 0)
        let length = words[start...].prefix { $0 == words[start] }.count + into
        if into <= max(2, length / 2) { // its first sounds were not clear
            from = max(0, from - into)
        } else {
            guard let next = words[start...best.end].firstIndex(where: { $0 != words[start] }) else { return nil }
            let part = Array(ref[start...best.end]), said = Array(heard[from...])
            from += Teacher.places(part, said, changes(part, said))[next - start]
            start = next
        }
        return Place(word: words[start], heard: runs[min(from, m - 1)])
    }

    /// The word after the last one said before a jump. Short words at the edge may have been judged too kindly, or not yet.
    private func lastSaid(before place: Place, _ h: Heard, upTo limit: Int) -> Int {
        let heard = brief(h.sounds[..<place.heard])
        guard heard.count >= 3, place.word > done else { return done }
        var best = (cost: Int(Double(heard.count) * 0.4), end: done)
        for a in starts {
            let low = max(a, done - 3, passage.intro)
            for end in low..<max(low, min(place.word, limit) + 1) {
                let cost = changes(passage.sounds(a, end), heard).reduce(0) { $1.kind == .equal ? $0 : $0 + max($1.a.count, $1.b.count) }
                if cost < best.cost { best = (cost, end) }
            }
        }
        return best.end
    }

    /// Goes on from another word, and marks the words in between as missed.
    private func jump(to place: Place, _ h: Heard, from first: Int? = nil) -> [Word] {
        drop(Int(max(0, h.times[place.heard] - 0.1) * Double(Ear.rate)))
        starts = [place.word]
        at = place.word
        misses = 0
        suspect = nil
        leap = nil
        let first = first ?? done
        guard place.word > first else { return [] }
        done = max(done, place.word)
        missed.formUnion(first..<place.word)
        return (first..<place.word).map { Word(index: $0, level: .likely, notes: ["skipped"], rules: [.word]) }
    }

    // MARK: Silence

    /// Per 0.1 s: did the sound really drop? A long madd also gives the model nothing new for a while.
    private func silences() -> [Bool] {
        let levels = stride(from: 0, to: audio.count / 1600 * 1600, by: 1600).map { i -> Float in
            (audio[i..<i + 1600].reduce(0) { $0 + $1 * $1 } / 1600).squareRoot()
        }
        let sorted = levels.sorted()
        guard !sorted.isEmpty else { return [] }
        let place = 0.75 * Double(sorted.count - 1), low = Int(place)
        let high = min(low + 1, sorted.count - 1)
        let loud = Double(sorted[low]) + (Double(sorted[high]) - Double(sorted[low])) * (place - Double(low))
        return levels.map { Double($0) < 0.25 * loud }
    }

    /// The places in the heard sounds, without lengths, where the reciter was silent.
    private func pauses(_ h: Heard, _ silent: [Bool]) -> [Int] {
        var places: [Int] = [], n = 1
        for i in 1..<h.sounds.count {
            if silent.cut(max(0, Int(h.times[i - 1] * 10)), Int(h.times[i] * 10) + 1).filter({ $0 }).count >= 3 { places.append(n) }
            if h.sounds[i] != h.sounds[i - 1] { n += 1 }
        }
        return places
    }

    // MARK: One word

    /// The model's first guess flags many good learners, so a mistake counts only if it fits the audio clearly
    /// better than the right word.
    private func rate(_ index: Int, _ remarks: [Remark], _ ref: Phrase, _ span: (s: Int, e: Int), _ place: [Int], _ h: Heard, breath: Bool) -> Word {
        let serious = remarks.filter(\.clear)
        var notes = remarks.filter { !$0.clear }, level = Level.ok
        if !serious.isEmpty {
            // A madd or ghunnah held for less than its full count is not a wrong letter, so try shorter ones too.
            let word = ref.sounds[span.s..<span.e]
            let right = Set([2, 4, 6].map { limit in
                var out: [Sound] = [], run = 0
                for sound in word {
                    run = out.last == sound ? run + 1 : 1
                    if run <= limit { out.append(sound) }
                }
                return out
            })
            let head = h.sounds.cut(0, place[span.s]), tail = h.sounds[place[span.e]...]
            let gap = h.likelihood(h.sounds) - right.map { h.likelihood(head + $0 + tail) }.max()!
            if gap > Self.maybe {
                // The first sounds after a breath are often clipped by the microphone: never stop for those alone.
                let clipped = breath && serious.allSatisfy { !$0.isWord && $0.place < span.s + Teacher.onset }
                notes = serious
                level = (gap > Self.likely || strict) && !clipped ? .likely : .maybe
            }
        }
        if level == .ok, !notes.isEmpty { level = .tip }
        let start = real(h.times[place[span.s]]), end = real(h.times[place[span.e]])
        return Word(index: index, level: level, notes: notes.map(\.text), rules: notes.map(\.rule), time: start < end ? start...end : nil)
    }

    private func trim(_ ref: Phrase, _ place: [Int], _ h: Heard, reached: Int) {
        let kept = min(done, reached - 1) - Self.keep
        guard audio.count >= Self.window * Ear.rate, let k = ref.index.lastIndex(of: kept) else { return }
        let cut = max(0, h.times[place[ref.spans[k].s]] - 0.1)
        drop(Int(cut * Double(Ear.rate)))
        starts = [kept]
    }
}
