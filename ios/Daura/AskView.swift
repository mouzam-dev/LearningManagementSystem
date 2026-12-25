import SwiftUI

// Ask AI: a question in someone's own words, typed or spoken, and the places in Daura that cover it.
// The AI names the places and writes nothing. A child's profile searches by words only, in what a parent chose for them.

/// Whether questions may be sent to the AI. Asked once, before the first question.
enum AskPermission: String {
    static let key = "ask.permission"
    case notAsked, allowed, declined
}

@Observable @MainActor
final class AskModel {
    enum Note { case notFound, unreachable, limit, byWords, broad, count }

    private(set) var library: AskLibrary?
    private(set) var asked = ""
    private(set) var places: [AskPlace] = []
    private(set) var note: Note?
    private(set) var searching = false
    /// Show More: whether there are more places, whether they are on their way, and why they did not come.
    private(set) var hasMore = false
    private(set) var addingMore = false
    private(set) var trouble: String?
    /// The hadith for the question, from the six books on this device. They come after the other places.
    private(set) var hadith: [HadithEntry] = []
    private(set) var findingHadith = false
    var isEmpty: Bool { places.isEmpty && hadith.isEmpty }
    /// Someone who asks for a hadith sees those first.
    var wantsHadith: Bool { Self.namesHadith(asked) }
    private static func namesHadith(_ text: some StringProtocol) -> Bool {
        ["hadith", "hadees", "hadis", "ahadith", "حديث", "حدیث", "احادیث", "أحاديث"].contains { text.localizedCaseInsensitiveContains($0) }
    }
    /// The subject to look for in the hadith books, where hardly any text has the word "hadith" itself.
    private static func hadithSubject(_ question: String) -> String { AskLibrary.subject(question).split(separator: " ").filter { !namesHadith($0) }.joined(separator: " ") }
    /// The questions the AI may be told about, so a follow-up makes sense. Kept only while the app is open.
    @ObservationIgnored private var talk: [AskService.Turn] = []
    /// What came before the question on screen.
    @ObservationIgnored private var earlier: [AskService.Turn] = []
    var canFollowUp: Bool { !talk.isEmpty }
    @ObservationIgnored private var task: Task<Void, Never>?

    /// What may be searched: a child only finds what is in the places chosen for them.
    static var parts: Set<AskLibrary.Part> {
        guard Family.isChildDevice else { return Set(AskLibrary.Part.allCases) }
        let places = ChildStore.shared.places
        var parts: Set<AskLibrary.Part> = []
        if places.contains(.qaida) { parts.insert(.qaida) }
        if places.contains(.nazra) || places.contains(.hifz) { parts.insert(.quran) }
        return parts
    }

    func load() async {
        MushafFont.register()
        if library == nil { library = await AskLibrary.load() }
    }

    func clear() {
        task?.cancel()
        (asked, places, note, searching) = ("", [], nil, false)
        (hasMore, addingMore, trouble) = (false, false, nil)
        (hadith, findingHadith) = ([], false)
        (talk, earlier) = ([], [])
    }

    func search(_ question: String, ai: Bool) {
        task?.cancel()
        (asked, places, note, searching) = (question, [], nil, true)
        (hasMore, addingMore, trouble) = (false, false, nil)
        (hadith, findingHadith) = ([], false)
        let books = Family.isChildDevice ? nil : HadithLibrary.shared
        let ai = ai && !Family.isChildDevice
        // Nothing asked without the AI is told to it later.
        if !ai { talk = [] }
        earlier = talk.suffix(2)
        task = Task {
            await load()
            guard let library, !Task.isCancelled else { return }
            let parts = Self.parts
            // "Bukhari 52" is known for certain.
            if let books, books.isNamed(question) {
                hadith = await books.suggest([], question: question)
                show([], nil)
                return
            }
            let result = await Self.answer(question, ai: ai, earlier: earlier, parts: parts, hadith: books?.canSearch == true, library: library)
            guard !Task.isCancelled else { return }
            if let places = result.places {
                findingHadith = !result.words.isEmpty
                show(places, result.note)
                hasMore = result.more
                if let books, findingHadith { await findHadith(question, result.words, in: books) }
                guard !Task.isCancelled else { return }
                if ai, !isEmpty { talk = earlier + [.init(question: question, places: self.places.map(\.id) + hadith.map(\.place.id))] }
                return
            }

            // By words: what is on the device at once, then ayat whose translation has them, which Daura's server knows.
            let found = await Task.detached { library.find(question, in: parts) }.value
            guard !Task.isCancelled else { return }
            if let books { hadith = await books.suggest([Self.hadithSubject(question)], question: question, limit: 5) }
            guard !Task.isCancelled else { return }
            if !found.isEmpty || !hadith.isEmpty { show(found, result.note) }
            let more = await Self.translated(question, library: library).filter { !found.contains($0) }
            guard !Task.isCancelled else { return }
            show(found + more, found.isEmpty && more.isEmpty && hadith.isEmpty && result.note == .byWords ? .notFound : result.note)
        }
    }

