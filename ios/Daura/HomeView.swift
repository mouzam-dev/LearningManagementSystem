import SwiftUI

struct Verse {
    var arabic: String
    var english: String
    var reference: String
}

let dailyVerses = [
    Verse(arabic: "فَٱذْكُرُونِىٓ أَذْكُرْكُمْ", english: "So remember Me; I will remember you.", reference: "Al-Baqarah 2:152"),
    Verse(arabic: "إِنَّ مَعَ ٱلْعُسْرِ يُسْرًا", english: "Indeed, with hardship comes ease.", reference: "Ash-Sharh 94:6"),
    Verse(arabic: "أَلَا بِذِكْرِ ٱللَّهِ تَطْمَئِنُّ ٱلْقُلُوبُ", english: "Truly, in the remembrance of Allah hearts find rest.", reference: "Ar-Ra'd 13:28"),
    Verse(arabic: "رَّبِّ زِدْنِى عِلْمًا", english: "My Lord, increase me in knowledge.", reference: "Ta-Ha 20:114"),
    Verse(arabic: "وَمَن يَتَوَكَّلْ عَلَى ٱللَّهِ فَهُوَ حَسْبُهُۥٓ", english: "Whoever puts their trust in Allah, He is enough for them.", reference: "At-Talaq 65:3"),
    Verse(arabic: "لَا يُكَلِّفُ ٱللَّهُ نَفْسًا إِلَّا وُسْعَهَا", english: "Allah does not burden a soul beyond what it can bear.", reference: "Al-Baqarah 2:286"),
    Verse(arabic: "لَا تَقْنَطُوا۟ مِن رَّحْمَةِ ٱللَّهِ", english: "Do not despair of the mercy of Allah.", reference: "Az-Zumar 39:53"),
]

/// The verse for the calendar day `date` falls on in `timeZone`, so it changes at local midnight.
func dailyVerse(on date: Date, timeZone: TimeZone = .current) -> Verse {
    let localSeconds = date.timeIntervalSince1970 + Double(timeZone.secondsFromGMT(for: date))
    return dailyVerses[Int(localSeconds / 86_400) % dailyVerses.count]
}

/// Remembers when Today was last opened, to tell the first opening of each day.
private enum VerseOpening {
    private static let key = "today.lastOpened"

    static var isFirstToday: Bool {
        guard let last = UserDefaults.standard.object(forKey: key) as? Date else { return true }
        return !Calendar.current.isDateInToday(last)
    }

    static func record() { UserDefaults.standard.set(Date(), forKey: key) }
}

/// One shortcut on the Today screen.
private struct Shortcut: Identifiable {
    enum Target { case qibla, duas, mosques, salah, recite, memorize, hadith, search }
    var target: Target
    var title: String
    var symbol: String
    var tint: Color
    var id: String { title }
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @Binding var tab: AppTab
    private var audio: MushafAudio { .shared }
    @AppStorage("today.layout") private var layout = TodayLayout()
    @AppStorage(PrayerCardSize.key) private var prayerSize = PrayerCardSize.big
    @State private var showCustomize = false
    @Environment(\.horizontalSizeClass) private var sizeClass
    private var isWide: Bool { sizeClass == .regular }

    /// Refreshed when the day changes, so the date and verse stay right if the app is left open.
    @State private var today = Date()
    @Environment(\.scenePhase) private var scenePhase

    /// The verse leads Today the first time it is opened each day, then goes back to its own place.
    @State private var verseLeads = VerseOpening.isFirstToday
    @State private var isNewOpening = true
    @State private var scroll = ScrollPosition(edge: .top)

    private var verse: Verse { dailyVerse(on: today) }

    private var widgets: [TodayWidget] {
        let visible = layout.visible(isStudent: model.user?.role == "Student", qaidaStarted: model.qaidaStarted)
        guard verseLeads, visible.contains(.verse) else { return visible }
        return [.verse] + visible.filter { $0 != .verse }
    }

    /// Counts an opening once Today is actually on screen, so opening the app on another tab doesn't use it up.
    private func noteOpening() {
        guard isNewOpening, scenePhase != .background, tab == .today else { return }
        isNewOpening = false
        verseLeads = VerseOpening.isFirstToday
        VerseOpening.record()
        if verseLeads { scroll.scrollTo(edge: .top) }
    }

