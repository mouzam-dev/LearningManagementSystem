import AVFoundation
import ReciteEngine
import Speech
import CoreImage
import SwiftUI
import UIKit

struct QaidaMark: Decodable, Identifiable, Hashable {
    var video: String
    var page: Int
    var start: Double
    var end: Double
    var label: String
    var boxes: [[Double]]
    var id: String { "\(page)-\(start)-\(label)" }
}

struct QaidaLesson: Identifiable {
    var number: Int
    var english: String
    var arabic: String
    var page: Int
    var id: Int { number }
}

struct QaidaView: View {
    @Environment(AppModel.self) private var model
    @AppStorage("qaida-speed") private var speed = 1.0
    @AppStorage("qaida-letter-delay") private var letterDelay = 0.0
    @AppStorage("qaida-recite-along") private var reciteAlong = false
    @AppStorage("qaida-voice-instructions") private var voiceInstructions = false
    @AppStorage("qaida-repeat") private var repeatCount = 1
    @AppStorage("qaida-check") private var checkRecitation = true
    @State private var page = 0
    @State private var active: QaidaMark?
    @State private var player = QaidaPlayer()
    @State private var listener = QaidaReciteListener()
    @State private var coach = QaidaVoiceCoach()
    @State private var awaitingRecite = false
    @State private var heardRecitation = false
    @State private var verdict = QaidaVerdict.heard
    /// Tries at the letter being practised that did not sound right.
    @State private var tries = 0
    /// How many more times the letter playing plays before moving on or listening.
    @State private var repeatsLeft = 0
    @State private var recitationStarted = false
    @State private var listenTimeout: Task<Void, Never>?
    @State private var listenPrompt = "Listening…"
    @State private var praiseIndex = 0
    @State private var error: String?
    @State private var forward = true
    @State private var showPages = false
    @State private var showFocus = false
    @State private var showPlayback = false
    @State private var showLessons = false
    @State private var gap: Task<Void, Never>?

    private let marks: [QaidaMark] = Bundle.main.decode("qaida-marks.json")
    private let lessons: [QaidaLesson] = [
        QaidaLesson(number: 1, english: "Single letters", arabic: "الحروف المفردة", page: 1),
        QaidaLesson(number: 2, english: "Joined letters", arabic: "الحروف المركبة", page: 3),
        QaidaLesson(number: 3, english: "Harakat", arabic: "الحركات", page: 7),
        QaidaLesson(number: 4, english: "Letters of madd", arabic: "حروف المد", page: 10),
        QaidaLesson(number: 5, english: "Letters of leen", arabic: "حروف اللين", page: 16),
        QaidaLesson(number: 6, english: "Practice", arabic: "التمرين", page: 18),
        QaidaLesson(number: 7, english: "Tanween", arabic: "التنوين", page: 19),
        QaidaLesson(number: 8, english: "Tanween and noon sakin", arabic: "التنوين والنون الساكنة", page: 20),
        QaidaLesson(number: 9, english: "Izhar", arabic: "الإظهار", page: 21),
        QaidaLesson(number: 10, english: "Ikhfa", arabic: "الإخفاء", page: 22),
        QaidaLesson(number: 11, english: "Jazm", arabic: "الجزم", page: 23),
        QaidaLesson(number: 12, english: "Practice: sukoon", arabic: "تمرين السكون", page: 24),
        QaidaLesson(number: 13, english: "Tashdeed", arabic: "التشديد", page: 25),
        QaidaLesson(number: 14, english: "Rules of raa", arabic: "أحكام الراء", page: 26),
        QaidaLesson(number: 15, english: "Qamari and shamsi", arabic: "القمرية والشمسية", page: 27),
        QaidaLesson(number: 16, english: "Name of Allah", arabic: "لفظ الجلالة", page: 27),
        QaidaLesson(number: 17, english: "Rules of waqf", arabic: "أحكام الوقف", page: 28),
        QaidaLesson(number: 18, english: "Tashdeed after tashdeed", arabic: "التشديد بعد التشديد", page: 29),
        QaidaLesson(number: 19, english: "Madd", arabic: "المد", page: 29),
        QaidaLesson(number: 20, english: "Tashdeed after madd", arabic: "التشديد بعد المد", page: 30),
        QaidaLesson(number: 21, english: "Huroof muqattaat", arabic: "الحروف المقطعة", page: 30),
        QaidaLesson(number: 22, english: "Meem sakin", arabic: "الميم الساكنة", page: 31),
        QaidaLesson(number: 23, english: "Iqlab", arabic: "الإقلاب", page: 32),
        QaidaLesson(number: 24, english: "Idgham", arabic: "الإدغام", page: 33),
        QaidaLesson(number: 25, english: "Rasm ul khatt", arabic: "رسم الخط", page: 35),
        QaidaLesson(number: 26, english: "Signs of waqf", arabic: "علامات الوقف", page: 37),
        QaidaLesson(number: 27, english: "Applying all the rules", arabic: "تطبيق الأحكام", page: 38),
    ]

    private var pageMarks: [QaidaMark] { marks.filter { $0.page == page } }
    /// How much of the lesson being started has been downloaded, 0...1. Only the lesson being played is ever downloaded.
    private var loading: Double? {
        guard player.waiting, let active else { return nil }
        return QaidaAudio.shared.progress[active.video]
    }
    private var lesson: QaidaLesson? { lessons.last { $0.page <= page } }
    private var sessionActive: Bool { player.playing || player.waiting || gap != nil || awaitingRecite }
    // The player calls back from a closure made when the screen opens, so read the latest settings here.
    private var currentSpeed: Double {
        let stored = UserDefaults.standard.double(forKey: "qaida-speed")
        return stored == 0 ? 1 : stored
    }
    private var currentDelay: Double { Self.snapDelay(UserDefaults.standard.double(forKey: "qaida-letter-delay")) }

    private static func snapDelay(_ value: Double) -> Double {
        [0.0, 1.0, 2.5, 5.0].min { abs($0 - value) < abs($1 - value) } ?? 0
    }
    private var reciteAlongOn: Bool { UserDefaults.standard.bool(forKey: "qaida-recite-along") }
    private var voiceInstructionsOn: Bool { UserDefaults.standard.bool(forKey: "qaida-voice-instructions") }
    private var currentRepeat: Int { min(3, max(1, UserDefaults.standard.integer(forKey: "qaida-repeat"))) }
    private var checkingOn: Bool { UserDefaults.standard.object(forKey: "qaida-check") as? Bool ?? true }

