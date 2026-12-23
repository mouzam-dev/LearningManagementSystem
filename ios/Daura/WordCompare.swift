import AVFoundation
import ReciteEngine
import SwiftUI

/// A student's recitation: 16 kHz, 16-bit mono sound. Never saved or sent anywhere.
struct Recording {
    var sound = Data()

    /// A part of it, in seconds from the start, as a sound file. Quiet voices are made louder.
    func part(_ part: ClosedRange<Double>) -> Data? {
        let from = min(sound.count / 2, Int(max(0, part.lowerBound) * 16000)), to = min(sound.count / 2, Int(part.upperBound * 16000))
        guard to - from > 800 else { return nil }
        var samples = sound.withUnsafeBytes { Array($0.bindMemory(to: Int16.self)[from..<to]) }
        let peak = samples.reduce(1) { max($0, abs(Float($1))) }, gain = min(8, 29000 / peak)
        let edge = 160 // fade in and out over 10 ms, or it clicks
        for i in samples.indices {
            samples[i] = Int16(Float(samples[i]) * gain * min(1, Float(min(i, samples.count - 1 - i)) / Float(edge)))
        }
        func bytes<T: FixedWidthInteger>(_ value: T) -> Data { withUnsafeBytes(of: value.littleEndian) { Data($0) } }
        let length = UInt32(samples.count * 2)
        var file = Data("RIFF".utf8) + bytes(36 + length) + Data("WAVEfmt ".utf8) + bytes(UInt32(16))
        file += bytes(UInt16(1)) + bytes(UInt16(1)) + bytes(UInt32(16000)) + bytes(UInt32(32000)) + bytes(UInt16(2)) + bytes(UInt16(16))
        file += Data("data".utf8) + bytes(length)
        return file + samples.withUnsafeBytes { Data($0) }
    }
}

/// Plays one word at a time: read clearly by itself, and as the student said it.
/// The clear readings are Quran.com's recordings of every single word. They are kept after the first time.
@Observable @MainActor
final class WordPlayer {
    enum Voice { case clear, own }

    struct Word: Hashable { var surah: Int, ayah: Int, number: Int }

    /// What is heard now.
    private(set) var playing: Voice?
    private(set) var loading = false
    private(set) var problem: String?
    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var player: AVAudioPlayer?

    /// The word's clear reading, if one is asked for, and then the student's recording, if there is one.
    func play(_ word: Word?, own: Data?, speed: Double = 1) {
        play(clear: word.map { word in { await Self.sound(word) } }, own: own, speed: speed)
    }

    /// The same with a clear reading from elsewhere.
    func play(clear: (() async -> Data?)?, own: Data?, speed: Double = 1) {
        stop()
        problem = nil
        task = Task {
            if let clear {
                loading = true
                let sound = await clear()
                guard !Task.isCancelled else { return }
                loading = false
                if let sound {
                    await play(sound, as: .clear, speed: speed)
                } else {
                    problem = "This word could not load. Check your internet connection."
                }
                if own != nil { try? await Task.sleep(for: .milliseconds(350)) }
            }
            guard !Task.isCancelled else { return }
            if let own { await play(own, as: .own, speed: speed) }
        }
    }

    /// The few ayat whose words are counted differently in the recordings.
    func noRecording() {
        stop()
        problem = "There is no recording of this word by itself."
    }

    func stop() {
        task?.cancel()
        task = nil
        player?.stop()
        player = nil
        playing = nil
        loading = false
    }

    private func play(_ sound: Data, as voice: Voice, speed: Double) async {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio)
        try? session.setActive(true)
        guard let player = try? AVAudioPlayer(data: sound) else {
            problem = "This recording could not be played."
            return
        }
        player.enableRate = true
        player.rate = Float(speed)
        self.player = player
        guard player.play() else { return }
        playing = voice
        while player.isPlaying, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(40)) }
        if !Task.isCancelled { playing = nil }
    }

    private static let folder = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("Words", isDirectory: true)

    private static func sound(_ word: Word) async -> Data? {
        let name = String(format: "%03d_%03d_%03d.mp3", word.surah, word.ayah, word.number)
        let file = folder.appendingPathComponent(name)
        if let saved = try? Data(contentsOf: file) { return saved }
        guard let url = URL(string: "https://audio.qurancdn.com/wbw/\(name)"),
              let (data, response) = try? await URLSession.shared.data(from: url),
              (response as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
        return data
    }
}

