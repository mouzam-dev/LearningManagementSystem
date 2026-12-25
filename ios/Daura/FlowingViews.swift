import SwiftUI

// Ayah by Ayah: the Qur'an one ayah after the other in the chosen Arabic font and size, with a translation.
// It works like the 15- and 16-line mushafs: it opens where you left off, plays the same reciters
// with the word being recited highlighted, keeps the same ayah bookmarks, and has the same index and search.

struct FlowingVerse: Identifiable, Codable {
    let ayah: Int
    /// The ayah's words in order, without the ayah-end sign; word n is position n in the reciters' timings.
    let words: [String]
    /// The same words as the Madinah Mushaf's fonts draw them, followed by the ayah-end sign.
    let glyphs: [MadinahFont.Glyph]
    /// The same words as the King Fahd Complex spells them, for its ordinary font.
    let hafs: [String]
    let translation: String
    var id: Int { ayah }
    var arabic: String { words.joined(separator: " ") }
}

extension QuranAPI {
    static func flowingVerses(chapter: Int, translation: Int) async throws -> [FlowingVerse] {
        struct Wrap: Decodable { var verses: [Raw] }
        struct Raw: Decodable {
            var verse_number: Int
            var words: [Word]?
            var text_uthmani: String?
            var translations: [Tr]?
        }
        struct Word: Decodable {
            var position: Int
            var char_type_name: String
            var text_uthmani: String?
            var text_qpc_hafs: String?
            var code_v2: String?
            var v2_page: Int?
        }
        struct Tr: Decodable { var text: String }
        // A translation from elsewhere is fetched beside the Arabic.
        let elsewhere = QuranTranslation.find(translation)?.quranEncKey != nil
        async let others = elsewhere ? Self.translation(chapter: chapter, id: translation) : []
        let url = API.quranURL("verses/by_chapter/\(chapter)", query: [
            "language": "en",
            "words": "true",
            "word_fields": "text_uthmani,text_qpc_hafs,code_v2,v2_page",
            "fields": "text_uthmani",
            "translations": elsewhere ? "" : "\(translation)",
            "per_page": "300",
        ])
        let wrap = try await APIClient().get(url, as: Wrap.self)
        let texts = try await others
        return wrap.verses.map { raw in
            let all = (raw.words ?? []).sorted { $0.position < $1.position }
            let glyphs = all.compactMap { word in
                word.code_v2.flatMap { code in word.v2_page.map { MadinahFont.Glyph(code: code, page: $0) } }
            }
            let hafs = all.compactMap(\.text_qpc_hafs)
            let words = all
                .filter { $0.char_type_name == "word" }
                .compactMap(\.text_uthmani)
            let fallback = (raw.text_uthmani ?? "").split(separator: " ").map(String.init)
            let text = texts.indices.contains(raw.verse_number - 1) ? texts[raw.verse_number - 1] : raw.translations?.first?.text
            let plain = (text ?? "")
                .replacingOccurrences(of: "<sup[^>]*>.*?</sup>", with: "", options: .regularExpression)
                .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
            return FlowingVerse(ayah: raw.verse_number, words: words.isEmpty ? fallback : words,
                                glyphs: glyphs.count == all.count ? glyphs : [], hafs: hafs.count == all.count && !all.isEmpty ? hafs : fallback, translation: plain)
        }
    }
}

extension QuranAPI {
    /// The written translation of every ayah of a surah.
    static func translation(chapter: Int, id: Int) async throws -> [String] {
        if let key = QuranTranslation.find(id)?.quranEncKey {
            struct Surah: Decodable {
                let result: [Ayah]
                struct Ayah: Decodable { let translation: String }
            }
            let url = URL(string: "https://quranenc.com/api/v1/translation/sura/\(key)/\(chapter)")!
            let (data, _) = try await URLSession.shared.data(from: url)
            return try JSONDecoder().decode(Surah.self, from: data).result.map {
                $0.translation.replacingOccurrences(of: "\\[\\d+\\]", with: "", options: .regularExpression) // footnote numbers
                    .trimmingCharacters(in: .whitespacesAndNewlines)
            }
        }
        struct Response: Decodable {
            let translations: [Item]
            struct Item: Decodable { let text: String }
        }
        guard let url = URL(string: "https://api.quran.com/api/v4/quran/translations/\(id)?chapter_number=\(chapter)") else { throw URLError(.badURL) }
        let (data, _) = try await URLSession.shared.data(from: url)
        return try JSONDecoder().decode(Response.self, from: data).translations.map {
            $0.text.replacingOccurrences(of: "<sup[^>]*>.*?</sup>", with: "", options: .regularExpression)
                .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        }
    }
}

