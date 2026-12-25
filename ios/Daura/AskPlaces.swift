import Foundation

// Ask AI (issue #78): the places in the app a question can lead to, and finding them by words on the device.
// The search service (search/ in the repository) sends back only ids. What is shown is always the app's own text.

/// A place in the app that search can open. Its id is the one the service uses (search/contents.mjs).
enum AskPlace: Hashable, Identifiable {
    case ayah(surah: Int, ayah: Int)
    case dua(String)
    /// A chapter of the salah book, or a heading in it: its page and its place on the page, "24-5".
    case salah(chapter: Int, block: String?)
    /// A unit of the Arabic course, or one of its lessons.
    case arabic(unit: String, lesson: Int?)
    case qaida(Int)
    /// A hadith of the six books: "bukhari", "52". The service does not know which there are; the phone finds them itself.
    case hadith(book: String, number: String)

    var id: String {
        switch self {
        case .ayah(let surah, let ayah): "quran:\(surah):\(ayah)"
        case .dua(let slug): "dua:\(slug)"
        case .salah(let chapter, let block): "salah:\(chapter)" + (block.map { ":\($0)" } ?? "")
        case .arabic(let unit, let lesson): "arabic:\(unit)" + (lesson.map { ":\($0)" } ?? "")
        case .qaida(let number): "qaida:\(number)"
        case .hadith(let book, let number): "hadith:\(book):\(number)"
        }
    }

    /// nil when it is not written as one of the ids. Whether the app has the place is up to `AskLibrary.has`.
    init?(id: String) {
        let parts = id.split(separator: ":", omittingEmptySubsequences: false).map(String.init)
        switch (parts.first, parts.count) {
        case ("quran", 3):
            guard let surah = Int(parts[1]), let ayah = Int(parts[2]) else { return nil }
            self = .ayah(surah: surah, ayah: ayah)
        case ("dua", 2): self = .dua(parts[1])
        case ("salah", 2), ("salah", 3):
            guard let chapter = Int(parts[1]) else { return nil }
            self = .salah(chapter: chapter, block: parts.count == 3 ? parts[2] : nil)
        case ("arabic", 2): self = .arabic(unit: parts[1], lesson: nil)
        case ("arabic", 3):
            guard let lesson = Int(parts[2]) else { return nil }
            self = .arabic(unit: parts[1], lesson: lesson)
        case ("qaida", 2):
            guard let number = Int(parts[1]) else { return nil }
            self = .qaida(number)
        case ("hadith", 3): self = .hadith(book: parts[1], number: parts[2])
        default: return nil
        }
    }
}

extension Dua {
    /// Its name in an id: "Entering the mosque" is entering-the-mosque.
    var slug: String {
        title.lowercased().split { !($0.isASCII && ($0.isLetter || $0.isNumber)) }.joined(separator: "-")
    }
}

/// Everything search can find, read once from the app's own files. It never changes after that.
final class AskLibrary: @unchecked Sendable {
    /// The parts of the app someone may search.
    enum Part: CaseIterable { case quran, duas, salah, arabic, qaida }

    let text: MushafText
    let duas: [String: Dua]

    private struct Entry {
        var place: AskPlace
        var part: Part
        var title: Set<String>
        var body: Set<String>
    }
    private let entries: [Entry]
    /// How few entries a word is in: a rare word says more about what is wanted.
    private let weights: [String: Double]
    /// Each ayah's words by their consonants alone, so that spelling and vowels do not matter.
    private let ayat: [[String]]

    private static let loading = Task.detached(priority: .userInitiated) { AskLibrary() }
    static func load() async -> AskLibrary? { await loading.value }

    private init?() {
        guard let text = MushafText() else { return nil }
        self.text = text
        let duas: [Dua] = Bundle.main.decode("duas.json")
        self.duas = Dictionary(duas.map { ($0.slug, $0) }, uniquingKeysWith: { first, _ in first })

        var entries: [Entry] = []
        func add(_ place: AskPlace, _ part: Part, _ title: [String?], _ body: [String?] = []) {
            let title = Set(Self.words(title.compactMap { $0 }.joined(separator: " ")))
            entries.append(Entry(place: place, part: part, title: title, body: Set(Self.words(body.compactMap { $0 }.joined(separator: " "))).subtracting(title)))
        }
        for chapter in text.chapters { add(.ayah(surah: chapter.id, ayah: 1), .quran, [chapter.name, chapter.arabic, "surah"], [chapter.meaning]) }
        for dua in duas { add(.dua(dua.slug), .duas, [dua.title, dua.category, "dua"], [dua.meaning, dua.translit, dua.arabic]) }
        for topic in SalahBook.topics {
            let headings = topic.passages.filter { $0.kind == .heading }.map(\.text)
            add(.salah(chapter: topic.chapter, block: topic.id.replacingOccurrences(of: ".", with: "-")), .salah,
                [topic.name.en, topic.name.ro, topic.name.ur, "namaz"], headings.flatMap { [$0.en, $0.ro, $0.ur] })
        }
        for unit in ArabicCourse.units {
            add(.arabic(unit: unit.id, lesson: nil), .arabic, [unit.title.ar, unit.title.en, unit.title.ur, unit.title.urdu, "arabic"])
            let lessons = ArabicCourse.lessons(unit.id)
            for lesson in unit.lessons {
                let words = lessons.first { $0.n == lesson.n }?.words ?? []
                add(.arabic(unit: unit.id, lesson: lesson.n), .arabic, [lesson.title.ar, lesson.title.en, lesson.title.ur, lesson.title.urdu, "arabic"],
                    words.flatMap { [$0.ar, $0.en, $0.ur, $0.urdu] })
            }
        }
        for lesson in QaidaBook.lessons { add(.qaida(lesson.number), .qaida, [lesson.english, lesson.arabic, "qaida"]) }
        self.entries = entries

        var counts: [String: Int] = [:]
        for entry in entries { for word in entry.title.union(entry.body) { counts[word, default: 0] += 1 } }
        weights = counts.mapValues { log(Double(entries.count + 1) / Double($0)) }
        ayat = (0..<text.verseFirst.count).map { Self.skeleton(text.verseText($0)) }
    }

