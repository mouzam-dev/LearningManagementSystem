import AVFAudio
import ReciteEngine
import SwiftUI

/// Hears the user read in Reading Mode, and says which word they are at. Nothing they say is judged or kept: a wrong
/// word, a missed one only moves the place, and a repeat leaves it.
@Observable @MainActor
final class ReadingEar {
    static let key = "quran.readingMic"

    enum Problem: Equatable { case noModel, noMicrophone, other(String) }

    /// The word being read, by its number in the Qur'an.
    private(set) var word: Int?
    /// How many words from there are marked: a few to begin with, and then the one being read.
    private(set) var span = 1
    private(set) var isOpen = false
    private(set) var problem: Problem?

    /// Stands at the word being read, on whichever row draws it, for the page to be moved to.
    @ObservationIgnored weak var mark: UIView?
    @ObservationIgnored private let session = ReciteSession()
    @ObservationIgnored private var go = 0
    @ObservationIgnored private var walk: Task<Void, Never>?
    @ObservationIgnored private var hold = ReadingHold()

    /// How long the last word of a surah may take before the next surah is expected, for those who do not pause between.
    private static let longestEnd = 2.5

    /// Listens from the ayah of a word on, through the end of the Qur'an.
    func start(at first: Int, text: MushafText) {
        close()
        hold = ReadingHold()
        problem = nil
        guard ReciteModel.saved != nil else { problem = .noModel; return }
        isOpen = true
        let mine = go
        Task {
            guard await AVAudioApplication.requestRecordPermission() else {
                if mine == go { close(); problem = .noMicrophone }
                return
            }
            do {
                try await listen(from: first, text: text, go: mine)
            } catch {
                if mine == go { close(); problem = .other(error.localizedDescription) }
            }
        }
    }

    /// Marks an ayah's first words to begin with, before anything is heard.
    func begin(at first: Int, text: MushafText) {
        // The last is the ayah's sign.
        span = min(3, max(1, text.wordRange(text.verseIndex(forWord: first)).upperBound - 1 - first))
        word = first
    }

    /// Marks the words the user marked themselves.
    func show(_ words: Range<Int>) {
        span = words.count
        word = words.lowerBound
    }

    /// Closes the microphone. The word stays marked.
    func close() {
        go += 1
        walk?.cancel()
        isOpen = false
        session.stop()
    }

    /// Takes the mark away too.
    func forget() {
        close()
        word = nil
        span = 1
        problem = nil
    }

    private func listen(from first: Int, text: MushafText, go mine: Int) async throws {
        let verse = text.verseIndex(forWord: first)
        var surah = text.verseSurah[verse], ayah = text.verseAyah[verse]
        // What was heard last, for a surah that began before the one before it was known to be over.
        var last = Data()
        while mine == go, surah <= 114 {
            let sounds = try await RecitationChecker.surah(surah)
            let starts = sounds.ayat.reduce(into: [0]) { $0.append($0[$0.count - 1] + $1.count) }
            let id = try await RecitationChecker.shared.begin(sounds, from: starts[ayah - 1], keepGoing: true)
            guard mine == go else { return }
            if !session.isActive { try session.start() }
            var waiting: Data? = last.isEmpty ? nil : last, ending: Date?
            while true {
                guard let piece = waiting ?? session.take() else {
                    try? await Task.sleep(for: .milliseconds(50))
                    guard mine == go else { return }
                    continue
                }
                waiting = nil
                last = Data((last + piece).suffix(32_000))
                let answer = try await RecitationChecker.shared.feed(piece, id: id)
                guard mine == go else { return }
                guard let answer else { throw APIError.message("The microphone is in use elsewhere in Daura. Please try again.") }
                let at = min(answer.at, starts[starts.count - 1] - 1)
                // Before the first word is heard, `at` is only where they are expected.
                if answer.done > starts[ayah - 1] || at > starts[ayah - 1] || !answer.words.isEmpty {
                    let place = (starts.firstIndex { $0 > at } ?? starts.count) - 1
                    move(to: at - starts[place], ayah: place + 1, surah: surah, text: text)
                }
                if answer.state == .finished { last = Data(); break }
                if at == starts[starts.count - 1] - 1 {
                    if let ending, Date.now.timeIntervalSince(ending) > Self.longestEnd { break }
                    ending = ending ?? .now
                } else {
                    ending = nil
                }
            }
            surah += 1
            ayah = 1
        }
        if mine == go { close() }
    }

