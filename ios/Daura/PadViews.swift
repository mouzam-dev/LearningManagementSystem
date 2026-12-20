import SwiftUI

// The iPad app: a sidebar with every part of Daura, and the chosen part beside it. Wide screens lay their content out
// across the space (Today in two columns, the surahs in a grid, the mushaf as an open book); lists and text keep to a
// readable column. In a narrow window (Slide Over, a third of Split View) the iPad shows the iPhone's tabs instead.

/// A place in the iPad sidebar.
enum PadSection: String, CaseIterable, Identifiable {
    case today
    case quran, flowing, mushaf15, mushaf16, mushafMadinah, search
    case qaida, nazra, hifz, duas, salah
    case prayer, tracker, qibla
    case settings

    var id: String { rawValue }

    var title: String {
        switch self {
        case .today: "Today"
        case .quran: "Surahs"
        case .flowing: "Flowing Text"
        case .mushaf15: MushafKind.fifteen.title
        case .mushaf16: MushafKind.sixteen.title
        case .mushafMadinah: MushafKind.madinah.title
        case .search: "Search"
        case .qaida: "Noorani Qaida"
        case .nazra: "Nazra Quran"
        case .hifz: "Practice Hifz"
        case .prayer: "Prayer Times"
        case .tracker: "Prayer Tracker"
        case .qibla: "Qibla"
        case .duas: "Duas"
        case .salah: "Learn Salah"
        case .settings: "Settings"
        }
    }

    var symbol: String {
        switch self {
        case .today: "sun.horizon.fill"
        case .quran: "book.fill"
        case .flowing: "text.alignright"
        case .mushaf15: "book.closed.fill"
        case .mushaf16: "books.vertical.fill"
        case .mushafMadinah: MushafKind.madinah.symbol
        case .search: "text.magnifyingglass"
        case .qaida: "character.book.closed.fill"
        case .nazra: "mic.fill"
        case .hifz: "brain.head.profile.fill"
        case .prayer: "clock.fill"
        case .tracker: "checkmark.circle.fill"
        case .qibla: "location.north.line.fill"
        case .duas: "hands.and.sparkles.fill"
        case .salah: "figure.stand"
        case .settings: "gearshape.fill"
        }
    }

    var tint: Color {
        switch self {
        case .today: .orange
        case .quran, .mushaf15: Palette.green
        case .flowing: Palette.gold
        case .mushaf16: Palette.goldDeep
        case .mushafMadinah: MushafKind.madinah.tint
        case .search: .gray
        case .qaida: Palette.goldDeep
        case .nazra: .red
        case .hifz: .purple
        case .prayer: Palette.green
        case .tracker: .teal
        case .qibla: Palette.green
        case .duas: .teal
        case .salah: .orange
        case .settings: .gray
        }
    }

    /// Where a tab of the iPhone app is on iPad, for links that open another tab.
    init(_ tab: AppTab) {
        switch tab {
        case .today: self = .today
        case .quran: self = .quran
        case .learn: self = .qaida
        case .prayer: self = .prayer
        case .settings: self = .settings
        }
    }
}

struct PadRootView: View {
    @Environment(AppModel.self) private var model
    @SceneStorage("pad.section") private var section: PadSection = .today

    var body: some View {
        NavigationSplitView {
            PadSidebar(selection: Binding(get: { section }, set: { if let chosen = $0 { section = chosen } }))
                .navigationSplitViewColumnWidth(min: 250, ideal: 290, max: 340)
        } detail: {
            // A fresh stack for each section, so a section opens at its start.
            NavigationStack { detail }
                .id(section)
        }
    }

    @ViewBuilder
    private var detail: some View {
        switch section {
        case .today: HomeView(tab: Binding(get: { .today }, set: { section = PadSection($0) }))
        case .quran: PadQuranLibraryView()
        case .flowing: FlowingReaderView()
        case .mushaf15: MushafReaderView(kind: .fifteen)
        case .mushaf16: MushafReaderView(kind: .sixteen)
        case .mushafMadinah: MushafReaderView(kind: .madinah)
        case .search: LibrarySearchView()
        case .qaida: QaidaView()
        case .nazra: NazraView()
        case .hifz: HifzView()
        case .prayer: PadPrayerView()
        case .tracker: PrayerHistoryView()
        case .qibla: QiblaView()
        case .duas: DuasView()
        case .salah: SalahView()
        case .settings: SettingsView(showsDone: false)
        }
    }
}

