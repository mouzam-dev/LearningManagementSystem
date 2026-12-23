import SwiftUI

// Learn Salah's screens: the book's chapters and a chapter, in the look of Learn Arabic. The menu of both screens
// holds the options: the language of the explanations, pronunciation, pictures and notes.

// MARK: - The book

/// A paragraph, heading, Arabic text, picture or note of the book.
struct SalahPassage: Identifiable {
    enum Kind: String { case title, heading, para, note, footnote, arabic, image }

    /// Page and place on it, as in salah-en.json.
    var id: String
    var kind: Kind
    /// The book's own number of a point, or of a footnote.
    var number: Int?
    var arabic: String?
    var pronunciation: String?
    var picture: String?
    var text: SalahText
}

/// A part of a chapter that fits about one page of an 11-inch iPad.
struct SalahTopic: Identifiable {
    /// The place of its first passage.
    var id: String
    var chapter: Int
    /// Its number in the chapter.
    var number: Int
    var name: SalahText
    var passages: [SalahPassage]
    /// The footnotes its passages point to.
    var notes: [SalahPassage]

    var points: Int { passages.count { $0.kind == .para && $0.number != nil } }
    var pictures: Int { passages.count { $0.kind == .image } }
    /// Only pictures with a line under each.
    var isGallery: Bool { chapter == 11 }
    var facts: String {
        [points > 0 ? "\(points) point\(points == 1 ? "" : "s")" : nil, pictures > 0 ? "\(pictures) picture\(pictures == 1 ? "" : "s")" : nil]
            .compactMap { $0 }.joined(separator: " · ")
    }
}

struct SalahChapter: Identifiable {
    var id: Int
    var name: SalahText
    var topics: [SalahTopic]
}

enum SalahBook {
    /// The hadith on the book's cover.
    static let cover = passages(on: 1)[2]
    static let chapters: [SalahChapter] = file.chapters.map { chapter in
        let name = SalahText(en: english["c\(chapter.id)"] ?? chapter.roman, ur: chapter.ur, ro: chapter.roman)
        return SalahChapter(id: chapter.id, name: name, topics: topics(of: chapter.id))
    }
    /// Every lesson in the order of the book.
    static let topics: [SalahTopic] = chapters.flatMap(\.topics)

