import SwiftUI

// Learn Arabic's screens: the course, a unit, a lesson, its quiz, word cards and options. Nothing is locked: any
// lesson can be opened. On iPad the units are a grid, and a wide window shows a dialogue beside its words.

// MARK: - Meanings

/// The language of the meanings.
enum ArabicMeaning: String, CaseIterable, Identifiable {
    /// ur is Roman Urdu and urdu is Urdu in its own letters.
    case both, bothUrdu, en, ur, urdu
    static let key = "arabic.meaning"
    var id: String { rawValue }
    var title: String {
        switch self {
        case .both: "English and Roman Urdu"
        case .bothUrdu: "English and Urdu (اردو)"
        case .en: "English"
        case .ur: "Roman Urdu"
        case .urdu: "Urdu (اردو)"
        }
    }
    var hasEnglish: Bool { self != .ur && self != .urdu }
    var hasUrdu: Bool { self != .en }
    var isInUrduLetters: Bool { self == .urdu || self == .bothUrdu }
}

let pronunciationKey = "arabic.pronunciation"

/// A meaning in the chosen language, or in both with the Urdu below. Arabic inside it is in the chosen Arabic font.
struct MeaningText: View {
    var words: ArabicWords
    /// Only one language, where there is no room for two.
    var short = false
    var alignment = HorizontalAlignment.leading
    var urdu = UrduText.Size.text
    /// Next to other text on the left: Urdu takes only the width it needs instead of starting from the right.
    var hugs = false
    @AppStorage(ArabicMeaning.key) private var meaning = ArabicMeaning.both

    init(_ words: ArabicWords, short: Bool = false, alignment: HorizontalAlignment = .leading, urdu: UrduText.Size = .text, hugs: Bool = false) {
        (self.words, self.short, self.alignment, self.urdu, self.hugs) = (words, short, alignment, urdu, hugs)
    }

    var body: some View {
        if short {
            if meaning.hasEnglish { ArabicMixedText(words.en) } else { UrduMeaning(words, alignment: nil, size: urdu) }
        } else if meaning.hasEnglish, meaning.hasUrdu {
            VStack(alignment: alignment, spacing: 3) {
                ArabicMixedText(words.en)
                UrduMeaning(words, alignment: hugs ? nil : alignment, size: urdu).foregroundStyle(Palette.muted)
            }
        } else if meaning.hasEnglish {
            ArabicMixedText(words.en)
        } else {
            UrduMeaning(words, alignment: hugs ? nil : alignment, size: urdu)
        }
    }
}

/// A meaning in Urdu, in the letters chosen in Options; in Roman Urdu where the other is not written yet.
private struct UrduMeaning: View {
    var words: ArabicWords
    /// Where its lines start in the width there is; nil to take only the width it needs.
    var alignment: HorizontalAlignment?
    var size: UrduText.Size
    @AppStorage(ArabicMeaning.key) private var meaning = ArabicMeaning.both

    init(_ words: ArabicWords, alignment: HorizontalAlignment? = .leading, size: UrduText.Size = .text) {
        (self.words, self.alignment, self.size) = (words, alignment, size)
    }

    var body: some View {
        if meaning.isInUrduLetters, let urdu = words.urdu {
            let text = UrduText(urdu, size: size).multilineTextAlignment(alignment == .center ? .center : .leading)
            Group {
                if let alignment { text.frame(maxWidth: .infinity, alignment: alignment == .center ? .center : .leading) } else { text }
            }
            // From the right, whatever the language of the device.
            .environment(\.layoutDirection, .rightToLeft)
        } else {
            ArabicMixedText(words.ur)
        }
    }
}

/// Urdu in Nastaliq. The Arabic words in it, marked as {words}, are in the chosen Arabic font.
struct UrduText: View {
    /// Its own sizes: Nastaliq looks much smaller than Latin letters of the same size.
    enum Size: Equatable {
        case small, text, title
        /// For a printed page, which does not grow with the text size.
        case fixed(CGFloat)
    }

    var text: String
    var size: Size
    @ScaledMetric(relativeTo: .body) private var points: CGFloat = 20
    @ScaledMetric(relativeTo: .title3) private var titlePoints: CGFloat = 23
    @ScaledMetric(relativeTo: .footnote) private var smallPoints: CGFloat = 17
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(_ text: String, size: Size) { (self.text, self.size) = (text, size) }

    var body: some View {
        Text(styled).font(.system(size: height, weight: size == .title ? .semibold : .regular)).urdu()
    }

    private var height: CGFloat {
        switch size {
        case .small: smallPoints
        case .text: points
        case .title: titlePoints
        case .fixed(let points): points
        }
    }

    private var isSmall: Bool { size != .text && size != .title }

    private var styled: AttributedString {
        let face = ArabicFont.resolve(choice)
        // The mark keeps a line that starts with a digit or a quotation mark running from the right.
        var result = AttributedString("\u{200F}")
        var parts = text.split(omittingEmptySubsequences: false, whereSeparator: { "{}".contains($0) })
        if isSmall {
            // Nastaliq's own space is so narrow that a single small letter looks joined to the word beside it, so the
            // Arabic takes the spaces around it, in its font.
            for index in stride(from: 1, to: parts.count, by: 2) {
                var piece = String(parts[index])
                if parts[index - 1].last == " " { parts[index - 1].removeLast(); piece = " " + piece }
                if index + 1 < parts.count, parts[index + 1].first == " " { parts[index + 1].removeFirst(); piece += " " }
                parts[index] = piece[...]
            }
        }
        for (index, part) in parts.enumerated() {
            if index.isMultiple(of: 2) {
                var piece = AttributedString(String(part))
                piece.languageIdentifier = "ur"
                // At full size it reaches into the line below.
                for index in piece.characters.indices where piece.characters[index] == "ﷺ" {
                    piece[index..<piece.characters.index(after: index)].font = .system(size: height * 0.7)
                }
                result += piece
            } else {
                var piece = face.styled(String(part), size: height + 2)
                piece.languageIdentifier = "ar"
                result += piece
            }
        }
        return result
    }
}

