import Foundation

// Recitations that no one recited, with every kind of mistake, and what the iPhone's own engine answers to them.
//   made-up SOUNDS_FOLDER COUNT > made-up.txt        See ../make.sh.

struct Random: RandomNumberGenerator {
    var state: UInt64
    mutating func next() -> UInt64 {
        state &+= 0x9E3779B97F4A7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }
    mutating func chance(_ p: Double) -> Bool { Double.random(in: 0..<1, using: &self) < p }
    mutating func pick(_ range: ClosedRange<Int>) -> Int { Int.random(in: range, using: &self) }
}

let arguments = CommandLine.arguments
let folder = URL(fileURLWithPath: arguments[1])

for number in 0..<Int(arguments[2])! {
    var random = Random(state: UInt64(number) &* 7919 &+ 17)
    let chapter = random.chance(0.5) ? random.pick(78...114) : random.pick(1...114)
    let whole = try SurahSounds(contentsOf: folder.appendingPathComponent(String(format: "recite-%03d.json", chapter)))
    // A stretch of a few ayat, as in a lesson, or the whole surah.
    var chosen = Array(1...whole.ayat.count)
    if random.chance(0.7) || whole.ayat.count > 60 {
        let first = random.pick(1...whole.ayat.count)
        chosen = Array(first...min(whole.ayat.count, first + random.pick(0...7)))
    }
    let surah = whole.only(chosen)
    let words = surah.ayat.reduce(0) { $0 + $1.count }
    let keepGoing = random.chance(0.65), strict = !keepGoing && random.chance(0.15)
    var start = 0
    if random.chance(0.3) {
        start = random.chance(0.5) ? surah.ayat[..<random.pick(0...surah.ayat.count - 1)].reduce(0) { $0 + $1.count } : random.pick(0...words - 1)
    }
    var first = 0, skipped = 0
    while start >= skipped + surah.ayat[first].count { skipped += surah.ayat[first].count; first += 1 }
    let passage = Passage(surah, from: first), stops = passage.stops.sorted()

    // How good the reciter and the model are this time.
    let slips = [0, 0.004, 0.02, 0.05][random.pick(0...3)], unsure = [0, 0.05, 0.3][random.pick(0...2)]
    var codes: [(Int, Int, Int)?] = [] // per 20 ms
    func silence(_ seconds: Double) { codes += Array(repeating: nil, count: Int(seconds * 50)) }
    func say(_ sounds: [Sound]) {
        for sound in sounds {
            var spoken = [Int(sound)]
            if random.chance(slips) {
                switch random.pick(0...3) {
                case 0: spoken = []
                case 1: spoken.append(random.pick(1...42))
                case 2: spoken = [Alphabet.vowels.contains(sound) ? random.pick(32...34) : random.pick(1...34)]
                default: spoken = [random.pick(1...34)]
                }
            }
            for label in spoken {
                let doubtful = random.chance(unsure), sure = doubtful ? random.pick(0...5) : random.pick(5...7)
                let other = random.chance(0.5) ? Int(sound) : random.pick(0...42)
                for _ in 0..<random.pick(1...4) { codes.append((label, other == label ? 0 : other, sure)) }
                for _ in 0..<random.pick(1...3) { codes.append((0, label, 7)) }
            }
        }
    }

    if random.chance(0.15) { silence(Double(random.pick(1...12))) }
    if random.chance(0.1) { say((0..<random.pick(5...60)).map { _ in Sound(random.pick(1...34)) }); silence(1) } // talk
    let own = start - skipped + passage.intro
    var at = start == skipped ? [0, 5, passage.intro, passage.intro][random.pick(0...3)] : random.chance(0.5) ? own : random.pick(max(passage.intro, own - 8)...own)
    let end = random.chance(0.6) ? passage.count : random.pick(at + 1...passage.count)
    let wanders = random.chance(0.5)
    while at < end, codes.count < 50 * 75 {
        // One breath: to the end of the ayah, mostly.
        let stop = stops.first { $0 > at }!
        let to = min(end, random.chance(0.8) ? stop : random.pick(at + 1...stop))
        say(passage.phrase(at, to).sounds)
        silence(random.chance(0.1) ? Double(random.pick(2...9)) : random.chance(0.2) ? 0 : Double(random.pick(3...12)) / 10)
        at = to
        if wanders {
            switch random.pick(0...9) {
            case 0: at = max(0, at - random.pick(1...10))                                       // says it again
            case 1: at = min(passage.count, at + random.pick(1...3))                            // leaves words out
            case 2: at = stops.first { $0 > at } ?? at                                          // leaves an ayah out
            case 3: at = random.chance(0.3) ? stops[random.pick(0...stops.count - 1)] : at      // goes anywhere
            default: break
            }
        }
    }
    silence(Double(random.pick(0...5)))

    var sound: [Float] = []
    for code in codes { sound += Array(repeating: code.map { Ear.sample($0.0, $0.1, $0.2) } ?? 0, count: 320) }
    let piece = random.chance(0.7) ? 4800 : random.pick(2000...20000)
    let follower = Follower(surah, ear: Ear(), start: start, strict: strict, keepGoing: keepGoing)
    let lines = brief(try answers(follower, sound, piece: piece))

    var runs: [(Int, Int)] = []
    for code in codes.map({ $0.map { $0.0 + 43 * $0.1 + 1849 * $0.2 } ?? -1 }) {
        if runs.last?.0 == code { runs[runs.count - 1].1 += 1 } else { runs.append((code, 1)) }
    }
    print("case \(chapter) \(chosen.first!) \(chosen.last!) \(start) \(strict) \(keepGoing) \(piece) \(lines.count)")
    print(runs.map { $0.1 == 1 ? "\($0.0)" : "\($0.0)*\($0.1)" }.joined(separator: " "))
    lines.forEach { print($0) }
}