    var body: some View {
        VStack(spacing: 0) {
            if let error {
                Text(error).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center).padding(.horizontal)
            }

            ScrollView {
                if let image = pageImage(page) {
                    QaidaPageCanvas(image: image, marks: pageMarks, active: active) { mark in
                        play(mark)
                    }
                    .padding(.horizontal, 8)
                    .padding(.bottom, 12)
                    .readableBar(760) // on iPad, a page the size of the printed book rather than the screen
                    .id(page)
                    .transition(.asymmetric(
                        insertion: .move(edge: forward ? .leading : .trailing).combined(with: .opacity),
                        removal: .move(edge: forward ? .trailing : .leading).combined(with: .opacity)
                    ))
                } else {
                    ContentUnavailableView("Page missing", systemImage: "photo")
                }
            }
            .clipped()
            .simultaneousGesture(pageSwipe)
            .overlay {
                if let loading, !showFocus {
                    QaidaAudioLoader(progress: loading)
                        .padding(18)
                        .background(Palette.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                        .shadow(color: .black.opacity(0.18), radius: 20, y: 8)
                        .padding(24)
                        .allowsHitTesting(false)
                        .transition(.opacity.combined(with: .scale(scale: 0.95)))
                }
            }
            .animation(.easeInOut(duration: 0.2), value: loading == nil)

            bottomBar
        }
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .background(QaidaSwipeBackDisabler())
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    stop()
                    showLessons = true
                } label: {
                    Image(systemName: "checklist")
                }
                .accessibilityLabel("Lessons")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { showPages = true } label: {
                    Image(systemName: "list.bullet")
                }
                .accessibilityLabel("Pages and lessons")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { showPlayback = true } label: {
                    Image(systemName: "slider.horizontal.3")
                }
                .accessibilityLabel("Playback")
            }
        }
        .sheet(isPresented: $showPages) {
            QaidaPagesSheet(lessons: lessons, page: page) { chosen in
                setPage(chosen)
                showPages = false
            }
        }
        .sheet(isPresented: $showLessons) {
            QaidaLessonsView(startPage: page)
        }
        .sheet(isPresented: $showPlayback) {
            QaidaPlaybackSheet(
                speed: $speed,
                letterDelay: $letterDelay,
                reciteAlong: $reciteAlong,
                voiceInstructions: $voiceInstructions,
                repeatCount: $repeatCount,
                checkRecitation: $checkRecitation
            )
                .presentationDetents([.large])
        }
        .onAppear {
            if speed < 0.75 { speed = 0.75 }
            letterDelay = Self.snapDelay(letterDelay)
            page = min(39, max(0, model.qaidaPage))
            model.markQaidaStarted()
            player.onTime = { time in tick(time) }
            player.onError = { reason in
                error = switch reason {
                case nil: "This recitation could not be played."
                case let reason as URLError where reason.code != .badServerResponse:
                    "This lesson needs internet the first time it is played. Check your connection and try again."
                default: "This lesson could not be downloaded. Please try again later."
                }
                stop()
            }
            player.preload(videos: Set(pageMarks.map(\.video)))
            prepareChecker()
        }
        .onChange(of: page) { _, _ in
            player.preload(videos: Set(pageMarks.map(\.video)))
            prepareChecker()
        }
        .onChange(of: reciteAlong) { _, _ in prepareChecker() }
        .onChange(of: speed) { _, value in
            player.setRate(value)
        }
        .overlay {
            if showFocus {
                QaidaFocusPlayer(
                    mark: active ?? pageMarks.first,
                    pageImage: pageImage(page),
                    position: (active ?? pageMarks.first).flatMap { pageMarks.firstIndex(of: $0) }.map { $0 + 1 } ?? 0,
                    total: pageMarks.count,
                    page: page,
                    lesson: page == 0 ? "الغلاف" : (lesson?.arabic ?? "القاعدة"),
                    playing: sessionActive,
                    listening: awaitingRecite,
                    verdict: heardRecitation ? verdict : nil,
                    listenPrompt: listenPrompt,
                    onSkipListening: closeListening,
                    error: error,
                    loading: loading,
                    onPrevious: previousLetter,
                    onPlayPause: {
                        if sessionActive { stop() } else if let current = active ?? pageMarks.first { play(current) } else { endOfPage() }
                    },
                    onNext: nextLetter,
                    onClose: { withAnimation(.snappy) { showFocus = false } }
                )
                .transition(.opacity.combined(with: .scale(scale: 0.96)))
            }
        }
        .overlay {
            if awaitingRecite, !showFocus, let active {
                QaidaListeningPopup(
                    letter: active.label,
                    pageImage: pageImage(active.page),
                    boxes: active.boxes,
                    prompt: listenPrompt,
                    verdict: heardRecitation ? verdict : nil,
                    onClose: closeListening
                )
            }
        }
        .onDisappear {
            gap?.cancel()
            listenTimeout?.cancel()
            coach.stop()
            listener.stop()
            player.close()
        }
    }

    private func pageButton(_ symbol: String, label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.title3.weight(.semibold))
                .foregroundStyle(enabled ? Palette.goldDeep : Palette.muted)
                .frame(width: 48, height: 48)
                .background(Palette.gold.opacity(enabled ? 0.16 : 0.06))
                .clipShape(Circle())
        }
        .disabled(!enabled)
        .accessibilityLabel(label)
    }

    private var bottomBar: some View {
        VStack(spacing: 10) {
            Button { showPages = true } label: {
                HStack(spacing: 8) {
                    VStack(spacing: 1) {
                        Text(page == 0 ? "الغلاف" : (lesson?.arabic ?? "القاعدة"))
                            .arabicFont(size: 19)
                            .foregroundStyle(Palette.ink)
                            .environment(\.layoutDirection, .rightToLeft)
                        Text("\(page == 0 ? "Cover" : (lesson?.english ?? "Qaida")) · Page \(page) of 39")
                            .font(.caption)
                            .foregroundStyle(Palette.muted)
                    }
                    Image(systemName: "chevron.up.chevron.down")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Palette.muted)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
                .background(Palette.gold.opacity(0.10), in: Capsule())
                .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Page \(page) of 39, \(lesson?.english ?? "Cover")")
            .accessibilityHint("Shows all pages")

            HStack(spacing: 0) {
                pageButton("chevron.left", label: "Next page", enabled: page < 39) {
                    setPage(page + 1)
                }
                Spacer()
                Button {
                    withAnimation(.snappy) { showFocus = true }
                    if !sessionActive, let current = active ?? pageMarks.first { play(current) }
                } label: {
                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Palette.goldDeep)
                        .frame(width: 44, height: 44)
                }
                .disabled(pageMarks.isEmpty)
                .accessibilityLabel("Big letter player")
                Spacer()
                Button {
                    if sessionActive { stop() } else { playPage() }
                } label: {
                    Image(systemName: sessionActive ? "stop.fill" : "play.fill")
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(.white)
                        .contentTransition(.symbolEffect(.replace))
                        .frame(width: 64, height: 64)
                        .background(Palette.gold.gradient, in: Circle())
                        .shadow(color: Palette.gold.opacity(0.35), radius: 8, y: 3)
                }
                .disabled(pageMarks.isEmpty)
                .opacity(pageMarks.isEmpty ? 0.4 : 1)
                .sensoryFeedback(.impact(weight: .light), trigger: sessionActive)
                .accessibilityLabel(sessionActive ? "Stop" : "Play page")
                Spacer()
                Button {
                    speed = speed < 1 ? 1 : 0.75
                } label: {
                    Text(speed < 1 ? "0.75×" : "1×")
                        .font(.subheadline.weight(.bold).monospacedDigit())
                        .foregroundStyle(Palette.goldDeep)
                        .frame(width: 52, height: 44)
                }
                .accessibilityLabel(speed < 1 ? "Speed slower" : "Speed normal")
                .accessibilityHint("Switches between normal and slower")
                Spacer()
                pageButton("chevron.right", label: "Previous page", enabled: page > 0) {
                    setPage(page - 1)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, 6)
        .readableBar()
        .background(Palette.card.ignoresSafeArea(edges: .bottom))
        .overlay(alignment: .top) { Divider() }
    }

    private func previousLetter() {
        guard let current = active ?? pageMarks.first, let index = pageMarks.firstIndex(of: current) else { return }
        if index > 0 { play(pageMarks[index - 1]) } else { play(current) }
    }

    private func nextLetter() {
        guard let current = active ?? pageMarks.first, let index = pageMarks.firstIndex(of: current) else {
            endOfPage()
            return
        }
        if pageMarks.indices.contains(index + 1) { play(pageMarks[index + 1]) } else { endOfPage() }
    }

    /// At the end of a page: in the big player, turn to the next page that has letters and keep going. Otherwise stop.
    private func endOfPage() {
        guard showFocus else {
            stop()
            return
        }
        guard let next = ((page + 1)..<40).first(where: { number in marks.contains { $0.page == number } }) else {
            stop()
            return
        }
        setPage(next)
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 600_000_000)
            guard !Task.isCancelled, showFocus else { return }
            gap = nil
            if let first = pageMarks.first { play(first) }
        }
    }

    /// Arabic books turn forward when the page is dragged to the right.
    private var pageSwipe: some Gesture {
        DragGesture(minimumDistance: 40)
            .onEnded { value in
                let dx = value.translation.width
                let dy = value.translation.height
                guard abs(dx) > abs(dy) * 1.2, abs(dx) > 50 else { return }
                if dx > 0 {
                    setPage(page + 1)
                } else {
                    setPage(page - 1)
                }
            }
    }

    private func setPage(_ value: Int) {
        let next = min(39, max(0, value))
        guard next != page else { return }
        forward = next > page
        stop()
        error = nil
        withAnimation(.easeInOut(duration: 0.32)) {
            page = next
        }
        model.rememberQaida(page)
    }

    private func play(_ mark: QaidaMark, retry: Bool = false) {
        if !retry || mark != active { tries = 0 }
        repeatsLeft = retry ? 0 : currentRepeat - 1
        error = nil
        gap?.cancel()
        gap = nil
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        active = mark
        player.play(video: mark.video, start: mark.start, rate: currentSpeed, followPage: true)
    }

    private func playPage() {
        guard let first = pageMarks.first else { return }
        play(first)
    }

    private func closeListening() {
        guard awaitingRecite, let current = active else { return }
        gap?.cancel()
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        player.followPage = true
        active = current
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard !Task.isCancelled, player.followPage else { return }
            gap = nil
            guard let index = pageMarks.firstIndex(of: current),
                  pageMarks.indices.contains(index + 1) else {
                endOfPage()
                return
            }
            play(pageMarks[index + 1])
        }
    }

    private func stop() {
        gap?.cancel()
        gap = nil
        coach.stop()
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        active = nil
        player.followPage = false
        player.pause()
    }

    private func tick(_ time: Double) {
        guard let current = active, time.isFinite, gap == nil, !awaitingRecite else { return }
        // Right after a tap the player can still report the previous position.
        if player.seeking {
            if time < current.start - 0.35 || time >= current.end { return }
            player.seeking = false
        }
        if repeatsLeft > 0 {
            if time + 0.05 < current.end { return }
            repeatsLeft -= 1
            replay(current)
            return
        }
        if reciteAlongOn {
            if time + 0.05 < current.end { return }
            beginListen(after: current)
            return
        }
        if player.followPage, currentDelay <= 0, currentRepeat == 1 {
            var current = current
            while let index = pageMarks.firstIndex(of: current), pageMarks.indices.contains(index + 1) {
                let next = pageMarks[index + 1]
                if next.video != current.video {
                    if time + 0.05 < current.end { return }
                    active = next
                    player.play(video: next.video, start: next.start, rate: currentSpeed, followPage: true)
                    return
                }
                if time + 0.05 < next.start { return }
                active = next
                current = next
            }
            if time + 0.05 < current.end { return }
            endOfPage()
            return
        }
        if time + 0.05 < current.end { return }
        guard player.followPage,
              let index = pageMarks.firstIndex(of: current),
              pageMarks.indices.contains(index + 1) else {
            endOfPage()
            return
        }
        waitThenPlay(pageMarks[index + 1], after: current)
    }

    private func beginListen(after current: QaidaMark) {
        player.pause()
        player.followPage = true
        active = current
        awaitingRecite = true
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        gap?.cancel()
        listenTimeout?.cancel()
        listenTimeout = nil
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled, awaitingRecite else { return }
            if voiceInstructionsOn {
                listenPrompt = "Now you try"
                await coach.speak("Now you try.")
                guard !Task.isCancelled, awaitingRecite else { return }
                listenPrompt = "Listening…"
            }
            await startListening(for: current)
        }
    }

    private func startListening(for current: QaidaMark) async {
        let allowed = await listener.request()
        guard !Task.isCancelled, awaitingRecite else { return }
        guard allowed else {
            error = "Allow the microphone and speech recognition to recite along."
            stop()
            return
        }
        listener.start(onSpeech: {
            guard awaitingRecite else { return }
            recitationStarted = true
            listenTimeout?.cancel()
            // If the room never goes quiet, still finish and keep the lesson playing.
            listenTimeout = Task { @MainActor in
                try? await Task.sleep(nanoseconds: 7_000_000_000)
                guard !Task.isCancelled, awaitingRecite else { return }
                finishListen(after: current)
            }
        }, onHeard: { _ in
            guard awaitingRecite else { return }
            finishListen(after: current)
        }, onError: { message in
            error = message
            stop()
        })
        gap = nil
        listenTimeout?.cancel()
        listenTimeout = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard !Task.isCancelled, awaitingRecite, !recitationStarted else { return }
            continueAfterSilence(after: current)
        }
    }

    private func continueAfterSilence(after current: QaidaMark) {
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        awaitingRecite = false
        heardRecitation = false
        recitationStarted = false
        listenPrompt = "Listening…"
        guard player.followPage,
              let index = pageMarks.firstIndex(of: current),
              pageMarks.indices.contains(index + 1) else {
            endOfPage()
            return
        }
        play(pageMarks[index + 1])
    }

    private func finishListen(after current: QaidaMark) {
        let attempt = listener.recording
        listener.stop()
        listenTimeout?.cancel()
        listenTimeout = nil
        gap?.cancel()
        let page = pageMarks
        let checks = checkingOn && ReciteModel.saved != nil
        gap = Task { @MainActor in
            var likeness: Likeness?
            if checks {
                listenPrompt = "Checking…"
                likeness = await QaidaChecker.shared.judge(attempt, mark: current, page: page)
                guard !Task.isCancelled else { return }
            }
            switch likeness {
            case nil:
                verdict = .heard
                listenPrompt = "Good"
            case .same?:
                verdict = .right
                listenPrompt = "Well done"
            case .close?:
                verdict = .close
                listenPrompt = "Nearly! Listen once more"
            case .different?, .nothing?:
                verdict = .different
                listenPrompt = likeness == .nothing ? "I couldn’t hear that clearly. Listen again, then try" : "Listen again, then try"
            }
            heardRecitation = true
            if verdict == .close || verdict == .different {
                tries += 1
                if tries < 3 {
                    try? await Task.sleep(nanoseconds: 1_400_000_000)
                    guard !Task.isCancelled else { return }
                    if voiceInstructionsOn {
                        await coach.speak(verdict == .close ? "Nearly. Listen once more." : "Listen again, then try.")
                        guard !Task.isCancelled else { return }
                    }
                    play(current, retry: true)
                    return
                }
                // Three tries is enough for now; the student can come back to it.
                listenPrompt = "Let’s go on, and come back to it later"
            }
            try? await Task.sleep(nanoseconds: 900_000_000)
            guard !Task.isCancelled else { return }
            player.followPage = true
            awaitingRecite = false
            heardRecitation = false
            recitationStarted = false
            listenPrompt = "Listening…"
            if voiceInstructionsOn, verdict == .heard || verdict == .right {
                let praise = praiseIndex.isMultiple(of: 2) ? "Very nice." : "You are doing good."
                praiseIndex += 1
                await coach.speak(praise)
                guard !Task.isCancelled else { return }
                await coach.speak("Next.")
                guard !Task.isCancelled else { return }
            }
            guard let index = pageMarks.firstIndex(of: current),
                  pageMarks.indices.contains(index + 1) else {
                endOfPage()
                return
            }
            play(pageMarks[index + 1])
        }
    }

    private func waitThenPlay(_ next: QaidaMark, after current: QaidaMark) {
        player.pause()
        player.followPage = true
        active = current
        gap?.cancel()
        gap = Task { @MainActor in
            let nanos = UInt64(max(0, currentDelay) * 1_000_000_000)
            if nanos > 0 { try? await Task.sleep(nanoseconds: nanos) }
            guard !Task.isCancelled, player.followPage else { return }
            gap = nil
            active = next
            tries = 0
            repeatsLeft = currentRepeat - 1
            player.play(video: next.video, start: next.start, rate: currentSpeed, followPage: true)
        }
    }

    /// Plays the letter again, after a short pause.
    private func replay(_ mark: QaidaMark) {
        player.pause()
        player.followPage = true
        gap?.cancel()
        gap = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 600_000_000)
            guard !Task.isCancelled, player.followPage else { return }
            gap = nil
            active = mark
            player.play(video: mark.video, start: mark.start, rate: currentSpeed, followPage: true)
        }
    }

    private func prepareChecker() {
        guard reciteAlong, checkRecitation, ReciteModel.saved != nil else { return }
        let marks = pageMarks
        Task.detached(priority: .utility) { await QaidaChecker.shared.prepare(marks) }
    }

    private func pageImage(_ page: Int) -> UIImage? { qaidaPageImage(page) }
}

