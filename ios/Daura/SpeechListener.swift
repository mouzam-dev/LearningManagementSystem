import AVFoundation
import Speech

/// Turns microphone speech into text, used to follow a recitation.
final class SpeechListener {
    private let microphone = Microphone()
    private let lock = NSLock()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var recognizer: SFSpeechRecognizer?
    private var generation = 0
    private var onText: ((String, Bool) -> Void)?
    private var onError: ((String) -> Void)?
    /// True when this language is recognised on the iPhone itself, which is faster and needs no network.
    private(set) var onDevice = false
    /// Words the recogniser should expect, such as the next words of an ayah.
    var contextualStrings: [String] = []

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
            onError("Speech recognition is not available for this language on this \(Device.name).")
            return
        }
        self.recognizer = recognizer
        self.onText = onText
        self.onError = onError
        onDevice = recognizer.supportsOnDeviceRecognition
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.record, mode: .measurement, options: .duckOthers)
            try session.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            onError("The microphone could not start.")
            return
        }
        beginRecognition()
        do {
            try microphone.start(bufferSize: 1024) { [weak self] buffer, _ in
                guard let self else { return }
                self.lock.lock()
                let request = self.request
                self.lock.unlock()
                request?.append(buffer)
            }
        } catch {
            onError("The microphone could not start.")
            stop()
        }
    }

    /// Ends the current sentence and starts a fresh one on the same microphone stream, so no audio is lost.
    func rollover() {
        guard microphone.isRunning else { return }
        beginRecognition()
    }

    private func beginRecognition() {
        guard let recognizer else { return }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        request.taskHint = .dictation
        request.addsPunctuation = true
        request.requiresOnDeviceRecognition = onDevice
        if !contextualStrings.isEmpty { request.contextualStrings = contextualStrings }
        lock.lock()
        let old = self.request
        self.request = request
        lock.unlock()
        old?.endAudio()
        task?.cancel()
        generation += 1
        let current = generation
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            let text = result?.bestTranscription.formattedString
            let final = result?.isFinal ?? false
            let failed = error != nil && result == nil
            DispatchQueue.main.async {
                guard let self, current == self.generation else { return }
                if let text, !text.isEmpty { self.onText?(text, final) }
                if failed { self.onError?("Listening stopped. Tap start to try again.") }
            }
        }
    }

    func stop() {
        generation += 1
        microphone.stop()
        lock.lock()
        let old = request
        request = nil
        lock.unlock()
        old?.endAudio()
        task?.cancel()
        task = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
