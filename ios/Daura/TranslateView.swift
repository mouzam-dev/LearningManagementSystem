import AVFoundation
import Speech
import SwiftUI
import Translation

struct TranslateLine: Identifiable {
    var id = UUID()
    var heard: String
    var text: String
    var ayah: String?
}

struct TranslateView: View {
    @State private var from = "ar"
    @State private var to = "en"
    @State private var listening = false
    @State private var live = ""
    @State private var lines: [TranslateLine] = []
    @State private var note = "Hold the phone and start. Speech stays on this iPhone."
    @State private var configuration: TranslationSession.Configuration?
    @State private var pending = ""
    @State private var speech = SpeechListener()

    private let sources = [("ar", "Arabic"), ("ur", "Urdu"), ("en", "English")]
    private let targets = [("en", "English"), ("ur", "اردو"), ("hi", "हिन्दी"), ("bn", "বাংলা"), ("id", "Bahasa"), ("tr", "Türkçe"), ("fr", "Français"), ("ar", "العربية")]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Picker("From", selection: $from) {
                    ForEach(sources, id: \.0) { Text($0.1).tag($0.0) }
                }
                .disabled(listening)
                Picker("To", selection: $to) {
                    ForEach(targets, id: \.0) { Text($0.1).tag($0.0) }
                }
                .disabled(listening)
            }

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 12) {
                    ForEach(lines) { line in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(line.heard).foregroundStyle(Palette.muted)
                            Text(line.text).font(.title3)
                            if let ayah = line.ayah {
                                Text(ayah).font(.caption).foregroundStyle(Palette.green)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding()
                        .background(Palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                    }
                    if !live.isEmpty {
                        Text(live).italic().foregroundStyle(Palette.muted)
                    }
                    if lines.isEmpty && live.isEmpty {
                        Text(note).foregroundStyle(Palette.muted).padding(.top, 40)
                    }
                }
            }

            Button(listening ? "Stop" : "Start listening") {
                Task { await toggle() }
            }
            .buttonStyle(.borderedProminent)
            .frame(maxWidth: .infinity)
        }
        .padding()
        .dauraScreen()
        .navigationTitle("Live translate")
        .translationTask(configuration) { session in
            guard !pending.isEmpty else { return }
            let heard = pending
            pending = ""
            do {
                let response = try await session.translate(heard)
                var text = fixTerms(response.targetText, heard: heard, to: to)
                var ayah: String?
                if from == "ar" {
                    ayah = await matchAyah(heard)
                    if let ayah, to == "en" { text = ayah }
                }
                lines.append(TranslateLine(heard: heard, text: text, ayah: ayah == text ? nil : ayah))
            } catch {
                note = "Translation needs the language pack. iOS will ask to download it."
                lines.append(TranslateLine(heard: heard, text: heard, ayah: nil))
            }
        }
        .onDisappear { speech.stop(); listening = false }
    }

    private func toggle() async {
        if listening {
            speech.stop()
            listening = false
            if !live.isEmpty { queue(live); live = "" }
            return
        }
        let speechOK = await speech.request()
        guard speechOK else {
            note = "Speech recognition is off. Allow it in Settings."
            return
        }
        listening = true
        note = "Listening…"
        speech.start(locale: locale(for: from)) { text, final in
            live = text
            if final, text.split(separator: " ").count >= 2 {
                queue(text)
                live = ""
            }
        } onError: { message in
            note = message
            listening = false
        }
    }

    private func queue(_ text: String) {
        pending = text
        configuration = TranslationSession.Configuration(
            source: Locale.Language(identifier: from),
            target: Locale.Language(identifier: to)
        )
        configuration?.invalidate()
    }

    private func locale(for code: String) -> Locale {
        switch code {
        case "ar": Locale(identifier: "ar-SA")
        case "ur": Locale(identifier: "ur-PK")
        default: Locale(identifier: "en-US")
        }
    }

    private func matchAyah(_ text: String) async -> String? {
        let trimmed = String(text.prefix(400))
        guard trimmed.count >= 2 else { return nil }
        let url = API.url("library/ayah", query: ["text": trimmed])
        guard let (data, response) = try? await APIClient().data(url), response.statusCode == 200 else { return nil }
        guard let hit = try? JSONDecoder().decode(QuranHit.self, from: data) else { return nil }
        return "\(hit.surahName) \(hit.surah):\(hit.ayah) — \(hit.textEn)"
    }

    private func fixTerms(_ text: String, heard: String, to: String) -> String {
        var result = text
        if to == "en" {
            result = result.replacingOccurrences(of: "Allaah", with: "Allah")
            result = result.replacingOccurrences(of: "God's", with: "Allah's")
            result = result.replacingOccurrences(of: "God", with: "Allah")
        }
        if to == "ur" {
            result = result.replacingOccurrences(of: "خدا", with: "اللہ")
        }
        return result
    }
}

final class SpeechListener {
    private let engine = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    func request() async -> Bool {
        let speech = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0 == .authorized) }
        }
        let mic = await AVAudioApplication.requestRecordPermission()
        return speech && mic
    }

    func start(locale: Locale, onText: @escaping (String, Bool) -> Void, onError: @escaping (String) -> Void) {
        stop()
        guard let recognizer = SFSpeechRecognizer(locale: locale), recognizer.isAvailable else {
            onError("Speech recognition is not available for this language on this iPhone.")
            return
        }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        self.request = request
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.record, mode: .measurement, options: .duckOthers)
            try session.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            onError("The microphone could not start.")
            return
        }
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
            request.append(buffer)
        }
        engine.prepare()
        do { try engine.start() } catch {
            onError("The microphone could not start.")
            return
        }
        task = recognizer.recognitionTask(with: request) { result, error in
            if let result {
                let text = result.bestTranscription.formattedString
                DispatchQueue.main.async { onText(text, result.isFinal) }
            }
            if error != nil {
                DispatchQueue.main.async { onError("Listening stopped. Tap start to try again.") }
            }
        }
    }

    func stop() {
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