    // MARK: Places

    func has(_ place: AskPlace) -> Bool {
        switch place {
        case .ayah(let surah, let ayah): text.verseIndex(surah: surah, ayah: ayah) != nil
        case .dua(let slug): duas[slug] != nil
        case .salah(let chapter, let block): block == nil ? SalahBook.chapters.contains { $0.id == chapter } : Self.topic(place) != nil
        case .arabic(let unit, let lesson): ArabicCourse.unit(unit).map { unit in lesson == nil || unit.lessons.contains { $0.n == lesson } } ?? false
        case .qaida(let number): QaidaBook.lessons.contains { $0.number == number }
        // Only the hadith library knows, and only what it found itself is shown.
        case .hadith: false
        }
    }

    /// The lesson of the salah book a place is in. nil for a chapter of several lessons, and for what the book does not have.
    static func topic(_ place: AskPlace) -> SalahTopic? {
        guard case .salah(let chapter, let block) = place else { return nil }
        guard let block else {
            let lessons = SalahBook.chapters.first { $0.id == chapter }?.topics ?? []
            return lessons.count == 1 ? lessons[0] : nil
        }
        func spot(_ text: String, _ separator: Character) -> (Int, Int)? {
            let parts = text.split(separator: separator).compactMap { Int($0) }
            return parts.count == 2 ? (parts[0], parts[1]) : nil
        }
        // The pages after the last lesson are the printed index.
        guard let wanted = spot(block, "-"), wanted.0 <= 48 else { return nil }
        return SalahBook.topics.last { topic in spot(topic.id, ".").map { $0 <= wanted } ?? false }
    }

    /// The places the app has, once each: two headings of the salah book can be in the same lesson.
    func known(_ places: [AskPlace], besides shown: [AskPlace] = []) -> [AskPlace] {
        var screens = Set(shown.map(Self.screen))
        return places.filter { has($0) && screens.insert(Self.screen($0)).inserted }
    }

    private static func screen(_ place: AskPlace) -> String { topic(place).map { "salah \($0.id)" } ?? place.id }

    // MARK: Finding by words

    /// "2:255", or words of the Qur'an as they are recited or written: known for certain, so nothing else is asked.
    func exact(_ question: String) -> [AskPlace] {
        if let match = question.wholeMatch(of: /\s*(\d{1,3})\s*:\s*(\d{1,3})\s*/), let surah = Int(match.1), let ayah = Int(match.2) {
            let place = AskPlace.ayah(surah: surah, ayah: ayah)
            return has(place) ? [place] : []
        }
        let said = Self.skeleton(question)
        guard said.count >= 3 else { return [] }
        // Speech to text can miss a word, so most of the pairs of words must be in the ayah, not all of them.
        let pairs = Set(zip(said, said.dropFirst()).map { "\($0) \($1)" })
        guard pairs.count >= 2 else { return [] }
        var found: [(verse: Int, share: Double)] = []
        for (verse, words) in ayat.enumerated() where words.count >= 3 {
            var hits: Set<String> = []
            for pair in zip(words, words.dropFirst()) {
                let pair = "\(pair.0) \(pair.1)"
                if pairs.contains(pair) { hits.insert(pair) }
            }
            let share = Double(hits.count) / Double(pairs.count)
            if hits.count >= 2, share >= 0.7 { found.append((verse, share)) }
        }
        let best = found.map(\.share).max() ?? 0
        return found.filter { $0.share >= best - 0.01 }.prefix(5).map { .ayah(surah: text.verseSurah[$0.verse], ayah: text.verseAyah[$0.verse]) }
    }

