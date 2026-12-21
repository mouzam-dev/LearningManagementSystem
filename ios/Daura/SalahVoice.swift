import AVFoundation
import Observation

/// Reads the steps of Learn Salah aloud in a man's voice.
///
/// English uses a voice already on the device. Apple has no Urdu voice, so Urdu is made of recorded clips (see
/// `SalahClips`). When those cannot be downloaded, Apple's Hindi voice says the same sentences from the `spoken`
/// text, which is the Urdu written as it sounds.
@MainActor @Observable
final class SalahVoice: NSObject {
    /// One sentence, and the name of its Urdu clip.
    struct Line {
        var text: SalahText
        var clip: String
    }

    /// Everything asked for has been said. Also true when there is no voice, so nothing waits for one.
    private(set) var finished = true
    private(set) var speaking = false

    @ObservationIgnored private let synthesizer = AVSpeechSynthesizer()
    @ObservationIgnored private var last: ObjectIdentifier?
    @ObservationIgnored private var player: AVAudioPlayer?
    @ObservationIgnored private var reading: Task<Void, Never>?

    override init() {
        super.init()
        synthesizer.delegate = self
    }

    /// A man's voice, the best one the person has: the larger ones are downloaded in the Settings app.
    /// Hindi comes with a woman's voice only, which is used unless a man's has been added.
    private static func voice(for language: SalahLanguage) -> AVSpeechSynthesisVoice? {
        let codes = language == .english ? ["en-GB", "en-US"] : ["hi-IN"]
        let voices = AVSpeechSynthesisVoice.speechVoices().filter {
            // Leaves out the robotic and the joke voices.
            codes.contains($0.language) && $0.identifier.hasPrefix("com.apple.voice.")
        }
        let men = voices.filter { $0.gender == .male }
        return (men.isEmpty ? voices : men).max { $0.quality.rawValue < $1.quality.rawValue }
            ?? AVSpeechSynthesisVoice(language: codes[0])
    }

    /// A new step is coming, and has not been read yet.
    func expect() {
        stop()
        finished = false
    }

    func read(_ lines: [Line], in language: SalahLanguage) {
        expect()
        if language == .english {
            speak(lines, in: language)
        } else {
            reading = Task {
                let clips = try? await SalahClips.shared.fetch(lines.map(\.clip))
                guard !Task.isCancelled else { return }
                if let clips { await play(clips) } else { speak(lines, in: language) }
            }
        }
    }

    func stop() {
        reading?.cancel()
        reading = nil
        player?.stop()
        player = nil
        last = nil
        speaking = false
        synthesizer.stopSpeaking(at: .immediate)
    }

    private func start() {
        MushafAudio.shared.pause()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        speaking = true
    }

    private func play(_ clips: [URL]) async {
        start()
        for clip in clips {
            guard let next = try? AVAudioPlayer(contentsOf: clip) else { continue }
            player = next
            next.play()
            while next.isPlaying, !Task.isCancelled { try? await Task.sleep(for: .seconds(0.1)) }
            if !Task.isCancelled { try? await Task.sleep(for: .seconds(0.35)) }
            // Stopped, perhaps for the next step: what is playing now is no longer this one's to change.
            guard !Task.isCancelled else { return }
        }
        speaking = false
        finished = true
    }

    private func speak(_ lines: [Line], in language: SalahLanguage) {
        guard let voice = Self.voice(for: language), !lines.isEmpty else {
            finished = true
            return
        }
        start()
        for text in lines.map(\.text) {
            let utterance = AVSpeechUtterance(string: language == .english ? Self.pronounceable(text.en) : text.spoken ?? text.ur)
            utterance.voice = voice
            utterance.rate = AVSpeechUtteranceDefaultSpeechRate * 0.9
            utterance.postUtteranceDelay = 0.35
            last = ObjectIdentifier(utterance)
            synthesizer.speak(utterance)
        }
    }

    private static func pronounceable(_ text: String) -> String {
        [("Ruku'", "Rukoo"), ("Sami'allahu", "Sami Allahu"), ("rak'ah", "rakah"), ("Ta'awwuz", "Ta awwuz")]
            .reduce(text) { $0.replacingOccurrences(of: $1.0, with: $1.1) }
    }

    private func ended(_ id: ObjectIdentifier) {
        guard id == last else { return }
        last = nil
        speaking = false
        finished = true
    }
}

extension SalahVoice: AVSpeechSynthesizerDelegate {
    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let id = ObjectIdentifier(utterance)
        Task { @MainActor in ended(id) }
    }
}

/// The Urdu clips of Learn Salah, about 1 MB in all. Each is downloaded the first time it is needed, then kept on the
/// device (Application Support, not backed up to iCloud).
///
/// They were made from the Urdu in salah-steps.json. When that text changes, make them again and raise `version`.
@MainActor
final class SalahClips {
    static let shared = SalahClips()
    private static let version = "ur-1"
    private static let source = URL(string: "https://audio.mujassir.com/salah/\(version)")!

    private var downloads: [String: Task<URL, Error>] = [:]
    private let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("SalahVoice/\(version)", isDirectory: true)

    /// The saved clips, downloading any that are missing.
    func fetch(_ names: [String]) async throws -> [URL] {
        let tasks = names.map(task)
        var files: [URL] = []
        for task in tasks { files.append(try await task.value) }
        return files
    }

    private func task(_ name: String) -> Task<URL, Error> {
        if let running = downloads[name] { return running }
        let task = Task {
            defer { downloads[name] = nil }
            return try await file(name)
        }
        downloads[name] = task
        return task
    }

    private func file(_ name: String) async throws -> URL {
        let file = folder.appendingPathComponent("\(name).m4a")
        if FileManager.default.fileExists(atPath: file.path) { return file }
        let temp = try await Download.file(Self.source.appendingPathComponent("\(name).m4a")) { _ in }
        // A website may answer with a page of its own, so look at the file itself: MPEG-4 has "ftyp" at byte 4.
        guard let head = try? FileHandle(forReadingFrom: temp).read(upToCount: 8), head.count == 8,
              head.dropFirst(4) == Data("ftyp".utf8) else {
            try? FileManager.default.removeItem(at: temp)
            throw URLError(.badServerResponse)
        }
        try Download.makeFolder(folder)
        try FileManager.default.moveItem(at: temp, to: file)
        return file
    }
}