/// One word of the ayah, to hear it read clearly and compare it with the student's own voice.
struct WordPanel: View {
    let words: [String]
    let colors: [Int: (name: String, color: Color)]
    @Binding var chosen: Int?
    let player: WordPlayer
    /// Plays the clear reading, the student's voice, or one after the other.
    let play: (_ word: Int, _ clear: Bool, _ own: Bool) -> Void
    let hasOwn: (Int) -> Bool
    /// The marked words, to say what each remark is about.
    var help: [Int: Follower.Word] = [:]
    var clearTitle = "Clear Reading"
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    private var hasHelp: Bool { help.values.contains { !$0.rules.isEmpty } }

    var body: some View {
        let word = max(0, min(chosen ?? 0, words.count - 1)), own = hasOwn(word), mark = colors[word]
        VStack(spacing: 16) {
            HStack {
                step("chevron.left", "Next word", to: word + 1) // Arabic goes on to the left
                VStack(spacing: 4) {
                    Text(ArabicFont.resolve(arabicFont).styled(words.indices.contains(word) ? words[word] : "", size: 46))
                        .font(ArabicFont.resolve(arabicFont).font(size: 46))
                        .foregroundStyle(mark?.color ?? Palette.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.5)
                        .frame(minHeight: 96)
                    Text(mark?.name ?? "Word \(word + 1) of \(words.count)")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(mark?.color ?? Palette.muted)
                }
                .frame(maxWidth: .infinity)
                step("chevron.right", "Previous word", to: word - 1)
            }
            HStack(spacing: 12) {
                voice(clearTitle, "person.wave.2.fill", .clear) { play(word, true, false) }
                voice("Your Voice", "mic.fill", .own) { play(word, false, true) }
                    .disabled(!own)
                    .opacity(own ? 1 : 0.4)
            }
            if own {
                Button { play(word, true, true) } label: {
                    Label("Compare Both", systemImage: "arrow.triangle.2.circlepath").font(.subheadline.weight(.semibold))
                }
                .tint(Palette.green)
            } else {
                Text(colors.isEmpty ? "After you recite the ayah, tap a word in your attempt to compare it with your own voice." : "This word was not heard in this attempt.")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
                    .multilineTextAlignment(.center)
            }
            if let problem = player.problem { Text(problem).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center) }
            if let marked = help[word], !marked.rules.isEmpty {
                ScrollView { WordHelp(word: marked) }.scrollBounceBehavior(.basedOnSize)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 26)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(Palette.canvas.ignoresSafeArea())
        .presentationDetents([.height(hasHelp ? 490 : 330)])
        .presentationDragIndicator(.visible)
        .presentationBackgroundInteraction(.enabled) // another word can be tapped above
        .onChange(of: chosen, initial: true) { _, word in
            if let word { play(word, true, hasOwn(word)) }
        }
    }

    private func step(_ symbol: String, _ label: String, to word: Int) -> some View {
        let there = words.indices.contains(word)
        return Button { chosen = word } label: {
            Image(systemName: symbol)
                .font(.title3.weight(.semibold))
                .foregroundStyle(there ? Palette.green : Color(uiColor: .tertiaryLabel))
                .frame(width: 44, height: 60)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!there)
        .accessibilityLabel(label)
    }

    private func voice(_ title: String, _ symbol: String, _ own: WordPlayer.Voice, action: @escaping () -> Void) -> some View {
        let on = player.playing == own
        return Button(action: action) {
            HStack(spacing: 8) {
                if own == .clear, player.loading {
                    ProgressView().controlSize(.small)
                } else {
                    Image(systemName: on ? "waveform" : symbol).symbolEffect(.variableColor.iterative, options: .repeating, isActive: on)
                }
                Text(title).lineLimit(1).minimumScaleFactor(0.8)
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(on ? .white : Palette.green)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(on ? Palette.green : Palette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
