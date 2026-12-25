import AVFoundation
import ReciteEngine
import SwiftUI
import UIKit

/// Nazra Quran: reading the Qur'an aloud with a reciter's help, one ayah at a time or a whole surah.
struct NazraView: View {
    enum Tab: String { case lessons, ayah, full }

    @State private var tab: Tab
    /// A lesson is running: everything else makes room for it.
    @State private var busy = false

    /// `practising` opens a practice even where the lessons would show, as when a surah was just chosen.
    init(practising: Bool = false) {
        let defaults = UserDefaults.standard
        // Before there were lessons, only whether the whole surah was practised was kept.
        var tab = Tab(rawValue: defaults.string(forKey: "nazra.tab") ?? "") ?? (defaults.bool(forKey: "nazra.fullSurah") ? .full : .ayah)
        if practising, tab == .lessons { tab = .ayah }
        _tab = State(initialValue: tab)
        self.practising = practising
    }

    private let practising: Bool
    /// A child has only lessons. "Myself" also has the free practices.
    private var child: Child? { ChildStore.shared.children.first { $0.id == shown } }
    /// The child shown, kept here so that the screen follows a child who was just moved here.
    @State private var shown = ChildStore.shared.child?.id

    var body: some View {
        Group {
            if child != nil {
                QuranLessonsView(practice: .nazra)
            } else {
                switch tab {
                case .lessons: QuranLessonsView(practice: .nazra)
                case .ayah: AyahLessonView(busy: $busy)
                case .full: ReciteView()
                }
            }
        }
        .onChange(of: tab) { UserDefaults.standard.set(tab.rawValue, forKey: "nazra.tab") }
        .onAppear {
            if practising || ChildStore.shared.child.map({ !$0.places.contains(.nazra) }) ?? false { ChildStore.shared.select(nil) }
            shown = ChildStore.shared.child?.id
        }
        .onChange(of: ChildStore.shared.child?.id) { _, id in shown = id }
        .safeAreaInset(edge: .top) {
            if !busy || child != nil || tab != .ayah {
                VStack(spacing: 8) {
                    if !ChildStore.shared.children(in: .nazra).isEmpty {
                        ChildChips(stage: .nazra) { id in
                            withAnimation(.snappy) {
                                ChildStore.shared.select(id)
                                shown = id
                            }
                        }
                        .readableBar(680)
                    }
                    if child == nil {
                        Picker("Practice", selection: $tab) {
                            Text("Ayah by Ayah").tag(Tab.ayah)
                            Text("Full Surah").tag(Tab.full)
                            Text("Lessons").tag(Tab.lessons)
                        }
                        .pickerStyle(.segmented)
                        .readableBar(440)
                    }
                }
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
                    SupportTitle(section: .nazra)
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
        /// When the microphone opened for it.
        var began = Date()
        var correct: Int { heard.values.count { $0.level.isCorrect } }
    }

    /// The word in the panel: of the ayah, or of an attempt.
    private struct Chosen { var word: Int, ayah: Int, attempt: Int? }
    /// When the microphone last opened.
    @State private var micBegan = Date()

    /// The lesson being practised; nil for free practice.
    let run: NazraLessonRun?
    @AppStorage private var surah: Int
    @AppStorage private var reciterID: Int // Al-Husary's slow recitation for students, unless another is chosen
    /// How often to practise each ayah before the next one; 0 to stay on it.
    /// How many times each ayah is recited; a new key, so everyone starts at the new default of once.
    @AppStorage private var times: Int
    @AppStorage private var checkMode: CheckMode
    @AppStorage private var speed: Double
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
    /// The words are beside the controls, on an iPad.
    @State private var wide = false
    @State private var pageHeight: CGFloat = 0
    /// Of a lesson: the whole of it, or the ayat missed before.
    @State private var kind: QuranAttempt.Kind
    /// The attempts before this were saved, or belong to an earlier round.
    @State private var roundStart = 0
    @State private var seconds = 0.0
    @State private var since: Date?
    @State private var confirmClose = false
    @Environment(\.dismiss) private var dismiss

    init(busy: Binding<Bool>, run: NazraLessonRun? = nil) {
        _busy = busy
        self.run = run
        _kind = State(initialValue: run?.kind ?? .full)
        if let run {
            // A lesson has its own surah, repeat, reciter, speed and mode, which leave those of free practice alone.
            let store = UserDefaults(suiteName: "nazra-lesson") ?? .standard
            let setup = run.lesson.setup
            store.set(run.lesson.surah, forKey: "lesson-surah")
            store.set(setup.repeats, forKey: "lesson-repeat")
            store.set(setup.reciter, forKey: "lesson-reciter")
            store.set(setup.speed, forKey: "lesson-speed")
            store.set((setup.tajweed ? CheckMode.tajweed : .basic).rawValue, forKey: "lesson-mode")
            _surah = AppStorage(wrappedValue: 1, "lesson-surah", store: store)
            _times = AppStorage(wrappedValue: 1, "lesson-repeat", store: store)
            _reciterID = AppStorage(wrappedValue: 12, "lesson-reciter", store: store)
            _speed = AppStorage(wrappedValue: 1, "lesson-speed", store: store)
            _checkMode = AppStorage(wrappedValue: .basic, "lesson-mode", store: store)
        } else {
            _reciterID = AppStorage(wrappedValue: 12, "lesson.reciter")
            _speed = AppStorage(wrappedValue: 1, "lesson.speed")
            _checkMode = AppStorage(wrappedValue: .basic, Checking.Practice.nazra.key)
            _surah = AppStorage(wrappedValue: 1, "recite.lastSurah")
            _times = AppStorage(wrappedValue: 1, "lesson.repeat")
        }
    }

    private var audio: MushafAudio { .shared }
    private var speech: ReciteModel { .shared }
    private var chapter: MushafChapter? { chapters.first { $0.id == surah } }
    private var count: Int { sounds?.ayat.count ?? 0 }
    private var reciter: MushafReciter { .find(reciterID) }
    private var running: Bool { [.listening, .reciting, .marked].contains(phase) }
    /// Ayat of a lesson recited since it was last saved.
    private var unsaved: Bool { run != nil && attempts.count > roundStart }
    /// The ayat to practise, in order.
    private var plan: [Int] { ticked.isEmpty ? Array(1...max(count, 1)) : ticked.sorted() }
    private var previous: Int? { plan.last { $0 < ayah } }
    private var next: Int? { plan.first { $0 > ayah } }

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
            if wide {
                PracticeSplit { widePage } panel: {
                    widePlace
                    if run == nil { settings.card(padding: 14) }
                } controls: { controls }
            } else {
                narrow
            }
        }
        .practiceWidth($wide)
        .dauraScreen(readable: !wide)
        .sheet(isPresented: $showSurahs) { SurahPicker(chapters: chapters, selection: $surah) }
        .sheet(isPresented: $showAyat) { AyahPicker(ayat: (1...max(count, 1)).map { spelled($0).joined(separator: " ") }, ayah: ayah, ticked: ticked, choose: choose) }
        .sheet(isPresented: $showReciters) {
            ReciterPickerSheet(selection: $reciterID)
        }
        .sheet(isPresented: showWord) { wordPanel }
    }