private let qaidaPageCache = NSCache<NSNumber, UIImage>()

/// A Qaida page picture, decoded once and then kept in memory.
func qaidaPageImage(_ page: Int) -> UIImage? {
    if let cached = qaidaPageCache.object(forKey: page as NSNumber) { return cached }
    let name = String(format: "%02d", page)
    let url = Bundle.main.url(forResource: name, withExtension: "webp", subdirectory: "qaida")
        ?? Bundle.main.url(forResource: name, withExtension: "webp")
    guard let url, let data = try? Data(contentsOf: url), let image = UIImage(data: data) else { return nil }
    qaidaPageCache.setObject(image, forKey: page as NSNumber)
    return image
}

/// Every page of the Qaida, grouped by lesson, with a thumbnail. Search by page number or lesson name.
private struct QaidaPagesSheet: View {
    let lessons: [QaidaLesson]
    let page: Int
    var onChoose: (Int) -> Void
    @State private var query = ""

    private struct Group: Identifiable {
        var start: Int
        var pages: [Int]
        var lessons: [QaidaLesson]
        var id: Int { start }
        var english: String { lessons.map(\.english).joined(separator: " · ") }
        var arabic: String { lessons.map(\.arabic).joined(separator: " · ") }
        var numbers: String {
            let n = lessons.map(\.number)
            guard let first = n.first, let last = n.last else { return "" }
            return first == last ? "Lesson \(first)" : "Lessons \(first)–\(last)"
        }
    }

