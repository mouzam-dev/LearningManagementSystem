import Foundation
import Observation
import WidgetKit

extension PrayerKind {
    /// The five daily prayers, without sunrise.
    static let daily: [PrayerKind] = [.fajr, .dhuhr, .asr, .maghrib, .isha]
}

/// Which prayers have been ticked off each day. Kept on this iPhone only, in the App Group so widgets can tick them too.
@Observable
final class PrayerLog {
    static let shared = PrayerLog()

    static let storageKey = "prayer.log"
    private static var key: String { storageKey }
    private static let excusedMark = "excused"

    /// "2026-12-20": ["fajr", "dhuhr"]. An excused day also holds "excused".
    private var days: [String: [String]]
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let calendar: Calendar

    init(defaults: UserDefaults = SharedStore.defaults, timeZone: TimeZone = .autoupdatingCurrent) {
        self.defaults = defaults
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        self.calendar = calendar
        days = defaults.dictionary(forKey: Self.key) as? [String: [String]] ?? [:]
    }

    // MARK: Ticking

    func isPrayed(_ kind: PrayerKind, on day: Date) -> Bool {
        days[dayKey(day)]?.contains(kind.rawValue) ?? false
    }

    func toggle(_ kind: PrayerKind, on day: Date) {
        toggleMark(kind.rawValue, on: day)
    }

    func count(on day: Date) -> Int {
        PrayerKind.daily.filter { isPrayed($0, on: day) }.count
    }

    func isComplete(_ day: Date) -> Bool { count(on: day) == PrayerKind.daily.count }

    /// An excused day keeps the streak going without adding to it.
    func isExcused(_ day: Date) -> Bool {
        days[dayKey(day)]?.contains(Self.excusedMark) ?? false
    }

    func toggleExcused(_ day: Date) {
        toggleMark(Self.excusedMark, on: day)
    }

    // MARK: Days

    /// The day whose prayers are being offered at `now`. It turns over at Fajr, not midnight, so Isha prayed
    /// late at night still belongs to the day before.
    func prayerDay(at now: Date, fajr: Date) -> Date {
        now < fajr ? self.day(before: now) : now
    }

    func day(before day: Date, by count: Int = 1) -> Date {
        calendar.date(byAdding: .day, value: -count, to: day) ?? day
    }

    /// Days in a row with all five prayed, up to `today`. Today only adds to it once complete, and never breaks it.
    func streak(today: Date) -> Int {
        var total = isComplete(today) && !isExcused(today) ? 1 : 0
        var day = day(before: today)
        while true {
            if isExcused(day) {
                // Keeps the streak, adds nothing.
            } else if isComplete(day) {
                total += 1
            } else {
                return total
            }
            day = self.day(before: day)
        }
    }

    // MARK: Storage

    /// Reads the log again, after a widget ticked a prayer while the app was in the background.
    func reload() {
        let saved = defaults.dictionary(forKey: Self.key) as? [String: [String]] ?? [:]
        if saved != days { days = saved }
    }

    private func toggleMark(_ mark: String, on day: Date) {
        let key = dayKey(day)
        var marks = days[key] ?? []
        if let index = marks.firstIndex(of: mark) { marks.remove(at: index) } else { marks.append(mark) }
        days[key] = marks.isEmpty ? nil : marks
        defaults.set(days, forKey: Self.key)
        WidgetCenter.shared.reloadAllTimelines()
    }

    private func dayKey(_ day: Date) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: day)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }
}
