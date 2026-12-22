import Foundation
import SwiftUI

// Qaida lessons: a parent makes a lesson from one letter or line of the Qaida to another, the child practises it,
// and every attempt is kept with a score for each item. All of it stays on this iPhone or iPad: no account, no server.

/// The Qaida's letters and lines, in the order of the book.
enum QaidaBook {
    static let marks: [QaidaMark] = Bundle.main.decode("qaida-marks.json")

    /// The book's own 27 lessons.
    static let lessons: [QaidaLesson] = [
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

    /// What can be practised in each of the book's lessons, by its number. Lessons can share a page, so this goes by
    /// recording ("lesson-15-qamari-and-shamsi").
    static let items: [Int: [QaidaMark]] = Dictionary(grouping: marks.filter(practisable)) { number(of: $0) }

    /// Whether practice can show that a book lesson is learnt. A few are mostly long lines the checker cannot compare;
    /// a parent marks those complete.
    static func checkable(_ number: Int) -> Bool { (items[number]?.count ?? 0) * 2 >= sizes[number] ?? 0 }
    private static let sizes: [Int: Int] = Dictionary(marks.filter { $0.recite != false }.map { (number(of: $0), 1) }, uniquingKeysWith: +)

    /// Everything that can be practised, in the order of the book.
    static let all: [QaidaMark] = marks.filter(practisable)
    static let numbers: [Int] = all.map(number)
    /// A phrase takes about as long as three words.
    static let weights: [Int] = all.map { isPhrase($0) ? 3 : 1 }
    static let place: [String: Int] = Dictionary(all.enumerated().map { ($1.id, $0) }, uniquingKeysWith: { first, _ in first })

    static func isPhrase(_ mark: QaidaMark) -> Bool { mark.end - mark.start >= 8 }

    /// Such as "8 words · 2 phrases".
    static func describe(_ marks: [QaidaMark]) -> String {
        let phrases = marks.count(where: isPhrase), letters = marks.count { number(of: $0) == 1 }
        let words = marks.count - phrases - letters
        return [(letters, "letter"), (words, "word"), (phrases, "phrase")]
            .filter { $0.0 > 0 }
            .map { "\($0.0) \($0.1)\($0.0 == 1 ? "" : "s")" }
            .joined(separator: " · ")
    }

    /// About how long practising takes: each item plays, the child recites it, and it is checked.
    static func minutes(_ marks: [QaidaMark], repeats: Int = 1) -> Int {
        max(1, Int((marks.reduce(0) { $0 + ($1.end - $1.start) * (Double(repeats) + 1.5) + 6 } / 60).rounded()))
    }

    static func number(of mark: QaidaMark) -> Int { Int(mark.video.split(separator: "-").dropFirst().first ?? "") ?? 0 }

    /// The place of each mark in the book.
    static let order: [String: Int] = Dictionary(marks.enumerated().map { ($1.id, $0) }, uniquingKeysWith: { first, _ in first })

    static func mark(_ id: String) -> QaidaMark? { order[id].map { marks[$0] } }

    static func marks(onPage page: Int) -> [QaidaMark] { marks.filter { $0.page == page } }

    /// Where a mark comes in `all`. For one that cannot be practised, the next that can.
    static func place(of id: String) -> Int? {
        if let known = place[id] { return known }
        guard let at = order[id] else { return nil }
        return all.firstIndex { order[$0.id]! >= at } ?? all.count - 1
    }

    /// The marks a lesson can hold: a letter or a line short enough to recite and check. Not titles such as "Bismillah",
    /// not the Urdu explanations, and not the long lines of the last lessons, which the checker cannot compare.
    static func practisable(_ mark: QaidaMark) -> Bool {
        guard mark.recite != false, mark.end - mark.start < 30 else { return false }
        return isArabic(mark.label) || isPart(mark.label)
    }

    static func practisable(onPage page: Int) -> [QaidaMark] { marks(onPage: page).filter(practisable) }

    /// The pages that have something to practise.
    static let pages: [Int] = Array(Set(marks.filter(practisable).map(\.page))).sorted()

    /// Every practisable mark from one to the other, both included, in the order of the book.
    static func range(from: String, to: String) -> [QaidaMark] {
        guard let first = order[from], let last = order[to] else { return [] }
        let (low, high) = first <= last ? (first, last) : (last, first)
        return marks[low...high].filter(practisable)
    }

    static func isArabic(_ text: String) -> Bool {
        text.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) }
    }

    /// Only Arabic: a single letter or a short word, shown as text. Others are shown as a crop of the page.
    static func isLetter(_ text: String) -> Bool {
        text.unicodeScalars.allSatisfy { (0x0600...0x06FF).contains($0.value) || $0.properties.isWhitespace }
    }

    private static func isPart(_ label: String) -> Bool { label.lowercased().hasPrefix("lesson ") && label.contains("part") }

    /// How a mark is named in lists: the letter itself on the first pages, "Word 13" later on.
    static func title(_ mark: QaidaMark) -> String {
        if isLetter(mark.label) { return mark.label }
        if mark.label.lowercased().hasPrefix("joined shapes of "), let letter = mark.label.split(separator: " ").last {
            return "Joined \(letter)"
        }
        if let part = mark.label.split(separator: " ").last, let number = Int(part) { return "\(isPhrase(mark) ? "Phrase" : "Word") \(number)" }
        return mark.label
    }

    /// Such as "Page 3, Word 4".
    static func placeName(_ mark: QaidaMark) -> String {
        "Page \(mark.page), \(isLetter(mark.label) ? "letter \(mark.label)" : title(mark))"
    }
}

/// How one item of a lesson went.
enum QaidaItemResult: String, Codable {
    case right, close, missed, skipped