    private var groups: [Group] {
        let starts = Array(Set(lessons.map(\.page))).sorted()
        var result = [Group(start: 0, pages: [0], lessons: [])]
        for (index, start) in starts.enumerated() {
            let end = index + 1 < starts.count ? starts[index + 1] - 1 : 39
            result.append(Group(start: start, pages: Array(start...max(start, end)), lessons: lessons.filter { $0.page == start }))
        }
        return result
    }

    private var filtered: [Group] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return groups }
        if let number = Int(q) {
            return groups.compactMap { group in
                group.pages.contains(number) ? Group(start: group.start, pages: [number], lessons: group.lessons) : nil
            }
        }
        return groups.filter { group in
            group.english.localizedCaseInsensitiveContains(q) || group.arabic.contains(q) || (group.lessons.isEmpty && "cover".localizedCaseInsensitiveContains(q))
        }
    }

    var body: some View {
        NavigationStack {
            ScrollViewReader { proxy in
                List {
                    ForEach(filtered) { group in
                        Section {
                            ForEach(group.pages, id: \.self) { number in
                                Button { onChoose(number) } label: {
                                    HStack(spacing: 14) {
                                        QaidaThumbnail(page: number)
                                        VStack(alignment: .leading, spacing: 3) {
                                            Text(number == 0 ? "Cover" : "Page \(number)")
                                                .font(.body.weight(.semibold))
                                                .foregroundStyle(Palette.ink)
                                            if !group.lessons.isEmpty {
                                                Text(group.english).font(.footnote).foregroundStyle(Palette.muted).lineLimit(2)
                                            }
                                        }
                                        Spacer()
                                        if number == page {
                                            Image(systemName: "checkmark.circle.fill")
                                                .font(.title3)
                                                .foregroundStyle(Palette.gold)
                                                .accessibilityLabel("Current page")
                                        }
                                    }
                                }
                                .listRowBackground(number == page ? Palette.gold.opacity(0.10) : Palette.card)
                                .id(number)
                            }
                        } header: {
                            if group.lessons.isEmpty {
                                Text("Start")
                            } else {
                                HStack(alignment: .firstTextBaseline) {
                                    Text(group.numbers)
                                    Spacer()
                                    Text(group.arabic)
                                        .arabicFont(size: 17)
                                        .textCase(nil)
                                        .foregroundStyle(Palette.goldDeep)
                                        .lineLimit(1)
                                }
                            }
                        }
                    }
                }
                .listStyle(.insetGrouped)
                .overlay {
                    if filtered.isEmpty { ContentUnavailableView.search(text: query) }
                }
                .onAppear { proxy.scrollTo(page, anchor: .center) }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Page number or lesson")
            .navigationTitle("Pages")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { onChoose(page) }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }
}

/// A small picture of a Qaida page, made off the main thread.
private struct QaidaThumbnail: View {
    let page: Int
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Palette.line.opacity(0.5))
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
            }
        }
        .frame(width: 44, height: 62)
        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(Palette.line))
        .task(id: page) {
            image = await Task.detached(priority: .utility) {
                await qaidaPageImage(page)?.byPreparingThumbnail(ofSize: CGSize(width: 132, height: 186))
            }.value
        }
        .accessibilityHidden(true)
    }
}

/// A large view of the letter being recited. It follows playback one letter at a time and turns pages on its own.
private struct QaidaFocusPlayer: View {
    let mark: QaidaMark?
    var pageImage: UIImage?
    var position: Int
    var total: Int
    var page: Int
    var lesson: String
    var playing: Bool
    var listening: Bool
    /// nil while listening.
    var verdict: QaidaVerdict?
    var listenPrompt: String
    var onSkipListening: () -> Void
    var error: String?
    var loading: Double?
    var onPrevious: () -> Void
    var onPlayPause: () -> Void
    var onNext: () -> Void
    var onClose: () -> Void

    var body: some View {
        ZStack {
            Color.black.opacity(0.5)
                .ignoresSafeArea()
                .onTapGesture {}
            VStack(spacing: 20) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(lesson)
                            .arabicFont(size: 20)
                            .foregroundStyle(Palette.ink)
                            .environment(\.layoutDirection, .rightToLeft)
                        Text("Page \(page) · \(position) of \(total)")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(Palette.muted)
                    }
                    Spacer()
                    Button(action: onClose) {
                        Image(systemName: "xmark")
                            .font(.body.weight(.bold))
                            .foregroundStyle(Palette.muted)
                            .frame(width: 34, height: 34)
                            .background(Palette.line.opacity(0.6), in: Circle())
                    }
                    .accessibilityLabel("Close big player")
                }

                ZStack {
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .fill(.white)
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .strokeBorder(listening ? Palette.green : Palette.gold.opacity(playing ? 0.7 : 0.3), lineWidth: playing || listening ? 3 : 1.5)
                    if let mark {
                        QaidaLetterView(letter: mark.label, pageImage: pageImage, boxes: mark.boxes, large: true, onWhite: true)
                            .padding(20)
                            .id(mark.id)
                            .transition(.asymmetric(
                                insertion: .move(edge: .leading).combined(with: .opacity),
                                removal: .move(edge: .trailing).combined(with: .opacity)
                            ))
                    }
                }
                .frame(height: 280)
                .clipped()
                .animation(.easeInOut(duration: 0.25), value: mark?.id)

                ProgressView(value: Double(position), total: Double(max(total, 1)))
                    .tint(Palette.gold)

                if let error {
                    Label(error, systemImage: "exclamationmark.triangle.fill")
                        .font(.footnote)
                        .foregroundStyle(.red)
                        .multilineTextAlignment(.center)
                } else if let loading {
                    QaidaAudioLoader(progress: loading)
                }

                if listening {
                    VStack(spacing: 14) {
                        QaidaListeningIndicator(verdict: verdict, size: 72)
                            .frame(height: 110)
                        Text(listenPrompt)
                            .font(.headline)
                            .foregroundStyle(Palette.ink)
                            .multilineTextAlignment(.center)
                        Button("Skip", action: onSkipListening)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Palette.goldDeep)
                    }
                    .transition(.opacity)
                } else {
                HStack(spacing: 28) {
                    // Arabic order: the next letter is to the left.
                    Button(action: onNext) {
                        Image(systemName: "chevron.left")
                            .font(.title2.weight(.semibold))
                            .frame(width: 56, height: 56)
                            .background(Palette.gold.opacity(0.16), in: Circle())
                    }
                    .accessibilityLabel("Next letter")
                    Button(action: onPlayPause) {
                        Image(systemName: playing ? "pause.fill" : "play.fill")
                            .font(.system(size: 30, weight: .semibold))
                            .foregroundStyle(.white)
                            .contentTransition(.symbolEffect(.replace))
                            .frame(width: 80, height: 80)
                            .background(Palette.gold.gradient, in: Circle())
                            .shadow(color: Palette.gold.opacity(0.4), radius: 10, y: 4)
                    }
                    .accessibilityLabel(playing ? "Pause" : "Play")
                    Button(action: onPrevious) {
                        Image(systemName: "chevron.right")
                            .font(.title2.weight(.semibold))
                            .frame(width: 56, height: 56)
                            .background(Palette.gold.opacity(0.16), in: Circle())
                    }
                    .accessibilityLabel("Previous letter")
                }
                .foregroundStyle(Palette.goldDeep)
                .sensoryFeedback(.selection, trigger: mark?.id)
                .transition(.opacity)
                }
            }
            .animation(.easeInOut(duration: 0.2), value: listening)
            .padding(24)
            .frame(maxWidth: 380)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 32, style: .continuous))
            .shadow(color: .black.opacity(0.2), radius: 30, y: 10)
            .padding(18)
        }
        .accessibilityElement(children: .contain)
    }
}

