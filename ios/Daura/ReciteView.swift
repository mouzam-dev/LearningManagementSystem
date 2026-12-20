import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

struct ReciteView: View {
    var memorize: Bool
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @State private var chapters: [MushafChapter] = []
    @State private var surah = UserDefaults.standard.integer(forKey: "recite.lastSurah")
    @State private var sounds: SurahSounds?
    @State private var heard: [Int: Follower.Word] = [:]
    @State private var status = "Choose a surah, then start."
    @State private var running = false
    @State private var starting = false
    /// The word to go on from: the one that stopped the recitation, or the next one to be judged.
    @State private var place = 0
    /// Words before this have been passed. Memorize shows them even if the checker gave no mark for one.
    @State private var passed = 0
    @State private var stoppedAtMistake = false
    /// Changes whenever reciting starts or stops, so late answers from an earlier go are ignored.
    @State private var go = 0
    @State private var showSurahs = false
    @State private var loadError: String?
    @State private var session = ReciteSession()
    @State private var showReciters = false
    /// The reciter is playing because of this screen.
    @State private var listening = false

    private var speech: ReciteModel { .shared }
    private var audio: MushafAudio { .shared }
    private var ayat: [[String]] { sounds?.ayat ?? [] }
    private var chapter: MushafChapter? { chapters.first { $0.id == surah } }
    private var totalWords: Int { ayat.reduce(0) { $0 + $1.count } }

    var body: some View {
        ScrollViewReader { scroll in
            page.onChange(of: focus) { _, focus in
                guard let focus else { return }
                withAnimation(.easeInOut(duration: 0.5)) { scroll.scrollTo(focus.ayah - 1, anchor: focus.anchor) }
            }
        }
    }

    /// The place being recited, by the student or the reciter, which the page keeps in view.
    private var focus: RecitedPlace? {
        guard let word = running ? place : recitedWord, !ayat.isEmpty else { return nil }
        let ayah = ayah(of: word), before = ayat.prefix(ayah - 1).reduce(0) { $0 + $1.count }
        return RecitedPlace(ayah: ayah, word: word - before, of: ayat[ayah - 1].count)
    }

    private var page: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Button { showSurahs = true } label: {
                    HStack(spacing: 12) {
                        IconTile(symbol: memorize ? "brain.head.profile.fill" : "mic.fill", tint: memorize ? .purple : .red, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Surah").font(.caption).foregroundStyle(Palette.muted)
                            Text(chapter.map { "\($0.id). \($0.name)" } ?? "Choose a surah")
                                .font(.headline)
                                .foregroundStyle(Palette.ink)
                        }
                        Spacer()
                        if let chapter {
                            Text(chapter.arabic).arabicFont(size: 21, relativeTo: .title3).foregroundStyle(Palette.green)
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

                if !ayat.isEmpty { reciterBar }

                if !heard.isEmpty && totalWords > 0 {
                    ProgressView(value: Double(heard.count), total: Double(totalWords)) {
                        Text("\(heard.count) of \(totalWords) words").font(.caption).foregroundStyle(Palette.muted)
                    }
                    .tint(Palette.green)
                }

                // Lazy: drawing all of a long surah at once takes a second or more.
                LazyVStack(alignment: .trailing, spacing: 18) {
                    if let loadError, ayat.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "exclamationmark.triangle").font(.largeTitle).foregroundStyle(Palette.muted)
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
                        // Each ayah is given only what concerns it, so a new mark redraws one ayah, not the surah.
                        let own = base..<(base + words.count)
                        FlowWords(words: spelled(words, ayah: ayahIndex + 1), base: base, number: ayahIndex + 1,
                                  heard: own.reduce(into: [:]) { $0[$1] = heard[$1] }, hidden: memorize,
                                  passed: min(max(passed, own.lowerBound), own.upperBound),
                                  marked: !running && place > 0 && own.contains(place) ? place : nil,
                                  recited: recitedWord.flatMap { own.contains($0) ? $0 : nil })
                            .equatable()
                    }
                }
                .card(padding: 18)

                if !ayat.isEmpty {
                    Text("Tap any word to hear its ayah recited.")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity)
                }

