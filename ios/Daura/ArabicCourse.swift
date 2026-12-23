import Foundation

// Learn Arabic (issue #62): a course of four books. The text comes with the app, made from the website's course by
// tools/arabic_course.py. Only Foundation here, so that the scores and the order of lessons are easy to test.

/// The same words in Arabic, English and Urdu.
struct ArabicWords: Codable, Hashable {
    var ar: String?
    var en: String
    /// Urdu in Latin letters.
    var ur: String
    /// Urdu in its own letters, with the Arabic words in it as {words}. nil where it is not written yet.
    var urdu: String?
}

/// Words quoted from the Qur'an, from one word of an ayah to another. Each place is an ayah and a word in it, from 1.
struct ArabicQuote: Codable, Hashable {
    var s: Int
    var from: [Int]
    var to: [Int]
    var name: String

    var reference: String { from[0] == to[0] ? "\(name) \(s):\(from[0])" : "\(name) \(s):\(from[0])–\(to[0])" }
}

/// A line of a dialogue or text, or a word to learn.
struct ArabicLine: Codable, Hashable {
    enum Part: String, Codable { case male = "m", female = "f", everyone = "all" }

    /// Who says it, in Arabic. Words have none.
    var who: String?
    /// Whose part it is in a dialogue; nil for a text or an example, which nobody says.
    var part: Part?
    var ar: String
    /// How it is said, in Latin letters.
    var tr: String?
    var en: String
    var ur: String
    var urdu: String?
    /// quran, hadith or poem.
    var src: String?
    var audio: String?
    var quran: [ArabicQuote]?

    /// The same everywhere the line's sound is the same.
    var sound: String { audio ?? ar }
    var meaning: ArabicWords { ArabicWords(en: en, ur: ur, urdu: urdu) }
}

struct ArabicQuestion: Codable, Hashable {
    var q: ArabicWords
    /// In Arabic, or in English and Roman Urdu: "Fine / Theek".
    var options: [String]
    /// The options in Urdu's own letters; nil for those in Arabic or not written yet.
    var urduOptions: [String?]?
    var answer: Int

    func urdu(_ option: Int) -> String? { urduOptions.flatMap { $0.indices.contains(option) ? $0[option] : nil } }
    /// An option without its Roman Urdu.
    func english(_ option: Int) -> String { options[option].components(separatedBy: " / ")[0] }
}

struct ArabicLesson: Codable, Identifiable, Hashable {
    var n: Int
    var title: ArabicWords
    var intro: ArabicWords
    var dialogue: [ArabicLine]?
    var words: [ArabicLine]?
    var quiz: [ArabicQuestion]
    var id: Int { n }
}

/// A unit as the lists show it. Its lessons' text is in a file of its own.
struct ArabicUnit: Codable, Identifiable, Hashable {
    struct Listed: Codable, Identifiable, Hashable {
        var n: Int
        var title: ArabicWords
        var lines: Int
        var words: Int
        var questions: Int
        var id: Int { n }
    }

    var id: String
    var book: Int
    var unit: Int
    var title: ArabicWords
    /// The size of its clips.
    var bytes: Int
    var lessons: [Listed]
}

/// One lesson, or with lesson 0 a unit's test. Its key is the one the website uses.
struct ArabicPlace: Codable, Hashable, Identifiable {
    var unit: String
    var lesson: Int
    var isTest: Bool { lesson == 0 }
    var key: String { "\(unit)-\(isTest ? "test" : String(lesson))" }
    var id: String { key }
}

enum ArabicCourse {
    static let books = 1...4
    static let bookNames = ["الكِتابُ الأَوَّل", "الكِتابُ الثّاني", "الكِتابُ الثّالِث", "الكِتابُ الرّابِع"]
    static func bookName(_ book: Int) -> String { bookNames[min(max(book, 1), 4) - 1] }

    static let folder = Bundle.main.resourceURL!.appendingPathComponent("arabic", isDirectory: true)
    static let units: [ArabicUnit] = load("index") ?? []

    static func units(in book: Int) -> [ArabicUnit] { units.filter { $0.book == book } }
    static func unit(_ id: String) -> ArabicUnit? { units.first { $0.id == id } }

    private struct Whole: Codable { var lessons: [ArabicLesson] }
    static func lessons(_ unit: String) -> [ArabicLesson] { (load(unit) as Whole?)?.lessons ?? [] }

    private static func load<T: Decodable>(_ name: String) -> T? {
        (try? Data(contentsOf: folder.appendingPathComponent("\(name).json"))).flatMap { try? JSONDecoder().decode(T.self, from: $0) }
    }