/// Shown while a lesson's recitation is downloaded, the first time it is played.
struct QaidaAudioLoader: View {
    let progress: Double

    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                Circle().stroke(Palette.line, lineWidth: 4)
                Circle()
                    .trim(from: 0, to: max(0.03, progress))
                    .stroke(Palette.gold, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .animation(.easeOut(duration: 0.25), value: progress)
                Image(systemName: "waveform")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Palette.goldDeep)
                    .symbolEffect(.variableColor.iterative, options: .repeating)
            }
            .frame(width: 48, height: 48)
            VStack(alignment: .leading, spacing: 2) {
                Text("Loading audio… \(Int(progress * 100))%")
                    .font(.headline.monospacedDigit())
                    .foregroundStyle(Palette.ink)
                Text("Only the first time for each lesson")
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// The letter in a popup: its Arabic name on the first pages, otherwise the highlighted part of the page.
struct QaidaLetterView: View {
    let letter: String
    var pageImage: UIImage?
    var boxes: [[Double]]
    var large = false
    /// On the always-white letter card, keep the ink black in dark mode too.
    var onWhite = false

    private var showsArabicLabel: Bool {
        letter.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) }
    }

    private var glyphs: [UIImage] {
        guard let pageImage else { return [] }
        return boxes.compactMap { QaidaGlyph.crop(pageImage, box: $0) }
    }

    var body: some View {
        if showsArabicLabel {
            Text(letter)
                .arabicFont(size: letter.count > 12 ? (large ? 40 : 32) : (letter.count > 4 ? (large ? 64 : 48) : (large ? 140 : 96)))
                .foregroundStyle(onWhite ? Color.black : Palette.ink)
                .multilineTextAlignment(.center)
                .minimumScaleFactor(0.4)
                .environment(\.layoutDirection, .rightToLeft)
                .frame(maxWidth: .infinity)
        } else if !glyphs.isEmpty {
            VStack(spacing: 8) {
                ForEach(Array(glyphs.enumerated()), id: \.offset) { _, glyph in
                    Image(uiImage: glyph)
                        .resizable()
                        .scaledToFit()
                        .frame(maxWidth: .infinity, maxHeight: glyphs.count > 1 ? (large ? 110 : 72) : (large ? 220 : 132))
                }
            }
            .environment(\.layoutDirection, .rightToLeft)
            .accessibilityLabel("Highlighted letter")
        } else {
            Text(letter)
                .font(.headline)
                .foregroundStyle(onWhite ? Color.black : Palette.ink)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
        }
    }
}

/// Pulsing rings around a microphone while listening, then a thumbs-up once a recitation is heard.
struct QaidaListeningIndicator: View {
    var verdict: QaidaVerdict?
    var size: CGFloat = 84
    @State private var pulse = false

    var body: some View {
        ZStack {
            if let verdict {
                Image(systemName: verdict.symbol)
                    .font(.system(size: size * 0.75, weight: .semibold))
                    .foregroundStyle(verdict.color)
                    .transition(.scale.combined(with: .opacity))
                    .id(verdict)
                    .accessibilityLabel(verdict.label)
            } else {
                ForEach(0..<3, id: \.self) { ring in
                    Circle()
                        .stroke(Palette.gold.opacity(0.55), lineWidth: 3)
                        .frame(width: size * 1.1, height: size * 1.1)
                        .scaleEffect(pulse ? 1.7 : 0.85)
                        .opacity(pulse ? 0 : 0.7)
                        .animation(
                            .easeOut(duration: 1.5).repeatForever(autoreverses: false).delay(Double(ring) * 0.4),
                            value: pulse
                        )
                }
                Image(systemName: "mic.fill")
                    .font(.system(size: size * 0.4, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: size, height: size)
                    .background(Palette.gold, in: Circle())
                    .scaleEffect(pulse ? 1.06 : 0.96)
                    .animation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true), value: pulse)
                    .accessibilityLabel("Listening")
            }
        }
        .animation(.spring(duration: 0.35), value: verdict)
        .onAppear { pulse = true }
    }
}

private struct QaidaListeningPopup: View {
    let letter: String
    var pageImage: UIImage?
    var boxes: [[Double]]
    var prompt: String
    var verdict: QaidaVerdict?
    var onClose: () -> Void
    @State private var pulse = false

    /// Pages 1–2 name each letter in Arabic. Later pages only store "lesson N, part M", so the popup shows the highlighted crop instead.
    private var showsArabicLabel: Bool {
        letter.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) }
    }

    private var glyphs: [UIImage] {
        guard let pageImage else { return [] }
        return boxes.compactMap { QaidaGlyph.crop(pageImage, box: $0) }
    }

    var body: some View {
        ZStack {
            Color.black.opacity(0.45)
                .ignoresSafeArea()
            VStack(spacing: 22) {
                QaidaLetterView(letter: letter, pageImage: pageImage, boxes: boxes)
                ZStack {
                    if let verdict {
                        Image(systemName: verdict.symbol)
                            .font(.system(size: 64, weight: .semibold))
                            .foregroundStyle(verdict.color)
                            .transition(.scale.combined(with: .opacity))
                            .accessibilityLabel(verdict.label)
                    } else {
                        ForEach(0..<3, id: \.self) { ring in
                            Circle()
                                .stroke(Palette.gold.opacity(0.55), lineWidth: 3)
                                .frame(width: 92, height: 92)
                                .scaleEffect(pulse ? 1.85 : 0.85)
                                .opacity(pulse ? 0 : 0.7)
                                .animation(
                                    .easeOut(duration: 1.5)
                                        .repeatForever(autoreverses: false)
                                        .delay(Double(ring) * 0.4),
                                    value: pulse
                                )
                        }
                        Image(systemName: "mic.fill")
                            .font(.system(size: 34, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 84, height: 84)
                            .background(Palette.gold)
                            .clipShape(Circle())
                            .scaleEffect(pulse ? 1.06 : 0.96)
                            .animation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true), value: pulse)
                    }
                }
                .frame(height: 170)
                Text(prompt)
                    .font(.headline)
                    .foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.center)
                Button("Close", action: onClose)
                    .font(.body.weight(.semibold))
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 32)
            .frame(maxWidth: 320)
            .background(Palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
            .shadow(color: .black.opacity(0.18), radius: 24, y: 8)
            .padding(24)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(showsArabicLabel ? "Listening for \(letter)" : "Listening for the highlighted letter")
        .onAppear { pulse = true }
    }
}

enum QaidaGlyph {
    /// Mark boxes are measured on the 1200×1738 page image.
    static func crop(_ image: UIImage, box: [Double]) -> UIImage? {
        guard box.count == 4, let cg = image.cgImage else { return nil }
        let scaleX = CGFloat(cg.width) / 1200
        let scaleY = CGFloat(cg.height) / 1738
        var rect = CGRect(
            x: box[0] * scaleX,
            y: box[1] * scaleY,
            width: (box[2] - box[0]) * scaleX,
            height: (box[3] - box[1]) * scaleY
        ).integral
        rect = rect.intersection(CGRect(x: 0, y: 0, width: CGFloat(cg.width), height: CGFloat(cg.height)))
        guard rect.width > 1, rect.height > 1 else { return nil }
        let key = "\(ObjectIdentifier(image).hashValue)-\(rect.minX)-\(rect.minY)-\(rect.width)-\(rect.height)" as NSString
        if let cached = cache.object(forKey: key) { return cached }
        guard let cut = cg.cropping(to: rect) else { return nil }
        let clean = removingGridLines(cut) ?? cut
        let sharp = sharpened(clean) ?? clean
        let result = UIImage(cgImage: sharp, scale: image.scale, orientation: image.imageOrientation)
        cache.setObject(result, forKey: key)
        return result
    }

    private static let cache = NSCache<NSString, UIImage>()
    private static let ciContext = CIContext(options: [.useSoftwareRenderer: false])