    /// Green 1, brown ½, red or skipped 0.
    var points: Double {
        switch self {
        case .right: 1
        case .close: 0.5
        case .missed, .skipped: 0
        }
    }

    var color: Color {
        switch self {
        case .right: Palette.green
        case .close: Palette.goldDeep
        case .missed: .red
        case .skipped: Color(uiColor: .systemGray)
        }
    }

    var label: String {
        switch self {
        case .right: "Correct"
        case .close: "Nearly"
        case .missed: "Listen again"
        case .skipped: "Skipped"
        }
    }

    var symbol: String {
        switch self {
        case .right: "checkmark.circle.fill"
        case .close: "hand.thumbsup.fill"
        case .missed: "ear.fill"
        case .skipped: "forward.fill"
        }
    }

    /// Better results first, for keeping the best try.
    var rank: Int {
        switch self {
        case .right: 3
        case .close: 2
        case .missed: 1
        case .skipped: 0
        }
    }

    init(_ verdict: QaidaVerdict) {
        switch verdict {
        case .right, .heard: self = .right
        case .close: self = .close
        case .different: self = .missed
        }
    }
}

struct QaidaItemOutcome: Codable, Hashable, Identifiable {
    var mark: String
    var result: QaidaItemResult
    /// How many times the child recited it.
    var tries: Int
    /// The file of the child's best try, in the attempt's folder. nil when none was kept, or it was deleted.
    var recording: String?
    /// The attempt the result and recording are from, where several are put together (`QaidaLessonPlan.complete`).
    var attempt: UUID?
    /// The camera clip of the same try, in the attempt's folder, where the lesson was filmed.
    var clip: String?
    /// Where in the clip the recording starts, in seconds.
    var clipStart: Double?
    var id: String { mark }
}

struct QaidaAttempt: Codable, Hashable, Identifiable {
    enum Kind: String, Codable {
        /// The whole lesson.
        case full
        /// Only the items that were red or brown last time.
        case missed
    }

    var id = UUID()
    var date = Date()
    var kind = Kind.full
    var seconds: Double
    var items: [QaidaItemOutcome]

    var score: Double {
        guard !items.isEmpty else { return 0 }
        return items.reduce(0) { $0 + $1.result.points } / Double(items.count)
    }

    var hasRecordings: Bool { items.contains { $0.recording != nil } }
    var hasClips: Bool { items.contains { $0.clip != nil && $0.recording != nil } }

    func count(_ result: QaidaItemResult) -> Int { items.filter { $0.result == result }.count }
}

/// A lesson closed before its end, to go on with later. It becomes an attempt once every item is done.
struct QaidaUnfinished: Codable, Hashable {
    /// The attempt it becomes, whose folder has the recordings so far.
    var id: UUID
    var kind: QaidaAttempt.Kind
    /// When the child last practised it.
    var date = Date()
    var seconds: Double
    /// Every item of the attempt, in order.
    var marks: [String]
    /// Those done so far, from the first.
    var items: [QaidaItemOutcome]
    /// How the lesson was set up when it began, which it keeps.
    var setup: QaidaLessonSetup

    /// It is kept for a week after it was last practised.
    static let kept: TimeInterval = 7 * 24 * 60 * 60
    var expires: Date { date.addingTimeInterval(Self.kept) }

    /// Whether it can still be gone on with.
    var isOpen: Bool { !items.isEmpty && items.count < marks.count && expires > .now && marks.allSatisfy { QaidaBook.mark($0) != nil } }

    /// Such as "4 of 10 done".
    var progress: String { "\(items.count) of \(marks.count) done" }
}

/// A quiz: items picked at random from its range, asked once each without the teacher reciting first.
struct QaidaQuiz: Codable, Hashable {
    /// How many items are asked at least.
    var ask = 10
    /// How many more times it may be taken after a quiz that did not pass, 1...3.
    var retries = 2
    /// Whether the child has to be filmed on the front camera.
    var camera = true
}

/// How a lesson is practised. The defaults apply to every lesson that has no setup of its own.
struct QaidaLessonSetup: Codable, Hashable {
    /// How many times each item plays before the child recites, 1...3.
    var repeats = 1
    /// How many times the child may recite each item, 1...3.
    var tries = 2
    /// The score that passes, 0...1.
    var minimum = 0.7
    var speed = QaidaLessonPlan.Speed.normal
    /// Whether the child is filmed on the front camera while reciting. nil is off, as before there was a choice.
    var camera: Bool?

    var summary: String {
        "Plays \(repeats)× · \(tries) \(tries == 1 ? "try" : "tries") · pass at \(QaidaLessonReport.percent(minimum))\(speed == .slower ? " · slower" : "")\(camera == true ? " · camera" : "")"
    }
}

/// The tabs of a lesson history. A lesson not passed is due once its day is over, started or not; until then,
/// and without a day, it is still to do.
enum LessonHistoryTab: String, CaseIterable {
    case toDo, due, passed

    var title: String { self == .toDo ? "To do" : self == .due ? "Due" : "Passed" }

    init(passed: Bool, due: Date?) {
        let late = due.map { Calendar.current.startOfDay(for: $0) < Calendar.current.startOfDay(for: .now) } ?? false
        self = passed ? .passed : late ? .due : .toDo
    }

    /// Whether a lesson with this day belongs in the history yet: today's and earlier ones do, later ones are "Coming up".
    static func reached(_ due: Date?) -> Bool {
        due.map { Calendar.current.startOfDay(for: $0) <= Calendar.current.startOfDay(for: .now) } ?? true
    }
}

struct QaidaLessonPlan: Codable, Hashable, Identifiable {
    enum Speed: String, Codable, CaseIterable {
        case normal, slower
        var rate: Double { self == .normal ? 1 : 0.75 }
        var title: String { self == .normal ? "Normal" : "Slower" }
    }

