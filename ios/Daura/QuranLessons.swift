import Foundation
import ReciteEngine
import SwiftUI

// Lessons in the Qur'an, for Nazra and Hifz: a parent plans ayat for each day, the child practises them, and
// every attempt is kept with the result of each word. All of it stays on this iPhone or iPad: no account, no server.

/// How long each ayah is, in lines of the 15-line mushaf, so that a day's lesson is about as long as any other.
struct QuranLines: Sendable {
    /// Tenths of a line for each ayah, in the order of the Qur'an.
    let weights: [Int]
    /// The surah of each ayah.
    let surahs: [Int]
    let ayahs: [Int]
    /// The words of each ayah, without its end sign.
    let words: [Int]
    private let starts: [Int]

    private struct Layout: Decodable { let rows: [[Int]] }

    init?(text: MushafText) {
        guard let url = Bundle.main.url(forResource: "mushaf-15", withExtension: "json"), let data = try? Data(contentsOf: url),
              let layout = try? JSONDecoder().decode(Layout.self, from: data) else { return nil }
        var lines = Array(repeating: 0.0, count: text.verseFirst.count)
        for row in layout.rows where row.count >= 6 && row[2] == 0 && row[5] >= row[4] && row[4] > 0 {
            let share = 1 / Double(row[5] - row[4] + 1)
            var verse = text.verseIndex(forWord: row[4])
            for word in row[4]...row[5] {
                while verse + 1 < text.verseFirst.count, text.verseFirst[verse + 1] <= word { verse += 1 }
                lines[verse] += share
            }
        }
        weights = lines.map { max(1, Int(($0 * 10).rounded())) }
        surahs = text.verseSurah
        ayahs = text.verseAyah
        words = text.verseFirst.indices.map { index in
            let end = index + 1 < text.verseFirst.count ? text.verseFirst[index + 1] : text.words.count + 1
            return max(1, end - text.verseFirst[index] - 1)
        }
        var starts = Array(repeating: 0, count: 116)
        for index in stride(from: text.verseSurah.count - 1, through: 0, by: -1) { starts[text.verseSurah[index]] = index }
        self.starts = starts
    }

    var count: Int { weights.count }

    private init(weights: [Int], surahs: [Int], ayahs: [Int], words: [Int]) {
        (self.weights, self.surahs, self.ayahs, self.words) = (weights, surahs, ayahs, words)
        var starts = Array(repeating: 0, count: 116)
        for index in stride(from: surahs.count - 1, through: 0, by: -1) { starts[surahs[index]] = index }
        self.starts = starts
    }

    /// The order of memorising: from An-Nas back to Al-Fatihah, each surah from its first ayah.
    func memorising() -> QuranLines {
        let order = (1...114).reversed().flatMap { surah in surahs.indices.filter { surahs[$0] == surah } }
        return QuranLines(weights: order.map { weights[$0] }, surahs: order.map { surahs[$0] }, ayahs: order.map { ayahs[$0] }, words: order.map { words[$0] })
    }

    /// Where an ayah comes in the Qur'an, counting from 0.
    func place(surah: Int, ayah: Int) -> Int {
        guard (1...114).contains(surah) else { return 0 }
        return min(count - 1, starts[surah] + max(0, ayah - 1))
    }

    func lines(_ range: Range<Int>) -> Double { Double(weights[range].reduce(0, +)) / 10 }

    /// Such as "5 lines"; half lines are shown as they are.
    static func describe(_ lines: Double) -> String {
        let halves = max(0.5, (lines * 2).rounded() / 2)
        return halves == 1 ? "1 line" : "\(halves.formatted(.number.precision(.fractionLength(0...1)))) lines"
    }

    /// About how long practising takes: the reciter reads each ayah, the child repeats it, and it is checked.
    func minutes(_ range: Range<Int>, repeats: Int) -> Int {
        let seconds = range.reduce(0.0) { $0 + (Double(words[$1]) * 3 + 8) * Double(max(1, repeats)) }
        return max(1, Int((seconds / 60).rounded()))
    }
}

