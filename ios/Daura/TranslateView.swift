import AVFoundation
import Speech
import SwiftUI
import Translation
import UIKit

struct TranslateLine: Identifiable {
    var id = UUID()
    var heard: String
    var text: String
    var ayah: String?
    /// For English, a recognised ayah replaces the machine translation.
    var ayahIsMain = false
    /// Still waiting for the full sentence's translation.
    var pending = false

    var shown: String { ayahIsMain ? (ayah ?? text) : text }
}

/// Feeds text to the one translation session the screen keeps open, so each sentence translates at once
/// instead of waiting for a new session to start.
final class TranslateQueue {
    struct Job {
        var text: String
        /// The finished line this belongs to, or nil for the live sentence still being spoken.
        var line: UUID?
    }

    private var continuation: AsyncStream<Job>.Continuation?
    private var waiting: [Job] = []

    func stream() -> AsyncStream<Job> {
        continuation?.finish()
        let (stream, continuation) = AsyncStream.makeStream(of: Job.self)
        self.continuation = continuation
        waiting.forEach { continuation.yield($0) }
        waiting = []
        return stream
    }

    func send(_ job: Job) {
        if let continuation { continuation.yield(job) } else { waiting.append(job) }
    }
}

struct TranslateView: View {
    @State private var from = "ar"
    @State private var to = "en"
    @State private var listening = false
    @State private var live = ""
    @State private var liveTranslation = ""
    @State private var lines: [TranslateLine] = []
    @State private var note: String?
    @State private var configuration: TranslationSession.Configuration?
    @State private var queue = TranslateQueue()
    @State private var pause: Task<Void, Never>?
    @State private var errors: [Date] = []
    /// Words of the running transcript already turned into cards. Recognition keeps running across
    /// sentences (restarting it each time made iOS cancel the new one), so each card is the words after these.
    @State private var usedWords = 0
    @State private var heardWords = 0
    @State private var speech = SpeechListener()
    @State private var statuses: [String: LanguageAvailability.Status] = [:]
    @State private var preparing = false
    /// Set when the pair says it's downloaded but a test translation still fails.
    @State private var translateError: String?
    @State private var showPackHelp = false
    @State private var speaker = AVSpeechSynthesizer()
    @AppStorage("translate.largeText") private var largeText = false
    @Environment(\.scenePhase) private var scenePhase

    private let sources = [("ar", "Arabic"), ("en", "English")]
    private let targets = [("en", "English"), ("hi", "हिन्दी"), ("id", "Bahasa"), ("tr", "Türkçe"), ("fr", "Français"), ("ar", "العربية")]

    private var fromName: String { sources.first { $0.0 == from }?.1 ?? from }
    private var toName: String { targets.first { $0.0 == to }?.1 ?? to }
    private var canSwap: Bool { sources.contains { $0.0 == to } && targets.contains { $0.0 == from } && from != to }
    private var pairStatus: LanguageAvailability.Status? { from == to ? .unsupported : statuses[to] }

    private enum PackState { case checking, ready, needsDownload, downloading, failed, unsupported }

    private var packState: PackState {
        guard let status = pairStatus else { return .checking }
        if status == .unsupported { return .unsupported }
        if preparing { return .downloading }
        if status == .installed { return translateError == nil ? .ready : .failed }
        return .needsDownload
    }