    /// The first passage of each chapter's lessons, with a name where the book has no heading there or a long one.
    /// Some chapters start in the middle of a page.
    private static let plan: [[(start: String, name: SalahText?)]] = [
        [("3.0", .init(en: "My introduction", ur: "میرا مقدمہ", ro: "Mera muqaddima")),
         ("3.5", .init(en: "The Shaykh’s books on the prayer", ur: "نماز پر شیخ کی کتابیں", ro: "Namaz par Shaikh ki kitaben")),
         ("4.1", .init(en: "Why this edition was made", ur: "یہ ایڈیشن کیوں تیار ہوا", ro: "Yeh edition kyun tayyar hua")),
         ("5.0", .init(en: "About this book", ur: "اس کتاب کے بارے میں", ro: "Is kitab ke bare mein")),
         ("6.0", .init(en: "A du‘a for this work", ur: "اس کام کے لیے دعا", ro: "Is kaam ke liye dua")),
         ("7.0", .init(en: "Words of Shaykh Mashhoor", ur: "شیخ مشہور کے کلمات", ro: "Shaikh Mashhoor ke kalimat")),
         ("9.0", .init(en: "The Shaykh’s handwritten note", ur: "شیخ کی قلمی تحریر", ro: "Shaikh ki qalami tahreer")),
         ("9.2", .init(en: "What the note says", ur: "قلمی تحریر کا ترجمہ", ro: "Qalami tahreer ka tarjuma")),
         ("10.0", .init(en: "Introduction of Shaykh al-Albani", ur: "شیخ البانی کا مقدمہ", ro: "Shaikh Albani ka muqaddima")),
         ("11.0", .init(en: "How this summary is arranged", ur: "یہ خلاصہ کیسے مرتب ہوا", ro: "Yeh khulasa kaise murattab hua")),
         ("11.3", .init(en: "Pillar, condition, obligation and Sunnah", ur: "رکن، شرط، واجب اور سنت", ro: "Rukn, shart, wajib aur sunnat")),
         ("13.0", .init(en: "Following the hadith", ur: "حدیث کی پیروی", ro: "Hadees ki pairwi")),
         ("13.1", .init(en: "The words of Imam Ahmad", ur: "امام احمد کا قول", ro: "Imam Ahmad ka qaul"))],
        [("14.0", nil)],
        [("15.3", nil),
         ("16.1", .init(en: "On a boat or an aeroplane, and sitting", ur: "کشتی اور ہوائی جہاز میں، اور بیٹھ کر نماز", ro: "Kashti aur hawai jahaz mein, aur baith kar namaz")),
         ("17.1", .init(en: "Praying in shoes and on the minbar", ur: "جوتوں میں اور منبر پر نماز", ro: "Jooton mein aur mimbar par namaz")),
         ("18.2", .init(en: "Praying towards a sutrah", ur: "سترہ کی طرف نماز پڑھنا", ro: "Sutrah ki taraf namaz padhna")),
         ("19.2", .init(en: "How high the sutrah is, and graves", ur: "سترہ کی اونچائی، اور قبروں کی طرف نماز", ro: "Sutrah ki oonchai, aur qabron ki taraf namaz")),
         ("20.3", .init(en: "Passing in front of someone praying", ur: "نمازی کے آگے سے گزرنا", ro: "Namazi ke aage se guzarna")),
         ("21.1", .init(en: "Stopping whoever passes in front", ur: "گزرنے والے کو روکنا", ro: "Guzarne wale ko rokna")),
         ("22.0", nil)],
        [("22.3", nil),
         ("23.0", nil),
         ("23.7", nil), ("24.2", .init(en: "Placing the hands, and where", ur: "ہاتھ باندھنا، اور اس کی جگہ", ro: "Haath bandhna, aur us ki jagah")), ("25.1", nil),
         ("25.6", nil)],
        [("26.0", .init(en: "Seeking refuge, and the Bismillah", ur: "تعوذ اور بسم اللہ", ro: "Ta'awwudh aur Bismillah")),
         ("26.9", nil),
         ("27.2", nil),
         ("28.0", nil),
         ("29.0", .init(en: "In every rak‘ah, aloud or quietly", ur: "ہر رکعت میں، بلند یا آہستہ آواز سے", ro: "Har rak'at mein, buland ya aahista awaz se")),
         ("30.0", .init(en: "Tarteel, and prompting the imam", ur: "ترتیل، اور امام کو لقمہ دینا", ro: "Tarteel, aur imam ko luqmah dena"))],
        [("31.0", .init(en: "Going into the ruku‘", ur: "رکوع میں جانا", ro: "Ruku' mein jana")), ("32.0", .init(en: "The back, the head and the words of the ruku‘", ur: "رکوع میں پیٹھ، سر اور ذکر", ro: "Ruku' mein peeth, sar aur zikr")),
         ("33.0", .init(en: "Rising from the ruku‘", ur: "رکوع سے اٹھنا", ro: "Ruku' se uthna")),
         ("33.6", .init(en: "Standing straight after the ruku‘", ur: "رکوع کے بعد سیدھا کھڑا ہونا", ro: "Ruku' ke baad seedha khara hona"))],
        [("34.0", .init(en: "Going down to the sajdah", ur: "سجدے میں جانا", ro: "Sajde mein jana")),
         ("35.0", .init(en: "The position of the sajdah", ur: "سجدے کی کیفیت", ro: "Sajde ki kaifiyat")),
         ("36.0", nil), ("37.0", nil),
         ("37.9", .init(en: "Du‘a between the two sajdahs", ur: "دونوں سجدوں کے درمیان دعا", ro: "Dono sajdon ke darmiyan du'a")),
         ("38.0", .init(en: "Second sajdah, and the sitting of rest", ur: "دوسرا سجدہ، اور جلسۂ استراحت", ro: "Doosra sajdah, aur jalsa-e-istirahat")),
         ("38.9", nil)],
        [("39.0", nil), ("39.7", nil),
         ("40.4", .init(en: "The words of the tashahhud", ur: "تشہد کے الفاظ", ro: "Tashahhud ke alfaz")),
         ("40.9", .init(en: "Blessings upon the Prophet ﷺ", ur: "نبی ﷺ پر درود", ro: "Nabi ﷺ par durood")),
         ("41.1", .init(en: "A shorter wording, and du‘a", ur: "درود کے مختصر الفاظ، اور دعا", ro: "Durood ke mukhtasar alfaz, aur dua"))],
        [("41.4", nil), ("42.2", .init(en: "Qunoot in calamity and in witr", ur: "قنوتِ نازلہ اور قنوتِ وتر", ro: "Qunoot-e-nazilah aur qunoot-e-witr")), ("42.13", .init(en: "The du‘a of qunoot in witr", ur: "قنوتِ وتر کی دعا", ro: "Qunoot-e-witr ki dua")),
         ("43.1", .init(en: "After the du‘a of qunoot", ur: "دعائے قنوت کے بعد", ro: "Dua-e-qunoot ke baad"))],
        [("43.3", nil), ("44.3", nil),
         ("44.7", nil),
         ("45.0", .init(en: "The salam", ur: "سلام پھیرنا", ro: "Salam pherna")),
         ("45.5", .init(en: "The forms of the salam", ur: "سلام کی صورتیں", ro: "Salam ki sooratein")),
         ("45.10", .init(en: "More forms of the salam", ur: "سلام کی مزید صورتیں", ro: "Salam ki mazeed sooratein")),
         ("46.0", .init(en: "Closing words", ur: "اختتامیہ", ro: "Ikhtitamiyah")), ("46.4", nil)],
        [("47.2", .init(en: "From the sutrah to the ruku‘", ur: "سترہ سے رکوع تک", ro: "Sutrah se ruku' tak")),
         ("48.0", .init(en: "From the ruku‘ to the salam", ur: "رکوع سے سلام تک", ro: "Ruku' se salam tak"))],
    ]