    private var narrow: some View {
        VStack(spacing: 0) {
            if phase != .setup { // stays in sight while the page follows the recitation
                place.padding(.horizontal).padding(.bottom, 10).layoutPriority(1)
            }
            content
        }
        .safeAreaInset(edge: .bottom) { controls.practiceBar() }
    }

    /// The ayah fills the page; once there are attempts, the newest show below it.
    private var widePage: some View {
        ScrollView {
            VStack(spacing: 14) {
                if !running, !attempts.isEmpty { summary }
                lesson
                if !attempts.isEmpty { history }
            }
            .animation(.easeInOut(duration: 0.25), value: attempts.count)
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { pageHeight = $0 }
    }

    /// Where we are and what is selected, in the panel: open all the time, as nothing needs its room.
    private var widePlace: some View {
        VStack(spacing: 10) {
            HStack(spacing: 4) {
                arrow("chevron.left", label: "Previous ayah", enabled: previous != nil) { if let previous { open(previous) } }
                VStack(spacing: 2) {
                    surahButton
                    ayahButton
                }
                .frame(maxWidth: .infinity)
                arrow("chevron.right", label: "Next ayah", enabled: next != nil) { if let next { open(next) } }
            }
            .buttonStyle(.plain)
            ProgressView(value: Double(plan.count { $0 <= ayah }), total: Double(plan.count))
                .tint(Palette.green)
                .accessibilityHidden(true)
        }
        .card(padding: 12)
    }

    private var content: some View {
        ScrollView {
            VStack(spacing: 14) {
                if phase == .setup { place }
                if !running, !attempts.isEmpty { summary }
                lesson
                if phase == .setup, run == nil { settings.card(padding: 14) }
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
            .onChange(of: surah) { Task { await load() } }
            .onChange(of: audio.state) { audioChanged() }
            .onChange(of: running) {
                UIApplication.shared.isIdleTimerDisabled = running // nobody touches the screen then
                if running { since = Date() } else if let began = since {
                    seconds += Date().timeIntervalSince(began)
                    since = nil
                }
            }
            .toolbar {
                if run != nil {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Close") {
                            if unsaved {
                                if running { pause() }
                                confirmClose = true
                            } else {
                                dismiss()
                            }
                        }
                    }
                }
            }
            .alert("Stop the lesson?", isPresented: $confirmClose) {
                Button("Stop Without Saving", role: .destructive) { dismiss() }
                Button("Keep Practising", role: .cancel) {}
            } message: {
                Text("The score is saved when every ayah is done.")
            }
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
        Button { choosing { showSurahs = true } } label: {
            HStack(spacing: 5) {
                Text(chapter?.name ?? "Surah \(surah)").font(.headline).foregroundStyle(Palette.ink)
                Image(systemName: "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(Palette.muted)
            }
            .frame(minHeight: 30)
            .contentShape(Rectangle())
        }
        .disabled(run != nil)
        .accessibilityHint("Choose another surah")
    }

    private var panel: some View {
        VStack(spacing: 14) {
            Divider()
            selected
            if run == nil {
                Divider()
                settings
            }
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
        .disabled(count < 2 || run != nil)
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
        Button { choosing { showAyat = true } } label: {
            HStack(spacing: 5) {
                Image(systemName: "checklist")
                Text(ticked.isEmpty ? "\(ayahTitle) · All selected" : ayahTitle).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
            }
            .font(.subheadline)
            .foregroundStyle(Palette.green)
            .frame(minHeight: 26)
                .contentShape(Rectangle())
        }
        .disabled(count < 2 || run != nil)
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
        VStack(spacing: roomy ? 14 : 8) {
            if let loadError, sounds == nil {
                Text("The words could not be loaded").font(.headline)
                Text(loadError).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                Button("Try Again") { Task { await load() } }.buttonStyle(.bordered)
            } else if sounds == nil {
                ProgressView().padding(40)
            } else {
                // Al-Fatihah has it as its first ayah.
                if surah != 1 || ayah != 1 { BismillahLine(surah: surah) }
                FlowWords(words: spelled(ayah), base: 0, number: ayah, heard: heard, marked: nil,
                          recited: chosen.map { $0.attempt == nil ? $0.word : nil } ?? recited, large: true)
                    .equatable()
                    .id("ayah")
                if phase == .setup {
                    Text("Tap a word to hear it.").font(.caption).foregroundStyle(Palette.muted)
                }
            }
        }
        .frame(maxWidth: .infinity, minHeight: wide ? max(0, pageHeight * (attempts.isEmpty ? 1 : 0.6) - 64) : nil)
        .card(padding: wide ? 32 : roomy ? 20 : 14)
    }

    private var roomy: Bool { wide || phase == .setup }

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

    private var toImprove: Int { words(ayah).indices.filter { !(heard[$0]?.level.isCorrect ?? false) }.count }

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
            if run == nil {
                setting("Repeat") {
                    Picker("Repeat", selection: $times) {
                        ForEach([1, 2, 3, 5], id: \.self) { Text($0 == 1 ? "1 time" : "\($0) times").tag($0) }
                    }
                }
            }
            Text(times == 1 ? "You recite each ayah once, then the next one begins."
                 : "You recite each ayah \(times) times, then the next one begins.")
                .font(.caption)
                .foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity, alignment: .leading)
            Divider()
            CheckModeRow(.nazra) { if running { pause() } }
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
            MarkLegend(mode: checkMode)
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
            again: weak.isEmpty || unsaved ? nil : (weak.count == 1 ? "Practise Ayah \(weak[0]) Again" : "Practise These \(weak.count) Ayat Again", {
                // The earlier attempts stay, so the report shows how these ayat came along.
                kind = .missed
                choose(Set(weak))
                open(weak[0])
                start()
            }),
            hear: { row, word in
                guard let attempt = attempts.first(where: { $0.id == row }) else { return }
                stopPlayer()
                chosen = Chosen(word: word, ayah: attempt.ayah, attempt: row)
            })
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
            tallies: [.init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .ok } }, title: "correct", color: Palette.green)]
                + (checkMode == .tajweed ? [.init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .tip } }, title: "with a tip", color: Palette.tip)] : [])
                + [.init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .maybe } }, title: "to improve", color: Palette.goldDeep),
                      .init(count: attempts.reduce(0) { $0 + $1.heard.values.count { $0.level == .likely } }, title: "missed", color: .red)],
            rows: attempts.map { attempt in
                .init(id: attempt.id, number: attempt.ayah, note: "Ayah \(attempt.ayah) · Attempt \(attempt.number)",
                      words: spelled(attempt.ayah), levels: attempt.heard.mapValues(\.level),
                      tips: attempt.heard.filter { $0.value.level == .tip }.mapValues(\.rules))
            },
            recording: sound.isEmpty ? nil : Recording(sound: sound), mode: checkMode)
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
                      hasOwn: { attempt?.recording != nil && attempt?.heard[$0]?.time != nil },
                      help: attempt?.heard ?? [:])
                .id(chosen.attempt ?? -1)
        }
    }

    private func marks(_ heard: [Int: Follower.Word]) -> [Int: (name: String, color: Color)] {
        heard.mapValues { ($0.level.title, $0.level.color) }
    }

    private func playWord(_ index: Int, of ayah: Int, attempt: Attempt?, clear: Bool, own: Bool) {
        // In a quiz the reciter does not help.
        if run?.quiz != nil, !own { return }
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
            if let note = problem ?? (phase == .setup ? message ?? (run != nil && !unsaved ? "The score is saved when every ayah is done." : nil) : nil) {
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
        .sensoryFeedback(.impact(weight: .medium), trigger: phase)
    }

    // MARK: Loading

    private static func placeKey(_ surah: Int) -> String { "lesson.ayah.\(surah)" }
    private static func tickedKey(_ surah: Int) -> String { "lesson.ayat.\(surah)" }

    /// New ayat to practise. All of them is the same as none ticked.
    private func choose(_ chosen: Set<Int>) {
        ticked = chosen.count == count ? [] : chosen
        if run == nil { UserDefaults.standard.set(ticked.sorted().map(String.init).joined(separator: ","), forKey: Self.tickedKey(surah)) }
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
            if let run {
                let chosen = Set(run.ayat.filter(all.contains))
                ticked = chosen.count == loaded.ayat.count ? [] : chosen
                ayah = chosen.min() ?? 1
            } else {
                ticked = Set((UserDefaults.standard.string(forKey: Self.tickedKey(wanted)) ?? "").split(separator: ",").compactMap { Int($0) }.filter(all.contains))
                ayah = min(max(1, UserDefaults.standard.integer(forKey: Self.placeKey(wanted))), loaded.ayat.count)
                if !ticked.isEmpty, !ticked.contains(ayah) { ayah = ticked.min() ?? 1 }
            }
            sounds = loaded
            loadError = nil
        } catch {
            guard wanted == surah else { return }
            loadError = error.localizedDescription
        }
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
        if run == nil { UserDefaults.standard.set(number, forKey: Self.placeKey(surah)) }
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
        // A quiz asks without the reciter.
        if run?.quiz != nil {
            closeWord()
            recite()
            return
        }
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
                micBegan = Date()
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
                let checking = run == nil ? Checking(.nazra) : Checking(mode: checkMode)
                for word in result.words { heard[word.index] = checking.judge(word) }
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
            message = run?.quiz != nil ? "Not heard. Recite once more." : "Not heard. Listen once more."
        } else {
            unheard = 0
            for index in words(ayah).indices where heard[index] == nil { // left out
                heard[index] = .init(index: index, level: .likely, notes: ["skipped"], rules: [.word])
            }
            let tips = heard.values.count { $0.level == .tip }
            message = toImprove == 0 ? tips == 0 ? "Masha'Allah! All correct" : "All correct, with \(tips == 1 ? "a tajweed tip" : "\(tips) tajweed tips")" : toImprove == 1 ? "1 word to work on" : "\(toImprove) words to work on"
            attempts.append(Attempt(id: (attempts.last?.id ?? 0) + 1, ayah: ayah, number: attempts.count { $0.ayah == ayah } + 1,
                                    heard: heard, recording: recording, began: micBegan))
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
            let saved = saveLesson()
            stop()
            ayah = first // the next time from the beginning
            if run == nil { UserDefaults.standard.set(first, forKey: Self.placeKey(surah)) }
            message = saved ?? "\(done). Masha'Allah!"
            if let quiz = run?.quiz {
                message = "Answer saved."
                quiz.next()
            }
        }
    }

    /// Keeps a finished round of a lesson as an attempt: each ayah by its best recitation, with the recording of it.
    private func saveLesson() -> String? {
        guard let run else { return nil }
        if let began = since {
            seconds += Date().timeIntervalSince(began)
            since = nil
        }
        let id = UUID(), round = attempts[min(roundStart, attempts.count)...]
        let outcomes: [QuranAyahOutcome] = plan.map { number in
            let count = words(number).count, tries = round.filter { $0.ayah == number }
            guard let best = tries.max(by: { $0.correct < $1.correct }) else { // passed over with the arrows
                return QuranAyahOutcome(ayah: number, levels: Array(repeating: Follower.Level.likely.rawValue, count: count), tries: 0)
            }
            let tips = best.heard.filter { $0.value.level == .tip }.mapValues { $0.rules.map(\.rawValue) }
            var file: String?, at: Double?
            let times = best.heard.values.compactMap(\.time)
            if let from = times.map(\.lowerBound).min(), let to = times.map(\.upperBound).max(),
               let wave = best.recording?.part((from - 0.3)...(to + 0.6)) {
                file = QuranLessonStore.keep(wave, attempt: id, ayah: number)
                at = best.began.timeIntervalSinceReferenceDate + max(0, from - 0.3)
            }
            return QuranAyahOutcome(ayah: number, levels: (0..<count).map { (best.heard[$0]?.level ?? .likely).rawValue },
                                    tips: tips.isEmpty ? nil : tips, tries: tries.count, recording: file, at: file == nil ? nil : at)
        }
        let store = QuranLessonStore.shared
        let attempt = QuranAttempt(id: id, kind: kind, seconds: seconds, ayat: outcomes, tajweed: checkMode == .tajweed)
        store.add(attempt, to: run.lesson.id)
        roundStart = attempts.count
        seconds = 0
        guard let lesson = store.lesson(run.lesson.id) else { return nil }
        let score = QaidaLessonReport.percent(lesson.complete(attempt).score)
        return lesson.complete(attempt).score >= lesson.minimum - 0.0001 ? "Lesson passed with \(score). Masha'Allah!"
            : "Saved: \(score). \(QaidaLessonReport.percent(lesson.minimum)) passes."
    }
}