    /// Translation only runs once the pair's language packs are on the iPhone.
    private var canTranslate: Bool { packState == .ready }
    private var fromRTL: Bool { from == "ar" }
    private var toRTL: Bool { to == "ar" }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 14) {
                    if lines.isEmpty && !listening { emptyState }
                    ForEach(lines) { line in
                        lineCard(line).id(line.id)
                    }
                    if listening || !live.isEmpty {
                        liveCard.id("live")
                    }
                }
                .padding(.horizontal)
                .padding(.top, 6)
                .padding(.bottom, 24)
            }
            .onChange(of: lines.count) { _, _ in
                withAnimation {
                    if listening { proxy.scrollTo("live", anchor: .bottom) } else { proxy.scrollTo(lines.last?.id, anchor: .bottom) }
                }
            }
            .onChange(of: liveTranslation) { _, _ in proxy.scrollTo("live", anchor: .bottom) }
            .onChange(of: live) { _, _ in proxy.scrollTo("live", anchor: .bottom) }
        }
        .safeAreaInset(edge: .top, spacing: 0) { header }
        .safeAreaInset(edge: .bottom, spacing: 0) { micBar }
        .dauraScreen()
        .navigationTitle("Translate")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) { moreMenu }
            ToolbarItem(placement: .topBarTrailing) { ProfileButton() }
        }
        .translationTask(configuration) { session in
            let pair = "\(from)→\(to)"
            translateLog("session \(pair), preparing \(preparing)")
            // "Downloaded" isn't proof: try a real phrase first, and fetch whatever is missing if it fails.
            let probe = from == "ar" ? "السلام عليكم" : "Peace be upon you"
            do {
                if preparing { try await session.prepareTranslation() }
                let result = try await session.translate(probe)
                translateLog("probe \(pair) ok: \(result.targetText)")
                translateError = nil
            } catch {
                translateLog("probe \(pair) failed: \(error)")
                do {
                    try await session.prepareTranslation()
                    _ = try await session.translate(probe)
                    translateError = nil
                } catch {
                    translateLog("prepare \(pair) failed: \(error)")
                    translateError = error.localizedDescription
                    if preparing { showPackHelp = true }
                }
            }
            preparing = false
            await refreshStatuses()
            for await job in queue.stream() {
                // A live sentence that has moved on since is not worth translating.
                if job.line == nil && job.text != live { continue }
                do {
                    let translated = try await session.translate(job.text).targetText
                    apply(translated, to: job)
                } catch {
                    translateLog("translate \(pair) failed: \(error)")
                    translateError = error.localizedDescription
                    apply(nil, to: job)
                }
            }
        }
        .task(id: from) {
            translateError = nil
            await refreshStatuses()
        }
        .onChange(of: to) { _, _ in
            translateError = nil
            configureIfReady()
        }
        .onChange(of: scenePhase) { _, phase in
            // Back from Settings with a pack downloaded.
            if phase == .active { Task { await refreshStatuses() } }
        }
        .alert("Download \(languageName(to)) for translation", isPresented: $showPackHelp) {
            Button("Try Again") { download() }
            Button("Open Settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            Button("Not Now", role: .cancel) {}
        } message: {
            Text("Translation runs on your iPhone, so it needs the \(languageName(from)) and \(languageName(to)) language packs.\n\nIn Settings, go to Apps › Translate › Downloaded Languages, download both, then come back here.")
        }
        .onDisappear { stopListening() }
    }

    // MARK: Header

    private var header: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                languageMenu(title: "From", name: fromName, options: sources, selection: $from, showsStatus: false)
                Button {
                    withAnimation(.snappy) { swap(&from, &to) }
                } label: {
                    Image(systemName: "arrow.left.arrow.right")
                        .font(.body.weight(.semibold))
                        .frame(width: 40, height: 40)
                        .background(Palette.card, in: Circle())
                }
                .buttonStyle(.plain)
                .foregroundStyle(canSwap && !listening ? Palette.green : Color(uiColor: .tertiaryLabel))
                .disabled(!canSwap || listening)
                .accessibilityLabel("Swap languages")
                languageMenu(title: "To", name: toName, options: targets, selection: $to, showsStatus: true)
            }
            packStatus
        }
        .padding(.horizontal)
        .padding(.top, 4)
        .padding(.bottom, 10)
        .background(.bar)
    }

    @ViewBuilder private var packStatus: some View {
        let state = packState
        HStack(spacing: 8) {
            switch state {
            case .ready:
                Image(systemName: "checkmark.circle.fill").foregroundStyle(Palette.green)
                Text("Ready · translates on this iPhone, even offline")
            case .needsDownload, .downloading:
                Image(systemName: "arrow.down.circle.fill").foregroundStyle(.orange)
                Text(state == .downloading
                     ? "Downloading \(languageName(to))…"
                     : "\(languageName(to)) needs a one-time download")
                Spacer(minLength: 4)
                Button {
                    download()
                } label: {
                    if state == .downloading { ProgressView().controlSize(.small) } else { Text("Download").fontWeight(.semibold) }
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
                .tint(.orange)
                .disabled(state == .downloading || listening)
            case .failed:
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
                Text("\(languageName(to)) isn't translating: \(translateError ?? "unknown error")")
                    .lineLimit(2)
                Spacer(minLength: 4)
                Button { download() } label: { Text("Fix").fontWeight(.semibold) }
                    .buttonStyle(.borderedProminent)
                    .buttonBorderShape(.capsule)
                    .controlSize(.small)
                    .tint(.orange)
                    .disabled(listening)
            case .unsupported:
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
                Text(from == to
                     ? "Pick two different languages."
                     : "This iPhone can't translate \(languageName(from)) to \(languageName(to)). You'll see the words as they're heard.")
            case .checking:
                ProgressView().controlSize(.small)
                Text("Checking languages…")
            }
        }
        .font(.footnote)
        .foregroundStyle(Palette.muted)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(Palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .animation(.default, value: state)
    }

    private func languageMenu(title: String, name: String, options: [(String, String)], selection: Binding<String>, showsStatus: Bool) -> some View {
        Menu {
            ForEach(options, id: \.0) { option in
                Button {
                    selection.wrappedValue = option.0
                } label: {
                    if selection.wrappedValue == option.0 {
                        Label(option.1, systemImage: "checkmark")
                    } else {
                        Text(option.1)
                    }
                    if showsStatus, let subtitle = statusSubtitle(option.0) { Text(subtitle) }
                }
            }
        } label: {
            VStack(spacing: 1) {
                Text(title).font(.caption2.weight(.medium)).foregroundStyle(Palette.muted)
                HStack(spacing: 4) {
                    Text(name).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                    Image(systemName: "chevron.down").font(.caption2.weight(.bold)).foregroundStyle(Palette.muted)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .disabled(listening)
        .accessibilityLabel("\(title) \(name)")
    }

    private func statusSubtitle(_ code: String) -> String? {
        if code == from { return "Same as From" }
        switch statuses[code] {
        case .installed?: return "Downloaded"
        case .supported?: return "Download needed"
        case .unsupported?: return "Not available on iPhone"
        default: return nil
        }
    }

    private var moreMenu: some View {
        Menu {
            Toggle(isOn: $largeText) { Label("Large Text", systemImage: "textformat.size") }
            if !lines.isEmpty {
                ShareLink(item: lines.map { "\($0.heard)\n\($0.shown)" }.joined(separator: "\n\n")) {
                    Label("Share Transcript", systemImage: "square.and.arrow.up")
                }
                Button(role: .destructive) {
                    withAnimation { lines = [] }
                } label: {
                    Label("Clear Transcript", systemImage: "trash")
                }
                .disabled(listening)
            }
        } label: {
            Image(systemName: "ellipsis")
        }
        .accessibilityLabel("More")
    }

    // MARK: Transcript

    private var emptyState: some View {
        VStack(spacing: 14) {
            Image(systemName: "waveform.and.mic")
                .font(.system(size: 46, weight: .medium))
                .foregroundStyle(Palette.green)
                .padding(22)
                .background(Palette.green.opacity(0.1), in: Circle())
            Text("\(languageName(from)) → \(languageName(to))")
                .font(.title3.weight(.semibold))
                .foregroundStyle(Palette.ink)
            Text("Hear a khutbah or a talk and read it in your language as it's spoken. Ayat are recognised and shown with their reference.")
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
        }
        .padding(.top, 56)
        .padding(.horizontal, 24)
    }

    private func lineCard(_ line: TranslateLine) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            tag(languageName(from), color: Palette.muted)
            heardText(line.heard, prominent: !line.pending && line.shown.isEmpty)
            if line.pending {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("Translating…").font(.footnote).foregroundStyle(Palette.muted)
                }
            } else if !line.shown.isEmpty {
                Divider()
                tag(languageName(to), color: Palette.green)
                translatedText(line.shown)
                if let ayah = line.ayah, !line.ayahIsMain {
                    Label(ayah, systemImage: "book.fill")
                        .font(.caption)
                        .foregroundStyle(Palette.green)
                }
                HStack(spacing: 4) {
                    Spacer()
                    Button { speak(line.shown) } label: {
                        Image(systemName: "speaker.wave.2.fill").frame(width: 36, height: 32)
                    }
                    .disabled(listening)
                    .accessibilityLabel("Play translation")
                    Button { UIPasteboard.general.string = line.shown } label: {
                        Image(systemName: "doc.on.doc").frame(width: 36, height: 32)
                    }
                    .accessibilityLabel("Copy translation")
                }
                .font(.subheadline)
                .foregroundStyle(Palette.green)
            }
        }
        .card(padding: 16, radius: 20)
        .textSelection(.enabled)
    }

    private var liveCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "waveform")
                    .symbolEffect(.variableColor.iterative, isActive: listening)
                Text(live.isEmpty ? "Listening in \(languageName(from))…" : languageName(from))
            }
            .font(.caption.weight(.semibold))
            .foregroundStyle(Palette.green)
            if !live.isEmpty {
                heardText(live, prominent: !canTranslate)
                if canTranslate && !liveTranslation.isEmpty {
                    Divider()
                    tag(languageName(to), color: Palette.green)
                    translatedText(liveTranslation)
                        .contentTransition(.interpolate)
                        .animation(.easeOut(duration: 0.15), value: liveTranslation)
                }
            }
        }
        .card(padding: 16, radius: 20)
        .overlay {
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(Palette.green.opacity(0.4), lineWidth: 1.5)
        }
    }

    private func tag(_ text: String, color: Color) -> some View {
        Text(text.uppercased())
            .font(.caption2.weight(.semibold))
            .tracking(0.6)
            .foregroundStyle(color)
    }

    private func heardText(_ text: String, prominent: Bool) -> some View {
        Text(text)
            .font(prominent ? (largeText ? .title.weight(.semibold) : .title3.weight(.medium)) : (largeText ? .title3 : .subheadline))
            .foregroundStyle(prominent ? Palette.ink : Palette.muted)
            .frame(maxWidth: .infinity, alignment: fromRTL ? .trailing : .leading)
            .multilineTextAlignment(fromRTL ? .trailing : .leading)
    }

    private func translatedText(_ text: String) -> some View {
        Text(text)
            .font(largeText ? .largeTitle.weight(.semibold) : .title2.weight(.semibold))
            .foregroundStyle(Palette.ink)
            .frame(maxWidth: .infinity, alignment: toRTL ? .trailing : .leading)
            .multilineTextAlignment(toRTL ? .trailing : .leading)
    }

    // MARK: Microphone

    private var micBar: some View {
        VStack(spacing: 6) {
            Button {
                Task { await toggle() }
            } label: {
                ZStack {
                    if listening { PulseRings(color: .red) }
                    Circle()
                        .fill(listening ? Color.red : Palette.green)
                        .frame(width: 74, height: 74)
                        .shadow(color: (listening ? Color.red : Palette.green).opacity(0.35), radius: 10, y: 4)
                    Image(systemName: listening ? "stop.fill" : "mic.fill")
                        .font(.system(size: 28, weight: .semibold))
                        .foregroundStyle(.white)
                        .contentTransition(.symbolEffect(.replace))
                }
                .frame(width: 108, height: 96)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(listening ? "Stop listening" : "Start listening")
            .sensoryFeedback(.impact(weight: .medium), trigger: listening)
            Text(micCaption)
                .font(.footnote)
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
                .padding(.horizontal)
        }
        .frame(maxWidth: .infinity)
        .padding(.bottom, 8)
        .background(.bar)
    }

    private var micCaption: String {
        if listening { return speech.onDevice ? "Listening · recognised on this iPhone" : "Listening" }
        return note ?? "Tap to start listening"
    }

    // MARK: Listening

    private func toggle() async {
        if listening {
            stopListening()
            return
        }
        let speechOK = await speech.request()
        guard speechOK else {
            note = "Speech recognition is off. Allow it in Settings."
            return
        }
        note = nil
        errors = []
        // Listen straight away: the words heard show at once, and once the pack is in, sentences translate.
        if packState == .needsDownload { download() }
        usedWords = 0
        heardWords = 0
        listening = true
        speech.start(locale: locale(for: from)) { text, final in
            heard(text, final: final)
        } onError: { message in
            recover(message)
        }
    }

    /// Each partial result is translated straight away. A pause, or a long run of words, closes the sentence.
    private func heard(_ transcript: String, final: Bool) {
        guard listening else { return }
        let words = transcript.split(separator: " ")
        heardWords = words.count
        let text = words.dropFirst(usedWords).joined(separator: " ")
        if final {
            // This recognition has ended on its own: close the sentence and start a fresh one.
            if !text.isEmpty { live = text }
            commit()
            usedWords = 0
            heardWords = 0
            speech.rollover()
            return
        }
        guard !text.isEmpty else { return }
        if live.isEmpty { translateLog("heard \(from): \(text)") }
        live = text
        if canTranslate { send(.init(text: text, line: nil)) }
        pause?.cancel()
        if words.count - usedWords >= 30 {
            commit()
            return
        }
        pause = Task {
            try? await Task.sleep(for: .milliseconds(1100))
            guard !Task.isCancelled else { return }
            commit()
        }
    }

    /// Turns the live sentence into a finished card; the words after it make up the next one.
    private func commit() {
        pause?.cancel()
        let text = live.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        usedWords = heardWords
        var line = TranslateLine(heard: text, text: canTranslate ? liveTranslation : "")
        line.pending = canTranslate
        lines.append(line)
        live = ""
        liveTranslation = ""
        // The live translation may be one word behind, so translate the whole sentence once more.
        if canTranslate { send(.init(text: text, line: line.id)) }
        if from == "ar" {
            let english = to == "en"
            let id = line.id
            Task {
                guard let ayah = await matchAyah(text),
                      let index = lines.firstIndex(where: { $0.id == id }) else { return }
                lines[index].ayah = ayah
                lines[index].ayahIsMain = english
                lines[index].pending = false
            }
        }
    }

    private func stopListening() {
        guard listening else { return }
        commit()
        speech.stop()
        listening = false
        pause?.cancel()
    }

    /// Recognition ends now and then (silence, a time limit). Pick it up again unless it keeps failing.
    private func recover(_ message: String) {
        guard listening else { return }
        translateLog("speech error, recovering (\(errors.count) recent)")
        commit()
        usedWords = 0
        heardWords = 0
        errors = errors.filter { $0.timeIntervalSinceNow > -10 } + [Date()]
        if errors.count > 4 {
            stopListening()
            note = message
        } else {
            speech.rollover()
        }
    }

    // MARK: Language packs

    private func send(_ job: TranslateQueue.Job) { queue.send(job) }

    /// Puts a translation in the live card or in its finished line. A failed one leaves the words as heard.
    private func apply(_ translated: String?, to job: TranslateQueue.Job) {
        if let id = job.line {
            guard let index = lines.firstIndex(where: { $0.id == id }) else { return }
            if !lines[index].ayahIsMain {
                lines[index].text = translated.map { fixTerms($0, heard: job.text, to: to) } ?? ""
            }
            lines[index].pending = false
        } else if job.text == live, let translated {
            liveTranslation = fixTerms(translated, heard: job.text, to: to)
        }
    }

    private func refreshStatuses() async {
        let availability = LanguageAvailability()
        let source = Locale.Language(identifier: from)
        var found: [String: LanguageAvailability.Status] = [:]
        for (code, _) in targets where code != from {
            found[code] = await availability.status(from: source, to: Locale.Language(identifier: code))
        }
        statuses = found
        configureIfReady()
    }

    /// Opens the translation session as soon as both packs are on the iPhone, so the first sentence is quick.
    private func configureIfReady() {
        guard pairStatus == .installed else {
            if !preparing { configuration = nil }
            return
        }
        let source = Locale.Language(identifier: from), target = Locale.Language(identifier: to)
        if configuration?.source != source || configuration?.target != target {
            configuration = TranslationSession.Configuration(source: source, target: target)
        }
    }

    /// Shows iOS's own download sheet for the pair's language packs.
    private func download() {
        preparing = true
        configuration = TranslationSession.Configuration(
            source: Locale.Language(identifier: from),
            target: Locale.Language(identifier: to)
        )
        configuration?.invalidate()
    }

    private func speak(_ text: String) {
        if speaker.isSpeaking { speaker.stopSpeaking(at: .immediate) }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: locale(for: to).identifier.replacingOccurrences(of: "_", with: "-"))
        speaker.speak(utterance)
    }

    private func languageName(_ code: String) -> String {
        Locale(identifier: "en").localizedString(forLanguageCode: code) ?? code
    }

    private func locale(for code: String) -> Locale {
        switch code {
        case "ar": Locale(identifier: "ar-SA")
        case "hi": Locale(identifier: "hi-IN")
        case "id": Locale(identifier: "id-ID")
        case "tr": Locale(identifier: "tr-TR")
        case "fr": Locale(identifier: "fr-FR")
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
        return result
    }
}