    /// The pages of the book. Those after them are its printed index.
    private static let all = (3...48).flatMap(passages(on:))

    private static func topics(of chapter: Int) -> [SalahTopic] {
        let starts = plan.flatMap { $0 }.map(\.start)
        return plan[chapter - 1].enumerated().map { index, part in
            let from = all.firstIndex { $0.id == part.start }!
            let next = starts.firstIndex(of: part.start)! + 1
            let to = next < starts.count ? all.firstIndex { $0.id == starts[next] }! : all.count
            var passages = all[from..<to].filter { $0.kind != .footnote }
            let name = part.name ?? passages[0].text.heading
            // A first heading that only says the lesson's or the chapter's name again.
            if passages[0].kind == .heading, passages.count(where: { $0.kind == .heading }) == 1 || passages[0].text.en.hasPrefix("(") { passages.removeFirst() }
            passages.removeAll { $0.kind == .heading && $0.text.heading.en == name.en }
            // The title of the list of pictures, and its columns.
            if chapter == 11 { passages.removeAll { $0.kind == .heading || $0.kind == .note } }
            let notes = all.filter { note in note.kind == .footnote && passages.contains { $0.points(to: note) } }
            return SalahTopic(id: part.start, chapter: chapter, number: index + 1, name: name, passages: passages, notes: notes)
        }
    }

    private static func passages(on page: Int) -> [SalahPassage] {
        guard let page = file.pages[String(page)].map({ (page, $0) }) else { return [] }
        return zip(page.1.roman, page.1.ur).enumerated().map { index, both in
            let (roman, urdu) = both
            let id = "\(page.0).\(index)"
            let text = SalahText(en: english[id] ?? roman.ur ?? "", ur: urdu.ur ?? "", ro: roman.ur ?? "")
            return SalahPassage(id: id, kind: .init(rawValue: roman.t) ?? .para, number: roman.num ?? roman.n, arabic: roman.ar,
                                pronunciation: roman.roman, picture: roman.file, text: text)
        }
    }

    private static let file: File = Bundle.main.decode("salah.json")
    private static let english: [String: String] = Bundle.main.decode("salah-en.json")

    private struct File: Decodable {
        struct Chapter: Decodable { var id: Int; var ur: String; var roman: String }
        struct Block: Decodable { var t: String; var ur: String?; var ar: String?; var roman: String?; var file: String?; var num: Int?; var n: Int? }
        /// The same paragraphs in Urdu and in Roman Urdu.
        struct Page: Decodable { var ur: [Block]; var roman: [Block] }
        var chapters: [Chapter]
        var pages: [String: Page]
    }
}

// MARK: - Options

enum SalahOption {
    static let pronunciation = "salah.pronunciation"
    static let pictures = "salah.pictures"
    static let notes = "salah.notes"
    static let last = "salah.lesson"
    static let read = "salah.lessons"
}

/// The lessons read, kept as text.
struct SalahRead: RawRepresentable, Equatable {
    var topics: Set<SalahTopic.ID> = []
    init() {}
    init(rawValue: String) { topics = Set(rawValue.split(separator: ",").map(String.init)) }
    var rawValue: String { topics.sorted().joined(separator: ",") }

    func count(_ chapter: SalahChapter) -> Int { chapter.topics.count { topics.contains($0.id) } }
    func has(_ chapter: SalahChapter) -> Bool { count(chapter) == chapter.topics.count }
}

/// The options every screen has in its menu.
private struct SalahOptions: View {
    @AppStorage(SalahLanguage.storageKey) private var language = SalahLanguage.english
    @AppStorage(SalahOption.pronunciation) private var pronunciation = true
    @AppStorage(SalahOption.pictures) private var pictures = true
    @AppStorage(SalahOption.notes) private var notes = true

    var body: some View {
        // Not a Picker: in a menu that leaves out the section's title.
        Section("Explanation Language") {
            choice("English", .english)
            choice("Roman Urdu", .roman)
            choice("Urdu (اردو)", .urdu)
        }
        Section {
            Toggle(isOn: $pronunciation) { Label("Pronunciation", systemImage: "textformat.abc") }
            Toggle(isOn: $pictures) { Label("Pictures", systemImage: "photo") }
            Toggle(isOn: $notes) { Label("Footnotes", systemImage: "text.append") }
        }
    }