/// A lesson to practise: the whole of it, or the ayat missed before.
struct NazraLessonRun: Identifiable {
    let id = UUID()
    let lesson: QuranLessonPlan
    let kind: QuranAttempt.Kind
    let ayat: [Int]
    /// Set when it is a question of a quiz.
    var quiz: Question?

    /// A question of a quiz: asked once, without the reciter, and followed by the next.
    struct Question {
        let number: Int
        let of: Int
        let next: () -> Void
    }

    init(_ lesson: QuranLessonPlan, kind: QuranAttempt.Kind = .full) {
        self.lesson = lesson
        self.kind = kind
        ayat = kind == .missed ? lesson.missed : lesson.ayat
    }
}

/// A Nazra lesson, over the whole screen.
struct NazraLessonPractice: View {
    let run: NazraLessonRun
    @State private var busy = false

    var body: some View {
        NavigationStack {
            AyahLessonView(busy: $busy, run: run)
                .navigationTitle(run.quiz.map { "Question \($0.number) of \($0.of)" } ?? (run.kind == .missed ? "Missed Ayat" : run.lesson.child.isEmpty ? "Lesson" : run.lesson.child))
                .navigationBarTitleDisplayMode(.inline)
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

/// The surah's ayat with checkboxes, to choose which ones to practise. In a long surah, their first and last number can be typed.
struct AyahPicker: View {
    let ayat: [String]
    let ayah: Int
    @State private var ticked: Set<Int>
    let choose: (Set<Int>) -> Void
    /// What the From and To fields hold; both are empty while the ticked ayat are not one run.
    @State private var from = ""
    @State private var to = ""
    @FocusState private var editing: Edge?
    @Environment(\.dismiss) private var dismiss

    private enum Edge { case from, to }

    init(ayat: [String], ayah: Int, ticked: Set<Int>, choose: @escaping (Set<Int>) -> Void) {
        self.ayat = ayat
        self.ayah = ayah
        self.choose = choose
        let ticked = ticked.isEmpty ? Set(1...ayat.count) : ticked
        _ticked = State(initialValue: ticked)
        let run = Self.run(ticked)
        _from = State(initialValue: run.map { "\($0.lowerBound)" } ?? "")
        _to = State(initialValue: run.map { "\($0.upperBound)" } ?? "")
    }

    /// The ayat as one range, unless some between are left out.
    private static func run(_ ayat: Set<Int>) -> ClosedRange<Int>? {
        guard let first = ayat.min(), let last = ayat.max(), last - first + 1 == ayat.count else { return nil }
        return first...last
    }

    /// The range in the fields. An empty field stands for the surah's first or last ayah, as its placeholder shows.
    private var typed: ClosedRange<Int>? {
        guard let first = number(from, empty: 1), let last = number(to, empty: ayat.count), first <= last else { return nil }
        return first...last
    }

    /// The ayah in a field, or nil if the surah has none with that number.
    private func number(_ text: String, empty: Int) -> Int? {
        guard !text.isEmpty else { return empty }
        let digits = text.compactMap(\.wholeNumberValue) // also ١٢٣
        guard digits.count == text.count, let number = Int(digits.map(String.init).joined()), (1...ayat.count).contains(number) else { return nil }
        return number
    }

    /// Ticks these ayat, and shows them in the fields.
    private func tick(_ ayat: Set<Int>) {
        editing = nil
        ticked = ayat
        let run = Self.run(ayat)
        from = run.map { "\($0.lowerBound)" } ?? ""
        to = run.map { "\($0.upperBound)" } ?? ""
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

    var body: some View {
        NavigationStack {
            ScrollViewReader { scroll in
                List {
                    Section {
                        ForEach(1...ayat.count, id: \.self) { row($0) }
                    } header: {
                        Text("Touch and hold an ayah to select only that one, or from it to the end.")
                            .font(.footnote)
                            .textCase(nil)
                    }
                }
                .scrollDismissesKeyboard(.immediately)
                // Above the list, which opens at the current ayah.
                .safeAreaInset(edge: .top, spacing: 0) {
                    quick { scroll.scrollTo($0, anchor: $1) }
                }
                .onAppear { if ayah > 4 { scroll.scrollTo(ayah, anchor: .center) } }
            }
            .navigationTitle(all ? "All \(ayat.count) Ayat" : ticked.count == 1 ? "1 Ayah Selected" : "\(ticked.count) Ayat Selected")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        choose(ticked)
                        dismiss()
                    }
                    .disabled(ticked.isEmpty || typed == nil)
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    /// All ayat, or from one number to another.
    private func quick(show: @escaping (Int, UnitPoint) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Button { tick(all && typed != nil ? [] : Set(1...ayat.count)) } label: {
                HStack(spacing: 14) {
                    box(all ? "checkmark.square.fill" : ticked.isEmpty ? "square" : "minus.square.fill", on: !ticked.isEmpty)
                    Text("All ayat").font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 32)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(all ? .isSelected : [])
            Divider()
            HStack(spacing: 10) {
                field("From", $from, edge: .from, empty: 1, show: show)
                field("To", $to, edge: .to, empty: ayat.count, show: show)
            }
            if typed == nil {
                Text(number(from, empty: 1) != nil && number(to, empty: ayat.count) != nil ? "“To” must not be before “From”." : "This surah has ayat 1 to \(ayat.count).")
                    .font(.footnote)
                    .foregroundStyle(.red)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(Color(uiColor: .systemGroupedBackground))
        .onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { note in
            // Typing replaces the number that is there.
            guard let field = note.object as? UITextField, Int(field.placeholder ?? "") != nil else { return }
            DispatchQueue.main.async { field.selectAll(nil) }
        }
    }

    private func field(_ title: String, _ text: Binding<String>, edge: Edge, empty: Int, show: @escaping (Int, UnitPoint) -> Void) -> some View {
        HStack(spacing: 8) {
            Text(title).font(.subheadline).foregroundStyle(Palette.muted)
            TextField("\(empty)", text: Binding(get: { text.wrappedValue }, set: { new in
                guard new != text.wrappedValue else { return }
                text.wrappedValue = new
                guard let typed else { return }
                ticked = Set(typed)
                // The chosen ayat stay in sight: below the first one, or above the last.
                if edge == .from { show(typed.lowerBound, .top) } else { show(typed.upperBound, .bottom) }
            }))
            .font(.body.weight(.semibold).monospacedDigit())
            .multilineTextAlignment(.trailing)
            .focused($editing, equals: edge)
            // An iPad's number pad floats over the sheet and takes the tap meant for the other field.
            .keyboardType(Device.isPad ? .numbersAndPunctuation : .numberPad)
            .submitLabel(edge == .from ? .next : .done)
            .onSubmit { editing = edge == .from ? .to : nil }
            .accessibilityLabel("\(title) ayah")
        }
        .padding(.horizontal, 14)
        .frame(maxWidth: .infinity, minHeight: 44)
        .background(Color(uiColor: .tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay { if editing == edge { RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Palette.green, lineWidth: 1.5) } }
        .contentShape(Rectangle())
        .onTapGesture { editing = edge }
    }

    private func row(_ number: Int) -> some View {
        let on = ticked.contains(number)
        return Button { tick(ticked.symmetricDifference([number])) } label: {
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
            Button("Only This Ayah", systemImage: "checkmark.square") { tick([number]) }
            Button("From Here to the End", systemImage: "arrow.down.to.line") { tick(Set(number...ayat.count)) }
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