    /// The page is small, so a letter blown up to fill the card looks soft and grey. Upscales it smoothly,
    /// then turns the ink solid black and the paper pure white, keeping only a thin smooth edge between them.
    /// Each colour channel gets the same curve, so a coloured mark stays its colour.
    static func sharpened(_ cg: CGImage, factor: Int = 3) -> CGImage? {
        let width = cg.width * factor, height = cg.height * factor
        guard width > 0, height > 0, let context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ), let data = context.data else { return nil }
        context.interpolationQuality = .high
        context.setFillColor(CGColor(gray: 1, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        // Enlarge, then soften very slightly: the page's compression leaves a ragged outline, and raising
        // the contrast on it would make that ragged edge stand out. Soft first, then contrast, gives a clean edge.
        let source = CIImage(cgImage: cg)
            .applyingFilter("CILanczosScaleTransform", parameters: [kCIInputScaleKey: CGFloat(factor)])
            .clampedToExtent()
            .applyingGaussianBlur(sigma: Double(factor) * 0.45)
            .cropped(to: CGRect(x: 0, y: 0, width: width, height: height))
        guard let soft = ciContext.createCGImage(source, from: CGRect(x: 0, y: 0, width: width, height: height)) else { return nil }
        context.draw(soft, in: CGRect(x: 0, y: 0, width: width, height: height))

        // Below `ink` turns black and above `paper` white. In between, a wide gentle ramp keeps the
        // anti-aliased outline smooth; a steep one leaves stepped, jagged edges.
        let ink = 70.0, paper = 245.0
        var curve = [UInt8](repeating: 0, count: 256)
        for level in 0..<256 {
            let t = min(1, max(0, (Double(level) - ink) / (paper - ink)))
            curve[level] = UInt8((pow(t, 1.35) * 255).rounded())
        }
        let pixels = data.bindMemory(to: UInt8.self, capacity: width * height * 4)
        for i in stride(from: 0, to: width * height * 4, by: 4) {
            pixels[i] = curve[Int(pixels[i])]
            pixels[i + 1] = curve[Int(pixels[i + 1])]
            pixels[i + 2] = curve[Int(pixels[i + 2])]
            pixels[i + 3] = 255
        }
        return context.makeImage()
    }

    /// The page's table lines often fall inside a letter's box. Paints white any row or column near the edge
    /// that is dark across most of the crop (a ruled line), along with its soft anti-aliased edges.
    /// Letter strokes are short in comparison, so they are left alone.
    static func removingGridLines(_ cg: CGImage) -> CGImage? {
        let width = cg.width, height = cg.height
        guard width > 8, height > 8 else { return nil }
        guard let context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ), let data = context.data else { return nil }
        context.setFillColor(CGColor(gray: 1, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        let pixels = data.bindMemory(to: UInt8.self, capacity: width * height * 4)

        func luma(_ x: Int, _ y: Int) -> Double {
            let i = (y * width + x) * 4
            return 0.299 * Double(pixels[i]) + 0.587 * Double(pixels[i + 1]) + 0.114 * Double(pixels[i + 2])
        }
        /// The share of a row or column darker than a level: below 140 is ink, below 235 is any grey at all.
        func rowShare(_ y: Int, below level: Double) -> Double {
            Double((0..<width).filter { luma($0, y) < level }.count) / Double(width)
        }
        func columnShare(_ x: Int, below level: Double) -> Double {
            Double((0..<height).filter { luma(x, $0) < level }.count) / Double(height)
        }
        /// The longest unbroken dark run, as a share of the length. A ruled line runs almost the whole way;
        /// an alif or a lam standing at the edge stops well short of it.
        func rowRun(_ y: Int, below level: Double) -> Double { longestRun(width) { luma($0, y) < level } }
        func columnRun(_ x: Int, below level: Double) -> Double { longestRun(height) { luma(x, $0) < level } }
        func longestRun(_ count: Int, _ isDark: (Int) -> Bool) -> Double {
            var best = 0, current = 0
            for index in 0..<count {
                current = isDark(index) ? current + 1 : 0
                best = max(best, current)
            }
            return Double(best) / Double(count)
        }

        /// Indexes in the outer band that belong to a ruled line, widened over its grey anti-aliased edges.
        func lines(count: Int, share: (Int, Double) -> Double, run: (Int, Double) -> Double) -> Set<Int> {
            let band = max(3, Int(Double(count) * 0.18))
            let candidates = Array(0..<band) + Array(max(band, count - band)..<count)
            var found = Set<Int>()
            // A black rule, or the thin grey second rule of a double border.
            for index in candidates where (share(index, 140) >= 0.88 && run(index, 160) >= 0.8)
                || (share(index, 248) >= 0.92 && run(index, 248) >= 0.88) {
                found.insert(index)
                for step in [-1, 1] {
                    var next = index + step
                    var spread = 0
                    while next >= 0, next < count, spread < 4, share(next, 235) >= 0.3 {
                        found.insert(next)
                        next += step
                        spread += 1
                    }
                }
            }
            // A faint grey sliver left right at the edge of the crop.
            for index in [0, 1, 2, count - 3, count - 2, count - 1] where index >= 0 && index < count && share(index, 248) >= 0.85 {
                found.insert(index)
            }
            return found
        }

        let rows = lines(count: height, share: rowShare, run: rowRun)
        let columns = lines(count: width, share: columnShare, run: columnRun)
        guard !rows.isEmpty || !columns.isEmpty else { return nil }

        func whiten(_ x: Int, _ y: Int) {
            let i = (y * width + x) * 4
            pixels[i] = 255; pixels[i + 1] = 255; pixels[i + 2] = 255; pixels[i + 3] = 255
        }
        for y in rows { for x in 0..<width { whiten(x, y) } }
        for x in columns { for y in 0..<height { whiten(x, y) } }
        return context.makeImage()
    }
}

private struct QaidaPlaybackSheet: View {
    @Binding var speed: Double
    @Binding var letterDelay: Double
    @Binding var reciteAlong: Bool
    @Binding var voiceInstructions: Bool
    @Binding var repeatCount: Int
    @Binding var checkRecitation: Bool
    private var speech = ReciteModel.shared

    init(speed: Binding<Double>, letterDelay: Binding<Double>, reciteAlong: Binding<Bool>, voiceInstructions: Binding<Bool>,
         repeatCount: Binding<Int>, checkRecitation: Binding<Bool>) {
        _speed = speed
        _letterDelay = letterDelay
        _reciteAlong = reciteAlong
        _voiceInstructions = voiceInstructions
        _repeatCount = repeatCount
        _checkRecitation = checkRecitation
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Speed") {
                    Picker("Speed", selection: $speed) {
                        Text("Normal").tag(1.0)
                        Text("Slower").tag(0.75)
                    }
                    .pickerStyle(.segmented)
                }
                Section {
                    Picker("Repeat", selection: $repeatCount) {
                        Text("1 time").tag(1)
                        Text("2 times").tag(2)
                        Text("3 times").tag(3)
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Repeat")
                } footer: {
                    Text(reciteAlong ? "How many times each letter plays before Daura listens." : "How many times each letter plays before the next one.")
                }
                Section {
                    Toggle("Recite along", isOn: $reciteAlong)
                } footer: {
                    Text("After each letter plays, Daura listens for your recitation, then plays the next letter.")
                }
                if reciteAlong {
                    Section {
                        Toggle("Check my recitation", isOn: $checkRecitation)
                        if checkRecitation, !speech.ready {
                            if let progress = speech.progress {
                                ProgressView(value: progress) {
                                    Text("Downloading the speech checker…").font(.subheadline)
                                }
                            } else {
                                Button("Download speech checker (41 MB)") { speech.download() }
                            }
                        }
                    } footer: {
                        if let problem = speech.error, checkRecitation, !speech.ready {
                            Text(problem).foregroundStyle(.red)
                        } else {
                            Text("Compares your try with the teacher’s, on this device: a green tick when it matches, a brown thumbs-up when it is nearly right, and a red ear to listen again. Here your voice is not saved. Lessons keep a child’s best try at each item on this device, and nothing leaves it unless you tap Share.")
                        }
                    }
                    Section {
                        Toggle("Voice Instructions", isOn: $voiceInstructions)
                    } footer: {
                        Text("Voice Instructions speaks prompts such as “Now you try”, “Very nice”, “You are doing good”, and “Next”.")
                    }
                }
                if !reciteAlong {
                    Section("Pause between letters") {
                        Picker("Pause between letters", selection: $letterDelay) {
                            Text("None - no pause").tag(0.0)
                            Text("Small - 1 sec").tag(1.0)
                            Text("Medium - 2.5 sec").tag(2.5)
                            Text("Long - 5 sec").tag(5.0)
                        }
                        .pickerStyle(.inline)
                        .labelsHidden()
                    }
                }
            }
            .navigationTitle("Playback")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }

    @Environment(\.dismiss) private var dismiss
}

private struct QaidaPageCanvas: View {
    let image: UIImage
    let marks: [QaidaMark]
    let active: QaidaMark?
    var onTap: (QaidaMark) -> Void