    enum Status: String, CaseIterable {
        case toDo, inProgress, passed
        var title: String {
            switch self {
            case .toDo: "To do"
            case .inProgress: "In progress"
            case .passed: "Passed"
            }
        }
    }

    var id = UUID()
    var created = Date()
    /// The child's name, kept with the lesson so its history stays readable if the child is removed from the list.
    var child = ""
    var childID: UUID?
    var from: String
    var to: String
    /// How many times each item plays before the child recites, 1...3.
    var repeats = 1
    /// How many times the child may recite each item, 1...3.
    var tries = 2
    /// The score that passes, 0...1.
    var minimum = 0.7
    var speed = Speed.normal
    /// Whether the child is filmed while reciting.
    var camera: Bool?
    var attempts: [QaidaAttempt] = []
    /// The attempt not finished yet, as it is stored. Use `unfinished`, which leaves out one that has expired.
    var started: QaidaUnfinished?
    /// Set for a quick practice, which is not one of the parent's lessons: what it is called.
    var quick: String?
    /// The items of a quick practice, which need not follow each other in the book.
    var chosen: [String]?
    /// The day it is for, at noon; nil for a lesson without a day.
    var due: Date?
    /// Whether the lesson has a setup of its own. false follows the defaults until it is practised; nil is a lesson
    /// made before there were defaults, which keeps its own.
    var own: Bool?
    /// Set for a quiz. Its `from` and `to` are what it asks from, and its day is when it is due.
    var quiz: QaidaQuiz?

    var isQuiz: Bool { quiz != nil }
    /// How many times a quiz can still be taken. A passed quiz is over.
    var quizLeft: Int { quiz.map { passed ? 0 : max(0, 1 + $0.retries - fullAttempts.count) } ?? 0 }
    /// Whether it can be practised now: a lesson always, a quiz while it has a turn left or one to go on with.
    var canStart: Bool { quiz == nil || quizLeft > 0 || unfinished != nil }
    /// The items of one quiz: picked at random from the range, each once.
    func quizItems() -> [QaidaMark] {
        let all = items
        return Array(all.shuffled().prefix(max(1, min(quiz?.ask ?? all.count, all.count))))
    }
    /// Such as "Asks 10 at random · pass at 70% · 2 retries · camera".
    var quizSummary: String {
        guard let quiz else { return setup.summary }
        return "Asks \(min(quiz.ask, items.count)) at random · pass at \(QaidaLessonReport.percent(minimum)) · \(quiz.retries) \(quiz.retries == 1 ? "retry" : "retries")\(quiz.camera ? " · camera" : "")"
    }

    var setup: QaidaLessonSetup {
        get { QaidaLessonSetup(repeats: repeats, tries: tries, minimum: minimum, speed: speed, camera: camera) }
        set {
            camera = newValue.camera
            repeats = newValue.repeats
            tries = newValue.tries
            minimum = newValue.minimum
            speed = newValue.speed
        }
    }

    var items: [QaidaMark] { chosen.map { $0.compactMap(QaidaBook.mark) } ?? QaidaBook.range(from: from, to: to) }

    /// The attempt to go on with, if one was closed before its end in the last week.
    var unfinished: QaidaUnfinished? { started.flatMap { $0.isOpen ? $0 : nil } }

    var fullAttempts: [QaidaAttempt] { attempts.filter { $0.kind == .full } }

    /// The best result of the whole lesson, with the missed ones practised after it.
    var best: QaidaAttempt? { attempts.map(complete).max { $0.score < $1.score } }

    /// The whole lesson as it stood after an attempt. Practising the missed ones completes the full attempt before it:
    /// what was right stays, and each item keeps its better result, with the recording of it.
    func complete(_ attempt: QaidaAttempt) -> QaidaAttempt {
        guard attempt.kind == .missed, let end = attempts.firstIndex(where: { $0.id == attempt.id }),
              let start = attempts[..<end].lastIndex(where: { $0.kind == .full }) else { return attempt }
        var whole = attempt
        whole.items = attempts[start].items
        for index in whole.items.indices { whole.items[index].attempt = attempts[start].id }
        for later in attempts[(start + 1)...end] {
            whole.seconds += later.id == attempt.id ? 0 : later.seconds
            for item in later.items {
                guard let index = whole.items.firstIndex(where: { $0.mark == item.mark }) else { continue }
                let old = whole.items[index]
                // As good as before: the later one, unless only the earlier has a recording.
                guard item.result.rank > old.result.rank
                        || item.result.rank == old.result.rank && (item.recording != nil || old.recording == nil) else { continue }
                whole.items[index] = item
                whole.items[index].attempt = later.id
            }
        }
        whole.seconds += attempts[start].seconds
        return whole
    }

    /// The rounds of missed ones practised after a full attempt. They complete it, so they mean nothing without it.
    func rounds(after attempt: QaidaAttempt) -> [QaidaAttempt] {
        guard attempt.kind == .full, let start = attempts.firstIndex(where: { $0.id == attempt.id }) else { return [] }
        return Array(attempts[(start + 1)...].prefix { $0.kind == .missed })
    }

    var passed: Bool { (best?.score ?? 0) >= minimum - 0.0001 }

    var status: Status { passed ? .passed : attempts.isEmpty && unfinished == nil ? .toDo : .inProgress }

    /// The red and brown items of the last attempt that included them, in the order of the lesson.
    var missed: [QaidaMark] {
        var latest: [String: QaidaItemResult] = [:]
        for attempt in attempts.reversed() {
            for item in attempt.items where latest[item.mark] == nil { latest[item.mark] = item.result }
            if attempt.kind == .full { break }
        }
        return items.filter { mark in latest[mark.id].map { $0 != .right } ?? false }
    }