    private func move(to position: Int, ayah: Int, surah: Int, text: MushafText) {
        guard let verse = text.verseIndex(surah: surah, ayah: ayah) else { return }
        let words = text.wordRange(verse)
        // One ayah (37:130) has a word less here; the last is the ayah's sign.
        let new = min(words.lowerBound + position, words.upperBound - 2)
        guard hold.follows(word: new, verse: verse) else { return }
        ReadingAyah.kept = verse
        if span != 1 { span = 1 }
        show(new, first: words.lowerBound)
    }

    /// Fast readers say two or three words between one answer and the next. The mark goes through them all, not over them.
    private func show(_ new: Int, first: Int) {
        walk?.cancel()
        guard new != word else { return }
        guard let from = word, new > from, new - from <= 5, from >= first else { word = new; return }
        walk = Task {
            for next in (from + 1)...new {
                word = next
                if next < new { try? await Task.sleep(for: .milliseconds(240 / (new - from))) }
                if Task.isCancelled { return }
            }
        }
    }
}

extension EnvironmentValues {
    /// The word on the page is one the user reads themselves. It is marked from behind, and the words after it stay as
    /// they are: they are the next to be read.
    @Entry var isReadingAloud = false
    /// How many words are marked from the word being read on.
    @Entry var readingSpan = 1
    /// The rows of Reading Mode, for a text to say there where its words are.
    @Entry var readingRows: ReadingRows?
    /// Where the words of a text begin.
    @Entry var readStarts: [ReadStart] = []
    /// How clearly the mark shows, for it to blink.
    @Entry var readingGlow = 1.0
}

/// The ayah the microphone heard last, by its number in the Qur'an. It says more exactly than the page where reading
/// goes on. Nil once the page was moved in another way.
@MainActor enum ReadingAyah {
    static let key = "reading.ayah"
    static var kept: Int? {
        get { let saved = UserDefaults.standard.integer(forKey: key); return saved > 0 ? saved - 1 : nil }
        set { if newValue != kept { UserDefaults.standard.set(newValue.map { $0 + 1 } ?? 0, forKey: key) } }
    }

    /// The ayah of the words the user marked with a long press, kept in the same way. The app opens there again when it was closed in Reading Mode.
    static let markKey = "reading.mark"
    private static let markWordKey = "reading.markWord", markSpanKey = "reading.markSpan"
    static var marked: Int? {
        let saved = UserDefaults.standard.integer(forKey: markKey)
        return saved > 0 ? saved - 1 : nil
    }

    /// Those words, by their numbers in the Qur'an.
    static func markedWords(in text: MushafText) -> Range<Int>? {
        guard let marked, text.verseFirst.indices.contains(marked) else { return nil }
        let first = UserDefaults.standard.integer(forKey: markWordKey), span = UserDefaults.standard.integer(forKey: markSpanKey)
        let words = text.wordRange(marked)
        return span > 0 && words.contains(first) ? first..<min(first + span, words.upperBound) : words.lowerBound..<words.lowerBound + min(3, max(1, words.count - 1))
    }

    static func mark(_ words: Range<Int>?, in text: MushafText) {
        let defaults = UserDefaults.standard
        defaults.set(words?.lowerBound ?? 0, forKey: markWordKey)
        defaults.set(words?.count ?? 0, forKey: markSpanKey)
        defaults.set(words.map { text.verseIndex(forWord: $0.lowerBound) + 1 } ?? 0, forKey: markKey)
    }

    /// The word that Reading Mode begins at in an ayah: a marked one, or its first.
    static func begin(in verse: Int, text: MushafText) -> Int {
        if marked == verse, !UserDefaults.standard.bool(forKey: ReadingEar.key), let words = markedWords(in: text) { return words.lowerBound }
        return text.verseFirst[verse]
    }
    static let openKey = "reading.open"
    /// Reading Mode is open, or was when the app was closed.
    static var isOpen: Bool {
        get { UserDefaults.standard.bool(forKey: openKey) }
        set { UserDefaults.standard.set(newValue, forKey: openKey) }
    }
}

/// Where the word being read is. A row that draws it puts this at its height.
struct ReadingMark: UIViewRepresentable {
    let ear: ReadingEar

    final class Mark: UIView {
        weak var ear: ReadingEar?
        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window != nil { ear?.mark = self }
        }
    }

    func makeUIView(context: Context) -> Mark {
        let view = Mark()
        view.isUserInteractionEnabled = false
        view.isAccessibilityElement = false
        view.ear = ear
        return view
    }

    func updateUIView(_ view: Mark, context: Context) { if view.window != nil { ear.mark = view } }
}

