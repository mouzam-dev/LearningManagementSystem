import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

/// Nazra Quran, Full Surah: the whole surah from its words, stopping at mistakes.
struct ReciteView: View {
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @AppStorage(Checking.Practice.nazra.key) private var checkMode = CheckMode.basic
    @State private var chapters: [MushafChapter] = []
    @State private var surah = UserDefaults.standard.integer(forKey: "recite.lastSurah")
    @State private var sounds: SurahSounds?
    @State private var heard: [Int: Follower.Word] = [:]
    @State private var status = "Choose a surah, then start."
    @State private var running = false
    @State private var starting = false
    /// The word to go on from: the one that stopped the recitation, or the next one to be judged.
    @State private var place = 0
    @State private var stoppedAtMistake = false
    /// Stopped part-way, by Pause or at a mistake: Continue goes on from the place.
    @State private var paused = false
    /// Changes whenever reciting starts or stops, so late answers from an earlier go are ignored.
    @State private var go = 0
    @State private var showSurahs = false
    @State private var loadError: String?
    @State private var session = ReciteSession()
    @State private var showReciters = false
    /// The words are beside the controls, on an iPad.
    @State private var wide = false
    @State private var pageHeight: CGFloat = 0
    /// The reciter is playing because of this screen.
    @State private var listening = false
    /// What the student recited, one piece for each time the microphone was opened.
    @State private var recordings: [Recording] = []
    /// The recording each word is in.
    @State private var recordingOf: [Int: Int] = [:]
    @State private var player = WordPlayer()
    /// The word opened from the report.
    @State private var chosen: Int?
    /// The recitation was finished or stopped: time for the report.
    @State private var ended = false
    /// How often it stopped at a mistake.
    @State private var stops = 0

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
            .onChange(of: ended) { _, ended in
                guard ended else { return }
                // After the card is on the page, or there is nothing to scroll to yet.
                Task {
                    try? await Task.sleep(for: .milliseconds(150))
                    withAnimation(.easeInOut(duration: 0.4)) { scroll.scrollTo("report", anchor: .top) }
                }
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
        VStack(spacing: 0) {
            if wide {
                PracticeSplit {
                    ScrollView {
                        VStack(spacing: 14) {
                            summary
                            words
                        }
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { pageHeight = $0 }
                } panel: {
                    surahButton
                    if !ayat.isEmpty { reciterBar }
                    if !running { mode }
                    progress
                    tip
                    MarkLegend(mode: checkMode, mistake: "Mistake").frame(maxWidth: .infinity)
                } controls: {
                    if speech.ready { controls } else { SpeechDownload() }
                }
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        surahButton
                        if !ayat.isEmpty { reciterBar }
                        if !running { mode }
                        summary
                        progress
                        words
                        tip
                        MarkLegend(mode: checkMode, mistake: "Mistake").frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal)
                    .padding(.bottom, 24)
                }
                .safeAreaInset(edge: .bottom) {
                    if speech.ready { controls.practiceBar() } else { modelDownload }
                }
            }
        }
        .practiceWidth($wide)
        .dauraScreen(readable: !wide)
        .navigationTitle("Nazra Quran")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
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
        .sheet(isPresented: Binding(get: { chosen != nil }, set: { if !$0 { closeWord() } })) { wordPanel }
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
        .onChange(of: scenePhase) { if scenePhase == .background, running { pause() } }
        .onReceive(MicrophoneTrouble.publisher) { _ in if running { pause() } }
        .onDisappear {
            halt()
            stopListening()
            player.stop()
        }
    }

    @ViewBuilder private var wordPanel: some View {
        if let chosen {
            let number = ayah(of: chosen), words = ayat[number - 1]
            let first = ayat.prefix(number - 1).reduce(0) { $0 + $1.count }
            let own = words.indices.reduce(into: [Int: Follower.Word]()) { $0[$1] = heard[first + $1] }
            WordPanel(words: MushafModel.shared.spelled(words, surah: surah, ayah: number, font: arabicFont),
                      colors: own.mapValues { ($0.level.title, $0.level.color) },
                      chosen: Binding(get: { self.chosen.map { $0 - first } }, set: { if let word = $0 { self.chosen = first + word } }),
                      player: player,
                      play: { playWord($0, first: first, ayah: number, clear: $1, own: $2) },
                      hasOwn: { said(first + $0, last: false) != nil },
                      help: own)
                .id(number)
        }
    }

    private func said(_ word: Int, last: Bool) -> Data? {
        guard let time = heard[word]?.time, let recording = recordingOf[word], recordings.indices.contains(recording) else { return nil }
        return recordings[recording].part((time.lowerBound - 0.06)...(time.upperBound + (last ? 0.3 : 0.03)))
    }

    private func playWord(_ word: Int, first: Int, ayah: Int, clear: Bool, own: Bool) {
        let count = ayat[ayah - 1].count
        if clear, let text = MushafModel.shared.text, let verse = text.verseIndex(surah: surah, ayah: ayah), text.verseWords(verse).count - 1 != count {
            player.noRecording()
            return
        }
        player.play(clear ? .init(surah: surah, ayah: ayah, number: word + 1) : nil, own: own ? said(first + word, last: word == count - 1) : nil)
    }

    private func closeWord() {
        chosen = nil
        player.stop()
    }

    private var mode: some View { CheckModeRow(.nazra).card(padding: 14) }

    private var surahButton: some View {
        Button { showSurahs = true } label: {
            HStack(spacing: 12) {
                IconTile(symbol: "mic.fill", tint: .red, size: 40)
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
    }

    /// How it went, once it is over.
    @ViewBuilder private var summary: some View {
        if ended, !running, !heard.isEmpty {
            PracticeSummaryCard(report: report(sound: false), share: { report(sound: true) },
                                hasRecording: recordings.contains { !$0.sound.isEmpty },
                                hear: { row, word in
                                    stopListening()
                                    chosen = ayat.prefix(row).reduce(0) { $0 + $1.count } + word
                                })
                .id("report")
                .transition(.opacity)
        }
    }

    @ViewBuilder private var progress: some View {
        if !heard.isEmpty && totalWords > 0 {
            ProgressView(value: Double(heard.count), total: Double(totalWords)) {
                Text("\(heard.count) of \(totalWords) words").font(.caption).foregroundStyle(Palette.muted)
            }
            .tint(Palette.green)
        }
    }

    private var words: some View {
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
            if surah != 1, !ayat.isEmpty { BismillahLine(surah: surah) } // Al-Fatihah has it as its first ayah
            ForEach(Array(ayat.enumerated()), id: \.offset) { ayahIndex, words in
                let base = ayat.prefix(ayahIndex).reduce(0) { $0 + $1.count }
                // Each ayah is given only what concerns it, so a new mark redraws one ayah, not the surah.
                let own = base..<(base + words.count)
                FlowWords(words: MushafModel.shared.spelled(words, surah: surah, ayah: ayahIndex + 1, font: arabicFont), base: base, number: ayahIndex + 1,
                          heard: own.reduce(into: [:]) { $0[$1] = heard[$1] },
                          marked: !running && place > 0 && own.contains(place) ? place : nil,
                          recited: recitedWord.flatMap { own.contains($0) ? $0 : nil })
                    .equatable()
            }
        }
        .frame(minHeight: wide ? max(0, pageHeight - 56) : nil, alignment: .top)
        .card(padding: wide ? 28 : 18)
    }

    @ViewBuilder private var tip: some View {
        if !ayat.isEmpty {
            Text("Tap any word to hear its ayah recited.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity)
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
                            Text(audio.reciter.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1).minimumScaleFactor(0.75)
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
                Text(speech.error ?? "To check your recitation, Daura needs its speech checker. It is downloaded once and then works without internet. Your voice never leaves your \(Device.name).")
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
        .readableBar()
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            Rectangle().fill(.bar).ignoresSafeArea()
        }
    }

    /// The same pattern as Ayah by Ayah: Start, then Stop and Pause while reciting, Stop and Continue while paused.
    private var controls: some View {
        VStack(spacing: 10) {
            if running || starting || paused {
                stage
            } else {
                Text(status)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(ended ? Palette.green : Palette.muted)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if paused && stoppedAtMistake {
                Button("It Was Right", systemImage: "checkmark") { acceptWord() }
                    .font(.subheadline.weight(.semibold))
                    .buttonStyle(.bordered)
                    .tint(Palette.green)
            }
            if running || starting {
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { stop() }
                    LessonButton("Pause", "pause.fill", Palette.green) { pause() }
                }
                .disabled(starting)
            } else if paused {
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { stop() }
                    LessonButton("Continue", "play.fill", Palette.green) { Task { await start(from: place) } }
                }
            } else {
                LessonButton(ended ? "Start Again" : "Start", ended ? "arrow.counterclockwise" : "play.fill", Palette.green) {
                    startOver()
                    Task { await start(from: 0) }
                }
                .disabled(ayat.isEmpty)
            }
        }
        .sensoryFeedback(.impact(weight: .medium), trigger: running)
    }

    /// A microphone that moves with the student's voice, or why it is paused.
    private var stage: some View {
        VStack(spacing: 6) {
            ZStack {
                if running || starting {
                    LiveMicrophone(session: session, on: running)
                } else {
                    Image(systemName: stoppedAtMistake ? "arrow.counterclockwise" : "pause.fill")
                        .font(.system(size: 28, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 68, height: 68)
                        .background((stoppedAtMistake ? Palette.goldDeep : Color(uiColor: .systemGray)).gradient, in: Circle())
                }
            }
            .frame(height: 92)
            .frame(maxWidth: .infinity)
            .accessibilityHidden(true)
            Text(running || starting ? (starting ? "Getting ready…" : status) : status)
                .font(.headline)
                .foregroundStyle(running ? Palette.goldDeep : stoppedAtMistake ? Palette.goldDeep : Palette.muted)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .contentTransition(.opacity)
                .animation(.default, value: status)
                .accessibilityAddTraits(.updatesFrequently)
        }
    }

    /// Stops for now; Continue goes on from the same word.
    private func pause() {
        halt()
        paused = true
        stoppedAtMistake = false
        status = "Paused"
    }

    /// Ends the recitation and shows how it went.
    private func stop() {
        halt()
        paused = false
        stoppedAtMistake = false
        ended = !heard.isEmpty
        status = heard.isEmpty ? "Tap Start, then recite." : "Stopped. Your report is above."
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

    /// Clears the marks, ready to recite from the first word.
    private func startOver() {
        heard = [:]
        recordings = []
        recordingOf = [:]
        ended = false
        stops = 0
        place = 0
        stoppedAtMistake = false
        paused = false
        status = "Tap Start, then recite."
    }

    /// The checker was wrong about the marked word: count it as correct and go on after it.
    private func acceptWord() {
        guard let word = heard[place] else { return }
        heard[place] = Follower.Word(index: word.index, level: .ok, notes: [])
        stoppedAtMistake = false
        if place + 1 < totalWords {
            place += 1
            Task { await start(from: place) }
        } else {
            place = 0
            paused = false
            ended = true
            status = "Surah finished. Masha'Allah!"
        }
    }

    /// Stops listening. The place is kept, so reciting can go on from there.
    private func halt() {
        go += 1
        if running {
            UIApplication.shared.isIdleTimerDisabled = false
            recordings.append(session.recording)
            // Up to 20 minutes can be heard again, in about 40 MB.
            for old in recordings.indices where recordings[old...].reduce(0, { $0 + $1.sound.count }) > 32000 * 1200 { recordings[old] = Recording() }
        }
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
            paused = place > 0
            status = "Microphone access is off. Allow it in Settings."
            return
        }
        do {
            let id = try await RecitationChecker.shared.begin(sounds, from: word, keepGoing: false)
            guard mine == go else { return } // left the screen meanwhile
            stopListening() // the checker would hear the reciter too
            audio.pause()
            session.keeps = true
            try session.start()
            ended = false
            heard = heard.filter { $0.key < word }
            stoppedAtMistake = false
            paused = false
            starting = false
            running = true
            UIApplication.shared.isIdleTimerDisabled = true // nobody touches the screen while reciting
            status = "Listening…"
            await listen(id: id, go: mine)
        } catch {
            guard mine == go else { return }
            halt()
            paused = place > 0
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
                paused = place > 0
            status = error.localizedDescription
            }
        }
    }

    private func show(_ result: Follower.Answer) {
        let checking = Checking(.nazra)
        for word in result.words {
            heard[word.index] = checking.judge(word)
            recordingOf[word.index] = recordings.count
        }
        place = min(result.done, max(0, totalWords - 1))
        switch result.state {
        case .mistake:
            halt()
            stops += 1
            paused = true
            stoppedAtMistake = heard[place] != nil
            status = "Check the marked word, then tap Continue to go on from it."
        case .lost:
            halt()
            paused = true
            status = place > 0 ? "The checker lost its place. Tap Continue and go on from the marked word."
                : "The checker could not follow. Tap Continue and start again."
        case .finished:
            halt()
            paused = false
            ended = true
            place = 0
            status = "Surah finished. Masha'Allah!"
        case .listening:
            status = result.begun ? "Listening…" : "Waiting for you to begin…"
        }
    }
}