    /// What comes after a lesson: the next one, after the last the unit's test, and after that the next unit.
    static func next(after place: ArabicPlace, in units: [ArabicUnit] = units) -> ArabicPlace? {
        guard let index = units.firstIndex(where: { $0.id == place.unit }) else { return nil }
        if place.isTest {
            guard index + 1 < units.count, let first = units[index + 1].lessons.first else { return nil }
            return ArabicPlace(unit: units[index + 1].id, lesson: first.n)
        }
        let after = units[index].lessons.first { $0.n > place.lesson }
        return ArabicPlace(unit: place.unit, lesson: after?.n ?? 0)
    }

    /// The questions of a quiz: a lesson's own, or ten from the whole unit.
    static func questions(_ lessons: [ArabicLesson], for place: ArabicPlace) -> [ArabicQuestion] {
        place.isTest ? Array(lessons.flatMap(\.quiz).shuffled().prefix(10))
            : (lessons.first { $0.n == place.lesson }?.quiz ?? []).shuffled()
    }
}

/// Scores as on the website: whole percents, the best one kept.
enum ArabicScore {
    static let enough = 60
    static func percent(right: Int, of total: Int) -> Int { total > 0 ? Int((Double(right) / Double(total) * 100).rounded()) : 0 }
    static func stars(_ percent: Int?) -> Int { percent.map { $0 >= 90 ? 3 : $0 >= enough ? 2 : 1 } ?? 0 }
}

/// What a person has done in the course.
struct ArabicProgress: Codable, Equatable {
    /// The best score of each lesson and test, by its key.
    var scores: [String: Int] = [:]
    /// The days a quiz was finished, as 2026-12-23.
    var days: Set<String> = []
    /// The lesson opened last.
    var last: ArabicPlace?
    var opened = false

    mutating func record(_ percent: Int, for place: ArabicPlace, on date: Date = Date(), calendar: Calendar = .current) {
        scores[place.key] = max(scores[place.key] ?? 0, min(100, max(0, percent)))
        days.insert(Self.day(date, calendar))
    }

    func score(_ place: ArabicPlace) -> Int? { scores[place.key] }
    func isDone(_ place: ArabicPlace) -> Bool { (score(place) ?? 0) >= ArabicScore.enough }

    func done(_ unit: ArabicUnit) -> Int { unit.lessons.count { isDone(ArabicPlace(unit: unit.id, lesson: $0.n)) } }
    func share(_ units: [ArabicUnit]) -> Double {
        let total = units.reduce(0) { $0 + $1.lessons.count }
        return total > 0 ? Double(units.reduce(0) { $0 + done($1) }) / Double(total) : 0
    }

    /// The words of the lessons done.
    func words(_ units: [ArabicUnit]) -> Int {
        units.reduce(0) { sum, unit in
            sum + unit.lessons.filter { isDone(ArabicPlace(unit: unit.id, lesson: $0.n)) }.reduce(0) { $0 + $1.words }
        }
    }

    var stars: Int { scores.values.reduce(0) { $0 + ArabicScore.stars($1) } }

    /// The first lesson of a unit not done yet; the first one once all are.
    func next(in unit: ArabicUnit) -> ArabicPlace {
        let lesson = unit.lessons.first { !isDone(ArabicPlace(unit: unit.id, lesson: $0.n)) } ?? unit.lessons[0]
        return ArabicPlace(unit: unit.id, lesson: lesson.n)
    }

    /// Where to go on: the lesson opened last, or what follows it once that is done.
    func resume(in units: [ArabicUnit]) -> ArabicPlace? {
        guard let last, units.contains(where: { $0.id == last.unit }) else {
            return units.first.flatMap { unit in unit.lessons.first.map { ArabicPlace(unit: unit.id, lesson: $0.n) } }
        }
        return isDone(last) ? ArabicCourse.next(after: last, in: units) ?? last : last
    }

    /// Days in a row up to today. Yesterday's streak still stands until today is over.
    func streak(on date: Date = Date(), calendar: Calendar = .current) -> Int {
        var day = date, count = 0
        if !days.contains(Self.day(day, calendar)) { day = calendar.date(byAdding: .day, value: -1, to: day)! }
        while days.contains(Self.day(day, calendar)) {
            count += 1
            day = calendar.date(byAdding: .day, value: -1, to: day)!
        }
        return count
    }

    static func day(_ date: Date, _ calendar: Calendar) -> String {
        // The same names whatever calendar the device shows.
        var gregorian = Calendar(identifier: .gregorian)
        gregorian.timeZone = calendar.timeZone
        let parts = gregorian.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
    }
}

/// Finds words and lessons whatever the vowel marks, the spelling of alef, or the dots under Latin letters.
enum ArabicSearch {
    struct Hit: Identifiable, Hashable {
        enum Kind: String { case unit = "Unit", lesson = "Lesson", word = "Word", line = "Sentence" }
        var id: Int
        var kind: Kind
        var place: ArabicPlace
        var ar: String
        var words: ArabicWords
        var text: String
    }