    private let shortcuts: [Shortcut] = [
        Shortcut(target: .qibla, title: "Qibla", symbol: "location.north.line.fill", tint: Palette.green),
        Shortcut(target: .duas, title: "Duas", symbol: "hands.and.sparkles.fill", tint: .teal),
        Shortcut(target: .mosques, title: "Mosques", symbol: "building.columns.fill", tint: .indigo),
        Shortcut(target: .salah, title: "Salah", symbol: "figure.stand", tint: .orange),
        Shortcut(target: .recite, title: "Nazra", symbol: "mic.fill", tint: .red),
        Shortcut(target: .memorize, title: "Hifz", symbol: "brain.head.profile.fill", tint: .purple),
        Shortcut(target: .hadith, title: "Hadith", symbol: "text.book.closed.fill", tint: .brown),
        Shortcut(target: .search, title: "Search", symbol: "magnifyingglass", tint: .gray),
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(dateLine)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Palette.muted)
                    .padding(.top, -6)

                if isWide {
                    wideWidgets
                } else {
                    ForEach(widgets) { widget in
                        widgetView(widget)
                    }
                }

                Button { showCustomize = true } label: {
                    Label("Customize Today", systemImage: "slider.horizontal.3")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                .tint(Palette.green)
                .padding(.top, 8)
                .frame(maxWidth: isWide ? 360 : nil)
                .frame(maxWidth: isWide ? .infinity : nil)
            }
            .padding(.horizontal, isWide ? 28 : nil)
            .padding(.bottom, 24)
            .frame(maxWidth: isWide ? 1180 : nil)
            .frame(maxWidth: isWide ? .infinity : nil)
        }
        .scrollPosition($scroll)
        .animation(.snappy, value: audio.state == .idle)
        .dauraScreen(readable: false)
        .navigationTitle("Today")
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged).receive(on: RunLoop.main)) { _ in today = Date() }
        .onChange(of: scenePhase, initial: true) { _, phase in
            if phase == .active { today = Date() }
            if phase == .background { isNewOpening = true }
            noteOpening()
        }
        .onChange(of: tab) { noteOpening() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCustomize = true } label: { Image(systemName: "slider.horizontal.3") }
                    .accessibilityLabel("Customize Today")
            }
            ToolbarItem(placement: .topBarTrailing) { ProfileButton() }
        }
        .sheet(isPresented: $showCustomize) {
            TodayCustomizeSheet(layout: $layout, prayerSize: $prayerSize, isStudent: model.user?.role == "Student")
        }
    }

    /// One widget on Today. Each can be hidden or moved in Customize Today.
    @ViewBuilder
    private func widgetView(_ widget: TodayWidget) -> some View {
        switch widget {
        case .prayer:
            NextPrayerCard(onOpen: { tab = .prayer }, size: prayerSize)
                .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 26, style: .continuous))
                .contextMenu {
                    Picker("Size", selection: $prayerSize.animation(.snappy)) {
                        ForEach(PrayerCardSize.allCases) { Label($0.title, systemImage: $0.symbol).tag($0) }
                    }
                }
        case .tracker:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Prayer tracker")
                PrayerTrackerCard()
            }
        case .quran:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Qur'an")
                // One card: the player while a recitation is on, otherwise continue reading.
                if audio.state != .idle {
                    NowPlayingCard().transition(.opacity)
                } else {
                    QuranResumeCard().transition(.opacity)
                }
            }
        case .qaida:
            NavigationLink { QaidaView() } label: { qaidaCard }
                .buttonStyle(.plain)
        case .courses:
            NavigationLink { MyCoursesView() } label: {
                FeatureRow(title: "My courses", subtitle: "Pick up your lessons", symbol: "graduationcap.fill", tint: .blue)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .overlay(alignment: .trailing) { Chevron() }
                    .card(padding: 14)
            }
            .buttonStyle(.plain)
        case .shortcuts:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Shortcuts")
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: isWide ? 8 : 4), spacing: 14) {
                    ForEach(shortcuts) { shortcut in
                        NavigationLink { destination(shortcut.target) } label: {
                            VStack(spacing: 7) {
                                IconTile(symbol: shortcut.symbol, tint: shortcut.tint, size: 54)
                                Text(shortcut.title)
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(Palette.ink)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.8)
                            }
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(shortcut.title)
                    }
                }
                .card(padding: 16)
            }
        case .verse:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Verse of the day")
                verseCard
            }
        }
    }

    /// A row of Today on a wide iPad screen: one widget across the whole width, or two side by side.
    private struct WideRow: Identifiable {
        var widgets: [TodayWidget]
        var id: String { widgets.map(\.rawValue).joined(separator: "+") }
    }

    /// On iPad, Today's widgets in their chosen order, two to a row. Shortcuts take a row of their own.
    private var wideRows: [WideRow] {
        var rows: [WideRow] = []
        var pending: TodayWidget?
        for widget in widgets {
            if widget == .shortcuts {
                if let waiting = pending { rows.append(WideRow(widgets: [waiting])); pending = nil }
                rows.append(WideRow(widgets: [widget]))
            } else if let waiting = pending {
                rows.append(WideRow(widgets: [waiting, widget]))
                pending = nil
            } else {
                pending = widget
            }
        }
        if let waiting = pending { rows.append(WideRow(widgets: [waiting])) }
        return rows
    }

    private var wideWidgets: some View {
        ForEach(wideRows) { row in
            HStack(alignment: .top, spacing: 16) {
                ForEach(row.widgets) { widget in
                    widgetView(widget)
                        .frame(maxWidth: .infinity, alignment: .top)
                }
                // A lone widget keeps the width of a column, except Shortcuts, which runs across.
                if row.widgets.count == 1 && row.widgets[0] != .shortcuts {
                    Color.clear.frame(maxWidth: .infinity, maxHeight: 1)
                }
            }
        }
    }

    private var dateLine: String {
        let day = today.formatted(.dateTime.weekday(.wide).day().month(.wide))
        // The big prayer card shows the Hijri date itself.
        return layout.hidden.contains(.prayer) || prayerSize != .big ? "\(PrayerCalculator.hijri(today)) · \(day)" : day
    }

    private var qaidaCard: some View {
        HStack(spacing: 14) {
            Text("ب")
                .arabicFont(size: 32, relativeTo: .title)
                .foregroundStyle(Palette.goldDeep)
                .frame(width: 56, height: 56)
                .background(Palette.gold.opacity(0.15), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 6) {
                Text("Noorani Qaida").font(.headline).foregroundStyle(Palette.ink)
                Text(model.qaidaPage > 0 ? "Page \(model.qaidaPage) of 39" : "Start with the single letters")
                    .font(.subheadline)
                    .foregroundStyle(Palette.muted)
                ProgressView(value: Double(model.qaidaPage), total: 39)
                    .tint(Palette.gold)
            }
            Chevron()
        }
        .card(padding: 14)
        .accessibilityElement(children: .combine)
        .accessibilityHint("Opens the Qaida where you left off")
    }

    private var verseCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            ArabicVerseText(verse.arabic, size: 28)
            Text("“\(verse.english)”")
                .font(.body)
                .foregroundStyle(Palette.ink)
            HStack {
                Badge(text: verse.reference, tint: Palette.goldDeep)
                Spacer()
                ShareLink(item: "\(verse.arabic)\n\n“\(verse.english)”\n— \(verse.reference)") {
                    Image(systemName: "square.and.arrow.up")
                        .font(.body.weight(.medium))
                }
                .accessibilityLabel("Share verse")
            }
        }
        .card(padding: 18)
    }

    @ViewBuilder
    private func destination(_ target: Shortcut.Target) -> some View {
        switch target {
        case .qibla: QiblaView()
        case .duas: DuasView()
        case .mosques: MosquesView()
        case .salah: SalahView()
        case .recite: NazraView()
        case .memorize: HifzView()
        case .hadith: HadithCollectionsView()
        case .search: LibrarySearchView()
        }
    }
}