    /// The letters to work on next: the lowest average over every attempt, weakest first.
    var weakest: [QaidaMark] {
        var points: [String: (total: Double, count: Double)] = [:]
        for attempt in attempts {
            for item in attempt.items {
                let old = points[item.mark] ?? (0, 0)
                points[item.mark] = (old.total + item.result.points, old.count + 1)
            }
        }
        return items
            .compactMap { mark -> (QaidaMark, Double)? in
                guard let value = points[mark.id], value.count > 0 else { return nil }
                let average = value.total / value.count
                return average < 0.999 ? (mark, average) : nil
            }
            .sorted { $0.1 < $1.1 }
            .prefix(8)
            .map(\.0)
    }

    /// Such as "Pages 5–6 · 10 words".
    var range: String {
        let items = items, pages = items.map(\.page)
        guard let first = pages.min(), let last = pages.max() else { return "" }
        return "\(first == last ? "Page \(first)" : "Pages \(first)–\(last)") · \(QaidaBook.describe(items))"
    }

    /// The child's name, or else what the lesson is about.
    var name: String {
        if let quick { return quick }
        let child = child.trimmingCharacters(in: .whitespaces)
        return child.isEmpty ? topic : child
    }

    /// The book lesson it starts in, such as "Joined letters".
    var topic: String {
        quick ?? (isQuiz ? "Quiz · " : "") + (bookLesson?.english ?? "Lesson")
    }

    /// The same in Arabic, such as "الحروف المركبة".
    var arabic: String? { bookLesson?.arabic }

    private var bookLesson: QaidaLesson? {
        let number = QaidaBook.mark(from).map(QaidaBook.number)
        return QaidaBook.lessons.first { $0.number == number }
    }

    /// The number of a full attempt, or of the one whose missed items were practised, counting from 1.
    private func number(of attempt: QaidaAttempt) -> Int {
        let end = attempts.firstIndex { $0.id == attempt.id } ?? 0
        return max(1, attempts.prefix(end + 1).count { $0.kind == .full })
    }

    func title(of attempt: QaidaAttempt) -> String {
        "\(isQuiz ? "Quiz" : "Attempt") \(number(of: attempt))\(attempt.kind == .missed ? " + missed ones" : "")"
    }
}

/// What is kept for each child besides lessons: the page they are on, and the book lessons a parent marked complete.
struct QaidaTrack: Codable, Hashable {
    var page: Int?
    var marked: [Int: Date] = [:]
    /// Where the child was when the parent set it: the first item not learnt yet. Everything before it counts as known.
    var start: String?
    /// When that was set. Lessons made before then do not say where the child is.
    var startSet: Date?
    /// How much goes on each day, and the weekdays without a lesson (1 is Sunday), as planned last.
    var amount: Int?
    var daysOff: Set<Int>?
}

/// What a child has to do today.
enum QaidaToday {
    /// Today's lesson, or the first one still open from a day before.
    case lesson(QaidaLessonPlan, late: Int)
    case done(QaidaLessonPlan)
    /// Nothing today; the next lesson is on another day.
    case free(next: QaidaLessonPlan)
    case nothing
}

/// How far a child has come through the book, over all of their lessons and quick practices.
struct QaidaProgress {
    /// Items recited right at least once.
    private(set) var learnt: Set<String> = []
    /// Items that were red or brown the last time, latest first.
    private(set) var weak: [QaidaMark] = []
    /// Seconds practised on each of the last seven days, today last.
    private(set) var week: [(day: Date, seconds: Double)] = []
    /// Days in a row with practice, up to today, or up to yesterday while today has none yet.
    private(set) var streak = 0
    /// The book lessons completed, and when: enough of it recited right, or marked by a parent.
    private(set) var completed: [Int: Date] = [:]
    /// The book lessons the child already knew when they started here.
    private(set) var known: Set<Int> = []
    /// The place in the book the child started from.
    private var startsAt = 0
    private(set) var started: Date?
    private(set) var days = 0
    private(set) var seconds = 0.0

    /// The part of a book lesson that has to be recited right to complete it.
    static let enough = 0.8

    init(_ lessons: [QaidaLessonPlan], track: QaidaTrack, now: Date = .now, calendar: Calendar = .current) {
        // A practice in which nothing was recited does not count.
        let attempts = lessons.flatMap(\.attempts)
            .filter { $0.items.contains { $0.result != .skipped } }
            .sorted { $0.date < $1.date }
        startsAt = track.start.flatMap { QaidaBook.order[$0] } ?? 0
        var counts: [Int: Int] = [:]
        if startsAt > 0 {
            for (number, marks) in Dictionary(grouping: QaidaBook.marks, by: QaidaBook.number) {
                let items = QaidaBook.items[number] ?? []
                counts[number] = items.count { isBeforeStart($0.id) }
                // Some lessons have nothing to practise, only explanations or long lines.
                if (items.isEmpty ? marks : items).allSatisfy({ isBeforeStart($0.id) }) { known.insert(number) }
            }
        }
        for attempt in attempts {
            for item in attempt.items where item.result == .right && learnt.insert(item.mark).inserted && !isBeforeStart(item.mark) {
                guard let number = QaidaBook.mark(item.mark).map(QaidaBook.number) else { continue }
                counts[number, default: 0] += 1
                if completed[number] == nil, !known.contains(number), QaidaBook.checkable(number),
                   Double(counts[number]!) >= Double(QaidaBook.items[number]?.count ?? 0) * Self.enough {
                    completed[number] = attempt.date
                }
            }
        }
        for (number, date) in track.marked where !known.contains(number) { completed[number] = min(date, completed[number] ?? date) }

        var latest: Set<String> = []
        for item in attempts.reversed().flatMap(\.items) where item.result != .skipped {
            guard latest.insert(item.mark).inserted, item.result != .right, let mark = QaidaBook.mark(item.mark) else { continue }
            weak.append(mark)
        }

        let practised = Dictionary(grouping: attempts) { calendar.startOfDay(for: $0.date) }
        started = attempts.first?.date
        days = practised.count
        seconds = attempts.reduce(0) { $0 + $1.seconds }
        let today = calendar.startOfDay(for: now)
        func day(_ back: Int) -> Date { calendar.date(byAdding: .day, value: -back, to: today) ?? today }
        week = (0..<7).reversed().map { back in (day(back), practised[day(back)]?.reduce(0) { $0 + $1.seconds } ?? 0) }
        var back = practised[today] == nil ? 1 : 0
        while practised[day(back)] != nil { streak += 1; back += 1 }
    }