/// English or Roman Urdu with Arabic words in it. The Arabic is larger, in the chosen font.
private struct ArabicMixedText: View {
    var text: String
    @ScaledMetric(relativeTo: .body) private var size: CGFloat = 21
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    init(_ text: String) { self.text = text }

    private static func isArabic(_ scalar: Unicode.Scalar) -> Bool { (0x600...0x6FF).contains(scalar.value) || (0xFB50...0xFEFC).contains(scalar.value) }
    static func hasArabic(_ text: String) -> Bool { text.unicodeScalars.contains(where: isArabic) }

    var body: some View {
        if Self.hasArabic(text) { Text(styled) } else { Text(text) }
    }

    /// The text cut where Arabic starts and ends, with marks that keep it in the right order: in a sentence in Latin
    /// letters «مِصْر → مِصْرِيّ» reads from the left, and a sentence all in Arabic from the right.
    private var runs: [(text: String, isArabic: Bool)] {
        var runs: [(text: String, isArabic: Bool)] = []
        for scalar in text.unicodeScalars {
            // A space belongs to the run it is in.
            if let last = runs.last, scalar == " " || Self.isArabic(scalar) == last.isArabic {
                runs[runs.count - 1].text.unicodeScalars.append(scalar)
            } else {
                runs.append((String(scalar), Self.isArabic(scalar)))
            }
        }
        guard text.contains(where: { $0.isLetter && !$0.unicodeScalars.contains(where: Self.isArabic) }) else {
            return [("\u{2067}", false)] + runs + [("\u{2069}", false)]
        }
        for index in runs.indices where !runs[index].isArabic && index > 0 && index + 1 < runs.count {
            // Blanks to fill, dots and ← stand inside one Arabic sentence.
            let between = runs[index].text
            guard !between.contains(where: { "_.…←".contains($0) }), between.trimmingCharacters(in: .whitespaces) != "-" else { continue }
            runs[index].text = "\u{200E}\(between)\u{200E}"
        }
        // Without it, a line that starts with an Arabic word would be laid out from the right.
        return [("\u{200E}", false)] + runs
    }

    private var styled: AttributedString {
        let face = ArabicFont.resolve(choice)
        var result = AttributedString()
        for run in runs {
            guard run.isArabic else { result += AttributedString(run.text); continue }
            var piece = face.styled(run.text, size: size)
            piece.languageIdentifier = "ar" // for VoiceOver
            result += piece
        }
        return result
    }
}

/// One to three stars, and how many for VoiceOver.
private struct Stars: View {
    var percent: Int?
    var size: CGFloat = 13

    var body: some View {
        if let percent {
            HStack(spacing: 2) {
                ForEach(1...3, id: \.self) { star in
                    let won = star <= ArabicScore.stars(percent)
                    Image(systemName: won ? "star.fill" : "star").foregroundStyle(won ? Palette.gold : Palette.muted.opacity(0.5))
                }
            }
            .font(.system(size: size, weight: .semibold))
            .accessibilityElement()
            .accessibilityLabel("\(ArabicScore.stars(percent)) of 3 stars, best score \(percent) percent")
        }
    }
}

/// How much of something is done, as a ring.
private struct Ring: View {
    var share: Double
    var size: CGFloat = 46

    var body: some View {
        ZStack {
            Circle().stroke(Palette.green.opacity(0.15), lineWidth: size * 0.11)
            Circle().trim(from: 0, to: share)
                .stroke(Palette.green, style: StrokeStyle(lineWidth: size * 0.11, lineCap: .round))
                .rotationEffect(.degrees(-90))
            if share >= 1 {
                Image(systemName: "checkmark").font(.system(size: size * 0.32, weight: .bold)).foregroundStyle(Palette.green)
            } else {
                Text("\(Int(share * 100))%").font(.system(size: size * 0.25, weight: .bold)).monospacedDigit().foregroundStyle(Palette.ink)
            }
        }
        .frame(width: size, height: size)
        .accessibilityElement()
        .accessibilityLabel("\(Int(share * 100)) percent done")
    }
}

extension View {
    /// Stops the sound with the screen, or when a recitation starts, and says why something could not play.
    func arabicSound() -> some View { modifier(ArabicSound()) }
}

private struct ArabicSound: ViewModifier {
    @State private var player = ArabicPlayer.shared

    func body(content: Content) -> some View {
        content
            .onDisappear { player.stop() }
            .onChange(of: MushafAudio.shared.state) { _, state in if state == .playing { player.stop() } }
            .alert("Can’t Play", isPresented: Binding(get: { player.error != nil }, set: { if !$0 { player.error = nil } })) {
                Button("OK") { player.error = nil }
            } message: { Text(player.error ?? "") }
    }
}

// MARK: - The course

struct ArabicHomeView: View {
    /// A lesson to open, and at which part.
    struct Opening: Hashable {
        var place: ArabicPlace
        var part: ArabicLessonView.Part?
    }

    @State private var store = ArabicStore.shared
    @AppStorage(ArabicStore.bookKey) private var book = 1
    @State private var query = ""
    @State private var index: [ArabicSearch.Hit]?
    @State private var hits: [ArabicSearch.Hit] = []
    @State private var unit: ArabicUnit?
    @State private var lesson: Opening?
    @State private var quiz: ArabicPlace?
    @State private var showOptions = false
    @Environment(\.horizontalSizeClass) private var sizeClass

