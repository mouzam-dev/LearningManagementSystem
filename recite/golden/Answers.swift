import Foundation

// How the iPhone's answers are written down, for the Android tests to compare with theirs.

func answers(_ follower: Follower, _ audio: [Float], piece: Int) throws -> [String] {
    var out: [String] = [], from = 0
    while from < audio.count {
        let answer = try follower.feed(Array(audio[from..<min(audio.count, from + piece)]))
        from += piece
        let words = answer.words.map { word -> String in
            let time = word.time.map { String(format: "%.4f:%.4f", $0.lowerBound, $0.upperBound) } ?? "-"
            return "\(word.index)=\(word.level.rawValue)=\(time)=\(word.rules.map(\.rawValue).joined(separator: ","))=\(word.notes.joined(separator: "|"))"
        }
        out.append((["\(answer.state.rawValue) \(answer.done) \(answer.at) \(answer.begun)"] + words).joined(separator: "\t"))
        if answer.state != .listening { break }
    }
    return out
}

/// The answers, each once, with how many times in a row it came.
func brief(_ lines: [String]) -> [String] {
    var out: [(line: String, count: Int)] = []
    for line in lines { if out.last?.line == line { out[out.count - 1].count += 1 } else { out.append((line, 1)) } }
    return out.map { "\($0.count)\t\($0.line)" }
}