    private func choice(_ name: String, _ value: SalahLanguage) -> some View {
        Toggle(name, isOn: Binding(get: { language == value }, set: { _ in
            language = value
            if value == .urdu { SupportOffer.shared.chose(.urdu) }
        }))
    }
}

// MARK: - Text

/// The book's text in the chosen language. `<red>` marks a ruling, `<b>`, `<i>` and `<ar>` are bold, italic and
/// Arabic, and a number like (3) points to a footnote.
private struct SalahRichText: View {
    enum Size { case small, text, title }

    var text: SalahText
    var size = Size.text
    /// nil leaves the colour to the parent, as on the green card.
    var ruling: Color? = Palette.goldDeep
    @AppStorage(SalahLanguage.storageKey) private var language = SalahLanguage.english
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue
    @ScaledMetric(relativeTo: .body) private var unit: CGFloat = 1

    init(_ text: SalahText, size: Size = .text, ruling: Color? = Palette.goldDeep) { (self.text, self.size, self.ruling) = (text, size, ruling) }

    private var isUrdu: Bool { language == .urdu }
    /// Nastaliq looks much smaller than Latin letters of the same size.
    private var points: CGFloat {
        unit * (isUrdu ? [.small: 17, .text: 20, .title: 23] : [.small: 14, .text: 17, .title: 20])[size]!
    }

    var body: some View {
        Text(styled)
            .urdu(isUrdu)
            .lineSpacing(isUrdu ? 2 : 3)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            // Urdu runs from the right, whatever the language of the device.
            .environment(\.layoutDirection, isUrdu ? .rightToLeft : .leftToRight)
    }

    private var styled: AttributedString {
        let face = ArabicFont.resolve(choice)
        // The mark keeps a line that starts with a digit or a quotation mark running the right way.
        var result = AttributedString(isUrdu ? "\u{200F}" : "\u{200E}")
        var open: [String: Int] = [:]
        func add(_ part: Substring) {
            guard !part.isEmpty else { return }
            if open["ar", default: 0] > 0 {
                var piece = face.styled(String(part), size: points + 3)
                piece.languageIdentifier = "ar"
                result += piece
                return
            }
            let isRuling = open["red", default: 0] > 0
            let isBold = size == .title || open["b", default: 0] > 0 || isRuling
            var font = Font.system(size: points, weight: isBold ? .semibold : .regular)
            if open["i", default: 0] > 0, !isUrdu { font = font.italic() }
            var rest = part
            func plain(_ words: Substring) {
                var piece = AttributedString(String(words))
                piece.font = font
                if isRuling, let ruling { piece.foregroundColor = ruling }
                // At full size it reaches into the line below.
                for index in piece.characters.indices where piece.characters[index] == "ﷺ" {
                    piece[index..<piece.characters.index(after: index)].font = .system(size: points * 0.7)
                }
                result += piece
            }
            // Longer numbers in brackets are pages of other books.
            while let match = rest.firstMatch(of: /(?<before>[^\s(])\((?<note>[0-9۰-۹]{1,2})\)/) {
                plain(rest[..<match.before.endIndex])
                var mark = AttributedString("\u{2009}\(String(match.note.compactMap(\.wholeNumberValue).map(String.init).joined()))")
                mark.font = .system(size: unit * 11, weight: .bold)
                mark.baselineOffset = unit * 6
                mark.foregroundColor = Palette.green
                result += mark
                rest = rest[match.range.upperBound...]
            }
            plain(rest)
        }
        var rest = Substring(text[language])
        while let tag = rest.firstMatch(of: /<(\/?)([a-z]+)>/) {
            add(rest[..<tag.range.lowerBound])
            open[String(tag.2), default: 0] += tag.1.isEmpty ? 1 : -1
            rest = rest[tag.range.upperBound...]
        }
        add(rest)
        return result
    }
}

private extension SalahText {
    /// A heading without the book's number before it and the colon after it.
    var heading: SalahText {
        func trim(_ text: String) -> String {
            text.replacing(/^\([0-9۰-۹]+\)\s*/, with: "").trimmingCharacters(in: CharacterSet(charactersIn: ": "))
        }
        return SalahText(en: trim(en), ur: trim(ur), ro: trim(ro))
    }

    /// The line under a picture without the page of the printed book.
    var caption: SalahText {
        func cut(_ text: String) -> String { text.components(separatedBy: " — ").first ?? text }
        return SalahText(en: cut(en), ur: cut(ur), ro: cut(ro))
    }
}

// MARK: - Chapters

extension SalahBook {
    /// The lesson to go on with: the last one opened, or the first one not read after it.
    static func next(last: SalahTopic.ID, read: SalahRead) -> SalahTopic? {
        let from = topics.firstIndex { $0.id == last } ?? 0
        return (topics[from...] + topics[..<from]).first { !read.topics.contains($0.id) }
    }