/// Where a surah comes from without the internet: the Arabic that comes with the app, and whole surahs (with their
/// translation and the Madinah fonts' codes), kept for good once fetched.
enum FlowingStore {
    @MainActor static var verses: [String: [FlowingVerse]] = [:]

    private static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("FlowingText-1", isDirectory: true)

    static func saved(_ key: String) async -> [FlowingVerse]? {
        await Task.detached(priority: .userInitiated) {
            guard let data = try? Data(contentsOf: folder.appendingPathComponent(key + ".json")) else { return nil }
            return try? JSONDecoder().decode([FlowingVerse].self, from: data)
        }.value
    }

    static func save(_ verses: [FlowingVerse], _ key: String) {
        Task.detached(priority: .utility) {
            try? Download.makeFolder(folder)
            try? JSONEncoder().encode(verses).write(to: folder.appendingPathComponent(key + ".json"), options: .atomic)
        }
    }

    /// The whole surah, if it was fetched before.
    @MainActor static func kept(_ surah: Int, translation: Int) async -> [FlowingVerse]? {
        let key = "\(surah)-\(translation)"
        if let whole = verses[key] { return whole }
        let whole = await saved(key)
        if let whole { verses[key] = whole }
        return whole
    }

    /// The whole surah from the internet, which is then kept.
    @MainActor static func fetch(_ surah: Int, translation: Int) async throws -> [FlowingVerse] {
        let key = "\(surah)-\(translation)"
        let whole = try await QuranAPI.flowingVerses(chapter: surah, translation: translation)
        try Task.checkCancellation()
        verses[key] = whole
        save(whole, key)
        return whole
    }

    /// The surah as well as it can be had within a few seconds: without internet, the Arabic alone.
    @MainActor static func forReading(_ surah: Int, translation: Int) async -> [FlowingVerse] {
        if let whole = await kept(surah, translation: translation) { return whole }
        let fetched = await withTaskGroup(of: [FlowingVerse]?.self) { group in
            group.addTask { try? await fetch(surah, translation: translation) }
            group.addTask { try? await Task.sleep(for: .seconds(6)); return nil }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
        if let fetched, !fetched.isEmpty { return fetched }
        return await builtIn(surah)
    }

    /// The surah's Arabic from the app itself, with no translation yet.
    static func builtIn(_ surah: Int) async -> [FlowingVerse] {
        guard let ayat = try? await RecitationChecker.surah(surah).ayat else { return [] }
        return ayat.enumerated().map { index, words in
            // The Madinah font has its own codes for sukoon and for a silent letter's mark, and numbers in a ring.
            let number = (index + 1).formatted(.number.grouping(.never).locale(Locale(identifier: "ar@numbers=arab")))
            let hafs = words.map { $0.replacingOccurrences(of: "\u{0652}", with: "\u{06E1}").replacingOccurrences(of: "\u{06DF}", with: "\u{0652}") }
            return FlowingVerse(ayah: index + 1, words: words, glyphs: [], hafs: hafs + [number], translation: "")
        }
    }
}

struct FlowingReaderView: View {
    @AppStorage("flowing.surah") private var savedSurah = 1
    @AppStorage("flowing.ayah") private var savedAyah = 1
    @AppStorage("quran.translation") private var translation = 20
    @AppStorage(FlowingLook.translationKey) private var showTranslation = false
    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @AppStorage("mushaf.ayahBookmarks") private var ayahBookmarksRaw = ""
    @AppStorage(TajweedColour.onKey) private var tajweed = false
    @AppStorage(TajweedProfile.key) private var tajweedProfile = TajweedProfile.tarteel.rawValue
    @AppStorage(FlowingLook.numbersKey) private var numbers = false
    @AppStorage(FlowingLook.lineHeightKey) private var lineHeight = FlowingLook.standard
    @AppStorage(FlowingLook.continuousKey) private var continuous = false