// Tries at letters and words, for the Qaida: the teacher, the try, then others on the page.
func spoken(_ sounds: [Sound], _ random: inout Random, slips: Double) -> [Int] {
    var codes = Array(repeating: -1, count: random.pick(5...30))
    for sound in sounds {
        if random.chance(slips / 2) { continue }
        let label = random.chance(slips) ? random.pick(1...34) : Int(sound), sure = random.pick(1...7), other = random.chance(0.5) ? Int(sound) : random.pick(0...42)
        codes += Array(repeating: label + 43 * (other == label ? 0 : other) + 1849 * sure, count: random.pick(1...6))
        codes += Array(repeating: 43 * label + 1849 * 7, count: random.pick(1...3))
    }
    return codes + Array(repeating: -1, count: random.pick(5...30))
}
func sound(_ codes: [Int]) -> [Float] {
    codes.flatMap { Array(repeating: $0 < 0 ? 0 : Ear.sample($0 % 43, $0 / 43 % 43, $0 / 1849), count: 320) }
}
var random = Random(state: 99)
let page = Passage(try SurahSounds(contentsOf: folder.appendingPathComponent("recite-078.json")), from: 0)
for _ in 0..<150 {
    let words = (0..<random.pick(1...5)).map { _ in random.pick(9...150) }
    let slips = [0, 0.1, 0.3, 1][random.pick(0...3)]
    let teachers = words.map { spoken(page.sounds($0, $0 + 1), &random, slips: 0) }
    let attempt = random.chance(0.05) ? Array(repeating: -1, count: 60) : spoken(page.sounds(words[0], words[0] + 1), &random, slips: slips)
    let heard = try teachers.map { try Ear().listen(sound($0)) }
    let likeness = try Ear().listen(sound(attempt)).likeness(to: heard[0], among: Array(heard.dropFirst()))
    print("likeness \(likeness.rawValue)")
    for codes in [attempt] + teachers { print(codes.map(String.init).joined(separator: " ")) }
    print("end")
}

// Rooms and voices, for the voice gate. A stretch: seconds, noise, voice, pitch.
for number in 0..<150 {
    let length = Double(random.pick(4...80)) / 10, room = random.chance(0.4) ? Double(random.pick(1...300)) / 10000 : nil
    let noise = [0.0002, 0.001, 0.004, 0.02][random.pick(0...3)], voice = [0.01, 0.05, 0.2][random.pick(0...2)]
    var stretches: [[Double]] = [[Double(random.pick(0...3)) / 10, 0, 0, 100]]
    for _ in 0..<random.pick(1...7) {
        stretches.append([Double(random.pick(1...25)) / 10, noise, 0, 100])
        let knock = random.chance(0.25)
        stretches.append([Double(random.pick(1...30)) / 10, knock ? voice : noise, knock ? 0 : voice, Double(random.pick(100...400))])
    }
    stretches.append([Double(random.pick(1...9)), noise, 0, 100])
    var state = Random(state: UInt64(number)), audio: [Float] = []
    for s in stretches {
        for _ in 0..<Int(s[0] * 16000) {
            let t = Double(audio.count) / 16000, hiss = Double(state.next() >> 11) / 9007199254740992 * 2 - 1
            let tone = (1...4).reduce(0.0) { $0 + sin(2 * Double.pi * s[3] * Double($1) * t) / Double($1) }
            audio.append(Float(s[1] * hiss + s[2] * tone))
        }
    }
    let piece = random.pick(100...3000)
    var gate = VoiceGate(length: length, room: room.map { Float($0) }), events: [String] = [], from = 0
    while from < audio.count {
        let to = min(audio.count, from + piece)
        if let event = gate.add(Array(audio[from..<to])) { events.append("\(event)@\(to)@\(gate.voiceStart)") }
        from = to
    }
    print("gate \(length) \(room.map { "\($0)" } ?? "-") \(piece) \(number) \(stretches.map { $0.map { "\($0)" }.joined(separator: ",") }.joined(separator: ";"))")
    print(String(format: "%.5f %.1f %d", gate.room, gate.limit, gate.voice.count) + " " + events.joined(separator: " "))
}