/// How one ayah of a lesson went, by the child's best recitation of it.
struct QuranAyahOutcome: Codable, Hashable, Identifiable {
    var ayah: Int
    /// How each word went, in order: `Follower.Level` by name.
    var levels: [String]
    /// The rules of tajweed to polish, by the word's place.
    var tips: [Int: [String]]?
    /// How many times the child recited it.
    var tries: Int
    /// The file of that recitation, in the attempt's folder. nil when none was kept, or it was deleted.
    var recording: String?
    /// The attempt the result and recording are from, where several are put together (`QuranLessonPlan.complete`).
    var attempt: UUID?
    /// When each word begins in the recording, in seconds, where the checker heard it. nil for a word it did not hear.
    var starts: [Double?]?
    /// When its recording begins, in seconds since the reference date: to match it with a camera recording.
    var at: Double?
    var id: Int { ayah }

    var correct: Int { levels.count { $0 == Follower.Level.ok.rawValue || $0 == Follower.Level.tip.rawValue } }
    var isRight: Bool { correct == levels.count && !levels.isEmpty }
}

struct QuranAttempt: Codable, Hashable, Identifiable {
    enum Kind: String, Codable {
        /// The whole lesson.
        case full
        /// Only the ayat that had a mistake last time.
        case missed
    }

    var id = UUID()
    var date = Date()
    var kind = Kind.full
    var seconds: Double
    var ayat: [QuranAyahOutcome]
    /// Whether tajweed tips were asked for.
    var tajweed: Bool?
    /// Recited in one go, as in Hifz: the ayat's recordings are one take cut at the ayat, and follow each other without a gap.
    var flow: Bool?

    /// The words recited right, of all the words.
    var score: Double {
        let words = ayat.reduce(0) { $0 + $1.levels.count }
        return words == 0 ? 0 : Double(ayat.reduce(0) { $0 + $1.correct }) / Double(words)
    }

    var hasRecordings: Bool { ayat.contains { $0.recording != nil } }
}

/// How a lesson is practised.
struct QuranLessonSetup: Codable, Hashable {
    /// How many times each ayah is listened to and recited: 1, 2, 3 or 5.
    var repeats = 1
    /// The score that passes, 0...1.
    var minimum = 0.7
    /// The reciter listened to; Al-Husary's slow recitation for students unless another is chosen.
    var reciter = 12
    /// How fast the reciter plays: 0.5, 0.75 or 1.
    var speed = 1.0
    /// Tajweed is checked as well as the words.
    var tajweed = false
    /// In Hifz, how much of the words is shown before they are recited: 0 hidden, 1 the first word of each ayah, 2 all.
    var shown = 0

    init(repeats: Int = 1, minimum: Double = 0.7, reciter: Int = 12, speed: Double = 1, tajweed: Bool = false, shown: Int = 0) {
        self.shown = shown
        self.repeats = repeats
        self.minimum = minimum
        self.reciter = reciter
        self.speed = speed
        self.tajweed = tajweed
    }

    /// Setups saved before the reciter, speed and mode were part of them still load.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        repeats = try c.decodeIfPresent(Int.self, forKey: .repeats) ?? 1
        minimum = try c.decodeIfPresent(Double.self, forKey: .minimum) ?? 0.7
        reciter = try c.decodeIfPresent(Int.self, forKey: .reciter) ?? 12
        speed = try c.decodeIfPresent(Double.self, forKey: .speed) ?? 1
        tajweed = try c.decodeIfPresent(Bool.self, forKey: .tajweed) ?? false
        shown = try c.decodeIfPresent(Int.self, forKey: .shown) ?? 0
    }

    var summary: String { "\(repeats == 1 ? "1 time" : "\(repeats) times") each ayah · pass at \(QaidaLessonReport.percent(minimum))" }
}

struct QuranLessonPlan: Codable, Hashable, Identifiable {
    var id = UUID()
    var created = Date()
    var practice = QuranPractice.nazra
    /// The child's name, kept with the lesson so its history stays readable if the child is removed from the list.
    var child = ""
    var childID: UUID?
    var surah: Int
    /// The surah's name, kept for lists.
    var surahName: String
    var from: Int
    var to: Int
    /// The lesson's length in lines of the mushaf, as planned.
    var lines: Double?
    var repeats = 1
    var minimum = 0.7
    /// Nil in lessons made before these were part of a lesson.
    var reciter: Int?
    var speed: Double?
    var tajweed: Bool?
    var shown: Int?
    var attempts: [QuranAttempt] = []
    /// The day it is for, at noon; nil for a lesson without a day.
    var due: Date?
    /// Set for one question of a quiz, which is kept as a lesson of its own but is not listed with the lessons.
    var quiz: UUID?
    /// The ayat of a quiz question in Nazra, which need not follow each other.
    var picked: [Int]?
    /// In a Hifz quiz, the ayah that is shown and recited, for the child to go on from.
    var lead: Int?

