import SwiftUI

// Flowing Text: the Qur'an ayah by ayah in the chosen Arabic font and size, with a translation.
// It works like the 15- and 16-line mushafs: it opens where you left off, plays the same reciters
// with the word being recited highlighted, keeps the same ayah bookmarks, and has the same index and search.

struct FlowingVerse: Identifiable {
    let ayah: Int
    /// The ayah's words in order, without the ayah-end sign; word n is position n in the reciters' timings.
    let words: [String]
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
        }
        struct Tr: Decodable { var text: String }
        let url = API.quranURL("verses/by_chapter/\(chapter)", query: [
            "language": "en",
            "words": "true",
            "word_fields": "text_uthmani",
            "fields": "text_uthmani",
            "translations": "\(translation)",
            "per_page": "300",
        ])
        let wrap = try await APIClient().get(url, as: Wrap.self)
        return wrap.verses.map { raw in
            let words = (raw.words ?? [])
                .filter { $0.char_type_name == "word" }
                .sorted { $0.position < $1.position }
                .compactMap(\.text_uthmani)
            let fallback = (raw.text_uthmani ?? "").split(separator: " ").map(String.init)
            let plain = (raw.translations?.first?.text ?? "")
                .replacingOccurrences(of: "<sup[^>]*>.*?</sup>", with: "", options: .regularExpression)
                .replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
            return FlowingVerse(ayah: raw.verse_number, words: words.isEmpty ? fallback : words, translation: plain)
        }
    }
}

/// Surahs already fetched this session, so moving between them is instant.
@MainActor
private enum FlowingCache {
    static var verses: [String: [FlowingVerse]] = [:]
}

/// The translations the reader offers.
let quranTranslations: [(id: Int, name: String)] = [
    (20, "Saheeh International"),
    (203, "Al-Hilali & Khan"),
    (54, "Junagarhi (Urdu)"),
]

struct FlowingReaderView: View {
    @AppStorage("flowing.surah") private var savedSurah = 1
    @AppStorage("flowing.ayah") private var savedAyah = 1
    @AppStorage("quran.translation") private var translation = 20
    @AppStorage("quran.showTranslation") private var showTranslation = true
    @AppStorage("quran.arabicSize") private var arabicSize = 28.0
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.mishafi.rawValue
    @AppStorage("mushaf.ayahBookmarks") private var ayahBookmarksRaw = ""

    @State private var surah: Int
    @State private var verses: [FlowingVerse] = []
    @State private var loadError: String?
    @State private var topAyah: Int?
    @State private var pendingAyah: Int?
    @State private var highlight: Int?
    @State private var showIndex = false
    @State private var showSearch = false
    @State private var showSizer = false
    @State private var sizerTimer: Task<Void, Never>?
    @State private var mushaf: MushafKind?

    private var model: MushafModel { .shared }
    private var audio: MushafAudio { .shared }

    /// Opens at the start of a surah when one is given, otherwise where reading stopped.
    init(startSurah: Int? = nil) {
        let saved = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
        let savedAyah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
        _surah = State(initialValue: startSurah ?? saved)
        _pendingAyah = State(initialValue: startSurah == nil ? savedAyah : nil)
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
        .dauraScreen()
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
                                 ayahBookmarks: ayahBookmarks.sorted(), current: 0, title: "Flowing Text",
                                 showPages: false, onPick: { _, _ in }) { verse, isAyah in
                    go(to: verse, text: text, mark: isAyah)
                }
            }
        }
        .sheet(isPresented: $showSearch) {
            if let text = model.text, let layout = model.layouts[.fifteen] {
                MushafSearchSheet(text: text, layout: layout, showPages: false, onPick: { _, _ in }) { verse, isAyah in
                    go(to: verse, text: text, mark: isAyah)
                }
            }
        }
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
                if let loadError {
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
                    Divider().opacity(0.6)
                }
                if !verses.isEmpty { surahNavigation(text: text).padding(.vertical, 24) }
            }
            .scrollTargetLayout()
            .padding(.horizontal)
        }
        .scrollPosition(id: $topAyah, anchor: .top)
        .safeAreaInset(edge: .bottom) {
            MushafControls(text: text, startVerse: startVerse(text: text))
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
                    .font(.system(size: 34))
            }
            if surah != 1 && surah != 9 {
                Divider().overlay(.white.opacity(0.25)).padding(.vertical, 8)
                Text("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ")
                    .font(.title2)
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
            if showTranslation && !verse.translation.isEmpty {
                Text(verse.translation)
                    .font(translation == 54 ? .title3 : .body)
                    .foregroundStyle(translation == 54 ? Palette.ink : .secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .multilineTextAlignment(.leading)
                    .environment(\.layoutDirection, translation == 54 ? .rightToLeft : .leftToRight)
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
    private func arabic(_ verse: FlowingVerse) -> some View {
        let face = ArabicFont.resolve(arabicFont)
        let current = active?.ayah == verse.ayah ? active?.position : nil
        var line = AttributedString()
        for (index, word) in verse.words.enumerated() {
            var part = AttributedString(word)
            if index + 1 == current { part.foregroundColor = Palette.green }
            line += part
            if index < verse.words.count - 1 { line += AttributedString(" ") }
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
                Text(model.text?.chapter(surah)?.name ?? "Flowing Text").font(.headline)
                Text(topAyah.map { $0 > 0 ? "Flowing Text · Ayah \($0)" : "Flowing Text" } ?? "Flowing Text")
                    .font(.caption2)
                    .foregroundStyle(Palette.muted)
            }
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button { showSearch = true } label: { Image(systemName: "magnifyingglass") }
                .accessibilityLabel("Search the Qur'an")
            Button { showIndex = true } label: { Image(systemName: "list.bullet") }
                .accessibilityLabel("Surahs, juz and bookmarks")
            Menu {
                Toggle("Show Translation", isOn: $showTranslation)
                Picker("Translation", selection: $translation) {
                    ForEach(quranTranslations, id: \.id) { item in
                        Text(item.name).tag(item.id)
                    }
                }
                .disabled(!showTranslation)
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
                            Label(kind.title, systemImage: kind == .fifteen ? "book.closed" : "books.vertical")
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
        if let cached = FlowingCache.verses[key] {
            verses = cached
        } else {
            verses = []
            loadError = nil
            do {
                let loaded = try await QuranAPI.flowingVerses(chapter: surah, translation: translation)
                FlowingCache.verses[key] = loaded
                verses = loaded
            } catch {
                loadError = error.localizedDescription
                return
            }
        }
        loadError = nil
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