    var body: some View {
        let width = CGFloat(image.cgImage?.width ?? 1200)
        let height = CGFloat(image.cgImage?.height ?? 1738)
        Image(uiImage: image)
            .resizable()
            .scaledToFit()
            .overlay {
                GeometryReader { geo in
                    ZStack {
                        ForEach(marks) { mark in
                            ForEach(Array(mark.boxes.enumerated()), id: \.offset) { _, box in
                                let rect = frame(box, in: geo.size, image: CGSize(width: width, height: height))
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(active == mark ? Color(red: 0.99, green: 0.83, blue: 0.30) : Color.clear)
                                    .blendMode(.multiply)
                                    .frame(width: rect.width, height: rect.height)
                                    .position(x: rect.midX, y: rect.midY)
                                    .allowsHitTesting(false)
                                    .accessibilityLabel("Listen: \(mark.label)")
                                    .accessibilityAddTraits(.isButton)
                                    .accessibilityAction { onTap(mark) }
                            }
                        }
                        Color.clear
                            .contentShape(Rectangle())
                            .highPriorityGesture(
                                SpatialTapGesture().onEnded { value in
                                    if let mark = mark(at: value.location, in: geo.size, image: CGSize(width: width, height: height)) {
                                        onTap(mark)
                                    }
                                }
                            )
                    }
                }
            }
    }

    private func mark(at point: CGPoint, in size: CGSize, image: CGSize) -> QaidaMark? {
        var best: (QaidaMark, CGFloat)?
        for mark in marks {
            for box in mark.boxes {
                let rect = frame(box, in: size, image: image)
                guard rect.contains(point) else { continue }
                let area = rect.width * rect.height
                if best == nil || area < best!.1 { best = (mark, area) }
            }
        }
        return best?.0
    }

    private func frame(_ box: [Double], in size: CGSize, image: CGSize) -> CGRect {
        guard box.count == 4, image.width > 0, image.height > 0 else { return .zero }
        let scale = min(size.width / image.width, size.height / image.height)
        let drawn = CGSize(width: image.width * scale, height: image.height * scale)
        let origin = CGPoint(x: (size.width - drawn.width) / 2, y: (size.height - drawn.height) / 2)
        return CGRect(
            x: origin.x + box[0] * scale,
            y: origin.y + box[1] * scale,
            width: (box[2] - box[0]) * scale,
            height: (box[3] - box[1]) * scale
        )
    }
}

@Observable
final class QaidaPlayer {
    var playing = false
    var waiting = false
    var seeking = false
    var followPage = false
    var onTime: ((Double) -> Void)?
    var onError: ((Error?) -> Void)?

    private var player: AVPlayer?
    private var currentVideo = ""
    private var timeObserver: Any?
    private var statusObserver: NSKeyValueObservation?
    private var rate = 1.0
    private var items: [String: AVPlayerItem] = [:]
    private var playID = 0

    init() {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    /// Gets recitations that are already on the phone ready to play.
    @MainActor
    func preload(videos: Set<String>) {
        for video in videos where items[video] == nil {
            if let url = QaidaAudio.shared.saved(video) {
                items[video] = AVPlayerItem(url: url)
            }
        }
    }

    @MainActor
    func play(video: String, start: Double, rate: Double, followPage: Bool) {
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        self.followPage = followPage
        self.rate = rate
        waiting = true
        playing = false
        seeking = true
        player?.pause()
        playID += 1
        let id = playID
        guard let url = QaidaAudio.shared.saved(video) else {
            // First time: download it, then play, unless something else was tapped meanwhile.
            Task {
                do {
                    _ = try await QaidaAudio.shared.fetch(video)
                    guard playID == id else { return }
                    play(video: video, start: start, rate: self.rate, followPage: self.followPage)
                } catch {
                    guard playID == id else { return }
                    waiting = false
                    seeking = false
                    onError?(error)
                }
            }
            return
        }
        if currentVideo != video || player == nil {
            removeObserver()
            statusObserver = nil
            let item = items[video] ?? AVPlayerItem(url: url)
            items[video] = item
            let next = AVPlayer(playerItem: item)
            next.automaticallyWaitsToMinimizeStalling = false
            player = next
            currentVideo = video
            addObserver()
        }
        beginPlayback(id: id, start: start)
    }

    func pause() {
        playID += 1
        statusObserver = nil
        player?.pause()
        playing = false
        waiting = false
        seeking = false
    }

    func close() {
        pause()
        removeObserver()
        player = nil
        currentVideo = ""
    }

    private func beginPlayback(id: Int, start: Double) {
        guard let item = player?.currentItem else {
            waiting = false
            onError?(nil)
            return
        }
        if item.status == .failed {
            waiting = false
            onError?(nil)
            return
        }
        if item.status != .readyToPlay {
            statusObserver = item.observe(\.status, options: [.new]) { [weak self] item, _ in
                DispatchQueue.main.async {
                    guard let self, self.playID == id else { return }
                    if item.status == .readyToPlay {
                        self.statusObserver = nil
                        self.seekAndPlay(id: id, start: start)
                    } else if item.status == .failed {
                        self.statusObserver = nil
                        self.waiting = false
                        self.onError?(nil)
                    }
                }
            }
            return
        }
        seekAndPlay(id: id, start: start)
    }

    private func seekAndPlay(id: Int, start: Double) {
        let time = CMTime(seconds: start, preferredTimescale: 600)
        player?.seek(to: time, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] finished in
            DispatchQueue.main.async {
                guard let self, self.playID == id else { return }
                guard finished else {
                    self.waiting = false
                    return
                }
                self.player?.playImmediately(atRate: Float(self.rate))
                self.waiting = false
                self.playing = true
                if let now = self.player?.currentTime().seconds, now.isFinite, now >= start - 0.35, now < start + 1 {
                    self.seeking = false
                }
            }
        }
    }

    func setRate(_ rate: Double) {
        self.rate = rate
        if playing { player?.rate = Float(rate) }
    }

    private func addObserver() {
        timeObserver = player?.addPeriodicTimeObserver(forInterval: CMTime(seconds: 0.05, preferredTimescale: 600), queue: .main) { [weak self] time in
            self?.onTime?(time.seconds)
        }
    }

    private func removeObserver() {
        if let timeObserver { player?.removeTimeObserver(timeObserver) }
        timeObserver = nil
    }
}

/// Speaks short coaching lines for Recite along.
final class QaidaVoiceCoach: NSObject {
    private let synthesizer = AVSpeechSynthesizer()
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private let eq = AVAudioUnitEQ(numberOfBands: 3)
    private var continuation: CheckedContinuation<Void, Never>?
    private var speakID = 0
    private var graphFormat: AVAudioFormat?

    override init() {
        super.init()
        engine.attach(player)
        engine.attach(eq)
        let highPass = eq.bands[0]
        highPass.filterType = .highPass
        highPass.frequency = 240
        highPass.bypass = false
        let bass = eq.bands[1]
        bass.filterType = .lowShelf
        bass.frequency = 180
        bass.gain = -18
        bass.bypass = false
        let presence = eq.bands[2]
        presence.filterType = .parametric
        presence.frequency = 3400
        presence.bandwidth = 1.1
        presence.gain = 4
        presence.bypass = false
    }

    /// Male Indian English voice for the spoken coaching lines.
    private static func maleAsianVoice() -> AVSpeechSynthesisVoice? {
        let voices = AVSpeechSynthesisVoice.speechVoices()
        let preferredNames = ["Rishi", "Aman"]
        for name in preferredNames {
            let matches = voices.filter {
                $0.name == name && $0.gender == .male && !$0.identifier.contains("super-compact")
            }
            if let best = matches.max(by: { voiceScore($0) < voiceScore($1) }) {
                return best
            }
        }
        let maleIndian = voices.filter {
            $0.language.lowercased().hasPrefix("en-in")
                && $0.gender == .male
                && !$0.identifier.contains("super-compact")
        }
        return maleIndian.max(by: { voiceScore($0) < voiceScore($1) })
            ?? AVSpeechSynthesisVoice(identifier: "com.apple.voice.compact.en-IN.Rishi")
            ?? AVSpeechSynthesisVoice(language: "en-IN")
    }

    private static func voiceScore(_ voice: AVSpeechSynthesisVoice) -> Int {
        var score = voice.quality.rawValue * 10
        if voice.identifier.contains("premium") { score += 3 }
        else if voice.identifier.contains("enhanced") { score += 2 }
        else if voice.identifier.contains("compact") { score += 1 }
        return score
    }