    private var isSearching: Bool { !query.trimmingCharacters(in: .whitespaces).isEmpty }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if isSearching { results } else { course }
            }
            .padding(.horizontal, sizeClass == .regular ? 28 : 16)
            .padding(.bottom, 24)
            .frame(maxWidth: sizeClass == .regular ? 1180 : nil)
            .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .navigationTitle("Learn Arabic")
        .searchable(text: $query, placement: sizeClass == .regular ? .automatic : .navigationBarDrawer(displayMode: .always), prompt: "Arabic, English or Urdu")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { showOptions = true } label: { Label("Options", systemImage: "slider.horizontal.3") }
            }
        }
        .navigationDestination(item: $unit) { ArabicUnitView(unit: $0) }
        .navigationDestination(item: $lesson) { ArabicLessonView(place: $0.place, part: $0.part) }
        .fullScreenCover(item: $quiz) { place in ArabicQuizView(place: place) { lesson = Opening(place: $0) } }
        .sheet(isPresented: $showOptions) { ArabicOptionsView() }
        .onAppear { store.opened() }
        .task(id: query) {
            guard isSearching else { hits = []; return }
            if index == nil { index = await Task.detached { ArabicSearch.index() }.value }
            guard !Task.isCancelled, let index else { return }
            hits = ArabicSearch.find(query, in: index)
        }
    }

    @ViewBuilder private var course: some View {
        let layout = sizeClass == .regular ? AnyLayout(HStackLayout(alignment: .top, spacing: 16)) : AnyLayout(VStackLayout(spacing: 16))
        layout {
            facts
            if let place = store.progress.resume(in: ArabicCourse.units) { goOn(place) }
        }
        Picker("Book", selection: $book) {
            ForEach(ArabicCourse.books, id: \.self) { Text("Book \($0)").tag($0) }
        }
        .pickerStyle(.segmented)
        .padding(.top, 4)
        let units = ArabicCourse.units(in: book)
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text(ArabicCourse.bookName(book)).arabicFont(size: 24, relativeTo: .title2).foregroundStyle(Palette.goldDeep)
                Text("\(units.count) units · \(units.reduce(0) { $0 + $1.lessons.count }) lessons").font(.footnote).foregroundStyle(Palette.muted)
            }
            Spacer()
            NavigationLink { ArabicWordsView(book: book) } label: { Label("Word cards", systemImage: "rectangle.on.rectangle.angled").font(.subheadline.weight(.semibold)) }
        }
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 12)], spacing: 12) {
            ForEach(units) { unit in
                Button { self.unit = unit } label: { row(unit) }.buttonStyle(.plain)
            }
        }
    }

    private var facts: some View {
        HeroCard {
            Text("السَّلامُ عَلَيْكُم").arabicFont(size: 28, relativeTo: .title).accessibilityLabel("As-salāmu ʿalaykum")
            HStack(alignment: .top) {
                fact(store.progress.streak(), "day streak", "flame.fill")
                fact(store.progress.stars, "stars", "star.fill")
                fact(store.progress.words(ArabicCourse.units), "words learned", "character.bubble.fill")
            }
            .padding(.top, 8)
        }
    }

    private func fact(_ value: Int, _ label: String, _ symbol: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Label("\(value)", systemImage: symbol).font(.title3.weight(.bold)).monospacedDigit()
                .lineLimit(1).minimumScaleFactor(0.5)
            Text(label).font(.caption).opacity(0.8)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(value) \(label)")
    }

    private func goOn(_ place: ArabicPlace) -> some View {
        Button { open(place) } label: {
            HStack(spacing: 14) {
                Image(systemName: place.isTest ? "trophy.fill" : "play.fill").font(.title3).foregroundStyle(.white)
                    .frame(width: 48, height: 48).background(Palette.gold.gradient, in: Circle()).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(store.progress.last == nil ? "Start here" : "Continue").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    ArabicPlaceTitle(place: place).font(.headline).foregroundStyle(Palette.ink)
                    Text(ArabicPlaceText.position(place)).font(.footnote).foregroundStyle(Palette.muted)
                }
                Spacer(minLength: 0)
                Chevron()
            }
            .card(padding: 16)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }

    private func open(_ place: ArabicPlace) {
        if place.isTest { quiz = place } else { lesson = Opening(place: place) }
    }

    private func row(_ unit: ArabicUnit) -> some View {
        HStack(spacing: 14) {
            Text("\(unit.unit)").font(.headline.monospacedDigit()).foregroundStyle(Palette.goldDeep)
                .frame(width: 40, height: 40).background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                .accessibilityLabel("Unit \(unit.unit)")
            VStack(alignment: .leading, spacing: 3) {
                Text(unit.title.ar ?? "").arabicFont(size: 21, relativeTo: .title3).foregroundStyle(Palette.ink)
                MeaningText(unit.title, short: true).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(2)
            }
            Spacer(minLength: 0)
            Ring(share: store.progress.share([unit]))
        }
        .card(padding: 14, radius: 18)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var results: some View {
        if hits.isEmpty {
            if index == nil { ProgressView().frame(maxWidth: .infinity).padding(40) } else { ContentUnavailableView.search(text: query) }
        }
        LazyVStack(spacing: 10) {
            ForEach(hits) { hit in
                Button {
                    if hit.kind == .unit { unit = ArabicCourse.unit(hit.place.unit) }
                    else { lesson = Opening(place: hit.place, part: hit.kind == .word ? .words : hit.kind == .line ? .dialogue : nil) }
                } label: {
                    VStack(alignment: .leading, spacing: 5) {
                        ArabicVerseText(hit.ar, size: 22)
                        MeaningText(hit.words).font(.subheadline).foregroundStyle(Palette.ink)
                        Text("\(hit.kind.rawValue) · \(ArabicPlaceText.position(hit.place))").font(.caption).foregroundStyle(Palette.muted)
                    }
                    .multilineTextAlignment(.leading)
                    .card(padding: 14, radius: 18)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

/// A lesson's title, for cards.
private struct ArabicPlaceTitle: View {
    var place: ArabicPlace

    var body: some View {
        if place.isTest {
            Text("Unit test")
        } else if let title = ArabicCourse.unit(place.unit)?.lessons.first(where: { $0.n == place.lesson })?.title {
            MeaningText(title, short: true, urdu: .title)
        } else {
            Text("Lesson \(place.lesson)")
        }
    }
}

/// Where a lesson is, for cards.
enum ArabicPlaceText {
    static func position(_ place: ArabicPlace) -> String {
        guard let unit = ArabicCourse.unit(place.unit) else { return "" }
        return "Book \(unit.book) · Unit \(unit.unit)" + (place.isTest ? "" : " · Lesson \(place.lesson)")
    }
}

// MARK: - A unit

struct ArabicUnitView: View {
    let unit: ArabicUnit
    @State private var store = ArabicStore.shared
    @State private var clips = ArabicClips.shared
    @State private var lesson: ArabicPlace?
    @State private var quiz: ArabicPlace?

    private var test: ArabicPlace { ArabicPlace(unit: unit.id, lesson: 0) }

    var body: some View {
        let next = store.progress.next(in: unit), done = store.progress.done(unit)
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(alignment: .top, spacing: 14) {
                        VStack(alignment: .leading, spacing: 5) {
                            Text(unit.title.ar ?? "").arabicFont(size: 30, relativeTo: .title).foregroundStyle(Palette.goldDeep)
                            MeaningText(unit.title, urdu: .title, hugs: true).font(.headline)
                            Text("\(done) of \(unit.lessons.count) lessons done").font(.subheadline).foregroundStyle(Palette.muted)
                        }
                        Spacer(minLength: 0)
                        Ring(share: store.progress.share([unit]), size: 62)
                    }
                    Button { lesson = next } label: {
                        Label(done == 0 ? "Start" : done == unit.lessons.count ? "Practise Again" : "Continue: Lesson \(next.lesson)", systemImage: "play.fill")
                            .frame(maxWidth: .infinity)
                    }
                    .primaryActionStyle()
                    NavigationLink { ArabicWordsView(unit: unit) } label: {
                        Label("Word cards", systemImage: "rectangle.on.rectangle.angled").frame(maxWidth: .infinity)
                    }
                    .secondaryActionStyle()
                }
                .card()

                SectionTitle(title: "Lessons")
                VStack(spacing: 0) {
                    ForEach(unit.lessons) { listed in
                        let place = ArabicPlace(unit: unit.id, lesson: listed.n)
                        Button { lesson = place } label: { row(place, listed.title, number: listed.n, isNext: place == next) }.buttonStyle(.plain)
                        Divider().padding(.leading, 50)
                    }
                    Button { quiz = test } label: { row(test, ArabicWords(ar: nil, en: "Unit test", ur: "Unit ka imtihaan"), number: nil, isNext: false) }.buttonStyle(.plain)
                }
                .card(padding: 14)

                download.card(padding: 16)
            }
            .padding(16)
        }
        .dauraScreen()
        .navigationTitle("Unit \(unit.unit)")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $lesson) { ArabicLessonView(place: $0) }
        .fullScreenCover(item: $quiz) { place in ArabicQuizView(place: place) { lesson = $0 } }
    }

    private func row(_ place: ArabicPlace, _ title: ArabicWords, number: Int?, isNext: Bool) -> some View {
        let done = store.progress.isDone(place)
        return HStack(spacing: 14) {
            ZStack {
                Circle().fill(done ? Palette.green : isNext ? Palette.gold : Palette.ink.opacity(0.06))
                if done { Image(systemName: "checkmark").font(.subheadline.weight(.bold)).foregroundStyle(Palette.card) }
                else if let number { Text("\(number)").font(.subheadline.weight(.bold).monospacedDigit()).foregroundStyle(isNext ? Palette.card : Palette.muted) }
                else { Image(systemName: "trophy.fill").font(.footnote).foregroundStyle(Palette.goldDeep) }
            }
            .frame(width: 36, height: 36)
            .accessibilityLabel(done ? "Done" : isNext ? "Next" : number == nil ? "" : "Lesson \(number!)")
            VStack(alignment: .leading, spacing: 3) {
                MeaningText(title, short: true).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                if let ar = title.ar { ArabicLabel(ar, size: 18).foregroundStyle(Palette.muted) }
                else { Text("10 questions from every lesson").font(.footnote).foregroundStyle(Palette.muted) }
            }
            .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            Stars(percent: store.progress.score(place))
            Chevron()
        }
        .padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var download: some View {
        let size = Int64(unit.bytes).formatted(.byteCount(style: .file))
        if clips.saved.contains(unit.id) {
            HStack {
                Label("Saved for offline", systemImage: "checkmark.circle.fill").foregroundStyle(Palette.green)
                Spacer()
                Button("Delete", role: .destructive) { clips.delete(unit.id) }
            }
        } else if let progress = clips.progress[unit.id] {
            HStack(spacing: 14) {
                ProgressView(value: progress) { Text("Downloading…").font(.subheadline) }
                Button("Cancel") { clips.cancel(unit.id) }
            }
        } else {
            VStack(alignment: .leading, spacing: 6) {
                Button { clips.download(unit.id) } label: { Label("Download for offline · \(size)", systemImage: "arrow.down.circle") }
                if clips.failed.contains(unit.id) {
                    Text("The download did not finish. Check your connection and try again: it goes on from where it stopped.").font(.footnote).foregroundStyle(Palette.muted)
                }
            }
        }
    }
}

// MARK: - A lesson

struct ArabicLessonView: View {
    enum Part: String, CaseIterable, Identifiable {
        case learn = "Learn", dialogue = "Dialogue", words = "Words"
        var id: String { rawValue }
    }

    /// Changes when the quiz leads on to the next lesson.
    @State private var place: ArabicPlace
    @State private var part: Part
    private let asked: Part?
    @State private var lesson: ArabicLesson?
    @State private var quiz: ArabicPlace?
    @State private var showOptions = false
    @State private var choosePractice = false
    /// Picked in the sheet; practice opens once that has closed.
    @State private var chosen: ArabicPracticeWay?
    @State private var practice: ArabicPracticeWay?
    @State private var width: CGFloat = 0
    @State private var store = ArabicStore.shared
    @State private var player = ArabicPlayer.shared

    init(place: ArabicPlace, part: Part? = nil) {
        _place = State(initialValue: place)
        _part = State(initialValue: part ?? .learn)
        asked = part
    }

    private func parts(_ lesson: ArabicLesson) -> [Part] {
        Part.allCases.filter { $0 == .learn || ($0 == .dialogue ? lesson.dialogue != nil : lesson.words != nil) }
    }

    var body: some View {
        Group {
            if let lesson { content(lesson).id(place) } else { Color.clear }
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .dauraScreen(readable: false)
        .navigationTitle("Lesson \(place.lesson)")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    if let lesson, !lesson.quiz.isEmpty {
                        Button {
                            player.stop()
                            quiz = place
                        } label: { Label(store.progress.score(place) == nil ? "Take the Quiz" : "Take the Quiz Again", systemImage: "checklist") }
                    }
                    Button { showOptions = true } label: { Label("Options", systemImage: "slider.horizontal.3") }
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .fullScreenCover(item: $quiz) { from in
            ArabicQuizView(place: from) { next in
                part = .learn
                place = next
            }
        }
        .sheet(isPresented: $showOptions) { ArabicOptionsView() }
        .sheet(isPresented: $choosePractice, onDismiss: { (practice, chosen) = (chosen, nil) }) {
            ArabicPracticeChoice(lines: lesson?.dialogue ?? []) { chosen = $0 }
        }
        .fullScreenCover(item: $practice) { way in
            ArabicPracticeView(way: way, items: items(lesson?.dialogue ?? []), title: "Lesson \(place.lesson)",
                               position: ArabicPlaceText.position(place), topic: lesson?.title)
        }
        .arabicSound()
        .onChange(of: place, initial: true) {
            lesson = ArabicCourse.lessons(place.unit).first { $0.n == place.lesson }
            if let lesson, !parts(lesson).contains(part) { part = .learn }
            store.opened(place)
        }
    }

    @ViewBuilder
    private func content(_ lesson: ArabicLesson) -> some View {
        let parts = parts(lesson)
        VStack(spacing: 0) {
            if parts.count > 1 {
                Picker("Part", selection: $part) { ForEach(parts) { Text($0.rawValue).tag($0) } }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .readableBar(520)
                    .zIndex(1) // above lines scrolled under it, which would take its taps
            }
            // A wide window has room for the dialogue and its words together.
            if part != .learn, width >= 820, let dialogue = lesson.dialogue, let words = lesson.words {
                HStack(spacing: 0) {
                    dialogueList(dialogue)
                    Divider()
                    ScrollView { ArabicWordGrid(words: words, prefix: place.key, hidden: false).padding(20) }.frame(width: width * 0.42)
                }
            } else {
                switch part {
                case .learn: ScrollView { learn(lesson).padding(16) }.readableWidth()
                case .dialogue: dialogueList(lesson.dialogue ?? [])
                case .words: ScrollView { ArabicWordGrid(words: lesson.words ?? [], prefix: place.key, hidden: false).padding(16) }.readableWidth(900)
                }
            }
        }
        .onChange(of: part) { if part == .learn || width < 820 { player.stop() } }
    }

    private func learn(_ lesson: ArabicLesson) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                Text(ArabicPlaceText.position(place)).font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                ArabicVerseText(lesson.title.ar ?? "", size: 28)
                MeaningText(lesson.title, urdu: .title).font(.title3.weight(.bold))
                Stars(percent: store.progress.score(place), size: 18)
            }
            .card()
            IntroCard(intro: lesson.intro)
            HStack(spacing: 8) {
                if let lines = lesson.dialogue?.count { Badge(text: "\(lines) lines") }
                if let words = lesson.words?.count { Badge(text: "\(words) words", tint: Palette.goldDeep) }
                Badge(text: "\(lesson.quiz.count) questions", tint: .indigo)
            }
        }
    }

    // MARK: Dialogue

    private func items(_ lines: [ArabicLine]) -> [ArabicPlayer.Item] {
        lines.enumerated().map { ArabicPlayer.Item(id: "\(place.key)-d\($0.offset)", line: $0.element) }
    }

    private func dialogueList(_ lines: [ArabicLine]) -> some View {
        let items = items(lines)
        var names: [String] = []
        for line in lines { if let who = line.who, !names.contains(who) { names.append(who) } }
        return ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 12) {
                    HStack(spacing: 10) {
                        Button { player.isPlayingAll ? player.stop() : player.playAll(items) } label: {
                            Label(player.isPlayingAll ? "Stop" : "Play All", systemImage: player.isPlayingAll ? "stop.fill" : "play.fill")
                        }
                        Button {
                            player.stop()
                            choosePractice = true
                        } label: { Label("Practice", systemImage: "person.wave.2.fill") }
                    }
                    .secondaryActionStyle()
                    .frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(items, id: \.id) { item in
                        // A text read by one voice keeps to one side.
                        ArabicBubble(item: item, isSecond: (names.firstIndex(of: item.line.who ?? "") ?? 0) % 2 == 1).id(item.id)
                    }
                }
                .padding(16)
            }
            .readableWidth()
            .onChange(of: player.current) { _, now in
                guard player.isPlayingAll, let now else { return }
                withAnimation { proxy.scrollTo(now, anchor: .center) }
            }
        }
    }
}

