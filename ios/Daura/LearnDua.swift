import SwiftUI
import UIKit

// Duas, in the look of Learn Salah: sets of a few duas, and each dua on a page of its own with its sound, its meaning in
// English, Roman Urdu or Urdu, and where it is from. The text comes with the app, made and checked by tools/duas.py. A child's
// profile or device keeps the earlier list (DuasView) for now.
//
// Hadith is a second book of the same kind, with its own text (tools/hadith.py) and its own options: see `LearnBook`.

/// What the screens here show: the duas, or the hadith.
enum LearnBook: String {
    case duas = "dua", hadith

    var library: DuaLibrary { self == .duas ? .duas : .hadith }
    var title: String { self == .duas ? "Duas" : "Hadith" }
    var many: String { self == .duas ? "duas" : "hadith" }
    var heading: String { "Duas for every day" }
    var footer: String {
        self == .duas ? "Each dua shows the ayah or hadith it is from."
            : "Only hadith graded sahih or hasan. Each shows its book, its number and its grade."
    }

    // The names its options are kept under.
    var meaning: String { "\(rawValue).meaning" }
    var pronunciation: String { "\(rawValue).pronunciation" }
    var voice: String { "\(rawValue).voice" }
    var last: String { "\(rawValue).last" }
    var read: String { "\(rawValue).read" }
    var coverClosed: String { "\(rawValue).coverClosed" }
}

/// The same words in English, in Roman Urdu and in Urdu.
struct DuaText: Codable, Hashable {
    var en: String
    var ro: String
    var ur: String
}

struct LearnDua: Codable, Identifiable, Hashable {
    /// A part of the dua that is said by itself, such as each of the three phrases after salah.
    struct Line: Codable, Hashable {
        /// Who says it, where two people do.
        var who: DuaText?
        var times: Int?
        var ar: String
        var tr: String
        var en: String
        var ro: String
        var ur: String
        var meaning: DuaText { DuaText(en: en, ro: ro, ur: ur) }
    }

    var id: String
    var set: String
    var title: DuaText
    /// When it is said. For a hadith, who told it.
    var when: DuaText
    var lines: [Line]
    /// Where its words are in the Qur'an. nil for a dua from a hadith.
    var quran: ArabicQuote?
    /// The ayah and the hadith, to read: "Bukhari 6306".
    var source: [String]
    var sourceUr: [String]
    /// Who judged the hadith, and how: ["Al-Albani", "sahih"].
    var grades: [[String]]
    var gradesRo: [[String]]
    var gradesUr: [[String]]
    var note: DuaText?

    /// What to play: a reciter for the Qur'an, and for the rest our clips, which come with the app (tools/dua_voices.py).
    func items(_ voice: DuaVoice, in book: LearnBook) -> [ArabicPlayer.Item] {
        lines.enumerated().map { index, line in
            .init(id: itemID(index), line: ArabicLine(ar: line.ar, tr: line.tr, en: line.en, ur: line.ur,
                                                          audio: quran == nil ? "@\(book == .duas ? "duas" : "hadith")/\(id)-\(index)-\(voice.rawValue)" : nil,
                                                          quran: quran.map { [$0] }))
        }
    }
    func itemID(_ line: Int) -> String { "dua-\(id)-\(line)" }

    /// Its grade in a word, for the lists: "Sahih".
    var strength: String { isInSahihCollection ? "Sahih" : grades.first.map { $0[1].capitalized } ?? "" }
    /// Hadith of Bukhari and Muslim are not graded one by one.
    var isInSahihCollection: Bool { source.contains { $0.hasPrefix("Bukhari ") || $0.hasPrefix("Muslim ") } }
}

struct DuaLibrary: Codable {
    struct Group: Codable, Identifiable, Hashable {
        var id: String
        var en: String
        var ro: String
        var ur: String
        var name: DuaText { DuaText(en: en, ro: ro, ur: ur) }
    }
    /// The words on the first card.
    struct Cover: Codable {
        var ar: String; var tr: String; var en: String; var ro: String; var ur: String; var source: String
        var meaning: DuaText { DuaText(en: en, ro: ro, ur: ur) }
    }

    var cover: Cover
    var sets: [Group]
    var duas: [LearnDua]

    static let duas: DuaLibrary = Bundle.main.decode("learn-duas.json")
    static let hadith: DuaLibrary = Bundle.main.decode("learn-hadith.json")

