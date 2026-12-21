import AVFoundation
import ReciteEngine
import SwiftUI

/// Practice Hifz: the chosen ayat are recited from memory. Each word stays covered until it is recited or asked for,
/// nothing interrupts the recitation, and at the end comes what was remembered and which ayat to go over again.
struct HifzView: View {
    private enum Phase { case setup, reciting, paused, done }
    /// How much of the words is shown before they are recited.
    private enum Prompt: Int { case hidden, first, all }
    /// The word in the panel, counted within its ayah.
    private struct Chosen: Equatable { var place: Int, word: Int }

    @AppStorage("recite.lastSurah") private var surah = 1
    @AppStorage("hifz.prompt") private var prompt = Prompt.hidden
    @AppStorage(Checking.Practice.hifz.key) private var checkMode = CheckMode.basic
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @Environment(\.scenePhase) private var scenePhase

    @State private var chapters: [MushafChapter] = []
    @State private var sounds: SurahSounds?
    /// Only the chosen ayat. All words on this screen are counted in these.
    @State private var part: SurahSounds?
    /// For each chosen ayah, its first word.
    @State private var starts: [Int] = []
    @State private var ticked: Set<Int> = []
    @State private var phase = Phase.setup
    @State private var heard: [Int: Follower.Word] = [:]
    /// Words before this have been recited, even if the checker gave no mark for one.
    @State private var passed = 0
    /// Words uncovered by tapping before reciting, which does not count.
    @State private var peeked: Set<Int> = []
    /// Words asked for while reciting.
    @State private var hints: Set<Int> = []
    @State private var stuck = false
    @State private var hearing = false
    @State private var problem: String?
    @State private var loadError: String?
    /// Changes whenever reciting starts or stops, so late answers from an earlier go are ignored.
    @State private var go = 0
    @State private var session = ReciteSession()
    /// One recording for each time the microphone was opened, and the one each word is in.
    @State private var recordings: [Recording] = []
    @State private var recordingOf: [Int: Int] = [:]
    /// The reciter is playing because of this screen.
    @State private var listening = false
    /// The ayat it recites after the present ones.
    @State private var later: [Int] = []
    @State private var player = WordPlayer()
    @State private var chosen: Chosen?
    @State private var showSurahs = false
    @State private var showAyat = false
    @State private var showReciters = false
    /// The words are beside the controls, on an iPad.
    @State private var wide = false
    @State private var pageHeight: CGFloat = 0

    private var audio: MushafAudio { .shared }
    private var speech: ReciteModel { .shared }
    private var chapter: MushafChapter? { chapters.first { $0.id == surah } }
    private var plan: [Int] { ticked.isEmpty ? Array(1...max(sounds?.ayat.count ?? 1, 1)) : ticked.sorted() }
    private var ayat: [[String]] { part?.ayat ?? [] }
    private var total: Int { (starts.last ?? 0) + (ayat.last?.count ?? 0) }