    private func isBeforeStart(_ id: String) -> Bool { (QaidaBook.order[id] ?? 0) < startsAt }
    func isLearnt(_ id: String) -> Bool { learnt.contains(id) || isBeforeStart(id) }
    func learnt(in marks: [QaidaMark]) -> Int { marks.count { isLearnt($0.id) } }

    /// Whether a book lesson is behind the child: completed here, or known before.
    func isDone(_ number: Int) -> Bool { completed[number] != nil || known.contains(number) }
    var doneCount: Int { completed.count + known.count }

    /// The book lesson the child is on: the first not completed. nil once the whole book is.
    var current: QaidaLesson? { QaidaBook.lessons.first { !isDone($0.number) } }

    /// The next few items from this page on that are not learnt yet; the page itself once everything after it is.
    func next(from page: Int, count: Int = 10) -> [QaidaMark] {
        let ahead = QaidaBook.marks.filter { $0.page >= page && QaidaBook.practisable($0) && !isLearnt($0.id) }
        return Array((ahead.isEmpty ? QaidaBook.practisable(onPage: page) : ahead).prefix(count))
    }

    /// The next few items of one book lesson, those not learnt yet first.
    func next(in lesson: QaidaLesson, count: Int = 10) -> [QaidaMark] {
        let items = QaidaBook.items[lesson.number] ?? []
        let ahead = items.filter { !isLearnt($0.id) }
        return Array((ahead.isEmpty ? items : ahead).prefix(count))
    }
}

/// The lessons, kept in Application Support. The child's recordings are kept beside them and are never backed up.
@Observable @MainActor
final class QaidaLessonStore {
    static let shared = QaidaLessonStore()

    private(set) var lessons: [QaidaLessonPlan] = []
    private var tracks: [String: QaidaTrack] = [:]

    nonisolated static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("QaidaLessons", isDirectory: true)
    private var file: URL { Self.folder.appendingPathComponent("lessons.json") }
    private var tracksFile: URL { Self.folder.appendingPathComponent("tracks.json") }
    nonisolated static let recordings = folder.appendingPathComponent("Recordings", isDirectory: true)

    init() {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        if let data = try? Data(contentsOf: tracksFile) {
            tracks = (try? decoder.decode([String: QaidaTrack].self, from: data)) ?? [:]
        }
        if let data = try? Data(contentsOf: file) {
            lessons = (try? decoder.decode([QaidaLessonPlan].self, from: data)) ?? []
        }
        if !ChildStore.shared.isKept { addChildrenFromLessons() }
        removeExpired()
    }

    /// Unfinished attempts go a week after they were last practised, with their recordings.
    private func removeExpired() {
        let expired = lessons.indices.filter { lessons[$0].started != nil && lessons[$0].unfinished == nil }
        guard !expired.isEmpty else { return }
        for index in expired { removeStarted(at: index) }
        write()
    }

    private func removeStarted(at index: Int) {
        guard let started = lessons[index].started else { return }
        try? FileManager.default.removeItem(at: Self.folder(for: started.id))
        lessons[index].started = nil
    }

    /// Lessons used to hold only a typed name. Once, make a child of each.
    private func addChildrenFromLessons() {
        for index in lessons.indices {
            let name = lessons[index].child.trimmingCharacters(in: .whitespaces)
            guard !name.isEmpty else { continue }
            let known = children.first { $0.name.localizedCaseInsensitiveCompare(name) == .orderedSame }
            let child = known ?? Child(name: name)
            if known == nil { ChildStore.shared.add(child) }
            lessons[index].childID = child.id
        }
        if !children.isEmpty { write() }
    }

    private var children: [Child] { ChildStore.shared.children }
    /// The child whose track is shown; nil for lessons without one.
    private var child: Child? { ChildStore.shared.child }

    /// The child's lessons follow a new name.
    func renamed(_ child: Child) {
        guard lessons.contains(where: { $0.childID == child.id && $0.child != child.name }) else { return }
        for index in lessons.indices where lessons[index].childID == child.id { lessons[index].child = child.name }
        write()
    }

    /// The track of a child taken off the list goes; the lessons made for them stay, under the same name.
    func removed(_ child: Child) {
        lessons.removeAll { $0.childID == child.id && $0.quick != nil }
        tracks[child.id.uuidString] = nil
        write()
    }

    /// Lessons without a child, or of one no longer on the list.
    var others: [QaidaLessonPlan] {
        let known = Set(ChildStore.shared.all.map(\.id))
        return lessons.filter { $0.quick == nil && !($0.childID.map(known.contains) ?? false) }
    }

    /// The lessons a parent made for the child shown, without the quick practices.
    var made: [QaidaLessonPlan] { child == nil ? others : lessons.filter { $0.quick == nil && $0.childID == child?.id } }

    var progress: QaidaProgress { progress(of: child) }

    func progress(of child: Child?) -> QaidaProgress {
        QaidaProgress(lessons.filter { $0.childID == child?.id }, track: tracks[child?.id.uuidString ?? "none"] ?? QaidaTrack())
    }

