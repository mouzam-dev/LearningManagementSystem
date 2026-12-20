import SwiftUI

// The iPad app: a sidebar with every part of Daura, and the chosen part beside it. Wide screens lay their content out
// across the space (Today in two columns, the surahs in a grid, the mushaf as an open book); lists and text keep to a
// readable column. In a narrow window (Slide Over, a third of Split View) the iPad shows the iPhone's tabs instead.

/// A place in the iPad sidebar.
enum PadSection: String, CaseIterable, Identifiable {
    case today
    case quran, flowing, mushaf15, mushaf16, search
    case qaida, nazra, hifz, arabic, hadith, courses, myCourses
    case prayer, tracker, qibla, mosques, duas, salah
    case translate
    case settings

    var id: String { rawValue }

    var title: String {
        switch self {
        case .today: "Today"
        case .quran: "Surahs"
        case .flowing: "Flowing Text"
        case .mushaf15: MushafKind.fifteen.title
        case .mushaf16: MushafKind.sixteen.title
        case .search: "Search"
        case .qaida: "Noorani Qaida"
        case .nazra: "Nazra Quran"
        case .hifz: "Practice Hifz"
        case .arabic: "Learn Arabic"
        case .hadith: "Hadith"
        case .courses: "Courses"
        case .myCourses: "My Courses"
        case .prayer: "Prayer Times"
        case .tracker: "Prayer Tracker"
        case .qibla: "Qibla"
        case .mosques: "Mosques"
        case .duas: "Duas"
        case .salah: "Learn Salah"
        case .translate: "Live Translate"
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
        case .search: "text.magnifyingglass"
        case .qaida: "character.book.closed.fill"
        case .nazra: "mic.fill"
        case .hifz: "brain.head.profile.fill"
        case .arabic: "character.bubble.fill"
        case .hadith: "text.book.closed.fill"
        case .courses: "books.vertical.fill"
        case .myCourses: "graduationcap.fill"
        case .prayer: "clock.fill"
        case .tracker: "checkmark.circle.fill"
        case .qibla: "location.north.line.fill"
        case .mosques: "building.columns.fill"
        case .duas: "hands.and.sparkles.fill"
        case .salah: "figure.stand"
        case .translate: "waveform"
        case .settings: "gearshape.fill"
        }
    }

    var tint: Color {
        switch self {
        case .today: .orange
        case .quran, .mushaf15: Palette.green
        case .flowing: Palette.gold
        case .mushaf16: Palette.goldDeep
        case .search: .gray
        case .qaida: Palette.goldDeep
        case .nazra: .red
        case .hifz: .purple
        case .arabic: .blue
        case .hadith: .brown
        case .courses: Palette.green
        case .myCourses: .indigo
        case .prayer: Palette.green
        case .tracker: .teal
        case .qibla: Palette.green
        case .mosques: .indigo
        case .duas: .teal
        case .salah: .orange
        case .translate: .pink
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
        case .translate: self = .translate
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
        .onChange(of: model.user?.role) { _, role in
            if section == .myCourses && role != "Student" { section = .courses }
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
        case .search: LibrarySearchView()
        case .qaida: QaidaView()
        case .nazra: NazraView()
        case .hifz: HifzView()
        case .arabic: ArabicBooksView()
        case .hadith: HadithCollectionsView()
        case .courses: CoursesView()
        case .myCourses: MyCoursesView()
        case .prayer: PadPrayerView()
        case .tracker: PrayerHistoryView()
        case .qibla: QiblaView()
        case .mosques: MosquesView()
        case .duas: DuasView()
        case .salah: SalahView()
        case .translate: TranslateView()
        case .settings: SettingsView(showsDone: false)
        }
    }
}

// MARK: - Sidebar

private struct PadSidebar: View {
    @Environment(AppModel.self) private var model
    @Binding var selection: PadSection?