struct Chevron: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.footnote.weight(.semibold))
            .foregroundStyle(Color(uiColor: .tertiaryLabel))
            .accessibilityHidden(true)
    }
}

/// The next prayer with a live countdown and today's five times. Tapping it opens the Prayer tab.
struct NextPrayerCard: View {
    @Environment(AppModel.self) private var model
    var onOpen: (() -> Void)? = nil
    /// Whether to show today's five times under the timeline.
    var showsDay = true
    /// Small is the next prayer, its countdown and the timeline. Medium adds the current prayer.
    /// Big adds the Hijri date, the place and today's times.
    var size = PrayerCardSize.big

    var body: some View {
        if let onOpen {
            Button(action: onOpen) { card }
                .buttonStyle(.plain)
                .accessibilityHint("Opens prayer times")
        } else {
            card
        }
    }

    private var card: some View {
        HeroCard {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                let place = PrayerPlace.current(model)
                switch size {
                case .small: smallContent(now: context.date, place: place)
                case .medium, .big: content(now: context.date, place: place)
                }
            }
        }
    }

    private func smallContent(now: Date, place: PrayerPlace) -> some View {
        let span = PrayerSpan(now: now, place: place)
        return VStack(spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("NEXT")
                    .font(.caption2.weight(.bold))
                    .tracking(1)
                    .foregroundStyle(Palette.gold)
                Text(span.to.kind.title)
                    .font(.title3.weight(.bold))
                Text(span.to.date.formatted(date: .omitted, time: .shortened))
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white.opacity(0.85))
                Spacer(minLength: 4)
                Text("in \(countdown(from: now, to: span.to.date))")
                    .font(.subheadline.weight(.semibold))
                    .monospacedDigit()
                    .contentTransition(.numericText(countsDown: true))
                    .accessibilityLabel("in \(spoken(from: now, to: span.to.date))")
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .accessibilityElement(children: .combine)
            PrayerTimelineBar(progress: span.progress(now))
        }
    }

    @ViewBuilder
    private func content(now: Date, place: PrayerPlace) -> some View {
        let span = PrayerSpan(now: now, place: place)
        if size == .big {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(PrayerCalculator.hijri(now))
                        .font(.headline)
                    ArabicLabel(PrayerSpan.arabicHijri(now), size: 16, relativeTo: .subheadline)
                        .foregroundStyle(.white.opacity(0.75))
                        .environment(\.layoutDirection, .rightToLeft)
                }
                Spacer()
                Label(place.name, systemImage: place.isEstimate ? "clock" : "location.fill")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(.white.opacity(0.75))
                    .lineLimit(1)
                    .accessibilityLabel(place.isEstimate ? "Times for \(place.name), from your time zone" : "Times for \(place.name)")
            }
        }

        HStack(alignment: .bottom) {
            prayerEnd(label: "NOW", moment: span.from, alignment: .leading)
            Spacer()
            prayerEnd(label: "NEXT", moment: span.to, alignment: .trailing)
        }
        .padding(.top, size == .big ? 14 : 0)

        PrayerTimelineBar(progress: span.progress(now))
            .padding(.top, 6)

        HStack {
            Text("since \(span.from.date.formatted(date: .omitted, time: .shortened))")
            Spacer()
            Text("in \(countdown(from: now, to: span.to.date))")
                .monospacedDigit()
                .contentTransition(.numericText(countsDown: true))
                .accessibilityLabel("in \(spoken(from: now, to: span.to.date))")
        }
        .font(.footnote.weight(.medium))
        .foregroundStyle(.white.opacity(0.8))

        if showsDay, size == .big {
            let today = PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: now)
                .filter { $0.kind != .sunrise }
            HStack(spacing: 0) {
                ForEach(today) { prayer in
                    let isNext = prayer.kind == span.to.kind && Calendar.current.isDate(prayer.date, inSameDayAs: span.to.date)
                    VStack(spacing: 3) {
                        Text(prayer.kind.title)
                            .font(.caption2.weight(.semibold))
                        Text(prayer.date.formatted(.dateTime.hour(.defaultDigits(amPM: .omitted)).minute()))
                            .font(.caption.monospacedDigit())
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 7)
                    .background(isNext ? .white.opacity(0.2) : .clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .opacity(prayer.date < now && !isNext ? 0.6 : 1)
                }
            }
            .padding(.top, 10)
            .accessibilityElement(children: .combine)
        }
    }

    private func prayerEnd(label: String, moment: PrayerMoment, alignment: HorizontalAlignment) -> some View {
        VStack(alignment: alignment, spacing: 1) {
            Text(label)
                .font(.caption2.weight(.bold))
                .tracking(1)
                .foregroundStyle(Palette.gold)
            Text(moment.kind.title)
                .font(.title.weight(.bold))
            Text(moment.date.formatted(date: .omitted, time: .shortened))
                .font(.subheadline.weight(.medium))
                .foregroundStyle(.white.opacity(0.85))
        }
        .accessibilityElement(children: .combine)
    }

    private func countdown(from now: Date, to date: Date) -> String {
        let seconds = max(0, Int(date.timeIntervalSince(now)))
        return String(format: "%d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60)
    }

    private func spoken(from now: Date, to date: Date) -> String {
        let minutes = max(0, Int(date.timeIntervalSince(now)) / 60)
        return "\(minutes / 60) hours \(minutes % 60) minutes"
    }
}