    var body: some View {
        page
            .navigationTitle("Practice Hifz")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .tabBar)
            .task { await prepare() }
            .onChange(of: surah) { Task { await load() } }
            .onChange(of: audio.state) { audioChanged() }
            .onChange(of: phase) { UIApplication.shared.isIdleTimerDisabled = phase == .reciting } // nobody touches the screen then
            .onChange(of: scenePhase) { if scenePhase == .background, phase == .reciting { pause() } }
            .onReceive(MicrophoneTrouble.publisher) { _ in if phase == .reciting { pause() } }
            .onDisappear {
                halt()
                stopListening()
                player.stop()
                UIApplication.shared.isIdleTimerDisabled = false
            }
    }

    private var page: some View {
        VStack(spacing: 0) {
            if wide {
                PracticeSplit { scrolling } panel: {
                    if phase == .setup {
                        place
                        settings
                    } else {
                        progress
                    }
                    tip
                } controls: { controls }
            } else {
                VStack(spacing: 0) {
                    if phase == .reciting || phase == .paused { progress.padding(.horizontal).padding(.bottom, 10) }
                    scrolling
                }
                .safeAreaInset(edge: .bottom) { controls.practiceBar() }
            }
        }
        .practiceWidth($wide)
        .dauraScreen(readable: !wide)
        .animation(.easeInOut(duration: 0.25), value: phase)
        .sheet(isPresented: $showSurahs) { SurahPicker(chapters: chapters, selection: $surah) }
        .sheet(isPresented: $showAyat) {
            AyahPicker(ayat: (sounds?.ayat ?? []).enumerated().map { spelled($1, $0 + 1).joined(separator: " ") }, ayah: plan.first ?? 1, ticked: ticked, choose: choose)
        }
        .sheet(isPresented: $showReciters) {
            ReciterPickerSheet(selection: Binding(get: { audio.reciterID }, set: { id in
                guard id != audio.reciterID else { return }
                stopListening()
                audio.stop()
                audio.reciterID = id
            }))
        }
        .sheet(isPresented: Binding(get: { chosen != nil }, set: { if !$0 { closeWord() } })) { wordPanel }
    }

    private var scrolling: some View {
        ScrollViewReader { scroll in
            content
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { pageHeight = $0 }
                .onChange(of: focus) { _, focus in
                    guard let focus else { return }
                    withAnimation(.easeInOut(duration: 0.5)) { scroll.scrollTo(focus.ayah, anchor: focus.anchor) }
                }
                .onChange(of: phase) { _, phase in
                    if phase == .done || phase == .setup { withAnimation { scroll.scrollTo("top", anchor: .top) } }
                }
        }
    }

    private var content: some View {
        ScrollView {
            VStack(spacing: 14) {
                if phase == .setup, !wide {
                    place
                    settings
                }
                if phase == .done { result }
                words
                if !wide { tip }
            }
            .id("top")
            .padding(.horizontal, wide ? 0 : nil)
            .padding(.bottom, wide ? 0 : 24)
        }
    }

    @ViewBuilder private var tip: some View {
        if !ayat.isEmpty, phase != .reciting {
            Text(phase == .done ? "Tap a word to compare it with your own voice, or an ayah's number to hear the ayah."
                 : "Tap a covered word to peek, or an ayah's number to hear the ayah.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
        }
    }

    // MARK: What to recite

    private var place: some View {
        VStack(spacing: 2) {
            Button { showSurahs = true } label: {
                HStack(spacing: 5) {
                    Text(chapter?.name ?? "Surah \(surah)").font(.headline).foregroundStyle(Palette.ink)
                    Image(systemName: "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(Palette.muted)
                }
                .frame(minHeight: 30)
                .contentShape(Rectangle())
            }
            .accessibilityHint("Choose another surah")
            Button { showAyat = true } label: {
                HStack(spacing: 5) {
                    Image(systemName: "checklist")
                    Text(ayatTitle).monospacedDigit().lineLimit(1)
                }
                .font(.subheadline)
                .foregroundStyle(Palette.green)
                .frame(minHeight: 30)
                .contentShape(Rectangle())
            }
            .disabled((sounds?.ayat.count ?? 0) < 2)
            .accessibilityHint("Choose which ayat to recite")
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .card(padding: 12)
    }

    private var ayatTitle: String {
        ticked.isEmpty ? "All \(plan.count) ayat" : "\(plan.count == 1 ? "Ayah" : "Ayat") \(AyahPicker.ranges(plan))"
    }

    private var settings: some View {
        VStack(spacing: 14) {
            HStack(spacing: 12) {
                Button { showReciters = true } label: {
                    HStack(spacing: 12) {
                        ReciterAvatar(reciter: audio.reciter, size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Listen first").font(.caption).foregroundStyle(Palette.muted)
                            Text(audio.reciter.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1).minimumScaleFactor(0.75)
                        }
                        Spacer(minLength: 0)
                    }
                    .contentShape(Rectangle())
                }
                .accessibilityHint("Choose another reciter")
                Button { listening ? stopListening() : listen(to: plan) } label: {
                    HStack(spacing: 6) {
                        if listening && audio.state == .loading {
                            ProgressView().controlSize(.small)
                        } else {
                            Image(systemName: listening ? "stop.fill" : "play.fill")
                        }
                        Text(listening ? "Stop" : "Listen")
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Palette.green)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(Palette.green.opacity(0.12), in: Capsule())
                }
                .accessibilityLabel(listening ? "Stop the reciter" : "Listen to the reciter")
            }
            .buttonStyle(.plain)
            .disabled(ayat.isEmpty)
            if let error = audio.error, !listening { Text(error).font(.caption).foregroundStyle(.red) }
            Divider()
            HStack {
                Text("Words").font(.subheadline).frame(width: 64, alignment: .leading)
                Picker("Words", selection: $prompt) {
                    Text("Hidden").tag(Prompt.hidden)
                    Text("First Word").tag(Prompt.first)
                    Text("Shown").tag(Prompt.all)
                }
                .pickerStyle(.segmented)
            }
            Text(prompt == .hidden ? "Each word appears when you recite it."
                 : prompt == .first ? "You see how each ayah begins. The rest appears when you recite it."
                 : "You see all the words, to warm up before hiding them.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
            Divider()
            CheckModeRow(.hifz)
        }
        .card(padding: 14)
    }

    // MARK: The words

    private var words: some View {
        // Lazy: drawing all of a long surah at once takes a second or more.
        LazyVStack(spacing: 14) {
            if let loadError, ayat.isEmpty {
                Text("The words could not be loaded").font(.headline)
                Text(loadError).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                Button("Try Again") { Task { await load() } }.buttonStyle(.bordered)
            } else if ayat.isEmpty {
                ProgressView().padding(30)
            }
            ForEach(Array(zip(ayat.indices, plan)), id: \.1) { place, number in
                // Each ayah is given only what concerns it, so a new mark redraws one ayah, not the surah.
                let own = starts[place]..<(starts[place] + ayat[place].count)
                CoveredAyah(words: spelled(ayat[place], number), number: number,
                            heard: own.reduce(into: [:]) { $0[$1 - own.lowerBound] = heard[$1]?.level },
                            shown: Set(own.filter { isShown($0, in: place, first: own.lowerBound) }.map { $0 - own.lowerBound }),
                            hinted: Set(hints.filter(own.contains).map { $0 - own.lowerBound }),
                            next: phase != .setup && phase != .done && own.contains(passed) ? passed - own.lowerBound : nil,
                            highlighted: chosen?.place == place ? chosen?.word : recited?.place == place ? recited?.word : nil,
                            tapWord: { tap($0, in: place) },
                            tapNumber: { if phase != .reciting { listening ? stopListening() : listen(to: [number]) } })
                    .equatable()
                    .id(number)
            }
        }
        .frame(maxWidth: .infinity, minHeight: wide ? max(0, pageHeight - 72) : nil, alignment: .top)
        .card(padding: wide ? 28 : 16)
    }

    private func isShown(_ word: Int, in place: Int, first: Int) -> Bool {
        prompt == .all || word < passed || heard[word] != nil || hints.contains(word)
            || prompt == .first && word == first
            || phase != .reciting && (peeked.contains(word) || recited?.place == place) // an ayah being heard is also read
    }

    private func spelled(_ words: [String], _ ayah: Int) -> [String] {
        MushafModel.shared.spelled(words, surah: surah, ayah: ayah, font: arabicFont)
    }

    private func place(of word: Int) -> Int { max(0, (starts.firstIndex { $0 > word } ?? starts.count) - 1) }

    /// The word the reciter is saying.
    private var recited: Chosen? {
        guard listening, let word = audio.word, let text = MushafModel.shared.text else { return nil }
        let verse = text.verseIndex(forWord: word)
        guard text.verseSurah[verse] == surah, let place = plan.firstIndex(of: text.verseAyah[verse]), ayat.indices.contains(place) else { return nil }
        return Chosen(place: place, word: min(word - text.verseFirst[verse], ayat[place].count - 1))
    }

    /// The place being recited, by the student or the reciter, which the page keeps in view.
    private var focus: RecitedPlace? {
        guard !ayat.isEmpty else { return nil }
        if phase == .reciting {
            let word = min(passed, total - 1), place = place(of: word)
            return RecitedPlace(ayah: plan[place], word: word - starts[place], of: ayat[place].count)
        }
        return recited.map { RecitedPlace(ayah: plan[$0.place], word: $0.word, of: ayat[$0.place].count) }
    }

    /// A covered word is uncovered; one that can be read opens, to hear it.
    private func tap(_ word: Int, in place: Int) {
        let index = starts[place] + word
        let covered = !isShown(index, in: place, first: starts[place])
        if phase == .reciting {
            if covered { hints.insert(index) }
        } else if covered {
            if phase == .setup { peeked.insert(index) } else { hints.insert(index) }
        } else {
            stopListening()
            chosen = Chosen(place: place, word: word)
        }
    }

    // MARK: While reciting

    private var progress: some View {
        VStack(spacing: 8) {
            HStack {
                Text("\(chapter?.name ?? "Surah \(surah)") · \(ayatTitle)").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1)
                Spacer(minLength: 8)
                Text("\(passed) of \(total) words").font(.caption.monospacedDigit()).foregroundStyle(Palette.muted)
            }
            ProgressView(value: Double(min(passed, total)), total: Double(max(total, 1))).tint(Palette.green)
            WordFlow(spacing: 14, lineSpacing: 6) {
                tally(count(.ok), "correct", Palette.green)
                if checkMode == .tajweed { tally(count(.tip), "tips", Palette.tip) }
                tally(count(.maybe), "to improve", Palette.goldDeep)
                tally(count(.likely), "missed", .red)
                if !hints.isEmpty { Label("\(hints.count)", systemImage: "lightbulb.fill").foregroundStyle(Palette.goldDeep).accessibilityLabel("\(hints.count) hints") }
            }
            .font(.caption.weight(.medium).monospacedDigit())
        }
        .card(padding: 12)
    }

    private func count(_ level: Follower.Level) -> Int { heard.values.count { $0.level == level } }

    private func tally(_ count: Int, _ title: String, _ color: Color) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text("\(count) \(title)").foregroundStyle(Palette.muted)
        }
    }

    private var controls: some View {
        VStack(spacing: 10) {
            if let problem {
                Text(problem).font(.subheadline.weight(.medium)).foregroundStyle(.red).multilineTextAlignment(.center)
            }
            switch phase {
            case _ where !speech.ready:
                SpeechDownload()
            case .setup:
                LessonButton("Start", "play.fill", Palette.green) { start() }.disabled(ayat.isEmpty)
            case .reciting:
                LiveMicrophone(session: session, on: hearing).frame(height: 84).accessibilityHidden(true)
                Text(!hearing ? "Get ready…" : stuck && prompt != .all ? "Stuck? Tap Hint for the next word." : passed == 0 ? "Recite from memory" : "Listening to you…")
                    .font(.headline)
                    .foregroundStyle(Palette.goldDeep)
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { finish() }
                    if prompt != .all { LessonButton("Hint", "lightbulb.fill", Palette.goldDeep) { hint() } }
                    LessonButton("Pause", "pause.fill", Palette.green) { pause() }
                }
            case .paused:
                Image(systemName: "pause.fill")
                    .font(.system(size: 28, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 68, height: 68)
                    .background(Color(uiColor: .systemGray).gradient, in: Circle())
                    .frame(height: 84)
                    .accessibilityHidden(true)
                Text("Paused").font(.headline).foregroundStyle(Palette.muted)
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { finish() }
                    LessonButton("Continue", "play.fill", Palette.green) { recite(from: min(passed, total - 1)) }
                }
            case .done:
                HStack(spacing: 10) {
                    LessonButton("Try Again", "arrow.counterclockwise", weak.isEmpty ? Palette.green : Color(uiColor: .systemGray)) { start() }
                    if !weak.isEmpty, weak.count < plan.count {
                        LessonButton(weak.count == 1 ? "Practise \(weak[0])" : "\(weak.count) Weak Ayat", "target", Palette.green) { practise(weak) }
                    }
                }
                Button("Choose Other Ayat") { reset() }.font(.subheadline.weight(.semibold)).tint(Palette.green).padding(.vertical, 4)
            }
        }
        .sensoryFeedback(.impact(weight: .medium), trigger: phase)
        .sensoryFeedback(.selection, trigger: hints)
    }

    // MARK: The result

    /// Recited words that were right, or nearly, without a hint.
    private var remembered: Int { heard.count { $0.value.level != .likely && !hints.contains($0.key) } }
    /// Every word that was recited, left out, or asked for.
    private var asked: Int { Set(heard.keys).union(hints).count }
    /// Ayat with a missed or asked-for word.
    private var weak: [Int] {
        let words = heard.filter { $0.value.level == .likely }.map(\.key) + hints
        return Set(words.map { plan[place(of: $0)] }).sorted()
    }

    private var result: some View {
        // A word that was nearly right counts as half, so the score matches the colours below it.
        let polish = heard.count { $0.value.level == .maybe && !hints.contains($0.key) }
        let share = asked == 0 ? 0 : (Double(remembered) - Double(polish) / 2) / Double(asked)
        return Group {
            if asked == 0 {
                VStack(spacing: 6) {
                    Text("Nothing was heard").font(.headline)
                    Text("Move closer to your \(Device.name) and try again.").font(.subheadline).foregroundStyle(Palette.muted)
                }
                .frame(maxWidth: .infinity)
                .card(padding: 16)
            } else {
                PracticeSummaryCard(report: report(share: share, sound: false), share: { report(share: share, sound: true) },
                                    hasRecording: recordings.contains { !$0.sound.isEmpty },
                                    hear: { place, word in
                                        stopListening()
                                        chosen = Chosen(place: place, word: word)
                                    })
            }
        }
    }

    /// The result and every ayah recited, with its words marked, to share.
    private func report(share: Double, sound withSound: Bool) -> PracticeReport {
        let lastWord = (heard.keys.max() ?? 0)
        let rows = plan.indices.filter { starts.indices.contains($0) && starts[$0] <= lastWord }.map { index in
            let first = starts[index], words = ayat[index]
            var levels: [Int: Follower.Level] = [:], tips: [Int: [Rule]] = [:]
            for i in words.indices {
                if hints.contains(first + i) { levels[i] = .maybe } else if let word = heard[first + i] { levels[i] = word.level }
                if let word = heard[first + i], word.level == .tip { tips[i] = word.rules }
            }
            return PracticeReport.Ayah(id: index, number: plan[index], words: spelled(words, plan[index]), levels: levels, tips: tips)
        }
        var lines = ["\(remembered) of \(asked) words from memory"]
        if !hints.isEmpty { lines.append(hints.count == 1 ? "1 hint asked for" : "\(hints.count) hints asked for") }
        if !weak.isEmpty { lines.append("\(weak.count == 1 ? "Go over ayah" : "Go over ayat") \(AyahPicker.ranges(weak))") }
        var sound = Data()
        for recording in recordings where withSound && !recording.sound.isEmpty {
            sound += recording.sound + Data(count: 32000 / 2) // half a second between parts
        }
        return PracticeReport(
            title: "Practice Hifz", surah: chapter?.name ?? "Surah \(surah)", ayat: ayatTitle,
            score: share.formatted(.percent.precision(.fractionLength(0)).rounded(rule: .down)), ratio: share,
            headline: weak.isEmpty && share >= 1 ? (passed >= total ? "Masha'Allah! All remembered" : "Masha'Allah! So far, all remembered")
                : weak.isEmpty ? "Masha'Allah! Remembered, with words to polish" : share >= 0.9 ? "Very good" : share >= 0.6 ? "Good, keep going" : "Keep practising",
            lines: lines,
            tallies: [.init(count: count(.ok), title: "correct", color: Palette.green)]
                + (checkMode == .tajweed ? [.init(count: count(.tip), title: "with a tip", color: Palette.tip)] : [])
                + [.init(count: count(.maybe), title: "to improve", color: Palette.goldDeep),
                      .init(count: count(.likely), title: "missed", color: .red)],
            rows: rows,
            recording: sound.isEmpty ? nil : Recording(sound: sound), mode: checkMode)
    }

    // MARK: One word

    @ViewBuilder private var wordPanel: some View {
        if let chosen, ayat.indices.contains(chosen.place) {
            let first = starts[chosen.place], count = ayat[chosen.place].count
            WordPanel(words: spelled(ayat[chosen.place], plan[chosen.place]),
                      colors: (0..<count).reduce(into: [:]) { $0[$1] = heard[first + $1].map(Self.mark) },
                      chosen: Binding(get: { self.chosen?.word }, set: { if let word = $0 { self.chosen?.word = word } }),
                      player: player,
                      play: { playWord($0, in: chosen.place, clear: $1, own: $2) },
                      hasOwn: { own(first + $0, last: false) != nil },
                      help: (0..<count).reduce(into: [:]) { $0[$1] = heard[first + $1] })
                .id(chosen.place)
        }
    }

    private static func mark(_ word: Follower.Word) -> (name: String, color: Color) {
        (word.level.title, word.level.color)
    }

    private func own(_ word: Int, last: Bool) -> Data? {
        guard let time = heard[word]?.time, let recording = recordingOf[word], recordings.indices.contains(recording) else { return nil }
        return recordings[recording].part((time.lowerBound - 0.06)...(time.upperBound + (last ? 0.3 : 0.03)))
    }

    private func playWord(_ word: Int, in place: Int, clear: Bool, own wanted: Bool) {
        let count = ayat[place].count, said = wanted ? own(starts[place] + word, last: word == count - 1) : nil
        if clear, let text = MushafModel.shared.text, let verse = text.verseIndex(surah: surah, ayah: plan[place]),
           text.verseWords(verse).count - 1 != count {
            player.noRecording()
            return
        }
        player.play(clear ? .init(surah: surah, ayah: plan[place], number: word + 1) : nil, own: said)
    }

    private func closeWord() {
        chosen = nil
        player.stop()
    }

    // MARK: The reciter

    /// Ayat that follow each other are recited without a break; the others come when those have ended.
    private func listen(to ayat: [Int]) {
        guard let first = ayat.first, let text = MushafModel.shared.text else { return }
        let run = ayat.enumerated().prefix { $1 == first + $0 }.map(\.element)
        guard let from = text.verseIndex(surah: surah, ayah: first), let through = text.verseIndex(surah: surah, ayah: run[run.count - 1]) else { return }
        closeWord()
        listening = true
        later = Array(ayat.dropFirst(run.count))
        Task { await audio.play(fromVerse: from, through: through, translated: false, text: text) }
    }

    private func audioChanged() {
        guard listening, audio.state == .idle else { return }
        if audio.error == nil, !later.isEmpty { listen(to: later) } else { listening = false }
    }

    private func stopListening() {
        guard listening else { return }
        listening = false
        audio.stop()
    }

    // MARK: Loading

    private static func tickedKey(_ surah: Int) -> String { "hifz.ayat.\(surah)" }

    private func prepare() async {
        if surah < 1 { surah = 1 }
        await MushafModel.shared.loadText()
        chapters = MushafModel.shared.text?.chapters ?? []
        if sounds == nil { await load() }
        if speech.ready { _ = try? await RecitationChecker.shared.prepare() }
    }

    private func load() async {
        reset()
        let wanted = surah
        (sounds, part) = (nil, nil)
        do {
            let loaded = try await RecitationChecker.surah(wanted)
            guard wanted == surah else { return }
            ticked = Set((UserDefaults.standard.string(forKey: Self.tickedKey(wanted)) ?? "").split(separator: ",").compactMap { Int($0) }.filter((1...loaded.ayat.count).contains))
            sounds = loaded
            loadError = nil
            takePart()
        } catch {
            guard wanted == surah else { return }
            loadError = error.localizedDescription
        }
    }

    private func choose(_ ayat: Set<Int>) {
        reset()
        ticked = ayat.count == sounds?.ayat.count ? [] : ayat
        UserDefaults.standard.set(ticked.sorted().map(String.init).joined(separator: ","), forKey: Self.tickedKey(surah))
        takePart()
    }

    private func takePart() {
        guard let sounds else { return }
        let some = ticked.isEmpty ? sounds : sounds.only(plan)
        starts = some.ayat.dropLast().reduce(into: [0]) { $0.append($0[$0.count - 1] + $1.count) }
        part = some
    }

    // MARK: Reciting

    /// Back to choosing, with nothing recited.
    private func reset() {
        halt()
        stopListening()
        closeWord()
        clear()
        phase = .setup
    }

    private func clear() {
        (heard, hints, peeked, recordings, recordingOf) = ([:], [], [], [], [:])
        passed = 0
        problem = nil
    }

    private func start() {
        clear()
        recite(from: 0)
    }

    private func practise(_ ayat: [Int]) {
        choose(Set(ayat))
        start()
    }

    private func pause() {
        halt()
        phase = .paused
    }

    private func finish() {
        halt()
        phase = .done
    }

    private func fail(_ reason: String) {
        halt()
        phase = heard.isEmpty ? .setup : .paused
        problem = reason
    }

    /// Closes the microphone and keeps what it heard.
    private func halt() {
        go += 1
        if hearing {
            recordings.append(session.recording)
            // Up to 20 minutes can be heard again, in about 40 MB.
            for old in recordings.indices where recordings[old...].reduce(0, { $0 + $1.sound.count }) > 32000 * 1200 { recordings[old] = Recording() }
        }
        session.stop()
        hearing = false
        stuck = false
    }

    private func hint() {
        guard let word = (passed..<max(passed, total)).first(where: { !isShown($0, in: place(of: $0), first: starts[place(of: $0)]) }) else { return }
        hints.insert(word)
        stuck = false
    }

    private func recite(from word: Int) {
        guard let part else { return }
        halt()
        stopListening()
        audio.pause() // the checker would hear it too
        closeWord()
        problem = nil
        heard = heard.filter { $0.key < word }
        passed = word
        phase = .reciting
        let mine = go
        Task {
            guard await AVAudioApplication.requestRecordPermission() else {
                if mine == go { fail("Microphone access is off. Allow it in Settings.") }
                return
            }
            do {
                let id = try await RecitationChecker.shared.begin(part, from: word, keepGoing: true)
                guard mine == go else { return }
                session.keeps = true
                try session.start()
                hearing = true
                try await follow(id: id, go: mine)
            } catch {
                if mine == go { fail(error.localizedDescription) }
            }
        }
    }

    /// Checks the sound piece by piece, each only after the last was answered: the checker needs it in order.
    private func follow(id: Int, go mine: Int) async throws {
        var moved = Date.now
        while mine == go {
            guard let piece = session.take() else {
                try? await Task.sleep(for: .milliseconds(50))
                continue
            }
            let result = try await RecitationChecker.shared.feed(piece, id: id)
            guard mine == go, let result else { return }
            let checking = Checking(.hifz)
            for word in result.words {
                heard[word.index] = checking.judge(word)
                recordingOf[word.index] = recordings.count
            }
            if result.done != passed || !result.words.isEmpty { moved = .now }
            passed = result.done
            // Longer than the longest madd or a breath.
            let waiting = Date.now.timeIntervalSince(moved) > 7
            if waiting != stuck { stuck = waiting }
            if result.state == .finished { finish() }
        }
    }
}