    var setup: QuranLessonSetup {
        get { QuranLessonSetup(repeats: repeats, minimum: minimum, reciter: reciter ?? 12, speed: speed ?? 1, tajweed: tajweed ?? false, shown: shown ?? 0) }
        set {
            repeats = newValue.repeats
            minimum = newValue.minimum
            reciter = newValue.reciter
            speed = newValue.speed
            tajweed = newValue.tajweed
            shown = newValue.shown
        }
    }

    var ayat: [Int] { picked ?? Array(min(from, to)...max(from, to)) }

    /// Such as "Ayat 1–5".
    var range: String {
        if let picked, picked.count > 1, picked != Array(min(from, to)...max(from, to)) { return "Ayat \(picked.map(String.init).joined(separator: ", "))" }
        return from == to ? "Ayah \(from)" : "Ayat \(min(from, to))–\(max(from, to))"
    }
    /// Such as "Al-Mulk · Ayat 1–5".
    var title: String { "\(surahName) · \(range)" }

    var fullAttempts: [QuranAttempt] { attempts.filter { $0.kind == .full } }

    /// The best result of the whole lesson, with the missed ayat practised after it.
    var best: QuranAttempt? { attempts.map(complete).max { $0.score < $1.score } }

    /// The whole lesson as it stood after an attempt. Practising the missed ayat completes the full attempt before it:
    /// what was right stays, and each ayah keeps its better recitation.
    func complete(_ attempt: QuranAttempt) -> QuranAttempt {
        guard attempt.kind == .missed, let end = attempts.firstIndex(where: { $0.id == attempt.id }),
              let start = attempts[..<end].lastIndex(where: { $0.kind == .full }) else { return attempt }
        var whole = attempt
        whole.ayat = attempts[start].ayat
        for index in whole.ayat.indices { whole.ayat[index].attempt = attempts[start].id }
        for later in attempts[(start + 1)...end] {
            whole.seconds += later.id == attempt.id ? 0 : later.seconds
            for ayah in later.ayat {
                guard let index = whole.ayat.firstIndex(where: { $0.ayah == ayah.ayah }), ayah.correct >= whole.ayat[index].correct else { continue }
                whole.ayat[index] = ayah
                whole.ayat[index].attempt = later.id
            }
        }
        whole.seconds += attempts[start].seconds
        return whole
    }

    /// The rounds of missed ayat practised after a full attempt. They complete it, so they mean nothing without it.
    func rounds(after attempt: QuranAttempt) -> [QuranAttempt] {
        guard attempt.kind == .full, let start = attempts.firstIndex(where: { $0.id == attempt.id }) else { return [] }
        return Array(attempts[(start + 1)...].prefix { $0.kind == .missed })
    }

    var passed: Bool { (best?.score ?? 0) >= minimum - 0.0001 && best != nil }

    /// Whether an attempt's recordings are still one take: recited in one go, with no ayah recited again afterwards.
    func isFlow(_ attempt: QuranAttempt) -> Bool {
        let kept = Set(complete(attempt).ayat.filter { $0.recording != nil }.map { $0.attempt ?? attempt.id })
        guard kept.count == 1, let id = kept.first else { return false }
        return attempts.first { $0.id == id }?.flow == true
    }

    var status: QaidaLessonPlan.Status { passed ? .passed : attempts.isEmpty ? .toDo : .inProgress }

    /// The ayat that still had a mistake after the last attempt, with the missed ones practised after it.
    var missed: [Int] {
        guard let last = attempts.last else { return [] }
        return complete(last).ayat.filter { !$0.isRight }.map(\.ayah)
    }

    private func number(of attempt: QuranAttempt) -> Int {
        let end = attempts.firstIndex { $0.id == attempt.id } ?? 0
        return max(1, attempts.prefix(end + 1).count { $0.kind == .full })
    }

    func title(of attempt: QuranAttempt) -> String {
        "Attempt \(number(of: attempt))\(attempt.kind == .missed ? " + missed ayat" : "")"
    }
}

/// What is kept for each child besides lessons: where they are, and how lessons were planned last.
struct QuranTrack: Codable, Hashable {
    /// Where the child was when the parent set it: the first ayah not read yet.
    var surah: Int?
    var ayah: Int?
    /// When that was set. Lessons made before then do not say where the child is.
    var startSet: Date?
    /// Tenths of a line each day, and the weekdays without a lesson (1 is Sunday).
    var amount: Int?
    var daysOff: Set<Int>?
    var setup: QuranLessonSetup?
}

