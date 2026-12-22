import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

// Reviewing a finished lesson: the child's own voice is played back, without the reciter, over the whole screen,
// while what was recited is shown and takes its colours as the voice reaches it. For a parent or a teacher.

/// Plays the recording of a lesson and tells how far it is.
@Observable @MainActor
final class ReviewPlayer: NSObject, AVAudioPlayerDelegate {
    private(set) var time = 0.0
    private(set) var duration = 0.0
    private(set) var playing = false
    @ObservationIgnored private var player: AVAudioPlayer?
    @ObservationIgnored private var timer: Timer?

    var ready: Bool { player != nil }

    func load(_ sound: [Float]) {
        stop()
        guard let data = QaidaWave.data(sound), let made = try? AVAudioPlayer(data: data) else { return }
        made.delegate = self
        made.prepareToPlay()
        player = made
        duration = made.duration
        time = 0
    }

    func toggle() { playing ? pause() : play() }

    func play() {
        guard let player else { return }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        if time >= duration - 0.05 { player.currentTime = 0 } // again, from the beginning
        player.play()
        playing = true
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1.0 / 30, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    func pause() {
        player?.pause()
        playing = false
        timer?.invalidate()
        tick()
    }

    func seek(to seconds: Double) {
        guard let player else { return }
        player.currentTime = max(0, min(duration, seconds))
        time = player.currentTime
    }

    func stop() {
        timer?.invalidate()
        player?.stop()
        player = nil
        playing = false
    }

    private func tick() {
        if let player, playing || player.currentTime > 0 { time = player.currentTime }
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in
            guard self.player === player else { return }
            self.timer?.invalidate()
            self.playing = false
            self.time = self.duration
        }
    }
}

