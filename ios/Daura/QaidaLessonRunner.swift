import Foundation
import Observation
import ReciteEngine

/// Practises a Qaida lesson: plays each item, listens to the child, checks the try on the device and scores it.
/// Keeps the child's best try of each item. Pausing (or leaving the app) starts the current item again on resume.
/// Every item done is saved, so that a lesson closed before its end can go on from there later.
@Observable @MainActor
final class QaidaLessonRunner {
    enum Phase: Equatable {
        case ready
        case playing
        case listening
        case checking
        /// How the last try went, shown for a moment.
        case verdict(QaidaItemResult)
        case paused
        case finished
    }

    let lesson: QaidaLessonPlan
    let items: [QaidaMark]
    let kind: QaidaAttempt.Kind

    private(set) var phase = Phase.ready
    /// The item being practised.
    private(set) var index = 0
    /// The try at the current item, from 0.
    private(set) var tryNumber = 0
    private(set) var problem: String?
    private(set) var results: [QaidaItemOutcome] = []
    /// Set once the lesson is done, and saved.
    private(set) var attempt: QaidaAttempt?

    /// Made when first needed: making one sets the audio session, which would turn the microphone off in the runner in use
    /// each time the screen is built again.
    @ObservationIgnored private lazy var player = QaidaPlayer()
    private let listener = QaidaReciteListener()
    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var waiter: CheckedContinuation<Signal, Never>?
    @ObservationIgnored private var target: QaidaMark?
    @ObservationIgnored private let attemptID: UUID
    /// How many items were done when it was opened.
    @ObservationIgnored private let before: Int
    @ObservationIgnored private var since: Date?
    @ObservationIgnored private var elapsed: Double = 0
    /// Changes on every wait, so a late cancellation cannot end a later one.
    @ObservationIgnored private var waitID = 0

    private enum Signal { case done, heard, silent, skipped, failed, cancelled }

    /// Goes on with the lesson's unfinished attempt if there is one, unless it is to start afresh.
    init(lesson: QaidaLessonPlan, kind: QaidaAttempt.Kind = .full, fresh: Bool = false) {
        if !fresh, let unfinished = lesson.unfinished {
            var same = lesson
            same.setup = unfinished.setup
            self.lesson = same
            self.kind = unfinished.kind
            items = unfinished.marks.compactMap(QaidaBook.mark)
            attemptID = unfinished.id
            before = unfinished.items.count
            results = unfinished.items
            index = unfinished.items.count
            elapsed = unfinished.seconds
        } else {
            self.lesson = lesson
            self.kind = kind
            items = kind == .missed ? lesson.missed : lesson.items
            attemptID = UUID()
            before = 0
        }
    }

    /// Whether anything was done since it was opened.
    var hasNew: Bool { results.count > before }
    /// A quick practice is not one of the lessons, and is not kept.
    var canContinueLater: Bool { lesson.quick == nil }
    var isContinued: Bool { before > 0 }

    var current: QaidaMark? { items.indices.contains(index) ? items[index] : nil }

    var running: Bool {
        switch phase {
        case .playing, .listening, .checking, .verdict: true
        default: false
        }
    }

    /// How much of the lesson's recitation has downloaded, the first time it is played.
    var loading: Double? {
        guard player.waiting, let current else { return nil }
        return QaidaAudio.shared.progress[current.video]
    }

    /// Seconds spent so far, without pauses.
    var seconds: Double { elapsed + (since.map { Date().timeIntervalSince($0) } ?? 0) }

    func start() {
        guard task == nil, phase != .finished, !items.isEmpty else { return }
        problem = nil
        tryNumber = 0
        since = Date()
        player.onTime = { [weak self] time in self?.tick(time) }
        player.onError = { [weak self] reason in
            guard let self else { return }
            problem = switch reason {
            case let reason as URLError where reason.code != .badServerResponse:
                "This lesson needs internet the first time it is played. Check your connection and try again."
            case nil: "This recitation could not be played."
            default: "This lesson could not be downloaded. Please try again later."
            }
            wake(.failed)
        }
        task = Task { [weak self] in await self?.run() }
    }

    /// Stops where it is. The current item starts again on resume.
    func pause() {
        guard running || phase == .ready else { return }
        halt()
        phase = .paused
    }

    /// Ends the practice without saving it.
    func stop() {
        halt()
        player.close()
        if phase != .finished { phase = .paused }
    }

    /// Moves on from the current item. Its best try so far counts, or it is skipped.
    func skip() {
        wake(.skipped)
    }

    private func halt() {
        task?.cancel()
        task = nil
        wake(.cancelled)
        listener.stop()
        player.pause()
        if let since { elapsed += Date().timeIntervalSince(since) }
        since = nil
    }

    // MARK: - The lesson

    private func run() async {
        guard await listener.request() else {
            problem = "Allow the microphone in Settings to practise a lesson."
            halt()
            phase = .paused
            return
        }
        while let mark = current {
            guard !Task.isCancelled else { return }
            guard let outcome = await practise(mark) else { return }
            results.append(outcome)
            index += 1
            tryNumber = 0
            save()
        }
        finish()
    }