    @State private var surah: Int
    @State private var verses: [FlowingVerse] = []
    @State private var loadError: String?
    /// The Arabic is showing while its translation is still on the way.
    @State private var fetching = false
    /// The row at the top: 0 for the surah's card, an ayah, or a line of the running text.
    @State private var top: Int?
    @State private var lines: [FlowingLine] = []
    /// How `lines` are set; until then nothing of the text shows.
    @State private var isSet: FlowingSetting?
    @State private var width: CGFloat = 0
    /// Counts the times the text came.
    @State private var version = 0
    @State private var pendingAyah: Int?
    @State private var highlight: Int?
    @State private var practice: QuranPractice?
    @State private var showLook = false
    @State private var isReading = false
    /// Reading Mode opens with the reader.
    @State private var opensReading: Bool
    /// The ayah it begins at, marked, when it opens so.
    @State private var begin: Int?
    /// Where Reading Mode stopped, until the page is there.
    @State private var readTo: FlowingReadingView.Place?
    @State private var scroll = ScrollBox()
    /// The page goes with the recitation: it was started here, or the reader was opened to listen.
    @State private var follows: Bool
    /// The page is where the user reads, and not where the reciter has brought it.
    @State private var reads: Bool
    @State private var tajweedAyah: TajweedAyahSheet.Ayah?

    private var chosen: QuranTranslation? { .find(translation) }
    private var model: MushafModel { .shared }
    private var audio: MushafAudio { .shared }

    /// Opens at the start of a surah when one is given, or at one of its ayat, marked; otherwise where reading stopped.
    /// `listening`: where the recitation is or was, which leaves the reading place as it is.
    /// `reading`: at once in Reading Mode.
    init(startSurah: Int? = nil, startAyah: Int? = nil, listening: Bool = false, reading: Bool = false) {
        let saved = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
        let savedAyah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
        _surah = State(initialValue: startSurah ?? saved)
        _pendingAyah = State(initialValue: startSurah == nil ? savedAyah : startAyah)
        _highlight = State(initialValue: startAyah)
        _follows = State(initialValue: listening)
        _reads = State(initialValue: !listening)
        _opensReading = State(initialValue: reading)
    }

    private var face: ArabicFont { .resolve(arabicFont) }
    /// Tajweed colours are switched on, and the font can show them.
    private var colouring: Bool { tajweed && TajweedLetters.covers(face) }

    private var setting: FlowingSetting {
        // Only what the text on the screen depends on.
        continuous ? FlowingSetting(isContinuous: true, surah: surah, version: version, face: face, size: arabicSize, width: width, colouring: colouring && TajweedLetters.shared.isLoaded)
            : FlowingSetting(isContinuous: false, face: .system, size: 0, width: 0, colouring: false)
    }

    /// The lines of the running text have the ids of their first words, above those of the ayat.
    fileprivate static let lineIDs = 1000

    /// The ayah at the top, or 0 at the surah's card.
    private var topAyah: Int? {
        guard let top, top >= Self.lineIDs else { return top }
        return lines.first { $0.id == top - Self.lineIDs }?.place
    }

    private func rowID(_ ayah: Int) -> Int {
        guard ayah > 1 else { return 0 }
        guard isSet?.isContinuous == true else { return ayah }
        let line = lines.first { $0.parts.contains { $0.ayah == ayah && $0.words[0].position == 1 } }
        return line.map { $0.id + Self.lineIDs } ?? 0
    }

    private var ayahBookmarks: Set<Int> { Set(ayahBookmarksRaw.split(separator: ",").compactMap { Int($0) }) }

    /// The word being recited in this surah: its ayah and its position in that ayah.
    private var active: (ayah: Int, position: Int)? {
        guard audio.state != .idle, let word = audio.word, let text = model.text else { return nil }
        let verse = text.verseIndex(forWord: word)
        guard text.verseSurah[verse] == surah else { return nil }
        return (text.verseAyah[verse], word - text.verseFirst[verse] + 1)
    }