/// What a child has to do today.
enum QuranToday {
    /// Today's lesson, or the first one still open from a day before.
    case lesson(QuranLessonPlan, late: Int)
    case done(QuranLessonPlan)
    /// Nothing today; the next lesson is on another day.
    case free(next: QuranLessonPlan)
    case nothing
}

/// How a child is doing, over all of their lessons in one practice.
struct QuranProgress {
    /// Ayat of lessons that were passed.
    private(set) var ayat = 0
    private(set) var passed = 0
    /// Seconds practised on each of the last seven days, today last.
    private(set) var week: [(day: Date, seconds: Double)] = []
    /// Days in a row with practice, up to today, or up to yesterday while today has none yet.
    private(set) var streak = 0

    init(_ lessons: [QuranLessonPlan], now: Date = .now, calendar: Calendar = .current) {
        var read: Set<String> = []
        for lesson in lessons where lesson.passed {
            passed += 1
            for ayah in lesson.ayat { read.insert("\(lesson.surah):\(ayah)") }
        }
        ayat = read.count
        let practised = Dictionary(grouping: lessons.flatMap(\.attempts)) { calendar.startOfDay(for: $0.date) }
        let today = calendar.startOfDay(for: now)
        func day(_ back: Int) -> Date { calendar.date(byAdding: .day, value: -back, to: today) ?? today }
        week = (0..<7).reversed().map { back in (day(back), practised[day(back)]?.reduce(0) { $0 + $1.seconds } ?? 0) }
        var back = practised[today] == nil ? 1 : 0
        while practised[day(back)] != nil { streak += 1; back += 1 }
    }
}

/// The lessons, kept in Application Support. The child's recordings are kept beside them and are never backed up.
@Observable @MainActor
final class QuranLessonStore {
    static let shared = QuranLessonStore()

    private(set) var lessons: [QuranLessonPlan] = []
    private(set) var quizzes: [QuranQuiz] = []
    private var tracks: [String: QuranTrack] = [:]
    /// The length of every ayah, once loaded: in the order of the Qur'an, and in the order of memorising.
    private var reading: QuranLines?
    private var memorising: QuranLines?

    /// The ayat in the order a practice goes through them.
    func lines(_ practice: QuranPractice) -> QuranLines? { practice == .hifz ? memorising : reading }

    nonisolated static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("QuranLessons", isDirectory: true)
    private var file: URL { Self.folder.appendingPathComponent("lessons.json") }
    private var tracksFile: URL { Self.folder.appendingPathComponent("tracks.json") }
    private var quizFile: URL { Self.folder.appendingPathComponent("quizzes.json") }
    nonisolated static let recordings = folder.appendingPathComponent("Recordings", isDirectory: true)

    init() {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        if let data = try? Data(contentsOf: tracksFile) { tracks = (try? decoder.decode([String: QuranTrack].self, from: data)) ?? [:] }
        if let data = try? Data(contentsOf: file) { lessons = (try? decoder.decode([QuranLessonPlan].self, from: data)) ?? [] }
        if let data = try? Data(contentsOf: quizFile) { quizzes = (try? decoder.decode([QuranQuiz].self, from: data)) ?? [] }
    }

    /// Loads the Qur'an's text and the length of its ayat, which planning needs.
    func prepare() async {
        guard reading == nil else { return }
        await MushafModel.shared.loadText()
        guard let text = MushafModel.shared.text else { return }
        let made = await Task.detached { QuranLines(text: text).map { ($0, $0.memorising()) } }.value
        (memorising, reading) = (made?.1, made?.0)
    }

    private static func key(_ practice: QuranPractice, _ id: UUID?) -> String { "\(practice.rawValue)-\(id?.uuidString ?? "none")" }

    func track(_ practice: QuranPractice, of id: UUID?) -> QuranTrack { tracks[Self.key(practice, id)] ?? QuranTrack() }

    /// The lessons of one child in one practice.
    func lessons(_ practice: QuranPractice, of id: UUID?) -> [QuranLessonPlan] {
        let known = Set(ChildStore.shared.children.map(\.id))
        // "Myself" also keeps the lessons of a child no longer on the list.
        return lessons.filter { $0.quiz == nil && $0.practice == practice && (id == nil ? !($0.childID.map(known.contains) ?? false) : $0.childID == id) }
    }

