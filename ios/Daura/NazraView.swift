import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

/// Nazra Quran: reading the Qur'an aloud with a reciter's help, one ayah at a time or a whole surah.
struct NazraView: View {
    static let urdu = "ناظرہ قرآن"
    @AppStorage("nazra.fullSurah") private var fullSurah = false
    /// A lesson is running: everything else makes room for it.
    @State private var busy = false

    var body: some View {
        Group {
            if fullSurah { ReciteView() } else { AyahLessonView(busy: $busy) }
        }
        .safeAreaInset(edge: .top) {
            if !busy || fullSurah {
                Picker("Practice", selection: $fullSurah) {
                    Text("Ayah by Ayah").tag(false)
                    Text("Full Surah").tag(true)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                .padding(.vertical, 8)
                .background(Palette.canvas)
            }
        }
        .navigationTitle("Nazra Quran")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                HStack(spacing: 8) {
                    Text("Nazra Quran").font(.headline)
                    Text(Self.urdu).font(.subheadline).urdu().foregroundStyle(Palette.green)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Nazra Quran")
                .accessibilityAddTraits(.isHeader)
            }
        }
        .toolbar(.hidden, for: .tabBar)
    }
}

/// A lesson that runs by itself: the reciter recites an ayah, the student repeats it, the words are marked, and then
/// the reciter goes on with the same ayah or the next one, as chosen before starting.
private struct AyahLessonView: View {
    @Binding var busy: Bool

    private enum Phase { case setup, listening, reciting, marked, paused }

    /// One recitation of one ayah by the student.
    private struct Attempt: Identifiable {
        let id: Int
        let ayah: Int
        /// Which time this ayah was recited.
        let number: Int
        let heard: [Int: Follower.Word]
        var recording: Recording?
        var correct: Int { heard.values.count { $0.level == .ok } }
    }

    /// The word in the panel: of the ayah, or of an attempt.
    private struct Chosen { var word: Int, ayah: Int, attempt: Int? }

    @AppStorage("recite.lastSurah") private var surah = 1
    @AppStorage("lesson.reciter") private var reciterID = 12 // Al-Husary's slow recitation for students
    /// How often to practise each ayah before the next one; 0 to stay on it.
    /// How many times each ayah is recited; a new key, so everyone starts at the new default of once.
    @AppStorage("lesson.repeat") private var times = 1
    @AppStorage("lesson.speed") private var speed = 1.0
    @AppStorage("quran.translation") private var translationID = 20
    @AppStorage("quran.showTranslation") private var showTranslation = true
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @Environment(\.scenePhase) private var scenePhase

    @State private var chapters: [MushafChapter] = []
    @State private var sounds: SurahSounds?
    @State private var ayah = 1
    /// The ayat ticked for practice; none means the whole surah.
    @State private var ticked: Set<Int> = []
    @State private var phase = Phase.setup
    /// What was going on when the lesson was paused.
    @State private var pausedIn = Phase.listening
    /// The microphone is open, so nothing the student says is lost.
    @State private var hearing = false
    @State private var round = 1
    /// How often in a row nothing was heard.
    @State private var unheard = 0
    @State private var heard: [Int: Follower.Word] = [:]
    @State private var attempts: [Attempt] = []
    @State private var translations: [String] = []
    @State private var message: String?
    @State private var problem: String?
    @State private var loadError: String?
    /// Changes whenever a step starts or stops, so late answers from an earlier one are ignored.
    @State private var go = 0
    @State private var session = ReciteSession()
    @State private var player = WordPlayer()
    @State private var chosen: Chosen?
    @State private var playingAttempt: Int?
    /// The Lesson panel is open while the lesson runs.
    @State private var showLesson = false
    @State private var showSurahs = false
    @State private var showAyat = false
    @State private var showReciters = false

    private var audio: MushafAudio { .shared }
    private var speech: ReciteModel { .shared }
    private var chapter: MushafChapter? { chapters.first { $0.id == surah } }
    private var count: Int { sounds?.ayat.count ?? 0 }
    private var reciter: MushafReciter { .find(reciterID) }
    private var running: Bool { [.listening, .reciting, .marked].contains(phase) }
    /// The ayat to practise, in order.
    private var plan: [Int] { ticked.isEmpty ? Array(1...max(count, 1)) : ticked.sorted() }
    private var previous: Int? { plan.last { $0 < ayah } }
    private var next: Int? { plan.first { $0 > ayah } }
    private var translationKey: String { showTranslation ? "\(surah)-\(translationID)" : "" }

    private func words(_ ayah: Int) -> [String] {
        guard let ayat = sounds?.ayat, ayat.indices.contains(ayah - 1) else { return [] }
        return ayat[ayah - 1]
    }

    /// Where the recitation is in an ayah too long for the screen.
    private var focus: RecitedPlace? {
        let count = words(ayah).count
        guard count > 15, let word = phase == .reciting ? heard.keys.max() ?? 0 : recited else { return nil }
        return RecitedPlace(ayah: ayah, word: word, of: max(count, 26))
    }

    private var page: some View {
        ScrollViewReader { scroll in
            scrolling.onChange(of: focus) { _, focus in
                guard let focus else { return }
                withAnimation(.easeInOut(duration: 0.5)) { scroll.scrollTo("ayah", anchor: focus.anchor) }
            }
        }
    }