    /// Each dua's words for the search, without vowel signs or the marks over Latin letters. No two of both books have the same id.
    private static let index: [String: String] = Dictionary(uniqueKeysWithValues: (duas.duas + hadith.duas).map { dua in
        var words = [dua.title.en, dua.title.ro, dua.title.ur, dua.when.en, dua.when.ro, dua.when.ur] + dua.source + dua.sourceUr
        for line in dua.lines { words += [line.ar, line.tr, line.en, line.ro, line.ur] }
        return (dua.id, plain(words.joined(separator: " | ")))
    })

    /// Urdu and the app's Qur'an write some letters differently from everyday Arabic.
    private static func plain(_ text: String) -> String {
        let marks = "[\u{6D6}-\u{6ED}]" // the Qur'an's small signs, as in رَبَّنَاۤ
        return ArabicSearch.plain(text).replacingOccurrences(of: marks, with: "", options: .regularExpression)
            .replacingOccurrences(of: "ی", with: "ي").replacingOccurrences(of: "ک", with: "ك").replacingOccurrences(of: "ہ", with: "ه")
    }

    func duas(in set: Group.ID) -> [LearnDua] { duas.filter { $0.set == set } }
    /// "4.2" is the second dua of the fourth set.
    func number(_ dua: LearnDua) -> String {
        let set = (sets.firstIndex { $0.id == dua.set } ?? 0) + 1, place = (duas(in: dua.set).firstIndex(of: dua) ?? 0) + 1
        return "\(set).\(place)"
    }

    /// The dua to go on with: the last one opened, or the first one not read after it.
    func next(last: LearnDua.ID, read: DuasRead) -> LearnDua? {
        let from = duas.firstIndex { $0.id == last } ?? 0
        return (duas[from...] + duas[..<from]).first { !read.ids.contains($0.id) }
    }
    /// The dua marked as in progress, once one was opened.
    func current(last: LearnDua.ID, read: DuasRead) -> LearnDua? { last.isEmpty && read.ids.isEmpty ? nil : next(last: last, read: read) }

    func find(_ query: String) -> [LearnDua] {
        let wanted = Self.plain(query.trimmingCharacters(in: .whitespacesAndNewlines))
        return wanted.isEmpty ? duas : duas.filter { Self.index[$0.id]?.contains(wanted) == true }
    }
}

// MARK: - Options

/// The language of the duas' meanings.
enum DuaMeaning: String {
    case english, roman, urdu
    /// Until one is chosen: that of the whole app.
    static var standard: DuaMeaning { SupportLanguage.current == .urdu ? .urdu : .english }
    func of(_ text: DuaText) -> String {
        switch self {
        case .english: text.en
        case .roman: text.ro
        case .urdu: text.ur
        }
    }
}

/// Who says the duas from the hadith: the voices of Learn Arabic's dialogues. They are made by a computer.
enum DuaVoice: String {
    case hamdan, fatima
    var name: String { self == .hamdan ? "Hamdan" : "Fatima" }
}

/// The duas read, kept as text.
struct DuasRead: RawRepresentable, Equatable {
    var ids: Set<LearnDua.ID> = []
    init() {}
    init(rawValue: String) { ids = Set(rawValue.split(separator: ",").map(String.init)) }
    var rawValue: String { ids.sorted().joined(separator: ",") }

    func count(_ duas: [LearnDua]) -> Int { duas.count { ids.contains($0.id) } }
}

/// The options every screen has in its menu.
private struct DuaOptions: View {
    let book: LearnBook
    @Binding var pickReciter: Bool
    @AppStorage private var meaning: DuaMeaning
    @AppStorage private var pronunciation: Bool
    @AppStorage private var voice: DuaVoice

    init(book: LearnBook, pickReciter: Binding<Bool>) {
        self.book = book
        _pickReciter = pickReciter
        _meaning = AppStorage(wrappedValue: .standard, book.meaning)
        _pronunciation = AppStorage(wrappedValue: false, book.pronunciation)
        _voice = AppStorage(wrappedValue: .hamdan, book.voice)
    }

    var body: some View {
        // Not a Picker: in a menu that leaves out the section's title.
        Section("Meanings") {
            choice("English", .english)
            choice("Roman Urdu", .roman)
            choice("Urdu (اردو)", .urdu)
        }
        Section {
            Toggle(isOn: $pronunciation) { Label("Pronunciation", systemImage: "textformat.abc") }
            if book == .duas { Button { pickReciter = true } label: { Label("Reciter", systemImage: "person.wave.2") } }
        }
        Section(book == .duas ? "Voice for hadith duas" : "Voice") {
            speaker("Hamdan (man)", .hamdan)
            speaker("Fatima (woman)", .fatima)
        }
    }