    func progress(_ practice: QuranPractice, of id: UUID?) -> QuranProgress { QuranProgress(lessons(practice, of: id)) }

    func lesson(_ id: UUID) -> QuranLessonPlan? { lessons.first { $0.id == id } }

    /// The child's lessons with a day that are not passed yet, earliest first.
    func planned(_ practice: QuranPractice, for id: UUID?) -> [QuranLessonPlan] {
        lessons(practice, of: id).filter { $0.due != nil && !$0.passed }.sorted { $0.due! < $1.due! }
    }

    func today(_ practice: QuranPractice, for id: UUID?, calendar: Calendar = .current) -> QuranToday {
        let planned = planned(practice, for: id), today = calendar.startOfDay(for: .now)
        let open = planned.filter { calendar.startOfDay(for: $0.due!) <= today }
        if let first = open.first { return .lesson(first, late: open.count { !calendar.isDateInToday($0.due!) }) }
        let done = lessons(practice, of: id).last { lesson in
            // In Hifz a lesson learnt before is recited again on later days, which is revision, not today's lesson.
            let counted = practice == .hifz ? lesson.attempts.first { lesson.complete($0).score >= lesson.minimum - 0.0001 } : lesson.attempts.last
            return lesson.due != nil && lesson.passed && (counted.map { calendar.isDateInToday($0.date) } ?? false)
        }
        if let done { return .done(done) }
        return planned.first.map { .free(next: $0) } ?? .nothing
    }

    /// What to go over today in Hifz, besides the new lesson: the last few lessons learnt (sabqi), and one older
    /// one (manzil), which is another each day so that all of them come round.
    func revision(for id: UUID?, calendar: Calendar = .current) -> (recent: [QuranLessonPlan], older: QuranLessonPlan?) {
        // Learnt before today, in the order they were learnt.
        func learnt(_ lesson: QuranLessonPlan) -> Date? { lesson.attempts.first { lesson.complete($0).score >= lesson.minimum - 0.0001 }?.date }
        let known = lessons(.hifz, of: id).compactMap { lesson in learnt(lesson).map { (lesson, $0) } }
            .filter { !calendar.isDateInToday($0.1) }.sorted { $0.1 < $1.1 }.map(\.0)
        let recent = Array(known.suffix(3)), rest = Array(known.dropLast(3))
        let day = calendar.ordinality(of: .day, in: .era, for: .now) ?? 0
        return (recent.reversed(), rest.isEmpty ? nil : rest[day % rest.count])
    }

    /// Whether anything says yet where the child is.
    func isPlaced(_ practice: QuranPractice, _ id: UUID?) -> Bool {
        track(practice, of: id).surah != nil || !lessons(practice, of: id).isEmpty
    }

    /// Where new lessons go on from, as a place in the Qur'an: after the furthest lesson made since the start was set.
    func position(_ practice: QuranPractice, of id: UUID?) -> Int {
        guard let lines = lines(practice) else { return 0 }
        let track = track(practice, of: id)
        let start = track.surah.map { lines.place(surah: $0, ayah: track.ayah ?? 1) } ?? 0
        let last = lessons(practice, of: id)
            .filter { $0.childID == id && $0.created >= track.startSet ?? .distantPast }
            .map { lines.place(surah: $0.surah, ayah: max($0.from, $0.to)) }.max()
        return min(max(start, (last ?? -1) + 1), lines.count - 1)
    }

    /// Sets where the child is today: the first ayah they have not read yet.
    func setStart(_ practice: QuranPractice, surah: Int, ayah: Int, for id: UUID?) {
        guard Family.canPlan else { return }
        tracks[Self.key(practice, id), default: QuranTrack()].surah = surah
        tracks[Self.key(practice, id)]?.ayah = ayah
        tracks[Self.key(practice, id)]?.startSet = Date()
        write()
    }

    /// Adds the lessons of a plan, and remembers how it was made for the next one.
    func assign(_ new: [QuranLessonPlan], practice: QuranPractice, amount: Int, daysOff: Set<Int>, setup: QuranLessonSetup, for id: UUID?) {
        guard Family.canPlan else { return }
        lessons += new
        tracks[Self.key(practice, id), default: QuranTrack()].amount = amount
        tracks[Self.key(practice, id)]?.daysOff = daysOff
        tracks[Self.key(practice, id)]?.setup = setup
        write()
    }

