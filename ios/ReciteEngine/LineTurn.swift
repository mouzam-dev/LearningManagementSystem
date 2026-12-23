import Accelerate
import Foundation

/// Notices when someone has said their line of a dialogue. `VoiceGate` hears that there is a voice and that it stopped, also
/// next to a fan. With the speech model, what was said counts as well: a pause before the last word is not the end, and
/// people talking nearby are not the learner. 16 kHz mono sound, in pieces of any size.
///
/// Measured with the course's own clips in made-up rooms; learners' voices were not measured.
public struct LineTurn {
    private static let rate = 16000.0
    private let words: [String]
    /// About how many sounds the line has, and how long it takes to say.
    private let full: Double, length: Double
    private var gate: VoiceGate
    private var isVoice = false
    private var heard = 0 // sounds, at the last check
    /// Seconds: heard so far, and when the voice last stopped.
    private var time = 0.0, checked = 0.0, stopped: Double?
    /// Other words than the line's were said, by someone who may not be the learner.
    private var tries = 0
    /// How far each piece of sound was above the room, in decibels.
    private var above: [Double] = []
    /// Whether there was a voice at all: next to a loud fan the model may hear words in the noise.
    private var hadVoice = false
    /// The sound of this turn, with a second or so before the voice began.
    public private(set) var sound: [Float] = []
    /// How loud the voice is, from 0 to 1, for an animation.
    public private(set) var level = 0.0

    /// Which words were said so far, once the model has listened.
    public private(set) var progress = LineProgress()
    /// When each word had been said, in seconds of `sound`; nil for one that was not followed.
    public private(set) var ends: [Double?] = []
    /// When the first and the last thing was said, in seconds of `sound`; nil without the model.
    public private(set) var voice: ClosedRange<Double>?

    /// `room` is how loud it was in the last turn.
    public init(words: [String], room: Float? = nil) {
        self.words = words
        full = Double(max(3, words.reduce(0) { $0 + (Talk.forms($1).first?.count ?? 0) }))
        length = max(0.6, full * 0.075)
        gate = VoiceGate(length: length, room: room)
    }

    public var room: Float { gate.room }
    public var hasStarted: Bool { isVoice || stopped != nil || heard >= 3 }

    /// Takes in the next piece. True once a voice has come and gone, for when there is no model.
    public mutating func add(_ piece: [Float]) -> Bool {
        guard !piece.isEmpty else { return false }
        time += Double(piece.count) / Self.rate
        sound += piece
        // The model takes in 30 s at most.
        if sound.count > 27 * 16000 {
            let extra = sound.count - 27 * 16000, seconds = Double(extra) / Self.rate
            sound.removeFirst(extra)
            ends = ends.map { $0.map { max(0, $0 - seconds) } }
            voice = voice.map { max(0, $0.lowerBound - seconds)...max(0, $0.upperBound - seconds) }
        }
        let event = gate.add(piece)
        switch event {
        case .began:
            (isVoice, hadVoice, stopped) = (true, true, nil)
        case .finished, .silent:
            isVoice = false
            if event == .finished { stopped = time }
            gate = VoiceGate(length: length, room: gate.room)
        case nil: break
        }
        let over = 20 * log10(Double(vDSP.rootMeanSquare(piece)) / Double(gate.room) + 1e-6)
        level = over > 6 ? min(1, max(0.12, over / 32)) : level * 0.6
        above.append(over)
        // Without the model, a little longer: it may only have been a pause.
        return stopped.map { time - $0 >= 0.45 } ?? false
    }

    /// Whether the model should listen again, to `sound`.
    public var isDue: Bool { time - checked >= 0.2 && sound.count >= 8000 }
    public mutating func willCheck() { checked = time }

    /// Takes in what the model heard in `sound` when it had `count` samples. True once the line has been said.
    public mutating func check(_ listening: Listening, count: Int) -> Bool {
        let sounds = Talk.simple(listening.heard.sounds)
        heard = sounds.count
        follow(sounds, at: Double(count) / Self.rate)
        guard sounds.count >= 3 else {
            // Only a noise. A little of it is kept, as a voice may just have begun.
            voice = nil
            forget(before: count - 24000)
            return false
        }
        let times = listening.heard.times
        voice = times.first.flatMap { first in times.last.map { first...max(first, $0) } }
        let quiet = Double(count) / Self.rate - (times.last ?? 0)
        let known = Talk.distances(words, sounds).compactMap { $0 }.map { $0 <= Talk.doubtful }
        let share = Double(known.filter { $0 }.count) / Double(max(1, known.count))
        // Said to its last word.
        if share >= 0.6, known.last ?? true, quiet >= 0.7 { return true }
        guard hadVoice else { return false }
        // Not all of it, or not clearly: whoever is only pausing gets more time.
        let rest = max(quiet, stopped.map { time - $0 + 0.7 } ?? 0)
        let isMine = share >= 0.3, isEnough = Double(sounds.count) >= full * 0.5
        if isMine, rest >= (isEnough ? 1.7 : 2.6) { return true }
        if !isMine, rest >= 2 {
            // A learner who says it very differently is not held up. People talking further away do not stand out as much.
            tries += isEnough ? 1 : 0
            if isEnough || sounds.count >= 5, isNear || tries >= 3 { return true }
            forget(before: count)
            (heard, stopped, above, hadVoice) = (0, nil, [], false)
            (progress, ends, voice) = (LineProgress(), [], nil)
        }
        return false
    }

    /// Goes on word by word, and never back: a word does not lose its colour when the next one is heard.
    private mutating func follow(_ sounds: [Sound], at end: Double) {
        guard sounds.count >= 3 else { return }
        let now = Talk.follow(words, sounds)
        guard now.said >= progress.said else { return }
        if ends.isEmpty { ends = words.map { _ in nil } }
        for word in progress.said..<now.said { ends[word] = end }
        // The last word may only be half said, so it is not marked as different yet.
        let last = now.distances.lastIndex { $0 != nil }
        progress.marks = now.distances.enumerated().map { index, distance in
            let mark = Talk.mark(distance)
            return index == last && mark != .right ? nil : mark
        }
        progress.said = now.said
    }

    /// Whether the voice stood out clearly from the room, as one next to the phone does.
    private var isNear: Bool {
        let loudest = above.sorted().suffix(5)
        return !loudest.isEmpty && loudest.reduce(0, +) / Double(loudest.count) >= Self.near
    }
    static let near = 14.0

    private mutating func forget(before count: Int) {
        if count > 0 { sound.removeFirst(min(count, sound.count)) }
    }
}