    /// One item: plays it, listens, checks, and tries again while tries are left and it is not right yet.
    /// nil when stopped or something went wrong.
    private func practise(_ mark: QaidaMark) async -> QaidaItemOutcome? {
        let page = QaidaBook.marks(onPage: mark.page)
        var best: (result: QaidaItemResult, sound: [Float])?
        var recited = 0
        tries: while tryNumber < lesson.tries {
            // The first time it plays as many times as the lesson asks; after a wrong try, once more.
            let plays = tryNumber == 0 ? max(1, lesson.repeats) : 1
            for play in 0..<plays {
                if play > 0, !(await pauseFor(0.6)) { return nil }
                switch await playOnce(mark) {
                case .done: continue
                case .skipped: break tries
                case .failed:
                    halt()
                    phase = .paused
                    return nil
                default: return nil
                }
            }

            // Straight away: children answer the moment the teacher stops.
            let heard = await listen(for: mark)
            let sound = listener.recording
            listener.rest()
            let result: QaidaItemResult
            switch heard {
            case .heard:
                phase = .checking
                let likeness = await QaidaChecker.shared.judge(sound, mark: mark, page: page)
                guard !Task.isCancelled else { return nil }
                recited += 1
                result = switch likeness {
                case .same?: .right
                case .close?: .close
                case .different?, .nothing?: .missed
                // It could not be checked, which is not the child's mistake.
                case nil: .skipped
                }
            case .silent:
                result = .skipped
            case .skipped:
                break tries
            case .failed:
                halt()
                phase = .paused
                return nil
            default:
                return nil
            }
            if best == nil || result.rank >= best!.result.rank {
                best = (result, result == .skipped ? [] : sound)
            }
            phase = .verdict(result)
            tryNumber += 1
            guard await pauseFor(result == .right ? 0.9 : 1.4) else { return nil }
            if result == .right { break }
        }

        let kept = best?.sound ?? []
        let attempt = attemptID, number = index
        var file: String?
        if !kept.isEmpty, lesson.quick == nil {
            file = await Task.detached(priority: .utility) {
                QaidaLessonStore.keep(kept, attempt: attempt, index: number)
            }.value
        }
        return QaidaItemOutcome(mark: mark.id, result: best?.result ?? .skipped, tries: recited, recording: file)
    }

    /// Keeps what is done so far, until the last item.
    private func save() {
        guard canContinueLater, index < items.count else { return }
        let so = QaidaUnfinished(id: attemptID, kind: kind, seconds: seconds, marks: items.map(\.id), items: results, setup: lesson.setup)
        QaidaLessonStore.shared.keep(so, in: lesson.id)
    }

    /// Ends the practice and forgets what was done, in earlier sittings too.
    func discard() {
        stop()
        QaidaLessonStore.shared.discard(attemptID, in: lesson.id)
    }

    private func finish() {
        if let since { elapsed += Date().timeIntervalSince(since) }
        since = nil
        task = nil
        player.close()
        listener.stop()
        let done = QaidaAttempt(id: attemptID, kind: kind, seconds: elapsed, items: results)
        QaidaLessonStore.shared.add(done, to: lesson.id)
        attempt = done
        phase = .finished
    }

    // MARK: - Playing and listening

    private func playOnce(_ mark: QaidaMark) async -> Signal {
        phase = .playing
        target = mark
        player.sharesSession = listener.prepare()
        let signal = await wait {
            player.play(video: mark.video, start: mark.start, rate: lesson.speed.rate, followPage: false)
        }
        target = nil
        player.pause()
        return signal
    }

    private func tick(_ time: Double) {
        guard let target, phase == .playing, time.isFinite, !player.waiting else { return }
        // Right after starting, the player can still report where it was before.
        if player.seeking {
            if time < target.start - 0.35 || time >= target.end { return }
            player.seeking = false
        }
        if time + 0.05 >= target.voiceEnd { wake(.done) }
    }

    private func listen(for mark: QaidaMark) async -> Signal {
        phase = .listening
        return await wait {
            listener.start(length: (mark.end - mark.start) / min(1, lesson.speed.rate), onHeard: { [weak self] in
                self?.wake(.heard)
            }, onSilent: { [weak self] in
                self?.wake(.silent)
            }, onError: { [weak self] message in
                self?.problem = message
                self?.wake(.failed)
            })
        }
    }

    /// Waits for `wake`, or for the practice to stop.
    private func wait(_ begin: () -> Void) async -> Signal {
        waitID += 1
        let id = waitID
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                waiter = continuation
                begin()
            }
        } onCancel: {
            Task { @MainActor [weak self] in
                guard let self, waitID == id else { return }
                wake(.cancelled)
            }
        }
    }

    private func wake(_ signal: Signal) {
        let waiting = waiter
        waiter = nil
        waiting?.resume(returning: signal)
    }

    /// false when stopped meanwhile.
    private func pauseFor(_ seconds: Double) async -> Bool {
        try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
        return !Task.isCancelled
    }
}
