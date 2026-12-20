import Accelerate
import CoreML

/// What the model heard.
struct Heard {
    var sounds: [Sound] = []
    var sure: [Float] = []    // per sound
    var times: [Double] = []  // per sound, in seconds, and then the end of the last one
    var chances: [Float] = [] // log-probabilities: frames × Ear.labels
    var frames = 0
}

/// Turns recited audio into sounds. Model: HisnLabs Tajweed v2, converted by recite/export_model_ios.py.
public final class Ear {
    static let rate = 16000, labels = 43
    private static let lead = 6400, size = 400, hop = 160, bins = 201, bands = 80
    private let model: MLModel

    public init(model url: URL) throws {
        let options = MLModelConfiguration()
        // Measured on an iPhone 17 Pro: the processor loads the model in 0.1 s and takes 13 ms a check. The graphics
        // chip took 6 s and 35 ms, as the sound has another length every time, and may not be used in the background.
        options.computeUnits = .cpuOnly
        model = try MLModel(contentsOf: url, configuration: options)
    }

    func hear(_ audio: [Float]) throws -> Heard {
        let silence = [Float](repeating: 0, count: Self.lead)
        let padded = silence + audio + silence
        let (picture, width) = Self.mel(padded)
        let input = try MLMultiArray(shape: [1, NSNumber(value: Self.bands), NSNumber(value: width)], dataType: .float32)
        input.withUnsafeMutableBytes { bytes, _ in
            picture.withUnsafeBytes { bytes.copyMemory(from: UnsafeRawBufferPointer($0)) }
        }
        let answer = try model.prediction(from: MLDictionaryFeatureProvider(dictionary: ["mel": input]))
        guard let output = answer.featureValue(for: "logprobs")?.multiArrayValue else { throw CocoaError(.featureUnsupported) }

        var heard = Heard()
        heard.chances = MLShapedArray<Float>(converting: output).scalars
        heard.frames = heard.chances.count / Self.labels
        let step = Double(padded.count) / Double(Self.rate) / Double(heard.frames), lead = Double(Self.lead) / Double(Self.rate)
        var last = 0, end = 0.0
        for t in 0..<heard.frames {
            let row = heard.chances[t * Self.labels..<(t + 1) * Self.labels]
            let best = row.indices.max { row[$0] < row[$1] }! - row.startIndex
            if best != 0 {
                end = Double(t + 1) * step - lead
                if best != last {
                    heard.sounds.append(Sound(best))
                    heard.sure.append(exp(row[row.startIndex + best]))
                    heard.times.append((Double(t) + 0.5) * step - lead)
                }
            }
            last = best
        }
        heard.times.append(end)
        return heard
    }

    // MARK: The sound picture Whisper models take in: 80 bands, 100 frames a second

    private static let window: [Float] = (0..<size).map { Float(0.5 - 0.5 * cos(2 * Double.pi * Double($0) / Double(size))) }

    /// Cosine and sine waves, each already shaped by the window: size × (2 × bins).
    private static let waves: [Float] = {
        var out = [Float](repeating: 0, count: size * bins * 2)
        for n in 0..<size {
            for k in 0..<bins {
                let angle = 2 * Double.pi * Double(n * k % size) / Double(size)
                out[n * bins * 2 + k] = Float(cos(angle)) * window[n]
                out[n * bins * 2 + bins + k] = Float(sin(angle)) * window[n]
            }
        }
        return out
    }()

    /// Whisper's mel scale, even steps up to 1 kHz and logarithmic above it: bins × bands.
    private static let filters: [Float] = {
        let hz = (0..<bands + 2).map { i -> Double in
            let mel = 45.245640471924965 * Double(i) / Double(bands + 1)
            return mel < 15 ? mel * 200 / 3 : 1000 * exp(log(6.4) / 27 * (mel - 15))
        }
        var out = [Float](repeating: 0, count: bins * bands)
        for b in 0..<bands {
            for k in 0..<bins {
                let f = Double(k) * Double(rate) / Double(size)
                let up = (f - hz[b]) / (hz[b + 1] - hz[b]), down = (hz[b + 2] - f) / (hz[b + 2] - hz[b + 1])
                out[k * bands + b] = Float(max(0, min(up, down)) * 2 / (hz[b + 2] - hz[b]))
            }
        }
        return out
    }()

    /// bands × width, and the width (even, 30 s at most).
    static func mel(_ audio: [Float]) -> ([Float], Int) {
        let half = size / 2, width = min(3000, audio.count / hop / 2 * 2)
        let padded = (1...half).reversed().map { audio[$0] } + audio + (1...half).map { audio[audio.count - 1 - $0] }
        var frames = [Float](repeating: 0, count: width * size)
        frames.withUnsafeMutableBufferPointer { out in
            padded.withUnsafeBufferPointer { sound in
                for t in 0..<audio.count / hop where t < width {
                    (out.baseAddress! + t * size).update(from: sound.baseAddress! + t * hop, count: size)
                }
            }
        }
        var parts = [Float](repeating: 0, count: width * bins * 2)
        vDSP_mmul(frames, 1, waves, 1, &parts, 1, vDSP_Length(width), vDSP_Length(bins * 2), vDSP_Length(size))
        var power = [Float](repeating: 0, count: width * bins)
        for t in 0..<width {
            for k in 0..<bins {
                let re = parts[t * bins * 2 + k], im = parts[t * bins * 2 + bins + k]
                power[t * bins + k] = re * re + im * im
            }
        }
        var bandsByTime = [Float](repeating: 0, count: width * bands)
        vDSP_mmul(power, 1, filters, 1, &bandsByTime, 1, vDSP_Length(width), vDSP_Length(bands), vDSP_Length(bins))
        for i in bandsByTime.indices { bandsByTime[i] = log10(max(bandsByTime[i], 1e-10)) }
        let floor = (bandsByTime.max() ?? 0) - 8
        var picture = [Float](repeating: 0, count: width * bands)
        for t in 0..<width {
            for b in 0..<bands { picture[b * width + t] = (max(bandsByTime[t * bands + b], floor) + 4) / 4 }
        }
        return (picture, width)
    }
}

extension Heard {
    /// CTC forward score: how well the audio fits these sounds.
    func likelihood(_ script: [Sound]) -> Double {
        let n = 2 * script.count + 1
        var labels = [Int](repeating: 0, count: n)
        for (i, sound) in script.enumerated() { labels[2 * i + 1] = Int(sound) }
        func add(_ x: Double, _ y: Double) -> Double {
            let high = max(x, y), low = min(x, y)
            return low == -.infinity ? high : high + log1p(exp(low - high))
        }
        var a = [Double](repeating: -.infinity, count: n), b = a
        for i in 0..<min(2, n) { a[i] = Double(chances[labels[i]]) }
        for t in 1..<max(1, frames) {
            let row = t * Ear.labels
            for i in 0..<n {
                var sum = a[i]
                if i >= 1 { sum = add(sum, a[i - 1]) }
                // A blank may be skipped between two different sounds.
                if i >= 3, i % 2 == 1, labels[i] != labels[i - 2] { sum = add(sum, a[i - 2]) }
                b[i] = sum + Double(chances[row + labels[i]])
            }
            swap(&a, &b)
        }
        return n > 1 ? add(a[n - 1], a[n - 2]) : a[0]
    }
}
