import CryptoKit
import Foundation
import SQLite3

// The six hadith books (Sihah Sitta): one file with all of them in Arabic, English and Urdu, made by tools/hadith_books.py.
// The app downloads it once, when Hadith is opened, and then makes an index of its words for the search, on the device.

struct HadithBook: Identifiable, Hashable {
    var id: Int
    /// "bukhari", as in the ids of Ask AI.
    var slug: String
    var en: String
    var ar: String
    var ur: String
    var count: Int

    /// "Bukhari 52", as it is usually quoted.
    var short: String {
        ["bukhari": "Bukhari", "muslim": "Muslim", "nasai": "Nasa’i", "abudawud": "Abu Dawud", "tirmidhi": "Tirmidhi", "ibnmajah": "Ibn Majah"][slug] ?? en
    }
}

struct HadithChapter: Identifiable, Hashable {
    var id: Int
    var book: Int
    var number: String
    var en: String
    var ar: String
    /// The id of its first hadith; the others follow it.
    var first: Int
    var count: Int
    /// The numbers it runs over: "1–7".
    var span: String
}

struct FullHadith: Decodable, Hashable {
    enum Strength: Int, Decodable {
        case sahih, hasan, weak, fabricated
        var name: String {
            switch self {
            case .sahih: "Sahih"
            case .hasan: "Hasan"
            case .weak: "Weak"
            case .fabricated: "Fabricated"
            }
        }
    }

    /// Its number, or numbers: "272, 273".
    var n: String
    var ar: String
    var en: String
    /// nil where there is no Urdu for it, or none we could be sure of.
    var ur: String?
    /// The heading it is under.
    var ca: String?
    var ce: String?
    /// Who graded it, and how. Those of Bukhari and Muslim are not graded one by one.
    var g: [[String]]?
    var k: Strength?
}

/// A hadith with where it is.
struct HadithEntry: Identifiable, Hashable {
    var id: Int
    var book: HadithBook
    var hadith: FullHadith
    var name: String { "\(book.short) \(hadith.n)" }
    /// How Ask AI names it: "hadith:bukhari:272".
    var place: AskPlace { .hadith(book: book.slug, number: String(hadith.n.prefix { $0 != "," })) }

    /// Not one the service would not know as an id, like those of Muslim's introduction.
    var askable: Bool { hadith.n.prefix { $0 != "," }.wholeMatch(of: /\d{1,5}[a-z]{0,2}/) != nil }

    /// A piece of its text for Ask AI to judge it by: all of a short one, else its start and the part around the words looked for.
    func piece(around searches: [String]) -> String {
        let text = hadith.en.isEmpty ? hadith.ar : hadith.en
        guard text.count > 600 else { return text }
        let words = searches.flatMap(HadithIndex.words).filter { $0.count > 3 }
        let start = text.prefix(280), rest = text.dropFirst(280)
        let spot = words.compactMap { rest.range(of: $0, options: [.caseInsensitive, .diacriticInsensitive])?.lowerBound }.min() ?? rest.startIndex
        let from = rest.index(spot, offsetBy: -80, limitedBy: rest.startIndex) ?? rest.startIndex
        return "\(start) … \(rest[from...].prefix(300))"
    }
}

/// The little of SQLite that is needed here. One connection for one thread at a time.
final class HadithDatabase {
    struct Failure: Error { var message: String }
    private var db: OpaquePointer?
    private static let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

    init(_ file: URL, canWrite: Bool = false) throws {
        let flags = (canWrite ? SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE : SQLITE_OPEN_READONLY) | SQLITE_OPEN_FULLMUTEX
        guard sqlite3_open_v2(file.path, &db, flags, nil) == SQLITE_OK else {
            defer { sqlite3_close(db) }
            throw failure
        }
    }
    deinit { sqlite3_close(db) }

    private var failure: Failure { Failure(message: db.map { String(cString: sqlite3_errmsg($0)) } ?? "") }

    func run(_ sql: String, _ values: [Any] = []) throws { _ = try rows(sql, values) { _ in 0 } }

    func rows<T>(_ sql: String, _ values: [Any] = [], _ read: (Row) throws -> T) throws -> [T] {
        var statement: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &statement, nil) == SQLITE_OK else { throw failure }
        defer { sqlite3_finalize(statement) }
        for (index, value) in values.enumerated() {
            if let number = value as? Int { sqlite3_bind_int64(statement, Int32(index + 1), Int64(number)) }
            else { sqlite3_bind_text(statement, Int32(index + 1), "\(value)", -1, Self.transient) }
        }
        var found: [T] = []
        while true {
            switch sqlite3_step(statement) {
            case SQLITE_ROW: found.append(try read(Row(statement: statement)))
            case SQLITE_DONE: return found
            default: throw failure
            }
        }
    }

    struct Row {
        let statement: OpaquePointer?
        func int(_ column: Int32) -> Int { Int(sqlite3_column_int64(statement, column)) }
        func text(_ column: Int32) -> String { sqlite3_column_text(statement, column).map { String(cString: $0) } ?? "" }
        func data(_ column: Int32) -> Data {
            sqlite3_column_blob(statement, column).map { Data(bytes: $0, count: Int(sqlite3_column_bytes(statement, column))) } ?? Data()
        }
    }
}

