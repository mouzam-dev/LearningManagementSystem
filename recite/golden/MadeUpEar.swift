import Foundation

// Takes the place of ios/ReciteEngine/Ear.swift in the made-up recitations: an ear that needs no model. Every 20 ms of
// "sound" is one number that says what the model would have heard there. MadeUpEar in the Android tests does the same.

struct Heard {
    var sounds: [Sound] = []
    var sure: [Float] = []
    var times: [Double] = []
    var chances: [Float] = []
    var frames = 0
}

public final class Ear {
    static let rate = 16000, labels = 43, lead = 6400
    static let sureness = [0.25, 0.4, 0.55, 0.7, 0.8, 0.9, 0.97, 0.99]
    public init() {}

    /// The sound heard, the next most likely one, and how sure (0...7). Silence is 0.
    static func sample(_ label: Int, _ other: Int, _ sure: Int) -> Float { Float(label + 43 * other + 1849 * sure + 2000) / 20000 }

    func hear(_ audio: [Float]) throws -> Heard {
        var heard = Heard()
        let count = audio.count + 2 * Self.lead
        heard.frames = count / 320
        heard.chances = [Float](repeating: 0, count: heard.frames * Self.labels)
        let step = Double(count) / Double(Self.rate) / Double(heard.frames)
        var last = 0, end = 0.0
        for t in 0..<heard.frames {
            let at = t * 320 + 160 - Self.lead
            let value = audio.indices.contains(at) ? audio[at] : 0
            let code = value == 0 ? 1849 * 7 : Int((value * 20000).rounded()) - 2000
            let label = code % 43, other = code / 43 % 43, sure = Self.sureness[code / 1849]
            for k in 0..<Self.labels { heard.chances[t * Self.labels + k] = Float(log((1 - sure) * 0.1 / 41)) }
            heard.chances[t * Self.labels + other] = Float(log((1 - sure) * 0.9))
            heard.chances[t * Self.labels + label] = Float(log(sure))
            let row = heard.chances[t * Self.labels..<(t + 1) * Self.labels]
            let best = row.indices.max { row[$0] < row[$1] }! - row.startIndex
            if best != 0 {
                end = Double(t + 1) * step - 0.4
                if best != last {
                    heard.sounds.append(Sound(best))
                    heard.sure.append(exp(row[row.startIndex + best]))
                    heard.times.append((Double(t) + 0.5) * step - 0.4)
                }
            }
            last = best
        }
        heard.times.append(end)
        return heard
    }
}
