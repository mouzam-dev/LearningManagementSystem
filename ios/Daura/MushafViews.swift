import CoreText
import SwiftUI
import UIKit

// Indo-Pak mushaf pages drawn from the Quranic Universal Library's page layouts (qul.tarteel.ai):
// each page lists its lines, and each line the range of words on it, so the app sets every page
// line for line like the printed book, in the Indo-Pak Nastaleeq font. Everything is bundled and offline.

enum MushafKind: String, CaseIterable, Identifiable {
    case fifteen = "15"
    case sixteen = "16"
    case madinah = "madinah"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .fifteen: "15-Line Mushaf"
        case .sixteen: "16-Line Mushaf"
        case .madinah: "Madinah Mushaf"
        }
    }

    var detail: String {
        switch self {
        case .fifteen: "Indo-Pak · Qudratullah · 610 pages"
        case .sixteen: "Indo-Pak · Taj Company · 548 pages"
        case .madinah: "Uthmani · King Fahd Complex · 604 pages"
        }
    }

    var symbol: String {
        switch self {
        case .fifteen: "book.closed.fill"
        case .sixteen: "books.vertical.fill"
        case .madinah: "book.pages.fill"
        }
    }

    var tint: Color {
        switch self {
        case .fifteen: Palette.green
        case .sixteen: Palette.goldDeep
        case .madinah: Color(red: 0.16, green: 0.42, blue: 0.52)
        }
    }

    /// The Indo-Pak mushafs are set in the app's Indo-Pak font; the Madinah one in its own lettering.
    var isIndoPak: Bool { self != .madinah }
    var resource: String { "mushaf-\(rawValue)" }
    var pageKey: String { "mushaf.\(rawValue).page" }
    var bookmarksKey: String { "mushaf.\(rawValue).bookmarks" }
}

enum MushafFont {
    static let name = "AlQuranIndoPakbyQuranWBW"
    private static var registered = false

    /// The font ships in the app bundle and is registered on first use, so no Info.plist entry is needed.
    static func register() {
        guard !registered else { return }
        registered = true
        guard UIFont(name: name, size: 12) == nil,
              let url = Bundle.main.url(forResource: "IndoPakNastaleeq", withExtension: "ttf") else { return }
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
    }
}

struct MushafChapter: Identifiable {
    let id: Int
    let name: String
    let arabic: String
    let ayahs: Int
    let meaning: String

    /// Its name as Urdu writes it, such as سورۃ البقرہ: the Arabic name in Urdu's own letters.
    var urdu: String {
        let name = switch id {
        case 20: "طٰہٰ"
        case 36: "یٰسٓ"
        default: String(arabic.map { Self.urduLetters[$0] ?? $0 })
        }
        return "سورۃ \(name)"
    }

    private static let urduLetters: [Character: Character] = [
        "ة": "ہ", "ه": "ہ", "ي": "ی", "ى": "یٰ", "ك": "ک", "أ": "ا", "إ": "ا",
    ]
}

struct MushafLine {
    enum Kind: Int { case ayah = 0, surahName = 1, basmallah = 2 }
    let kind: Kind
    let centered: Bool
    let first: Int
    let last: Int
    let surah: Int
}

/// The Qur'an's words in Indo-Pak script, with where each ayah starts, the surahs and the juz.
final class MushafText {
    let words: [String]
    let verseSurah: [Int]
    let verseAyah: [Int]
    let verseFirst: [Int]
    let chapters: [MushafChapter]
    /// Juz number, surah and ayah where each juz starts.
    let juz: [(juz: Int, surah: Int, ayah: Int)]
    private let chapterStart: [Int]

    private struct File: Decodable {
        let words: [String]
        let verses: [[Int]]
        let chapters: [Row]
        let juz: [[Int]]

        struct Row: Decodable {
            let id: Int, name: String, arabic: String, ayahs: Int, meaning: String
            init(from decoder: Decoder) throws {
                var row = try decoder.unkeyedContainer()
                id = try row.decode(Int.self)
                name = try row.decode(String.self)
                arabic = try row.decode(String.self)
                ayahs = try row.decode(Int.self)
                meaning = try row.decode(String.self)
            }
        }
    }

    init?() {
        guard let url = Bundle.main.url(forResource: "mushaf-text", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return nil }
        words = file.words
        verseSurah = file.verses.map { $0[0] }
        verseAyah = file.verses.map { $0[1] }
        verseFirst = file.verses.map { $0[2] }
        chapters = file.chapters.map { MushafChapter(id: $0.id, name: $0.name, arabic: $0.arabic, ayahs: $0.ayahs, meaning: $0.meaning) }
        juz = file.juz.map { ($0[0], $0[1], $0[2]) }
        var start = Array(repeating: 0, count: 116)
        for index in stride(from: verseSurah.count - 1, through: 0, by: -1) { start[verseSurah[index]] = index }
        chapterStart = start
    }

    func word(_ id: Int) -> String { words.indices.contains(id - 1) ? words[id - 1] : "" }

    /// The ayah a word belongs to, as an index into the verse arrays.
    func verseIndex(forWord id: Int) -> Int {
        var low = 0, high = verseFirst.count - 1
        while low < high {
            let mid = (low + high + 1) / 2
            if verseFirst[mid] <= id { low = mid } else { high = mid - 1 }
        }
        return low
    }

    func verseIndex(surah: Int, ayah: Int) -> Int? {
        guard (1...114).contains(surah), let chapter = chapter(surah), (1...chapter.ayahs).contains(ayah) else { return nil }
        return chapterStart[surah] + ayah - 1
    }

    func chapter(_ id: Int) -> MushafChapter? { chapters.indices.contains(id - 1) ? chapters[id - 1] : nil }

    func reference(_ verse: Int) -> String {
        "\(chapter(verseSurah[verse])?.name ?? "") \(verseSurah[verse]):\(verseAyah[verse])"
    }

    /// The ayah for copying: without the font's private ayah-number glyphs.
    func plainVerse(_ verse: Int) -> String {
        let cleaned = String(String.UnicodeScalarView(verseText(verse).unicodeScalars.filter { !(0xE000...0xF8FF).contains($0.value) }))
        return cleaned.trimmingCharacters(in: .whitespaces) + " (\(reference(verse)))"
    }

    /// The ayah's words, the last being its end sign.
    /// The numbers of an ayah's words, with the ayah-end sign.
    func wordRange(_ verse: Int) -> Range<Int> {
        verseFirst[verse]..<(verse + 1 < verseFirst.count ? verseFirst[verse + 1] : words.count + 1)
    }

    func verseWords(_ verse: Int) -> [String] {
        wordRange(verse).map { word($0) }
    }

    func verseText(_ verse: Int) -> String {
        verseWords(verse).joined(separator: " ")
    }