/// What the lesson teaches.
private struct IntroCard: View {
    var intro: ArabicWords
    @AppStorage(ArabicMeaning.key) private var meaning = ArabicMeaning.both

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Label("What we learn", systemImage: "lightbulb.fill").font(.headline).foregroundStyle(Palette.goldDeep)
            if meaning.hasEnglish { ArabicMixedText(intro.en) }
            if meaning.hasEnglish, meaning.hasUrdu { Divider() }
            if meaning.hasUrdu { UrduMeaning(intro) }
        }
        .lineSpacing(5)
        .card()
    }
}

/// The sign that a line can be heard, loads or plays.
private struct SoundSymbol: View {
    var id: String
    @State private var player = ArabicPlayer.shared

    var body: some View {
        let isCurrent = player.current == id
        ZStack {
            if isCurrent, player.isLoading {
                ProgressView().controlSize(.small)
            } else {
                Image(systemName: isCurrent ? "waveform" : "speaker.wave.2.fill")
                    .symbolEffect(.variableColor.iterative, isActive: isCurrent)
                    .foregroundStyle(isCurrent ? Palette.green : Palette.muted)
            }
        }
        .font(.footnote)
        .frame(width: 24, height: 24)
        .accessibilityHidden(true)
    }
}

private struct ArabicBubble: View {
    var item: ArabicPlayer.Item
    var isSecond: Bool
    @State private var player = ArabicPlayer.shared
    @AppStorage(pronunciationKey) private var pronunciation = true
    @AppStorage(ArabicPlayer.reciterKey) private var reciter = ArabicPlayer.standardReciter

