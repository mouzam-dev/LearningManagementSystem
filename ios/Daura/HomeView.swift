import SwiftUI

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
    enum Target { case qibla, duas, salah, recite, memorize, prayer }
    var target: Target
    var title: String
    var symbol: String
    var tint: Color
    var id: String { title }
}

struct HomeView: View {
    @Environment(AppModel.self) private var model
    @Binding var tab: AppTab
    /// Prayer times, opened from the card here or by a widget. On iPad they have a place in the sidebar.
    @Binding var showPrayer: Bool
    private var audio: MushafAudio { .shared }
    @AppStorage("today.layout") private var layout = TodayLayout()
    @AppStorage(PrayerCardSize.key) private var prayerSize = PrayerCardSize.big
    @State private var showCustomize = false
    @State private var showQaida = false
    @State private var showNazra = false
    @State private var showHifz = false
    @Environment(\.horizontalSizeClass) private var sizeClass
    private var isWide: Bool { sizeClass == .regular }

    /// Refreshed when the day changes, so the date and verse stay right if the app is left open.
    @State private var today = Date()
    @Environment(\.scenePhase) private var scenePhase

    /// The verse leads Today the first time it is opened each day, then goes back to its own place.
    @State private var verseLeads = VerseOpening.isFirstToday
    @State private var isNewOpening = true
    @State private var scroll = ScrollPosition(edge: .top)

    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    private var verse: Verse { dailyVerse(on: today) }