    private var scrolling: some View {
        VStack(spacing: 0) {
            if phase != .setup { // stays in sight while the page follows the recitation
                place.padding(.horizontal).padding(.bottom, 10).layoutPriority(1)
            }
            content
        }
        .dauraScreen()
        .safeAreaInset(edge: .bottom) { controls }
        .sheet(isPresented: $showSurahs) { SurahPicker(chapters: chapters, selection: $surah) }
        .sheet(isPresented: $showAyat) { AyahPicker(ayat: (1...max(count, 1)).map { spelled($0).joined(separator: " ") }, ayah: ayah, ticked: ticked, choose: choose) }
        .sheet(isPresented: $showReciters) {
            ReciterPickerSheet(selection: $reciterID)
        }
        .sheet(isPresented: showWord) { wordPanel }
    }

    private var content: some View {
        ScrollView {
            VStack(spacing: 14) {
                if phase == .setup { place }
                if !running, !attempts.isEmpty { summary }
                lesson
                if phase == .setup { settings.card(padding: 14) }
                if !attempts.isEmpty { history }
            }
            .padding(.horizontal)
            .padding(.bottom, 24)
            .animation(.easeInOut(duration: 0.25), value: phase == .setup)
            .animation(.easeInOut(duration: 0.25), value: attempts.count)
        }
    }

    var body: some View {
        page
            .environment(\.openURL, tap(attempt: nil))
            .task { await prepare() }
            .task(id: translationKey) { await loadTranslation() }
            .onChange(of: surah) { Task { await load() } }
            .onChange(of: audio.state) { audioChanged() }
            .onChange(of: running) { UIApplication.shared.isIdleTimerDisabled = running } // nobody touches the screen then
            .onChange(of: phase == .setup) { _, setup in withAnimation(.easeInOut(duration: 0.25)) { busy = !setup } }
            .onChange(of: speed) { audio.speed = Float(speed) }
            .onChange(of: reciterID) { pausedIn = .listening } // hear the new one first
            .onChange(of: scenePhase) { if scenePhase == .background, running { pause() } }
            .onReceive(MicrophoneTrouble.publisher) { _ in if running { pause() } }
            .onDisappear {
                stop()
                busy = false
                UIApplication.shared.isIdleTimerDisabled = false
            }
    }

    // MARK: Where we are

    private var place: some View {
        VStack(spacing: 10) {
            HStack(spacing: 4) {
                arrow("chevron.left", label: "Previous ayah", enabled: previous != nil) { if let previous { open(previous) } }
                if phase == .setup {
                    VStack(spacing: 2) {
                        surahButton
                        ayahButton
                    }
                    .frame(maxWidth: .infinity)
                } else {
                    Button { withAnimation(.easeInOut(duration: 0.25)) { showLesson.toggle() } } label: {
                        VStack(spacing: 1) {
                            HStack(spacing: 4) {
                                Text("Lesson")
                                Image(systemName: "chevron.down").imageScale(.small).rotationEffect(.degrees(showLesson ? 180 : 0))
                            }
                            .font(.caption.weight(.medium))
                            .foregroundStyle(Palette.green)
                            Text("\(chapter?.name ?? "Surah \(surah)") · \(ayahTitle)")
                                .font(.subheadline.weight(.semibold).monospacedDigit())
                                .foregroundStyle(Palette.ink)
                                .lineLimit(1)
                                .minimumScaleFactor(0.7)
                        }
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .contentShape(Rectangle())
                    }
                    .accessibilityHint(showLesson ? "Hides the selected ayat and settings" : "Shows the selected ayat and settings")
                }
                arrow("chevron.right", label: "Next ayah", enabled: next != nil) { if let next { open(next) } }
            }
            .buttonStyle(.plain)
            if phase == .setup {
                ProgressView(value: Double(plan.count { $0 <= ayah }), total: Double(plan.count))
                    .tint(Palette.green)
                    .accessibilityHidden(true)
            } else if showLesson {
                ViewThatFits(in: .vertical) { // scrolls with very large text
                    panel
                    ScrollView { panel }
                }
                .transition(.opacity)
            }
        }
        .card(padding: phase == .setup ? 12 : 2)
    }