/// The track from the current prayer to the next, filled up to now.
private struct PrayerTimelineBar: View {
    var progress: Double

    var body: some View {
        GeometryReader { geo in
            let x = geo.size.width * progress
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.18))
                Capsule()
                    .fill(LinearGradient(colors: [Palette.gold.opacity(0.7), Palette.gold], startPoint: .leading, endPoint: .trailing))
                    .frame(width: max(8, x))
                Circle()
                    .fill(.white)
                    .frame(width: 16, height: 16)
                    .shadow(color: Palette.gold.opacity(0.8), radius: 5)
                    .offset(x: min(max(0, x - 8), geo.size.width - 16))
            }
            .frame(height: 16)
            .frame(maxHeight: .infinity)
        }
        .frame(height: 20)
        .accessibilityElement()
        .accessibilityLabel("Time between prayers")
        .accessibilityValue("\(Int(progress * 100)) percent passed")
    }
}

/// The prayer time now in (Fajr, Sunrise, Dhuhr, Asr, Maghrib or Isha) and the one coming next.
struct PrayerSpan {
    var from: PrayerMoment
    var to: PrayerMoment

    init(now: Date, place: PrayerPlace) {
        let calendar = Calendar.current
        func day(_ offset: Int) -> [PrayerMoment] {
            let date = calendar.date(byAdding: .day, value: offset, to: now) ?? now
            return PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: date)
        }
        let moments = day(-1).suffix(1) + day(0) + day(1).prefix(1)
        let index = moments.lastIndex { $0.date <= now } ?? moments.startIndex
        let next = moments.index(after: index)
        from = moments[index]
        to = next < moments.endIndex ? moments[next] : moments[index]
    }

    func progress(_ now: Date) -> Double {
        let total = to.date.timeIntervalSince(from.date)
        guard total > 0 else { return 0 }
        return min(1, max(0, now.timeIntervalSince(from.date) / total))
    }

    static func arabicHijri(_ date: Date) -> String {
        let style = Date.FormatStyle(date: .long, time: .omitted, locale: Locale(identifier: "ar"),
                                     calendar: Calendar(identifier: .islamicUmmAlQura))
        return date.formatted(style)
    }
}