    private var widgets: [TodayWidget] {
        let visible = layout.visible(qaidaStarted: model.qaidaStarted, hasChildren: !ChildStore.shared.children.isEmpty, places: ChildStore.shared.places,
                                     arabicStarted: ArabicStore.isShown && ArabicStore.shared.progress.opened)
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

    private var shortcuts: [Shortcut] {
        let places = ChildStore.shared.places
        return Self.allShortcuts.filter { $0.target == .recite ? places.contains(.nazra) : $0.target == .memorize ? places.contains(.hifz) : true }
    }

    private static let allShortcuts: [Shortcut] = [
        Shortcut(target: .qibla, title: "Qibla", symbol: "location.north.line.fill", tint: Palette.green),
        Shortcut(target: .duas, title: "Duas", symbol: "hands.and.sparkles.fill", tint: .teal),
        Shortcut(target: .salah, title: "Salah", symbol: "figure.stand", tint: .orange),
        Shortcut(target: .recite, title: "Nazra", symbol: "mic.fill", tint: .red),
        Shortcut(target: .memorize, title: "Hifz", symbol: "brain.head.profile.fill", tint: .purple),
        Shortcut(target: .prayer, title: "Prayer", symbol: "clock.fill", tint: .indigo),
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: isWide ? 20 : 16) {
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
                        .padding(.horizontal, 18)
                        .padding(.vertical, 11)
                        .background(Palette.green.opacity(0.12), in: Capsule())
                }
                .buttonStyle(.plain)
                .foregroundStyle(Palette.green)
                .frame(maxWidth: .infinity)
                .padding(.top, 4)
            }
            .padding(.horizontal, isWide ? 28 : nil)
            .padding(.bottom, 24)
            // One column keeps to a phone-like width in the middle; two columns spread out to a limit.
            .frame(maxWidth: isWide ? (columns == 2 ? 1180 : 680) : nil)
            .frame(maxWidth: isWide ? .infinity : nil)
        }
        .scrollPosition($scroll)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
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
        // Names typed on lessons before there was a list of children become children here.
        .task { _ = QaidaLessonStore.shared }
        .navigationDestination(isPresented: Bindable(ReadingAgain.shared).isShown) { QuranResumeReader() }
        .navigationDestination(isPresented: $showQaida) { QaidaHomeView() }
        .navigationDestination(isPresented: $showNazra) { NazraView() }
        .navigationDestination(isPresented: $showHifz) { HifzView() }
        .navigationDestination(isPresented: $showPrayer) { PrayerTimesView() }
        // Also at the end of the screen; here it is seen without scrolling there.
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showCustomize = true } label: { Label("Customize Today", systemImage: "slider.horizontal.3") }
            }
        }
        .sheet(isPresented: $showCustomize) {
            TodayCustomizeSheet(layout: $layout, prayerSize: $prayerSize)
        }
    }

    /// One widget on Today. Each can be hidden or moved in Customize Today.
    @ViewBuilder
    private func widgetView(_ widget: TodayWidget) -> some View {
        switch widget {
        case .prayer:
            NextPrayerCard(onOpen: { showPrayer = true }, size: prayerSize)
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
                // Reading and listening each have a place of their own.
                QuranResumeCard()
                if audio.state != .idle {
                    NowPlayingCard().transition(.opacity)
                } else {
                    ListenCard().transition(.opacity)
                }
            }
        case .children:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Children")
                ChildrenCard { child, place in
                    ChildStore.shared.select(child.id)
                    guard place == .qaida else {
                        if place == .hifz { showHifz = true } else { showNazra = true }
                        return
                    }
                    let page = QaidaLessonStore.shared.track.page ?? 1
                    if model.qaidaPage != page { model.rememberQaida(page) }
                    showQaida = true
                }
            }
        case .qaida:
            NavigationLink { QaidaHomeView() } label: { qaidaCard }
                .buttonStyle(.plain)
        case .nazra:
            NavigationLink { NazraView(practising: true) } label: { PracticeCard(kind: .nazra) }
                .buttonStyle(.plain)
        case .hifz:
            NavigationLink { HifzView() } label: { PracticeCard(kind: .hifz) }
                .buttonStyle(.plain)
        case .arabic:
            NavigationLink { ArabicHomeView() } label: { arabicCard }
                .buttonStyle(.plain)
        case .shortcuts:
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(title: "Shortcuts")
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: columns == 1 && isWide && width >= 640 ? 8 : 4), spacing: 14) {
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

    /// The width of the screen beside the sidebar, to choose between one column and two on iPad.
    @State private var width: CGFloat = 0

    /// Two columns once each has room for the cards' text (Maghrib, a reciter's name) on one line.
    private var columns: Int { isWide && width >= 880 ? 2 : 1 }


    /// Roughly how tall each widget is, to keep two columns even.
    private func weight(_ widget: TodayWidget) -> Double {
        switch widget {
        case .prayer: prayerSize == .big ? 4.2 : prayerSize == .medium ? 3 : 1.6
        case .verse: 2.4
        case .tracker: 2.2
        case .quran: 1.8
        case .qaida, .nazra, .hifz, .arabic: 1.1
        case .children: 0.5 + 0.9 * Double(ChildStore.shared.children.count)
        case .shortcuts: 2.6
        }
    }

    /// On iPad, Today's widgets in their chosen order, each into the shorter column, like a masonry wall.
    /// Shortcuts is a half-width card of two rows there, so it stacks with the others.
    private var wideColumns: [[TodayWidget]] {
        var stacks: [[TodayWidget]] = Array(repeating: [], count: columns)
        var heights = Array(repeating: 0.0, count: columns)
        for widget in widgets {
            let shortest = heights.indices.min { heights[$0] < heights[$1] }!
            stacks[shortest].append(widget)
            heights[shortest] += weight(widget) + 0.4
        }
        return stacks
    }

    private var wideWidgets: some View {
        HStack(alignment: .top, spacing: 20) {
            ForEach(wideColumns.indices, id: \.self) { column in
                VStack(alignment: .leading, spacing: 20) {
                    ForEach(wideColumns[column]) { widget in
                        widgetView(widget)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .top)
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
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("Noorani Qaida").font(.headline).foregroundStyle(Palette.ink)
                    SupportTitle(section: .qaida)
                }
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

    private var arabicCard: some View {
        let progress = ArabicStore.shared.progress, place = progress.resume(in: ArabicCourse.units)
        return HStack(spacing: 14) {
            Text("ض")
                .arabicFont(size: 28, relativeTo: .title)
                .foregroundStyle(.indigo)
                .frame(width: 56, height: 56)
                .background(.indigo.opacity(0.13), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("Learn Arabic").font(.headline).foregroundStyle(Palette.ink)
                    SupportTitle(section: .arabic)
                }
                if let place {
                    Text(ArabicPlaceText.position(place) + (place.isTest ? " · Test" : "")).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                    if let unit = ArabicCourse.unit(place.unit) { ProgressView(value: progress.share([unit])).tint(.indigo) }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Chevron()
        }
        .card(padding: 14)
        .accessibilityElement(children: .combine)
        .accessibilityHint("Opens Learn Arabic")
    }

    private var verseCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            ArabicVerseText(verse.arabic, size: 28)
            // One translation only, in the supporting language.
            if language == .urdu {
                UrduText(verse.urdu, size: .text)
                    .foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.trailing)
                    .frame(maxWidth: .infinity, alignment: .trailing)
            } else {
                Text("“\(verse.english)”")
                    .font(.body)
                    .foregroundStyle(Palette.ink)
            }
            HStack {
                Badge(text: language == .urdu ? verse.urduReference : verse.reference, tint: Palette.goldDeep).urdu(language == .urdu)
                Spacer()
                ShareLink(item: language == .urdu ? "\(verse.arabic)\n\n\(verse.urdu)\n— \(verse.urduReference)" : "\(verse.arabic)\n\n“\(verse.english)”\n— \(verse.reference)") {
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
        case .duas: if Family.isChildDevice { DuasView() } else { LearnDuaView() }
        case .salah: SalahView()
        case .recite: NazraView()
        case .memorize: HifzView()
        case .prayer: PrayerTimesView()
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
                Text("in \(span.countdown(now))")
                    .font(.subheadline.weight(.semibold))
                    .monospacedDigit()
                    .contentTransition(.numericText(countsDown: true))
                    .accessibilityLabel("in \(span.spoken(now))")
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
            Text("in \(span.countdown(now))")
                .monospacedDigit()
                .contentTransition(.numericText(countsDown: true))
                .accessibilityLabel("in \(span.spoken(now))")
        }
        .font(.footnote.weight(.medium))
        .foregroundStyle(.white.opacity(0.8))

        if size == .big {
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

    /// The time left until the next prayer.
    func countdown(_ now: Date) -> String {
        let seconds = max(0, Int(to.date.timeIntervalSince(now)))
        return String(format: "%d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60)
    }

    /// The same, for VoiceOver.
    func spoken(_ now: Date) -> String {
        let minutes = max(0, Int(to.date.timeIntervalSince(now)) / 60)
        return "\(minutes / 60) hours \(minutes % 60) minutes"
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

    /// The surah read last by surah, or the mushaf read last page by page.
    @MainActor static var title: String {
        if let kind { return kind.title }
        guard isFlowing else { return "Read the Qur'an" }
        let surah = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
        return MushafModel.shared.text?.chapter(surah)?.name ?? "Surah \(surah)"
    }

    /// Where reading stopped, named as well as the loaded Qur'an text allows.
    @MainActor static var place: String {
        let defaults = UserDefaults.standard
        let model = MushafModel.shared
        if let kind {
            let page = max(1, defaults.integer(forKey: kind.pageKey))
            if let text = model.text, let layout = model.layouts[kind] {
                let verse = text.verseIndex(forWord: layout.firstWord(onPage: page))
                return "Page \(page) · \(text.reference(verse))"
            }
            return "Page \(page)"
        }
        if isFlowing {
            let surah = max(1, defaults.integer(forKey: "flowing.surah"))
            let ayah = max(1, defaults.integer(forKey: "flowing.ayah"))
            if let chapter = model.text?.chapter(surah) { return "\(chapter.meaning) · Ayah \(ayah)" }
            return "Surah \(surah) · Ayah \(ayah)"
        }
        return "By surah, or page by page in a mushaf"
    }

    /// The ayah to read on from: the one the microphone heard last or the user marked, if it is still there. Otherwise the ayah at the top of
    /// the page, or in a mushaf the first that begins on it.
    @MainActor static func verse(in text: MushafText, layout: MushafLayout? = nil) -> Int? {
        let defaults = UserDefaults.standard, heard = (ReadingAyah.kept ?? ReadingAyah.marked).flatMap { text.verseFirst.indices.contains($0) ? $0 : nil }
        // The app was closed in Reading Mode: it opens at that ayah, however far the page has moved since.
        if ReadingAyah.isOpen, let heard { return heard }
        if let kind {
            guard let layout else { return nil }
            let page = min(max(1, defaults.integer(forKey: kind.pageKey)), layout.pages)
            if let heard {
                let words = text.wordRange(heard)
                if (layout.page(forWord: words.lowerBound)...layout.page(forWord: words.upperBound - 1)).contains(page) { return heard }
            }
            let first = layout.firstWord(onPage: page), verse = text.verseIndex(forWord: first)
            let isNext = text.verseFirst[verse] < first && verse + 1 < text.verseFirst.count && layout.page(forWord: text.verseFirst[verse + 1]) == page
            return isNext ? verse + 1 : verse
        }
        guard isFlowing else { return nil }
        let top = text.verseIndex(surah: max(1, defaults.integer(forKey: "flowing.surah")), ayah: max(1, defaults.integer(forKey: "flowing.ayah")))
        // The word being read is some lines below the top.
        guard let top, let heard, heard >= top, heard - top <= 15, text.verseSurah[heard] == text.verseSurah[top] else { return top }
        return heard
    }

    /// Goes on with the recitation where it stopped, or from the reading place the first time.
    @MainActor static func listen() async {
        let model = MushafModel.shared
        await model.load(kind ?? .fifteen)
        guard let text = model.text else { return }
        var verse = 0
        if let place = ListeningPlace.now {
            verse = text.verseIndex(surah: place.surah, ayah: place.ayah) ?? 0
        } else if let kind, let layout = model.layouts[kind] {
            let page = max(1, UserDefaults.standard.integer(forKey: kind.pageKey))
            let first = layout.firstWord(onPage: page)
            verse = text.verseIndex(forWord: first)
            if text.verseFirst[verse] < first, verse + 1 < text.verseFirst.count { verse += 1 }
        } else {
            let surah = max(1, UserDefaults.standard.integer(forKey: "flowing.surah"))
            let ayah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
            verse = text.verseIndex(surah: surah, ayah: ayah) ?? 0
        }
        await MushafAudio.shared.play(fromVerse: verse, text: text)
    }
}

/// The reader used last, at the recitation.
private struct ListeningReader: View {
    let verse: (surah: Int, ayah: Int)?

    var body: some View {
        if let kind = QuranResume.kind {
            MushafReaderView(kind: kind, listeningTo: verse.flatMap { MushafModel.shared.text?.verseIndex(surah: $0.surah, ayah: $0.ayah) })
        } else if let verse {
            FlowingReaderView(startSurah: verse.surah, startAyah: verse.ayah, listening: true)
        } else {
            FlowingReaderView()
        }
    }
}

/// The reader opened last, at the place you stopped reading.
/// The reader used last, in Reading Mode. The first time, there is the page to look at.
private struct QuranResumeReader: View {
    @State private var kind = QuranResume.kind

    var body: some View {
        if let kind { MushafReaderView(kind: kind, reading: true) } else { FlowingReaderView(reading: QuranResume.isFlowing) }
    }
}

private struct QuranResumeCard: View {
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    @AppStorage("flowing.surah") private var surah = 1
    @AppStorage("flowing.ayah") private var saved = 1
    @AppStorage(ReadingAyah.key) private var heard = 0
    @AppStorage(ReadingAyah.markKey) private var marked = 0
    private var model: MushafModel { .shared }

    /// Where Reading Mode will begin.
    private var ayah: Int {
        _ = (saved, heard, marked)
        guard let text = model.text, let verse = QuranResume.verse(in: text) else { return saved }
        return text.verseAyah[verse]
    }

    private var kind: MushafKind? { QuranResume.kind }

    /// Where reading stopped, on one line: the surah and ayah, or the mushaf and page.
    private var title: String {
        if let kind { return "\(kind.title) · Page \(max(1, UserDefaults.standard.integer(forKey: kind.pageKey)))" }
        guard QuranResume.isFlowing else { return QuranResume.title }
        return urduTitle ?? "\(QuranResume.title) · Ayah \(max(1, ayah))"
    }

    /// The same in Urdu, when that is the supporting language and the line names a surah.
    private var urduTitle: String? {
        guard language == .urdu, kind == nil, QuranResume.isFlowing else { return nil }
        return model.text?.chapter(max(1, surah)).map { "\($0.urdu) · آیت \(max(1, ayah))" }
    }

    var body: some View {
        NavigationLink {
            QuranResumeReader()
        } label: {
            HStack(spacing: 14) {
                Image(systemName: "book.fill")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(Palette.gold)
                    .frame(width: 56, height: 56)
                    .background(Palette.gold.opacity(0.13), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text("Continue Reading").font(.caption.weight(.semibold)).foregroundStyle(Palette.gold)
                    Text(title).font(.headline).urdu(urduTitle != nil).foregroundStyle(Palette.ink).lineLimit(1)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Opens Reading Mode where you left off")
        .card(padding: 14)
        .task { await model.load(kind ?? .fifteen) }
    }
}

/// Where the recitation stopped, with a button to go on.
private struct ListenCard: View {
    @State private var starting = false
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    @AppStorage(ListeningPlace.surahKey) private var surah = 0
    @AppStorage(ListeningPlace.ayahKey) private var ayah = 1
    private var audio: MushafAudio { .shared }
    private var model: MushafModel { .shared }

    private var urduTitle: String? {
        guard language == .urdu, surah > 0 else { return nil }
        return model.text?.chapter(surah).map { "\($0.urdu) · آیت \(ayah)" }
    }
    private var title: String {
        guard surah > 0 else { return "Listen to the Qur'an" }
        return urduTitle ?? "\(model.text?.chapter(surah)?.name ?? "Surah \(surah)") · Ayah \(ayah)"
    }

    var body: some View {
        HStack(spacing: 14) {
            NavigationLink {
                ListeningReader(verse: surah > 0 ? (surah, ayah) : nil)
            } label: {
                HStack(spacing: 14) {
                    ReciterAvatar(reciter: audio.reciter, size: 56)
                    VStack(alignment: .leading, spacing: 4) {
                        if surah > 0 { Text("Continue Listening").font(.caption.weight(.semibold)).foregroundStyle(Palette.green) }
                        Text(title).font(.headline).urdu(urduTitle != nil).foregroundStyle(Palette.ink).lineLimit(1)
                        Label(audio.reciter.name, systemImage: "person.wave.2")
                            .font(.subheadline)
                            .foregroundStyle(Palette.muted)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Opens the Qur'an where the recitation stopped")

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
            .accessibilityLabel(surah > 0 ? "Continue listening" : "Listen")
        }
        .card(padding: 14)
    }

    private func listen() async {
        starting = true
        defer { starting = false }
        await QuranResume.listen()
    }
}

/// Shown while a recitation is playing or paused: what is playing, with play/pause.
private struct NowPlayingCard: View {
    @AppStorage(SupportLanguage.key) private var language = SupportLanguage.english
    private var audio: MushafAudio { .shared }
    private var model: MushafModel { .shared }

    private var verse: (surah: Int, ayah: Int)? {
        guard let word = audio.word, let text = model.text else { return nil }
        let verse = text.verseIndex(forWord: word)
        return (text.verseSurah[verse], text.verseAyah[verse])
    }

    private var reference: String {
        guard let word = audio.word, let text = model.text else { return "Starting…" }
        let verse = text.verseIndex(forWord: word)
        if language == .urdu { return "\(text.chapter(text.verseSurah[verse])?.urdu ?? "") · آیت \(text.verseAyah[verse])" }
        return "\(text.chapter(text.verseSurah[verse])?.name ?? "") · Ayah \(text.verseAyah[verse])"
    }

    var body: some View {
        HStack(spacing: 12) {
            NavigationLink {
                ListeningReader(verse: verse)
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
                        Text(reference).font(.headline).urdu(language == .urdu).foregroundStyle(Palette.ink).lineLimit(1)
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

// MARK: - Practice on Today

/// Nazra or Hifz on Today: the surah practised last and, for Hifz, how much of it is memorised.
private struct PracticeCard: View {
    enum Kind { case nazra, hifz }
    var kind: Kind
    private var model: MushafModel { .shared }

    private var tint: Color { kind == .nazra ? .red : .purple }
    private var surah: Int? { PracticeProgress.lastSurah }
    private var chapter: MushafChapter? { surah.flatMap { model.text?.chapter($0) } }
    private var surahName: String? { surah.map { chapter?.name ?? "Surah \($0)" } }

    var body: some View {
        HStack(spacing: 14) {
            Group {
                Image(systemName: kind == .nazra ? "mic.fill" : "brain.head.profile.fill")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(tint)
            }
            .frame(width: 56, height: 56)
            .background(tint.opacity(0.13), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(kind == .nazra ? "Nazra Quran" : "Practice Hifz").font(.headline).foregroundStyle(Palette.ink)
                    SupportTitle(section: kind == .nazra ? .nazra : .hifz)
                }
                Text(subtitle).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                if kind == .hifz, let surah, let chapter {
                    ProgressView(value: Double(PracticeProgress.memorised(surah: surah)), total: Double(max(1, chapter.ayahs)))
                        .tint(tint)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Chevron()
        }
        .card(padding: 14)
        .accessibilityElement(children: .combine)
        .accessibilityHint(kind == .nazra ? "Opens Nazra Quran" : "Opens Practice Hifz")
        .task { await model.load(.fifteen) }
    }

    private var subtitle: String {
        guard let surah, let surahName else {
            return kind == .nazra ? "Listen to a reciter, then recite" : "Recite a surah from memory"
        }
        switch kind {
        case .nazra:
            return "Continue \(surahName)"
        case .hifz:
            let done = PracticeProgress.memorised(surah: surah)
            if let chapter { return "\(surahName) · \(done) of \(chapter.ayahs) ayat" }
            return "\(surahName) · \(done) ayat"
        }
    }
}

// MARK: - Children on Today

/// Where each child is, in the Qaida or the Qur'an, and whether they have practised today.
private struct ChildrenCard: View {
    var open: (Child, Child.Stage) -> Void

    /// One row for each place a child learns in.
    private struct Row: Identifiable {
        let child: Child
        let place: Child.Stage
        var id: String { child.id.uuidString + place.rawValue }
    }

    var body: some View {
        let rows = ChildStore.shared.children.flatMap { child in child.places.map { Row(child: child, place: $0) } }
        VStack(spacing: 0) {
            ForEach(rows) { row in
                Button { open(row.child, row.place) } label: {
                    if let practice = row.place.practice { quranRow(row.child, practice) } else { qaidaRow(row.child) }
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens \(row.child.firstName)’s lessons")
                if row.id != rows.last?.id { Divider().padding(.leading, 58) }
            }
        }
        .card(padding: 14)
    }

    /// A child reading or memorising the Qur'an: today's lesson, and the ayat passed so far.
    private func quranRow(_ child: Child, _ practice: QuranPractice) -> some View {
        let store = QuranLessonStore.shared, progress = store.progress(practice, of: child.id)
        let plan: String = switch store.today(practice, for: child.id) {
        case .lesson(let lesson, _): "Today: \(lesson.title)"
        case .done(let lesson): "Done today · \(lesson.title)"
        case .free(let next): "Day off · next \(QaidaPlanDate.name(next.due))"
        case .nothing: "No lessons planned"
        }
        return HStack(spacing: 14) {
            ChildIcon(child: child, size: 44)
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(child.firstName).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                    Spacer(minLength: 4)
                    status(today: progress.week.last?.seconds ?? 0, streak: progress.streak)
                }
                Text(plan).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                Text("\(practice == .hifz ? "Practice Hifz" : "Nazra Quran") · \(progress.ayat) \(progress.ayat == 1 ? "ayah" : "ayat") \(practice == .hifz ? "memorised" : "passed")").font(.caption).foregroundStyle(Palette.muted)
            }
            Chevron()
        }
        .padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    private func qaidaRow(_ child: Child) -> some View {
        let progress = QaidaLessonStore.shared.progress(of: child)
        let done = progress.doneCount, total = QaidaBook.lessons.count
        let today = progress.week.last?.seconds ?? 0
        return HStack(spacing: 14) {
            ChildIcon(child: child, size: 44)
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(child.firstName).font(.headline).foregroundStyle(Palette.ink).lineLimit(1)
                    Spacer(minLength: 4)
                    status(today: today, streak: progress.streak)
                }
                Text(plan(child) ?? progress.current.map { "Lesson \($0.number) · \($0.english)" } ?? "Qaida complete!")
                    .font(.subheadline)
                    .foregroundStyle(Palette.muted)
                    .lineLimit(1)
                HStack(spacing: 10) {
                    ProgressView(value: Double(done), total: Double(total)).tint(Palette.green)
                    Text("\(done) of \(total)").font(.caption.monospacedDigit()).foregroundStyle(Palette.muted)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("\(done) of \(total) lessons completed")
            }
            Chevron()
        }
        .padding(.vertical, 10)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    /// Today's part of the child's plan, if there is one.
    private func plan(_ child: Child) -> String? {
        switch QaidaLessonStore.shared.today(for: child.id) {
        case .lesson(let lesson, _): lesson.unfinished.map { "Not finished: \($0.progress) · \(lesson.topic)" } ?? "Today: \(QaidaBook.describe(lesson.items)) · \(lesson.topic)"
        case .done(let lesson): "Done today · \(lesson.topic)"
        case .free(let next): "Day off · next \(QaidaPlanDate.name(next.due))"
        case .nothing: nil
        }
    }

    private func status(today: Double, streak: Int) -> some View {
        HStack(spacing: 8) {
            if streak > 1 {
                Label("\(streak)", systemImage: "flame.fill")
                    .foregroundStyle(.orange)
                    .accessibilityLabel("\(streak) days in a row")
            }
            if today > 0 {
                Label("\(max(1, Int((today / 60).rounded()))) min today", systemImage: "checkmark.circle.fill").foregroundStyle(Palette.green)
            } else {
                Text("Not yet today").foregroundStyle(Palette.muted)
            }
        }
        .labelStyle(TightLabelStyle())
        .font(.caption.weight(.semibold))
        .lineLimit(1)
    }
}

private struct TightLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 3) { configuration.icon; configuration.title }
    }
}

// MARK: - Customizable widgets

enum TodayWidget: String, CaseIterable, Identifiable {
    case prayer, tracker, quran, children, qaida, nazra, hifz, arabic, shortcuts, verse

    var id: String { rawValue }

    /// The place to learn in that this opens, if it is one.
    var place: Child.Stage? { self == .qaida ? .qaida : self == .nazra ? .nazra : self == .hifz ? .hifz : nil }

    var title: String {
        switch self {
        case .prayer: "Next Prayer"
        case .tracker: "Prayer Tracker"
        case .quran: "Qur'an"
        case .children: "Children"
        case .qaida: "Noorani Qaida"
        case .nazra: "Nazra Quran"
        case .hifz: "Practice Hifz"
        case .arabic: "Learn Arabic"
        case .shortcuts: "Shortcuts"
        case .verse: "Verse of the Day"
        }
    }

    var detail: String {
        switch self {
        case .prayer: "Hijri date, now and next prayer, and a timeline"
        case .tracker: "Tick off the five prayers and keep a streak"
        case .quran: "Now playing, and continue reading or listening"
        case .children: "Each child's lesson, progress and practice today. Shows once you've added a child in Settings."
        case .qaida: "Pick up your lesson. Shows once you've opened the Qaida."
        case .nazra: "Recite after a reciter, from the surah you practised last"
        case .hifz: "Recite from memory, with the ayat you've memorised"
        case .arabic: "Go on with your lesson. Shows once you've opened Learn Arabic."
        case .shortcuts: "Qibla, duas, Nazra, Hifz and more"
        case .verse: "A new ayah each day. Comes first when you open Today for the first time that day."
        }
    }

    var symbol: String {
        switch self {
        case .prayer: "clock.fill"
        case .tracker: "checkmark.circle.fill"
        case .quran: "book.fill"
        case .children: "figure.2.and.child.holdinghands"
        case .qaida: "character.book.closed.fill"
        case .nazra: "mic.fill"
        case .hifz: "brain.head.profile.fill"
        case .arabic: "character.bubble.fill"
        case .shortcuts: "square.grid.2x2.fill"
        case .verse: "quote.opening"
        }
    }

    var tint: Color {
        switch self {
        case .prayer: Palette.green
        case .tracker: .teal
        case .quran: Palette.green
        case .children: .pink
        case .qaida: Palette.goldDeep
        case .nazra: .red
        case .hifz: .purple
        case .arabic: .indigo
        case .shortcuts: .indigo
        case .verse: Palette.gold
        }
    }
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

    func visible(qaidaStarted: Bool, hasChildren: Bool, places: [Child.Stage], arabicStarted: Bool) -> [TodayWidget] {
        order.filter {
            !hidden.contains($0) && (qaidaStarted || $0 != .qaida) && (hasChildren || $0 != .children)
                && ($0.place.map(places.contains) ?? true) && (arabicStarted || $0 != .arabic)
        }
    }
}

/// Show, hide and reorder Today's widgets.
private struct TodayCustomizeSheet: View {
    @Binding var layout: TodayLayout
    @Binding var prayerSize: PrayerCardSize
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(layout.order) { widget in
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
        layout.order.move(fromOffsets: source, toOffset: destination)
    }
}