    var body: some View {
        Group {
            if let text = model.text {
                reader(text: text)
            } else {
                LoadingState(text: "Opening the Qur'an…")
            }
        }
        .dauraScreen(readable: false) // the whole width
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .toolbar { toolbar }
        // Nothing to see until Reading Mode is over it.
        .overlay { if opensReading { Palette.canvas.ignoresSafeArea() } }
        .sheet(isPresented: $showLook) { FlowingLookView() }
        .task(id: setting) { await setText(setting) }
        .sheet(item: $tajweedAyah) { TajweedAyahSheet(ayah: $0, face: face, look: TajweedLook(profile: tajweedProfile)) }
        .navigationDestination(item: $practice) { $0.screen }
        .fullScreenCover(isPresented: $isReading) {
            if let text = model.text {
                FlowingReadingView(text: text, surah: begin.map { text.verseSurah[$0] } ?? surah, ayah: begin.map { text.verseAyah[$0] } ?? max(1, topAyah ?? 1), begin: begin.map { ReadingAyah.begin(in: $0, text: text) },
                                   translation: translation, showTranslation: showTranslation) { readTo = $0 }
            }
        }
        .onChange(of: isReading) { _, reading in
            // Goes on where reading stopped.
            guard !reading else { return }
            ReadingAyah.isOpen = false
            begin = nil
            guard let readTo else { return }
            if readTo.surah == surah {
                highlight = nil
                Task { await stay(at: readTo.ayah) }
            } else {
                open(readTo.surah, ayah: readTo.ayah)
            }
        }
        .task {
            UserDefaults.standard.set(QuranResume.flowing, forKey: QuranResume.readerKey)
            await model.load(.fifteen)
            guard opensReading, let text = model.text, let verse = QuranResume.verse(in: text) else { opensReading = false; return }
            if colouring { await TajweedLetters.shared.load() } // the text would change under Reading Mode
            await openReading { startReading(at: verse) }
        }
        .task(id: "\(surah)-\(translation)") { await load() }
        .task(id: colouring) { if colouring { await TajweedLetters.shared.load() } }
        .onChange(of: audio.word) { _, word in follow(word) }
        .onChange(of: audio.state) { old, new in
            if old == .idle || old == .paused, new == .loading || new == .playing { listen() }
        }
        .onChange(of: top) {
            if reads, let ayah = topAyah, ayah > 0 {
                savedSurah = surah
                savedAyah = ayah
            }
        }
        .alert("Recitation", isPresented: Binding(get: { audio.error != nil }, set: { if !$0 { audio.error = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(audio.error ?? "")
        }
    }

    // MARK: Layout

    private func reader(text: MushafText) -> some View {
        ScrollViewReader { proxy in
            page(text: text).onAppear { scroll.proxy = proxy }
        }
    }

    private func page(text: MushafText) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                FlowingHeader(surah: surah, text: text)
                    .padding(.bottom, 12)
                    .id(0)
                if verses.isEmpty && loadError == nil {
                    ProgressView().frame(maxWidth: .infinity).padding(40)
                }
                if loadError != nil, !verses.isEmpty, showTranslation {
                    HStack {
                        Label("The translation needs internet the first time.", systemImage: "wifi.slash")
                            .font(.footnote).foregroundStyle(Palette.muted)
                        Spacer()
                        Button("Try Again") { Task { await load() } }.font(.footnote.weight(.semibold))
                    }
                    .padding(.vertical, 8)
                }
                if let loadError, verses.isEmpty {
                    ContentUnavailableView {
                        Label("Could not load this surah", systemImage: "wifi.slash")
                    } description: {
                        Text(loadError)
                    } actions: {
                        Button("Try Again") { Task { await load() } }
                    }
                }
                if isSet?.isContinuous == true {
                    let height = FlowingLook.lineHeight(lineHeight, face: face, size: arabicSize)
                    // Their own ids, not ones given with `.id`: a page is only found by those before its lines are drawn.
                    ForEach(lines, id: \.rowID) { line in
                        lineRow(line, height: height, text: text)
                    }
                } else if !continuous {
                    ForEach(verses) { verse in
                        row(verse, text: text)
                            .id(verse.ayah)
                    }
                }
                if !verses.isEmpty { surahNavigation(text: text).padding(.vertical, 24) }
            }
            .scrollTargetLayout()
            .background { ScrollFinder { scroll.view = $0 } }
        }
        // The whole width, as the reader asked for; margins, not padding: keeping the place would shift the page sideways.
        .contentMargins(.horizontal, Device.isPad ? 32 : 16, for: .scrollContent)
        .scrollPosition(id: $top, anchor: .top)
        .onScrollPhaseChange { _, phase in
            if phase == .interacting { ReadingAyah.kept = nil }
            if phase != .idle, !follows || audio.state == .idle || audio.state == .paused { reads = true }
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 - (Device.isPad ? 64 : 32) }
        .safeAreaInset(edge: .bottom) {
            MushafControls(text: text, startVerse: startVerse(text: text),
                           translation: showTranslation ? translation : 0)
                .besideReadingButton(startReading)
                .readingButton(startReading)
                .readableBar()
                .padding(.bottom, 4)
        }
    }