// MARK: - Sidebar

private struct PadSidebar: View {
    @Environment(AppModel.self) private var model
    @Binding var selection: PadSection?

    private let learn: [PadSection] = [.qaida, .nazra, .hifz, .duas, .salah]

    var body: some View {
        List(selection: $selection) {
            Section {
                row(.today)
            }
            Section("Qur'an") {
                // Flowing Text opens from the Surahs screen, so it has no row of its own.
                ForEach([PadSection.quran, .mushaf15, .mushaf16, .mushafMadinah]) { row($0) }
            }
            Section("Learn") {
                ForEach(learn) { row($0) }
            }
            Section("Prayer") {
                ForEach([PadSection.prayer, .tracker, .qibla]) { row($0) }
            }
            Section {
                row(.settings)
            }
        }
        .listStyle(.sidebar)
        .navigationTitle("Daura")
    }

    private func row(_ section: PadSection) -> some View {
        Label {
            Text(section.title)
        } icon: {
            IconTile(symbol: section.symbol, tint: section.tint, size: 28)
        }
        .tag(section)
    }
}

// MARK: - Qur'an

/// The surahs as a grid of cards under the ways to read, for a wide screen.
struct PadQuranLibraryView: View {
    @State private var chapters: [QuranChapterDTO] = []
    @State private var query = ""
    @State private var error: String?
    @State private var loading = true
    @State private var mushaf: MushafOpening?

    /// A surah to open in one of the mushafs.
    private struct MushafOpening: Hashable {
        var kind: MushafKind
        var surah: Int
    }

    private var filtered: [QuranChapterDTO] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return chapters }
        return chapters.filter {
            $0.nameSimple.localizedCaseInsensitiveContains(q)
                || $0.nameArabic.contains(q)
                || $0.translatedName.localizedCaseInsensitiveContains(q)
                || String($0.id) == q
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                if query.isEmpty {
                    SectionTitle(title: "Read")
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 240), spacing: 14)], spacing: 14) {
                        ForEach(MushafKind.allCases) { kind in
                            NavigationLink { MushafReaderView(kind: kind) } label: {
                                let saved = UserDefaults.standard.integer(forKey: kind.pageKey)
                                readCard(title: kind.title,
                                         subtitle: saved > 1 ? "Continue from page \(saved)" : kind.detail,
                                         symbol: kind.symbol, tint: kind.tint)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }

                SectionTitle(title: query.isEmpty ? "Surahs" : "Results")
                if chapters.isEmpty {
                    if let error, !loading {
                        VStack(alignment: .leading, spacing: 10) {
                            Label("The surahs could not be loaded", systemImage: "wifi.slash").font(.headline)
                            Text(error).font(.subheadline).foregroundStyle(Palette.muted)
                            Button("Try Again") { Task { await load() } }.buttonStyle(.bordered)
                        }
                        .card()
                    } else {
                        ProgressView().frame(maxWidth: .infinity).padding(.vertical, 24)
                    }
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 300), spacing: 12)], spacing: 12) {
                    ForEach(filtered) { chapter in
                        NavigationLink { FlowingReaderView(startSurah: chapter.id) } label: {
                            SurahRow(chapter: chapter)
                                .card(padding: 14, radius: 18)
                                .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            ForEach(MushafKind.allCases) { kind in
                                Button {
                                    mushaf = MushafOpening(kind: kind, surah: chapter.id)
                                } label: {
                                    Label("Open in \(kind.title)", systemImage: "book.closed")
                                }
                            }
                        }
                    }
                }
                if !query.isEmpty && filtered.isEmpty && !chapters.isEmpty {
                    ContentUnavailableView.search(text: query)
                }
            }
            .padding(.horizontal, 28)
            .padding(.bottom, 28)
            .frame(maxWidth: 1180)
            .frame(maxWidth: .infinity)
        }
        .dauraScreen(readable: false)
        .navigationTitle("Qur'an")
        .searchable(text: $query, prompt: "Surah name or number")
        .navigationDestination(item: $mushaf) { opening in
            MushafReaderView(kind: opening.kind, startSurah: opening.surah)
        }
        .task { if chapters.isEmpty { await load() } }
        .refreshable { await load() }
    }

    private func readCard(title: String, subtitle: String, symbol: String, tint: Color) -> some View {
        HStack(spacing: 14) {
            IconTile(symbol: symbol, tint: tint, size: 46)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline).foregroundStyle(Palette.ink)
                Text(subtitle).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(2)
            }
            Spacer(minLength: 0)
            Chevron()
        }
        .card(padding: 16)
        .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    private func load() async {
        loading = true
        do {
            chapters = try await QuranAPI.chapters()
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
        loading = false
    }
}