    private var learn: [PadSection] {
        var items: [PadSection] = [.qaida, .nazra, .hifz, .arabic, .hadith, .courses]
        if model.user?.role == "Student" { items.append(.myCourses) }
        return items
    }

    var body: some View {
        List(selection: $selection) {
            Section {
                row(.today)
            }
            Section("Qur'an") {
                ForEach([PadSection.quran, .flowing, .mushaf15, .mushaf16, .search]) { row($0) }
            }
            Section("Learn") {
                ForEach(learn) { row($0) }
            }
            Section("Prayer") {
                ForEach([PadSection.prayer, .tracker, .qibla, .mosques, .duas, .salah]) { row($0) }
            }
            Section("Tools") {
                row(.translate)
            }
            Section {
                account
                    .tag(PadSection.settings)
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

    /// Settings, under the name of whoever is signed in.
    private var account: some View {
        Label {
            VStack(alignment: .leading, spacing: 1) {
                if let user = model.user {
                    Text("\(user.firstName) \(user.lastName)").lineLimit(1)
                    Text("Settings and account").font(.caption).foregroundStyle(Palette.muted)
                } else {
                    Text("Settings")
                    Text("Sign in is optional").font(.caption).foregroundStyle(Palette.muted)
                }
            }
        } icon: {
            if let user = model.user {
                Text(String(user.firstName.prefix(1)) + String(user.lastName.prefix(1)))
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .background(Palette.green.gradient, in: Circle())
            } else {
                IconTile(symbol: PadSection.settings.symbol, tint: PadSection.settings.tint, size: 28)
            }
        }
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

    private var flowingSubtitle: String {
        let surah = UserDefaults.standard.integer(forKey: "flowing.surah")
        let ayah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
        guard surah > 0, let chapter = chapters.first(where: { $0.id == surah }) else {
            return "Ayah by ayah, with translation"
        }
        return "Continue from \(chapter.nameSimple) \(surah):\(ayah)"
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                if query.isEmpty {
                    SectionTitle(title: "Read")
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 240), spacing: 14)], spacing: 14) {
                        NavigationLink { FlowingReaderView() } label: {
                            readCard(title: "Flowing Text", subtitle: flowingSubtitle, symbol: "text.alignright", tint: Palette.gold)
                        }
                        ForEach(MushafKind.allCases) { kind in
                            NavigationLink { MushafReaderView(kind: kind) } label: {
                                let saved = UserDefaults.standard.integer(forKey: kind.pageKey)
                                readCard(title: kind.title,
                                         subtitle: saved > 1 ? "Continue from page \(saved)" : kind.detail,
                                         symbol: kind == .fifteen ? "book.closed.fill" : "books.vertical.fill",
                                         tint: kind == .fifteen ? Palette.green : Palette.goldDeep)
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
                                Button("Try Again") { model.locate() }.buttonStyle(.bordered)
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
                        SectionTitle(title: "Prayer")
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                            tool("Qibla", "Face the Kaaba", "location.north.line.fill", Palette.green) { QiblaView() }
                            tool("Mosques", "Nearby, with directions", "building.columns.fill", .indigo) { MosquesView() }
                            tool("Duas", "Daily supplications", "hands.and.sparkles.fill", .teal) { DuasView() }
                            tool("Learn Salah", "Step by step", "figure.stand", .orange) { SalahView() }
                        }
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

    private func tool<Destination: View>(_ title: String, _ subtitle: String, _ symbol: String, _ tint: Color,
                                         @ViewBuilder destination: @escaping () -> Destination) -> some View {
        NavigationLink(destination: destination) {
            VStack(alignment: .leading, spacing: 10) {
                IconTile(symbol: symbol, tint: tint, size: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.headline).foregroundStyle(Palette.ink)
                    Text(subtitle).font(.caption).foregroundStyle(Palette.muted).lineLimit(1)
                }
            }
            .card(padding: 14, radius: 18)
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