/// The frame of a review: a title, what is shown, and the controls under it.
private struct ReviewScreen<Content: View>: View {
    let title: String
    let subtitle: String
    let player: ReviewPlayer
    /// nil while it is being prepared; false when there is no recording to play.
    let loaded: Bool?
    @ViewBuilder var content: Content
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                if loaded == nil {
                    ProgressView("Preparing…").frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if loaded == false {
                    ContentUnavailableView("No recording", systemImage: "waveform.slash", description: Text("Nothing was kept of this attempt to play back."))
                } else {
                    content
                }
            }
            .background(Palette.canvas)
            .safeAreaInset(edge: .bottom) { if loaded == true { controls } }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 1) {
                        Text(title).font(.headline).lineLimit(1)
                        Text(subtitle).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear {
            player.stop()
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    private var controls: some View {
        VStack(spacing: 6) {
            Slider(value: Binding(get: { player.time }, set: { player.seek(to: $0) }), in: 0...max(player.duration, 0.1))
                .tint(Palette.green)
                .accessibilityLabel("Place in the recording")
            HStack {
                Text(Self.clock(player.time))
                Spacer()
                Text(Self.clock(player.duration))
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(Palette.muted)
            HStack(spacing: 36) {
                Button { player.seek(to: player.time - 5) } label: { Image(systemName: "gobackward.5").font(.title2) }
                    .accessibilityLabel("Back 5 seconds")
                Button { player.toggle() } label: {
                    Image(systemName: player.playing ? "pause.fill" : "play.fill")
                        .font(.system(size: 26, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 64, height: 64)
                        .background(Palette.green.gradient, in: Circle())
                }
                .accessibilityLabel(player.playing ? "Pause" : "Play")
                Button { player.seek(to: player.time + 5) } label: { Image(systemName: "goforward.5").font(.title2) }
                    .accessibilityLabel("Forward 5 seconds")
            }
            .foregroundStyle(Palette.green)
            .buttonStyle(.plain)
        }
        .frame(maxWidth: 560)
        .padding(.horizontal, 20)
        .padding(.top, 10)
        .padding(.bottom, 8)
        .frame(maxWidth: .infinity)
        .background(.bar)
    }

    private static func clock(_ seconds: Double) -> String {
        let whole = Int(max(0, seconds).rounded(.down))
        return "\(whole / 60):" + String(format: "%02d", whole % 60)
    }
}

// MARK: - Nazra and Hifz

/// The ayat of a lesson, each word taking its colour as the child's voice reaches it.
struct QuranReviewView: View {
    let report: PracticeReport
    let voices: () -> QuranVideoExporter.Voices
    let name: String

    /// A recorded ayah: where it begins in the sound, and when each of its words is reached, from its own beginning.
    private struct Part {
        let row: Int
        let from: Double
        let length: Double
        let words: [Double]
    }

    @State private var player = ReviewPlayer()
    @State private var parts: [Part] = []
    @State private var loaded: Bool?
    /// The camera recording of a quiz answer, and where in it each recorded ayah begins, by its row.
    @State private var film: URL?
    @State private var filmStarts: [Int: Double] = [:]
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    private var current: Part? { parts.last { $0.from <= player.time + 0.001 } }
    /// Where the camera recording is while the voice is where it is.
    private var filmTime: Double? {
        guard let part = current, let start = filmStarts[part.row] else { return nil }
        return start + min(part.length, max(0, player.time - part.from))
    }

    var body: some View {
        ReviewScreen(title: name.isEmpty ? report.surah : name, subtitle: name.isEmpty ? report.ayat : "\(report.surah) · \(report.ayat)",
                     player: player, loaded: loaded) {
            ScrollViewReader { scroll in
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(Array(report.rows.enumerated()), id: \.offset) { index, row in
                            let part = parts.first { $0.row == index }
                            Button { if let part { player.seek(to: part.from) } } label: {
                                ReviewAyah(row: row, said: said(index, part), now: current?.row == index, recorded: part != nil,
                                           font: ArabicFont.resolve(arabicFont))
                                    .equatable()
                            }
                            .buttonStyle(.plain)
                            .disabled(part == nil)
                            .id(index)
                        }
                    }
                    .frame(maxWidth: 760)
                    .padding(16)
                    .frame(maxWidth: .infinity)
                }
                .onChange(of: current?.row) { _, row in
                    guard let row else { return }
                    withAnimation(.easeInOut(duration: 0.4)) { scroll.scrollTo(row, anchor: .center) }
                }
            }
            // The child as the camera saw them, in step with the voice, where the answer was filmed.
            .overlay(alignment: .bottomLeading) {
                if let film, let filmTime {
                    ReviewClip(url: film, time: filmTime, playing: player.playing)
                        .frame(width: 124, height: 124)
                        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .overlay { RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(.white, lineWidth: 3) }
                        .shadow(color: .black.opacity(0.18), radius: 6, y: 2)
                        .padding(14)
                        .allowsHitTesting(false)
                        .accessibilityLabel("Camera recording of the answer")
                }
            }
        }
        .task {
            guard loaded == nil else { return }
            let voices = voices()
            var sound: [Float] = [], made: [Part] = []
            for (index, row) in report.rows.enumerated() {
                guard let voice = voices.sounds[row.number], !voice.isEmpty else { continue }
                let length = Double(voice.count) / QaidaWave.rate
                var words = QuranVideoExporter.starts(row.words, seconds: length)
                if let heard = voices.starts[row.number] {
                    // As it was heard. A word that was left out takes its colour with the next that was heard.
                    var next = max(0, length - 0.1)
                    for place in words.indices.reversed() {
                        if heard.indices.contains(place), let time = heard[place] { next = max(0, time) }
                        words[place] = next
                    }
                }
                made.append(Part(row: index, from: Double(sound.count) / QaidaWave.rate, length: length, words: words))
                sound += voice + QaidaWave.silence(voices.flow ? 0 : 0.5)
            }
            parts = made
            if let clip = voices.film {
                let length = (try? await AVURLAsset(url: clip).load(.duration).seconds) ?? 0
                var starts: [Int: Double] = [:], shown = 0.0
                for (place, part) in made.enumerated() {
                    let number = report.rows[part.row].number
                    let known = voices.filmStart.flatMap { start in voices.at[number].map { $0 - start } }
                    // Without the times, the camera is taken to have stopped with the voice. Never back.
                    let start = max(shown, known ?? (length - made[place...].reduce(0) { $0 + $1.length } - 0.5))
                    starts[part.row] = start
                    shown = start + part.length
                }
                (film, filmStarts) = (clip, starts)
            }
            player.load(sound)
            loaded = player.ready
            if player.ready { player.play() }
        }
    }

    /// How many words of an ayah have been recited by now. An ayah without a recording shows how it went at once.
    private func said(_ index: Int, _ part: Part?) -> Int {
        let count = report.rows[index].words.count
        guard let part else { return count }
        let time = player.time - part.from
        if time < 0 { return 0 }
        if time >= part.length - 0.05 { return count }
        return part.words.count { $0 <= time }
    }
}

private struct ReviewAyah: View, Equatable {
    let row: PracticeReport.Ayah
    let said: Int
    let now: Bool
    let recorded: Bool
    let font: ArabicFont
    @ScaledMetric(relativeTo: .title) private var size: CGFloat = 30

    nonisolated static func == (a: ReviewAyah, b: ReviewAyah) -> Bool {
        a.row.id == b.row.id && a.row.words == b.row.words && a.said == b.said && a.now == b.now && a.recorded == b.recorded && a.font == b.font
    }

    private var text: AttributedString {
        var all = AttributedString()
        for (place, word) in row.words.enumerated() {
            var piece = AttributedString(word + " ")
            piece.foregroundColor = place < said ? row.levels[place].map(PracticeReport.color) ?? Palette.muted : Palette.ink
            all += piece
        }
        return all
    }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 4) {
                Text("\(row.number)")
                    .font(.footnote.weight(.bold).monospacedDigit())
                    .foregroundStyle(now ? .white : Palette.goldDeep)
                    .frame(minWidth: 30, minHeight: 30)
                    .background(now ? AnyShapeStyle(Palette.green) : AnyShapeStyle(Palette.gold.opacity(0.16)), in: Circle())
                if !recorded { Image(systemName: "mic.slash").font(.caption2).foregroundStyle(Palette.muted).accessibilityLabel("No recording") }
            }
            Text(text)
                .font(font.font(size: size))
                .lineSpacing(size * 0.45)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .environment(\.layoutDirection, .rightToLeft) // the number first, on the right, as in the mushaf
        .padding(16)
        .background(Palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Palette.green.opacity(now ? 0.7 : 0), lineWidth: 2) }
        .opacity(now || said > 0 ? 1 : 0.75)
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Ayah \(row.number)")
    }
}