    var body: some View {
        let line = item.line, isCurrent = player.current == item.id
        Button { player.toggle(item) } label: {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    SoundSymbol(id: item.id)
                    Spacer()
                    if let who = line.who { ArabicLabel(who, size: 17).foregroundStyle(isSecond ? Palette.green : Palette.goldDeep) }
                }
                ArabicVerseText(line.ar, size: 25).foregroundStyle(Palette.ink)
                if pronunciation, let tr = line.tr { Text(tr).font(.subheadline.italic()).foregroundStyle(Palette.goldDeep) }
                MeaningText(line.meaning).font(.subheadline).foregroundStyle(Palette.ink)
                if let quotes = line.quran {
                    Label("\(quotes.map(\.reference).joined(separator: ", ")) · \(MushafReciter.find(reciter).name)", systemImage: "book.closed.fill")
                        .font(.caption).foregroundStyle(Palette.green)
                }
            }
            .multilineTextAlignment(.leading)
            .padding(14)
            .background(isSecond ? Palette.green.opacity(0.10) : Palette.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(isCurrent ? Palette.green : .clear, lineWidth: 2) }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(isSecond ? .leading : .trailing, 28)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(isCurrent ? [.isButton, .isSelected] : .isButton)
        .accessibilityHint(isCurrent ? "Stops" : "Plays this line")
    }
}