    /// The device searches its books with the AI's words, and the AI chooses among what was found. It cannot name any other.
    private func findHadith(_ question: String, _ words: [String], in books: HadithLibrary) async {
        let found = await books.suggest(words, question: question)
        let pieces = found.map { AskService.Found(id: $0.place.id, text: $0.piece(around: words)) }
        var chosen: [HadithEntry] = []
        if !found.isEmpty {
            do {
                let ids = try await AskService.choose(pieces, for: question, earlier: earlier)
                chosen = ids.compactMap { id in found.first { $0.place.id == id } }
            } catch {
                // Not chosen by the AI: the best by words.
                chosen = Array(found.prefix(3))
            }
        }
        guard !Task.isCancelled else { return }
        (hadith, findingHadith) = (chosen, false)
        // With hadith to show, nothing else being found is no reason to be sorry.
        if !chosen.isEmpty, note == .notFound || note == .broad { note = nil }
    }

    /// The next places for the question on screen.
    func addMore() {
        guard hasMore, !addingMore, !findingHadith, let library else { return }
        (addingMore, trouble) = (true, nil)
        task = Task {
            do {
                let answer = try await AskService.ask(asked, earlier: earlier, shown: places)
                guard !Task.isCancelled else { return }
                let new = library.known(answer.places, besides: places)
                places += new
                hasMore = answer.more && !new.isEmpty && places.count < AskService.most
                if new.isEmpty { trouble = "No more places were found." }
                if !talk.isEmpty { talk[talk.count - 1].places = Array((hadith.map(\.place.id) + places.map(\.id)).prefix(AskService.most)) }
            } catch {
                guard !Task.isCancelled else { return }
                if case AskService.Failure.limit = error {
                    (hasMore, trouble) = (false, "You have reached today's limit for Ask AI. Please try again tomorrow.")
                } else {
                    trouble = "Ask AI could not be reached. Please try again in a little while."
                }
            }
            addingMore = false
        }
    }

    private func show(_ places: [AskPlace], _ note: Note?) { (self.places, self.note, searching) = (places, note, false) }

    /// The places known for certain or named by the AI; nil when neither could be used, and why.
    private static func answer(_ question: String, ai: Bool, earlier: [AskService.Turn], parts: Set<AskLibrary.Part>, hadith: Bool, library: AskLibrary) async -> (places: [AskPlace]?, more: Bool, note: Note?, words: [String]) {
        if parts.contains(.quran) {
            let exact = await Task.detached { library.exact(question) }.value
            if !exact.isEmpty { return (exact, false, nil, []) }
        }
        guard ai else { return (nil, false, .byWords, []) }
        do {
            let answer = try await AskService.ask(question, earlier: earlier, hadith: hadith)
            let places = library.known(answer.places)
            return (places, answer.more, answer.count ? .count : !places.isEmpty ? nil : answer.broad ? .broad : .notFound, answer.words)
        } catch AskService.Failure.limit {
            return (nil, false, .limit, [])
        } catch {
            return (nil, false, .unreachable, [])
        }
    }

    private static func translated(_ question: String, library: AskLibrary) async -> [AskPlace] {
        let subject = AskLibrary.subject(question)
        guard !Family.isChildDevice, subject.count >= 2 else { return [] }
        let url = API.url("library/search", query: ["q": subject, "scope": "quran"])
        guard let found = try? await APIClient().get(url, as: LibraryResults.self) else { return [] }
        return found.quran.prefix(5).map { .ayah(surah: $0.surah, ayah: $0.ayah) }.filter(library.has)
    }
}