    private func choice(_ name: String, _ value: DuaMeaning) -> some View {
        Toggle(name, isOn: Binding(get: { meaning == value }, set: { _ in
            meaning = value
            if value == .urdu { SupportOffer.shared.chose(.urdu) }
        }))
    }

    private func speaker(_ name: String, _ value: DuaVoice) -> some View {
        Toggle(name, isOn: Binding(get: { voice == value }, set: { _ in
            ArabicPlayer.shared.stop()
            voice = value
        }))
    }
}

private struct DuaReciterSheet: ViewModifier {
    @Binding var isPresented: Bool
    @AppStorage(ArabicPlayer.reciterKey) private var reciter = ArabicPlayer.standardReciter

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $isPresented) { ReciterPickerSheet(selection: $reciter) }
            .onChange(of: reciter) { ArabicPlayer.shared.stop() }
    }
}

// MARK: - Text

/// Urdu that starts from the right, whatever the language of the device.
private struct DuaUrdu: View {
    var text: String
    var size: UrduText.Size
    init(_ text: String, size: UrduText.Size = .text) { (self.text, self.size) = (text, size) }

    var body: some View {
        UrduText(text, size: size)
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }
}

/// A name in the chosen language.
private struct DuaName: View {
    var name: DuaText
    var isTitle: Bool
    @AppStorage private var meaning: DuaMeaning

    init(_ name: DuaText, isTitle: Bool = false, in book: LearnBook) {
        (self.name, self.isTitle) = (name, isTitle)
        _meaning = AppStorage(wrappedValue: .standard, book.meaning)
    }