    /// The places whose titles and words fit best, for when the AI is not used.
    func find(_ question: String, in parts: Set<Part>, limit: Int = 5) -> [AskPlace] {
        let wanted = Self.wanted(question)
        guard !wanted.isEmpty else { return [] }
        // A question that names the Qur'an is not answered with an Arabic lesson that teaches the same word.
        let parts = parts.contains(.quran) && !Self.quran.isDisjoint(with: Self.words(question)) ? [.quran] : parts
        var found: [(place: AskPlace, score: Double)] = []
        for entry in entries where parts.contains(entry.part) {
            var score = 0.0, matched = 0
            for choices in wanted {
                let best = choices.map { word -> Double in
                    let weight = weights[word] ?? 5
                    if entry.title.contains(word) { return 3 * weight }
                    if word.count >= 4, entry.title.contains(where: { $0.hasPrefix(word) || ($0.count >= 4 && word.hasPrefix($0)) }) { return 2 * weight }
                    return entry.body.contains(word) ? weight : 0
                }.max() ?? 0
                if best > 0 { matched += 1 }
                score += best
            }
            // Most of the words must be there: one common word says little about a long question.
            if matched * 2 > wanted.count, score > 2 { found.append((entry.place, score)) }
        }
        let best = found.map(\.score).max() ?? 0
        return found.filter { $0.score >= best * 0.5 }.sorted { $0.score == $1.score ? $0.place.id < $1.place.id : $0.score > $1.score }.prefix(limit).map(\.place)
    }

    /// The words of a question that say what it is about, each with other words for the same thing.
    private static func wanted(_ question: String) -> [Set<String>] {
        words(question).filter { !filler.contains($0) }.map { word in same[word].map { $0.union([word]) } ?? [word] }
    }

    /// The question without the words that say nothing about its subject: "Where does the Qur'an speak about patience?" is patience.
    static func subject(_ question: String) -> String {
        question.split { !$0.isLetter && !$0.isNumber && !"'’".contains($0) && !$0.unicodeScalars.contains { $0.properties.isDiacritic } }
            .filter { !words(String($0)).allSatisfy(filler.contains) }.joined(separator: " ")
    }

    static func words(_ text: String) -> [String] {
        // Qur'an is one word, not two.
        let text = text.filter { !"'’ʼ".contains($0) }
        return MushafText.normalize(ArabicSearch.plain(text)).split { !$0.isLetter && !$0.isNumber }.map(String.init)
    }

    /// Arabic words without vowels, and without the letters that are written in one spelling and left out in another.
    private static func skeleton(_ text: String) -> [String] {
        MushafText.normalize(text).split { !$0.isLetter }.compactMap { word in
            let left = word.unicodeScalars.filter { (0x621...0x64A).contains($0.value) && ![0x621, 0x627, 0x648, 0x64A].contains($0.value) }
            return left.isEmpty ? nil : String(String.UnicodeScalarView(left))
        }
    }

    private static let quran = Set(["quran", "قرآن", "القرآن", "ayah", "ayat", "verse", "verses", "آیت", "آية"].flatMap(words))

    private static let filler = Set("""
        a an the of to in on for is are am i my me do does what which where when how who say says said about with and or it that this from learn find show tell lesson quran speak speaks talk talks mention mentions mentioned ayah ayat verse verses \
        ki ka ke ko mein me main hai hain kya kahan kaise kaun se si sa par aur ya wo ye kar karna karne parhte parhna parhein rakhein sabaq \
        کی کا کے کو میں ہے ہیں کیا کہاں کیسے کون سے سی سا پر اور یا وہ یہ کر کرنا کرنے پڑھتے پڑھنا پڑھیں رکھیں سبق قرآن آیت \
        ما ماذا اين كيف من في عن على الى هل اقول هو هي او القرآن اية
        """.split(separator: " ").flatMap { words(String($0)) })

    /// Words people use for the same thing in English, Roman Urdu, Urdu and Arabic.
    private static let same: [String: Set<String>] = {
        let groups = """
            travel travelling traveling journey trip safar سفر السفر riding setting
            sleep sleeping bed sona sone سونے سونا النوم نوم
            waking wake uthne jagne جاگنے الاستيقاظ
            eating eat food khana khane کھانا کھانے الطعام الاكل طعام
            mosque masjid مسجد المسجد
            toilet bathroom washroom بیت الخلاء الخلاء
            house home ghar گھر المنزل البيت
            parents mother father walidain والدین الوالدين
            dua duas supplication دعا دعاء
            namaz prayer salah salat نماز الصلاة
            hand hands haath hath ہاتھ اليد
            bow bowing ruku rukoo رکوع الركوع
            prostration sajda sajdah sujood سجدہ السجود
            shopping shop market dukan bazaar دکان التسوق
            knowledge ilm studying parhai علم العلم
            tashdeed shaddah shadda تشدید التشديد
            sukoon sukun sakin ساکن السكون الساكنة
            """
        var same: [String: Set<String>] = [:]
        for line in groups.split(separator: "\n") {
            let group = Set(words(String(line)))
            for word in group { same[word, default: []].formUnion(group) }
        }
        return same
    }()
}