/// Where prayer times are worked out for: a saved location if there is one, otherwise the main city of the
/// phone's time zone, so the card never has to ask for location.
struct PrayerPlace {
    var latitude: Double
    var longitude: Double
    var name: String
    var isEstimate: Bool

    @MainActor static func current(_ model: AppModel) -> PrayerPlace {
        if let location = model.location {
            return PrayerPlace(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude,
                               name: model.placeName, isEstimate: false)
        }
        return fromTimeZone
    }

    private static let fromTimeZone: PrayerPlace = {
        let zone = TimeZone.current.identifier
        let city = zone.split(separator: "/").last.map { $0.replacingOccurrences(of: "_", with: " ") } ?? zone
        if let url = Bundle.main.url(forResource: "timezones", withExtension: "txt"),
           let text = try? String(contentsOf: url, encoding: .utf8) {
            for line in text.split(separator: "\n") {
                let parts = line.split(separator: " ")
                if parts.count == 3, parts[0] == zone, let lat = Double(parts[1]), let lng = Double(parts[2]) {
                    return PrayerPlace(latitude: lat, longitude: lng, name: city, isEstimate: true)
                }
            }
        }
        // Unknown zone: the time zone's own meridian, at Makkah's latitude.
        let offset = Double(TimeZone.current.secondsFromGMT()) / 3600
        return PrayerPlace(latitude: 21.42, longitude: offset * 15, name: city, isEstimate: true)
    }()
}

