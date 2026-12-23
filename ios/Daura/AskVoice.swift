import AVFoundation
import Speech
import SwiftUI

/// Turns a spoken question, or a recited ayah, into words for the question field.
@Observable @MainActor
final class AskVoice {
    enum Language: String, CaseIterable, Identifiable {
        case english, urdu, arabic
        var id: String { rawValue }
        var title: String { self == .english ? "English" : self == .urdu ? "Urdu · اردو" : "Arabic · العربية" }
        var locale: Locale { Locale(identifier: self == .english ? "en-US" : self == .urdu ? "ur-IN" : "ar-SA") }
        var hint: String { self == .arabic ? "Ask, or recite part of an ayah" : "Ask your question" }
    }

    private(set) var listening = false
    private(set) var text = ""
    var error: String?
    /// The languages this device can write down.
    private(set) var languages: [Language] = [.english, .arabic]

    @ObservationIgnored private let listener = SpeechListener()
    @ObservationIgnored private var urdu: Task<Void, Never>?
    @ObservationIgnored private var microphone: Microphone?

    /// Urdu needs Apple's newer speech recognition, from iOS 26 and on some devices only.
    func findLanguages() async {
        if #available(iOS 26.0, *), SpeechTranscriber.isAvailable, await SpeechTranscriber.supportedLocale(equivalentTo: Language.urdu.locale) != nil {
            languages = [.english, .urdu, .arabic]
        }
    }

    func start(_ language: Language) async {
        stop()
        (text, error) = ("", nil)
        guard await listener.request() else {
            error = "To ask by voice, allow the microphone and speech recognition for Daura in the Settings app."
            return
        }
        listening = true
        if language == .urdu {
            if #available(iOS 26.0, *) { urdu = Task { await listenInUrdu() } }
            return
        }
        listener.start(locale: language.locale) { [weak self] text, final in
            guard let self, self.listening else { return }
            self.text = text
            if final { self.stop() }
        } onError: { [weak self] message in
            guard let self, self.listening else { return }
            // Silence at the end of a question is not a problem.
            if self.text.isEmpty { self.error = message }
            self.stop()
        }
    }

    func stop() {
        guard listening else { return }
        listening = false
        listener.stop()
        urdu?.cancel()
        urdu = nil
        microphone?.stop()
        microphone = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    @available(iOS 26.0, *)
    private func listenInUrdu() async {
        do {
            guard let locale = await SpeechTranscriber.supportedLocale(equivalentTo: Language.urdu.locale) else { throw Microphone.Unavailable() }
            let transcriber = SpeechTranscriber(locale: locale, preset: .progressiveTranscription)
            // The first time, iOS downloads the language.
            if let download = try await AssetInventory.assetInstallationRequest(supporting: [transcriber]) { try await download.downloadAndInstall() }
            guard let format = await SpeechAnalyzer.bestAvailableAudioFormat(compatibleWith: [transcriber]) else { throw Microphone.Unavailable() }
            try Task.checkCancellation()

            let analyzer = SpeechAnalyzer(modules: [transcriber])
            let (sound, feed) = AsyncStream<AnalyzerInput>.makeStream()
            defer { feed.finish() }
            try AVAudioSession.sharedInstance().setCategory(.record, mode: .measurement, options: .duckOthers)
            try AVAudioSession.sharedInstance().setActive(true, options: .notifyOthersOnDeactivation)
            let microphone = Microphone()
            var converter: AVAudioConverter?
            try microphone.start(bufferSize: 4096) { buffer, _ in
                if converter == nil { converter = AVAudioConverter(from: buffer.format, to: format) }
                guard let converter, let out = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate) + 32) else { return }
                var given = false
                converter.convert(to: out, error: nil) { _, status in
                    status.pointee = given ? .noDataNow : .haveData
                    defer { given = true }
                    return given ? nil : buffer
                }
                if out.frameLength > 0 { feed.yield(AnalyzerInput(buffer: out)) }
            }
            self.microphone = microphone
            try await analyzer.start(inputSequence: sound)
            var settled = ""
            for try await result in transcriber.results {
                let words = String(result.text.characters)
                text = (settled + words).trimmingCharacters(in: .whitespaces)
                if result.isFinal { settled += words + " " }
            }
        } catch {
            guard !Task.isCancelled else { return }
            if text.isEmpty { self.error = "Urdu could not be heard on this \(Device.name). You can type your question." }
        }
        if !Task.isCancelled { stop() }
    }
}