// MARK: - Qaida

/// The items of a Qaida lesson, one after another as the child recited them: the item large while it is heard, then
/// how it went, with all of the lesson underneath.
struct QaidaReviewView: View {
    let report: QaidaLessonReport

    @State private var player = ReviewPlayer()
    @State private var pieces: [QaidaLessonExporter.Piece] = []
    /// Where each piece begins in the sound.
    @State private var froms: [Double] = []
    @State private var loaded: Bool?

    private var current: Int? { froms.lastIndex { $0 <= player.time + 0.001 } }
    /// Whether any item was filmed.
    private var filmed: Bool { pieces.contains { $0.clip != nil } }
    private var name: String { report.lesson.child.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        ReviewScreen(title: name.isEmpty ? "My Lesson" : name, subtitle: "\(report.lesson.topic) · \(report.lesson.range)", player: player, loaded: loaded) {
            ScrollView {
                VStack(spacing: 22) {
                    if let current, pieces.indices.contains(current) {
                        let piece = pieces[current], heard = player.time >= froms[current] + Double(piece.sound.count) / QaidaWave.rate
                        Text("\(current + 1) of \(pieces.count)").font(.subheadline.weight(.semibold).monospacedDigit()).foregroundStyle(Palette.muted)
                        HStack(alignment: .center, spacing: 16) {
                            QaidaItemTile(mark: piece.mark, result: heard ? piece.result : nil, size: QaidaBook.isLetter(piece.mark.label) ? 230 : 180)
                                .frame(height: 240)
                                .id(piece.mark.id)
                            // The child as the camera saw them, in step with the voice, where the lesson was filmed.
                            if filmed {
                                Group {
                                    if let clip = piece.clip {
                                        ReviewClip(url: clip, time: piece.clipStart + max(0, player.time - froms[current]), playing: player.playing)
                                    } else {
                                        Image(systemName: "video.slash").font(.title2).foregroundStyle(Palette.muted)
                                            .frame(maxWidth: .infinity, maxHeight: .infinity).background(Palette.card)
                                            .accessibilityLabel("No camera clip for this item")
                                    }
                                }
                                .frame(width: 150, height: 150)
                                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                                .overlay { RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(.white, lineWidth: 3) }
                                .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
                                .accessibilityLabel("Camera recording of this item")
                            }
                        }
                        Label(heard ? piece.result.label : "Reciting…", systemImage: heard ? piece.result.symbol : "mic.fill")
                            .font(.title3.weight(.semibold))
                            .foregroundStyle(heard ? piece.result.color : Palette.goldDeep)
                    }
                    WordFlow(spacing: 6, lineSpacing: 6) {
                        ForEach(pieces.indices, id: \.self) { index in
                            let done = index < (current ?? -1) || (index == current && player.time >= froms[index] + Double(pieces[index].sound.count) / QaidaWave.rate)
                            Button { player.seek(to: froms[index]) } label: {
                                QaidaItemTile(mark: pieces[index].mark, result: done ? pieces[index].result : nil, size: 46)
                                    .overlay {
                                        RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Palette.gold.opacity(index == current ? 1 : 0), lineWidth: 2.5)
                                    }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .environment(\.layoutDirection, .rightToLeft)
                    .frame(maxWidth: .infinity)
                    .card(padding: 14)
                    if pieces.count < report.attempt.items.count {
                        Text("\(pieces.count) of \(report.attempt.items.count) items have a recording.").font(.caption).foregroundStyle(Palette.muted)
                    }
                }
                .frame(maxWidth: 680)
                .padding(16)
                .frame(maxWidth: .infinity)
            }
        }
        .task {
            guard loaded == nil else { return }
            let made = (try? await QaidaLessonExporter.pieces(report, teacherFirst: false)) ?? []
            var sound: [Float] = [], starts: [Double] = []
            for piece in made {
                starts.append(Double(sound.count) / QaidaWave.rate)
                sound += piece.sound + QaidaWave.silence(piece.gap)
            }
            (pieces, froms) = (made, starts)
            player.load(sound)
            loaded = player.ready
            if player.ready { player.play() }
        }
    }
}

/// A camera clip shown in step with the sound: it follows the time it is given, and has no sound of its own.
private struct ReviewClip: UIViewRepresentable {
    let url: URL
    let time: Double
    let playing: Bool

    func makeUIView(context: Context) -> Screen {
        let view = Screen()
        view.layer.videoGravity = .resizeAspectFill
        view.layer.player = AVPlayer()
        view.layer.player?.isMuted = true
        view.layer.player?.actionAtItemEnd = .pause
        return view
    }

    func updateUIView(_ view: Screen, context: Context) {
        guard let player = view.layer.player else { return }
        if view.url != url {
            view.url = url
            player.replaceCurrentItem(with: AVPlayerItem(url: url))
            player.seek(to: CMTime(seconds: time, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
        } else if abs(player.currentTime().seconds - time) > (playing ? 0.3 : 0.05) {
            // Moved to another place, or drifted from the voice.
            player.seek(to: CMTime(seconds: time, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
        }
        if playing, player.rate == 0 { player.play() } else if !playing, player.rate != 0 { player.pause() }
    }

    static func dismantleUIView(_ view: Screen, coordinator: ()) { view.layer.player?.pause() }

    final class Screen: UIView {
        var url: URL?
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        override var layer: AVPlayerLayer { super.layer as! AVPlayerLayer }
    }
}