    var track: QaidaTrack { tracks[trackKey] ?? QaidaTrack() }
    private var trackKey: String { child?.id.uuidString ?? "none" }

    // MARK: The plan

    /// How lessons are practised unless one has a setup of its own.
    var defaults: QaidaLessonSetup = UserDefaults.standard.data(forKey: "qaida-setup")
        .flatMap { try? JSONDecoder().decode(QaidaLessonSetup.self, from: $0) } ?? QaidaLessonSetup() {
        didSet {
            guard defaults != oldValue else { return }
            UserDefaults.standard.set(try? JSONEncoder().encode(defaults), forKey: "qaida-setup")
            for index in lessons.indices where lessons[index].own == false && lessons[index].attempts.isEmpty && lessons[index].unfinished == nil { lessons[index].setup = defaults }
            write()
        }
    }

    func track(of id: UUID?) -> QaidaTrack { tracks[id?.uuidString ?? "none"] ?? QaidaTrack() }

    /// Sets where the child is today: the first item they have not learnt yet.
    func setStart(_ mark: String, for id: UUID?) {
        guard Family.canPlan else { return }
        tracks[id?.uuidString ?? "none", default: QaidaTrack()].start = mark
        tracks[id?.uuidString ?? "none"]?.startSet = Date()
        tracks[id?.uuidString ?? "none"]?.page = QaidaBook.mark(mark)?.page
        write()
    }

    /// The child's lessons with a day that are not passed yet, earliest first.
    func planned(for id: UUID?) -> [QaidaLessonPlan] {
        lessons.filter { $0.quick == nil && !$0.isQuiz && $0.childID == id && $0.due != nil && !$0.passed }.sorted { $0.due! < $1.due! }
    }

    func today(for id: UUID?, calendar: Calendar = .current) -> QaidaToday {
        let planned = planned(for: id), today = calendar.startOfDay(for: .now)
        let open = planned.filter { calendar.startOfDay(for: $0.due!) <= today }
        if let first = open.first { return .lesson(first, late: open.count { !calendar.isDateInToday($0.due!) }) }
        let done = lessons.last { lesson in
            lesson.quick == nil && !lesson.isQuiz && lesson.childID == id && lesson.due != nil && lesson.passed
                && (lesson.attempts.last.map { calendar.isDateInToday($0.date) } ?? false)
        }
        if let done { return .done(done) }
        return planned.first.map { .free(next: $0) } ?? .nothing
    }

    /// Where new lessons go on from: after the furthest lesson made since the start was set, or the first item not learnt.
    func position(of id: UUID?) -> Int {
        let track = track(of: id)
        let start = track.start.flatMap { QaidaBook.place(of: $0) } ?? 0
        let last = lessons
            .filter { $0.quick == nil && !$0.isQuiz && $0.childID == id && $0.created >= track.startSet ?? .distantPast }
            .compactMap { max(QaidaBook.place(of: $0.to) ?? -1, QaidaBook.place(of: $0.from) ?? -1) }.max()
        return min(max(start, (last ?? -1) + 1), QaidaBook.all.count - 1)
    }

    /// Adds the lessons of a plan, and remembers how it was made for the next one.
    func assign(_ new: [QaidaLessonPlan], amount: Int, daysOff: Set<Int>, for id: UUID?) {
        guard Family.canPlan else { return }
        lessons += new
        tracks[id?.uuidString ?? "none", default: QaidaTrack()].amount = amount
        tracks[id?.uuidString ?? "none"]?.daysOff = daysOff
        write()
    }

    /// A day off: its lesson and those after it each move on to the next day.
    func takeOff(_ day: Date, for id: UUID?, calendar: Calendar = .current) {
        let moving = planned(for: id).filter { calendar.isDateInToday(day) || calendar.startOfDay(for: $0.due!) >= calendar.startOfDay(for: day) }
        move(moving, after: day, including: false, daysOff: track(of: id).daysOff ?? [])
    }

    /// Behind: the first open lesson moves to today, and the others follow.
    func catchUp(for id: UUID?) { move(planned(for: id), after: .now, including: true, daysOff: track(of: id).daysOff ?? []) }

    private func move(_ moving: [QaidaLessonPlan], after day: Date, including: Bool, daysOff: Set<Int>) {
        guard Family.canPlan else { return }
        let slots = QaidaPlanner.slots(moving.count, after: day, including: including, planned: moving.compactMap(\.due), daysOff: daysOff)
        for (lesson, slot) in zip(moving, slots) {
            guard let index = lessons.firstIndex(where: { $0.id == lesson.id }) else { continue }
            lessons[index].due = Self.noon(slot)
        }
        write()
    }

    /// Lessons keep noon, so that a change of time zone does not move them to another day.
    static func noon(_ day: Date) -> Date { Calendar.current.date(bySettingHour: 12, minute: 0, second: 0, of: day) ?? day }

    /// The page the child shown is on.
    func remember(page: Int) {
        guard track.page != page else { return }
        tracks[trackKey, default: QaidaTrack()].page = page
        write()
    }

    /// Marks a book lesson complete by hand, or takes that back.
    func mark(_ number: Int, complete: Bool) {
        guard Family.canPlan else { return }
        tracks[trackKey, default: QaidaTrack()].marked[number] = complete ? Date() : nil
        write()
    }

    func lesson(_ id: UUID) -> QaidaLessonPlan? { lessons.first { $0.id == id } }