struct AskView: View {
    @State private var model = AskModel()
    @State private var voice = AskVoice()
    @State private var question = ""
    @State private var open: AskPlace?
    @State private var openHadith: HadithSpot?
    @State private var books = HadithLibrary.shared
    @State private var asksPermission = false
    @AppStorage(AskPermission.key) private var permission = AskPermission.notAsked
    @AppStorage("ask.language") private var language = AskVoice.Language.english
    @FocusState private var typing: Bool

    private var isChild: Bool { Family.isChildDevice }
    private var hasAI: Bool { !isChild && AskService.address != nil }
    private var clean: String { String(question.trimmingCharacters(in: .whitespacesAndNewlines).prefix(AskService.longest)) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if model.asked.isEmpty { welcome } else { results }
            }
            .padding(.horizontal)
            .padding(.vertical, 12)
        }
        .scrollDismissesKeyboard(.interactively)
        .dauraScreen()
        .navigationTitle(isChild ? "Search" : "Ask AI")
        .safeAreaInset(edge: .bottom, spacing: 0) { bar }
        .toolbar {
            if hasAI {
                ToolbarItem(placement: .primaryAction) {
                    Menu {
                        Toggle("Use AI", isOn: Binding(get: { permission == .allowed }, set: { on in
                            if on { asksPermission = true } else { permission = .declined; startOver() }
                        }))
                    } label: { Label("Options", systemImage: "ellipsis") }
                }
            }
        }
        .navigationDestination(item: $open) { place in
            if let library = model.library { AskPlaceView(place: place, library: library) }
        }
        .navigationDestination(item: $openHadith) { HadithChapterView(spot: $0) }
        .sheet(isPresented: $asksPermission) {
            AskPermissionSheet { allowed in
                permission = allowed ? .allowed : .declined
                asksPermission = false
                if !clean.isEmpty { search(ai: allowed) }
            }
        }
        .task { await model.load() }
        // Books that are here already are opened; they are only downloaded when someone asks for them.
        .onAppear { if !isChild, HadithLibrary.isDownloaded { books.prepare() } }
        .task { await voice.findLanguages() }
        .onChange(of: voice.text) { _, text in if !text.isEmpty { question = text } }
        .onReceive(MicrophoneTrouble.publisher) { voice.stop() }
        .onDisappear { voice.stop() }
        .alert("Ask by Voice", isPresented: Binding(get: { voice.error != nil }, set: { if !$0 { voice.error = nil } })) {
            Button("OK", role: .cancel) {}
        } message: { Text(voice.error ?? "") }
    }

    private func submit() {
        voice.stop()
        typing = false
        guard !clean.isEmpty else { return }
        if hasAI, permission == .notAsked { asksPermission = true } else { search(ai: hasAI && permission == .allowed) }
    }

    /// The field is left empty, ready for a follow-up.
    private func search(ai: Bool) {
        model.search(clean, ai: ai)
        question = ""
    }

    private func startOver() {
        voice.stop()
        question = ""
        model.clear()
    }

    // MARK: Before a question

    private var examples: [String] {
        isChild ? [] : ["Where does the Qur'an speak about patience?", "safar ki dua", "نماز میں ہاتھ کہاں رکھیں", "Learn Arabic for shopping"]
    }

    /// For a question that names nothing to look for.
    private static let topics = ["patience", "gratitude", "kindness to parents", "prayer", "charity", "forgiveness"].map { "Ayat about \($0)" }

    @ViewBuilder private var welcome: some View {
        VStack(spacing: 10) {
            Image(systemName: isChild ? "magnifyingglass" : "sparkle.magnifyingglass")
                .font(.system(size: 40, weight: .semibold))
                .foregroundStyle(Palette.green)
                .accessibilityHidden(true)
            Text(isChild ? "What are you looking for?" : "Ask in your own words")
                .font(.title2.weight(.bold))
            Text(isChild ? "Type or say the name of a lesson or a surah." : "Daura takes you to the ayah, hadith, dua or lesson. It finds places in the app and does not write answers.")
                .font(.subheadline)
                .foregroundStyle(Palette.muted)
                .multilineTextAlignment(.center)
        }
        .foregroundStyle(Palette.ink)
        .frame(maxWidth: .infinity)
        .padding(.vertical, 24)
        list(examples)
    }

    private func list(_ questions: [String]) -> some View {
        ForEach(questions, id: \.self) { example in
            Button {
                question = example
                submit()
            } label: {
                HStack {
                    Text(example).font(.body).foregroundStyle(Palette.ink).multilineTextAlignment(.leading)
                    Spacer(minLength: 8)
                    Image(systemName: "arrow.up.left").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted).accessibilityHidden(true)
                }
                .card(padding: 14, radius: 16)
            }
            .buttonStyle(.plain)
        }
    }

    // MARK: Results

    @ViewBuilder private var results: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(model.asked)
                .font(.headline)
                .foregroundStyle(Palette.ink)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityAddTraits(.isHeader)
            Button("Start Over", action: startOver).font(.subheadline.weight(.semibold)).tint(Palette.green)
        }
        if model.searching {
            AskSearching(isChild: isChild).id(model.asked)
        } else {
            if let message { Label(message, systemImage: "info.circle").font(.subheadline).foregroundStyle(Palette.muted) }
            if model.wantsHadith { hadith }
            if let library = model.library {
                ForEach(model.places) { place in
                    Button { open = place } label: { AskResultRow(place: place, library: library) }
                        .buttonStyle(.plain)
                }
            }
            if !model.wantsHadith { hadith }
            hadithBooks
            if model.isEmpty {
                if !model.findingHadith { guidance }
            } else if !isChild, model.note == nil || model.note == .count {
                if model.hasMore, !model.findingHadith {
                    Button { model.addMore() } label: {
                        HStack(spacing: 8) {
                            if model.addingMore { ProgressView() }
                            Text(model.addingMore ? "Finding more places…" : "Show More")
                        }
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Palette.green)
                        .frame(maxWidth: .infinity)
                        .card(padding: 14, radius: 16)
                    }
                    .buttonStyle(.plain)
                    .disabled(model.addingMore)
                }
                if let trouble = model.trouble { Label(trouble, systemImage: "info.circle").font(.subheadline).foregroundStyle(Palette.muted) }
                if model.hasMore || model.places.count > 5 {
                    Text("These are some of the places about this, not all of them.").font(.footnote).foregroundStyle(Palette.muted)
                }
                Text("Check that the result fits your question. For a religious ruling, please ask a scholar.")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            }
        }
    }

    @ViewBuilder private var hadith: some View {
        if !model.hadith.isEmpty {
            ForEach(model.hadith) { entry in
                Button { openHadith = books.text?.chapter(of: entry.id).map { HadithSpot(chapter: $0, hadith: entry.id) } } label: { AskHadithRow(entry: entry) }
                    .buttonStyle(.plain)
            }
        } else if model.findingHadith {
            HStack(spacing: 10) { ProgressView(); Text("Looking in the hadith books…").font(.subheadline).foregroundStyle(Palette.muted) }
                .frame(maxWidth: .infinity).padding(.vertical, 12)
        }
    }

    /// While the six books cannot be searched yet: a way to get them, or how far they are.
    @ViewBuilder private var hadithBooks: some View {
        if isChild || books.canSearch {
            EmptyView()
        } else if books.text != nil || books.progress != nil {
            HStack(spacing: 10) {
                ProgressView()
                Text(books.text != nil ? "Getting the hadith books ready to search, \(Int((books.indexing ?? 0) * 100))%" : "Downloading the hadith books, \(Int((books.progress ?? 0) * 100))%")
                    .font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
            }
        } else {
            Button { books.prepare() } label: {
                Label(books.error ?? "Search hadith too: download the six books (\(HadithLibrary.megabytes) MB)", systemImage: "arrow.down.circle")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(Palette.green).multilineTextAlignment(.leading)
                    .card(padding: 14, radius: 16)
            }
            .buttonStyle(.plain)
        }
    }

    /// Nothing was found: what Daura can help with, and questions to start from.
    @ViewBuilder private var guidance: some View {
        if isChild {
            ContentUnavailableView("Nothing found", systemImage: "magnifyingglass", description: Text("Try the name of a lesson or a surah."))
        } else if model.note == .broad {
            ContentUnavailableView("That's a big topic", systemImage: "book",
                                   description: Text("Ask AI finds places about one subject at a time. Try one of these, or name your own."))
            list(Self.topics)
        } else if model.note == .count {
            ContentUnavailableView("Sorry, I can't count or give statistics", systemImage: "number",
                                   description: Text("Ask AI can only find places in Daura. Name a subject, and it will show you places about it."))
            list(examples)
        } else if model.note == .notFound {
            ContentUnavailableView("Sorry, I can't help with that yet", systemImage: "book",
                                   description: Text("For now, Ask AI can only find places in Daura: ayat of the Qur'an, hadith, duas, and lessons in Learn Salah, Learn Arabic and the Noorani Qaida. For a religious ruling, please ask a scholar."))
            Text("You could ask")
                .font(.headline)
                .foregroundStyle(Palette.ink)
                .accessibilityAddTraits(.isHeader)
            list(examples)
        }
    }

    private var message: String? {
        let found = !model.isEmpty
        return switch model.note {
        case .limit: "You have reached today's limit for Ask AI. " + (found ? "These match your words." : "Please try again tomorrow.")
        case .unreachable: "Ask AI could not be reached. " + (found ? "These match your words." : "Please try again in a little while.")
        case .count where found: "Sorry, Ask AI can't count or give statistics. These are places about your subject."
        case .byWords where !isChild: "These match your words."
        default: nil
        }
    }

    // MARK: The question

    private var bar: some View {
        VStack(spacing: 8) {
            if voice.listening {
                HStack {
                    Image(systemName: "waveform").symbolEffect(.variableColor.iterative).foregroundStyle(.red).accessibilityHidden(true)
                    Text(language.hint).font(.subheadline).foregroundStyle(Palette.muted)
                    Spacer()
                    Picker("Language", selection: $language) { ForEach(voice.languages) { Text($0.title).tag($0) } }
                        .pickerStyle(.menu)
                }
                .onChange(of: language) { Task { await voice.start(language) } }
            }
            HStack(spacing: 8) {
                TextField(isChild ? "Lesson or surah" : model.canFollowUp ? "Ask a follow-up, or something new" : "Find an ayah, hadith, dua or lesson", text: $question)
                    .focused($typing)
                    .submitLabel(.search)
                    .onSubmit(submit)
                    .padding(.leading, 6)
                if !question.isEmpty, !voice.listening {
                    Button {
                        question = ""
                    } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Palette.muted) }
                        .accessibilityLabel("Clear")
                }
                Button {
                    if voice.listening { voice.stop() } else {
                        typing = false
                        question = ""
                        if !voice.languages.contains(language) { language = .english }
                        Task { await voice.start(language) }
                    }
                } label: {
                    Image(systemName: voice.listening ? "stop.fill" : "mic.fill")
                        .frame(width: 36, height: 36)
                        .foregroundStyle(voice.listening ? Color.red : Palette.green)
                }
                .accessibilityLabel(voice.listening ? "Stop listening" : "Ask by voice")
                Button(action: submit) {
                    Image(systemName: "arrow.up")
                        .font(.body.weight(.bold))
                        .frame(width: 36, height: 36)
                        .foregroundStyle(.white)
                        .background(clean.isEmpty ? Color.gray.opacity(0.5) : Palette.green, in: Circle())
                }
                .disabled(clean.isEmpty)
                .accessibilityLabel("Search")
            }
            .buttonStyle(.plain)
            .padding(6)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Palette.line))
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
        .frame(maxWidth: 760)
        .frame(maxWidth: .infinity)
        .background(Palette.canvas.opacity(0.95))
    }
}