/// An ayah whose words can be covered. A covered word keeps its place, so nothing moves when it appears.
private struct CoveredAyah: View, Equatable {
    let words: [String]
    let number: Int
    let heard: [Int: Follower.Level]
    let shown: Set<Int>
    let hinted: Set<Int>
    /// The word to recite now.
    let next: Int?
    let highlighted: Int?
    let tapWord: (Int) -> Void
    let tapNumber: () -> Void
    @ScaledMetric(relativeTo: .title) private var standardSize: CGFloat = 27
    @Environment(\.practiceWide) private var wide
    private var size: CGFloat { wide ? standardSize * 1.25 : standardSize }
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    nonisolated static func == (a: CoveredAyah, b: CoveredAyah) -> Bool {
        a.words == b.words && a.number == b.number && a.heard == b.heard && a.shown == b.shown && a.hinted == b.hinted
            && a.next == b.next && a.highlighted == b.highlighted
    }

    var body: some View {
        WordFlow(spacing: 8, lineSpacing: size * 0.25) {
            ForEach(words.indices, id: \.self) { word($0) }
            Button(action: tapNumber) {
                Text(end).font(face.font(size: size)).foregroundStyle(Palette.gold).frame(minWidth: 32, minHeight: size * 1.7)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Hear ayah \(number)")
        }
        .environment(\.layoutDirection, .rightToLeft)
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    private var face: ArabicFont { ArabicFont.resolve(arabicFont) }

    private var end: AttributedString {
        let digits = number.formatted(.number.grouping(.never).locale(Locale(identifier: "ar@numbers=arab")))
        // The Madinah font draws its own ring around a number.
        return face == .madinah ? AttributedString(digits) : face.styled("﴿\(digits)﴾", size: size)
    }

    private func word(_ index: Int) -> some View {
        let shown = shown.contains(index), level = heard[index]
        let color = level?.color ?? (hinted.contains(index) ? Palette.goldDeep : Palette.ink)
        return Text(face.styled(words[index], size: size))
            .font(face.font(size: size))
            .foregroundStyle(shown ? color : .clear) // not .opacity, which hides the word from VoiceOver
            .fixedSize()
            .frame(minWidth: 22, minHeight: size * 1.7)
            .background {
                if !shown {
                    Capsule().fill(next == index ? Palette.green.opacity(0.28) : Palette.muted.opacity(0.16)).frame(height: size * 0.62)
                }
            }
            .background {
                if highlighted == index { RoundedRectangle(cornerRadius: 8).fill(Palette.gold.opacity(0.3)).padding(.horizontal, -3) }
            }
            .overlay(alignment: .bottom) {
                if hinted.contains(index) { Capsule().fill(Palette.gold).frame(height: 2) }
            }
            .contentShape(Rectangle())
            .onTapGesture { tapWord(index) }
            .animation(.easeOut(duration: 0.25), value: shown)
            .accessibilityLabel(shown ? words[index] : "Covered word \(index + 1)")
            .accessibilityAddTraits(.isButton)
    }
}

/// Words in lines, from the leading side.
struct WordFlow: Layout {
    let spacing: CGFloat, lineSpacing: CGFloat

    func makeCache(subviews: Subviews) -> [CGSize] { subviews.map { $0.sizeThatFits(.unspecified) } }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout [CGSize]) -> CGSize {
        let width = proposal.width ?? .infinity, lines = lines(cache, width)
        return CGSize(width: width.isFinite ? width : lines.map(\.width).max() ?? 0,
                      height: lines.reduce(0) { $0 + $1.height } + lineSpacing * CGFloat(max(0, lines.count - 1)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout [CGSize]) {
        var y = bounds.minY
        for line in lines(cache, bounds.width) {
            var x = bounds.minX
            for item in line.items {
                subviews[item].place(at: CGPoint(x: x, y: y + line.height / 2), anchor: .leading, proposal: .unspecified)
                x += cache[item].width + spacing
            }
            y += line.height + lineSpacing
        }
    }

    private func lines(_ sizes: [CGSize], _ width: CGFloat) -> [(items: Range<Int>, width: CGFloat, height: CGFloat)] {
        var lines: [(items: Range<Int>, width: CGFloat, height: CGFloat)] = []
        for (index, size) in sizes.enumerated() {
            if let last = lines.last, last.width + spacing + size.width <= width {
                lines[lines.count - 1] = (last.items.lowerBound..<(index + 1), last.width + spacing + size.width, max(last.height, size.height))
            } else {
                lines.append((index..<(index + 1), size.width, size.height))
            }
        }
        return lines
    }
}