    func speak(_ phrase: String) async {
        speakID += 1
        let id = speakID
        haltPlayback()
        finish()
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
        try? session.setCategory(.playback, mode: .default, options: [])
        try? session.setActive(true)
        try? await Task.sleep(nanoseconds: 80_000_000)
        guard speakID == id else { return }
        let buffers = await render(phrase)
        guard speakID == id, let first = buffers.first else { return }
        await withCheckedContinuation { continuation in
            self.continuation = continuation
            play(buffers, format: first.format, id: id)
        }
    }

    func stop() {
        speakID += 1
        haltPlayback()
        finish()
    }

    private func render(_ phrase: String) async -> [AVAudioPCMBuffer] {
        await withCheckedContinuation { continuation in
            var frames: [AVAudioPCMBuffer] = []
            // Answers once: when the speech is rendered, or after a few seconds if no voice answers.
            let lock = NSLock()
            var answered = false
            func answer() {
                lock.lock()
                let first = !answered
                answered = true
                let result = frames
                lock.unlock()
                if first { continuation.resume(returning: result) }
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 8) { answer() }
            let utterance = AVSpeechUtterance(string: phrase)
            utterance.voice = Self.maleAsianVoice()
            utterance.rate = 0.55
            utterance.pitchMultiplier = 1.18
            utterance.volume = 1.0
            synthesizer.write(utterance) { buffer in
                guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                if pcm.frameLength == 0 {
                    answer()
                    return
                }
                if let copy = Self.copy(pcm) {
                    lock.lock()
                    frames.append(copy)
                    lock.unlock()
                }
            }
        }
    }

    private func play(_ buffers: [AVAudioPCMBuffer], format: AVAudioFormat, id: Int) {
        do {
            if graphFormat != format {
                engine.stop()
                engine.disconnectNodeOutput(player)
                engine.disconnectNodeOutput(eq)
                engine.connect(player, to: eq, format: format)
                engine.connect(eq, to: engine.mainMixerNode, format: format)
                graphFormat = format
            }
            if !engine.isRunning {
                try engine.start()
            }
            player.stop()
            for (index, buffer) in buffers.enumerated() {
                let last = index == buffers.count - 1
                player.scheduleBuffer(buffer) { [weak self] in
                    guard last else { return }
                    DispatchQueue.main.async {
                        guard let self, self.speakID == id else { return }
                        self.player.stop()
                        self.engine.stop()
                        self.finish()
                    }
                }
            }
            player.play()
        } catch {
            finish()
        }
    }

    private func haltPlayback() {
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        player.stop()
        if engine.isRunning {
            engine.stop()
        }
    }

    private func finish() {
        continuation?.resume()
        continuation = nil
    }

    private static func copy(_ buffer: AVAudioPCMBuffer) -> AVAudioPCMBuffer? {
        guard let copy = AVAudioPCMBuffer(pcmFormat: buffer.format, frameCapacity: buffer.frameLength) else { return nil }
        copy.frameLength = buffer.frameLength
        let channels = Int(buffer.format.channelCount)
        if let source = buffer.floatChannelData, let destination = copy.floatChannelData {
            for channel in 0..<channels {
                destination[channel].update(from: source[channel], count: Int(buffer.frameLength))
            }
        } else if let source = buffer.int16ChannelData, let destination = copy.int16ChannelData {
            for channel in 0..<channels {
                destination[channel].update(from: source[channel], count: Int(buffer.frameLength))
            }
        } else {
            return nil
        }
        return copy
    }
}

/// Listens for the learner to recite the current letter, then calls back once.
final class QaidaReciteListener {
    private let microphone = Microphone()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var heardSpeech = false
    private var speechStarted: Date?
    private var quietSince: Date?
    private var finished = false
    private var transcript = ""
    private var onHeard: ((String) -> Void)?
    private var onSpeech: (() -> Void)?
    private let lock = NSLock()
    private var sound: [Float] = []
    private var converter: AVAudioConverter?

    /// What was said since the last start, as 16 kHz mono sound.
    var recording: [Float] {
        lock.lock(); defer { lock.unlock() }
        return sound
    }

    func request() async -> Bool {
        let speech = await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0 == .authorized) }
        }
        let mic = await AVAudioApplication.requestRecordPermission()
        return speech && mic
    }

    func start(onSpeech: @escaping () -> Void, onHeard: @escaping (String) -> Void, onError: @escaping (String) -> Void) {
        stop()
        self.onSpeech = onSpeech
        self.onHeard = onHeard
        heardSpeech = false
        speechStarted = nil
        quietSince = nil
        finished = false
        transcript = ""
        lock.lock(); sound = []; converter = nil; lock.unlock()

        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetooth])
            try session.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            onError("The microphone could not start.")
            return
        }

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        self.request = request
        do {
            try microphone.start(bufferSize: 1024) { [weak self] buffer in
                request.append(buffer)
                self?.noteLevel(buffer)
                self?.keep(buffer)
            }
        } catch {
            onError("The microphone could not start.")
            return
        }

        let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "ar-SA"))
            ?? SFSpeechRecognizer(locale: Locale(identifier: "ar"))
        guard let recognizer, recognizer.isAvailable else {
            onError("Speech recognition is not available right now.")
            return
        }
        // Only used to notice speech; keep it on the device where the device can.
        if recognizer.supportsOnDeviceRecognition { request.requiresOnDeviceRecognition = true }
        task = recognizer.recognitionTask(with: request) { [weak self] result, _ in
            guard let result else { return }
            let text = result.bestTranscription.formattedString
            guard !text.isEmpty else { return }
            DispatchQueue.main.async { self?.markSpeech(text) }
        }
    }

    func stop() {
        finished = true
        onHeard = nil
        onSpeech = nil
        microphone.stop()
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    /// Up to 15 s, on the audio thread.
    private func keep(_ buffer: AVAudioPCMBuffer) {
        lock.lock(); defer { lock.unlock() }
        guard sound.count < 16000 * 15 else { return }
        if converter?.inputFormat != buffer.format { converter = AVAudioConverter(from: buffer.format, to: QaidaSound.output) }
        if let part = QaidaSound.resample(buffer, using: converter) { sound += part }
    }

    private func noteLevel(_ buffer: AVAudioPCMBuffer) {
        guard let channel = buffer.floatChannelData?[0] else { return }
        let count = Int(buffer.frameLength)
        guard count > 0 else { return }
        var sum: Float = 0
        for index in 0..<count {
            let sample = channel[index]
            sum += sample * sample
        }
        let rms = sqrt(sum / Float(count))
        DispatchQueue.main.async { [weak self] in
            self?.consider(level: rms)
        }
    }

    private func markSpeech(_ text: String? = nil) {
        guard !finished else { return }
        let first = !heardSpeech
        heardSpeech = true
        if let text, !text.isEmpty { transcript = text }
        if speechStarted == nil { speechStarted = Date() }
        quietSince = nil
        if first { onSpeech?() }
    }

    private func consider(level: Float) {
        guard !finished else { return }
        if level > 0.06 {
            markSpeech()
            return
        }
        guard level <= 0.05, heardSpeech, let speechStarted, Date().timeIntervalSince(speechStarted) > 0.35 else { return }
        if quietSince == nil { quietSince = Date() }
        if let quietSince, Date().timeIntervalSince(quietSince) > 0.7 {
            finished = true
            let callback = onHeard
            let heard = transcript
            onHeard = nil
            callback?(heard)
        }
    }
}

/// Lets a rightward page swipe turn the Arabic page instead of leaving the screen.
/// iOS 26 and later also pops from a horizontal pan anywhere in the content, not only from the edge.
private struct QaidaSwipeBackDisabler: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> Controller { Controller() }
    func updateUIViewController(_ controller: Controller, context: Context) {
        controller.setPopEnabled(false)
    }

    final class Controller: UIViewController {
        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            setPopEnabled(false)
        }

        override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            setPopEnabled(false)
        }

        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            setPopEnabled(true)
        }

        func setPopEnabled(_ enabled: Bool) {
            guard let nav = findNavigationController() else { return }
            nav.interactivePopGestureRecognizer?.isEnabled = enabled
            if #available(iOS 26.0, *) {
                nav.interactiveContentPopGestureRecognizer?.isEnabled = enabled
            }
        }

        private func findNavigationController() -> UINavigationController? {
            var current: UIViewController? = self
            while let vc = current {
                if let nav = vc as? UINavigationController { return nav }
                if let nav = vc.navigationController { return nav }
                current = vc.parent
            }
            return nil
        }
    }
}
