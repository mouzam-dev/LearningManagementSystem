import Foundation
// Fits the words of a surah to its recording; see ../reciter_times.py.
//   align MODEL SOUNDS_FOLDER PCM TIMES SURAH OUT [follow]
// PCM: 16-bit, 16 kHz, one channel. TIMES: [[ayah, from, to]] in milliseconds. OUT: for each ayah the words he said, as
// [word, from, to], and how badly they fit. follow: the ayah times are wrong; find each ayah after the one before.
let a = CommandLine.arguments
let ear = try Ear(model: URL(fileURLWithPath: a[1]))
let surah = Int(a[5])!
let sounds = try SurahSounds(contentsOf: URL(fileURLWithPath: a[2] + String(format: "/recite-%03d.json", surah)))
let raw = try Data(contentsOf: URL(fileURLWithPath: a[3]), options: .mappedIfSafe)
let audio: [Float] = raw.withUnsafeBytes { $0.bindMemory(to: Int16.self).map { Float($0) / 32768 } }
let times = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: a[4]))) as! [[Double]]
let L = Ear.labels, total = audio.count / 320 + 1
var chances = [Float](repeating: -20, count: total * L)
for t in 0..<total { chances[t * L] = 0 }
let core = 1200, side = 100 // frames: 24 s and 2 s each side
var at = 0
while at < total {
    let from = max(0, at - side), to = min(total, at + core + side)
    let piece = Array(audio[from * 320..<min(audio.count, to * 320)])
    if piece.count > 1600 {
        let h = try autoreleasepool { try ear.hear(piece) }
        for t in at..<min(total, at + core) {
            let f = t - from + 20
            if f < h.frames { for l in 0..<L { chances[t * L + l] = h.chances[f * L + l] } }
        }
    }
    at += core
}
struct Fit { var said: [[Double]] = [], cost = 0.0, repeats = 0 }

/// When the words of a phrase are said between two frames. `open`: the recording may end before the phrase does.
func fit(_ phrase: Phrase, _ t0: Int, _ t1: Int, open: Bool = false) -> Fit? {
    let script = phrase.sounds, n = 2 * script.count + 1, T = t1 - t0, words = phrase.spans.count
    guard open || T > script.count, T > 1 else { return nil }
    var label = [Int](repeating: 0, count: n) // a silence before, between and after the sounds
    for (i, s) in script.enumerated() { label[2 * i + 1] = Int(s) }
    let starts = phrase.spans.map { 2 * $0.s + 1 }, ends = phrase.spans.map { 2 * $0.e }
    var best = [Float](repeating: -.infinity, count: n), next = best
    var back = [Int32](repeating: -1, count: T * n)
    best[0] = chances[t0 * L]; best[1] = chances[t0 * L + label[1]]
    for t in 1..<T {
        let r = (t0 + t) * L
        for i in 0..<n {
            var v = best[i], p = i
            if i >= 1, best[i - 1] > v { v = best[i - 1]; p = i - 1 }
            if i >= 3, i % 2 == 1, label[i] != label[i - 2], best[i - 2] > v { v = best[i - 2]; p = i - 2 }
            next[i] = v + chances[r + label[i]]; back[t * n + i] = Int32(p)
        }
        // Going back to say a phrase again, from the silence after a word.
        for k in 0..<words {
            for j in k..<min(words, k + 15) {
                let v = best[ends[j]] - 14 + chances[r + label[starts[k]]]
                if v > next[starts[k]] { next[starts[k]] = v; back[t * n + starts[k]] = Int32(ends[j]) }
            }
        }
        swap(&best, &next)
    }
    var state = open ? best.indices.max { best[$0] < best[$1] }! : best[n - 1] >= best[n - 2] ? n - 1 : n - 2
    var path = [Int](repeating: 0, count: T)
    for t in stride(from: T - 1, through: 0, by: -1) { path[t] = state; if t > 0 { state = Int(back[t * n + state]) } }
    var wordOf = [Int](repeating: -1, count: n)
    for (w, s) in phrase.spans.enumerated() { for i in s.s..<s.e { wordOf[2 * i + 1] = w } }
    var out = Fit(), last = -1, lastState = -1
    for t in 0..<T {
        let r = (t0 + t) * L
        out.cost += Double((0..<L).map { chances[r + $0] }.max()! - chances[r + label[path[t]]]) / Double(T)
        let w = wordOf[path[t]]
        guard w >= 0 else { continue }
        if w != last || path[t] < lastState {
            out.said.append([Double(w), Double(t0 + t) * 20, Double(t0 + t + 1) * 20])
            if path[t] < lastState { out.repeats += 1 }
        } else {
            out.said[out.said.count - 1][2] = Double(t0 + t + 1) * 20
        }
        last = w; lastState = path[t]
    }
    return out
}

/// An ayah as it is recited alone. The isti'adha is said before 1:1; `skip` words come before the ayah's.
func ayahPhrase(_ ayah: Int) -> (phrase: Phrase, skip: Int) {
    let passage = Passage(sounds, from: ayah - 1), first = surah == 1 && ayah == 1 ? 0 : passage.intro
    return (passage.phrase(first, passage.intro + sounds.ayat[ayah - 1].count), passage.intro - first)
}

var out: [[String: Any]] = []
func keep(_ ayah: Int, _ found: Fit?, skip: Int) {
    guard let found else { out.append(["ayah": ayah, "said": [], "cost": 99, "repeats": 0]); return }
    let said = found.said.filter { Int($0[0]) >= skip }.map { [$0[0] - Double(skip) + 1, $0[1], $0[2]] }
    out.append(["ayah": ayah, "said": said, "cost": found.cost, "repeats": found.repeats])
}

if a.count > 7, a[7] == "follow" {
    let count = sounds.ayat.count, phrases = (1...count).map(ayahPhrase)
    let pace = Double(total) / Double(phrases.reduce(0) { $0 + $1.phrase.sounds.count }) // frames for each sound
    var at = 0
    for ayah in 1...count {
        // With the two ayat after it, so that this one ends where the next begins.
        let some = phrases[(ayah - 1)..<min(count, ayah + 2)].map(\.phrase), rest = ayah + 2 >= count
        let end = rest ? total : min(total, at + Int(Double(some.reduce(0) { $0 + $1.sounds.count }) * pace * 1.3) + 250)
        var found = fit(Phrase.joined(some.map { ($0, 0) }), at, end, open: !rest)!
        let mine = phrases[ayah - 1].phrase.spans.count
        found.said = Array(found.said.prefix { Int($0[0]) < mine })
        let stop = min(total, Int(found.said.last![2] / 20) + 5)
        let alone = fit(phrases[ayah - 1].phrase, at, stop) // its own cost
        keep(ayah, alone, skip: phrases[ayah - 1].skip)
        at = stop
    }
} else {
    for row in times {
        let (phrase, skip) = ayahPhrase(Int(row[0]))
        keep(Int(row[0]), fit(phrase, max(0, Int(row[1] / 20) - 10), min(total, Int(row[2] / 20) + 10)), skip: skip)
    }
}
try JSONSerialization.data(withJSONObject: out).write(to: URL(fileURLWithPath: a[6]))
