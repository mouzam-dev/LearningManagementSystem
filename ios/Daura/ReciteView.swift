import AVFoundation
import SwiftUI
import UIKit

struct ReciteView: View {
    @Environment(AppModel.self) private var model
    var memorize: Bool
    @State private var chapters: [QuranChapterDTO] = []
    @State private var surah = UserDefaults.standard.integer(forKey: "recite.lastSurah")
    @State private var ayat: [[String]] = []
    @State private var heard: [Int: HeardWord] = [:]
    @State private var status = "Choose a surah, then start."
    @State private var running = false
    @State private var showSurahs = false
    @State private var loadError: String?
    @State private var session = ReciteSession()

    private var chapter: QuranChapterDTO? { chapters.first { $0.id == surah } }
    private var totalWords: Int { ayat.reduce(0) { $0 + $1.count } }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Button { showSurahs = true } label: {
                    HStack(spacing: 12) {
                        IconTile(symbol: memorize ? "brain.head.profile.fill" : "mic.fill", tint: memorize ? .purple : .red, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Surah").font(.caption).foregroundStyle(Palette.muted)
                            Text(chapter.map { "\($0.id). \($0.nameSimple)" } ?? "Choose a surah")
                                .font(.headline)
                                .foregroundStyle(Palette.ink)
                        }
                        Spacer()
                        if let chapter {
                            Text(chapter.nameArabic).font(.title3).foregroundStyle(Palette.green)
                        }
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(Color(uiColor: .tertiaryLabel))
                    }
                    .card(padding: 14)
                }
                .buttonStyle(.plain)
                .disabled(running)
                .accessibilityHint("Choose which surah to recite")

                if !heard.isEmpty && totalWords > 0 {
                    ProgressView(value: Double(heard.count), total: Double(totalWords)) {
                        Text("\(heard.count) of \(totalWords) words").font(.caption).foregroundStyle(Palette.muted)
                    }
                    .tint(Palette.green)
                }

                VStack(alignment: .trailing, spacing: 18) {
                    if let loadError, ayat.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "exclamationmark.icloud").font(.largeTitle).foregroundStyle(Palette.muted)
                            Text("The words could not be loaded").font(.headline)
                            Text(loadError).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                            Button("Try Again") { Task { await loadAyat() } }
                                .buttonStyle(.bordered)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 20)
                    } else if ayat.isEmpty {
                        ProgressView().frame(maxWidth: .infinity).padding(30)
                    }
                    ForEach(Array(ayat.enumerated()), id: \.offset) { ayahIndex, words in
                        let base = ayat.prefix(ayahIndex).reduce(0) { $0 + $1.count }
                        FlowWords(words: words, base: base, number: ayahIndex + 1, heard: heard, hidden: memorize)
                    }
                }
                .card(padding: 18)

                Legend()
            }
            .padding(.horizontal)
            .padding(.bottom, 150)
        }
        .dauraScreen()
        .navigationTitle(memorize ? "Memorize" : "Recite & Check")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom) { controls }
        .sheet(isPresented: $showSurahs) {
            SurahPicker(chapters: chapters, selection: $surah)
        }
        .onChange(of: surah) { _, value in
            UserDefaults.standard.set(value, forKey: "recite.lastSurah")
            Task { await loadAyat() }
        }
        .task {
            if surah < 1 { surah = 1 }
            chapters = (try? await QuranAPI.chapters()) ?? []
            await loadAyat()
        }
        .onDisappear { session.stop() }
    }

    private var controls: some View {
        VStack(spacing: 12) {
            Text(status)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
                .contentTransition(.opacity)
                .animation(.default, value: status)
            Button {
                Task { await toggle() }
            } label: {
                ZStack {
                    if running {
                        Circle()
                            .fill(Color.red.opacity(0.18))
                            .frame(width: 96, height: 96)
                            .phaseAnimator([false, true]) { view, phase in
                                view.scaleEffect(phase ? 1.12 : 0.92)
                            } animation: { _ in .easeInOut(duration: 0.9) }
                    }
                    Circle()
                        .fill(running ? Color.red.gradient : Palette.green.gradient)
                        .frame(width: 74, height: 74)
                        .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
                    Image(systemName: running ? "stop.fill" : "mic.fill")
                        .font(.system(size: 28, weight: .semibold))
                        .foregroundStyle(.white)
                        .contentTransition(.symbolEffect(.replace))
                }
                .frame(width: 100, height: 100)
            }
            .buttonStyle(.plain)
            .disabled(ayat.isEmpty && !running)
            .sensoryFeedback(.impact(weight: .medium), trigger: running)
            .accessibilityLabel(running ? "Stop reciting" : "Start reciting")
        }
        .padding(.top, 14)
        .padding(.bottom, 4)
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            Rectangle().fill(.bar).ignoresSafeArea()
        }
    }

    private func loadAyat() async {
        do {
            ayat = try await model.client.get(API.url("recite/ayat", query: ["surah": "\(surah)"]))
            heard = [:]
            loadError = nil
            status = memorize ? "The words stay hidden until you recite them." : "Tap the microphone, then recite."
        } catch {
            ayat = []
            loadError = error.localizedDescription
            status = "Choose a surah, then start."
        }
    }

    private func toggle() async {
        if running {
            session.stop()
            running = false
            status = "Stopped."
            return
        }
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard allowed else {
            status = "Microphone access is off. Allow it in Settings."
            return
        }
        do {
            let startURL = API.url("recite/start", query: ["surah": "\(surah)", "word": "0", "strict": "false"])
            let started: ReciteStart = try await model.client.postEmpty(startURL)
            heard = [:]
            running = true
            status = "Listening…"
            try session.start { chunk in
                Task { await feed(id: started.id, chunk: chunk) }
            }
        } catch {
            running = false
            status = error.localizedDescription
        }
    }

    private func feed(id: Int, chunk: Data) async {
        guard running else { return }
        do {
            let data = try await model.client.postBytes(API.url("recite/feed", query: ["id": "\(id)"]), bytes: chunk)
            let result = try JSONDecoder().decode(Heard.self, from: data)
            for word in result.words { heard[word.index] = word }
            switch result.state {
            case "mistake":
                status = "A word needs another try. Reciting stopped."
                session.stop()
                running = false
            case "lost":
                status = "The checker lost its place. Start again from the marked word."
                session.stop()
                running = false
            case "finished":
                status = "Surah finished. Masha'Allah!"
                session.stop()
                running = false
            default:
                status = "Listening…"
            }
        } catch {
            status = error.localizedDescription
            session.stop()
            running = false
        }
    }
}

