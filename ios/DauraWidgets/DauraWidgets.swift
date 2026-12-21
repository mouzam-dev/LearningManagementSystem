import SwiftUI
import WidgetKit

@main
struct DauraWidgets: WidgetBundle {
    var body: some Widget {
        PrayerTimesWidget()
        SalahTrackerWidget()
        QuranPlayerWidget()
        LearningWidget()
        VerseWidget()
        QiblaWidget()
    }
}

// MARK: - Timeline

/// Everything a widget shows at one moment. Worked out from the app's snapshot, the prayer log and the clock.
struct DauraEntry: TimelineEntry {
    var date: Date
    var snapshot: WidgetSnapshot?
    /// The prayer day being tracked: until Fajr, still yesterday.
    var prayerDay: Date
    var isLastNight: Bool
    /// The five daily prayers of the prayer day, with sunrise left out.
    var prayers: [PrayerMoment]
    var next: PrayerMoment?
    var prayed: Set<PrayerKind>
    var streak: Int
    var excused: Bool

    var count: Int { prayed.count }
    var place: WidgetSnapshot.Place? { snapshot?.place }
    var verse: Verse { dailyVerse(on: date) }

    func hasOpened(_ kind: PrayerKind) -> Bool {
        (prayers.first { $0.kind == kind }?.date ?? date) <= date
    }

    static func make(at now: Date, snapshot: WidgetSnapshot?, log: PrayerLog) -> DauraEntry {
        guard let place = snapshot?.place else {
            return DauraEntry(date: now, snapshot: nil, prayerDay: now, isLastNight: false, prayers: [], next: nil,
                              prayed: [], streak: 0, excused: false)
        }
        func times(_ day: Date) -> [PrayerMoment] {
            PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: day)
                .filter { $0.kind != .sunrise }
        }
        let today = times(now)
        let fajr = today.first { $0.kind == .fajr }?.date ?? now
        let day = log.prayerDay(at: now, fajr: fajr)
        let isLastNight = now < fajr
        let prayers = isLastNight ? times(day) : today
        return DauraEntry(
            date: now,
            snapshot: snapshot,
            prayerDay: day,
            isLastNight: isLastNight,
            prayers: prayers,
            next: PrayerCalculator.next(after: now, latitude: place.latitude, longitude: place.longitude),
            prayed: Set(PrayerKind.daily.filter { log.isPrayed($0, on: day) }),
            streak: log.streak(today: day),
            excused: log.isExcused(day)
        )
    }

    /// For the widget gallery and placeholders: a plausible afternoon in Lahore.
    static var preview: DauraEntry {
        let snapshot = WidgetSnapshot(
            place: .init(latitude: 31.55, longitude: 74.34, name: "Lahore", isEstimate: false),
            quran: .init(reader: "15-line Mushaf", place: "Page 293 · Al-Kahf 18:10", reciter: "Mishary Rashid Alafasy",
                         state: .idle, playing: nil),
            learning: .init(qaidaPage: 12, qaidaPages: 39, qaidaStarted: true, surah: "Al-Mulk", memorised: 86)
        )
        var entry = make(at: .now, snapshot: snapshot, log: PrayerLog(defaults: UserDefaults(suiteName: "preview") ?? .standard))
        entry.prayed = [.fajr, .dhuhr]
        entry.streak = 6
        return entry
    }
}

struct DauraProvider: TimelineProvider {
    func placeholder(in context: Context) -> DauraEntry { .preview }

    func getSnapshot(in context: Context, completion: @escaping (DauraEntry) -> Void) {
        let snapshot = SharedStore.snapshot
        completion(context.isPreview && snapshot == nil ? .preview : entry(at: .now, snapshot))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<DauraEntry>) -> Void) {
        let now = Date()
        let snapshot = SharedStore.snapshot
        // A new entry at every prayer time over the next day, and at midnight for the verse.
        var moments = [now]
        if let place = snapshot?.place {
            for offset in 0...1 {
                let day = Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now
                moments += PrayerCalculator.times(latitude: place.latitude, longitude: place.longitude, on: day)
                    .map(\.date).filter { $0 > now }
            }
        }
        let midnight = Calendar.current.startOfDay(for: now.addingTimeInterval(86_400))
        moments.append(midnight)
        let horizon = now.addingTimeInterval(86_400)
        let entries = Set(moments.filter { $0 <= horizon }).sorted().map { entry(at: $0, snapshot) }
        completion(Timeline(entries: entries, policy: .atEnd))
    }

    private func entry(at date: Date, _ snapshot: WidgetSnapshot?) -> DauraEntry {
        let log = PrayerLog.shared
        log.reload()
        return .make(at: date, snapshot: snapshot, log: log)
    }
}

// MARK: - Look

enum WidgetPalette {
    static let green = Color(UIColor { $0.userInterfaceStyle == .dark
        ? UIColor(red: 0.408, green: 0.741, blue: 0.518, alpha: 1)
        : UIColor(red: 0.122, green: 0.392, blue: 0.220, alpha: 1) })
    static let greenDeep = Color(red: 0.075, green: 0.235, blue: 0.161)
    static let gold = Color(UIColor { $0.userInterfaceStyle == .dark
        ? UIColor(red: 0.851, green: 0.682, blue: 0.333, alpha: 1)
        : UIColor(red: 0.635, green: 0.463, blue: 0.110, alpha: 1) })
    static let paper = Color(UIColor { $0.userInterfaceStyle == .dark
        ? UIColor(red: 0.11, green: 0.11, blue: 0.118, alpha: 1)
        : UIColor(red: 0.992, green: 0.984, blue: 0.965, alpha: 1) })
}

/// Shown until the app has been opened once and found where you are.
struct OpenAppPrompt: View {
    var symbol = "moon.stars.fill"
    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: symbol).font(.title2).foregroundStyle(WidgetPalette.green)
            Text("Open Daura to set up").font(.caption.weight(.medium)).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

extension View {
    func widgetCard() -> some View {
        containerBackground(for: .widget) { WidgetPalette.paper }
    }
}

extension Date {
    var shortTime: String { formatted(date: .omitted, time: .shortened) }
}