    private func row(_ verse: FlowingVerse, text: MushafText) -> some View {
        let global = text.verseIndex(surah: surah, ayah: verse.ayah) ?? 0
        let marked = ayahBookmarks.contains(global)
        let playing = active?.ayah == verse.ayah
        return VStack(alignment: .leading, spacing: 12) {
            // The number and the bookmark stand in the corner, beside the Arabic.
            HStack(alignment: .top, spacing: 8) {
                if numbers || marked {
                    VStack(spacing: 6) {
                        if numbers { AyahNumber(number: verse.ayah) }
                        if marked {
                            Image(systemName: "bookmark.fill")
                                .font(.footnote)
                                .foregroundStyle(Palette.gold)
                                .accessibilityLabel("Bookmarked")
                        }
                    }
                }
                FlowingArabic(verse: verse, surah: surah, current: playing ? active?.position : nil)
            }
            if showTranslation && verse.translation.isEmpty && fetching {
                // About as long as the translation will be, so the page moves little when it comes.
                Text(String(repeating: "translation ", count: max(2, verse.words.count)))
                    .font(.body)
                    .foregroundStyle(.tertiary)
                    .redacted(reason: .placeholder)
                    .accessibilityHidden(true)
            }
            if showTranslation && !verse.translation.isEmpty {
                Text(verse.translation)
                    .foregroundStyle(playing && audio.translating ? Palette.green : chosen?.rightToLeft == true ? Palette.ink : .secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .multilineTextAlignment(.leading)
                    .translationText(chosen, font: .body)
            }
        }
        .padding(.vertical, 16)
        .padding(.horizontal, 8)
        .background {
            if highlight == verse.ayah || playing {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Palette.gold.opacity(playing ? 0.1 : 0.14))
            }
        }
        .padding(.horizontal, -8)
        .background {
            if verse.ayah.isMultiple(of: 2) {
                Palette.stripe.padding(.horizontal, -16) // out to the edges of the screen, past the content margins
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { choose(verse.ayah, text: text) }
        .contextMenu { actions(verse, text: text) }
    }

    private func lineRow(_ line: FlowingLine, height: CGFloat, text: MushafText) -> some View {
        FlowingLineView(line: line, setting: setting, height: height, current: active, chosen: highlight,
                        isBookmarked: { ayahBookmarks.contains(text.verseIndex(surah: surah, ayah: $0) ?? -1) },
                        onTap: { choose($0, text: text) }) { ayah in
            if let verse = verses.first(where: { $0.ayah == ayah }) { actions(verse, text: text) }
        }
    }

    private func choose(_ ayah: Int, text: MushafText) {
        if audio.state == .playing || audio.state == .paused {
            listen()
            Task { await audio.play(fromVerse: text.verseIndex(surah: surah, ayah: ayah) ?? 0, text: text) }
        } else {
            withAnimation(.snappy) { highlight = highlight == ayah ? nil : ayah }
        }
    }

    @ViewBuilder private func actions(_ verse: FlowingVerse, text: MushafText) -> some View {
        let global = text.verseIndex(surah: surah, ayah: verse.ayah) ?? 0
        let marked = ayahBookmarks.contains(global)
        Group {
            Button {
                toggleBookmark(global)
            } label: {
                Label(marked ? "Remove Ayah Bookmark" : "Bookmark Ayah \(surah):\(verse.ayah)",
                      systemImage: marked ? "bookmark.slash" : "bookmark")
            }
            Divider()
            Button {
                highlight = nil
                listen()
                Task { await audio.play(fromVerse: global, text: text) }
            } label: {
                Label("Play from This Ayah", systemImage: "play.fill")
            }
            if colouring {
                Button {
                    tajweedAyah = .init(title: "Tajweed in \(surah):\(verse.ayah)", words: text.wordRange(global))
                } label: {
                    Label("Tajweed in This Ayah", systemImage: "paintpalette")
                }
            }
            Button {
                UIPasteboard.general.string = share(verse, text: text)
            } label: {
                Label("Copy Ayah", systemImage: "doc.on.doc")
            }
            ShareLink(item: share(verse, text: text)) {
                Label("Share", systemImage: "square.and.arrow.up")
            }
        }
    }

    private func surahNavigation(text: MushafText) -> some View {
        HStack {
            if surah > 1, let previous = text.chapter(surah - 1) {
                Button { read(); open(surah - 1, ayah: nil) } label: {
                    Label(previous.name, systemImage: "chevron.left")
                }
            }
            Spacer()
            if surah < 114, let next = text.chapter(surah + 1) {
                Button { read(); open(surah + 1, ayah: nil) } label: {
                    Label(next.name, systemImage: "chevron.right").labelStyle(TrailingIconLabelStyle())
                }
            }
        }
        .buttonStyle(.bordered)
        .tint(Palette.green)
    }

    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            FlowingTitle(surah: surah, chapter: model.text?.chapter(surah), ayah: topAyah.flatMap { $0 > 0 ? $0 : nil })
        }
        ToolbarItem(placement: .topBarTrailing) {
            QuranMoreMenu(title: "View Options", symbol: "textformat.size", surah: surah,
                          hasTajweed: true,
                          action: { showLook = true }, open: { practice = $0 })
        }
    }