// MARK: - Words

/// Words as cards. Tapping one plays it, and shows its meaning when they are hidden.
private struct ArabicWordGrid: View {
    var words: [ArabicLine]
    var prefix: String
    var hidden: Bool
    @State private var shown: Set<String> = []
    @State private var player = ArabicPlayer.shared
    @AppStorage(pronunciationKey) private var pronunciation = true
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: typeSize.isAccessibilitySize ? 260 : 158), spacing: 12, alignment: .top)], spacing: 12) {
            ForEach(Array(words.enumerated()), id: \.offset) { index, word in
                card(ArabicPlayer.Item(id: "\(prefix)-v\(index)", line: word))
            }
        }
        .onChange(of: hidden) { shown = [] }
        .onChange(of: prefix) { shown = [] }
    }

    private func card(_ item: ArabicPlayer.Item) -> some View {
        let covered = hidden && !shown.contains(item.id), isCurrent = player.current == item.id
        return Button {
            shown.insert(item.id)
            player.toggle(item)
        } label: {
            VStack(spacing: 7) {
                ArabicVerseText(item.line.ar, size: 26, alignment: .center).foregroundStyle(Palette.ink)
                if pronunciation, let tr = item.line.tr { Text(tr).font(.footnote.italic()).foregroundStyle(Palette.goldDeep) }
                // Hidden, not gone, so that the card keeps its size.
                MeaningText(item.line.meaning, alignment: .center).font(.subheadline).foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.center)
                    .opacity(covered ? 0 : 1)
                    .overlay { if covered { Image(systemName: "eye.slash").foregroundStyle(Palette.muted) } }
                    .accessibilityHidden(covered)
                Spacer(minLength: 0)
                SoundSymbol(id: item.id)
            }
            .padding(12)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(isCurrent ? Palette.green : .clear, lineWidth: 2) }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint(covered ? "Plays the word and shows its meaning" : "Plays the word")
    }
}