    /// Arabic without harakat, Qur'anic marks or the font's private glyphs, with letter variants folded,
    /// so a search for "الرحمن" finds "الرَّحْمٰنِ".
    static func normalize(_ text: String) -> String {
        var out = String.UnicodeScalarView()
        var lastSpace = true
        for scalar in text.unicodeScalars {
            let value = scalar.value
            if (0x064B...0x065F).contains(value) || value == 0x0670 || (0x06D6...0x06ED).contains(value)
                || (0x08D3...0x08FF).contains(value) || value == 0x0640 || (0xE000...0xF8FF).contains(value)
                || value == 0x200C || value == 0x200D || value == 0x200F {
                continue
            }
            let folded: Unicode.Scalar
            switch value {
            case 0x0622, 0x0623, 0x0625, 0x0671, 0x0672, 0x0673: folded = "\u{0627}"
            case 0x06CC, 0x0649, 0x06D2, 0x0626, 0x06D0: folded = "\u{064A}"
            case 0x06A9: folded = "\u{0643}"
            case 0x06C1, 0x06BE, 0x0629, 0x06C3, 0x06D5: folded = "\u{0647}"
            case 0x0624: folded = "\u{0648}"
            default: folded = scalar
            }
            if CharacterSet.whitespacesAndNewlines.contains(folded) {
                if !lastSpace { out.append(" ") }
                lastSpace = true
            } else {
                out.append(folded)
                lastSpace = false
            }
        }
        return String(out).trimmingCharacters(in: .whitespaces)
    }
}

/// The Madinah Mushaf's words, numbered like `MushafText`'s, so ayat, bookmarks, search and recitation work the same:
/// each in the King Fahd Complex's Hafs spelling, and as drawn by its page's own font (QPC V2).
final class MadinahWords {
    static let fontName = "KFGQPCHAFSUthmanicScript-Regula"
    let hafs: [String]
    let glyphs: [String]

    private struct File: Decodable {
        let hafs: [String]
        let glyphs: [String]
    }

    init?() {
        guard let url = Bundle.main.url(forResource: "mushaf-madinah-words", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return nil }
        hafs = file.hafs
        glyphs = file.glyphs
    }

    func hafs(_ id: Int) -> String { hafs.indices.contains(id - 1) ? hafs[id - 1] : "" }
    func glyph(_ id: Int) -> String { glyphs.indices.contains(id - 1) ? glyphs[id - 1] : "" }
}

/// One mushaf's pages: which lines each page has and which words each line holds.
final class MushafLayout {
    let pages: Int
    let linesPerPage: Int
    let lines: [[MushafLine]]
    /// The first word on each page, for finding the page an ayah is on.
    private let pageFirstWord: [Int]
    private let surahPages: [Int]

    private struct File: Decodable {
        let pages: Int
        let lines: Int
        let rows: [[Int]]
    }

    init?(_ kind: MushafKind) {
        guard let url = Bundle.main.url(forResource: kind.resource, withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let file = try? JSONDecoder().decode(File.self, from: data) else { return nil }
        pages = file.pages
        linesPerPage = file.lines
        var grouped = Array(repeating: [MushafLine](), count: file.pages)
        var surahPages = Array(repeating: 1, count: 116)
        for row in file.rows {
            let line = MushafLine(kind: MushafLine.Kind(rawValue: row[2]) ?? .ayah, centered: row[3] == 1,
                                  first: row[4], last: row[5], surah: row[6])
            grouped[row[0] - 1].append(line)
            if line.kind == .surahName, (1...114).contains(line.surah) { surahPages[line.surah] = row[0] }
        }
        lines = grouped
        self.surahPages = surahPages
        var firsts: [Int] = []
        var carry = 1
        for page in grouped {
            if let first = page.first(where: { $0.kind == .ayah })?.first { carry = first }
            firsts.append(carry)
        }
        pageFirstWord = firsts
    }

    func page(forWord id: Int) -> Int {
        var low = 0, high = pageFirstWord.count - 1
        while low < high {
            let mid = (low + high + 1) / 2
            if pageFirstWord[mid] <= id { low = mid } else { high = mid - 1 }
        }
        return low + 1
    }

    func page(forSurah surah: Int) -> Int { surahPages.indices.contains(surah) ? surahPages[surah] : 1 }

    func firstWord(onPage page: Int) -> Int { pageFirstWord[max(0, min(pages - 1, page - 1))] }
}

@Observable @MainActor
final class MushafModel {
    static let shared = MushafModel()

    var text: MushafText?
    var layouts: [MushafKind: MushafLayout] = [:]
    var madinah: MadinahWords?
    var failed = false
    @ObservationIgnored private var sizes: [String: CGFloat] = [:]
    @ObservationIgnored private var hangs: [String: CGFloat] = [:]
    @ObservationIgnored private var searchIndex: [String]?

    func loadText() async {
        if text == nil { text = await Task.detached { MushafText() }.value }
    }

    func loadMadinahWords() async {
        if madinah == nil { madinah = await Task.detached { MadinahWords() }.value }
    }

    func load(_ kind: MushafKind) async {
        MushafFont.register()
        await loadText()
        // The words before the layout: the pages show as soon as the layout is there.
        if kind == .madinah { await loadMadinahWords() }
        if layouts[kind] == nil { layouts[kind] = await Task.detached { MushafLayout(kind) }.value }
        failed = text == nil || layouts[kind] == nil || (kind == .madinah && madinah == nil)
    }

    /// One font size per page: the largest at which the page's widest line still fits.
    func fontSize(_ kind: MushafKind, page: Int, width: CGFloat, lineHeight: CGFloat) -> CGFloat {
        // A Madinah page is measured in its own font once that is downloaded, which then draws 8% larger.
        let pageFont = kind.isIndoPak ? nil : MadinahFont.shared.uiFont(page: page, size: 20)
        let key = "\(kind.rawValue)-\(page)-\(Int(width))-\(Int(lineHeight))-\(pageFont != nil)"
        if let size = sizes[key] { return size }
        _ = ArabicFont.available // registers the Madinah font
        let fontName = kind.isIndoPak ? MushafFont.name : MadinahWords.fontName
        guard let text, let layout = layouts[kind], let font = pageFont ?? UIFont(name: fontName, size: 20) else { return 18 }
        var widest: CGFloat = 1
        for line in layout.lines[page - 1] where line.kind == .ayah && line.first > 0 {
            var lineWidth: CGFloat = 0
            for id in line.first...line.last {
                let word = kind.isIndoPak ? text.word(id) : pageFont != nil ? madinah?.glyph(id) ?? "" : madinah?.hafs(id) ?? ""
                lineWidth += (word as NSString).size(withAttributes: [.font: font]).width * (pageFont != nil ? 1.08 : 1)
            }
            lineWidth += (line.first..<max(line.first, line.last)).reduce(0) { $0 + 20 * max(0.18, hang(kind, $1)) }
            widest = max(widest, lineWidth)
        }
        let size = min(20 * width * 0.93 / widest, lineHeight * 0.62)
        sizes[key] = size
        return size
    }