/// Asks, before the first question is sent, whether it may be.
/// While a question is looked up. The words change when it takes longer, so the app does not look stuck.
private struct AskSearching: View {
    let isChild: Bool
    @State private var isSlow = false

    var body: some View {
        HStack(spacing: 10) {
            ProgressView()
            Text(isChild ? "Finding your lesson…" : isSlow ? "Finding the right place…" : "Searching the Qur'an, hadith, duas and lessons…")
                .foregroundStyle(Palette.muted)
                .contentTransition(.opacity)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 40)
        .task {
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            withAnimation { isSlow = true }
        }
    }
}

private struct AskPermissionSheet: View {
    var decide: (Bool) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Label("Use AI to search?", systemImage: "sparkle.magnifyingglass").font(.title2.weight(.bold))
                    Text("Your question is sent through Daura's service on Cloudflare to Claude, an AI made by Anthropic, which finds the matching places in Daura. Your last two questions and the places found for them go with it, so you can ask a follow-up. So do short pieces of the hadith Daura found on this \(Device.name), for Claude to choose from.")
                    Text("Sent with it: a random number for this \(Device.name), used only to limit how much is asked in a day. Not sent: your name, your account, your voice, or anything about your children.")
                    Text("Daura does not keep your questions. Anthropic normally deletes them within 30 days. Please leave out personal details.")
                    Text("You can change this at any time in the menu at the top.").foregroundStyle(Palette.muted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .scrollBounceBehavior(.basedOnSize)
            .foregroundStyle(Palette.ink)
            Button { decide(true) } label: { Text("Allow").frame(maxWidth: .infinity) }.primaryActionStyle()
            Button { decide(false) } label: { Text("Search Without AI").frame(maxWidth: .infinity).padding(.vertical, 6) }
        }
        .padding(24)
        .presentationDetents([.large])
        .interactiveDismissDisabled()
    }
}