    /// A day off: its lesson and those after it each move on to the next day.
    func takeOff(_ day: Date, _ practice: QuranPractice, for id: UUID?, calendar: Calendar = .current) {
        let moving = planned(practice, for: id).filter { calendar.isDateInToday(day) || calendar.startOfDay(for: $0.due!) >= calendar.startOfDay(for: day) }
        move(moving, after: day, including: false, daysOff: track(practice, of: id).daysOff ?? [])
    }

    /// Behind: the first open lesson moves to today, and the others follow.
    func catchUp(_ practice: QuranPractice, for id: UUID?) {
        move(planned(practice, for: id), after: .now, including: true, daysOff: track(practice, of: id).daysOff ?? [])
    }

    private func move(_ moving: [QuranLessonPlan], after day: Date, including: Bool, daysOff: Set<Int>) {
        guard Family.canPlan else { return }
        let slots = QaidaPlanner.slots(moving.count, after: day, including: including, planned: moving.compactMap(\.due), daysOff: daysOff)
        for (lesson, slot) in zip(moving, slots) {
            guard let index = lessons.firstIndex(where: { $0.id == lesson.id }) else { continue }
            lessons[index].due = QaidaLessonStore.noon(slot)
        }
        write()
    }

    func save(_ lesson: QuranLessonPlan) {
        // The questions of a quiz are made when it is taken, on a child's own device too.
        guard Family.canPlan || lesson.quiz != nil else { return }
        if let index = lessons.firstIndex(where: { $0.id == lesson.id }) { lessons[index] = lesson } else { lessons.append(lesson) }
        write()
    }