    /// The lesson marked as in progress: the one to go on with, once the book is begun.
    static func current(last: SalahTopic.ID, read: SalahRead) -> SalahTopic? {
        last.isEmpty && read.topics.isEmpty ? nil : next(last: last, read: read)
    }
}

struct SalahView: View {
    /// The 2D Animation lessons are hidden for now; true brings them back.
    private static let showsAnimation = false

    @AppStorage(SalahOption.last) private var last = ""
    @AppStorage(SalahOption.read) private var read = SalahRead()
    @AppStorage(SalahOption.pronunciation) private var pronunciation = true
    @State private var chapter: SalahChapter.ID?
    @State private var topic: SalahTopic.ID?
    @State private var askReset = false
    @Environment(\.horizontalSizeClass) private var sizeClass

    private let chapters = SalahBook.chapters

    private var next: SalahTopic? { SalahBook.next(last: last, read: read) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                let layout = sizeClass == .regular ? AnyLayout(HStackLayout(alignment: .top, spacing: 16)) : AnyLayout(VStackLayout(spacing: 16))
                layout {
                    cover
                    if let next { goOn(next) }
                }
                if Self.showsAnimation { animation }
                VStack(alignment: .leading, spacing: 2) {
                    Text("The prayer, step by step").font(.title3.weight(.bold)).foregroundStyle(Palette.ink).accessibilityAddTraits(.isHeader)
                    Text("\(chapters.count) chapters · \(SalahBook.topics.count) lessons · \(read.topics.count) read").font(.footnote).foregroundStyle(Palette.muted)
                }
                .padding(.top, 4)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 12)], spacing: 12) {
                    ForEach(chapters) { chapter in
                        Button { open(chapter) } label: { row(chapter) }.buttonStyle(.plain)
                    }
                }
                Text("From the summary of “The Prophet’s Prayer” by Shaykh al-Albani, with pictures prepared by Mahmood ad-Dulaimi.")
                    .font(.footnote).foregroundStyle(Palette.muted).padding(.top, 4)
            }
            .padding(.horizontal, sizeClass == .regular ? 28 : 16)
            .padding(.bottom, 24)
            .frame(maxWidth: sizeClass == .regular ? 1180 : nil)
            .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .navigationTitle("Learn Salah")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    SalahOptions()
                    if !read.topics.isEmpty {
                        Section { Button(role: .destructive) { askReset = true } label: { Label("Start Again", systemImage: "arrow.counterclockwise") } }
                    }
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .navigationDestination(item: $chapter) { SalahChapterView(chapter: SalahBook.chapters[$0 - 1]) }
        .navigationDestination(item: $topic) { SalahTopicView(id: $0) }
        .confirmationDialog("Start the book again?", isPresented: $askReset, titleVisibility: .visible) {
            Button("Start Again", role: .destructive) { (read, last) = (SalahRead(), "") }
        } message: { Text("All lessons are marked as not read.") }
    }

    private var cover: some View {
        HeroCard {
            Text(SalahBook.cover.arabic ?? "").arabicFont(size: 26, relativeTo: .title)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
            if pronunciation, let latin = SalahBook.cover.pronunciation { Text(latin).font(.subheadline.italic()).opacity(0.85) }
            SalahRichText(SalahText(en: "Pray as you have seen me pray. (Bukhari)", ur: SalahBook.cover.text.ur, ro: SalahBook.cover.text.ro), ruling: nil)
            ProgressView(value: Double(read.topics.count), total: Double(SalahBook.topics.count))
                .tint(Palette.gold).padding(.top, 8)
                .accessibilityLabel("\(read.topics.count) of \(SalahBook.topics.count) lessons read")
        }
    }

    /// A chapter of one lesson opens it at once.
    private func open(_ chapter: SalahChapter) {
        if chapter.topics.count == 1 { topic = chapter.topics[0].id } else { self.chapter = chapter.id }
    }

    private func goOn(_ topic: SalahTopic) -> some View {
        Button { self.topic = topic.id } label: {
            HStack(spacing: 14) {
                Image(systemName: "book.fill").font(.title3).foregroundStyle(.white)
                    .frame(width: 48, height: 48).background(Palette.gold.gradient, in: Circle()).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(last.isEmpty ? "Start here" : "Continue").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    SalahRichText(topic.name, size: .title).foregroundStyle(Palette.ink)
                    Text("Chapter \(topic.chapter) · Lesson \(topic.number)").font(.footnote).foregroundStyle(Palette.muted)
                }
                Chevron()
            }
            .card(padding: 16)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }

    private func row(_ chapter: SalahChapter) -> some View {
        let count = chapter.topics.count, done = read.count(chapter)
        return SalahRow(number: "\(chapter.id)", name: chapter.name,
                        facts: "\(count) lesson\(count == 1 ? "" : "s")" + (done > 0 && done < count ? " · \(done) read" : ""), isRead: done == count,
                        isCurrent: SalahBook.current(last: last, read: read)?.chapter == chapter.id,
                        share: done > 0 && done < count ? Double(done) / Double(count) : nil)
    }

    private var animation: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("2D Animation").font(.title3.weight(.bold))
            ForEach(SalahLesson.allCases, id: \.self) { lesson in
                NavigationLink { SalahLessonView(lesson: lesson) } label: {
                    FeatureRow(title: lesson.title, subtitle: lesson.subtitle, symbol: lesson.symbol, tint: lesson == .wudu ? .blue : Palette.green)
                        .card(padding: 14, radius: 18)
                }
                .buttonStyle(.plain)
            }
            Text("A figure moves through each step. These steps follow the Hanafi school.").font(.footnote).foregroundStyle(Palette.muted)
        }
    }
}