/// Reads the downloaded file. It is never changed.
final class HadithText: @unchecked Sendable {
    let books: [HadithBook]
    let chapters: [HadithChapter]
    private let db: HadithDatabase
    private let lock = NSLock()

    init(_ file: URL) throws {
        db = try HadithDatabase(file)
        books = try db.rows("SELECT id, slug, en, ar, ur, count FROM book ORDER BY id") {
            HadithBook(id: $0.int(0), slug: $0.text(1), en: $0.text(2), ar: $0.text(3), ur: $0.text(4), count: $0.int(5))
        }
        chapters = try db.rows("SELECT id, book, number, en, ar, first, count, span FROM chapter ORDER BY id") {
            HadithChapter(id: $0.int(0), book: $0.int(1), number: $0.text(2), en: $0.text(3), ar: $0.text(4), first: $0.int(5), count: $0.int(6), span: $0.text(7))
        }
        guard !books.isEmpty, !chapters.isEmpty else { throw HadithDatabase.Failure(message: "empty") }
    }

    func chapters(of book: HadithBook) -> [HadithChapter] { chapters.filter { $0.book == book.id } }

    func entries(in chapter: HadithChapter) -> [HadithEntry] {
        guard let book = books.first(where: { $0.id == chapter.book }),
              let packed = lock.withLock({ try? db.rows("SELECT data FROM chapter WHERE id = ?", [chapter.id]) { $0.data(0) }.first }),
              let data = try? (packed as NSData).decompressed(using: .lzma) as Data,
              let hadith = try? JSONDecoder().decode([FullHadith].self, from: data) else { return [] }
        return hadith.enumerated().map { HadithEntry(id: chapter.first + $0.offset, book: book, hadith: $0.element) }
    }

    func chapter(of id: Int) -> HadithChapter? { chapters.last { $0.first <= id } }

    /// Those with these ids, in the same order. One chapter at a time is in memory: a search finds hadith in very many of them.
    func entries(_ ids: [Int]) -> [HadithEntry] {
        var read: [Int: HadithEntry] = [:]
        for (chapter, wanted) in Dictionary(grouping: ids, by: { chapter(of: $0)?.id }) {
            guard let chapter = chapters.first(where: { $0.id == chapter }) else { continue }
            let wanted = Set(wanted)
            autoreleasepool { for entry in entries(in: chapter) where wanted.contains(entry.id) { read[entry.id] = entry } }
        }
        return ids.compactMap { read[$0] }
    }

    /// The id of "bukhari" "52".
    func id(book slug: String, label: String) -> Int? {
        guard let book = books.first(where: { $0.slug == slug }) else { return nil }
        // Muslim's 8 is 8a when there are several.
        return lock.withLock { try? db.rows("SELECT hadith FROM place WHERE book = ? AND label IN (?, ?) ORDER BY label LIMIT 1", [book.id, label, label + "a"]) { $0.int(0) }.first }
    }
}

/// The search: which hadith have which words. Only the words are kept, not the text a second time.
enum HadithIndex {
    /// One way of writing for every spelling: no marks on the Arabic, and one form of alef, ya, kaf and ha.
    static func plain(_ text: String) -> String {
        var result = String.UnicodeScalarView()
        for scalar in text.unicodeScalars {
            switch scalar.value {
            case 0x610...0x61A, 0x64B...0x65F, 0x670, 0x640, 0x6D6...0x6ED, 0x27, 0x60, 0x2BB...0x2BF, 0x2018, 0x2019: continue
            case 0x622, 0x623, 0x625, 0x671: result.append("ا")
            case 0x649, 0x6CC: result.append("ي")
            case 0x6A9: result.append("ك")
            case 0x629, 0x6BE, 0x6C1...0x6C3: result.append("ه")
            default: result.append(scalar)
            }
        }
        return String(result)
    }