// MARK: - Qur'an on Today

/// Which Qur'an reader was used last, so Today can reopen it.
enum QuranResume {
    static let readerKey = "quran.lastReader"
    static let flowing = "flowing"

    static var kind: MushafKind? {
        MushafKind(rawValue: UserDefaults.standard.string(forKey: readerKey) ?? "")
    }

    static var isFlowing: Bool { UserDefaults.standard.string(forKey: readerKey) == flowing }
}

/// The reader opened last, at the place you stopped, with a button to listen from there.
private struct QuranResumeCard: View {
    @State private var starting = false
    private var audio: MushafAudio { .shared }
    private var model: MushafModel { .shared }

    private var kind: MushafKind? { QuranResume.kind }

    private var title: String {
        if let kind { return kind.title }
        return QuranResume.isFlowing ? "Flowing Text" : "Read the Qur'an"
    }

    private var subtitle: String {
        let defaults = UserDefaults.standard
        if let kind {
            let page = max(1, defaults.integer(forKey: kind.pageKey))
            if let text = model.text, let layout = model.layouts[kind] {
                let verse = text.verseIndex(forWord: layout.firstWord(onPage: page))
                return "Page \(page) · \(text.reference(verse))"
            }
            return "Page \(page)"
        }
        if QuranResume.isFlowing {
            let surah = max(1, defaults.integer(forKey: "flowing.surah"))
            let ayah = max(1, defaults.integer(forKey: "flowing.ayah"))
            return "\(model.text?.chapter(surah)?.name ?? "Surah \(surah)") \(surah):\(ayah)"
        }
        return "Flowing text or the 15- and 16-line mushaf"
    }