/// A chapter or a lesson in a list.
private struct SalahRow: View {
    var number: String
    var name: SalahText
    var facts: String
    var isRead: Bool
    var isCurrent = false
    /// How much of a chapter is read, once it is begun.
    var share: Double?

    var body: some View {
        HStack(spacing: 14) {
            Text(number).font(.headline.monospacedDigit()).foregroundStyle(isCurrent ? .white : Palette.goldDeep)
                .frame(width: 40, height: 40)
                .background(isCurrent ? AnyShapeStyle(Palette.gold.gradient) : AnyShapeStyle(Palette.gold.opacity(0.14)), in: RoundedRectangle(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 3) {
                SalahRichText(name).fontWeight(.medium).foregroundStyle(Palette.ink)
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { status }
                    VStack(alignment: .leading, spacing: 4) { status }
                }
                if let share { ProgressView(value: share).tint(Palette.gold).padding(.top, 4).accessibilityHidden(true) }
            }
            if isRead {
                Image(systemName: "checkmark.circle.fill").font(.title3).foregroundStyle(Palette.green).accessibilityLabel("Read")
            } else {
                Chevron()
            }
        }
        .card(padding: 14, radius: 18)
        .overlay { if isCurrent { RoundedRectangle(cornerRadius: 18).strokeBorder(Palette.gold, lineWidth: 1.5) } }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var status: some View {
        if isCurrent { Badge(text: "In progress", tint: Palette.goldDeep).fixedSize() }
        if !facts.isEmpty { Text(facts).font(.footnote).foregroundStyle(Palette.muted) }
    }
}

// MARK: - A chapter

/// A chapter's lessons.
struct SalahChapterView: View {
    let chapter: SalahChapter
    @AppStorage(SalahOption.last) private var last = ""
    @AppStorage(SalahOption.read) private var read = SalahRead()
    @State private var topic: SalahTopic.ID?
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HeroCard {
                    Text("Chapter \(chapter.id)").font(.caption.weight(.semibold)).opacity(0.8)
                    SalahRichText(chapter.name, size: .title, ruling: nil).accessibilityAddTraits(.isHeader)
                    Text("\(chapter.topics.count) lessons · \(read.count(chapter)) read").font(.footnote).opacity(0.8)
                }
                let current = SalahBook.current(last: last, read: read)?.id
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 12)], spacing: 12) {
                    ForEach(chapter.topics) { topic in
                        Button { self.topic = topic.id } label: {
                            SalahRow(number: "\(topic.number)", name: topic.name, facts: topic.facts, isRead: read.topics.contains(topic.id),
                                     isCurrent: topic.id == current)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(.horizontal, sizeClass == .regular ? 28 : 16)
            .padding(.vertical, 12)
            .frame(maxWidth: sizeClass == .regular ? 1180 : nil)
            .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .navigationTitle("Chapter \(chapter.id)")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    let isRead = read.has(chapter)
                    Button {
                        let ids = chapter.topics.map(\.id)
                        if isRead { read.topics.subtract(ids) } else { read.topics.formUnion(ids) }
                    } label: { Label(isRead ? "Mark Chapter as Not Read" : "Mark Chapter as Read", systemImage: isRead ? "circle" : "checkmark.circle") }
                    SalahOptions()
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .navigationDestination(item: $topic) { SalahTopicView(id: $0) }
    }
}

// MARK: - A lesson

/// The lessons side by side: a swipe or the buttons turn to the next and the previous one, also into another chapter.
struct SalahTopicView: View {
    /// The lesson in view, which changes halfway through a swipe.
    @State private var index: Int?
    /// The lesson the last swipe came to rest on.
    @State private var settled: Int
    @AppStorage(SalahOption.last) private var last = ""
    @AppStorage(SalahOption.read) private var read = SalahRead()
    @Environment(\.dismiss) private var dismiss

    private let topics = SalahBook.topics

    init(id: SalahTopic.ID) {
        let start = SalahBook.topics.firstIndex { $0.id == id } ?? 0
        _index = State(initialValue: start)
        _settled = State(initialValue: start)
    }

    private var current: Int { index ?? settled }
    private var topic: SalahTopic { topics[current] }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal) {
                LazyHStack(spacing: 0) {
                    ForEach(topics.indices, id: \.self) { number in
                        ScrollView {
                            SalahTopicPage(topic: topics[number])
                                .padding(.vertical, 8)
                                .padding(.horizontal, 16)
                        }
                        .scrollBounceBehavior(.basedOnSize)
                        .readableWidth()
                        .containerRelativeFrame(.horizontal)
                    }
                }
                .scrollTargetLayout()
            }
            .scrollTargetBehavior(.paging)
            .scrollPosition(id: $index)
            .scrollIndicators(.hidden)
            .onScrollPhaseChange { _, phase in if phase == .idle { settle() } }
            move
        }
        .dauraScreen(readable: false)
        .navigationTitle("Chapter \(topic.chapter) · Lesson \(topic.number)")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar) // room for the page
        // The bar cannot follow the scrolling of a page inside the pages, so it keeps the screen's colour.
        .toolbarBackground(Palette.canvas, for: .navigationBar)
        .toolbarBackgroundVisibility(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    let isRead = read.topics.contains(topic.id)
                    Button { mark(topic, !isRead) } label: { Label(isRead ? "Mark as Not Read" : "Mark as Read", systemImage: isRead ? "circle" : "checkmark.circle") }
                    SalahOptions()
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .onAppear { last = topic.id }
    }

    private func mark(_ topic: SalahTopic, _ isRead: Bool) {
        if isRead { read.topics.insert(topic.id) } else { read.topics.remove(topic.id) }
    }

    /// Going on from a lesson marks it as read, by swipe as by button.
    private func settle() {
        guard current != settled else { return }
        if current > settled { mark(topics[settled], true) }
        settled = current
        last = topic.id
    }

    private func turn(to next: Int) {
        withAnimation(.snappy) { index = next }
        settle()
    }

    private var move: some View {
        let isEnd = current == topics.count - 1
        return HStack(spacing: 12) {
            Button { turn(to: current - 1) } label: { Text("Previous").frame(maxWidth: .infinity) }
                .secondaryActionStyle().controlSize(.large).disabled(current == 0)
            Button {
                if isEnd {
                    mark(topic, true)
                    dismiss()
                } else {
                    turn(to: current + 1)
                }
            } label: { Text(isEnd ? "Finish" : "Next Lesson").frame(maxWidth: .infinity) }.primaryActionStyle()
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .readableBar(720)
        .background(Palette.canvas)
    }
}