    /// Goes on from where it stopped: a chapter is in the index with its mark, or not at all.
    static func build(from text: HadithText, into file: URL, progress: @Sendable (Double) -> Void) throws {
        let db = try HadithDatabase(file, canWrite: true)
        try db.run("PRAGMA journal_mode = TRUNCATE")
        try db.run("CREATE TABLE IF NOT EXISTS done(chapter INTEGER PRIMARY KEY)")
        try db.run("CREATE TABLE IF NOT EXISTS facts(id INTEGER PRIMARY KEY, book INTEGER, strength INTEGER)")
        try db.run("CREATE VIRTUAL TABLE IF NOT EXISTS words USING fts5(ar, en, ur, content='', tokenize='unicode61 remove_diacritics 2')")
        let done = Set(try db.rows("SELECT chapter FROM done") { $0.int(0) })
        for (index, chapter) in text.chapters.enumerated() where !done.contains(chapter.id) {
            try Task.checkCancellation()
            try autoreleasepool {
                let entries = text.entries(in: chapter)
                guard entries.count == chapter.count else { throw HadithDatabase.Failure(message: "chapter \(chapter.id)") }
                try db.run("BEGIN")
                for entry in entries {
                    let one = entry.hadith
                    try db.run("INSERT INTO words(rowid, ar, en, ur) VALUES(?, ?, ?, ?)",
                               [entry.id, plain("\(one.ca ?? "") \(one.ar)"), plain("\(one.ce ?? "") \(one.en)"), plain(one.ur ?? "")])
                    try db.run("INSERT INTO facts VALUES(?, ?, ?)", [entry.id, entry.book.id, one.k?.rawValue ?? 9])
                }
                try db.run("INSERT INTO done VALUES(?)", [chapter.id])
                try db.run("COMMIT")
            }
            progress(Double(index + 1) / Double(text.chapters.count))
        }
    }

    static func isWhole(_ file: URL, for text: HadithText) -> Bool {
        guard FileManager.default.fileExists(atPath: file.path), let db = try? HadithDatabase(file) else { return false }
        return (try? db.rows("SELECT count(*) FROM done") { $0.int(0) }.first) == text.chapters.count
    }

    /// The words of a text as they are in the index.
    static func words(_ text: String) -> [String] { plain(text).lowercased().split { !($0.isLetter || $0.isNumber) }.map(String.init) }

    /// What FTS5 looks for: every word, with any ending. An Arabic word also with what is written onto its front ("and", "the", "with").
    private static func match(_ query: String) -> String? {
        let all = words(query).map { word -> String in
            var forms = [word]
            if word.unicodeScalars.allSatisfy({ (0x621...0x6D3).contains($0.value) }), word.count > 2 {
                let bare = word.count > 4 && word.hasPrefix("ال") ? String(word.dropFirst(2)) : word
                forms = ["", "ال", "و", "وال", "ب", "بال", "ل", "لل", "ف", "فال"].map { $0 + bare }
            } else if word.count > 4, word.hasSuffix("s"), !word.hasSuffix("ss") {
                forms = [String(word.dropLast())]
            }
            return "(" + forms.map { "\"\($0)\"" + ($0.count > 2 ? "*" : "") }.joined(separator: " OR ") + ")"
        }
        return all.isEmpty ? nil : all.joined(separator: " AND ")
    }

    /// The ids of the hadith that have all the words of any of the queries, the best first.
    static func find(_ queries: [String], in file: URL, sahihAndHasanOnly: Bool = false, limit: Int = 100) -> [Int] {
        let match = queries.compactMap(match).map { "(\($0))" }.joined(separator: " OR ")
        guard !match.isEmpty, let db = try? HadithDatabase(file) else { return [] }
        let only = sahihAndHasanOnly ? "AND facts.strength < 2" : ""
        return (try? db.rows("SELECT words.rowid FROM words JOIN facts ON facts.id = words.rowid WHERE words MATCH ? \(only) ORDER BY bm25(words) LIMIT ?", [match, limit]) { $0.int(0) }) ?? []
    }
}

/// The books on this device: downloading them, the index, and what the screens ask for.
@Observable @MainActor
final class HadithLibrary {
    static let shared = HadithLibrary()

    // For a new file: run tools/hadith_books.py, upload it, and change these together.
    nonisolated private static let version = "hadith-books-v2"
    nonisolated private static let checksum = "a84250f5000c261487d9a6c1a5ca8e038051857ee2af5c6cc5063939406715e4"
    nonisolated static let megabytes = 16
    nonisolated private static var source: URL {
        #if DEBUG
        if let test = UserDefaults.standard.string(forKey: "hadith.source").flatMap(URL.init(string:)) { return test }
        #endif
        return URL(string: "https://audio.mujassir.com/hadith/\(version).db")!
    }
    nonisolated private static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("HadithBooks", isDirectory: true)
    nonisolated private static var file: URL { folder.appendingPathComponent("\(version).db") }
    nonisolated private static var index: URL { folder.appendingPathComponent("\(version)-words.db") }