    // MARK: Actions

    /// Reading Mode has no player, so what plays stops.
    private func startReading() { startReading(at: nil) }

    /// `verse`: the ayah to begin at, marked, and not the one on the screen.
    private func startReading(at verse: Int?) {
        opensReading = false
        begin = verse
        audio.pause()
        read()
        showLook = false
        readTo = nil
        ReadingAyah.isOpen = true
        isReading = true
    }

    /// The page goes with the reciter from here.
    private func listen() {
        follows = true
        reads = false
    }

    /// The user goes on by themselves.
    private func read() {
        follows = false
        reads = true
    }

    private func load() async {
        loadError = nil
        fetching = false
        let whole = await FlowingStore.kept(surah, translation: translation)
        guard !Task.isCancelled else { return }
        if let whole {
            show(whole)
            await goToPending()
            return
        }
        // The Arabic at once; the rest when it arrives.
        let arabic = await FlowingStore.builtIn(surah)
        guard !Task.isCancelled else { return }
        show(arabic)
        fetching = true
        await goToPending()
        do {
            let loaded = try await FlowingStore.fetch(surah, translation: translation)
            guard !Task.isCancelled else { return }
            show(loaded)
        } catch {
            guard !Task.isCancelled else { return }
            loadError = error.localizedDescription
        }
        fetching = false
    }

    private func show(_ loaded: [FlowingVerse]) {
        verses = loaded
        version += 1
    }

    private func goToPending() async {
        // The running text goes there itself, once its lines are set.
        if !continuous, let pendingAyah {
            self.pendingAyah = nil
            try? await Task.sleep(for: .milliseconds(80))
            await place(at: pendingAyah)
        }
    }

    /// Sets the text as it was chosen, and stays at the ayah it was at.
    private func setText(_ new: FlowingSetting) async {
        guard new != isSet else { return }
        guard new.isContinuous else {
            let place = topAyah
            let was = isSet
            isSet = new
            lines = []
            guard was != nil, let place, !verses.isEmpty else { return }
            await stay(at: place)
            return
        }
        guard !verses.isEmpty, width > 0, let text = model.text else { return }
        // The sliders pass many sizes on their way.
        if isSet?.isContinuous == true, isSet?.version == new.version { try? await Task.sleep(for: .milliseconds(60)) }
        guard !Task.isCancelled else { return }
        let set = await new.lines(verses, surah: surah, text: text)
        guard !Task.isCancelled else { return }
        let place = pendingAyah ?? topAyah
        pendingAyah = nil
        lines = set
        isSet = new
        if let place { await stay(at: place) }
    }

    private func stay(at ayah: Int) async {
        top = nil
        try? await Task.sleep(for: .milliseconds(50))
        guard !Task.isCancelled else { pendingAyah = ayah; return }
        await place(at: ayah)
    }

    /// To the start of an ayah, or to the very line where Reading Mode stopped.
    private func place(at ayah: Int) async {
        guard let left = readTo, left.surah == surah else { await go(to: rowID(ayah)); return }
        readTo = nil
        if left.ayah > 0, isSet?.isContinuous == true, let word = left.word, let line = lines.last(where: { $0.id <= word }) {
            await go(to: line.id + Self.lineIDs, into: left.into, of: left.height)
        } else {
            // Its own row, where the first ayah otherwise shows the card as well.
            await go(to: isSet?.isContinuous == true ? rowID(left.ayah) : left.ayah, into: left.into, of: left.height)
        }
    }