/// A searchable list of the 114 surahs, shown as a sheet.
struct SurahPicker: View {
    let chapters: [QuranChapterDTO]
    @Binding var selection: Int
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    private var filtered: [QuranChapterDTO] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return chapters }
        return chapters.filter { $0.nameSimple.localizedCaseInsensitiveContains(q) || $0.nameArabic.contains(q) || String($0.id) == q }
    }

    var body: some View {
        NavigationStack {
            List(filtered) { chapter in
                Button {
                    selection = chapter.id
                    dismiss()
                } label: {
                    HStack {
                        Text("\(chapter.id)").font(.subheadline.monospacedDigit()).foregroundStyle(Palette.muted).frame(width: 32, alignment: .leading)
                        Text(chapter.nameSimple).foregroundStyle(Palette.ink)
                        Spacer()
                        Text(chapter.nameArabic).foregroundStyle(Palette.green)
                        if chapter.id == selection {
                            Image(systemName: "checkmark").foregroundStyle(Palette.green).fontWeight(.semibold)
                        }
                    }
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Surah name or number")
            .navigationTitle("Choose a Surah")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }
}

private struct Legend: View {
    var body: some View {
        HStack(spacing: 16) {
            item("Correct", Palette.green)
            item("Check", Palette.goldDeep)
            item("Mistake", .red)
        }
        .font(.caption)
        .foregroundStyle(Palette.muted)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    private func item(_ title: String, _ color: Color) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(title)
        }
    }
}

private struct FlowWords: View {
    let words: [String]
    let base: Int
    let number: Int
    let heard: [Int: HeardWord]
    let hidden: Bool
    @ScaledMetric(relativeTo: .title) private var size: CGFloat = 26

    var body: some View {
        Text(attributed)
            .font(.system(size: size))
            .lineSpacing(size * 0.4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .multilineTextAlignment(.leading)
            .environment(\.layoutDirection, .rightToLeft)
    }

    private var attributed: AttributedString {
        var result = AttributedString()
        for (offset, word) in words.enumerated() {
            let index = base + offset
            let shown = !hidden || heard[index] != nil
            var piece = AttributedString(shown ? word + " " : "◌ ")
            if let mark = heard[index] {
                switch mark.level {
                case "ok": piece.foregroundColor = Palette.green
                case "tip", "maybe": piece.foregroundColor = Palette.goldDeep
                default: piece.foregroundColor = .red
                }
            } else if hidden {
                piece.foregroundColor = .secondary
            }
            result += piece
        }
        var end = AttributedString("﴿\(number.formatted(.number.locale(Locale(identifier: "ar"))))﴾")
        end.foregroundColor = Palette.gold
        result += end
        return result
    }
}

final class ReciteSession {
    private let engine = AVAudioEngine()
    private var converter: AVAudioConverter?
    private var pending = Data()
    private var onChunk: ((Data) -> Void)?
    private var sending = false

    func start(onChunk: @escaping (Data) -> Void) throws {
        self.onChunk = onChunk
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothHFP])
        try session.setActive(true)

        let input = engine.inputNode
        let inputFormat = input.outputFormat(forBus: 0)
        guard let output = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16000, channels: 1, interleaved: true) else {
            throw APIError.message("The microphone format is not available.")
        }
        converter = AVAudioConverter(from: inputFormat, to: output)
        input.removeTap(onBus: 0)
        input.installTap(onBus: 0, bufferSize: 2048, format: inputFormat) { [weak self] buffer, _ in
            self?.consume(buffer, output: output)
        }
        engine.prepare()
        try engine.start()
    }

    func stop() {
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        pending.removeAll()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func consume(_ buffer: AVAudioPCMBuffer, output: AVAudioFormat) {
        guard let converter else { return }
        let ratio = output.sampleRate / buffer.format.sampleRate
        let capacity = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 32
        guard let converted = AVAudioPCMBuffer(pcmFormat: output, frameCapacity: capacity) else { return }
        var error: NSError?
        var consumed = false
        converter.convert(to: converted, error: &error) { _, status in
            if consumed {
                status.pointee = .noDataNow
                return nil
            }
            consumed = true
            status.pointee = .haveData
            return buffer
        }
        guard error == nil, let channel = converted.int16ChannelData else { return }
        let count = Int(converted.frameLength)
        let data = Data(bytes: channel[0], count: count * 2)
        DispatchQueue.main.async {
            self.pending.append(data)
            // About 300 ms of 16 kHz 16-bit mono.
            if self.pending.count >= 16000 * 2 * 3 / 10, !self.sending {
                let chunk = self.pending
                self.pending.removeAll()
                self.onChunk?(chunk)
            }
        }
    }
}