    static func plain(_ text: String) -> String {
        let folded = text.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: Locale(identifier: "en"))
        var result = String.UnicodeScalarView()
        for scalar in folded.unicodeScalars {
            switch scalar.value {
            case 0x64B...0x65F, 0x670, 0x640, 0x27, 0x2BE, 0x2BF, 0x2018, 0x2019: continue
            case 0x622, 0x623, 0x625, 0x671: result.append("ا")
            case 0x649: result.append("ي")
            case 0x629: result.append("ه")
            default: result.append(scalar)
            }
        }
        return String(result)
    }

    /// The whole course, once: a fraction of a second, away from the main thread.
    static func index() -> [Hit] {
        var hits: [Hit] = []
        func add(_ kind: Hit.Kind, _ place: ArabicPlace, _ ar: String, _ words: ArabicWords, _ tr: String = "") {
            hits.append(Hit(id: hits.count, kind: kind, place: place, ar: ar, words: words, text: plain("\(ar) | \(words.en) | \(words.ur) | \(tr) | \(words.urdu ?? "")")))
        }
        for unit in ArabicCourse.units {
            add(.unit, ArabicPlace(unit: unit.id, lesson: unit.lessons.first?.n ?? 1), unit.title.ar ?? "", unit.title)
            for lesson in ArabicCourse.lessons(unit.id) {
                let place = ArabicPlace(unit: unit.id, lesson: lesson.n)
                add(.lesson, place, lesson.title.ar ?? "", lesson.title)
                for word in lesson.words ?? [] { add(.word, place, word.ar, word.meaning, word.tr ?? "") }
                for line in lesson.dialogue ?? [] { add(.line, place, line.ar, line.meaning, line.tr ?? "") }
            }
        }
        return hits
    }

    static func find(_ query: String, in index: [Hit], limit: Int = 80) -> [Hit] {
        let wanted = plain(query.trimmingCharacters(in: .whitespacesAndNewlines))
        guard !wanted.isEmpty else { return [] }
        var seen: Set<String> = [], found: [Hit] = []
        for hit in index where hit.text.contains(wanted) && seen.insert(hit.ar + hit.place.key).inserted {
            found.append(hit)
            if found.count == limit { break }
        }
        return found
    }
}

// MARK: - Practising a dialogue

/// Who says which line when a dialogue is practised.
enum ArabicRoles: Hashable {
    /// One person says every line.
    case myself
    /// One person takes a part, and the app says the rest.
    case part(ArabicLine.Part)
    /// Two people, each with a part.
    case partners

    /// A dialogue between male and female speakers can be shared out. Any other is for one person.
    static func canShare(_ lines: [ArabicLine]) -> Bool {
        lines.contains { $0.part == .male } && lines.contains { $0.part == .female }
    }

    /// Who says a line: a part, or nil for the app.
    func speaker(_ line: ArabicLine) -> ArabicLine.Part? {
        switch self {
        case .myself: .everyone
        case .part(let mine): line.part == mine || line.part == .everyone ? mine : nil
        case .partners: line.part
        }
    }
}

/// Follows how loud the microphone is, to know when someone has said their line. It only knows that there was a voice and
/// that it stopped, not what was said.
struct ArabicTurnTaking {
    /// About how long the line takes to say, in seconds.
    let expected: Double
    /// How loud the room is without a voice, in decibels below the loudest there can be.
    private(set) var room: Double
    /// How loud the voice is, from 0 to 1, for the animation.
    private(set) var level = 0.0
    private(set) var spoken = 0.0
    private var silence = 0.0
    var hasStarted: Bool { spoken >= 0.25 }

    init(line: String, room: Double = -50) {
        let letters = line.unicodeScalars.filter { ("\u{0621}"..."\u{064A}").contains($0) }.count
        expected = max(0.6, Double(letters) * 0.075)
        self.room = room
    }

    /// Takes in the next bit of sound. True once the line has been said.
    mutating func hear(_ decibels: Double, for seconds: Double) -> Bool {
        let sound = min(0, max(-80, decibels))
        // Quickly down to the quietest moment, and slowly up again when the room gets louder.
        room = sound < room ? max(-65, room + (sound - room) * 0.4) : min(-30, room + 1.5 * seconds)
        let isVoice = sound > max(room + 9, -46)
        level = isVoice ? min(1, max(0.12, (sound - room) / 35)) : level * 0.7
        if isVoice {
            spoken += seconds
            silence = 0
        } else {
            silence += seconds
        }
        guard hasStarted else {
            // A knock or a cough is not a start.
            if silence > 1 { spoken = 0 }
            return false
        }
        // Someone who is only part of the way may be reading ahead: they get more time.
        return silence >= (spoken >= expected * 0.6 ? 1.1 : 2.4)
    }
}