    /// A quick practice of these items. Its results count towards progress, but no recordings are kept.
    func quick(_ title: String, _ marks: [QaidaMark]) -> QaidaLessonPlan? {
        guard let first = marks.first, let last = marks.last else { return nil }
        lessons.removeAll { $0.quick != nil && $0.attempts.isEmpty } // started, never finished
        let chosen = marks.map(\.id)
        if let same = lessons.first(where: { $0.quick == title && $0.chosen == chosen && $0.childID == child?.id }) { return same }
        let plan = QaidaLessonPlan(child: child?.name ?? "", childID: child?.id, from: first.id, to: last.id, quick: title, chosen: chosen)
        lessons.append(plan)
        write()
        return plan
    }

    func save(_ lesson: QaidaLessonPlan) {
        guard Family.canPlan else { return }
        if let index = lessons.firstIndex(where: { $0.id == lesson.id }) {
            lessons[index] = lesson
        } else {
            lessons.append(lesson)
        }
        write()
    }

    func add(_ attempt: QaidaAttempt, to id: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == id }) else { return }
        // Finished: it is an attempt now, and one left from before is out of date.
        if lessons[index].started?.id == attempt.id { lessons[index].started = nil } else { removeStarted(at: index) }
        lessons[index].attempts.append(attempt)
        write()
    }

    /// Keeps how far an attempt has come, to go on with later. It takes the place of one left from before.
    func keep(_ unfinished: QaidaUnfinished, in id: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == id }) else { return }
        if lessons[index].started?.id != unfinished.id { removeStarted(at: index) }
        lessons[index].started = unfinished
        write()
    }

    /// Forgets an attempt stopped before its end, with its recordings.
    func discard(_ attemptID: UUID, in id: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == id }), lessons[index].started?.id == attemptID else { return }
        removeStarted(at: index)
        write()
    }

    func delete(_ id: UUID) {
        guard Family.canPlan, let lesson = lesson(id) else { return }
        for attempt in lesson.attempts.map(\.id) + [lesson.started?.id].compactMap({ $0 }) {
            try? FileManager.default.removeItem(at: Self.folder(for: attempt))
        }
        lessons.removeAll { $0.id == id }
        write()
    }

    /// Deletes an attempt with its results and recordings, and the missed ones practised to complete it.
    func deleteAttempt(_ attemptID: UUID, in lessonID: UUID) {
        guard Family.canPlan, let index = lessons.firstIndex(where: { $0.id == lessonID }),
              let attempt = lessons[index].attempts.first(where: { $0.id == attemptID }) else { return }
        let gone = Set([attempt.id] + lessons[index].rounds(after: attempt).map(\.id))
        for id in gone { try? FileManager.default.removeItem(at: Self.folder(for: id)) }
        // The reports, sounds and videos made for sharing, which are made again when needed.
        for name in ["reports", "recordings", "videos"] {
            try? FileManager.default.removeItem(at: FileManager.default.temporaryDirectory.appendingPathComponent(name, isDirectory: true))
        }
        // Missed ones not finished yet belong to the last full attempt.
        if lessons[index].started?.kind == .missed, lessons[index].fullAttempts.last?.id == attemptID { removeStarted(at: index) }
        lessons[index].attempts.removeAll { gone.contains($0.id) }
        write()
    }

    /// Deletes the child's recordings of one attempt, keeping its results.
    func deleteRecordings(of attemptID: UUID, in lessonID: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == lessonID }),
              let at = lessons[index].attempts.firstIndex(where: { $0.id == attemptID }) else { return }
        try? FileManager.default.removeItem(at: Self.folder(for: attemptID))
        for item in lessons[index].attempts[at].items.indices {
            lessons[index].attempts[at].items[item].recording = nil
            lessons[index].attempts[at].items[item].clip = nil
            lessons[index].attempts[at].items[item].clipStart = nil
        }
        write()
    }

    /// Deletes every recording of a lesson, and its unfinished attempt.
    func deleteRecordings(in lessonID: UUID) {
        guard let lesson = lesson(lessonID) else { return }
        for attempt in lesson.attempts where attempt.hasRecordings { deleteRecordings(of: attempt.id, in: lessonID) }
        if let started = lesson.started { discard(started.id, in: lessonID) }
    }

    /// Bytes of recordings kept for a lesson.
    func recordingSize(_ lesson: QaidaLessonPlan) -> Int64 {
        let kept = lesson.attempts.map { ($0.id, $0.items) } + (lesson.started.map { [($0.id, $0.items)] } ?? [])
        return kept.reduce(0) { total, attempt in
            total + attempt.1.reduce(0) { sum, item in
                [item.recording, item.clip].compactMap { $0 }.reduce(sum) { size, name in
                    let url = Self.folder(for: attempt.0).appendingPathComponent(name)
                    return size + Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
                }
            }
        }
    }

    nonisolated static func folder(for attempt: UUID) -> URL {
        recordings.appendingPathComponent(attempt.uuidString, isDirectory: true)
    }

    nonisolated static func recordingURL(_ item: QaidaItemOutcome, attempt: UUID) -> URL? {
        guard let name = item.recording else { return nil }
        let url = folder(for: item.attempt ?? attempt).appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    nonisolated static func clipURL(_ item: QaidaItemOutcome, attempt: UUID) -> URL? {
        guard let name = item.clip else { return nil }
        let url = folder(for: item.attempt ?? attempt).appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// Keeps the camera clip of a try beside its recording. Returns its file name.
    nonisolated static func keepClip(_ clip: URL, attempt: UUID, index: Int) -> String? {
        let name = String(format: "%03d.mp4", index)
        do {
            try makeRecordingsFolder()
            let folder = folder(for: attempt)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let place = folder.appendingPathComponent(name)
            try? FileManager.default.removeItem(at: place)
            try FileManager.default.moveItem(at: clip, to: place)
            return name
        } catch {
            return nil
        }
    }

    /// Keeps a recording of the child, as 16 kHz mono WAV. Returns its file name.
    nonisolated static func keep(_ sound: [Float], attempt: UUID, index: Int) -> String? {
        guard let data = QaidaWave.data(QaidaWave.trimmed(sound)) else { return nil }
        let name = String(format: "%03d.wav", index)
        do {
            try makeRecordingsFolder()
            let folder = folder(for: attempt)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try data.write(to: folder.appendingPathComponent(name), options: .atomic)
            return name
        } catch {
            return nil
        }
    }

    /// The recordings stay on the device: not in iCloud or computer backups.
    nonisolated private static func makeRecordingsFolder() throws {
        guard !FileManager.default.fileExists(atPath: recordings.path) else { return }
        try FileManager.default.createDirectory(at: recordings, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var url = recordings
        try url.setResourceValues(values)
    }

    private func write() {
        do {
            try FileManager.default.createDirectory(at: Self.folder, withIntermediateDirectories: true)
            let encoder = JSONEncoder()
            encoder.dateEncodingStrategy = .iso8601
            try encoder.encode(lessons).write(to: file, options: .atomic)
            try encoder.encode(tracks).write(to: tracksFile, options: .atomic)
        } catch {
            // Kept in memory; the next change tries again.
        }
        FamilySync.shared.changed()
    }
}

// MARK: - Family

extension QaidaLessonStore {
    /// Takes in what changed on another device of the family: a parent's lessons on the child's device, the child's
    /// results on the parent's. An attempt left unfinished here, and the recordings made here, stay.
    func merge(lessons changed: [QaidaLessonPlan], removed: Set<UUID>, attempts added: [(lesson: UUID, attempt: QaidaAttempt)],
               removedAttempts: Set<UUID>, tracks changedTracks: [UUID: QaidaTrack]) {
        for id in removed {
            guard let lesson = lesson(id) else { continue }
            for attempt in lesson.attempts.map(\.id) + [lesson.started?.id].compactMap({ $0 }) {
                try? FileManager.default.removeItem(at: Self.folder(for: attempt))
            }
            lessons.removeAll { $0.id == id }
        }
        for var lesson in changed {
            if let index = lessons.firstIndex(where: { $0.id == lesson.id }) {
                lesson.attempts = lessons[index].attempts
                lesson.started = lessons[index].started
                lessons[index] = lesson
            } else {
                lesson.attempts = []
                lesson.started = nil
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
        for (child, track) in changedTracks { tracks[child.uuidString] = track }
        write()
    }

    /// Whether anything is kept about where a child is, so that an untouched track is not shared.
    func hasTrack(of id: UUID) -> Bool { tracks[id.uuidString] != nil }
}

/// 16 kHz mono sound as WAV files.
enum QaidaWave {
    static let rate = 16000.0

    /// Without the quiet before and after the voice, keeping a little of each.
    static func trimmed(_ sound: [Float]) -> [Float] {
        let part = kept(sound)
        return part.count == sound.count ? sound : Array(sound[part])
    }

    /// How many samples `trimmed` takes off the start.
    static func lead(_ sound: [Float]) -> Int { kept(sound).lowerBound }

    private static func kept(_ sound: [Float]) -> Range<Int> {
        let frame = 320 // 20 ms
        guard sound.count > frame * 3 else { return 0..<sound.count }
        let frames = sound.count / frame
        func loud(_ index: Int) -> Bool {
            let part = sound[(index * frame)..<min(sound.count, (index + 1) * frame)]
            let energy = part.reduce(0) { $0 + $1 * $1 } / Float(part.count)
            return sqrt(energy) > 0.02
        }
        guard let first = (0..<frames).first(where: loud), let last = (0..<frames).last(where: loud) else { return 0..<sound.count }
        let pad = Int(0.2 * rate)
        let start = max(0, first * frame - pad)
        let end = min(sound.count, (last + 1) * frame + pad)
        return start..<end
    }

    /// Quiet, for between pieces.
    static func silence(_ seconds: Double) -> [Float] { Array(repeating: 0, count: Int(seconds * rate)) }

    /// Louder when quiet, faded in and out so it does not click.
    static func normalized(_ sound: [Float]) -> [Float] {
        guard !sound.isEmpty else { return sound }
        let peak = sound.reduce(Float(0.001)) { max($0, abs($1)) }
        let gain = min(8, 0.9 / peak)
        let edge = 160
        return sound.enumerated().map { index, value in
            value * gain * min(1, Float(min(index, sound.count - 1 - index)) / Float(edge))
        }
    }

    static func data(_ sound: [Float]) -> Data? {
        guard sound.count > 800 else { return nil }
        func bytes<T: FixedWidthInteger>(_ value: T) -> Data { withUnsafeBytes(of: value.littleEndian) { Data($0) } }
        let samples = sound.map { Int16(max(-1, min(1, $0)) * 32767) }
        let length = UInt32(samples.count * 2)
        var file = Data("RIFF".utf8) + bytes(36 + length) + Data("WAVEfmt ".utf8) + bytes(UInt32(16))
        file += bytes(UInt16(1)) + bytes(UInt16(1)) + bytes(UInt32(16000)) + bytes(UInt32(32000)) + bytes(UInt16(2)) + bytes(UInt16(16))
        file += Data("data".utf8) + bytes(length)
        return file + samples.withUnsafeBytes { Data($0) }
    }

    /// The sound of a WAV file this app wrote.
    static func read(_ url: URL) -> [Float]? {
        guard let data = try? Data(contentsOf: url), data.count > 44 else { return nil }
        let bytes = [UInt8](data.dropFirst(44))
        var sound = [Float]()
        sound.reserveCapacity(bytes.count / 2)
        var index = 0
        while index + 1 < bytes.count {
            sound.append(Float(Int16(bitPattern: UInt16(bytes[index]) | UInt16(bytes[index + 1]) << 8)) / 32768)
            index += 2
        }
        return sound
    }
}