    private var surahButton: some View {
        Button { showSurahs = true } label: {
            HStack(spacing: 5) {
                Text(chapter?.name ?? "Surah \(surah)").font(.headline).foregroundStyle(Palette.ink)
                Image(systemName: "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(Palette.muted)
            }
            .frame(minHeight: 30)
            .contentShape(Rectangle())
        }
        .accessibilityHint("Choose another surah")
    }

    private var panel: some View {
        VStack(spacing: 14) {
            Divider()
            selected
            Divider()
            settings
        }
        .padding(.horizontal, 12)
        .padding(.bottom, 12)
    }

    /// The chosen ayat, in the Lesson panel.
    private var selected: some View {
        Button { choosing { showAyat = true } } label: {
            HStack(spacing: 12) {
                Image(systemName: "checklist").font(.title3).foregroundStyle(Palette.green).frame(width: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Selected ayat").font(.caption).foregroundStyle(Palette.muted)
                    Text(ticked.isEmpty ? "All \(count)" : AyahPicker.ranges(plan)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(2)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(Color(uiColor: .tertiaryLabel))
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(count < 2)
        .accessibilityHint("Choose which ayat to practise")
    }

    /// A choice covers the screen, so a running lesson waits for it.
    private func choosing(_ show: () -> Void) {
        if running { pause() }
        show()
    }

    private var ayahTitle: String {
        ticked.isEmpty ? "Ayah \(ayah) of \(max(count, 1))"
            : "Ayah \(ayah) · \(plan.count { $0 <= ayah }) of \(plan.count) selected"
    }

    private var ayahButton: some View {
        Button { showAyat = true } label: {
            HStack(spacing: 5) {
                Image(systemName: "checklist")
                Text(ticked.isEmpty ? "\(ayahTitle) · All selected" : ayahTitle).monospacedDigit()
            }
            .font(.subheadline)
            .foregroundStyle(Palette.green)
            .frame(minHeight: 26)
                .contentShape(Rectangle())
        }
        .disabled(count < 2)
        .accessibilityHint("Choose which ayat to practise")
    }

    private func arrow(_ symbol: String, label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.body.weight(.semibold))
                .foregroundStyle(enabled ? Palette.green : Color(uiColor: .tertiaryLabel))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    // MARK: The ayah

    private var lesson: some View {
        VStack(spacing: phase == .setup ? 14 : 8) {
            if let loadError, sounds == nil {
                Text("The words could not be loaded").font(.headline)
                Text(loadError).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                Button("Try Again") { Task { await load() } }.buttonStyle(.bordered)
            } else if sounds == nil {
                ProgressView().padding(40)
            } else {
                FlowWords(words: spelled(ayah), base: 0, number: ayah, heard: heard, marked: nil,
                          recited: chosen.map { $0.attempt == nil ? $0.word : nil } ?? recited, large: true)
                    .equatable()
                    .id("ayah")
                if phase == .setup {
                    Text("Tap a word to hear it.").font(.caption).foregroundStyle(Palette.muted)
                }
                if showTranslation, let translation = QuranTranslation.find(translationID), translations.indices.contains(ayah - 1) {
                    if phase == .setup { Divider() }
                    Text(translations[ayah - 1])
                        .foregroundStyle(Palette.muted)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .translationText(translation, font: phase == .setup ? .callout : .footnote)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .card(padding: phase == .setup ? 20 : 14)
    }

    /// Whose turn it is: the reciter, or a microphone that moves with the student's voice.
    private var stage: some View {
        VStack(spacing: 6) {
            ZStack {
                switch phase {
                case .reciting:
                    LiveMicrophone(session: session, on: hearing)
                case .listening:
                    ReciterAvatar(reciter: reciter, size: 64)
                        .padding(5)
                        .overlay {
                            Circle().stroke(Palette.green, lineWidth: 3)
                                .phaseAnimator([1, 0.25]) { $0.opacity($1) } animation: { _ in .easeInOut(duration: 0.9) }
                        }
                case .marked, .paused, .setup:
                    Image(systemName: phase == .marked ? (allCorrect ? "checkmark" : "arrow.counterclockwise") : "pause.fill")
                        .font(.system(size: 28, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 68, height: 68)
                        .background((phase == .marked ? (allCorrect ? Palette.green : Palette.goldDeep) : Color(uiColor: .systemGray)).gradient, in: Circle())
                }
            }
            .frame(height: 92)
            .frame(maxWidth: .infinity)
            .accessibilityHidden(true)
            Text(stageTitle)
                .font(.headline)
                .foregroundStyle(phase == .reciting && hearing ? Palette.goldDeep : phase == .paused ? Palette.muted : phase == .marked && !allCorrect ? Palette.goldDeep : Palette.green)
                .multilineTextAlignment(.center)
                .accessibilityAddTraits(.updatesFrequently)
            Text(times == 0 ? "Time \(round)" : "Time \(min(round, times)) of \(times)")
                .font(.footnote.weight(.medium).monospacedDigit())
                .foregroundStyle(Palette.muted)
        }
    }

    private var stageTitle: String {
        switch phase {
        case .listening: audio.state == .loading ? "Loading the reciter…" : "Listen to the reciter"
        case .reciting: !hearing ? "Get ready…" : heard.isEmpty ? "Your turn: recite now" : "Listening to you…"
        case .marked: message ?? ""
        case .paused, .setup: "Paused"
        }
    }

    private var allCorrect: Bool { toImprove == 0 && !heard.isEmpty }

    private var toImprove: Int { words(ayah).indices.filter { heard[$0]?.level != .ok }.count }

    private func spelled(_ ayah: Int) -> [String] {
        MushafModel.shared.spelled(words(ayah), surah: surah, ayah: ayah, font: arabicFont)
    }

    /// The word the reciter is saying.
    private var recited: Int? {
        guard phase == .listening, let word = audio.word, let text = MushafModel.shared.text,
              let verse = text.verseIndex(surah: surah, ayah: ayah), text.verseIndex(forWord: word) == verse else { return nil }
        return min(word - text.verseFirst[verse], words(ayah).count - 1)
    }

    // MARK: Settings, in the Lesson panel once it has started

    private var settings: some View {
        VStack(spacing: 14) {
            Button { choosing { showReciters = true } } label: {
                HStack(spacing: 12) {
                    ReciterAvatar(reciter: reciter, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Reciter · \(reciter.style)").font(.caption).foregroundStyle(Palette.muted)
                        Text(reciter.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.up.chevron.down").font(.footnote.weight(.semibold)).foregroundStyle(Color(uiColor: .tertiaryLabel))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Choose another reciter")
            Divider()
            setting("Speed") {
                Picker("Speed", selection: $speed) {
                    Text("0.5×").tag(0.5)
                    Text("0.75×").tag(0.75)
                    Text("1×").tag(1.0)
                }
            }
            setting("Repeat") {
                Picker("Repeat", selection: $times) {
                    ForEach([1, 2, 3, 5], id: \.self) { Text($0 == 1 ? "1 time" : "\($0) times").tag($0) }
                }
            }
            Text(times == 1 ? "You recite each ayah once, then the next one begins."
                 : "You recite each ayah \(times) times, then the next one begins.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func setting(_ title: String, @ViewBuilder picker: () -> some View) -> some View {
        HStack {
            Text(title).font(.subheadline).frame(width: 64, alignment: .leading)
            picker().pickerStyle(.segmented)
        }
    }

    // MARK: Every attempt

    private var history: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionTitle(title: "Your Attempts")
            HStack(spacing: 14) {
                legend("Correct", Palette.green)
                legend("Can be improved", Palette.goldDeep)
                legend("Mistake or missed", .red)
            }
            .font(.caption)
            .foregroundStyle(Palette.muted)
            LazyVStack(spacing: 8) {
                ForEach(attempts.reversed()) { row($0) }
            }
            Text("Tap a word to compare it with your own voice. Your recitations are not saved.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
        }
    }

    /// Ayat whose last attempt had a word that was not right.
    private var weak: [Int] {
        var last: [Int: Attempt] = [:]
        for attempt in attempts { last[attempt.ayah] = attempt }
        return last.values.filter { $0.correct < words($0.ayah).count }.map(\.ayah).sorted()
    }

    /// The lesson so far: shown when it stops.
    private var summary: some View {
        let weak = weak
        return PracticeSummaryCard(
            report: report(sound: false), share: { report(sound: true) },
            hasRecording: attempts.contains { $0.recording != nil },
            again: weak.isEmpty ? nil : (weak.count == 1 ? "Practise Ayah \(weak[0]) Again" : "Practise These \(weak.count) Ayat Again", {
                // The earlier attempts stay, so the report shows how these ayat came along.
                choose(Set(weak))
                open(weak[0])
                start()
            }))
        .transition(.opacity)
    }

    /// Every attempt, oldest first, with its words marked, to share.
    private func report(sound withSound: Bool = true) -> PracticeReport {
        let practised = Set(attempts.map(\.ayah)).sorted()
        let words = attempts.reduce(0) { $0 + self.words($1.ayah).count }
        let right = attempts.reduce(0) { $0 + $1.correct }
        let perfect = attempts.count { $0.correct == self.words($0.ayah).count }
        var sound = Data()
        for attempt in attempts where withSound {
            guard let recording = attempt.recording else { continue }
            let times = attempt.heard.values.compactMap(\.time)
            let from = max(0, (times.map(\.lowerBound).min() ?? 0) - 0.3), to = (times.map(\.upperBound).max() ?? 0) + 0.6
            let start = min(recording.sound.count, Int(from * 16000) * 2), end = min(recording.sound.count, Int(to * 16000) * 2)
            guard end > start else { continue }
            sound += recording.sound.subdata(in: start..<end) + Data(count: 16000) // half a second between attempts
        }
        let share = words == 0 ? 0 : Double(right) / Double(words)
        var lines = ["\(right) of \(words) words correct",
                     "\(attempts.count) \(attempts.count == 1 ? "attempt" : "attempts"), \(perfect) without a mistake"]
        // How the ayat recited more than once came along, from the first try to the last.
        for number in practised {
            let tries = attempts.filter { $0.ayah == number }
            guard tries.count > 1, let first = tries.first, let last = tries.last, last.correct > first.correct else { continue }
            let all = self.words(number).count
            lines.append("Ayah \(number): \(first.correct) → \(last.correct) of \(all) correct")
        }
        return PracticeReport(
            title: "Nazra Quran", surah: chapter?.name ?? "Surah \(surah)",
            ayat: "\(practised.count == 1 ? "Ayah" : "Ayat") \(AyahPicker.ranges(practised))",
            score: share.formatted(.percent.precision(.fractionLength(0)).rounded(rule: .down)), ratio: share,
            headline: right == words ? "Masha'Allah! All correct" : share >= 0.9 ? "Very good" : share >= 0.6 ? "Good, keep going" : "Keep practising",
            lines: Array(lines.prefix(5)),
            tallies: [.init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .ok } }, title: "correct", color: Palette.green),
                      .init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .tip || $0.level == .maybe } }, title: "to improve", color: Palette.goldDeep),
                      .init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .likely } }, title: "missed", color: .red)],
            rows: attempts.map { attempt in
                .init(id: attempt.id, number: attempt.ayah, note: "Ayah \(attempt.ayah) · Attempt \(attempt.number)",
                      words: spelled(attempt.ayah), levels: attempt.heard.mapValues(\.level))
            },
            recording: sound.isEmpty ? nil : Recording(sound: sound))
    }

    private func row(_ attempt: Attempt) -> some View {
        let total = words(attempt.ayah).count, on = playingAttempt == attempt.id && player.playing != nil
        return VStack(spacing: 0) {
            HStack {
                Text("Ayah \(attempt.ayah) · Attempt \(attempt.number)").font(.caption.weight(.semibold)).foregroundStyle(Palette.muted)
                Spacer()
                Text("\(attempt.correct) of \(total) correct")
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(attempt.correct == total ? Palette.green : Palette.goldDeep)
                if attempt.recording != nil {
                    Button { on ? stopPlayer() : playBack(attempt) } label: {
                        Image(systemName: on ? "stop.circle.fill" : "play.circle.fill")
                            .font(.title2)
                            .foregroundStyle(Palette.green)
                            .frame(width: 44, height: 32)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(on ? "Stop" : "Hear this attempt")
                }
            }
            .frame(minHeight: 32)
            FlowWords(words: spelled(attempt.ayah), base: 0, number: attempt.ayah, heard: attempt.heard, marked: nil,
                      recited: chosen.flatMap { $0.attempt == attempt.id ? $0.word : nil })
                .equatable()
                .environment(\.openURL, tap(attempt: attempt))
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
        .card(padding: 0, radius: 16)
        .transition(.move(edge: .top).combined(with: .opacity))
    }

    private func legend(_ title: String, _ color: Color) -> some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(title)
        }
    }

    private func playBack(_ attempt: Attempt) {
        if running { pause() }
        let times = attempt.heard.values.compactMap(\.time)
        guard let from = times.map(\.lowerBound).min(), let to = times.map(\.upperBound).max() else { return }
        playingAttempt = attempt.id
        player.play(nil, own: attempt.recording?.part((from - 0.3)...(to + 0.6)))
    }

    private func stopPlayer() {
        player.stop()
        playingAttempt = nil
    }

    // MARK: One word

    private var showWord: Binding<Bool> {
        Binding(get: { chosen != nil }, set: { shown in
            if !shown { closeWord() }
        })
    }

    /// Tapping a word pauses the lesson and opens the word.
    private func tap(attempt: Attempt?) -> OpenURLAction {
        OpenURLAction { url in
            guard let word = Int(url.lastPathComponent) else { return .discarded }
            if attempt == nil, phase == .reciting { return .discarded }
            if running { pause() }
            playingAttempt = nil
            chosen = Chosen(word: word, ayah: attempt?.ayah ?? ayah, attempt: attempt?.id)
            return .handled
        }
    }

    @ViewBuilder private var wordPanel: some View {
        if let chosen {
            let attempt = attempts.first { $0.id == chosen.attempt }
            WordPanel(words: spelled(chosen.ayah), colors: marks(attempt?.heard ?? [:]),
                      chosen: Binding(get: { self.chosen?.word }, set: { if let word = $0 { self.chosen?.word = word } }),
                      player: player,
                      play: { playWord($0, of: chosen.ayah, attempt: attempt, clear: $1, own: $2) },
                      hasOwn: { attempt?.recording != nil && attempt?.heard[$0]?.time != nil })
                .id(chosen.attempt ?? -1)
        }
    }

    private func marks(_ heard: [Int: Follower.Word]) -> [Int: (name: String, color: Color)] {
        heard.mapValues { word in
            switch word.level {
            case .ok: ("Correct", Palette.green)
            case .tip, .maybe: ("Can be improved", Palette.goldDeep)
            case .likely: ("Mistake or missed", .red)
            }
        }
    }

    private func playWord(_ index: Int, of ayah: Int, attempt: Attempt?, clear: Bool, own: Bool) {
        let count = words(ayah).count
        var said: Data?
        if own, let time = attempt?.heard[index]?.time {
            said = attempt?.recording?.part((time.lowerBound - 0.06)...(time.upperBound + (index == count - 1 ? 0.3 : 0.03)))
        }
        if clear, let text = MushafModel.shared.text, let verse = text.verseIndex(surah: surah, ayah: ayah),
           text.verseWords(verse).count - 1 != count {
            player.noRecording()
            return
        }
        player.play(clear ? .init(surah: surah, ayah: ayah, number: index + 1) : nil, own: said, speed: speed)
    }

    private func closeWord() {
        chosen = nil
        stopPlayer()
    }

    // MARK: The button

    private var controls: some View {
        VStack(spacing: 10) {
            if let note = problem ?? (phase == .setup ? message : nil) {
                Text(note)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(problem == nil ? Palette.green : .red)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if phase != .setup { stage }
            if !speech.ready {
                SpeechDownload()
            } else if running {
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { stop() }
                    LessonButton("Pause", "pause.fill", Palette.green) { pause() }
                }
            } else if phase == .paused {
                HStack(spacing: 10) {
                    LessonButton("Stop", "stop.fill", .red) { stop() }
                    LessonButton("Continue", "play.fill", Palette.green) { resume() }
                }
            } else {
                LessonButton("Start", "play.fill", Palette.green) { start() }
                    .disabled(sounds == nil)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .readableBar()
        .frame(maxWidth: .infinity)
        .background(alignment: .top) { Rectangle().fill(.bar).ignoresSafeArea() }
        .sensoryFeedback(.impact(weight: .medium), trigger: phase)
    }

    // MARK: Loading

    private static func placeKey(_ surah: Int) -> String { "lesson.ayah.\(surah)" }
    private static func tickedKey(_ surah: Int) -> String { "lesson.ayat.\(surah)" }

    /// New ayat to practise. All of them is the same as none ticked.
    private func choose(_ chosen: Set<Int>) {
        ticked = chosen.count == count ? [] : chosen
        UserDefaults.standard.set(ticked.sorted().map(String.init).joined(separator: ","), forKey: Self.tickedKey(surah))
        if let first = plan.first, !ticked.isEmpty { open(first) }
    }

    private func prepare() async {
        if surah < 1 { surah = 1 }
        await MushafModel.shared.loadText()
        chapters = MushafModel.shared.text?.chapters ?? []
        if sounds == nil { await load() }
        if speech.ready { _ = try? await RecitationChecker.shared.prepare() }
    }

    private func load() async {
        stop()
        let wanted = surah
        sounds = nil
        attempts = []
        do {
            let loaded = try await RecitationChecker.surah(wanted)
            guard wanted == surah else { return }
            let all = 1...loaded.ayat.count
            ticked = Set((UserDefaults.standard.string(forKey: Self.tickedKey(wanted)) ?? "").split(separator: ",").compactMap { Int($0) }.filter(all.contains))
            ayah = min(max(1, UserDefaults.standard.integer(forKey: Self.placeKey(wanted))), loaded.ayat.count)
            if !ticked.isEmpty, !ticked.contains(ayah) { ayah = ticked.min() ?? 1 }
            sounds = loaded
            loadError = nil
        } catch {
            guard wanted == surah else { return }
            loadError = error.localizedDescription
        }
    }

    private func loadTranslation() async {
        translations = []
        guard showTranslation, translationID != 0 else { return }
        let wanted = surah, id = translationID
        var found = await FlowingStore.saved("\(wanted)-\(id)")?.map(\.translation)
        if found == nil { found = try? await QuranAPI.translation(chapter: wanted, id: id) }
        guard !Task.isCancelled, let found else { return }
        translations = found
    }

    // MARK: The lesson

    private func start() {
        closeWord()
        showLesson = false
        round = 1
        unheard = 0
        listen()
    }

    /// Goes to an ayah. A running lesson goes on from there.
    private func open(_ number: Int) {
        let going = running
        halt()
        pausedIn = .listening
        ayah = number
        round = 1
        unheard = 0
        heard = [:]
        UserDefaults.standard.set(number, forKey: Self.placeKey(surah))
        if going { listen() }
    }

    /// Ends whatever is being played or recorded.
    private func halt() {
        go += 1
        session.stop()
        hearing = false
        if phase == .listening { audio.stop() }
        message = nil
        problem = nil
    }

    private func stop() {
        halt()
        closeWord()
        heard = [:]
        phase = .setup
    }

    private func pause() {
        pausedIn = phase == .marked && heard.isEmpty ? .listening : phase
        halt()
        heard = [:]
        phase = .paused
    }

    /// Goes on with the same turn, from the beginning of the ayah.
    private func resume() {
        closeWord()
        problem = nil
        switch pausedIn {
        case .reciting: recite()
        case .marked: proceed()
        default: listen()
        }
    }

    private func fail(_ reason: String) {
        stop()
        problem = reason
    }

    /// The reciter's turn.
    private func listen() {
        guard let text = MushafModel.shared.text, let verse = text.verseIndex(surah: surah, ayah: ayah) else { return }
        halt()
        closeWord()
        heard = [:]
        phase = .listening
        audio.speed = Float(speed)
        let mine = go
        Task {
            await audio.play(fromVerse: verse, reciter: reciterID, lesson: {
                if mine == go { recite() }
            }, text: text)
        }
    }

    /// The recitation stopped by itself: without a connection, or from the lock screen.
    private func audioChanged() {
        guard phase == .listening else { return }
        if audio.state == .idle { fail(audio.error ?? "The recitation stopped.") }
        if audio.state == .paused { pause() }
    }

    /// The student's turn.
    private func recite() {
        guard let sounds else { return }
        halt()
        heard = [:]
        phase = .reciting
        let only = sounds.only(ayah), mine = go
        Task {
            guard await AVAudioApplication.requestRecordPermission() else {
                if mine == go { fail("Microphone access is off. Allow it in Settings.") }
                return
            }
            do {
                let id = try await RecitationChecker.shared.begin(only, from: 0, keepGoing: true)
                guard mine == go else { return }
                session.keeps = true
                try session.start()
                hearing = true
                await check(id: id, go: mine)
            } catch {
                if mine == go { fail(error.localizedDescription) }
            }
        }
    }

    /// Checks the sound piece by piece, until the ayah is finished or the student falls silent.
    private func check(id: Int, go mine: Int) async {
        var silence = Silence(patience: words(ayah).count > 10 ? 5 : 2.5) // in a long ayah even reciters pause for 4 s
        while mine == go {
            guard let piece = session.take() else {
                try? await Task.sleep(for: .milliseconds(50))
                continue
            }
            do {
                let result = try await RecitationChecker.shared.feed(piece, id: id)
                guard mine == go, let result else { return }
                for word in result.words { heard[word.index] = word }
                if silence.ended(after: piece, at: result.at, begun: !heard.isEmpty) || result.state == .finished {
                    mark()
                    return
                }
            } catch {
                if mine == go { fail(error.localizedDescription) }
            }
        }
    }

    /// Shows how it went for a moment, then goes on.
    private func mark() {
        let recording = session.recording
        halt()
        phase = .marked
        if heard.isEmpty {
            unheard += 1
            guard unheard < 3 else {
                stop()
                problem = "Your recitation was not heard. Move closer to your \(Device.name), then tap Start."
                return
            }
            message = "Not heard. Listen once more."
        } else {
            unheard = 0
            for index in words(ayah).indices where heard[index] == nil { // left out
                heard[index] = .init(index: index, level: .likely, notes: [])
            }
            message = toImprove == 0 ? "Masha'Allah! All correct" : toImprove == 1 ? "1 word to work on" : "\(toImprove) words to work on"
            attempts.append(Attempt(id: (attempts.last?.id ?? 0) + 1, ayah: ayah, number: attempts.count { $0.ayah == ayah } + 1,
                                    heard: heard, recording: recording))
            if attempts.count > 30 { attempts[attempts.count - 31].recording = nil } // only the newest can be heard again
        }
        let again = heard.isEmpty, mine = go
        Task {
            try? await Task.sleep(for: .seconds(2))
            guard mine == go else { return }
            if again { listen() } else { proceed() }
        }
    }

    /// After an attempt: the same ayah again, the next one, or the end.
    private func proceed() {
        if times == 0 || round < times {
            round += 1
            listen()
        } else if let next {
            phase = .listening // still running, so that it goes on from there
            open(next)
        } else {
            let first = plan.first ?? 1, done = ticked.isEmpty ? "Surah finished" : "Selected ayat finished"
            stop()
            ayah = first // the next time from the beginning
            UserDefaults.standard.set(first, forKey: Self.placeKey(surah))
            message = "\(done). Masha'Allah!"
        }
    }
}

/// Notices when the student has stopped reciting.
private struct Silence {
    /// Seconds of silence that end a recitation.
    let patience: Double
    private var loud: Float = 0
    private var quiet = 0.0, waited = 0.0, stuck = 0.0
    private var place = -1

    init(patience: Double) { self.patience = patience }

    /// `piece`: the newest sound. `at`: the word being recited. `begun`: whether any word was recognized.
    mutating func ended(after piece: Data, at: Int, begun: Bool) -> Bool {
        let seconds = Double(piece.count) / 32000
        // By the loudest tenth, so that one quiet letter in the piece is not silence.
        let levels = piece.withUnsafeBytes { bytes in
            let samples = bytes.bindMemory(to: Int16.self)
            return stride(from: 0, to: samples.count, by: 1600).map { from in
                let part = samples[from..<min(samples.count, from + 1600)]
                return (part.reduce(Float(0)) { $0 + Float($1) * Float($1) } / Float(part.count)).squareRoot()
            }
        }
        let level = levels.max() ?? 0
        loud = max(loud, level)
        quiet = level < loud * 0.15 ? quiet + seconds : 0
        stuck = at == place ? stuck + seconds : 0
        place = at
        waited += seconds
        // A pause for breath, or to think, is shorter than this. In a noisy room it is never quiet: go by the words.
        if begun { return quiet >= patience || stuck >= 12 }
        return waited >= 12 && quiet >= 2.5 || waited >= 20
    }
}

/// The surah's ayat with checkboxes, to choose which ones to practise.
struct AyahPicker: View {
    let ayat: [String]
    let ayah: Int
    @State private var ticked: Set<Int>
    let choose: (Set<Int>) -> Void
    @State private var query = ""
    @Environment(\.dismiss) private var dismiss

    init(ayat: [String], ayah: Int, ticked: Set<Int>, choose: @escaping (Set<Int>) -> Void) {
        self.ayat = ayat
        self.ayah = ayah
        self.choose = choose
        _ticked = State(initialValue: ticked.isEmpty ? Set(1...ayat.count) : ticked)
    }

    /// 1, 2, 3, 7 as "1–3, 7".
    static func ranges(_ ayat: [Int]) -> String {
        var parts: [ClosedRange<Int>] = []
        for ayah in ayat {
            if let last = parts.last, last.upperBound == ayah - 1 { parts[parts.count - 1] = last.lowerBound...ayah } else { parts.append(ayah...ayah) }
        }
        return parts.map { $0.count == 1 ? "\($0.lowerBound)" : "\($0.lowerBound)–\($0.upperBound)" }.joined(separator: ", ")
    }

    private var all: Bool { ticked.count == ayat.count }
    private var shown: [Int] {
        let number = query.trimmingCharacters(in: .whitespaces)
        return (1...ayat.count).filter { number.isEmpty || String($0).hasPrefix(number) }
    }

    var body: some View {
        NavigationStack {
            ScrollViewReader { scroll in
                List {
                    if query.isEmpty {
                        Section {
                            Button { ticked = all ? [] : Set(1...ayat.count) } label: {
                                HStack(spacing: 14) {
                                    box(all ? "checkmark.square.fill" : ticked.isEmpty ? "square" : "minus.square.fill", on: !ticked.isEmpty)
                                    Text("All ayat").font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                                }
                            }
                            .accessibilityAddTraits(all ? .isSelected : [])
                        } footer: {
                            Text("Touch and hold an ayah to select only that one, or from it to the end.")
                        }
                    }
                    Section {
                        ForEach(shown, id: \.self) { row($0) }
                    }
                }
                .onAppear { if ayah > 4 { scroll.scrollTo(ayah, anchor: .center) } }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Ayah number")
            .keyboardType(.numberPad)
            .navigationTitle(all ? "All \(ayat.count) Ayat" : ticked.count == 1 ? "1 Ayah Selected" : "\(ticked.count) Ayat Selected")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        choose(ticked)
                        dismiss()
                    }
                    .disabled(ticked.isEmpty)
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private func row(_ number: Int) -> some View {
        let on = ticked.contains(number)
        return Button { ticked.formSymmetricDifference([number]) } label: {
            HStack(spacing: 14) {
                box(on ? "checkmark.square.fill" : "square", on: on)
                Text("\(number)").font(.subheadline.monospacedDigit()).foregroundStyle(Palette.muted).frame(minWidth: 26, alignment: .leading)
                Text(ayat[number - 1])
                    .arabicFont(size: 20)
                    .foregroundStyle(Palette.ink)
                    .lineLimit(1)
                    .environment(\.layoutDirection, .rightToLeft)
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .contentShape(Rectangle())
        }
        .id(number)
        .accessibilityAddTraits(on ? .isSelected : [])
        .contextMenu {
            Button("Only This Ayah", systemImage: "checkmark.square") { ticked = [number] }
            Button("From Here to the End", systemImage: "arrow.down.to.line") { ticked = Set(number...ayat.count) }
        }
    }

    private func box(_ symbol: String, on: Bool) -> some View {
        Image(systemName: symbol)
            .font(.title3)
            .foregroundStyle(on ? Palette.green : Color(uiColor: .tertiaryLabel))
    }
}

/// A wide button at the bottom of a lesson.
struct LessonButton: View {
    let title: String, symbol: String, color: Color
    let action: () -> Void

    init(_ title: String, _ symbol: String, _ color: Color, action: @escaping () -> Void) {
        (self.title, self.symbol, self.color, self.action) = (title, symbol, color, action)
    }

    var body: some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.headline)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 54)
                .padding(.horizontal, 8)
                .background(color.gradient, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// In place of Start until the speech model is on the phone.
struct SpeechDownload: View {
    private var speech: ReciteModel { .shared }

    var body: some View {
        VStack(spacing: 10) {
            if let progress = speech.progress {
                ProgressView(value: progress) {
                    Text("Downloading the speech checker… \(Int(progress * 100))%").font(.caption.monospacedDigit()).foregroundStyle(Palette.muted)
                }
                .tint(Palette.green)
            } else {
                Text(speech.error ?? "To check your recitation, Daura needs its speech checker. It is downloaded once, and your voice never leaves your \(Device.name).")
                    .font(.footnote)
                    .foregroundStyle(speech.error == nil ? Palette.muted : .red)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                LessonButton(speech.error == nil ? "Download (41 MB)" : "Try Again", "arrow.down.circle.fill", Palette.green) { speech.download() }
            }
        }
    }
}

extension MushafModel {
    /// An ayah's words in the Indo-Pak spelling when that font is chosen. One ayah (37:130) counts its words differently there.
    func spelled(_ words: [String], surah: Int, ayah: Int, font: String) -> [String] {
        guard ArabicFont.resolve(font) == .indopak, let text, let verse = text.verseIndex(surah: surah, ayah: ayah) else { return words }
        let own = text.verseWords(verse).dropLast()
        return own.count == words.count ? Array(own) : words
    }
}

/// An open microphone: rings and bars that move with the student's voice.
struct LiveMicrophone: View {
    let session: ReciteSession
    let on: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 30, paused: !on)) { time in
            let levels = on ? session.levels : [], now = levels.last ?? 0
            // Breathes a little in silence, to show that it is listening.
            let breath = reduceMotion || !on ? 0 : (sin(time.date.timeIntervalSinceReferenceDate * 3) + 1) / 2 * 0.08
            HStack(spacing: 16) {
                bars(levels)
                ZStack {
                    ring(0.12, scale: 1 + breath + now * 0.32)
                    ring(0.2, scale: 1 + breath / 2 + now * 0.16)
                    Circle().fill((on ? Palette.gold : Color(uiColor: .systemGray)).gradient)
                    Image(systemName: "mic.fill").font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                }
                .frame(width: 68, height: 68)
                bars(levels).scaleEffect(x: -1)
            }
            .animation(.linear(duration: 0.08), value: now)
        }
    }

    private func ring(_ opacity: Double, scale: Double) -> some View {
        Circle().fill(Palette.gold.opacity(on ? opacity : 0)).scaleEffect(scale)
    }

    /// The last second of the voice, newest next to the microphone.
    private func bars(_ levels: [Double]) -> some View {
        let padded = Array(repeating: 0, count: max(0, 12 - levels.count)) + levels.suffix(12)
        return HStack(spacing: 4) {
            ForEach(padded.indices, id: \.self) { index in
                Capsule().fill(Palette.gold.opacity(0.25 + 0.6 * Double(index) / 12)).frame(width: 4, height: 5 + 45 * padded[index])
            }
        }
        .frame(height: 50)
        .opacity(on ? 1 : 0.3)
    }
}
