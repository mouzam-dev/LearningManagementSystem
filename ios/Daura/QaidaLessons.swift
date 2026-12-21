import Foundation
import SwiftUI

// Qaida lessons: a parent makes a lesson from one letter or line of the Qaida to another, the child practises it,
// and every attempt is kept with a score for each item. All of it stays on this iPhone or iPad: no account, no server.

/// The Qaida's letters and lines, in the order of the book.
enum QaidaBook {
    static let marks: [QaidaMark] = Bundle.main.decode("qaida-marks.json")

    /// The place of each mark in the book.
    static let order: [String: Int] = Dictionary(marks.enumerated().map { ($1.id, $0) }, uniquingKeysWith: { first, _ in first })

    static func mark(_ id: String) -> QaidaMark? { order[id].map { marks[$0] } }

    static func marks(onPage page: Int) -> [QaidaMark] { marks.filter { $0.page == page } }

    /// The marks a lesson can hold: a letter or a line short enough to recite and check. Not titles such as "Bismillah",
    /// and not the long lines of the last lessons, which the checker cannot compare.
    static func practisable(_ mark: QaidaMark) -> Bool {
        guard mark.end - mark.start < 30 else { return false }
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

    /// How a mark is named in lists: the letter itself on the first pages, "Line 13" later on.
    static func title(_ mark: QaidaMark) -> String {
        if isLetter(mark.label) { return mark.label }
        if mark.label.lowercased().hasPrefix("joined shapes of "), let letter = mark.label.split(separator: " ").last {
            return "Joined \(letter)"
        }
        if let part = mark.label.split(separator: " ").last, let number = Int(part) { return "Line \(number)" }
        return mark.label
    }

    /// Such as "Page 3, Line 4".
    static func place(_ mark: QaidaMark) -> String {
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

    func count(_ result: QaidaItemResult) -> Int { items.filter { $0.result == result }.count }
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
    var child = ""
    var from: String
    var to: String
    /// How many times each item plays before the child recites, 1...3.
    var repeats = 1
    /// How many times the child may recite each item, 1...3.
    var tries = 2
    /// The score that passes, 0...1.
    var minimum = 0.7
    var speed = Speed.normal
    var attempts: [QaidaAttempt] = []

    var items: [QaidaMark] { QaidaBook.range(from: from, to: to) }

    var fullAttempts: [QaidaAttempt] { attempts.filter { $0.kind == .full } }

    var best: QaidaAttempt? { fullAttempts.max { $0.score < $1.score } }

    var passed: Bool { (best?.score ?? 0) >= minimum - 0.0001 }

    var status: Status { passed ? .passed : attempts.isEmpty ? .toDo : .inProgress }

    /// 1–3 stars once passed: one at the minimum, two halfway to full marks, three at 95% or more.
    var stars: Int { Self.stars(best?.score ?? 0, minimum: minimum) }

    static func stars(_ score: Double, minimum: Double) -> Int {
        guard score >= minimum - 0.0001 else { return 0 }
        if score >= 0.95 { return 3 }
        if score >= (minimum + 1) / 2 { return 2 }
        return 1
    }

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

    /// Such as "Page 1 ا – Page 2 ی".
    var range: String {
        guard let first = QaidaBook.mark(from), let last = QaidaBook.mark(to) else { return "" }
        return "\(Self.short(first)) – \(Self.short(last))"
    }

    private static func short(_ mark: QaidaMark) -> String { "p. \(mark.page) \(QaidaBook.title(mark))" }

    var name: String { child.trimmingCharacters(in: .whitespaces).isEmpty ? "Lesson" : child.trimmingCharacters(in: .whitespaces) }

    /// The number of a full attempt, counting from 1.
    func number(of attempt: QaidaAttempt) -> Int {
        (fullAttempts.firstIndex { $0.id == attempt.id } ?? 0) + 1
    }
}

/// The lessons, kept in Application Support. The child's recordings are kept beside them and are never backed up.
@Observable @MainActor
final class QaidaLessonStore {
    static let shared = QaidaLessonStore()

    private(set) var lessons: [QaidaLessonPlan] = []

    nonisolated static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("QaidaLessons", isDirectory: true)
    private var file: URL { Self.folder.appendingPathComponent("lessons.json") }
    nonisolated static let recordings = folder.appendingPathComponent("Recordings", isDirectory: true)

    init() {
        if let data = try? Data(contentsOf: file) {
            let decoder = JSONDecoder()
            decoder.dateDecodingStrategy = .iso8601
            lessons = (try? decoder.decode([QaidaLessonPlan].self, from: data)) ?? []
        }
    }

    func lesson(_ id: UUID) -> QaidaLessonPlan? { lessons.first { $0.id == id } }

    func save(_ lesson: QaidaLessonPlan) {
        if let index = lessons.firstIndex(where: { $0.id == lesson.id }) {
            lessons[index] = lesson
        } else {
            lessons.append(lesson)
        }
        write()
    }

    func add(_ attempt: QaidaAttempt, to id: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == id }) else { return }
        lessons[index].attempts.append(attempt)
        write()
    }