/// What a lesson shows, about as tall as an 11-inch iPad.
struct SalahTopicPage: View {
    /// What is shown together: paragraphs in one card, the rest on its own.
    private struct Part: Identifiable {
        var kind: SalahPassage.Kind
        var passages: [SalahPassage]
        var id: String { passages[0].id }
    }

    let topic: SalahTopic
    @AppStorage(SalahOption.read) private var read = SalahRead()
    @AppStorage(SalahOption.pronunciation) private var pronunciation = true
    @AppStorage(SalahOption.pictures) private var pictures = true
    @AppStorage(SalahOption.notes) private var notes = true
    @AppStorage(SalahLanguage.storageKey) private var language = SalahLanguage.english
    @Environment(\.horizontalSizeClass) private var sizeClass

    /// A number stands where its line starts: on the right in Urdu.
    private var direction: LayoutDirection { language == .urdu ? .rightToLeft : .leftToRight }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            heading
            if topic.isGallery { gallery } else { ForEach(parts(topic.passages.filter { $0.kind != .image || pictures })) { show($0) } }
            if notes, !topic.notes.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    Rectangle().fill(Palette.line).frame(width: 80, height: 1).padding(.bottom, 2)
                    ForEach(topic.notes) { footnote($0) }
                }
                .padding(.horizontal, 14)
                .environment(\.layoutDirection, direction)
            }
        }
        .textSelection(.enabled)
    }

    private func parts(_ passages: [SalahPassage]) -> [Part] {
        var parts: [Part] = []
        for passage in passages {
            if passage.kind == .para || passage.kind == .note, parts.last?.kind == passage.kind {
                parts[parts.count - 1].passages.append(passage)
            } else {
                parts.append(Part(kind: passage.kind, passages: [passage]))
            }
        }
        return parts
    }

    private var heading: some View {
        HStack(spacing: 14) {
            Text("\(topic.chapter).\(topic.number)").font(.headline.monospacedDigit()).foregroundStyle(Palette.goldDeep)
                .padding(.horizontal, 8).frame(minWidth: 44, minHeight: 40).background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                .accessibilityHidden(true)
            SalahRichText(topic.name, size: .title).foregroundStyle(Palette.ink).accessibilityAddTraits(.isHeader)
            if read.topics.contains(topic.id) { Badge(text: "Read") }
        }
        .card(padding: 12, radius: 18)
    }

    @ViewBuilder private func show(_ part: Part) -> some View {
        let first = part.passages[0]
        switch part.kind {
        case .title, .heading:
            SalahRichText(first.text.heading, size: .title).foregroundStyle(Palette.goldDeep)
                .padding(.top, 4)
                .accessibilityAddTraits(.isHeader)
        case .arabic:
            VStack(alignment: .leading, spacing: 8) {
                ArabicVerseText(first.arabic ?? "", size: 25, relativeTo: .title2).foregroundStyle(Palette.ink)
                if pronunciation, let latin = first.pronunciation {
                    Text(latin).font(.subheadline.italic()).foregroundStyle(Palette.goldDeep).fixedSize(horizontal: false, vertical: true)
                }
                Divider()
                SalahRichText(first.text).foregroundStyle(Palette.ink)
            }
            .card(padding: 14, radius: 18)
            .overlay { RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Palette.gold.opacity(0.35)) }
        case .image:
            SalahPicture(file: first.picture ?? "").frame(maxWidth: 420, maxHeight: topic.chapter == 1 ? 700 : 260).frame(maxWidth: .infinity)
        case .footnote, .note:
            VStack(spacing: 4) { ForEach(part.passages) { SalahRichText($0.text, size: .small).foregroundStyle(Palette.muted) } }
                .padding(.horizontal, 14)
        case .para:
            VStack(alignment: .leading, spacing: 10) {
                ForEach(part.passages) { passage in
                    if passage.number != nil, passage.id != first.id { Divider() }
                    point(passage)
                }
            }
            .card(padding: 14, radius: 18)
        }
    }

    private func point(_ passage: SalahPassage) -> some View {
        HStack(alignment: .top, spacing: 12) {
            if let number = passage.number {
                Text("\(number)").font(.caption.weight(.bold).monospacedDigit()).foregroundStyle(Palette.goldDeep)
                    .padding(.horizontal, 5).frame(minWidth: 30, minHeight: 24).background(Palette.gold.opacity(0.14), in: Capsule())
                    .accessibilityLabel("Point \(number)")
            }
            SalahRichText(passage.text).foregroundStyle(Palette.ink)
        }
        // The cases of a point stand under its words.
        .padding(.leading, passage.number == nil && passage.text.ur.hasPrefix("•") ? 42 : 0)
        .environment(\.layoutDirection, direction)
    }

    private func footnote(_ note: SalahPassage) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text("\(note.number ?? 0)").font(.caption.weight(.bold).monospacedDigit()).foregroundStyle(Palette.green)
                .accessibilityLabel("Footnote \(note.number ?? 0)")
            SalahRichText(note.text, size: .small).foregroundStyle(Palette.muted)
        }
        .environment(\.layoutDirection, direction)
    }

    /// The last chapter: each position's picture with its name.
    private var gallery: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: sizeClass == .regular ? 3 : 2), spacing: 12) {
            ForEach(Array(zip(topic.passages, topic.passages.dropFirst())).filter { $0.0.kind == .image }, id: \.0.id) { picture, line in
                VStack(alignment: .leading, spacing: 6) {
                    SalahPicture(file: picture.picture ?? "")
                    SalahRichText(line.text.caption, size: .small).foregroundStyle(Palette.ink)
                }
                .card(padding: 8, radius: 16)
            }
        }
    }
}

private extension SalahPassage {
    /// Whether its text has the mark of a footnote.
    func points(to note: SalahPassage) -> Bool {
        guard let number = note.number else { return false }
        return text.ro.contains("(\(number))") && !text.ro.contains("((\(number))") && kind != .heading
    }
}

private struct SalahPicture: View {
    var file: String

    var body: some View {
        if let image {
            Image(uiImage: image).resizable().scaledToFit()
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .accessibilityHidden(true)
        }
    }

    private var image: UIImage? {
        let name = (file as NSString).deletingPathExtension
        let url = Bundle.main.url(forResource: name, withExtension: "jpg", subdirectory: "salah") ?? Bundle.main.url(forResource: name, withExtension: "jpg")
        return url.flatMap { UIImage(contentsOfFile: $0.path) }
    }
}