    /// The words to mark at a point of a page, by the same measures as `MushafPageView`; nil beside the text.
    func marked(_ kind: MushafKind, page: Int, at point: CGPoint, in space: CGSize) -> Range<Int>? {
        guard let text, let layout = layouts[kind] else { return nil }
        let inner = CGSize(width: space.width - 44, height: space.height - 76), lines = layout.lines[page - 1]
        let short = lines.count < layout.linesPerPage - 3
        let height = short ? min(inner.height / CGFloat(lines.count + 2), inner.height / CGFloat(layout.linesPerPage) * 1.45) : inner.height / CGFloat(layout.linesPerPage)
        let top = 36 + (short ? (inner.height - height * CGFloat(lines.count)) / 2 : 0)
        let index = Int(((point.y - top) / height).rounded(.down)), width = inner.width - 16
        guard lines.indices.contains(index), lines[index].kind == .ayah, lines[index].first > 0 else { return nil }
        let line = lines[index], ids = Array(line.first...max(line.first, line.last))
        let size = fontSize(kind, page: page, width: width, lineHeight: height)
        let pageFont = kind.isIndoPak ? nil : MadinahFont.shared.uiFont(page: page, size: 20)
        guard let font = pageFont ?? UIFont(name: kind.isIndoPak ? MushafFont.name : MadinahWords.fontName, size: 20) else { return nil }
        let widths = ids.map { id -> CGFloat in
            let word = kind.isIndoPak ? text.word(id) : pageFont != nil ? madinah?.glyph(id) ?? "" : madinah?.hafs(id) ?? ""
            return (word as NSString).size(withAttributes: [.font: font]).width * (pageFont != nil ? 1.08 : 1) * size / 20 + 2
        }
        let words = widths.reduce(0, +), spaces = CGFloat(max(1, ids.count - 1))
        let gap = line.centered ? size * 0.28 : max(0, (width - words) / spaces)
        // From the right edge of the text.
        var end = line.centered ? (width - words - gap * (spaces)) / 2 : 0
        let x = 30 + width - point.x
        for (id, wide) in zip(ids, widths) {
            end += wide + gap
            if x < end - gap / 2 { return markedPair(id, line: ids, text: text) }
        }
        return markedPair(line.last, line: ids, text: text)
    }

    /// How far a word's pause mark hangs over its left edge, for a font of one point. It is kept off the next word.
    /// A downloaded Madinah page has its marks within its words.
    func hang(_ kind: MushafKind, _ id: Int) -> CGFloat {
        guard kind.isIndoPak, let word = text?.word(id) else { return 0 }
        if let hang = hangs[word] { return hang }
        guard let font = UIFont(name: MushafFont.name, size: 20) else { return 0 }
        let line = CTLineCreateWithAttributedString(NSAttributedString(string: word, attributes: [.font: font]))
        let hang = max(0, -CTLineGetImageBounds(line, nil).minX) / 20
        hangs[word] = hang
        return hang
    }

    /// Normalized text of every ayah, built once in the background.
    func verseSearchIndex() async -> [String] {
        if let searchIndex { return searchIndex }
        guard let text else { return [] }
        let built = await Task.detached { (0..<text.verseFirst.count).map { MushafText.normalize(text.verseText($0)) } }.value
        searchIndex = built
        return built
    }
}

// MARK: - Reader

struct MushafReaderView: View {
    let kind: MushafKind
    @State private var page: Int?
    @State private var highlight: Int?
    @State private var showIndex = false
    @State private var showSearch = false
    @State private var isReading = false
    /// Reading Mode opens with the reader.
    @State private var opensReading: Bool
    /// The ayah it begins at, marked, when it opens so.
    @State private var begin: Int?
    @State private var practice: QuranPractice?
    @AppStorage private var savedPage: Int
    @AppStorage private var bookmarksRaw: String
    /// Bookmarked ayat, shared by both mushafs since they hold the same ayat.
    @AppStorage("mushaf.ayahBookmarks") private var ayahBookmarksRaw = ""

    private let startSurah: Int?
    private let startVerse: Int?
    /// The pages go with the recitation: it was started here, or the reader was opened to listen.
    @State private var follows: Bool
    /// The page is where the user reads, and not where the reciter has brought it.
    @State private var reads: Bool
    /// The reader's size, to set two pages side by side on a wide iPad screen.
    @State private var readerSize = CGSize.zero
    /// When the pager last appeared or was rebuilt: until it has scrolled to the page, it reports the first one.
    @State private var pagerShown = Date.distantPast
    @Environment(\.horizontalSizeClass) private var sizeClass
    private var model: MushafModel { .shared }
    private var audio: MushafAudio { .shared }
    private var follower: MushafReciteFollower { .shared }

    /// Opens at the page last read, or at the start of a surah when one is given.
    /// `listeningTo`: the ayah where the recitation is or was, which leaves the reading place as it is.
    /// `reading`: at once in Reading Mode.
    init(kind: MushafKind, startSurah: Int? = nil, listeningTo startVerse: Int? = nil, reading: Bool = false) {
        self.kind = kind
        self.startSurah = startSurah
        self.startVerse = startVerse
        _follows = State(initialValue: startVerse != nil)
        _reads = State(initialValue: startVerse == nil)
        _opensReading = State(initialValue: reading)
        _highlight = State(initialValue: startVerse)
        _savedPage = AppStorage(wrappedValue: 1, kind.pageKey)
        _bookmarksRaw = AppStorage(wrappedValue: "", kind.bookmarksKey)
        let saved = max(1, UserDefaults.standard.integer(forKey: kind.pageKey))
        let start = startSurah.flatMap { MushafModel.shared.layouts[kind]?.page(forSurah: $0) }
        _page = State(initialValue: start ?? saved)
    }

    /// The word being recited, by the chosen reciter or by the user.
    private var activeWord: Int? {
        if follower.active { return follower.word }
        return audio.state == .idle ? nil : audio.word
    }

    private var bookmarks: [Int] { bookmarksRaw.split(separator: ",").compactMap { Int($0) }.sorted() }
    private var ayahBookmarks: [Int] { ayahBookmarksRaw.split(separator: ",").compactMap { Int($0) }.sorted() }
    private var current: Int { page ?? savedPage }

    /// A wide iPad screen shows two pages at once, like the open printed mushaf: the odd page on the right.
    private var isSpread: Bool {
        sizeClass == .regular && readerSize.width > readerSize.height && readerSize.width >= 700
    }

    /// The spread on screen, as `page` is the page: spread 1 is pages 1 and 2.
    private var spreadPosition: Binding<Int?> {
        Binding(
            get: { (current + 1) / 2 },
            set: { spread in
                let now = (current + 1) / 2
                // A swipe turns one spread. A bigger jump comes from the window changing width mid-turn
                // (the sidebar, Split View, Stage Manager), which would lose the reader's place.
                guard let spread, spread != now, abs(spread - now) == 1, Date().timeIntervalSince(pagerShown) > 0.6 else { return }
                turned()
                page = spread * 2 - 1
            }
        )
    }

    /// The page on screen in single pages; like `spreadPosition`, it only takes one page at a time from a swipe.
    private var pagePosition: Binding<Int?> {
        Binding(
            get: { current },
            set: { value in
                guard let value, value != current, abs(value - current) == 1, Date().timeIntervalSince(pagerShown) > 0.6 else { return }
                turned()
                page = value
            }
        )
    }

    /// Rebuilds the pages when the reader's width changes, so they open again at the page being read.
    private var widthKey: Int { Int(readerSize.width.rounded()) }