/// What keeps the page from following the reader, with the way to solve it.
struct ReadingEarHelp: View {
    let problem: ReadingEar.Problem
    let retry: () -> Void
    let turnOff: () -> Void
    private var speech: ReciteModel { .shared }

    var body: some View {
        VStack(spacing: 14) {
            Label("Highlight with mic", systemImage: "mic.fill").font(.headline).foregroundStyle(Palette.ink)
            switch problem {
            case .noModel:
                if let progress = speech.progress {
                    ProgressView(value: progress) {
                        Text("Downloading… \(Int(progress * 100))%").font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
                    }
                    .tint(Palette.green)
                } else {
                    note(speech.error ?? "To follow your reading, Daura needs its speech checker. It is downloaded once, and your voice never leaves your \(Device.name).")
                    main(speech.error == nil ? "Download (41 MB)" : "Try Again") { speech.download() }
                }
            case .noMicrophone:
                note("Microphone access is off. Allow it in Settings, so that Daura can hear where you are.")
                main("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            case .other(let reason):
                note(reason)
                main("Try Again", action: retry)
            }
            Button("Turn Off", action: turnOff).foregroundStyle(Palette.muted)
        }
        .padding(20)
        .frame(maxWidth: 360)
        .background(Palette.card, in: RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.18), radius: 20, y: 6)
        .padding(24)
        .onChange(of: speech.ready) { if speech.ready { retry() } }
    }

    private func note(_ text: String) -> some View {
        Text(text).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
    }

    private func main(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Text(title).font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6) }
            .buttonStyle(.borderedProminent)
            .tint(Palette.green)
    }
}

/// Opens the reader over Today when the app starts, if it was closed in Reading Mode with an ayah marked, or while it followed the user's reading.
@Observable @MainActor final class ReadingAgain {
    static let shared = ReadingAgain()
    var isShown = false

    func start() {
        guard ReadingAyah.isOpen, ReadingAyah.marked != nil || UserDefaults.standard.bool(forKey: ReadingEar.key) else { return }
        var still = Transaction()
        still.disablesAnimations = true
        withTransaction(still) { isShown = true }
    }
}

/// A word of a text, by its place in the ayah from 0, and where its letters begin.
struct ReadStart: Equatable {
    let word: Int, at: Int
}

/// The words that are marked for a finger on one of them: with the next in its line, or else the one before it. `line`: the words there.
func markedPair(_ word: Int, line: [Int], text: MushafText) -> Range<Int> {
    let words = text.wordRange(text.verseIndex(forWord: word))
    // The last is the ayah's sign.
    let word = max(words.lowerBound, min(word, words.upperBound - 2))
    let near = line.filter { $0 >= words.lowerBound && $0 < words.upperBound - 1 }
    if near.contains(word + 1) { return word..<word + 2 }
    if near.contains(word - 1) { return word - 1..<word + 1 }
    return word..<word + 1
}

/// Comes up in the middle of the screen when words were marked: a ring draws itself, then the tick in it, and both fade.
struct RingTick: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var isThere = false
    @State private var isGone = false
    private let size: CGFloat = Device.isPad ? 170 : 132

    private struct Tick: Shape {
        func path(in rect: CGRect) -> Path {
            Path { path in
                path.move(to: CGPoint(x: rect.minX + rect.width * 0.27, y: rect.minY + rect.height * 0.53))
                path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.44, y: rect.minY + rect.height * 0.69))
                path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.74, y: rect.minY + rect.height * 0.34))
            }
        }
    }

    var body: some View {
        let color = scheme == .dark ? Palette.green : Color(red: 0.16, green: 0.55, blue: 0.32)
        ZStack {
            Circle().fill(Palette.canvas.opacity(0.88)).blur(radius: 3)
                .opacity(isThere ? 1 : 0)
                .animation(.easeOut(duration: 0.2), value: isThere)
            Circle().trim(from: 0, to: isThere ? 1 : 0)
                .stroke(color, style: StrokeStyle(lineWidth: size * 0.063, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .padding(size * 0.03)
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.45), value: isThere)
            Tick().trim(from: 0, to: isThere ? 1 : 0)
                .stroke(color, style: StrokeStyle(lineWidth: size * 0.087, lineCap: .round, lineJoin: .round))
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.32).delay(0.36), value: isThere)
        }
        .frame(width: size, height: size)
        .scaleEffect(isGone && !reduceMotion ? 1.06 : 1)
        .opacity(isGone ? 0 : 1)
        .animation(.easeInOut(duration: 0.35), value: isGone)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task {
            isThere = true
            try? await Task.sleep(for: .milliseconds(1350))
            isGone = true
        }
    }
}