/// Rings spreading out from the microphone while it listens.
private struct PulseRings: View {
    var color: Color
    @State private var spread = false

    var body: some View {
        ZStack {
            ForEach(0..<2) { ring in
                Circle()
                    .stroke(color.opacity(0.35), lineWidth: 2)
                    .frame(width: 74, height: 74)
                    .scaleEffect(spread ? 1.4 : 1)
                    .opacity(spread ? 0 : 1)
                    .animation(.easeOut(duration: 1.4).repeatForever(autoreverses: false).delay(Double(ring) * 0.7), value: spread)
            }
        }
        .onAppear { spread = true }
    }
}

final class SpeechListener {
    private let engine = AVAudioEngine()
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
            onError("Speech recognition is not available for this language on this iPhone.")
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
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { [weak self] buffer, _ in
            guard let self else { return }
            self.lock.lock()
            let request = self.request
            self.lock.unlock()
            request?.append(buffer)
        }
        beginRecognition()
        engine.prepare()
        do { try engine.start() } catch {
            onError("The microphone could not start.")
            stop()
        }
    }

    /// Ends the current sentence and starts a fresh one on the same microphone stream, so no audio is lost.
    func rollover() {
        guard engine.isRunning else { return }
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
            if let error { translateLog("recognition error: \(error)") }
            DispatchQueue.main.async {
                guard let self, current == self.generation else { return }
                if let text, !text.isEmpty { self.onText?(text, final) }
                if failed { self.onError?("Listening stopped. Tap start to try again.") }
            }
        }
    }

    func stop() {
        generation += 1
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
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

/// Debug-build trace of the Translate screen, readable with `devicectl device process launch --console`.
func translateLog(_ message: String) {
    #if DEBUG
    print("[Translate] \(message)")
    #endif
}