    func add(_ attempt: QuranAttempt, to id: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == id }) else { return }
        lessons[index].attempts.append(attempt)
        write()
    }

    func delete(_ id: UUID) {
        guard Family.canPlan, let lesson = lesson(id) else { return }
        for attempt in lesson.attempts { try? FileManager.default.removeItem(at: Self.folder(for: attempt.id)) }
        lessons.removeAll { $0.id == id }
        write()
    }

    /// Deletes an attempt with its results and recordings, and the missed ayat practised to complete it.
    func deleteAttempt(_ attemptID: UUID, in lessonID: UUID) {
        guard Family.canPlan, let index = lessons.firstIndex(where: { $0.id == lessonID }),
              let attempt = lessons[index].attempts.first(where: { $0.id == attemptID }) else { return }
        let gone = Set([attempt.id] + lessons[index].rounds(after: attempt).map(\.id))
        for id in gone { try? FileManager.default.removeItem(at: Self.folder(for: id)) }
        lessons[index].attempts.removeAll { gone.contains($0.id) }
        write()
    }

    // MARK: Quizzes

    func quizzes(_ practice: QuranPractice, of id: UUID?) -> [QuranQuiz] {
        let known = Set(ChildStore.shared.children.map(\.id))
        return quizzes.filter { $0.practice == practice && (id == nil ? !($0.childID.map(known.contains) ?? false) : $0.childID == id) }
    }

    func quiz(_ id: UUID) -> QuranQuiz? { quizzes.first { $0.id == id } }

    func save(_ quiz: QuranQuiz) {
        guard Family.canPlan else { return }
        if let index = quizzes.firstIndex(where: { $0.id == quiz.id }) { quizzes[index] = quiz } else { quizzes.append(quiz) }
        write()
    }

    /// Keeps a quiz that was taken to its end, with the lessons that hold its questions.
    func add(_ take: QuranQuiz.Take, to id: UUID) {
        guard let index = quizzes.firstIndex(where: { $0.id == id }) else { return }
        quizzes[index].takes.append(take)
        write()
    }

    /// Deletes the questions of a quiz, with their results and recordings.
    func deleteQuestions(_ ids: [UUID]) {
        for id in ids {
            for attempt in lesson(id)?.attempts ?? [] { try? FileManager.default.removeItem(at: Self.folder(for: attempt.id)) }
        }
        lessons.removeAll { ids.contains($0.id) }
        write()
    }

    func deleteTake(_ take: UUID, in id: UUID) {
        guard Family.canPlan, let index = quizzes.firstIndex(where: { $0.id == id }), let gone = quizzes[index].takes.first(where: { $0.id == take }) else { return }
        quizzes[index].takes.removeAll { $0.id == take }
        deleteQuestions(gone.parts.map(\.lesson))
    }

    func deleteQuiz(_ id: UUID) {
        guard Family.canPlan, let quiz = quiz(id) else { return }
        quizzes.removeAll { $0.id == id }
        deleteQuestions(quiz.takes.flatMap { $0.parts.map(\.lesson) })
    }

    /// The words recited right of all the words asked. A question left unanswered counts as wrong.
    func score(_ take: QuranQuiz.Take) -> Double {
        let words = take.parts.reduce(0) { $0 + $1.words }
        let right = take.parts.reduce(0) { sum, part in sum + (lesson(part.lesson)?.attempts.last?.ayat.reduce(0) { $0 + $1.correct } ?? 0) }
        return words == 0 ? 0 : min(1, Double(right) / Double(words))
    }

    func best(_ quiz: QuranQuiz) -> Double? { quiz.takes.map(score).max() }
    func passed(_ quiz: QuranQuiz) -> Bool { (best(quiz) ?? -1) >= quiz.minimum - 0.0001 }
    /// How many times it can still be taken. A passed quiz is over.
    func left(_ quiz: QuranQuiz) -> Int { passed(quiz) ? 0 : max(0, 1 + quiz.retries - quiz.takes.count) }

    /// The questions of one quiz, picked at random from what it covers: each a lesson of its own, with its words.
    func questions(for quiz: QuranQuiz) -> [(lesson: QuranLessonPlan, words: Int)] {
        guard let lines = reading, lines.count > 0 else { return [] }
        let low = max(0, min(quiz.from, quiz.to)), high = min(lines.count - 1, max(quiz.from, quiz.to))
        let names = MushafModel.shared.text?.chapters ?? []
        func part(_ places: [Int], lead: Int?) -> (QuranLessonPlan, Int) {
            let surah = lines.surahs[places[0]], ayat = places.map { lines.ayahs[$0] }
            var made = QuranLessonPlan(practice: quiz.practice, child: quiz.child, childID: quiz.childID, surah: surah,
                                       surahName: names.first { $0.id == surah }?.name ?? "Surah \(surah)", from: ayat.min() ?? 1, to: ayat.max() ?? 1)
            made.setup = QuranLessonSetup(repeats: 1, minimum: quiz.minimum, reciter: quiz.reciter, speed: 1, tajweed: quiz.tajweed, shown: 0)
            made.quiz = quiz.id
            made.picked = ayat
            made.lead = lead
            return (made, places.reduce(0) { $0 + lines.words[$1] })
        }
        guard low <= high else { return [] }
        var places = Array(low...high)
        if let also = quiz.also, also.count == 2, also[0] >= 0, also[0] <= also[1], also[1] < lines.count { places += also[0]...also[1] }
        let covered = Set(places)
        // A place is picked at random and the child goes on from there for some ayat in a row, before another place
        // is picked: read from the page in Nazra; in Hifz an ayah is recited to the child, who goes on by heart.
        let hifz = quiz.practice == .hifz, run = max(1, quiz.carry), wanted = max(1, quiz.ask)
        /// The ayat from a place on that one question takes: in Hifz the one recited to the child comes first.
        func free(_ start: Int, _ count: Int, _ used: Set<Int>) -> Bool {
            let end = start + count - 1
            return end < lines.count && lines.surahs[end] == lines.surahs[start] && (start...end).allSatisfy { covered.contains($0) && !used.contains($0) }
        }
        func question(_ start: Int, _ count: Int) -> (QuranLessonPlan, Int) {
            hifz ? part(Array((start + 1)..<(start + count)), lead: lines.ayahs[start]) : part(Array(start..<(start + count)), lead: nil)
        }
        let size = run + (hifz ? 1 : 0)
        // Whole runs that do not overlap, until enough is asked: tried a few times, as a bad first pick can leave no room.
        for _ in 0..<40 {
            var used: Set<Int> = [], starts: [Int] = [], asked = 0
            while asked < wanted, let start = places.filter({ free($0, size, used) }).randomElement() {
                used.formUnion(start..<(start + size))
                starts.append(start)
                asked += run
            }
            if asked >= wanted { return starts.map { question($0, size) } }
        }
        // Too little for that: one question, as long as what is covered allows, so that it does not end in scraps.
        var count = min(wanted + (hifz ? 1 : 0), covered.count)
        while count > (hifz ? 2 : 1), !places.contains(where: { free($0, count, []) }) { count -= 1 }
        guard count >= (hifz ? 2 : 1), let start = places.filter({ free($0, count, []) }).randomElement() else { return [] }
        return [question(start, count)]
    }

    /// The child's lessons follow a new name.
    func renamed(_ child: Child) {
        guard lessons.contains(where: { $0.childID == child.id && $0.child != child.name }) else { return }
        for index in lessons.indices where lessons[index].childID == child.id { lessons[index].child = child.name }
        write()
    }

    /// The place of a child taken off the list goes; the lessons made for them stay, under the same name.
    func removed(_ child: Child) {
        for key in tracks.keys where key.hasSuffix(child.id.uuidString) { tracks[key] = nil }
        write()
    }

    nonisolated static func folder(for attempt: UUID) -> URL { recordings.appendingPathComponent(attempt.uuidString, isDirectory: true) }

    nonisolated static func recordingURL(_ ayah: QuranAyahOutcome, attempt: UUID) -> URL? {
        guard let name = ayah.recording else { return nil }
        let url = folder(for: ayah.attempt ?? attempt).appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// Keeps a recitation of the child, as a WAV file. Returns its file name.
    nonisolated static func keep(_ wave: Data, attempt: UUID, ayah: Int) -> String? {
        let name = String(format: "%03d.wav", ayah)
        do {
            if !FileManager.default.fileExists(atPath: recordings.path) {
                try FileManager.default.createDirectory(at: recordings, withIntermediateDirectories: true)
                // The recordings stay on the device: not in iCloud or computer backups.
                var values = URLResourceValues()
                values.isExcludedFromBackup = true
                var url = recordings
                try url.setResourceValues(values)
            }
            let folder = folder(for: attempt)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try wave.write(to: folder.appendingPathComponent(name), options: .atomic)
            return name
        } catch {
            return nil
        }
    }

    private func write() {
        do {
            try FileManager.default.createDirectory(at: Self.folder, withIntermediateDirectories: true)
            let encoder = JSONEncoder()
            encoder.dateEncodingStrategy = .iso8601
            try encoder.encode(lessons).write(to: file, options: .atomic)
            try encoder.encode(tracks).write(to: tracksFile, options: .atomic)
            try encoder.encode(quizzes).write(to: quizFile, options: .atomic)
        } catch {
            // Kept in memory; the next change tries again.
        }
        FamilySync.shared.changed()
    }
}