    var body: some View {
        if meaning == .urdu {
            DuaUrdu(name.ur, size: isTitle ? .title : .text)
        } else {
            Text(meaning.of(name)).font(isTitle ? .title3.weight(.semibold) : .body.weight(.medium))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

// MARK: - The sets

/// What a list of duas opens: one of them, and those to turn to from it.
private struct DuaPlace: Hashable {
    var dua: LearnDua.ID
    var isQuranOnly = false
}

/// A set, or all the duas from the Qur'an.
private enum DuaGroup: Hashable {
    case set(DuaLibrary.Group.ID), quran

    func duas(in book: LearnBook) -> [LearnDua] {
        switch self {
        case .set(let id): book.library.duas(in: id)
        case .quran: book.library.duas.filter { $0.quran != nil }
        }
    }
    func name(in book: LearnBook) -> DuaText {
        switch self {
        case .set(let id): book.library.sets.first { $0.id == id }?.name ?? DuaText(en: "", ro: "", ur: "")
        case .quran: DuaText(en: "Duas from the Qur’an", ro: "Quran ki duayein", ur: "قرآن کی دعائیں")
        }
    }
}

struct LearnDuaView: View {
    private let book: LearnBook
    @AppStorage private var last: String
    @AppStorage private var read: DuasRead
    @AppStorage private var meaning: DuaMeaning
    @AppStorage private var pronunciation: Bool
    /// When the green card was closed, in seconds since 1970. 0 when it never was.
    @AppStorage private var coverClosed: Double
    @State private var query = ""
    /// The search is behind a button, beside the tabs of Hadith and the heading of Duas. The field opens at the top.
    @State private var searchOpen = false
    /// Hadith opens at Day to Day every time.
    @State private var tab = HadithTab.day
    @State private var group: DuaGroup?
    @State private var place: DuaPlace?
    @State private var askReset = false
    @State private var pickReciter = false
    @Environment(\.horizontalSizeClass) private var sizeClass

    private var library: DuaLibrary { book.library }
    private let columns = [GridItem(.adaptive(minimum: 300), spacing: 12)]

    init(book: LearnBook = .duas) {
        self.book = book
        _last = AppStorage(wrappedValue: "", book.last)
        _read = AppStorage(wrappedValue: DuasRead(), book.read)
        _meaning = AppStorage(wrappedValue: .standard, book.meaning)
        _pronunciation = AppStorage(wrappedValue: false, book.pronunciation)
        _coverClosed = AppStorage(wrappedValue: 0, book.coverClosed)
    }

    /// A closed card comes back after five days. Either way from now, so that a changed clock cannot hide it for longer.
    private var showsCover: Bool { abs(Date.now.timeIntervalSince1970 - coverClosed) >= 5 * 24 * 60 * 60 }

    private var isSearching: Bool { !query.trimmingCharacters(in: .whitespaces).isEmpty }

    var body: some View {
        let found = isSearching ? library.find(query) : []
        ScrollViewReader { reader in
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if tab == .sitta, isSearching {
                    SihahSittaView(query: query)
                } else if isSearching {
                    LazyVGrid(columns: columns, spacing: 12) {
                        ForEach(found) { dua in
                            Button { place = DuaPlace(dua: dua.id) } label: { DuaRow(book: book, dua: dua, isRead: read.ids.contains(dua.id)) }.buttonStyle(.plain)
                        }
                    }
                } else {
                    sets
                }
            }
            .padding(.horizontal, sizeClass == .regular ? 28 : 16)
            .padding(.bottom, 24)
            .frame(maxWidth: sizeClass == .regular ? 1180 : nil)
            .frame(maxWidth: .infinity)
        }
        // The books, or how far their download is, come into view below the cards.
        .onChange(of: tab) { if tab == .sitta { withAnimation(.snappy) { reader.scrollTo(HadithTab.sitta, anchor: .top) } } }
        }
        // Stays in place while the results scroll.
        .safeAreaInset(edge: .top, spacing: 0) {
            if searchOpen {
                LearnSearchField(query: $query, prompt: tab == .sitta ? "Search the six books" : "Search \(book.many)") {
                    withAnimation(.snappy) { (query, searchOpen) = ("", false) }
                }
                .padding(.horizontal, sizeClass == .regular ? 28 : 16)
                .padding(.vertical, 10)
                .background(Palette.canvas, ignoresSafeAreaEdges: [])
                .transition(.opacity)
            }
        }
        // Taller cards in another language otherwise end up under the title.
        .id("\(meaning.rawValue) \(pronunciation)")
        .overlay { if tab == .day, isSearching, found.isEmpty { ContentUnavailableView.search(text: query) } }
        .dauraScreen(readable: false)
        .navigationTitle(book.title)
        .navigationBarTitleDisplayMode(searchOpen ? .inline : .automatic)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    DuaOptions(book: book, pickReciter: $pickReciter)
                    if !read.ids.isEmpty {
                        Section { Button(role: .destructive) { askReset = true } label: { Label("Start Again", systemImage: "arrow.counterclockwise") } }
                    }
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .modifier(DuaReciterSheet(isPresented: $pickReciter))
        .navigationDestination(item: $group) { DuaSetView(book: book, group: $0) }
        .navigationDestination(item: $place) { DuaPagesView(book: book, place: $0) }
        // The six books come in the background, so that they are there when the other tab is opened.
        .onAppear { if book == .hadith { HadithLibrary.shared.prepare(inBackground: true) } }
        .confirmationDialog("Start the \(book.many) again?", isPresented: $askReset, titleVisibility: .visible) {
            Button("Start Again", role: .destructive) { (read, last) = (DuasRead(), "") }
        } message: { Text("All \(book.many) are marked as not read.") }
    }

    @ViewBuilder private var sets: some View {
        let layout = sizeClass == .regular ? AnyLayout(HStackLayout(alignment: .top, spacing: 16)) : AnyLayout(VStackLayout(spacing: 16))
        let current = library.current(last: last, read: read)
        layout {
            if showsCover, !searchOpen { cover.transition(.opacity) }
            if book == .duas, !searchOpen, let next = library.next(last: last, read: read) { goOn(next) }
        }
        if book == .hadith, !searchOpen {
            HStack(spacing: 10) {
                HadithTabs(tab: $tab)
                searchButton
            }
            .id(HadithTab.sitta)
        }
        if tab == .sitta { SihahSittaView(query: "") } else { daily(current) }
    }

    private var searchButton: some View {
        Button { withAnimation(.snappy) { searchOpen = true } } label: {
            Image(systemName: "magnifyingglass").font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
                .frame(width: 52, height: 52).background(Palette.muted.opacity(0.14), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Search")
    }

    @ViewBuilder private func daily(_ current: LearnDua?) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                if book == .duas { Text(book.heading).font(.title3.weight(.bold)).foregroundStyle(Palette.ink).accessibilityAddTraits(.isHeader) }
                Text("\(library.sets.count) sets · \(library.duas.count) \(book.many) · \(read.count(library.duas)) read").font(.footnote).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 8)
            if book == .duas, !searchOpen { searchButton }
        }
        .padding(.top, 4)
        LazyVGrid(columns: columns, spacing: 12) {
            ForEach(Array(library.sets.enumerated()), id: \.element.id) { index, set in
                let duas = library.duas(in: set.id), done = read.count(duas)
                Button { group = .set(set.id) } label: {
                    DuaListRow(book: book, number: "\(index + 1)", name: set.name, facts: "\(duas.count) \(book.many)" + (done > 0 && done < duas.count ? " · \(done) read" : ""),
                               isRead: done == duas.count, isCurrent: current?.set == set.id,
                               share: done > 0 && done < duas.count ? Double(done) / Double(duas.count) : nil)
                }
                .buttonStyle(.plain)
            }
            if book == .duas {
                Button { group = .quran } label: {
                    DuaListRow(book: book, symbol: "book.closed.fill", name: DuaGroup.quran.name(in: book), facts: "\(DuaGroup.quran.duas(in: book).count) duas from the sets above", isRead: false)
                }
                .buttonStyle(.plain)
            }
        }
        Text(book.footer).font(.footnote).foregroundStyle(Palette.muted).padding(.top, 4)
    }