    func delete(_ id: UUID) {
        guard let lesson = lesson(id) else { return }
        for attempt in lesson.attempts { try? FileManager.default.removeItem(at: Self.folder(for: attempt.id)) }
        lessons.removeAll { $0.id == id }
        write()
    }

    /// Deletes the child's recordings of one attempt, keeping its results.
    func deleteRecordings(of attemptID: UUID, in lessonID: UUID) {
        guard let index = lessons.firstIndex(where: { $0.id == lessonID }),
              let at = lessons[index].attempts.firstIndex(where: { $0.id == attemptID }) else { return }
        try? FileManager.default.removeItem(at: Self.folder(for: attemptID))
        for item in lessons[index].attempts[at].items.indices { lessons[index].attempts[at].items[item].recording = nil }
        write()
    }

    /// Deletes every recording of a lesson.
    func deleteRecordings(in lessonID: UUID) {
        guard let lesson = lesson(lessonID) else { return }
        for attempt in lesson.attempts where attempt.hasRecordings { deleteRecordings(of: attempt.id, in: lessonID) }
    }

    /// Bytes of recordings kept for a lesson.
    func recordingSize(_ lesson: QaidaLessonPlan) -> Int64 {
        lesson.attempts.reduce(0) { total, attempt in
            total + attempt.items.reduce(0) { sum, item in
                guard let name = item.recording else { return sum }
                let url = Self.folder(for: attempt.id).appendingPathComponent(name)
                let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                return sum + Int64(size)
            }
        }
    }

    nonisolated static func folder(for attempt: UUID) -> URL {
        recordings.appendingPathComponent(attempt.uuidString, isDirectory: true)
    }

    nonisolated static func recordingURL(_ item: QaidaItemOutcome, attempt: UUID) -> URL? {
        guard let name = item.recording else { return nil }
        let url = folder(for: attempt).appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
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
        } catch {
            // Kept in memory; the next change tries again.
        }
    }
}

/// 16 kHz mono sound as WAV files.
enum QaidaWave {
    static let rate = 16000.0

    /// Without the quiet before and after the voice, keeping a little of each.
    static func trimmed(_ sound: [Float]) -> [Float] {
        let frame = 320 // 20 ms
        guard sound.count > frame * 3 else { return sound }
        let frames = sound.count / frame
        func loud(_ index: Int) -> Bool {
            let part = sound[(index * frame)..<min(sound.count, (index + 1) * frame)]
            let energy = part.reduce(0) { $0 + $1 * $1 } / Float(part.count)
            return sqrt(energy) > 0.02
        }
        guard let first = (0..<frames).first(where: loud), let last = (0..<frames).last(where: loud) else { return sound }
        let pad = Int(0.2 * rate)
        let start = max(0, first * frame - pad)
        let end = min(sound.count, (last + 1) * frame + pad)
        return Array(sound[start..<end])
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