                Legend(memorize: memorize)
            }
            .padding(.horizontal)
            .padding(.bottom, 24)
        }
        .dauraScreen()
        .navigationTitle(memorize ? "Practice Hifz" : "Nazra Quran")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .safeAreaInset(edge: .bottom) {
            if speech.ready { controls } else { modelDownload }
        }
        .sheet(isPresented: $showSurahs) {
            SurahPicker(chapters: chapters, selection: $surah)
        }
        .onChange(of: surah) { _, value in
            UserDefaults.standard.set(value, forKey: "recite.lastSurah")
            Task { await loadAyat() }
        }
        .task {
            if surah < 1 { surah = 1 }
            await MushafModel.shared.loadText()
            chapters = MushafModel.shared.text?.chapters ?? []
            await loadAyat()
            _ = try? await RecitationChecker.shared.prepare()
        }
        .environment(\.openURL, OpenURLAction { url in
            guard let word = Int(url.lastPathComponent), !running, !starting else { return .discarded }
            let ayah = ayah(of: word)
            listen(from: ayah, through: ayah)
            return .handled
        })
        .sheet(isPresented: $showReciters) {
            ReciterPickerSheet(selection: Binding(get: { audio.reciterID }, set: { id in
                guard id != audio.reciterID else { return }
                audio.stop()
                audio.reciterID = id
            }))
        }
        .onChange(of: audio.state) { _, state in
            if state == .idle { listening = false }
        }
        .onDisappear {
            halt()
            stopListening()
        }
    }

    /// The reciter, to listen to the surah before reciting it or to compare.
    private var reciterBar: some View {
        let busy = listening && audio.state != .idle
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 12) {
                Button { showReciters = true } label: {
                    HStack(spacing: 12) {
                        ReciterAvatar(reciter: audio.reciter, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Reciter").font(.caption).foregroundStyle(Palette.muted)
                            Text(audio.reciter.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .contentShape(Rectangle())
                }
                .accessibilityHint("Choose another reciter")
                Button {
                    if busy { stopListening() } else { listen(from: ayah(of: place), through: ayat.count) }
                } label: {
                    HStack(spacing: 6) {
                        if listening && audio.state == .loading {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: busy ? "stop.fill" : "play.fill")
                        }
                        Text(busy ? "Stop" : "Listen")
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.green)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(Palette.green.opacity(0.12), in: Capsule())
                }
                .accessibilityLabel(busy ? "Stop the reciter" : "Listen to the reciter")
            }
            .buttonStyle(.plain)
            if let problem = audio.error, !busy {
                Text(problem).font(.caption).foregroundStyle(.red)
            }
        }
        .card(padding: 14)
        .disabled(running || starting)
        .opacity(running ? 0.5 : 1)
    }

    /// The ayah a word is in, from 1.
    private func ayah(of word: Int) -> Int {
        var end = 0
        for (index, words) in ayat.enumerated() {
            end += words.count
            if word < end { return index + 1 }
        }
        return max(1, ayat.count)
    }

    /// The word the reciter is saying, counted as on this screen.
    private var recitedWord: Int? {
        guard listening, let word = audio.word, let text = MushafModel.shared.text else { return nil }
        let verse = text.verseIndex(forWord: word), ayah = text.verseAyah[verse]
        guard text.verseSurah[verse] == surah, ayat.indices.contains(ayah - 1) else { return nil }
        return ayat[..<(ayah - 1)].reduce(0) { $0 + $1.count } + min(word - text.verseFirst[verse], ayat[ayah - 1].count - 1)
    }

    private func listen(from first: Int, through last: Int) {
        guard let text = MushafModel.shared.text, let from = text.verseIndex(surah: surah, ayah: first),
              let through = text.verseIndex(surah: surah, ayah: last) else { return }
        listening = true
        Task { await audio.play(fromVerse: from, through: through, translated: false, text: text) }
    }

    private func stopListening() {
        if listening { audio.stop() }
        listening = false
    }

    /// In place of the microphone until the speech model is on the phone.
    private var modelDownload: some View {
        VStack(spacing: 12) {
            if let progress = speech.progress {
                Text("Downloading the speech checker… \(Int(progress * 100))%")
                    .font(.subheadline.weight(.medium).monospacedDigit())
                    .foregroundStyle(Palette.muted)
                ProgressView(value: progress).tint(Palette.green)
            } else {
                Text(speech.error ?? "To check your recitation, Daura needs its speech checker. It is downloaded once and then works without internet. Your voice never leaves your iPhone.")
                    .font(.subheadline)
                    .foregroundStyle(speech.error == nil ? Palette.muted : .red)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                Button { speech.download() } label: {
                    Label(speech.error == nil ? "Download (41 MB)" : "Try Again", systemImage: "arrow.down.circle.fill")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .tint(Palette.green)
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            Rectangle().fill(.bar).ignoresSafeArea()
        }
    }

    private var controls: some View {
        VStack(spacing: 12) {
            Text(status)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
                .padding(.horizontal)
                .contentTransition(.opacity)
                .animation(.default, value: status)
            if !running && place > 0 {
                HStack(spacing: 10) {
                    Button("Start Over", systemImage: "arrow.counterclockwise") { startOver() }
                    if stoppedAtMistake {
                        Button("It Was Right", systemImage: "checkmark") { acceptWord() }
                    }
                }
                .font(.subheadline.weight(.semibold))
                .buttonStyle(.bordered)
                .tint(Palette.green)
                .disabled(starting)
            }
            Button {
                if running {
                    halt()
                    status = place > 0 ? "Stopped. Tap the microphone to go on." : "Stopped."
                } else {
                    Task { await start(from: place) }
                }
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
                    if starting {
                        ProgressView().tint(.white)
                    } else {
                        Image(systemName: running ? "stop.fill" : "mic.fill")
                            .font(.system(size: 28, weight: .semibold))
                            .foregroundStyle(.white)
                            .contentTransition(.symbolEffect(.replace))
                    }
                }
                .frame(width: 100, height: 100)
            }
            .buttonStyle(.plain)
            .disabled(starting || (ayat.isEmpty && !running))
            .sensoryFeedback(.impact(weight: .medium), trigger: running)
            .accessibilityLabel(running ? "Stop reciting" : place > 0 ? "Continue reciting" : "Start reciting")
        }
        .padding(.top, 14)
        .padding(.bottom, 4)
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            Rectangle().fill(.bar).ignoresSafeArea()
        }
    }

    private func loadAyat() async {
        halt()
        stopListening()
        let wanted = surah
        do {
            let loaded = try await RecitationChecker.surah(wanted)
            guard wanted == surah else { return }
            sounds = loaded
            loadError = nil
            startOver()
        } catch {
            guard wanted == surah else { return }
            sounds = nil
            loadError = error.localizedDescription
            status = "Choose a surah, then start."
        }
    }

    /// The ayah in the Indo-Pak spelling when that font is chosen. One ayah (37:130) counts its words differently there.
    private func spelled(_ words: [String], ayah: Int) -> [String] {
        guard ArabicFont.resolve(arabicFont) == .indopak, let text = MushafModel.shared.text,
              let verse = text.verseIndex(surah: surah, ayah: ayah) else { return words }
        let own = text.verseWords(verse).dropLast()
        return own.count == words.count ? Array(own) : words
    }

    /// Clears the marks, ready to recite from the first word.
    private func startOver() {
        heard = [:]
        place = 0
        passed = 0
        stoppedAtMistake = false
        status = memorize ? "The words stay hidden until you recite them." : "Tap the microphone, then recite."
    }

    /// The checker was wrong about the marked word: count it as correct and go on after it.
    private func acceptWord() {
        guard let word = heard[place] else { return }
        heard[place] = Follower.Word(index: word.index, level: .ok, notes: [])
        stoppedAtMistake = false
        passed = place + 1
        if place + 1 < totalWords {
            place += 1
            Task { await start(from: place) }
        } else {
            place = 0
            status = "Surah finished. Masha'Allah!"
        }
    }

    /// Stops listening. The place is kept, so reciting can go on from there.
    private func halt() {
        go += 1
        if running { UIApplication.shared.isIdleTimerDisabled = false }
        running = false
        starting = false
        session.stop()
    }

    private func start(from word: Int) async {
        guard !running, !starting, let sounds else { return }
        go += 1
        let mine = go
        starting = true
        guard await AVAudioApplication.requestRecordPermission() else {
            guard mine == go else { return }
            starting = false
            status = "Microphone access is off. Allow it in Settings."
            return
        }
        do {
            let id = try await RecitationChecker.shared.begin(sounds, from: word, keepGoing: memorize)
            guard mine == go else { return } // left the screen meanwhile
            stopListening() // the checker would hear the reciter too
            audio.pause()
            try session.start()
            heard = heard.filter { $0.key < word }
            passed = word
            stoppedAtMistake = false
            starting = false
            running = true
            UIApplication.shared.isIdleTimerDisabled = true // nobody touches the screen while reciting
            status = "Listening…"
            await listen(id: id, go: mine)
        } catch {
            guard mine == go else { return }
            halt()
            status = error.localizedDescription
        }
    }

    /// Checks the sound piece by piece, each only after the last was answered: the checker needs it in order.
    /// When an answer is slow, the next piece is simply longer.
    private func listen(id: Int, go mine: Int) async {
        while mine == go {
            guard let piece = session.take() else {
                try? await Task.sleep(for: .milliseconds(50))
                continue
            }
            do {
                let result = try await RecitationChecker.shared.feed(piece, id: id)
                guard mine == go, let result else { return }
                show(result)
            } catch {
                guard mine == go else { return }
                halt()
                status = error.localizedDescription
            }
        }
    }

    private func show(_ result: Follower.Answer) {
        for word in result.words { heard[word.index] = word }
        place = min(result.done, max(0, totalWords - 1))
        passed = result.done
        switch result.state {
        case .mistake:
            halt()
            stoppedAtMistake = heard[place] != nil
            status = "Check the marked word, then tap the microphone to go on from it."
        case .lost:
            halt()
            status = place > 0 ? "The checker lost its place. Tap the microphone and go on from the marked word."
                : "The checker could not follow. Tap the microphone and start again."
        case .finished:
            halt()
            place = 0
            status = "Surah finished. Masha'Allah!"
        case .listening:
            status = result.begun ? "Listening…" : "Waiting for you to begin…"
        }
    }
}

