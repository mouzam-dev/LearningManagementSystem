import SwiftUI

// Flowing Text: the Qur'an ayah by ayah in the chosen Arabic font and size, with a translation.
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
    @AppStorage("quran.showTranslation") private var showTranslation = true
    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @AppStorage("mushaf.ayahBookmarks") private var ayahBookmarksRaw = ""

    @State private var surah: Int
    @State private var verses: [FlowingVerse] = []
    @State private var loadError: String?
    /// The Arabic is showing while its translation is still on the way.
    @State private var fetching = false
    @State private var topAyah: Int?
    @State private var pendingAyah: Int?
    @State private var highlight: Int?
    @State private var showIndex = false
    @State private var showSearch = false
    @State private var practice: QuranPractice?
    @State private var showSizer = false
    @State private var showTranslations = false
    @State private var sizerTimer: Task<Void, Never>?
    @State private var mushaf: MushafKind?

    private var chosen: QuranTranslation? { .find(translation) }
    private var model: MushafModel { .shared }
    private var audio: MushafAudio { .shared }

    /// Opens at the start of a surah when one is given, or at one of its ayat, marked; otherwise where reading stopped.
    init(startSurah: Int? = nil, startAyah: Int? = nil) {
        let saved = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
        let savedAyah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
        _surah = State(initialValue: startSurah ?? saved)
        _pendingAyah = State(initialValue: startSurah == nil ? savedAyah : startAyah)
        _highlight = State(initialValue: startAyah)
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
        .overlay(alignment: .trailing) {
            if showSizer {
                ArabicSizeSlider(value: $arabicSize, range: 20...52) { keepSizerOpen() }
                    .padding(.trailing, 12)
                    .transition(.move(edge: .trailing).combined(with: .opacity))
            }
        }
        .animation(.snappy, value: showSizer)
        .sheet(isPresented: $showIndex) {
            if let text = model.text, let layout = model.layouts[.fifteen] {
                MushafIndexSheet(kind: .fifteen, text: text, layout: layout, bookmarks: [],
                                 ayahBookmarks: ayahBookmarks.sorted(), current: 0, title: "Qur'an",
                                 showPages: false, onPick: { _, _ in }) { verse, isAyah in
                    go(to: verse, text: text, mark: isAyah)
                }
            }
        }
        .sheet(isPresented: $showTranslations) {
            TranslationPickerSheet(selection: showTranslation ? translation : 0)
        }
        .sheet(isPresented: $showSearch) {
            if let text = model.text, let layout = model.layouts[.fifteen] {
                MushafSearchSheet(text: text, layout: layout, showPages: false, onPick: { _, _ in }) { verse, isAyah in
                    go(to: verse, text: text, mark: isAyah)
                }
            }
        }
        .navigationDestination(item: $practice) { $0.screen }
        .navigationDestination(item: $mushaf) { kind in
            MushafReaderView(kind: kind, startSurah: surah)
        }
        .task {
            UserDefaults.standard.set(QuranResume.flowing, forKey: QuranResume.readerKey)
            await model.load(.fifteen)
        }
        .task(id: "\(surah)-\(translation)") { await load() }
        .onChange(of: audio.word) { _, word in follow(word) }
        .onChange(of: topAyah) { _, ayah in
            if let ayah, ayah > 0 {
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
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                header(text: text)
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
                ForEach(verses) { verse in
                    row(verse, text: text)
                        .id(verse.ayah)
                }
                if !verses.isEmpty { surahNavigation(text: text).padding(.vertical, 24) }
            }
            .scrollTargetLayout()
        }
        // The whole width, as the reader asked for; margins, not padding: keeping the place would shift the page sideways.
        .contentMargins(.horizontal, Device.isPad ? 32 : 16, for: .scrollContent)
        .scrollPosition(id: $topAyah, anchor: .top)
        .safeAreaInset(edge: .bottom) {
            MushafControls(text: text, startVerse: startVerse(text: text),
                           translation: showTranslation ? translation : 0)
                .readableBar()
                .padding(.bottom, 4)
        }
    }

    private func header(text: MushafText) -> some View {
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

    private func row(_ verse: FlowingVerse, text: MushafText) -> some View {
        let global = text.verseIndex(surah: surah, ayah: verse.ayah) ?? 0
        let marked = ayahBookmarks.contains(global)
        let playing = active?.ayah == verse.ayah
        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                AyahNumber(number: verse.ayah)
                if marked {
                    Image(systemName: "bookmark.fill")
                        .font(.footnote)
                        .foregroundStyle(Palette.gold)
                        .accessibilityLabel("Bookmarked")
                }
                Spacer()
            }
            arabic(verse)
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
        .onTapGesture {
            if audio.state == .playing || audio.state == .paused {
                Task { await audio.play(fromVerse: global, text: text) }
            } else {
                withAnimation(.snappy) { highlight = highlight == verse.ayah ? nil : verse.ayah }
            }
        }
        .contextMenu {
            Button {
                toggleBookmark(global)
            } label: {
                Label(marked ? "Remove Ayah Bookmark" : "Bookmark Ayah \(surah):\(verse.ayah)",
                      systemImage: marked ? "bookmark.slash" : "bookmark")
            }
            Divider()
            Button {
                highlight = nil
                Task { await audio.play(fromVerse: global, text: text) }
            } label: {
                Label("Play from This Ayah", systemImage: "play.fill")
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

    /// The ayah's Arabic, with the word being recited in green. (Shading behind joined Arabic letters
    /// breaks into stripes, so the ayah itself is shaded by its card instead.)
    @ViewBuilder
    private func arabic(_ verse: FlowingVerse) -> some View {
        let current = active?.ayah == verse.ayah ? active?.position : nil
        let face = ArabicFont.resolve(arabicFont)
        if face == .madinah {
            MadinahVerseText(verse: verse, size: arabicSize, current: current)
        } else if face == .indopak, let text = model.text, let index = text.verseIndex(surah: surah, ayah: verse.ayah) {
            // The Indo-Pak mushafs' own spelling, which comes with the app.
            joined(text.verseWords(index), current: current, face: face).accessibilityLabel(verse.arabic)
        } else {
            joined(verse.words, current: current, face: face)
        }
    }

    private func joined(_ words: [String], current: Int?, face: ArabicFont) -> some View {
        var line = AttributedString()
        for (index, word) in words.enumerated() {
            var part = AttributedString(word)
            if index + 1 == current { part.foregroundColor = Palette.green }
            line += part
            if index < words.count - 1 { line += AttributedString(" ") }
        }
        return Text(line)
            .font(face.font(size: arabicSize))
            .foregroundStyle(Palette.ink)
            .lineSpacing(arabicSize * face.lineSpacing)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.layoutDirection, .rightToLeft)
    }

    private func surahNavigation(text: MushafText) -> some View {
        HStack {
            if surah > 1, let previous = text.chapter(surah - 1) {
                Button { open(surah - 1, ayah: nil) } label: {
                    Label(previous.name, systemImage: "chevron.left")
                }
            }
            Spacer()
            if surah < 114, let next = text.chapter(surah + 1) {
                Button { open(surah + 1, ayah: nil) } label: {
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
            VStack(spacing: 0) {
                Text(model.text?.chapter(surah)?.name ?? "Surah \(surah)").font(.headline)
                Text(topAyah.flatMap { $0 > 0 ? "Ayah \($0)" : nil } ?? model.text?.chapter(surah)?.meaning ?? " ")
                    .font(.caption2)
                    .foregroundStyle(Palette.muted)
            }
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            QuranMoreMenu(searchTitle: "Search the Qur'an", surah: surah, search: { showSearch = true }, open: { practice = $0 })
            Button { showIndex = true } label: { Image(systemName: "list.bullet") }
                .accessibilityLabel("Surahs, juz and bookmarks")
            Menu {
                Toggle("Show Translation", isOn: $showTranslation)
                Button { showTranslations = true } label: {
                    Label(chosen.map { "\($0.language) · \($0.translator)" } ?? "Translation", systemImage: "character.bubble")
                }
                Section("Arabic Font") {
                    ForEach(ArabicFont.available) { face in
                        Toggle(face.title, isOn: Binding(
                            get: { ArabicFont.resolve(arabicFont) == face },
                            set: { if $0 { arabicFont = face.rawValue } }
                        ))
                    }
                }
                Section("Text Size") {
                    Button { showSizer = true; keepSizerOpen() } label: {
                        Label("Adjust Arabic Size", systemImage: "textformat.size")
                    }
                }
                Section("Open in Mushaf") {
                    ForEach(MushafKind.allCases) { kind in
                        Button { mushaf = kind } label: {
                            Label(kind.title, systemImage: kind.symbol)
                        }
                    }
                }
            } label: {
                Image(systemName: "character.book.closed")
            }
            .accessibilityLabel("Reading options")
        }
    }

    // MARK: Actions

    private func load() async {
        let key = "\(surah)-\(translation)"
        loadError = nil
        fetching = false
        var whole = FlowingStore.verses[key]
        if whole == nil { whole = await FlowingStore.saved(key) }
        guard !Task.isCancelled else { return }
        if let whole {
            FlowingStore.verses[key] = whole
            verses = whole
            await goToPending()
            return
        }
        // The Arabic at once; the rest when it arrives.
        let arabic = await FlowingStore.builtIn(surah)
        guard !Task.isCancelled else { return }
        verses = arabic
        fetching = true
        await goToPending()
        do {
            let loaded = try await QuranAPI.flowingVerses(chapter: surah, translation: translation)
            guard !Task.isCancelled else { return }
            FlowingStore.verses[key] = loaded
            FlowingStore.save(loaded, key)
            verses = loaded
        } catch {
            guard !Task.isCancelled else { return }
            loadError = error.localizedDescription
        }
        fetching = false
    }

    private func goToPending() async {
        if let pendingAyah {
            self.pendingAyah = nil
            try? await Task.sleep(for: .milliseconds(80))
            topAyah = pendingAyah > 1 ? pendingAyah : 0
        }
    }

    private func open(_ target: Int, ayah: Int?) {
        highlight = nil
        guard target != surah else {
            withAnimation(.snappy) { topAyah = (ayah ?? 1) > 1 ? ayah : 0 }
            return
        }
        pendingAyah = ayah ?? 1
        topAyah = nil
        surah = target
    }

    /// Jumps to an ayah from the index or search; ayah results stay highlighted.
    private func go(to verse: Int, text: MushafText, mark: Bool) {
        let target = text.verseSurah[verse]
        let ayah = text.verseAyah[verse]
        open(target, ayah: ayah)
        if mark { highlight = ayah }
    }

    /// Keeps the ayah being recited in view, and turns to the next surah when the recitation does.
    private func follow(_ word: Int?) {
        guard let word, let text = model.text else { return }
        let verse = text.verseIndex(forWord: word)
        let target = text.verseSurah[verse]
        let ayah = text.verseAyah[verse]
        if target != surah {
            open(target, ayah: ayah)
        } else if word == text.verseFirst[verse] || topAyah == nil {
            withAnimation(.snappy) { topAyah = ayah > 1 ? ayah : 0 }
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

    private func keepSizerOpen() {
        sizerTimer?.cancel()
        sizerTimer = Task {
            try? await Task.sleep(for: .seconds(3))
            guard !Task.isCancelled else { return }
            showSizer = false
        }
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