extension ReciteView {
    /// The surah as far as it was recited, with its words marked.
    func report(sound withSound: Bool) -> PracticeReport {
        let last = heard.keys.max() ?? 0
        var rows: [PracticeReport.Ayah] = []
        var base = 0
        for (index, words) in ayat.enumerated() where base <= last {
            let levels = words.indices.reduce(into: [Int: Follower.Level]()) { if let word = heard[base + $1] { $0[$1] = word.level } }
            let tips = words.indices.reduce(into: [Int: [Rule]]()) { if let word = heard[base + $1], word.level == .tip { $0[$1] = word.rules } }
            rows.append(.init(id: index, number: index + 1,
                              words: MushafModel.shared.spelled(words, surah: surah, ayah: index + 1, font: arabicFont), levels: levels, tips: tips))
            base += words.count
        }
        let checked = heard.count, right = heard.values.count { $0.level.isCorrect }
        let share = checked == 0 ? 0 : Double(right) / Double(checked)
        let complete = last + 1 >= totalWords
        var lines = ["\(right) of \(checked) words correct"]
        if !complete { lines.append("Recited up to ayah \(rows.count) of \(ayat.count)") }
        if stops > 0 { lines.append(stops == 1 ? "Stopped once at a mistake" : "Stopped \(stops) times at a mistake") }
        var sound = Data()
        for recording in recordings where withSound && !recording.sound.isEmpty {
            sound += recording.sound + Data(count: 16000) // half a second between parts
        }
        let count = { (levels: Set<Follower.Level>) in heard.values.count { levels.contains($0.level) } }
        return PracticeReport(
            title: "Nazra Quran", surah: chapter?.name ?? "Surah \(surah)",
            ayat: rows.count == 1 ? "Ayah 1" : "Ayat 1–\(rows.count)",
            score: share.formatted(.percent.precision(.fractionLength(0)).rounded(rule: .down)), ratio: share,
            headline: complete ? (right == checked ? "Masha'Allah! Surah complete" : share >= 0.9 ? "Surah complete, very good"
                                  : share >= 0.6 ? "Surah complete, keep going" : "Surah complete, keep practising")
                : share >= 0.9 ? "Very good so far" : share >= 0.6 ? "Good, keep going" : "Keep practising",
            lines: lines,
            tallies: [.init(count: count([.ok]), title: "correct", color: Palette.green)]
                + (checkMode == .tajweed ? [.init(count: count([.tip]), title: "with a tip", color: Palette.tip)] : [])
                + [.init(count: count([.maybe]), title: "to improve", color: Palette.goldDeep),
                      .init(count: count([.likely]), title: "missed", color: .red)],
            rows: rows,
            recording: sound.isEmpty ? nil : Recording(sound: sound), mode: checkMode)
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

/// The Bismillah above the words being practised. It is not one of them, so it is not marked. At-Tawbah has none.
struct BismillahLine: View {
    let surah: Int
    @ScaledMetric(relativeTo: .title) private var size: CGFloat = 24
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @Environment(\.practiceWide) private var wide

    var body: some View {
        if surah != 9 {
            let face = ArabicFont.resolve(arabicFont)
            Text(face.bismillah)
                .font(face.font(size: size * (wide ? 1.3 : 1)))
                .foregroundStyle(Palette.muted) // green and gold are the marks of recited words
                .multilineTextAlignment(.center)
                .environment(\.layoutDirection, .rightToLeft)
                .frame(maxWidth: .infinity)
                .padding(.bottom, wide ? 14 : 8)
        }
    }
}

struct FlowWords: View, Equatable {
    let words: [String]
    let base: Int
    let number: Int
    let heard: [Int: Follower.Word]
    /// The word to go on from, underlined while stopped.
    let marked: Int?
    /// The word the reciter is saying.
    let recited: Int?
    /// One ayah by itself: bigger and in the middle.
    var large = false
    @ScaledMetric(relativeTo: .title) private var standardSize: CGFloat = 26
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    @Environment(\.practiceWide) private var wide
    /// A short ayah alone on an iPad's page is larger still.
    private var size: CGFloat {
        standardSize * (large ? (wide ? (words.count <= 40 ? 1.9 : 1.55) : 1.35) : wide ? 1.25 : 1)
    }

    var body: some View {
        Text(attributed)
            .font(ArabicFont.resolve(arabicFont).font(size: size))
            .lineSpacing(size * ArabicFont.resolve(arabicFont).lineSpacing)
            .frame(maxWidth: .infinity, alignment: large ? .center : .leading)
            .multilineTextAlignment(large ? .center : .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }

    nonisolated static func == (a: FlowWords, b: FlowWords) -> Bool {
        a.words == b.words && a.base == b.base && a.number == b.number && a.heard == b.heard
            && a.marked == b.marked && a.recited == b.recited && a.large == b.large
    }

    private var attributed: AttributedString {
        var result = AttributedString("\u{200F}") // right to left
        let face = ArabicFont.resolve(arabicFont)
        for (offset, word) in words.enumerated() {
            let index = base + offset
            var piece = face.styled(word + " ", size: size)
            if let mark = heard[index] {
                piece.foregroundColor = mark.level.color
            } else {
                piece.foregroundColor = Palette.ink
            }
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
    var isActive: Bool { active }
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
        try microphone.start(bufferSize: 2048) { [weak self] buffer, _ in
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