/// Where a recitation has got to. It changes with every ayah, and a few times within one too long for the screen.
struct RecitedPlace: Equatable {
    let ayah: Int
    private let tenth: Int?

    init(ayah: Int, word: Int, of count: Int) {
        self.ayah = ayah
        tenth = count > 25 ? min(9, word * 10 / count) : nil
    }

    /// The point of the ayah to bring to the same point of the screen.
    var anchor: UnitPoint { UnitPoint(x: 0.5, y: tenth.map { Double($0) / 9 } ?? 0.35) }
}

/// A searchable list of the 114 surahs, shown as a sheet.
struct SurahPicker: View {
    let chapters: [MushafChapter]
    @Binding var selection: Int
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    private var filtered: [MushafChapter] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return chapters }
        return chapters.filter { $0.name.localizedCaseInsensitiveContains(q) || $0.arabic.contains(q) || String($0.id) == q }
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
                        Text(chapter.name).foregroundStyle(Palette.ink)
                        Spacer()
                        Text(chapter.arabic).arabicFont(size: 19).foregroundStyle(Palette.green)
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
    let memorize: Bool

    var body: some View {
        HStack(spacing: 16) {
            item("Correct", Palette.green)
            item("Can be improved", Palette.goldDeep)
            item(memorize ? "Mistake or missed" : "Mistake", .red)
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

struct FlowWords: View, Equatable {
    let words: [String]
    let base: Int
    let number: Int
    let heard: [Int: Follower.Word]
    let hidden: Bool
    let passed: Int
    /// The word to go on from, underlined while stopped.
    let marked: Int?
    /// The word the reciter is saying.
    let recited: Int?
    /// One ayah by itself: bigger and in the middle.
    var large = false
    @ScaledMetric(relativeTo: .title) private var standardSize: CGFloat = 26
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    private var size: CGFloat { large ? standardSize * 1.35 : standardSize }

    var body: some View {
        Text(attributed)
            .font(ArabicFont.resolve(arabicFont).font(size: size))
            .lineSpacing(size * ArabicFont.resolve(arabicFont).lineSpacing)
            .frame(maxWidth: .infinity, alignment: large ? .center : .leading)
            .multilineTextAlignment(large ? .center : .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }

    nonisolated static func == (a: FlowWords, b: FlowWords) -> Bool {
        a.words == b.words && a.base == b.base && a.number == b.number && a.heard == b.heard && a.hidden == b.hidden
            && a.passed == b.passed && a.marked == b.marked && a.recited == b.recited && a.large == b.large
    }

    private var attributed: AttributedString {
        // Right-to-left mark: a fully hidden ayah has no Arabic letters to set its direction.
        var result = AttributedString("\u{200F}")
        let face = ArabicFont.resolve(arabicFont)
        for (offset, word) in words.enumerated() {
            let index = base + offset
            let shown = !hidden || index < passed || heard[index] != nil
            var piece = shown ? face.styled(word + " ", size: size) : AttributedString("◌ ")
            if !shown { piece.font = .system(size: size) } // blank in the Qur'an fonts
            if let mark = heard[index] {
                switch mark.level {
                case .ok: piece.foregroundColor = Palette.green
                case .tip, .maybe: piece.foregroundColor = Palette.goldDeep
                case .likely: piece.foregroundColor = .red
                }
            } else if hidden {
                piece.foregroundColor = .secondary
            }
            if piece.foregroundColor == nil { piece.foregroundColor = Palette.ink }
            if index == marked { piece.underlineStyle = .single }
            if index == recited { piece.backgroundColor = Palette.gold.opacity(0.3) }
            piece.link = URL(string: "daura-word:/\(index)") // tapping plays the ayah, or in a lesson the word
            result += piece
        }
        let digits = number.formatted(.number.grouping(.never).locale(Locale(identifier: "ar@numbers=arab")))
        // The Madinah font draws its own ring around a number.
        var end = face == .madinah ? AttributedString(digits) : face.styled("﴿\(digits)﴾", size: size)
        end.foregroundColor = Palette.gold
        result += end
        return result
    }
}

/// The microphone as 16 kHz, 16-bit mono sound. Used from the main thread.
final class ReciteSession {
    private static let bytesPerSecond = 16000 * 2
    private let microphone = Microphone()
    private var converter: AVAudioConverter?
    private var pending = Data()
    private var active = false
    /// Keep the sound, so that the student can hear it. Only in memory.
    var keeps = false
    /// What was recited since the last start.
    private(set) var recording = Recording()
    /// How loud the last second was, from 0 to 1, for the animation.
    private(set) var levels: [Double] = []
    private var loudest = -30.0

    func start() throws {
        pending.removeAll()
        levels = []
        recording = Recording()
        let session = AVAudioSession.sharedInstance()
        active = true
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothHFP])
        try session.setActive(true)

        guard let output = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16000, channels: 1, interleaved: true) else {
            throw APIError.message("The microphone format is not available.")
        }
        converter = nil
        try microphone.start(bufferSize: 2048) { [weak self] buffer in
            self?.consume(buffer, output: output)
        }
    }

    /// The sound since the last call, once there is at least 0.3 s of it. The checker takes in up to 28 s at once.
    func take() -> Data? {
        guard pending.count >= Self.bytesPerSecond * 3 / 10 else { return nil }
        let piece = Data(pending.prefix(Self.bytesPerSecond * 25))
        pending = Data(pending.dropFirst(piece.count))
        return piece
    }

    func stop() {
        guard active else { return } // also called when the screen opens, where it must not stop other audio
        active = false
        microphone.stop()
        pending.removeAll()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    private func add(_ data: Data) {
        pending.append(data)
        measure(data)
        if keeps, recording.sound.count < Self.bytesPerSecond * 600 { recording.sound.append(data) }
    }

    /// In decibels, measured against the student's loudest voice so far, since some speak softly or sit further away.
    private func measure(_ data: Data) {
        let power = data.withUnsafeBytes { bytes in
            let samples = bytes.bindMemory(to: Int16.self)
            return samples.reduce(0.0) { $0 + Double($1) * Double($1) } / Double(max(samples.count, 1))
        }
        let decibels = 10 * log10(power / (32768 * 32768) + 1e-9)
        loudest = max(loudest, decibels)
        let level = min(1, max(0, (decibels - loudest + 28) / 28))
        levels = (levels + [max(level, (levels.last ?? 0) * 0.7)]).suffix(24)
    }

    private func consume(_ buffer: AVAudioPCMBuffer, output: AVAudioFormat) {
        if converter?.inputFormat != buffer.format { converter = AVAudioConverter(from: buffer.format, to: output) }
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
        DispatchQueue.main.async { self.add(data) }
    }
}