// MARK: - A result

/// A hadith among the results, with its number and grade.
private struct AskHadithRow: View {
    let entry: HadithEntry
    @AppStorage(LearnBook.hadith.meaning) private var meaning: DuaMeaning = .standard

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Label("Hadith", systemImage: "text.quote").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                Spacer()
                if let strength = entry.hadith.k { HadithGrade(strength: strength) }
                Chevron()
            }
            Text(entry.name).font(.headline).foregroundStyle(Palette.ink)
            if !entry.hadith.ar.isEmpty { ArabicVerseText(entry.hadith.ar, size: 20, relativeTo: .title3).lineLimit(3) }
            if meaning == .urdu, let urdu = entry.hadith.ur {
                UrduText(urdu, size: .text).lineLimit(4).multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading).environment(\.layoutDirection, .rightToLeft)
            } else {
                Text(entry.hadith.en).font(.subheadline).lineLimit(5)
            }
        }
        .foregroundStyle(Palette.ink)
        .card()
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
    }
}

private struct AskResultRow: View {
    let place: AskPlace
    let library: AskLibrary
    @AppStorage(SalahLanguage.storageKey) private var salahLanguage = SalahLanguage.english
    @AppStorage("quran.translation") private var translation = 20
    @State private var meaning: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Label(kind.title, systemImage: kind.symbol).font(.caption.weight(.semibold)).foregroundStyle(kind.tint)
                Spacer()
                if let badge { Badge(text: badge, tint: Palette.goldDeep) }
                Chevron()
            }
            content
        }
        .card()
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
    }

    private var kind: (title: String, symbol: String, tint: Color) {
        switch place {
        case .ayah: ("Qur'an", "book.fill", Palette.green)
        case .dua: ("Dua", "hands.and.sparkles.fill", .teal)
        case .salah: ("Learn Salah", "figure.stand", .orange)
        case .arabic: ("Learn Arabic", "character.bubble.fill", .indigo)
        case .qaida: ("Noorani Qaida", "character.book.closed.fill", Palette.goldDeep)
        case .hadith: ("Hadith", "text.quote", Palette.goldDeep)
        }
    }

    private var badge: String? {
        if case .ayah(let surah, let ayah) = place { "\(surah):\(ayah)" } else { nil }
    }

    @ViewBuilder private var content: some View {
        switch place {
        case .ayah(let surah, let ayah):
            if let verse = library.text.verseIndex(surah: surah, ayah: ayah) {
                Text(library.text.chapter(surah)?.name ?? "").font(.headline).foregroundStyle(Palette.ink)
                Text(library.text.verseText(verse))
                    .font(.custom(MushafFont.name, size: 22))
                    .foregroundStyle(Palette.ink)
                    .lineLimit(4)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .rightToLeft)
                if let meaning, let chosen = QuranTranslation.find(translation) {
                    if chosen.code == "ur" {
                        UrduText(meaning, size: .text).lineLimit(5).multilineTextAlignment(.leading)
                            .frame(maxWidth: .infinity, alignment: .leading).environment(\.layoutDirection, .rightToLeft)
                    } else {
                        Text(meaning).font(.subheadline).lineLimit(5)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .environment(\.layoutDirection, chosen.rightToLeft ? .rightToLeft : .leftToRight)
                    }
                    Text(chosen.translator).font(.caption).foregroundStyle(Palette.muted)
                }
                Color.clear.frame(height: 0).task(id: translation) { meaning = await AskMeaning.of(surah: surah, ayah: ayah, translation: translation) }
            }
        case .dua(let slug):
            if let dua = library.duas[slug] {
                Text(dua.title).font(.headline).foregroundStyle(Palette.ink)
                ArabicVerseText(dua.arabic, size: 22, relativeTo: .title3)
                Text(dua.meaning).font(.subheadline).lineLimit(4)
                Text(dua.source).font(.caption).foregroundStyle(Palette.muted)
            }
        case .salah(let chapter, _):
            let topic = AskLibrary.topic(place)
            if let name = topic?.name ?? SalahBook.chapters.first(where: { $0.id == chapter })?.name {
                Text(name[salahLanguage]).font(.headline).urdu(salahLanguage == .urdu).foregroundStyle(Palette.ink)
            }
            Text(topic.map { "Chapter \($0.chapter), Lesson \($0.number)" } ?? "Chapter \(chapter)").font(.subheadline).foregroundStyle(Palette.muted)
        case .arabic(let id, let number):
            if let unit = ArabicCourse.unit(id) {
                let title = unit.lessons.first { $0.n == number }?.title ?? unit.title
                MeaningText(title, urdu: .title, hugs: true).font(.headline).foregroundStyle(Palette.ink)
                Text("Book \(unit.book), Unit \(unit.unit)" + (number.map { ", Lesson \($0)" } ?? "")).font(.subheadline).foregroundStyle(Palette.muted)
            }
        case .qaida(let number):
            if let lesson = QaidaBook.lessons.first(where: { $0.number == number }) {
                HStack {
                    Text("Lesson \(number): \(lesson.english)").font(.headline).foregroundStyle(Palette.ink)
                    Spacer()
                    Text(lesson.arabic).arabicFont(size: 20).foregroundStyle(Palette.goldDeep)
                }
            }
        case .hadith: EmptyView() // shown by AskHadithRow
        }
    }
}