    /// To a row, and as many points further down in it, `of` its height. `top` alone tells which row it is, but may leave
    /// a page of new rows at its start. Twice: the first time, the heights of the rows above are guesses.
    private func go(to row: Int, into: CGFloat = 0, of height: CGFloat = 0) async {
        top = row
        for _ in 1...2 {
            try? await Task.sleep(for: .milliseconds(60))
            guard !Task.isCancelled, let view = scroll.view, !view.isTracking else { return }
            // The part of the row that lies at the same part of the screen. Not `contentOffset`: the page would go back to the row's top.
            let more = height - view.bounds.inset(by: view.adjustedContentInset).height
            scroll.proxy?.scrollTo(row, anchor: into > 1 && abs(more) > 1 ? UnitPoint(x: 0.5, y: into / more) : .top)
        }
    }

    private func open(_ target: Int, ayah: Int?) {
        highlight = nil
        guard target != surah else {
            withAnimation(.snappy) { top = rowID(ayah ?? 1) }
            return
        }
        pendingAyah = ayah ?? 1
        top = nil
        verses = []
        lines = []
        surah = target
    }

    /// Keeps the ayah being recited in view, and turns to the next surah when the recitation does.
    private func follow(_ word: Int?) {
        guard follows, let word, let text = model.text else { return }
        let verse = text.verseIndex(forWord: word)
        let target = text.verseSurah[verse]
        let ayah = text.verseAyah[verse]
        if target != surah {
            open(target, ayah: ayah)
        } else if isSet?.isContinuous == true {
            // Line by line, as an ayah may be longer than the screen.
            guard let line = lines.last(where: { $0.id <= word }), line.id + Self.lineIDs != top, line.id != lines.first?.id || top != 0 else { return }
            withAnimation(.snappy) { top = line.id == lines.first?.id ? 0 : line.id + Self.lineIDs }
        } else if word == text.verseFirst[verse] || top == nil {
            withAnimation(.snappy) { top = rowID(ayah) }
        }
    }

    private func startVerse(text: MushafText) -> Int {
        let ayah = highlight ?? max(1, topAyah ?? 1)
        return text.verseIndex(surah: surah, ayah: ayah) ?? text.verseIndex(surah: surah, ayah: 1) ?? 0
    }

    private func toggleBookmark(_ verse: Int) {
        var set = ayahBookmarks
        if set.contains(verse) { set.remove(verse) } else { set.insert(verse) }
        ayahBookmarksRaw = set.sorted().map(String.init).joined(separator: ",")
    }

    private func share(_ verse: FlowingVerse, text: MushafText) -> String {
        let name = text.chapter(surah)?.name ?? ""
        return "\(verse.arabic)\n\n\(verse.translation)\n— \(name) \(surah):\(verse.ayah)"
    }
}

private extension FlowingLine {
    var rowID: Int { id + FlowingReaderView.lineIDs }
}

/// Holds the reader's scroll view.
@MainActor private final class ScrollBox {
    weak var view: UIScrollView?
    var proxy: ScrollViewProxy?
}

/// The card a surah opens with.
struct FlowingHeader: View {
    let surah: Int
    let text: MushafText
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    var body: some View {
        let chapter = text.chapter(surah)
        return HeroCard {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(chapter?.meaning ?? "")
                        .font(.title3.weight(.semibold))
                    Text("Surah \(surah) · \(chapter?.ayahs ?? 0) ayat")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.8))
                }
                Spacer()
                Text(chapter?.arabic ?? "")
                    .arabicFont(size: 34, relativeTo: .largeTitle)
            }
            if surah != 1 && surah != 9 {
                Divider().overlay(.white.opacity(0.25)).padding(.vertical, 8)
                Text(ArabicFont.resolve(arabicFont).bismillah)
                    .arabicFont(size: 24, relativeTo: .title2)
                    .frame(maxWidth: .infinity)
            }
        }
        .padding(.top, 8)
    }
}

/// The ayah's Arabic, with the word being recited in green. (Shading behind joined Arabic letters
/// breaks into stripes, so the ayah itself is shaded by its card instead.)
struct FlowingArabic: View {
    let verse: FlowingVerse
    let surah: Int
    /// The word being recited, by its place in the ayah.
    let current: Int?
    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @AppStorage(TajweedColour.onKey) private var tajweed = false
    @AppStorage(TajweedProfile.key) private var tajweedProfile = TajweedProfile.tarteel.rawValue
    @AppStorage(FlowingLook.lineHeightKey) private var lineHeight = FlowingLook.standard
    @Environment(\.isReadingAloud) private var isReadingAloud
    @Environment(\.readingSpan) private var span