/// The word cards of a unit or a whole book.
struct ArabicWordsView: View {
    private let book: Int
    private let unit: ArabicUnit?
    /// The unit shown when a whole book was opened; nil for all of it.
    @State private var only: String?
    @State private var words: [ArabicLine] = []
    @State private var hidden = false
    @State private var shuffled = false

    init(book: Int) { (self.book, unit) = (book, nil) }
    init(unit: ArabicUnit) { (book, self.unit) = (unit.book, unit) }

    private var chosen: String? { unit?.id ?? only }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(spacing: 12) {
                    if unit == nil {
                        HStack {
                            Text("Unit")
                            Spacer()
                            Picker("Unit", selection: $only) {
                                Text("All units").tag(String?.none)
                                ForEach(ArabicCourse.units(in: book)) { Text("Unit \($0.unit)").tag(Optional($0.id)) }
                            }
                        }
                        Divider()
                    }
                    Toggle("Hide meanings", isOn: $hidden.animation())
                    Divider()
                    Toggle("Shuffle", isOn: $shuffled)
                }
                .tint(Palette.green)
                .card(padding: 14)
                Text(hidden ? "\(words.count) words. Say the meaning, then tap the card to check." : "\(words.count) words. Tap a card to hear it.")
                    .font(.footnote).foregroundStyle(Palette.muted)
                ArabicWordGrid(words: words, prefix: "cards-\(chosen ?? "b\(book)")-\(shuffled)", hidden: hidden)
            }
            .padding(16)
        }
        .dauraScreen(readable: false)
        .readableWidth(1000)
        .navigationTitle(unit.map { "Unit \($0.unit) Words" } ?? "Book \(book) Words")
        .navigationBarTitleDisplayMode(.inline)
        .arabicSound()
        .task(id: "\(only ?? "")\(shuffled)") {
            let ids = chosen.map { [$0] } ?? ArabicCourse.units(in: book).map(\.id)
            let all = await Task.detached { ids.flatMap { ArabicCourse.lessons($0).flatMap { $0.words ?? [] } } }.value
            guard !Task.isCancelled else { return }
            ArabicPlayer.shared.stop()
            words = shuffled ? all.shuffled() : all
        }
    }
}

// MARK: - Quiz

/// One question at a time, from a lesson or a whole unit. The right answer is always shown.
struct ArabicQuizView: View {
    /// Moves on to the unit's test after its last lesson.
    @State private var place: ArabicPlace
    /// Opens the lesson that comes next, once the quiz has closed.
    var open: (ArabicPlace) -> Void
    @State private var questions: [ArabicQuestion] = []
    /// The order of each question's answers.
    @State private var orders: [[Int]] = []
    @State private var number = 0
    @State private var right = 0
    @State private var picked: Int?
    @State private var result: Int?
    @AppStorage(ArabicMeaning.key) private var meaning = ArabicMeaning.both
    @Environment(\.dismiss) private var dismiss

