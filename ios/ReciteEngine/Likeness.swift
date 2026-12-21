import Foundation

/// How a student's try compares with the teacher's recording of the same letter or line.
public enum Likeness: String, Sendable {
    /// It fits the teacher, at least as well as anything else on the page.
    case same
    /// Near, but another letter on the page fits better, or the sounds are a little off.
    case close
    /// Clearly another sound.
    case different
    /// Nothing the model could hear as a sound.
    case nothing
}

/// One recording as the model heard it: a teacher's, or a student's try.
public struct Listening: @unchecked Sendable {
    let heard: Heard
    let sounds: [Sound]
    public var isEmpty: Bool { sounds.isEmpty }
}

extension Ear {
    /// 16 kHz mono sound, -1...1.
    public func listen(_ audio: [Float]) throws -> Listening {
        let heard = try hear(audio)
        return Listening(heard: heard, sounds: brief(heard.sounds))
    }
}

extension Listening {
    /// Per frame, how much worse the teacher's sounds fit this recording than its own best reading (0 is a perfect fit).
    func fit(_ teacher: Listening) -> Double {
        guard !teacher.sounds.isEmpty, heard.frames > 0 else { return -99 }
        return (heard.likelihood(teacher.sounds) - heard.likelihood(sounds)) / Double(heard.frames)
    }

    /// Measured on the Qaida's own recordings (lesson 1 letters against each other and another voice): with these limits
    /// 71 of 72 right letters were taken as the same and 1 as close; of other letters, 4% passed as the same (mostly ones
    /// that sound alike), 10% as close and 86% as different.
    public func likeness(to teacher: Listening, among others: [Listening]) -> Likeness {
        guard !isEmpty else { return .nothing }
        let own = fit(teacher)
        let best = others.map { fit($0) }.max() ?? -99
        if own >= -0.3, own >= best - 0.05 { return .same }
        if own >= -0.6, own >= best - 0.1 { return .close }
        return .different
    }
}
