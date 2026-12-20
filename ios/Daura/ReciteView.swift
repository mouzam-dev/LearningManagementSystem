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
    @State private var showAccount = false
    @State private var session = ReciteSession()

    var body: some View {
        VStack(spacing: 0) {
            Picker("Surah", selection: $surah) {
                ForEach(chapters) { chapter in
                    Text("\(chapter.id). \(chapter.nameSimple)").tag(chapter.id)
                }
            }
            .padding(.horizontal)
            .onChange(of: surah) { _, value in
                UserDefaults.standard.set(value, forKey: "recite.lastSurah")
                Task { await loadAyat() }
            }

            ScrollView {
                LazyVStack(alignment: .trailing, spacing: 14) {
                    ForEach(Array(ayat.enumerated()), id: \.offset) { ayahIndex, words in
                        let base = ayat.prefix(ayahIndex).reduce(0) { $0 + $1.count }
                        FlowWords(words: words, base: base, heard: heard, hidden: memorize)
                    }
                }
                .padding()
            }

            Text(status)
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
                .padding(.horizontal)
            Button(running ? "Stop" : "Start reciting") {
                Task { await toggle() }
            }
            .buttonStyle(.borderedProminent)
            .padding()
            .disabled(!model.isSignedIn && !running)
        }
        .dauraScreen()
        .navigationTitle(memorize ? "Memorize" : "Recite & check")
        .toolbar {
            if !model.isSignedIn {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Sign in") { showAccount = true }
                }
            }
        }
        .sheet(isPresented: $showAccount) { AccountView() }
        .task {
            if surah < 1 { surah = 1 }
            chapters = (try? await QuranAPI.chapters()) ?? []
            if model.isSignedIn { await loadAyat() }
            else { status = "Sign in to check your recitation." }
        }
        .onDisappear { session.stop() }
    }

    private func loadAyat() async {
        guard model.isSignedIn else { return }
        do {
            ayat = try await model.client.get(API.url("recite/ayat", query: ["surah": "\(surah)"]))
            heard = [:]
            status = memorize ? "The words stay hidden until you recite them." : "Start, then recite."
        } catch {
            status = error.localizedDescription
        }
    }

    private func toggle() async {
        if running {
            session.stop()
            running = false
            status = "Stopped."
            return
        }
        guard model.isSignedIn else { showAccount = true; return }
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard allowed else {
            status = "Microphone access is off. Allow it in Settings."
            return
        }
        do {
            let startURL = API.url("recite/start", query: ["surah": "\(surah)", "word": "0", "strict": "false"])
            let started: ReciteStart = try await model.client.postEmpty(startURL)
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
                status = "Surah finished."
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

private struct FlowWords: View {
    let words: [String]
    let base: Int
    let heard: [Int: HeardWord]
    let hidden: Bool

    var body: some View {
        Text(attributed)
            .font(.system(size: 24))
            .frame(maxWidth: .infinity, alignment: .trailing)
            .multilineTextAlignment(.trailing)
    }

    private var attributed: AttributedString {
        var result = AttributedString()
        for (offset, word) in words.enumerated() {
            let index = base + offset
            let shown = !hidden || heard[index] != nil
            var piece = AttributedString(shown ? word + " " : "● ")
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