    private var face: ArabicFont { .resolve(arabicFont) }
    private var colouring: Bool { tajweed && TajweedLetters.covers(face) }
    private func spacing(_ base: CGFloat? = nil) -> CGFloat { FlowingLook.lineSpacing(lineHeight, face: face, size: arabicSize, base: base) }

    @ViewBuilder
    var body: some View {
        if colouring, let text = MushafModel.shared.text, let index = text.verseIndex(surah: surah, ayah: verse.ayah),
           TajweedLetters.shared.word(text.verseFirst[index], face: face) != nil {
            // The Madinah pages' own lettering draws a word in one piece, so the ordinary Madinah font stands in for it.
            TajweedVerseText(words: text.wordRange(index), face: face, size: arabicSize, current: current,
                             look: TajweedLook(profile: tajweedProfile), spacing: spacing())
                .accessibilityLabel(verse.arabic)
        } else if face == .madinah {
            MadinahVerseText(verse: verse, size: arabicSize, current: current, spacing: spacing(arabicSize * 0.4))
        } else if face == .indopak, let text = MushafModel.shared.text, let index = text.verseIndex(surah: surah, ayah: verse.ayah) {
            // The Indo-Pak mushafs' own spelling, which comes with the app.
            joined(text.verseWords(index), current: current, face: face).accessibilityLabel(verse.arabic)
        } else {
            joined(verse.words, current: current, face: face, endSign: true).accessibilityLabel(verse.arabic)
        }
    }

    private func joined(_ words: [String], current: Int?, face: ArabicFont, endSign: Bool = false) -> some View {
        var line = AttributedString(), before = AttributedString(), read = AttributedString()
        for (index, word) in words.enumerated() {
            var part = AttributedString(word)
            if index + 1 == current {
                if isReadingAloud {
                    (before, read, line) = (line, part, AttributedString())
                    part = AttributedString()
                } else { part.foregroundColor = Palette.green }
            } else if isReadingAloud, let current, index + 1 > current, index + 1 < current + span {
                read += line + part // the space before it
                (line, part) = (AttributedString(), AttributedString())
            }
            line += part
            if index < words.count - 1 { line += AttributedString(" ") }
        }
        if endSign {
            var sign = AttributedString(" " + FlowingLook.endSign(verse.ayah))
            sign.font = Font(FlowingLook.endSignFont(arabicSize))
            sign.foregroundColor = Palette.goldDeep
            line += sign
        }
        return Text(before: before, reading: read, after: line)
            .font(face.font(size: arabicSize))
            .foregroundStyle(Palette.ink)
            .arabicLineSpacing(spacing(), face: face, size: arabicSize)
            .readStarts(isReadingAloud ? words : [])
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }
}

/// The surah's Arabic name in the chosen Arabic font, and below it its name in the supporting language with the ayah being read.
private struct FlowingTitle: View {
    let surah: Int
    let chapter: MushafChapter?
    let ayah: Int?
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    private var name: String {
        switch language {
        case .english: chapter?.name ?? "Surah \(surah)"
        case .urdu: chapter?.urdu ?? "سورۃ \(surah)"
        }
    }

    private var place: String {
        guard let ayah else { return name }
        return language == .urdu ? "\(name) · آیت \(ayah)" : "\(name) · Ayah \(ayah)"
    }

    var body: some View {
        VStack(spacing: 0) {
            // Fixed sizes: the bar does not grow with the text size.
            if let chapter {
                // The fonts differ in how tall their lines are, so the line has a height of its own.
                Text(ArabicFont.resolve(arabicFont).styled(chapter.arabic, size: 22)).fixedSize().frame(height: 27)
            }
            Text(place)
                .font(.system(size: language == .urdu ? 14 : 12))
                .urdu(language == .urdu)
                .foregroundStyle(Palette.muted)
                .environment(\.layoutDirection, language == .urdu ? .rightToLeft : .leftToRight)
        }
        .lineLimit(1)
        .fixedSize()
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

private struct TrailingIconLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 6) {
            configuration.title
            configuration.icon
        }
    }
}