    var body: some View {
        HStack(spacing: 14) {
            NavigationLink {
                if let kind { MushafReaderView(kind: kind) } else { FlowingReaderView() }
            } label: {
                HStack(spacing: 14) {
                    Image(systemName: kind == nil ? "text.alignright" : "book.closed.fill")
                        .font(.system(size: 24, weight: .semibold))
                        .foregroundStyle(Palette.green)
                        .frame(width: 56, height: 56)
                        .background(Palette.green.opacity(0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(title).font(.headline).foregroundStyle(Palette.ink)
                        Text(subtitle).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens the Qur'an where you left off")

            if audio.state == .idle {
                Button { Task { await listen() } } label: {
                    ZStack {
                        if starting {
                            ProgressView().tint(.white)
                        } else {
                            Image(systemName: "play.fill").font(.body.weight(.semibold)).foregroundStyle(.white)
                        }
                    }
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(Palette.green))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Listen from here")
            }
        }
        .card(padding: 14)
        .task { await model.load(kind ?? .fifteen) }
    }

    /// Starts the chosen reciter from the place reading stopped.
    private func listen() async {
        starting = true
        defer { starting = false }
        await model.load(kind ?? .fifteen)
        guard let text = model.text else { return }
        var verse = 0
        if let kind, let layout = model.layouts[kind] {
            let page = max(1, UserDefaults.standard.integer(forKey: kind.pageKey))
            let first = layout.firstWord(onPage: page)
            verse = text.verseIndex(forWord: first)
            if text.verseFirst[verse] < first, verse + 1 < text.verseFirst.count { verse += 1 }
        } else {
            let surah = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
            let ayah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
            verse = text.verseIndex(surah: surah, ayah: ayah) ?? 0
        }
        await audio.play(fromVerse: verse, text: text)
    }
}

/// Shown while a recitation is playing or paused: what is playing, with play/pause.
private struct NowPlayingCard: View {
    private var audio: MushafAudio { .shared }
    private var model: MushafModel { .shared }

    private var reference: String {
        guard let word = audio.word, let text = model.text else { return "Starting…" }
        let verse = text.verseIndex(forWord: word)
        return "\(text.chapter(text.verseSurah[verse])?.name ?? "") · Ayah \(text.verseAyah[verse])"
    }

    var body: some View {
        HStack(spacing: 12) {
            NavigationLink {
                if let kind = QuranResume.kind { MushafReaderView(kind: kind) } else { FlowingReaderView() }
            } label: {
                HStack(spacing: 12) {
                    ReciterAvatar(reciter: audio.reciter, size: 52)
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 5) {
                            Image(systemName: "waveform")
                                .symbolEffect(.variableColor.iterative, options: .repeating, isActive: audio.state == .playing)
                            Text(audio.state == .paused ? "Paused" : "Now Playing")
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Palette.green)
                        Text(reference).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                        HStack(spacing: 4) {
                            Image(systemName: audio.playingOffline ? "iphone" : "wifi").font(.caption2)
                            Text(audio.reciter.name).font(.subheadline).lineLimit(1)
                        }
                        .foregroundStyle(Palette.muted)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens the Qur'an at the recitation")

            Button { audio.togglePlayPause() } label: {
                ZStack {
                    if audio.state == .loading {
                        ProgressView().tint(.white)
                    } else {
                        Image(systemName: audio.state == .playing ? "pause.fill" : "play.fill")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(.white)
                            .contentTransition(.symbolEffect(.replace))
                    }
                }
                .frame(width: 44, height: 44)
                .background(Circle().fill(Palette.green))
            }
            .accessibilityLabel(audio.state == .playing ? "Pause" : "Play")
            .buttonStyle(.plain)
        }
        .card(padding: 14)
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(Palette.green.opacity(0.35), lineWidth: 1)
        )
        .sensoryFeedback(.selection, trigger: audio.state == .playing)
    }
}

// MARK: - Customizable widgets

enum TodayWidget: String, CaseIterable, Identifiable {
    case prayer, tracker, quran, qaida, courses, shortcuts, verse

    var id: String { rawValue }

    var title: String {
        switch self {
        case .prayer: "Next Prayer"
        case .tracker: "Prayer Tracker"
        case .quran: "Qur'an"
        case .qaida: "Noorani Qaida"
        case .courses: "My Courses"
        case .shortcuts: "Shortcuts"
        case .verse: "Verse of the Day"
        }
    }

    var detail: String {
        switch self {
        case .prayer: "Hijri date, now and next prayer, and a timeline"
        case .tracker: "Tick off the five prayers and keep a streak"
        case .quran: "Now playing, and continue reading or listening"
        case .qaida: "Pick up your lesson. Shows once you've opened the Qaida."
        case .courses: "Your school courses"
        case .shortcuts: "Qibla, duas, mosques and more"
        case .verse: "A new ayah each day. Comes first when you open Today for the first time that day."
        }
    }

    var symbol: String {
        switch self {
        case .prayer: "clock.fill"
        case .tracker: "checkmark.circle.fill"
        case .quran: "book.fill"
        case .qaida: "character.book.closed.fill"
        case .courses: "graduationcap.fill"
        case .shortcuts: "square.grid.2x2.fill"
        case .verse: "quote.opening"
        }
    }

    var tint: Color {
        switch self {
        case .prayer: Palette.green
        case .tracker: .teal
        case .quran: Palette.green
        case .qaida: Palette.goldDeep
        case .courses: .blue
        case .shortcuts: .indigo
        case .verse: Palette.gold
        }
    }

    /// My Courses only applies to signed-in students.
    func applies(isStudent: Bool) -> Bool { self != .courses || isStudent }
}

/// How much the prayer card on Today shows.
enum PrayerCardSize: String, CaseIterable, Identifiable {
    case small, medium, big

    static let key = "today.prayerSize"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .small: "Small"
        case .medium: "Medium"
        case .big: "Big"
        }
    }

    var symbol: String {
        switch self {
        case .small: "rectangle.compress.vertical"
        case .medium: "rectangle"
        case .big: "rectangle.expand.vertical"
        }
    }
}

/// The order of Today's widgets and which are hidden, saved as text in AppStorage.
struct TodayLayout: RawRepresentable, Equatable {
    var order: [TodayWidget]
    var hidden: Set<TodayWidget>

    init(order: [TodayWidget] = TodayWidget.allCases, hidden: Set<TodayWidget> = []) {
        self.order = order
        self.hidden = hidden
    }

    /// "prayer,quran,-qaida,…": a leading "-" marks a hidden widget. A widget added in a later version
    /// goes after the one it follows by default.
    init?(rawValue: String) {
        var order: [TodayWidget] = []
        var hidden: Set<TodayWidget> = []
        for part in rawValue.split(separator: ",") {
            let off = part.hasPrefix("-")
            guard let widget = TodayWidget(rawValue: String(off ? part.dropFirst() : part)), !order.contains(widget) else { continue }
            order.append(widget)
            if off { hidden.insert(widget) }
        }
        var previous: TodayWidget?
        for widget in TodayWidget.allCases {
            if !order.contains(widget) {
                let index = previous.flatMap { order.firstIndex(of: $0) }.map { $0 + 1 } ?? 0
                order.insert(widget, at: index)
            }
            previous = widget
        }
        self.init(order: order, hidden: hidden)
    }

    var rawValue: String {
        order.map { hidden.contains($0) ? "-\($0.rawValue)" : $0.rawValue }.joined(separator: ",")
    }

    func visible(isStudent: Bool, qaidaStarted: Bool) -> [TodayWidget] {
        order.filter { !hidden.contains($0) && $0.applies(isStudent: isStudent) && (qaidaStarted || $0 != .qaida) }
    }
}

/// Show, hide and reorder Today's widgets.
private struct TodayCustomizeSheet: View {
    @Binding var layout: TodayLayout
    @Binding var prayerSize: PrayerCardSize
    let isStudent: Bool
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(layout.order.filter { $0.applies(isStudent: isStudent) }) { widget in
                        HStack(spacing: 14) {
                            IconTile(symbol: widget.symbol, tint: widget.tint, size: 34)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(widget.title).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                                Text(widget.detail).font(.footnote).foregroundStyle(Palette.muted)
                                if widget == .prayer, !layout.hidden.contains(.prayer) {
                                    Picker("Next Prayer size", selection: $prayerSize) {
                                        ForEach(PrayerCardSize.allCases) { Text($0.title).tag($0) }
                                    }
                                    .pickerStyle(.segmented)
                                    .padding(.top, 6)
                                }
                            }
                            Spacer(minLength: 4)
                            Toggle(widget.title, isOn: Binding(
                                get: { !layout.hidden.contains(widget) },
                                set: { show in
                                    if show { layout.hidden.remove(widget) } else { layout.hidden.insert(widget) }
                                }
                            ))
                            .labelsHidden()
                            .tint(Palette.green)
                        }
                        .padding(.vertical, 2)
                    }
                    .onMove(perform: move)
                } footer: {
                    Text("Drag to reorder. Turn a widget off to hide it from Today.")
                }
                Section {
                    Button("Reset to Default") {
                        withAnimation {
                            layout = TodayLayout()
                            prayerSize = .big
                        }
                    }
                    .disabled(layout == TodayLayout() && prayerSize == .big)
                }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle("Customize Today")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .sensoryFeedback(.selection, trigger: layout)
            .sensoryFeedback(.selection, trigger: prayerSize)
        }
    }

    private func move(from source: IndexSet, to destination: Int) {
        // Move within the widgets shown here, then keep any that don't apply (My Courses) at the end.
        var shown = layout.order.filter { $0.applies(isStudent: isStudent) }
        shown.move(fromOffsets: source, toOffset: destination)
        layout.order = shown + layout.order.filter { !$0.applies(isStudent: isStudent) }
    }
}