// MARK: - Prayer

/// Prayer on a wide screen: the next prayer and the day's times beside the tracker, reminders and prayer tools.
struct PadPrayerView: View {
    @Environment(AppModel.self) private var model
    @State private var dayOffset = 0
    @State private var now = Date()
    @State private var width: CGFloat = 0

    private var day: Date { Calendar.current.date(byAdding: .day, value: dayOffset, to: Date()) ?? Date() }

    var body: some View {
        ScrollView {
            let layout = width > 760
                ? AnyLayout(HStackLayout(alignment: .top, spacing: 20))
                : AnyLayout(VStackLayout(spacing: 20))
            VStack(alignment: .leading, spacing: 20) {
                layout {
                    VStack(alignment: .leading, spacing: 16) {
                        NextPrayerCard(showsDay: false)
                        if let error = model.locationError {
                            VStack(alignment: .leading, spacing: 10) {
                                Label(error, systemImage: "location.slash")
                                HStack(spacing: 12) {
                                    Button("Try Again") { model.locate() }
                                    if model.locationDenied { OpenSettingsButton() }
                                }
                                .buttonStyle(.bordered)
                            }
                            .card()
                        }
                        if model.location != nil { timesCard }
                    }
                    .frame(maxWidth: .infinity, alignment: .top)

                    VStack(alignment: .leading, spacing: 12) {
                        SectionTitle(title: "Prayer tracker")
                        PrayerTrackerCard()
                        if model.location != nil {
                            Toggle(isOn: Binding(
                                get: { model.azanEnabled },
                                set: { value in Task { await model.setAzan(value) } }
                            )) {
                                FeatureRow(title: "Prayer reminders", subtitle: "A notification at each prayer time",
                                           symbol: "bell.badge.fill", tint: .red)
                            }
                            .tint(Palette.green)
                            .card(padding: 14)
                        }
                        NavigationLink { QiblaView() } label: {
                            FeatureRow(title: "Qibla", subtitle: "Face the Kaaba", symbol: "location.north.line.fill", tint: Palette.green)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .overlay(alignment: .trailing) { Chevron() }
                                .card(padding: 14)
                        }
                        .buttonStyle(.plain)
                    }
                    .frame(maxWidth: .infinity, alignment: .top)
                }

                HStack {
                    Text("Umm al-Qura method, worked out on this iPad from \(model.placeName). Your local mosque may differ by a few minutes.")
                        .font(.footnote)
                        .foregroundStyle(Palette.muted)
                    Spacer()
                    Button { model.locate() } label: { Label("Update Location", systemImage: "location") }
                        .font(.footnote.weight(.semibold))
                }
            }
            .padding(.horizontal, 28)
            .padding(.bottom, 28)
            .frame(maxWidth: 1180)
            .frame(maxWidth: .infinity)
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .dauraScreen(readable: false)
        .navigationTitle("Prayer")
        .onAppear { if model.location == nil { model.locate() } }
        .remindersBlockedAlert()
        .refreshable { model.locate() }
        .task {
            while !Task.isCancelled {
                now = Date()
                try? await Task.sleep(for: .seconds(30))
            }
        }
    }

    /// The day's times, with arrows for the days before and after.
    @ViewBuilder
    private var timesCard: some View {
        if let location = model.location {
            let latitude = location.coordinate.latitude
            let longitude = location.coordinate.longitude
            let rows = PrayerCalculator.times(latitude: latitude, longitude: longitude, on: day)
            let next = PrayerCalculator.next(after: now, latitude: latitude, longitude: longitude)
            VStack(spacing: 0) {
                HStack {
                    Button { dayOffset -= 1 } label: { Image(systemName: "chevron.left") }
                        .accessibilityLabel("Previous day")
                    Spacer()
                    VStack(spacing: 1) {
                        Text(dayOffset == 0 ? "Today" : day.formatted(.dateTime.weekday(.wide).day().month()))
                            .font(.headline)
                            .foregroundStyle(Palette.ink)
                        Text(PrayerCalculator.hijri(day)).font(.caption).foregroundStyle(Palette.muted)
                    }
                    .onTapGesture { dayOffset = 0 }
                    Spacer()
                    Button { dayOffset += 1 } label: { Image(systemName: "chevron.right") }
                        .accessibilityLabel("Next day")
                }
                .font(.body.weight(.semibold))
                .padding(.bottom, 12)

                ForEach(rows) { row in
                    let isNext = dayOffset == 0 && row.kind == next.kind && Calendar.current.isDate(next.date, inSameDayAs: day)
                    HStack(spacing: 14) {
                        Image(systemName: row.kind.symbol)
                            .symbolRenderingMode(.hierarchical)
                            .foregroundStyle(row.kind.tint)
                            .font(.title3)
                            .frame(width: 30)
                        Text(row.kind.title)
                            .font(.body.weight(isNext ? .bold : .medium))
                            .foregroundStyle(row.kind == .sunrise ? .secondary : Palette.ink)
                        if isNext { Badge(text: "Next") }
                        Spacer()
                        Text(row.kind.arabic).arabicFont(size: 16, relativeTo: .subheadline).foregroundStyle(Palette.muted)
                        Text(row.date.formatted(date: .omitted, time: .shortened))
                            .font(.body.weight(isNext ? .bold : .regular).monospacedDigit())
                            .frame(minWidth: 76, alignment: .trailing)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(isNext ? Palette.green.opacity(0.14) : .clear, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .accessibilityElement(children: .combine)
                }
            }
            .card(padding: 16)
        }
    }
}

// MARK: - Reciter and translation pickers

extension View {
    /// iPhone: a half-height sheet that can grow. iPad: a large page, wide enough for a grid of cards.
    @ViewBuilder
    func pickerPresentation() -> some View {
        if Device.isPad {
            self.presentationSizing(.page)
        } else {
            self.presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
        }
    }

    /// A picker card: green outline when it is the one in use.
    fileprivate func pickerCard(selected: Bool) -> some View {
        self
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .strokeBorder(selected ? Palette.green : Palette.line, lineWidth: selected ? 2 : 1)
            }
            .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

/// A row of choices that narrow a picker, such as a recitation style or a language.
private struct FilterChips: View {
    let options: [(id: String, title: String)]
    @Binding var selection: String

    var body: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(options, id: \.id) { option in
                    let on = option.id == selection
                    Button { withAnimation(.snappy) { selection = option.id } } label: {
                        Text(option.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(on ? .white : Palette.ink)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(on ? Palette.green : Palette.card))
                            .overlay(Capsule().strokeBorder(on ? .clear : Palette.line))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .padding(.horizontal, 24)
        }
        .scrollIndicators(.hidden)
    }
}

private struct SelectedTick: View {
    var body: some View {
        Image(systemName: "checkmark.circle.fill")
            .font(.title2)
            .symbolRenderingMode(.palette)
            .foregroundStyle(.white, Palette.green)
            .accessibilityHidden(true)
    }
}

/// The reciters on iPad: photo cards in a grid, with search and the recitation styles to choose from.
struct ReciterGrid: View {
    @Binding var selection: Int
    var done: () -> Void
    @State private var style = "All"
    @State private var search = ""

    private var styles: [(id: String, title: String)] {
        var seen: [String] = []
        for reciter in MushafReciter.all where !seen.contains(reciter.style) { seen.append(reciter.style) }
        return [("All", "All")] + seen.map { ($0, $0) }
    }

    private var shown: [MushafReciter] {
        let query = search.trimmingCharacters(in: .whitespaces)
        return MushafReciter.all.filter { reciter in
            (style == "All" || reciter.style == style)
                && (query.isEmpty || reciter.name.localizedStandardContains(query) || reciter.arabic.contains(query))
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                FilterChips(options: styles, selection: $style)
                    .padding(.horizontal, -24)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 190), spacing: 14)], spacing: 14) {
                    ForEach(shown) { card($0) }
                }
                Text("Recitations, timings and photos from Quran.com.")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            }
            .padding(24)
        }
        .background(Palette.canvas.ignoresSafeArea())
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "Reciter")
        .autocorrectionDisabled()
        .overlay { if shown.isEmpty { ContentUnavailableView.search(text: search) } }
    }

    private func card(_ reciter: MushafReciter) -> some View {
        let selected = reciter.id == selection
        return Button {
            selection = reciter.id
            done()
        } label: {
            VStack(spacing: 8) {
                ReciterAvatar(reciter: reciter, size: 88)
                    .overlay(alignment: .bottomTrailing) { if selected { SelectedTick().offset(x: 4, y: 4) } }
                    .padding(.bottom, 4)
                Text(reciter.name)
                    .font(.headline)
                    .foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.center)
                    .lineLimit(2, reservesSpace: true)
                Text(reciter.arabic)
                    .arabicFont(size: 17, relativeTo: .subheadline)
                    .foregroundStyle(Palette.green)
                    .lineLimit(1)
                Text(reciter.style)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(reciter.style == "Murattal" ? Palette.muted : Palette.goldDeep)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(Palette.gold.opacity(reciter.style == "Murattal" ? 0.1 : 0.22)))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 20)
            .padding(.horizontal, 12)
            .pickerCard(selected: selected)
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(reciter.name), \(reciter.style)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// The translations on iPad: the one in use first, then cards by language, with search and a row of languages.
struct TranslationGrid: View {
    /// The translation in use; 0 for Arabic only.
    let selection: Int
    var choose: (Int) -> Void
    @State private var language = "All"
    @State private var search = ""
    private var audio: MushafAudio { .shared }