    init(place: ArabicPlace, open: @escaping (ArabicPlace) -> Void) {
        _place = State(initialValue: place)
        self.open = open
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if let result { finished(result) } else if questions.indices.contains(number) { question(questions[number]).id(number) }
                }
                .padding(16)
            }
            .readableWidth(620)
            .dauraScreen(readable: false)
            .navigationTitle(place.isTest ? "Unit Test" : "Lesson \(place.lesson) Quiz")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close", systemImage: "xmark") { dismiss() } } }
            .safeAreaInset(edge: .bottom) {
                if picked != nil, result == nil {
                    Button(action: goOn) { Text(number + 1 < questions.count ? "Continue" : "See My Stars").frame(maxWidth: .infinity) }
                        .primaryActionStyle()
                        .padding(16)
                        .readableBar(520)
                }
            }
        }
        .onAppear { if questions.isEmpty { start() } }
        .sensoryFeedback(trigger: picked) { _, now in
            now.map { $0 == questions[number].answer ? .success : .error }
        }
        .sensoryFeedback(.success, trigger: result) { _, now in (now ?? 0) >= ArabicScore.enough }
    }

    private func start() {
        questions = ArabicCourse.questions(ArabicCourse.lessons(place.unit), for: place)
        orders = questions.map { Array($0.options.indices).shuffled() }
        (number, right, picked, result) = (0, 0, nil, nil)
    }

    private func pick(_ option: Int) {
        guard picked == nil else { return }
        let isRight = option == questions[number].answer
        if isRight { right += 1 }
        withAnimation(.snappy) { picked = option }
        AccessibilityNotification.Announcement(isRight ? "Correct" : "Not quite. The answer is \(questions[number].options[questions[number].answer])").post()
    }

    private func goOn() {
        guard number + 1 < questions.count else {
            let percent = ArabicScore.percent(right: right, of: questions.count)
            ArabicStore.shared.finished(place, percent: percent)
            withAnimation(.snappy) { result = percent }
            return
        }
        picked = nil
        number += 1
    }

    @ViewBuilder private func question(_ question: ArabicQuestion) -> some View {
        ProgressView(value: Double(number), total: Double(questions.count)) {
            Text("Question \(number + 1) of \(questions.count)").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted)
        }
        .tint(Palette.gold)
        VStack(alignment: .leading, spacing: 8) {
            if meaning.hasEnglish {
                ArabicMixedText(question.q.en).font(.title3.weight(.semibold))
                if meaning.hasUrdu { UrduMeaning(question.q).foregroundStyle(Palette.muted) }
            } else {
                UrduMeaning(question.q, size: .title)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .card()
        ForEach(orders[number], id: \.self) { option in answer(question, option) }
        if let picked {
            let isRight = picked == question.answer
            Label(isRight ? (meaning.isInUrduLetters || !meaning.hasUrdu ? "Correct!" : "Correct! Bilkul sahi!") : "Not quite. The answer with the tick is right.", systemImage: isRight ? "checkmark.circle.fill" : "xmark.circle.fill")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(isRight ? Palette.green : .red)
        }
    }

    @ViewBuilder private func optionText(_ question: ArabicQuestion, _ option: Int) -> some View {
        if meaning.isInUrduLetters, let urdu = question.urdu(option) {
            let words = ArabicWords(en: question.english(option), ur: "", urdu: urdu)
            VStack(alignment: .leading, spacing: 3) {
                if meaning.hasEnglish { ArabicMixedText(words.en) }
                UrduMeaning(words, alignment: nil)
            }
        } else {
            ArabicMixedText(question.options[option])
        }
    }

    private func answer(_ question: ArabicQuestion, _ option: Int) -> some View {
        let isRight = picked != nil && option == question.answer, isWrong = picked == option && !isRight
        let tint: Color = isRight ? Palette.green : isWrong ? .red : .clear
        return Button { pick(option) } label: {
            HStack(spacing: 12) {
                optionText(question, option).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                if isRight { Image(systemName: "checkmark.circle.fill").foregroundStyle(Palette.green) }
                if isWrong { Image(systemName: "xmark.circle.fill").foregroundStyle(.red) }
            }
            .frame(minHeight: 32)
            // In Urdu alone the answers start from the right, like the question.
            .environment(\.layoutDirection, meaning == .urdu ? .rightToLeft : .leftToRight)
            .padding(14)
            .background(tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(tint, lineWidth: 2) }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .allowsHitTesting(picked == nil)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityValue(isRight ? "Right answer" : isWrong ? "Your answer, not right" : "")
    }

    private func finished(_ percent: Int) -> some View {
        let next = ArabicCourse.next(after: place), passed = percent >= ArabicScore.enough
        return VStack(spacing: 16) {
            Image(systemName: passed ? "trophy.fill" : "arrow.counterclockwise").font(.system(size: 52)).foregroundStyle(passed ? Palette.gold : Palette.muted)
                .accessibilityHidden(true)
            Text(percent >= 90 ? "Mashallah! Excellent!" : passed ? "Shabash! Well done!" : "Good try! Keep going").font(.title2.weight(.bold))
            Stars(percent: percent, size: 34)
            Text("\(right) of \(questions.count) right").foregroundStyle(Palette.muted)
            if !passed { Text("\(ArabicScore.enough)% completes the \(place.isTest ? "test" : "lesson").").font(.footnote).foregroundStyle(Palette.muted) }
            VStack(spacing: 10) {
                if passed, let next {
                    Button { follow(next) } label: { Text(next.isTest ? "Unit Test" : place.isTest ? "Next Unit" : "Next Lesson").frame(maxWidth: .infinity) }.primaryActionStyle()
                    Button("Try Again", action: start)
                } else {
                    Button(action: start) { Text("Try Again").frame(maxWidth: .infinity) }.primaryActionStyle()
                    if let next { Button(next.isTest ? "Unit Test" : place.isTest ? "Next Unit" : "Next Lesson") { follow(next) } }
                }
                Button("Done") { dismiss() }
            }
            .padding(.top, 8)
        }
        .frame(maxWidth: .infinity)
        .card(padding: 24)
        .padding(.top, 24)
    }

    private func follow(_ next: ArabicPlace) {
        guard !next.isTest else {
            place = next
            start()
            return
        }
        open(next)
        dismiss()
    }
}

// MARK: - Options

struct ArabicOptionsView: View {
    @AppStorage(ArabicMeaning.key) private var meaning = ArabicMeaning.both
    @AppStorage(pronunciationKey) private var pronunciation = true
    @AppStorage(ArabicPlayer.reciterKey) private var reciter = ArabicPlayer.standardReciter
    @State private var clips = ArabicClips.shared
    @State private var pickReciter = false
    @State private var askDelete = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Meanings", selection: $meaning) { ForEach(ArabicMeaning.allCases) { Text($0.title).tag($0) } }
                    Toggle("Pronunciation", isOn: $pronunciation).tint(Palette.green)
                } footer: { Text("Pronunciation writes the Arabic in Latin letters: as-salāmu ʿalaykum.") }
                Section {
                    Button { pickReciter = true } label: {
                        LabeledContent("Reciter") {
                            let chosen = MushafReciter.find(reciter)
                            Text("\(chosen.name), \(chosen.style)")
                        }
                    }
                    .foregroundStyle(Palette.ink)
                } header: { Text("Qur’an in the lessons") } footer: {
                    Text("Words of the Qur’an are always played from a reciter’s recording. Al-Husary’s Muallim recitation is slow and clear for learning.")
                }
                Section {
                    LabeledContent("On this \(Device.name)", value: clips.bytes.formatted(.byteCount(style: .file)))
                    if clips.bytes > 0 { Button("Delete Course Audio", role: .destructive) { askDelete = true } }
                } header: { Text("Audio") } footer: {
                    Text("A clip is kept once you have played it. Download a whole unit from its page. Recitations of the Qur’an need the internet unless the surah is saved in Offline Recitations.")
                }
            }
            .dauraScreen()
            .navigationTitle("Options")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .sheet(isPresented: $pickReciter) { ReciterPickerSheet(selection: $reciter) }
            .confirmationDialog("Delete the course’s audio from this \(Device.name)?", isPresented: $askDelete, titleVisibility: .visible) {
                Button("Delete", role: .destructive) { clips.deleteAll() }
            } message: { Text("Your progress is kept. The audio downloads again when you play it.") }
        }
    }
}
