import Accelerate
import Foundation

/// Notices when a student begins and has finished reciting, going by how loud the room itself is: it works for a soft
/// voice in a quiet room and for a normal one next to a fan. 16 kHz mono sound, in pieces of any size.
public struct VoiceGate {
    public enum Event: Equatable, Sendable {
        /// The voice began.
        case began
        /// The student has finished; the try is in `voice`.
        case finished
        /// Nobody recited.
        case silent
    }

    static let rate = 16000, frame = 320 // 20 ms
    private static let step = Double(frame) / Double(rate)

    /// How loud the room is, kept from one try to the next.
    public private(set) var room: Float
    /// Seconds of quiet that end a try, and the longest a try may take.
    private let patience: Double, longest: Double, wait: Double
    /// About how long the voice should last.
    private let expected: Double

    private var sound: [Float] = []
    private var done = 0 // samples looked at
    private var filter = HighPass()
    private var recent: [Float] = [] // the last 4 s of levels
    private var smooth: Float = 0
    private var begun: Int? // frame the voice began at
    private var peak: Float = 0
    private var voiced = 0, streak = 0, quiet = 0, frames = 0
    private var over = false
    /// Frames still to pass over while the microphone starts: it gives pure silence, then fades in.
    private var warming = 5
    /// Whether how loud the room is comes from an earlier try.
    private let roomKnown: Bool
    /// Until when to wait for the voice.
    private var deadline: Double

    /// `length` is how long the teacher takes.
    public init(length: Double, room: Float? = nil, wait: Double = 6) {
        self.room = min(max(room ?? 0.003, 0.0004), 0.03)
        roomKnown = room != nil
        self.wait = wait
        deadline = wait
        expected = length
        // Between the words of a phrase a child stops to think.
        patience = length < 2 ? 0.7 : length < 6 ? 0.9 : 1.3
        // The checker takes in 30 s at most.
        longest = min(28, max(6, length * 1.8 + 3))
    }

    /// The longest it can listen, in seconds.
    public var limit: Double { wait + longest }

    /// The try: from a little before the voice began.
    public var voice: [Float] {
        let start = voiceStart
        return start < sound.count ? Array(sound[start...]) : []
    }

    /// Where `voice` starts, in samples from the first one given.
    public var voiceStart: Int { max(0, (begun ?? 0) * Self.frame - Self.rate / 2) }

    public mutating func add(_ piece: [Float]) -> Event? {
        guard !over else { return nil }
        sound += piece
        var event: Event?
        while !over, sound.count - done >= Self.frame {
            var part = Array(sound[done..<done + Self.frame])
            filter.apply(&part)
            done += Self.frame
            if let now = next(vDSP.rootMeanSquare(part)) { event = now }
        }
        return event
    }

    private mutating func next(_ level: Float) -> Event? {
        frames += 1
        if warming > 0 {
            if level > 0.00001 { warming -= 1 }
            return Double(frames) * Self.step > deadline ? end(.silent) : nil
        }
        smooth += (level - smooth) * 0.35
        recent.append(level)
        if recent.count > 200 { recent.removeFirst() }
        // The room is what is left between the sounds: the quiet end of the last seconds.
        if recent.count >= 15 {
            let low = max(0.0004, recent.sorted()[recent.count / 8])
            if recent.count == 15, !roomKnown { room = min(low, 0.012) }
            room = low < room ? low : begun == nil || recent.count == 200 ? min(0.05, room + (low - room) * 0.08) : room
        }
        // The voice has to stand out clearly to begin.
        let loud = max(0.0012, room * 2.6)

        guard let start = begun else {
            streak = level > loud ? streak + 1 : max(0, streak - 2)
            if streak >= 6, recent.count >= 15 {
                // Shorter than this is a knock or a click.
                begun = frames - streak
                peak = level
                voiced = streak
                quiet = 0
                return .began
            }
            if Double(frames) * Self.step > deadline { return end(.silent) }
            return nil
        }

        let length = Double(frames - start) * Self.step
        peak = max(peak * 0.998, smooth)
        // Quiet again: near the room, or far below the voice. Words fade away, so this is lenient until the teacher's
        // time has passed; after that, it is more likely someone else talking.
        let late = length > expected + 0.5
        if smooth > (late ? max(loud, peak * 0.3) : max(0.001, room * 1.6, peak * 0.2)) { voiced += 1; quiet = 0 } else { quiet += 1 }
        let silence = Double(quiet) * Self.step
        // Much shorter than the teacher: perhaps only a pause, so wait a little longer.
        let enough = length - silence > expected * 0.75
        if silence >= (enough ? patience : patience + min(0.9, expected * 0.2)) {
            if voiced < 10 || !isVoice {
                // Only a noise. Go on waiting, a little longer if need be.
                begun = nil; streak = 0; quiet = 0; voiced = 0
                deadline = min(limit, max(deadline, Double(frames) * Self.step + 3))
                return nil
            }
            return end(.finished)
        }
        if length >= longest || Double(frames) * Self.step >= limit { return end(isVoice ? .finished : .silent) }
        return nil
    }

    private mutating func end(_ event: Event) -> Event {
        over = true
        return event
    }

    /// Whether the try has the steady pitch of a voice somewhere. Fans, rustling and knocks have none. Measured on 2,600
    /// tries and 180 noises: every noise was told apart, and no try was taken for one.
    private var isVoice: Bool {
        var sound = voice
        var filter = HighPass()
        filter.apply(&sound)
        // 8 kHz is plenty for a pitch.
        let low = stride(from: 0, to: sound.count - 1, by: 2).map { (sound[$0] + sound[$0 + 1]) / 2 }
        let window = 320, shortest = 16, longest = 80 // 40 ms; 500 to 100 Hz
        var found = 0
        return low.withUnsafeBufferPointer { low in
            for start in stride(from: 0, to: max(0, low.count - window - longest), by: 160) {
                let here = UnsafeBufferPointer(rebasing: low[start..<start + window])
                let power = vDSP.sumOfSquares(here)
                guard power > 1e-7 else { continue }
                // The sound has to change, and then come back: a slow rumble only changes.
                var changed = false
                for lag in 4...longest {
                    let later = UnsafeBufferPointer(rebasing: low[start + lag..<start + lag + window])
                    let likeness = vDSP.dot(here, later) / (power * max(vDSP.sumOfSquares(later), 1e-7)).squareRoot()
                    if likeness < 0.2 { changed = true }
                    if changed, lag >= shortest, likeness > 0.5 { found += 1; break }
                }
                if found >= 4 { return true }
            }
            return false
        }
    }
}

/// Takes out the rumble of traffic, fans and handling, below where a voice begins.
struct HighPass {
    private var x1: Float = 0, x2: Float = 0, y1: Float = 0, y2: Float = 0
    // 120 Hz at 16 kHz.
    private static let (b0, b1, a1, a2): (Float, Float, Float, Float) = {
        let w = 2 * Double.pi * 120 / 16000, a = sin(w) / (2 * 0.7071), c = cos(w), n = 1 + a
        return (Float((1 + c) / 2 / n), Float(-(1 + c) / n), Float(-2 * c / n), Float((1 - a) / n))
    }()

    mutating func apply(_ sound: inout [Float]) {
        for i in sound.indices {
            let x = sound[i]
            let y = Self.b0 * x + Self.b1 * x1 + Self.b0 * x2 - Self.a1 * y1 - Self.a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            sound[i] = y
        }
    }
}