// MARK: - Family

extension QuranLessonStore {
    /// Takes in what changed on another device of the family: a parent's lessons on the child's device, the child's
    /// results on the parent's. The recordings made here stay.
    func merge(lessons changed: [QuranLessonPlan], removed: Set<UUID>, attempts added: [(lesson: UUID, attempt: QuranAttempt)],
               removedAttempts: Set<UUID>, tracks changedTracks: [(practice: QuranPractice, child: UUID, track: QuranTrack)]) {
        for id in removed {
            guard let lesson = lesson(id) else { continue }
            for attempt in lesson.attempts { try? FileManager.default.removeItem(at: Self.folder(for: attempt.id)) }
            lessons.removeAll { $0.id == id }
        }
        for var lesson in changed {
            if let index = lessons.firstIndex(where: { $0.id == lesson.id }) {
                lesson.attempts = lessons[index].attempts
                lessons[index] = lesson
            } else {
                lesson.attempts = []
                lessons.append(lesson)
            }
        }
        for (lessonID, attempt) in added {
            guard let index = lessons.firstIndex(where: { $0.id == lessonID }), !lessons[index].attempts.contains(where: { $0.id == attempt.id }) else { continue }
            lessons[index].attempts.append(attempt)
            lessons[index].attempts.sort { $0.date < $1.date }
        }
        if !removedAttempts.isEmpty {
            for index in lessons.indices where lessons[index].attempts.contains(where: { removedAttempts.contains($0.id) }) {
                for attempt in lessons[index].attempts where removedAttempts.contains(attempt.id) {
                    try? FileManager.default.removeItem(at: Self.folder(for: attempt.id))
                }
                lessons[index].attempts.removeAll { removedAttempts.contains($0.id) }
            }
        }
        for changed in changedTracks { tracks[Self.key(changed.practice, changed.child)] = changed.track }
        write()
    }

    /// Whether anything is kept about where a child is, so that an untouched track is not shared.
    func hasTrack(_ practice: QuranPractice, of id: UUID) -> Bool { tracks[Self.key(practice, id)] != nil }
}