    private var query: String { search.trimmingCharacters(in: .whitespaces) }

    private var languages: [(id: String, title: String)] {
        [("All", "All languages")] + QuranTranslation.languages.map {
            ($0.name, $0.name == $0.native ? $0.name : "\($0.name) · \($0.native)")
        }
    }

    /// Each language shown, with the translations in it that match.
    private var results: [(language: QuranTranslation.Language, translations: [QuranTranslation])] {
        QuranTranslation.languages.compactMap { item in
            guard language == "All" || item.name == language else { return nil }
            guard !query.isEmpty else { return (item, item.translations) }
            if item.name.localizedStandardContains(query) || item.native.localizedStandardContains(query) {
                return (item, item.translations)
            }
            let found = item.translations.filter {
                $0.translator.localizedStandardContains(query) || $0.nativeTranslator?.localizedStandardContains(query) == true
            }
            return found.isEmpty ? nil : (item, found)
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                if query.isEmpty && language == "All" { current }
                FilterChips(options: languages, selection: $language)
                    .padding(.horizontal, -24)
                ForEach(results, id: \.language.id) { group in
                    VStack(alignment: .leading, spacing: 10) {
                        Text(group.language.name == group.language.native
                             ? group.language.name : "\(group.language.name) · \(group.language.native)")
                            .font(.headline)
                            .foregroundStyle(Palette.ink)
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 260), spacing: 12)], spacing: 12) {
                            ForEach(group.translations) { card($0) }
                        }
                    }
                }
                if query.isEmpty {
                    Text("Translations from Quran.com and QuranEnc.com. Recordings from EveryAyah.com and QuranEnc.com.\n\nPhotos from Wikimedia Commons, cropped: Taqi Usmani by Iqra Bangla (CC BY 3.0), Wahiduddin Khan by Goodword (CC BY-SA 3.0), Muhammad Karakunnu by Zuhairali (CC BY-SA 4.0), Abubakar Gumi by Real_avdulmouhd (CC BY-SA 4.0), Abdolmohammad Ayati by Mohsen Norouzi Fard (CC BY 4.0). Others are in the public domain.")
                        .font(.footnote)
                        .foregroundStyle(Palette.muted)
                }
            }
            .padding(24)
        }
        .background(Palette.canvas.ignoresSafeArea())
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "Language or translator")
        .autocorrectionDisabled()
        .overlay { if results.isEmpty { ContentUnavailableView.search(text: query) } }
    }

    /// Arabic only, the translation in use, and whether it is read aloud.
    private var current: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("In Use").font(.headline).foregroundStyle(Palette.ink)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 260), spacing: 12)], spacing: 12) {
                Button { choose(0) } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "book.closed.fill")
                            .font(.title3)
                            .foregroundStyle(Palette.green)
                            .frame(width: 56, height: 56)
                            .background(Circle().fill(Palette.green.opacity(0.15)))
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Arabic Only").font(.headline).foregroundStyle(Palette.ink)
                            Text("No translation").font(.subheadline).foregroundStyle(Palette.muted)
                        }
                        Spacer(minLength: 4)
                        if selection == 0 { SelectedTick() }
                    }
                    .padding(14)
                    .frame(maxHeight: .infinity)
                    .pickerCard(selected: selection == 0)
                }
                .buttonStyle(.plain)
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(selection == 0 ? .isSelected : [])

                if let chosen = QuranTranslation.find(selection) {
                    card(chosen, showLanguage: true)
                    if chosen.voice != nil {
                        Toggle(isOn: Binding(
                            get: { audio.voice?.textID == chosen.id },
                            set: { audio.readAloud($0, translation: chosen.id) }
                        )) {
                            VStack(alignment: .leading, spacing: 3) {
                                Label("Read Aloud", systemImage: "speaker.wave.2.fill").font(.headline)
                                Text("After each ayah").font(.subheadline).foregroundStyle(Palette.muted)
                            }
                        }
                        .tint(Palette.green)
                        .padding(14)
                        .frame(maxHeight: .infinity)
                        .pickerCard(selected: false)
                    }
                }
            }
        }
    }

    private func card(_ translation: QuranTranslation, showLanguage: Bool = false) -> some View {
        let selected = translation.id == selection
        return Button { choose(translation.id) } label: {
            HStack(spacing: 12) {
                TranslatorAvatar(translation: translation, size: 56)
                VStack(alignment: .leading, spacing: 4) {
                    Text(translation.translator)
                        .font(.headline)
                        .foregroundStyle(Palette.ink)
                        .lineLimit(2)
                    Text(translation.nativeTranslator ?? translation.native)
                        .font(.subheadline)
                        .typesettingLanguage(.init(identifier: translation.code))
                        .foregroundStyle(Palette.green)
                        .lineLimit(1)
                    if showLanguage || translation.voice != nil {
                        HStack(spacing: 6) {
                            if showLanguage && translation.nativeTranslator != nil {
                                Text(translation.language).font(.caption).foregroundStyle(Palette.muted)
                            }
                            if translation.voice != nil {
                                Label("Audio", systemImage: "speaker.wave.2.fill")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(Palette.goldDeep)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(Capsule().fill(Palette.gold.opacity(0.22)))
                            }
                        }
                        if let voice = translation.voice {
                            Text(voice.credit).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                        }
                    }
                }
                Spacer(minLength: 4)
                if selected { SelectedTick() }
            }
            .padding(14)
            .frame(maxHeight: .infinity)
            .pickerCard(selected: selected)
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(translation.translator), \(translation.language)\(translation.voice.map { ", \($0.credit)" } ?? "")")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