    private var cover: some View {
        HeroCard {
            // Beside the source, where it covers none of the Arabic.
            HStack {
                coverSource
                Spacer()
                Button { withAnimation(.snappy) { coverClosed = Date.now.timeIntervalSince1970 } } label: {
                    Image(systemName: "xmark").font(.footnote.weight(.bold))
                        .frame(width: 30, height: 30).background(.white.opacity(0.16), in: Circle())
                        .frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close Qur’an card")
                .padding(.trailing, -10)
            }
            .padding(.top, -10)
            ArabicVerseText(library.cover.ar, size: 28, relativeTo: .title)
            if pronunciation { Text(library.cover.tr).font(.subheadline.italic()).opacity(0.85) }
            if meaning == .urdu { DuaUrdu(library.cover.ur) } else { Text(meaning.of(library.cover.meaning)) }
            ProgressView(value: Double(read.count(library.duas)), total: Double(library.duas.count))
                .tint(Palette.gold).padding(.top, 8)
                .accessibilityLabel("\(read.count(library.duas)) of \(library.duas.count) \(book.many) read")
        }
    }

    private var coverSource: some View { Text("Qur’an, \(library.cover.source)").font(.footnote).opacity(0.8) }

    private func goOn(_ dua: LearnDua) -> some View {
        Button { place = DuaPlace(dua: dua.id) } label: {
            HStack(spacing: 14) {
                Image(systemName: "book.fill").font(.title3).foregroundStyle(.white)
                    .frame(width: 48, height: 48).background(Palette.gold.gradient, in: Circle()).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(last.isEmpty ? "Start here" : "Continue").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    DuaName(dua.title, isTitle: true, in: book).foregroundStyle(Palette.ink)
                    Text("Dua \(library.number(dua))").font(.footnote).foregroundStyle(Palette.muted)
                }
                Chevron()
            }
            .card(padding: 16)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

/// A set or a dua in a list.
private struct DuaListRow: View {
    var book: LearnBook
    var number = ""
    /// In place of a number.
    var symbol: String?
    var name: DuaText
    var facts: String
    var isRead: Bool
    var isCurrent = false
    /// How much of a set is read, once it is begun.
    var share: Double?

    var body: some View {
        HStack(spacing: 14) {
            Group { if let symbol { Image(systemName: symbol) } else { Text(number).monospacedDigit() } }
                .font(.headline).foregroundStyle(isCurrent ? .white : Palette.goldDeep)
                .padding(.horizontal, 4)
                .frame(minWidth: 40, minHeight: 40)
                .background(isCurrent ? AnyShapeStyle(Palette.gold.gradient) : AnyShapeStyle(Palette.gold.opacity(0.14)), in: RoundedRectangle(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 3) {
                DuaName(name, in: book).foregroundStyle(Palette.ink)
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { status }
                    VStack(alignment: .leading, spacing: 4) { status }
                }
                .padding(.top, 2)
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
        Text(facts).font(.footnote).foregroundStyle(Palette.muted)
    }
}

private struct DuaRow: View {
    var book: LearnBook
    var dua: LearnDua
    var isRead: Bool
    var isCurrent = false

    var body: some View {
        DuaListRow(book: book, number: book.library.number(dua), name: dua.title, facts: dua.source[0] + (book == .hadith ? " · \(dua.strength)" : ""), isRead: isRead, isCurrent: isCurrent)
    }
}

// MARK: - A set

private struct DuaSetView: View {
    let book: LearnBook
    let group: DuaGroup
    @AppStorage private var last: String
    @AppStorage private var read: DuasRead
    @State private var place: DuaPlace?
    @State private var pickReciter = false
    @Environment(\.horizontalSizeClass) private var sizeClass

    init(book: LearnBook, group: DuaGroup) {
        (self.book, self.group) = (book, group)
        _last = AppStorage(wrappedValue: "", book.last)
        _read = AppStorage(wrappedValue: DuasRead(), book.read)
    }

    var body: some View {
        let duas = group.duas(in: book), current = book.library.current(last: last, read: read)?.id
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HeroCard {
                    DuaName(group.name(in: book), isTitle: true, in: book).accessibilityAddTraits(.isHeader)
                    Text("\(duas.count) \(book.many) · \(read.count(duas)) read").font(.footnote).opacity(0.8)
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 12)], spacing: 12) {
                    ForEach(duas) { dua in
                        Button { place = DuaPlace(dua: dua.id, isQuranOnly: group == .quran) } label: {
                            DuaRow(book: book, dua: dua, isRead: read.ids.contains(dua.id), isCurrent: dua.id == current)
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
        .navigationTitle(group == .quran ? "From the Qur’an" : group.name(in: book).en)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    let isRead = read.count(duas) == duas.count
                    Button {
                        if isRead { read.ids.subtract(duas.map(\.id)) } else { read.ids.formUnion(duas.map(\.id)) }
                    } label: { Label(isRead ? "Mark All as Not Read" : "Mark All as Read", systemImage: isRead ? "circle" : "checkmark.circle") }
                    DuaOptions(book: book, pickReciter: $pickReciter)
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .modifier(DuaReciterSheet(isPresented: $pickReciter))
        .navigationDestination(item: $place) { DuaPagesView(book: book, place: $0) }
    }
}

// MARK: - A dua

/// The duas side by side: a swipe or the buttons turn to the next and the previous one, also into another set.
private struct DuaPagesView: View {
    private let book: LearnBook
    private let duas: [LearnDua]
    /// The dua in view, which changes halfway through a swipe.
    @State private var index: Int?
    /// The dua the last swipe came to rest on.
    @State private var settled: Int
    @State private var pickReciter = false
    @AppStorage private var last: String
    @AppStorage private var read: DuasRead
    @AppStorage private var meaning: DuaMeaning
    @Environment(\.dismiss) private var dismiss

    init(book: LearnBook, place: DuaPlace) {
        self.book = book
        _last = AppStorage(wrappedValue: "", book.last)
        _read = AppStorage(wrappedValue: DuasRead(), book.read)
        _meaning = AppStorage(wrappedValue: .standard, book.meaning)
        duas = place.isQuranOnly ? DuaGroup.quran.duas(in: book) : book.library.duas
        let start = duas.firstIndex { $0.id == place.dua } ?? 0
        _index = State(initialValue: start)
        _settled = State(initialValue: start)
    }

    private var current: Int { index ?? settled }
    private var dua: LearnDua { duas[current] }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal) {
                LazyHStack(spacing: 0) {
                    ForEach(duas.indices, id: \.self) { number in
                        ScrollView {
                            DuaPage(book: book, dua: duas[number])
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
        .navigationTitle(DuaGroup.set(dua.set).name(in: book).en)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarVisibility(.hidden, for: .tabBar) // room for the page
        // The bar cannot follow the scrolling of a page inside the pages, so it keeps the screen's colour.
        .toolbarBackground(Palette.canvas, for: .navigationBar)
        .toolbarBackgroundVisibility(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    let isRead = read.ids.contains(dua.id)
                    Button { mark(dua, !isRead) } label: { Label(isRead ? "Mark as Not Read" : "Mark as Read", systemImage: isRead ? "circle" : "checkmark.circle") }
                    Button { UIPasteboard.general.string = dua.shared(meaning) } label: { Label("Copy", systemImage: "doc.on.doc") }
                    ShareLink(item: dua.shared(meaning)) { Label("Share", systemImage: "square.and.arrow.up") }
                    DuaOptions(book: book, pickReciter: $pickReciter)
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .modifier(DuaReciterSheet(isPresented: $pickReciter))
        .onAppear { last = dua.id }
        .arabicSound()
    }

    private func mark(_ dua: LearnDua, _ isRead: Bool) {
        if isRead { read.ids.insert(dua.id) } else { read.ids.remove(dua.id) }
    }

    /// Going on from a dua marks it as read, by swipe as by button.
    private func settle() {
        guard current != settled else { return }
        ArabicPlayer.shared.stop()
        if current > settled { mark(duas[settled], true) }
        settled = current
        last = dua.id
    }

    private func turn(to next: Int) {
        withAnimation(.snappy) { index = next }
        settle()
    }

    private var move: some View {
        let isEnd = current == duas.count - 1
        return HStack(spacing: 12) {
            Button { turn(to: current - 1) } label: { Text("Previous").frame(maxWidth: .infinity) }
                .secondaryActionStyle().controlSize(.large).disabled(current == 0)
            Button {
                if isEnd {
                    mark(dua, true)
                    dismiss()
                } else {
                    turn(to: current + 1)
                }
            } label: { Text(isEnd ? "Finish" : book == .duas ? "Next Dua" : "Next Hadith").frame(maxWidth: .infinity) }.primaryActionStyle()
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .readableBar(720)
        .background(Palette.canvas)
    }
}

private extension LearnDua {
    func shared(_ meaning: DuaMeaning) -> String {
        let words = lines.map { line in
            ([line.ar + (line.times.map { " (×\($0))" } ?? "")] + [meaning.of(line.meaning)]).joined(separator: "\n")
        }
        return ([meaning.of(title)] + words + ["— \(source.joined(separator: ", "))"]).joined(separator: "\n\n")
    }
}

private struct DuaPage: View {
    let book: LearnBook
    let dua: LearnDua
    @State private var player = ArabicPlayer.shared
    @AppStorage private var read: DuasRead
    @AppStorage private var meaning: DuaMeaning
    @AppStorage private var pronunciation: Bool
    @AppStorage(ArabicPlayer.reciterKey) private var reciter = ArabicPlayer.standardReciter
    @AppStorage private var voice: DuaVoice

    init(book: LearnBook, dua: LearnDua) {
        (self.book, self.dua) = (book, dua)
        _read = AppStorage(wrappedValue: DuasRead(), book.read)
        _meaning = AppStorage(wrappedValue: .standard, book.meaning)
        _pronunciation = AppStorage(wrappedValue: false, book.pronunciation)
        _voice = AppStorage(wrappedValue: .hamdan, book.voice)
    }

    private var isPlaying: Bool { player.current?.hasPrefix("dua-\(dua.id)-") == true }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            heading
            ForEach(Array(dua.lines.enumerated()), id: \.offset) { index, line in words(line, item: dua.items(voice, in: book)[index]) }
            source
            Text(dua.quran == nil ? "Read by \(voice.name), a computer voice from the UAE." : "Recited by \(MushafReciter.find(reciter).name).")
                .font(.footnote).foregroundStyle(Palette.muted).padding(.horizontal, 14)
        }
    }

    private var heading: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 14) {
                Text(book.library.number(dua)).font(.headline.monospacedDigit()).foregroundStyle(Palette.goldDeep)
                    .padding(.horizontal, 8).frame(minWidth: 44, minHeight: 40).background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                    .accessibilityHidden(true)
                DuaName(dua.title, isTitle: true, in: book).foregroundStyle(Palette.ink).accessibilityAddTraits(.isHeader)
                if read.ids.contains(dua.id) { Badge(text: "Read") }
                playButton
            }
            if dua.when.en != dua.title.en {
                Divider()
                Label {
                    if meaning == .urdu { DuaUrdu(dua.when.ur) } else { Text(meaning.of(dua.when)).font(.subheadline) }
                } icon: { Image(systemName: book == .duas ? "clock" : "person.fill").foregroundStyle(Palette.goldDeep) }
                    .foregroundStyle(Palette.muted)
            }
        }
        .card(padding: 12, radius: 18)
    }

    private var playButton: some View {
        Button {
            if isPlaying { player.stop() } else { player.playAll(dua.items(voice, in: book)) }
        } label: {
            ZStack {
                if isPlaying, player.isLoading { ProgressView().tint(.white) } else { Image(systemName: isPlaying ? "stop.fill" : "play.fill") }
            }
            .font(.title3).foregroundStyle(.white)
            .frame(width: 48, height: 48)
            .background(Palette.greenDeep, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(isPlaying ? "Stop" : "Play \(dua.title.en)")
    }

    private func words(_ line: LearnDua.Line, item: ArabicPlayer.Item) -> some View {
        // Where there are several parts, each can be heard by itself.
        let isPart = dua.lines.count > 1, isCurrent = player.current == item.id
        return VStack(alignment: .leading, spacing: 8) {
            if isPart || line.times != nil {
                HStack(spacing: 8) {
                    if let who = line.who { Text(meaning.of(who)).urdu(meaning == .urdu).font(.footnote.weight(.semibold)).foregroundStyle(Palette.goldDeep) }
                    if let times = line.times { Badge(text: "\(times) times", tint: Palette.goldDeep) }
                    Spacer()
                    if isPart {
                        Button { player.toggle(item) } label: {
                            Image(systemName: isCurrent ? "waveform" : "speaker.wave.2.fill")
                                .symbolEffect(.variableColor.iterative, isActive: isCurrent)
                                .foregroundStyle(isCurrent ? Palette.green : Palette.muted)
                                .frame(width: 44, height: 36)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(isCurrent ? "Stop" : "Play \(line.tr)")
                    }
                }
            }
            ArabicVerseText(line.ar, size: 27, relativeTo: .title2).foregroundStyle(Palette.ink)
            if pronunciation {
                Text(line.tr).font(.subheadline.italic()).foregroundStyle(Palette.goldDeep).fixedSize(horizontal: false, vertical: true)
            }
            Divider()
            if meaning == .urdu {
                DuaUrdu(line.ur).foregroundStyle(Palette.ink)
            } else {
                Text(meaning.of(line.meaning)).lineSpacing(3).foregroundStyle(Palette.ink).fixedSize(horizontal: false, vertical: true)
            }
        }
        .textSelection(.enabled)
        .card(padding: 14, radius: 18)
        .overlay { RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(isCurrent ? Palette.green : Palette.gold.opacity(0.35), lineWidth: isCurrent ? 2 : 1) }
    }

    private var source: some View {
        let isUrdu = meaning == .urdu
        let places = isUrdu ? dua.sourceUr : dua.source, grades = isUrdu ? dua.gradesUr : meaning == .roman ? dua.gradesRo : dua.grades
        let hadith = dua.quran == nil ? places : Array(places.dropFirst())
        return VStack(alignment: .leading, spacing: 8) {
            Label {
                if isUrdu { UrduText("سند", size: .text).fontWeight(.semibold) } else { Text("Reference").font(.subheadline.weight(.semibold)) }
            } icon: { Image(systemName: "book.closed.fill").font(.subheadline.weight(.semibold)) }
                .foregroundStyle(Palette.green)
                .accessibilityAddTraits(.isHeader)
            if dua.quran != nil { row(DuaText(en: "Qur’an", ro: "Quran", ur: "قرآن"), places[0]) }
            if !hadith.isEmpty { row(DuaText(en: "Hadith", ro: "Hadees", ur: "حدیث"), hadith.joined(separator: "\n")) }
            if !grades.isEmpty {
                row(DuaText(en: "Grade", ro: "Darja", ur: "درجہ"), grades.map { "\($0[0]): \($0[1])" }.joined(separator: "\n"))
            } else if dua.isInSahihCollection {
                row(DuaText(en: "Grade", ro: "Darja", ur: "درجہ"), meaning.of(DuaText(en: "In a collection of sahih hadith", ro: "Sahih ahadees ke majmue mein hai", ur: "صحیح احادیث کے مجموعے میں ہے")))
            }
            if let note = dua.note { row(DuaText(en: "Note", ro: "Wazahat", ur: "وضاحت"), meaning.of(note)) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .environment(\.layoutDirection, isUrdu ? .rightToLeft : .leftToRight)
        .textSelection(.enabled)
        .card(padding: 14, radius: 18)
    }

    private func row(_ title: DuaText, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            if meaning == .urdu {
                UrduText(title.ur, size: .text).foregroundStyle(Palette.muted).frame(minWidth: 56, alignment: .leading)
                DuaUrdu(text).foregroundStyle(Palette.ink)
            } else {
                Text(meaning.of(title)).foregroundStyle(Palette.muted).frame(minWidth: 56, alignment: .leading)
                Text(text).foregroundStyle(Palette.ink).frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .font(.subheadline)
        .accessibilityElement(children: .combine)
    }
}