    var body: some View {
        Group {
            if let text = model.text, let layout = model.layouts[kind] {
                pages(text: text, layout: layout)
            } else if model.failed {
                ContentUnavailableView("Mushaf unavailable", systemImage: "book.closed",
                                       description: Text("The mushaf files are missing from this build."))
            } else {
                LoadingState(text: "Opening the mushaf…")
            }
        }
        .dauraScreen(readable: false)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .toolbar {
            ToolbarItem(placement: .principal) { titleView }
            ToolbarItemGroup(placement: .topBarTrailing) {
                QuranMoreMenu(title: "Search the Mushaf", symbol: "magnifyingglass", surah: currentSurah, action: { showSearch = true }, open: { practice = $0 })
                Button { showIndex = true } label: { Image(systemName: "list.bullet") }
                    .accessibilityLabel("Surahs, juz and bookmarks")
                Button { toggleBookmark() } label: {
                    Image(systemName: bookmarks.contains(current) ? "bookmark.fill" : "bookmark")
                }
                .accessibilityLabel(bookmarks.contains(current) ? "Remove bookmark" : "Bookmark this page")
                .sensoryFeedback(.selection, trigger: bookmarksRaw + ayahBookmarksRaw)
            }
        }
        .navigationDestination(item: $practice) { $0.screen }
        // Nothing to see until Reading Mode is over it.
        .overlay { if opensReading { Palette.canvas.ignoresSafeArea() } }
        .fullScreenCover(isPresented: $isReading) {
            if let text = model.text, let layout = model.layouts[kind] {
                // The page is kept as it goes, and shown here once Reading Mode closes.
                MushafReadingView(kind: kind, text: text, layout: layout, start: current, begin: begin.map { ReadingAyah.begin(in: $0, text: text) }) { savedPage = $0 }
            }
        }
        .onChange(of: isReading) { _, reading in
            if !reading { ReadingAyah.isOpen = false; begin = nil; page = savedPage }
        }
        .sheet(isPresented: $showIndex) {
            if let text = model.text, let layout = model.layouts[kind] {
                MushafIndexSheet(kind: kind, text: text, layout: layout, bookmarks: bookmarks,
                                 ayahBookmarks: ayahBookmarks, current: current) { target, verse in
                    highlight = verse
                    read()
                    page = target
                }
            }
        }
        .sheet(isPresented: $showSearch) {
            if let text = model.text, let layout = model.layouts[kind] {
                MushafSearchSheet(text: text, layout: layout) { target, verse in
                    highlight = verse
                    read()
                    page = target
                }
            }
        }
        .task {
            UserDefaults.standard.set(kind.rawValue, forKey: QuranResume.readerKey)
            await model.load(kind)
            if let startSurah, let layout = model.layouts[kind] { page = layout.page(forSurah: startSurah) }
            if let startVerse, let text = model.text, let layout = model.layouts[kind] { page = layout.page(forWord: text.verseFirst[startVerse]) }
            guard opensReading, let text = model.text, let layout = model.layouts[kind], let verse = QuranResume.verse(in: text, layout: layout) else { opensReading = false; return }
            await openReading {
                page = layout.page(forWord: ReadingAyah.begin(in: verse, text: text))
                begin = verse
                startReading()
            }
        }
        .onChange(of: activeWord) { _, word in
            // The user's own voice is reading.
            if follower.active { reads = true }
            guard follows || follower.active, let word, let layout = model.layouts[kind] else { return }
            let target = layout.page(forWord: word)
            if target != current { withAnimation(.snappy) { page = target } }
        }
        .onChange(of: audio.state) { old, new in
            if old == .idle || old == .paused, new == .loading || new == .playing { listen() }
        }
        // The recitation keeps playing after leaving the page, like music; stop it from the bar or the lock screen.
        .onDisappear { follower.stop() }
        .alert("Recitation", isPresented: Binding(
            get: { audio.error != nil || follower.error != nil },
            set: { if !$0 { audio.error = nil; follower.error = nil } }
        )) {
            if follower.error != nil {
                Button("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
            Button("OK", role: .cancel) {}
        } message: {
            Text(follower.error ?? audio.error ?? "")
        }
        .onChange(of: page) { _, value in
            if reads, let value { savedPage = value }
        }
    }

    private func pages(text: MushafText, layout: MushafLayout) -> some View {
        Group {
            if isSpread {
                spreads(text: text, layout: layout)
            } else {
                singlePages(text: text, layout: layout)
            }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { readerSize = $0 }
        // Arabic order: page 1 sits on the right and the next page comes in from the left.
        .environment(\.layoutDirection, .rightToLeft)
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                if let highlight, activeWord == nil {
                    ayahBar(text: text, verse: highlight)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
                TranslationCard(text: text)
                MushafControls(text: text, startVerse: startVerse(text: text, layout: layout))
                    .besideReadingButton(startReading)
            }
            .readingButton(startReading)
            .readableBar()
            .padding(.bottom, 4)
        }
    }

    private func singlePages(text: MushafText, layout: MushafLayout) -> some View {
        ScrollViewReader { proxy in
        ScrollView(.horizontal) {
            LazyHStack(spacing: 0) {
                ForEach(1...layout.pages, id: \.self) { number in
                    pageView(number, text: text, layout: layout)
                        .containerRelativeFrame(.horizontal)
                        .id(number)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: pagePosition)
        .scrollIndicators(.hidden)
        .onAppear { settle(proxy, at: current) }
        }
        .id(widthKey)
    }

    /// A new pager can open at its first page instead of the one asked for: so it is taken there once it is on
    /// screen, and what it reports meanwhile is ignored.
    private func settle(_ proxy: ScrollViewProxy, at target: Int) {
        pagerShown = Date()
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(60))
            proxy.scrollTo(target)
        }
    }

    /// Two pages side by side, each in the printed page's shape, turned a spread at a time.
    private func spreads(text: MushafText, layout: MushafLayout) -> some View {
        ScrollViewReader { proxy in
        ScrollView(.horizontal) {
            LazyHStack(spacing: 0) {
                ForEach(1...max(1, (layout.pages + 1) / 2), id: \.self) { spread in
                    HStack(spacing: 0) {
                        // In this right-to-left row the first page is on the right.
                        ForEach([spread * 2 - 1, spread * 2].filter { $0 <= layout.pages }, id: \.self) { number in
                            pageView(number, text: text, layout: layout)
                                .aspectRatio(0.68, contentMode: .fit)
                        }
                    }
                    .overlay {
                        // The fold between the pages.
                        LinearGradient(colors: [.black.opacity(0), .black.opacity(0.1), .black.opacity(0)],
                                       startPoint: .leading, endPoint: .trailing)
                            .frame(width: 36)
                            .allowsHitTesting(false)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                    .shadow(color: .black.opacity(0.12), radius: 14, y: 4)
                    .padding(.vertical, 12)
                    .padding(.horizontal, 24)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .containerRelativeFrame(.horizontal)
                    .id(spread)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: spreadPosition)
        .scrollIndicators(.hidden)
        .onAppear { settle(proxy, at: (current + 1) / 2) }
        }
        .id(widthKey)
    }

    private func pageView(_ number: Int, text: MushafText, layout: MushafLayout) -> MushafPageView {
        MushafPageView(kind: kind, page: number, text: text, layout: layout,
                       highlight: highlight ?? activeWord.map { text.verseIndex(forWord: $0) },
                       activeWord: activeWord,
                       bookmarkedVerses: Set(ayahBookmarks),
                       pageBookmarked: bookmarks.contains(number),
                       onAction: { handle($0, text: text) }) { word in
            let verse = text.verseIndex(forWord: word)
            if audio.state == .playing || audio.state == .paused {
                listen()
                Task { await audio.play(fromVerse: verse, text: text) }
            } else if follower.active {
                Task { await follower.start(from: text.verseFirst[verse], text: text) }
            } else {
                withAnimation(.snappy) { highlight = highlight == verse ? nil : verse }
            }
        }
    }

    /// The surah at the top of the page in view.
    private var currentSurah: Int? {
        guard let text = model.text, let layout = model.layouts[kind] else { return nil }
        return text.verseSurah[text.verseIndex(forWord: layout.firstWord(onPage: current))]
    }

    private var titleView: some View {
        VStack(spacing: 0) {
            if let text = model.text, let layout = model.layouts[kind] {
                let verse = text.verseIndex(forWord: layout.firstWord(onPage: current))
                Text(text.chapter(text.verseSurah[verse])?.name ?? kind.title).font(.headline)
                Text(pageCaption(layout)).font(.caption2).foregroundStyle(Palette.muted)
            } else {
                Text(kind.title).font(.headline)
            }
        }
    }

    private func pageCaption(_ layout: MushafLayout) -> String {
        guard isSpread else { return "Page \(current) of \(layout.pages)" }
        let first = (current + 1) / 2 * 2 - 1
        let last = min(first + 1, layout.pages)
        return first == last ? "Page \(first) of \(layout.pages)" : "Pages \(first)–\(last) of \(layout.pages)"
    }

    private func ayahBar(text: MushafText, verse: Int) -> some View {
        HStack(spacing: 12) {
            Image(systemName: "book.fill").foregroundStyle(Palette.gold)
            Text(text.reference(verse)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
            Spacer()
            Button { UIPasteboard.general.string = text.plainVerse(verse) } label: {
                Image(systemName: "doc.on.doc")
            }
            .accessibilityLabel("Copy ayah")
            Button { withAnimation(.snappy) { highlight = nil } } label: { Image(systemName: "xmark") }
                .accessibilityLabel("Clear highlight")
        }
        .font(.body)
        .foregroundStyle(Palette.green)
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .glassBackground(in: Capsule())
        .padding(.horizontal)
    }

    /// Where listening or reciting begins: the ayah you tapped, or the first ayah that starts on this page.
    private func startVerse(text: MushafText, layout: MushafLayout) -> Int {
        if let highlight { return highlight }
        let first = layout.firstWord(onPage: current)
        var verse = text.verseIndex(forWord: first)
        if text.verseFirst[verse] < first, verse + 1 < text.verseFirst.count { verse += 1 }
        return verse
    }

    /// Reading Mode has no player, so what plays stops.
    private func startReading() {
        opensReading = false
        audio.pause()
        follower.stop()
        highlight = nil
        read()
        savedPage = current
        ReadingAyah.isOpen = true
        isReading = true
    }

    /// The pages go with the reciter from here.
    private func listen() {
        follows = true
        reads = false
    }

    /// The user goes on by themselves.
    private func read() {
        follows = false
        reads = true
    }

    /// A page was turned by hand.
    private func turned() {
        if !follows || audio.state == .idle || audio.state == .paused { reads = true }
    }

    private func toggleBookmark() { togglePageBookmark(current) }

    private func togglePageBookmark(_ page: Int) {
        var set = Set(bookmarks)
        if set.contains(page) { set.remove(page) } else { set.insert(page) }
        bookmarksRaw = set.sorted().map(String.init).joined(separator: ",")
    }

    private func handle(_ action: MushafWordAction, text: MushafText) {
        switch action {
        case .ayahBookmark(let verse):
            var set = Set(ayahBookmarks)
            if set.contains(verse) { set.remove(verse) } else { set.insert(verse) }
            ayahBookmarksRaw = set.sorted().map(String.init).joined(separator: ",")
        case .pageBookmark(let page):
            togglePageBookmark(page)
        case .play(let verse):
            highlight = nil
            listen()
            Task { await audio.play(fromVerse: verse, text: text) }
        case .copy(let verse):
            UIPasteboard.general.string = text.plainVerse(verse)
        }
    }
}

/// One page, set line for line. Ayah lines are spread to the full width like the printed page;
/// lines the layout marks as centered (short last lines, Al-Fatihah) stay centered.
struct MushafPageView: View {
    let kind: MushafKind
    let page: Int
    let text: MushafText
    let layout: MushafLayout
    let highlight: Int?
    var activeWord: Int? = nil
    /// Reading Mode, which the line with the active word tells where it is.
    var ear: ReadingEar? = nil
    @Environment(\.readingSpan) private var span
    var bookmarkedVerses: Set<Int> = []
    var pageBookmarked = false
    var onAction: (MushafWordAction) -> Void = { _ in }
    var onTapWord: (Int) -> Void

    var body: some View {
        GeometryReader { geo in
            let inner = CGSize(width: geo.size.width - 44, height: geo.size.height - 76)
            let lines = layout.lines[page - 1]
            // Short pages (Al-Fatihah and the opening of Al-Baqarah) are set larger and centred, like the
            // decorated opening pages of the printed mushaf.
            let short = lines.count < layout.linesPerPage - 3
            let lineHeight = short
                ? min(inner.height / CGFloat(lines.count + 2), inner.height / CGFloat(layout.linesPerPage) * 1.45)
                : inner.height / CGFloat(layout.linesPerPage)
            let size = MushafModel.shared.fontSize(kind, page: page, width: inner.width - 16, lineHeight: lineHeight)
            VStack(spacing: 0) {
                pageHeader
                VStack(spacing: 0) {
                    if short { Spacer(minLength: 0) }
                    ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                        lineView(line, size: size, width: inner.width - 16, height: lineHeight)
                            .frame(height: lineHeight)
                            .background { if let ear, let activeWord, line.kind == .ayah, (line.first...line.last).contains(activeWord) { ReadingMark(ear: ear) } }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 8)
                .frame(width: inner.width, height: inner.height)
                .background(RoundedRectangle(cornerRadius: 4).strokeBorder(Palette.gold.opacity(0.55), lineWidth: 1))
                .padding(3)
                .background(RoundedRectangle(cornerRadius: 6).strokeBorder(Palette.gold, lineWidth: 1.5))
                pageFooter
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .background(Palette.card)
        // Not tied to the view: a page rebuilt mid-download would cancel it, and the page would keep the stand-in font.
        .task(id: page) { if !kind.isIndoPak { Task { await MadinahFont.shared.load(page) } } }
    }

    /// One word: in the Indo-Pak font, or in the Madinah page's own font once it is downloaded, the Madinah font till then.
    private func word(_ id: Int, size: CGFloat) -> Text {
        if kind.isIndoPak {
            return Text(text.word(id)).font(.custom(MushafFont.name, fixedSize: size))
        }
        let words = MushafModel.shared.madinah
        if let font = MadinahFont.shared.font(page: page, size: size * 1.08), let glyph = words?.glyph(id), !glyph.isEmpty {
            return Text(glyph).font(font)
        }
        return Text(words?.hafs(id) ?? "").font(.custom(MadinahWords.fontName, fixedSize: size))
    }

    private var pageHeader: some View {
        let verse = text.verseIndex(forWord: layout.firstWord(onPage: page))
        let surah = text.chapter(text.verseSurah[verse])
        let juz = text.juz.last(where: { item in
            guard let start = text.verseIndex(surah: item.surah, ayah: item.ayah) else { return false }
            return start <= verse
        })?.juz ?? 1
        return HStack {
            Text("Juz \(juz)")
            Spacer()
            Text(surah?.arabic ?? "").font(.custom(MushafFont.name, size: 17))
        }
        .font(.caption.weight(.semibold))
        .foregroundStyle(Palette.goldDeep)
        .padding(.horizontal, 26)
        .frame(height: 30)
        .environment(\.layoutDirection, .leftToRight)
    }

    private var pageFooter: some View {
        Text("\(page)")
            .font(.caption.weight(.semibold).monospacedDigit())
            .foregroundStyle(Palette.goldDeep)
            .frame(height: 34)
    }

    @ViewBuilder
    private func lineView(_ line: MushafLine, size: CGFloat, width: CGFloat, height: CGFloat) -> some View {
        switch line.kind {
        case .surahName:
            let chapter = text.chapter(line.surah)
            let box = height * 0.78
            ZStack {
                RoundedRectangle(cornerRadius: box * 0.22, style: .continuous)
                    .fill(Palette.gold.opacity(0.13))
                RoundedRectangle(cornerRadius: box * 0.22, style: .continuous)
                    .strokeBorder(Palette.gold, lineWidth: 1.2)
                RoundedRectangle(cornerRadius: box * 0.16, style: .continuous)
                    .strokeBorder(Palette.gold.opacity(0.45), lineWidth: 0.8)
                    .padding(3)
                HStack(spacing: 0) {
                    titleMedallion("\(chapter?.ayahs ?? 0)", caption: "آیات", size: box)
                    Spacer(minLength: 4)
                    Text("سُوْرَةُ \(chapter?.arabic ?? "")")
                        .font(.custom(MushafFont.name, fixedSize: min(size * 0.9, box * 0.48)))
                        .foregroundStyle(Palette.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    Spacer(minLength: 4)
                    titleMedallion("\(line.surah)", caption: "سورۃ", size: box)
                }
                .padding(.horizontal, box * 0.18)
                .environment(\.layoutDirection, .rightToLeft)
            }
            .frame(height: box)
            .padding(.horizontal, 4)
        case .basmallah:
            Text(kind.isIndoPak ? "بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِیْمِ" : "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ")
                .font(.custom(kind.isIndoPak ? MushafFont.name : MadinahWords.fontName, size: size))
                .foregroundStyle(Palette.ink)
                .frame(maxWidth: .infinity)
        case .ayah:
            ayahLine(line, size: size, width: width, height: height)
        }
    }

    /// The small number panels at each end of a surah's title, as in the printed mushaf.
    private func titleMedallion(_ value: String, caption: String, size: CGFloat) -> some View {
        VStack(spacing: -size * 0.06) {
            Text(caption).font(.custom(MushafFont.name, fixedSize: size * 0.2))
            Text(value).font(.system(size: size * 0.24, weight: .semibold).monospacedDigit())
        }
        .foregroundStyle(Palette.goldDeep)
        .frame(width: size * 0.9)
        .environment(\.locale, Locale(identifier: "ar"))
    }

    private func ayahLine(_ line: MushafLine, size: CGFloat, width: CGFloat, height: CGFloat) -> some View {
        // The highlighted ayah is one continuous band, gaps between its words included.
        let band = height * 0.84
        let bandColor = Palette.gold.opacity(activeWord == nil ? 0.28 : 0.2)
        return HStack(spacing: 0) {
            ForEach(line.first...max(line.first, line.last), id: \.self) { id in
                if id > line.first {
                    let joined = highlight != nil && text.verseIndex(forWord: id - 1) == highlight
                        && text.verseIndex(forWord: id) == highlight
                    let mark = MushafModel.shared.hang(kind, id - 1)
                    Rectangle()
                        .fill(joined ? bandColor : Color.clear)
                        .frame(minWidth: size * max(line.centered ? 0.28 : 0.1, mark),
                               maxWidth: line.centered ? size * max(0.28, mark) : .infinity)
                        .frame(height: band)
                        .allowsHitTesting(false)
                }
                let verse = text.verseIndex(forWord: id)
                // A bookmarked ayah shows its number circle in gold.
                let marked = bookmarkedVerses.contains(verse) && id == lastWord(of: verse)
                word(id, size: size)
                    .foregroundStyle(marked ? Palette.goldDeep : Palette.ink)
                    .fontWeight(marked ? .bold : nil)
                    .textRenderer(WordInk(reach: size)) // the pause mark after a word reaches outside it
                    .lineLimit(1)
                    .fixedSize()
                    .padding(.horizontal, 1)
                    .frame(height: band)
                    .background {
                        if id == activeWord, ear == nil {
                            RoundedRectangle(cornerRadius: 6).fill(Palette.green.opacity(0.32))
                                .padding(.vertical, -2)
                        }
                    }
                    .background {
                        if verse == highlight { Rectangle().fill(bandColor) }
                    }
                    .readWord(ear != nil && activeWord.map { ($0..<$0 + span).contains(id) } == true)
                    .contentShape(Rectangle())
                    .onTapGesture { onTapWord(id) }
                    .contextMenu {
                        wordMenu(verse: verse)
                    } preview: {
                        ayahPreview(verse)
                    }
            }
        }
        .readWordGloss(wider: 3, taller: 2)
        // The mark after the last word may reach a little into the margin, but not to the page's frame.
        .padding(.trailing, line.centered ? 0 : max(0, size * MushafModel.shared.hang(kind, line.last) - 5))
        .frame(width: line.centered ? nil : width)
        .frame(maxWidth: .infinity)
        .environment(\.layoutDirection, .rightToLeft)
    }
}

// MARK: - Listen and recite

/// The bar under the page: play a reciter, pick the voice, or recite yourself.
struct MushafControls: View {
    let text: MushafText
    let startVerse: Int
    /// The translation on the page, where it has one of its own (Flowing Text); 0 for none.
    var translation: Int?
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @State private var showReciters = false
    private var audio: MushafAudio { .shared }
    private var follower: MushafReciteFollower { .shared }

    var body: some View {
        HStack(spacing: 12) {
            if follower.active {
                Image(systemName: "waveform")
                    .font(.title3)
                    .foregroundStyle(.red)
                    .symbolEffect(.variableColor.iterative, options: .repeating)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Listening to you").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                    Text("Next: \(text.reference(text.verseIndex(forWord: follower.next)))")
                        .font(.caption).foregroundStyle(Palette.muted)
                }
                Spacer()
                Button("Stop") { follower.stop() }
                    .buttonStyle(.borderedProminent)
                    .tint(.red)
            } else {
                Button { togglePlay() } label: {
                    ZStack {
                        if audio.state == .loading {
                            ProgressView().tint(.white)
                        } else {
                            Image(systemName: audio.state == .playing ? "pause.fill" : "play.fill")
                                .font(.title3)
                                .foregroundStyle(.white)
                        }
                    }
                    .frame(width: 46, height: 46)
                    .background(Circle().fill(Palette.green))
                }
                .accessibilityLabel(audio.state == .playing ? "Pause" : "Play recitation")

                Button { showReciters = true } label: {
                    HStack(spacing: 10) {
                        ReciterAvatar(reciter: audio.reciter, size: 38)
                        VStack(alignment: .leading, spacing: 0) {
                            HStack(spacing: 4) {
                                Text(audio.reciter.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                                Image(systemName: "chevron.up.chevron.down").font(.caption2)
                            }
                            .foregroundStyle(Palette.ink)
                            HStack(spacing: 5) {
                                if audio.state == .playing || audio.state == .paused {
                                    // Where the voice is coming from: saved on the iPhone or streaming.
                                    Image(systemName: audio.playingOffline ? "iphone" : "wifi")
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(audio.playingOffline ? Palette.green : Palette.muted)
                                        .accessibilityLabel(audio.playingOffline ? "Playing from \(Device.name)" : "Streaming")
                                }
                                Text(audio.state == .idle ? "From \(text.reference(startVerse))" : audio.reciter.arabic)
                                    .font(audio.state == .idle ? .caption : ArabicFont.resolve(arabicFont).font(size: 14))
                                    .foregroundStyle(Palette.muted)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Reciter: \(audio.reciter.name)")

                TranslationButton(selection: translation ?? audio.translationID)
            }
        }
        .padding(.leading, 8)
        .padding(.trailing, 14)
        .padding(.vertical, 8)
        .glassBackground(in: Capsule())
        .padding(.horizontal)
        .sensoryFeedback(.selection, trigger: follower.word)
        .sheet(isPresented: $showReciters) {
            ReciterPickerSheet(selection: Binding(get: { audio.reciterID }, set: { choose($0) }))
        }
    }

    private func togglePlay() {
        switch audio.state {
        case .playing: audio.pause()
        case .paused: audio.resume()
        case .loading: break
        case .idle: Task { await audio.play(fromVerse: startVerse, text: text) }
        }
    }

    private func choose(_ id: Int) {
        guard id != audio.reciterID else { return }
        let resumeAt = audio.word.map { text.verseIndex(forWord: $0) }
        let wasPlaying = audio.state == .playing || audio.state == .loading
        audio.reciterID = id
        if wasPlaying {
            Task { await audio.play(fromVerse: resumeAt ?? startVerse, text: text) }
        } else {
            audio.stop()
        }
    }
}

enum MushafWordAction {
    case ayahBookmark(Int)
    case pageBookmark(Int)
    case play(Int)
    case copy(Int)
}

extension MushafPageView {
    func lastWord(of verse: Int) -> Int {
        verse + 1 < text.verseFirst.count ? text.verseFirst[verse + 1] - 1 : text.words.count
    }

    @ViewBuilder
    func wordMenu(verse: Int) -> some View {
        let marked = bookmarkedVerses.contains(verse)
        Button {
            onAction(.ayahBookmark(verse))
        } label: {
            Label(marked ? "Remove Ayah Bookmark" : "Bookmark Ayah \(text.verseSurah[verse]):\(text.verseAyah[verse])",
                  systemImage: marked ? "bookmark.slash" : "bookmark")
        }
        Button {
            onAction(.pageBookmark(page))
        } label: {
            Label(pageBookmarked ? "Remove Page Bookmark" : "Bookmark Page \(page)",
                  systemImage: pageBookmarked ? "book.closed" : "book")
        }
        Divider()
        Button { onAction(.play(verse)) } label: { Label("Play from This Ayah", systemImage: "play.fill") }
        Button { onAction(.copy(verse)) } label: { Label("Copy Ayah", systemImage: "doc.on.doc") }
    }

    func ayahPreview(_ verse: Int) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(text.reference(verse)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.green)
                Spacer()
                Text("Page \(page)").font(.caption).foregroundStyle(Palette.muted)
            }
            Text(text.verseText(verse))
                .font(.custom(MushafFont.name, size: 24))
                .foregroundStyle(Palette.ink)
                .lineSpacing(8)
                .lineLimit(8)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, .rightToLeft)
        }
        .padding(18)
        .frame(width: 340)
        .background(Palette.card)
    }
}

// MARK: - Index

struct MushafIndexSheet: View {
    let kind: MushafKind
    let text: MushafText
    let layout: MushafLayout
    let bookmarks: [Int]
    var ayahBookmarks: [Int] = []
    let current: Int
    var title: String? = nil
    /// Flowing Text has no pages, so it hides page numbers and page bookmarks.
    var showPages = true
    var onPick: (_ page: Int, _ verse: Int?) -> Void
    /// When set, a choice is reported as an ayah to open (and whether it is a single ayah) instead of a page.
    var onPickVerse: ((_ verse: Int, _ isAyah: Bool) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var tab = 0

    var body: some View {
        NavigationStack {
            List {
                switch tab {
                case 0:
                    ForEach(text.chapters) { chapter in
                        row(title: "\(chapter.id). \(chapter.name)", subtitle: "\(chapter.meaning) · \(chapter.ayahs) ayat",
                            arabic: chapter.arabic, page: layout.page(forSurah: chapter.id),
                            jump: text.verseIndex(surah: chapter.id, ayah: 1) ?? 0)
                    }
                case 1:
                    ForEach(text.juz, id: \.juz) { item in
                        let verse = text.verseIndex(surah: item.surah, ayah: item.ayah) ?? 0
                        row(title: "Juz \(item.juz)", subtitle: text.reference(verse), arabic: nil,
                            page: layout.page(forWord: text.verseFirst[verse]), jump: verse)
                    }
                default:
                    if (bookmarks.isEmpty || !showPages) && ayahBookmarks.isEmpty {
                        ContentUnavailableView("No bookmarks", systemImage: "bookmark",
                                               description: Text("Touch and hold any word to bookmark its ayah or page, or tap the bookmark button."))
                    }
                    if !ayahBookmarks.isEmpty {
                        Section("Ayat") {
                            ForEach(ayahBookmarks, id: \.self) { verse in
                                row(title: text.reference(verse), subtitle: text.chapter(text.verseSurah[verse])?.meaning ?? "",
                                    arabic: nil, page: layout.page(forWord: text.verseFirst[verse]), verse: verse,
                                    jump: verse, isAyah: true)
                            }
                        }
                    }
                    if !bookmarks.isEmpty && showPages {
                        Section("Pages") {
                            ForEach(bookmarks, id: \.self) { page in
                                let verse = text.verseIndex(forWord: layout.firstWord(onPage: page))
                                row(title: "Page \(page)", subtitle: text.reference(verse), arabic: nil, page: page, jump: verse)
                            }
                        }
                    }
                }
                Section {
                } footer: {
                    Text(kind.isIndoPak
                         ? "Page layouts and Indo-Pak text from the Quranic Universal Library (qul.tarteel.ai)."
                         : "The King Fahd Complex's Madinah Mushaf, with its page layout and lettering from Quran.com.")
                }
            }
            .listStyle(.insetGrouped)
            .safeAreaInset(edge: .top) {
                Picker("Index", selection: $tab) {
                    Text("Surahs").tag(0)
                    Text("Juz").tag(1)
                    Text("Bookmarks").tag(2)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                .padding(.bottom, 8)
                .background(.bar)
            }
            .navigationTitle(title ?? kind.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
    }

    private func row(title: String, subtitle: String, arabic: String?, page: Int, verse: Int? = nil,
                     jump: Int, isAyah: Bool = false) -> some View {
        Button {
            if let onPickVerse { onPickVerse(jump, isAyah) } else { onPick(page, verse) }
            dismiss()
        } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    Text(subtitle).font(.footnote).foregroundStyle(Palette.muted)
                }
                Spacer()
                if let arabic {
                    Text(arabic).arabicFont(size: 20).foregroundStyle(Palette.green)
                }
                if showPages {
                    Text("\(page)")
                        .font(.footnote.monospacedDigit())
                        .foregroundStyle(page == current ? Palette.green : Palette.muted)
                        .frame(minWidth: 32, alignment: .trailing)
                }
            }
        }
    }
}

// MARK: - Search

struct MushafSearchSheet: View {
    let text: MushafText
    let layout: MushafLayout
    var showPages = true
    var onPick: (_ page: Int, _ verse: Int?) -> Void
    /// When set, a choice is reported as an ayah to open (and whether it is a single ayah) instead of a page.
    var onPickVerse: ((_ verse: Int, _ isAyah: Bool) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var hits: [Int] = []
    @State private var searching = false

    private struct Jump: Identifiable {
        let id = UUID()
        let title: String
        let subtitle: String
        let page: Int
        let verse: Int?
    }

    /// Direct jumps: "2:255", a page number, or a surah by name or number.
    private var jumps: [Jump] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return [] }
        var out: [Jump] = []
        let parts = q.split(whereSeparator: { $0 == ":" || $0 == " " }).compactMap { Int($0) }
        if q.contains(":"), parts.count == 2, let verse = text.verseIndex(surah: parts[0], ayah: parts[1]) {
            out.append(Jump(title: text.reference(verse), subtitle: "Go to ayah", page: layout.page(forWord: text.verseFirst[verse]), verse: verse))
        } else if let number = Int(q) {
            if showPages, (1...layout.pages).contains(number) {
                out.append(Jump(title: "Page \(number)", subtitle: "Go to page", page: number, verse: nil))
            }
            if let chapter = text.chapter(number) {
                out.append(Jump(title: "\(chapter.id). \(chapter.name)", subtitle: "Surah", page: layout.page(forSurah: chapter.id), verse: nil))
            }
        }
        let plain = MushafText.normalize(q)
        for chapter in text.chapters where chapter.name.localizedCaseInsensitiveContains(q)
            || chapter.meaning.localizedCaseInsensitiveContains(q)
            || (!plain.isEmpty && MushafText.normalize(chapter.arabic).contains(plain)) {
            out.append(Jump(title: "\(chapter.id). \(chapter.name)", subtitle: "Surah · \(chapter.meaning)", page: layout.page(forSurah: chapter.id), verse: nil))
            if out.count > 6 { break }
        }
        return out
    }

    var body: some View {
        NavigationStack {
            List {
                if !jumps.isEmpty {
                    Section {
                        ForEach(jumps) { jump in
                            Button {
                                pick(jump.page, jump.verse, surahStart: jump.title)
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(jump.title).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                                        Text(jump.subtitle).font(.footnote).foregroundStyle(Palette.muted)
                                    }
                                    Spacer()
                                    if showPages {
                                        Text("p. \(jump.page)").font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
                                    }
                                }
                            }
                        }
                    }
                }
                if !hits.isEmpty {
                    Section("\(hits.count == 100 ? "100+" : String(hits.count)) ayat") {
                        ForEach(hits, id: \.self) { verse in
                            Button {
                                pick(layout.page(forWord: text.verseFirst[verse]), verse)
                            } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text(text.reference(verse)).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.green)
                                        Spacer()
                                        if showPages {
                                            Text("p. \(layout.page(forWord: text.verseFirst[verse]))")
                                                .font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
                                        }
                                    }
                                    Text(text.verseText(verse))
                                        .font(.custom(MushafFont.name, size: 22))
                                        .foregroundStyle(Palette.ink)
                                        .lineLimit(3)
                                        .multilineTextAlignment(.leading)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .environment(\.layoutDirection, .rightToLeft)
                                }
                                .padding(.vertical, 4)
                            }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .overlay {
                if query.trimmingCharacters(in: .whitespaces).isEmpty {
                    ContentUnavailableView(showPages ? "Search the Mushaf" : "Search the Qur'an", systemImage: "magnifyingglass",
                                           description: Text(showPages ? "Type Arabic words, a surah name, 2:255 or a page number." : "Type Arabic words, a surah name or 2:255."))
                } else if searching && hits.isEmpty && jumps.isEmpty {
                    ProgressView()
                } else if !searching && hits.isEmpty && jumps.isEmpty {
                    ContentUnavailableView.search(text: query)
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: showPages ? "Arabic words, surah, 2:255, page" : "Arabic words, surah, 2:255")
            .task(id: query) { await search() }
            .navigationTitle("Search")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
    }

    private func search() async {
        let plain = MushafText.normalize(query)
        guard plain.unicodeScalars.contains(where: { (0x0600...0x06FF).contains($0.value) }), plain.count >= 2 else {
            hits = []
            return
        }
        searching = true
        try? await Task.sleep(for: .milliseconds(200))
        guard !Task.isCancelled else { return }
        let index = await MushafModel.shared.verseSearchIndex()
        let found = await Task.detached {
            var out: [Int] = []
            for (verse, line) in index.enumerated() where line.contains(plain) {
                out.append(verse)
                if out.count == 100 { break }
            }
            return out
        }.value
        guard !Task.isCancelled else { return }
        hits = found
        searching = false
    }

    private func pick(_ page: Int, _ verse: Int?, surahStart title: String? = nil) {
        if let onPickVerse {
            if let verse {
                onPickVerse(verse, true)
            } else if let title, let number = Int(title.prefix(while: \.isNumber)),
                      let start = text.verseIndex(surah: number, ayah: 1) {
                onPickVerse(start, false)
            } else {
                onPickVerse(text.verseIndex(forWord: layout.firstWord(onPage: page)), false)
            }
        } else {
            onPick(page, verse)
        }
        dismiss()
    }
}
