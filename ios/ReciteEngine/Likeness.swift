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
    /// How much worse the teacher's sounds fit this recording than its own best reading (0 is a perfect fit).
    private func fit(_ teacher: Listening, own: Double) -> Double {
        guard !teacher.sounds.isEmpty, heard.frames > 0 else { return -.infinity }
        return heard.likelihood(teacher.sounds) - own
    }

    /// The try has to fit the teacher, and to fit the teacher clearly better than anything else on the page. Both limits
    /// grow with the number of sounds, not with the length of the recording, so quiet before and after does not matter.
    ///
    /// Measured on 2,600 tries at 258 letters and words: the teacher's own voice made higher, deeper, softer or echoing,
    /// with fans, talking and knocks behind it, other reciters, and a computer voice. No child's voice was tested.
    /// Averaged over those conditions, 86% of right tries are taken as the same and 9% as close; of tries at something
    /// else on the page 3% and 12%; of plain talk 2% and 26%. Steady noise makes little difference (92% right beside a
    /// loud fan). Other people talking does: 45% the same and 44% close, less when they are nearly as loud.
    public func likeness(to teacher: Listening, among others: [Listening]) -> Likeness {
        guard !isEmpty else { return .nothing }
        let reading = heard.likelihood(sounds), frames = Double(heard.frames), count = Double(teacher.sounds.count)
        let own = fit(teacher, own: reading)
        let lead = own - (others.map { fit($0, own: reading) }.max() ?? -.infinity)
        if own >= -5 * count - 2, lead >= -3 - 0.5 * count { return .same }
        if own >= min(-9 * count - 18, -0.6 * frames), lead >= -12 - 0.8 * count { return .close }
        return .different
    }
}