    /// nil until the books are on the device.
    private(set) var text: HadithText?
    /// 0...1 while downloading.
    private(set) var progress: Double?
    private(set) var error: String?
    /// 0...1 while the index is made. The books can be read meanwhile.
    private(set) var indexing: Double?
    private(set) var canSearch = false
    private var opening: Task<Void, Never>?
    /// Whether the books are on the device, opened or not.
    nonisolated static var isDownloaded: Bool { FileManager.default.fileExists(atPath: file.path) }

    /// Gets everything ready: opens the books, or downloads them, and then makes the index. Safe to call again and again.
    /// In the background it does not download while the connection is in Low Data Mode; someone who opens the books decides that.
    func prepare(inBackground: Bool = false) {
        guard opening == nil else { return }
        error = nil
        opening = Task {
            defer { opening = nil }
            if text == nil { text = await Self.open() }
            if text == nil { await download(inBackground: inBackground) }
            guard let text, !canSearch else { return }
            await makeIndex(of: text)
        }
    }

    nonisolated private static func open() async -> HadithText? {
        guard FileManager.default.fileExists(atPath: file.path) else { return nil }
        guard let text = try? HadithText(file) else {
            try? FileManager.default.removeItem(at: file)
            return nil
        }
        return text
    }

    private func download(inBackground: Bool) async {
        progress = 0
        defer { progress = nil }
        do {
            let loaded = try await Download.file(Self.source, inLowDataMode: !inBackground) { value in
                if self.progress != nil { self.progress = value }
            }
            text = try await Task.detached { try Self.install(loaded) }.value
        } catch let reason as URLError where reason.code != .badServerResponse {
            error = "The download did not finish. Check your internet connection and try again."
        } catch {
            self.error = "The hadith books could not be downloaded. Please try again later."
        }
    }

    /// Checks the file. It only gets its final name when it is whole.
    nonisolated private static func install(_ loaded: URL) throws -> HadithText {
        let fm = FileManager.default
        defer { try? fm.removeItem(at: loaded) }
        let found = SHA256.hash(data: try Data(contentsOf: loaded, options: .mappedIfSafe)).map { String(format: "%02x", $0) }.joined()
        guard found == checksum else { throw CocoaError(.fileReadCorruptFile) }
        try? fm.removeItem(at: folder) // an older version
        try Download.makeFolder(folder)
        try fm.moveItem(at: loaded, to: file)
        return try HadithText(file)
    }

    private func makeIndex(of text: HadithText) async {
        let index = Self.index
        if await Task.detached(operation: { HadithIndex.isWhole(index, for: text) }).value { canSearch = true; return }
        indexing = 0
        defer { indexing = nil }
        let work = Task.detached(priority: .utility) {
            try HadithIndex.build(from: text, into: index) { value in
                Task { @MainActor in if self.indexing != nil { self.indexing = value } }
            }
        }
        // Without it, everything but the search works. The next time Hadith is opened it goes on.
        canSearch = (try? await work.value) != nil
    }

    /// Hadith with the words, or the one named by its book and number: "Bukhari 52".
    func find(_ query: String) async -> [HadithEntry] {
        guard let text else { return [] }
        let index = canSearch ? Self.index : nil
        return await Task.detached(priority: .userInitiated) {
            if let id = Self.named(query, in: text) { return text.entries([id]) }
            return index.map { text.entries(HadithIndex.find([query], in: $0)) } ?? []
        }.value
    }

    /// For Ask AI: the best sahih and hasan hadith for any of these searches. A hadith named by its number comes alone.
    func suggest(_ searches: [String], question: String, limit: Int = 20) async -> [HadithEntry] {
        guard let text else { return [] }
        let index = canSearch ? Self.index : nil
        return await Task.detached(priority: .userInitiated) {
            if let id = Self.named(question, in: text) { return text.entries([id]) }
            return index.map { text.entries(HadithIndex.find(searches, in: $0, sahihAndHasanOnly: true, limit: limit)).filter(\.askable) } ?? []
        }.value
    }

    func isNamed(_ question: String) -> Bool { text.map { Self.named(question, in: $0) != nil } ?? false }

    nonisolated private static func named(_ query: String, in text: HadithText) -> Int? {
        let plain = HadithIndex.plain(query).lowercased().filter { $0.isLetter || $0.isNumber }
        guard let found = plain.wholeMatch(of: /(\D+)(\d+[a-z]{0,2})/) else { return nil }
        let name = String(found.1)
        let book = text.books.first { book in
            [book.slug, book.short, book.en, book.ar, book.ur].contains { HadithIndex.plain($0).lowercased().filter(\.isLetter) == name }
        }
        return book.flatMap { text.id(book: $0.slug, label: String(found.2)) }
    }
}