/// The ayat of the results in the chosen translation: from a surah kept on the device, or fetched once for each surah.
@MainActor private enum AskMeaning {
    private static var fetched: [String: Task<[String], Never>] = [:]

    static func of(surah: Int, ayah: Int, translation: Int) async -> String? {
        let key = "\(surah)-\(translation)"
        var kept = FlowingStore.verses[key]
        if kept == nil { kept = await FlowingStore.saved(key) }
        if let kept { return kept.first { $0.ayah == ayah }?.translation }
        let task = fetched[key] ?? Task { (try? await QuranAPI.translation(chapter: surah, id: translation)) ?? [] }
        fetched[key] = task
        let texts = await task.value
        if texts.isEmpty { fetched[key] = nil } // to try again next time
        return texts.indices.contains(ayah - 1) ? texts[ayah - 1] : nil
    }
}

/// Where a result leads: the app's own screens, opened at the exact place.
private struct AskPlaceView: View {
    let place: AskPlace
    let library: AskLibrary

    var body: some View {
        switch place {
        case .ayah(let surah, let ayah): FlowingReaderView(startSurah: surah, startAyah: ayah)
        case .dua(let slug): DuasView(query: library.duas[slug]?.title ?? "")
        case .salah(let id, _):
            if let topic = AskLibrary.topic(place) {
                SalahTopicView(id: topic.id)
            } else if let chapter = SalahBook.chapters.first(where: { $0.id == id }) {
                SalahChapterView(chapter: chapter)
            }
        case .arabic(let unit, let lesson?): ArabicLessonView(place: ArabicPlace(unit: unit, lesson: lesson))
        case .arabic(let id, nil): if let unit = ArabicCourse.unit(id) { ArabicUnitView(unit: unit) }
        case .qaida(let number): QaidaView(startPage: QaidaBook.lessons.first { $0.number == number }?.page)
        case .hadith: EmptyView() // opened from its own row
        }
    }
}
