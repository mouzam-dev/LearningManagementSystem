import Foundation

/// Data the app shares with its widgets, kept in the App Group so both can read it. Nothing leaves the device.
enum SharedStore {
    static let group = "group.com.mujassir.daura"

    /// The App Group's defaults, or the app's own if the group is missing (a build without the entitlement).
    static let defaults: UserDefaults = UserDefaults(suiteName: group) ?? .standard

    private static let snapshotKey = "widget.snapshot"

    static var snapshot: WidgetSnapshot? {
        guard let data = defaults.data(forKey: snapshotKey) else { return nil }
        return try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
    }

    /// Saves the snapshot. Returns false when nothing changed, so widgets are only reloaded when they need to be.
    @discardableResult
    static func save(_ snapshot: WidgetSnapshot) -> Bool {
        guard let data = try? JSONEncoder().encode(snapshot) else { return false }
        if defaults.data(forKey: snapshotKey) == data { return false }
        defaults.set(data, forKey: snapshotKey)
        return true
    }

    /// Moves data saved by version 1.0 into the App Group once, so the widgets see it.
    /// true when the app was never opened here before.
    @discardableResult static func migrate() -> Bool {
        let old = UserDefaults.standard
        guard defaults !== old, !defaults.bool(forKey: "shared.migrated") else { return false }
        for key in [PrayerLog.storageKey] where defaults.object(forKey: key) == nil {
            if let value = old.object(forKey: key) { defaults.set(value, forKey: key) }
        }
        defaults.set(true, forKey: "shared.migrated")
        return true
    }
}

/// What the widgets show that only the app can work out: the place, the Qur'an and lesson progress.
struct WidgetSnapshot: Codable, Equatable {
    struct Place: Codable, Equatable {
        var latitude: Double
        var longitude: Double
        var name: String
        var isEstimate: Bool
    }

    struct Quran: Codable, Equatable {
        enum State: String, Codable { case idle, loading, playing, paused }
        /// The reader opened last, such as "15-line Mushaf" or "Flowing Text".
        var reader: String
        /// Where reading stopped, such as "Al-Kahf 18:10" or "Page 293 · Al-Kahf 18:10".
        var place: String
        var reciter: String
        var state: State
        /// What is playing, while a recitation is on.
        var playing: String?
    }

    struct Learning: Codable, Equatable {
        var qaidaPage: Int
        var qaidaPages: Int
        var qaidaStarted: Bool
        /// The surah last practised in Nazra or Hifz.
        var surah: String?
        /// Ayat ticked as memorised across every surah.
        var memorised: Int
    }

    var place: Place
    var quran: Quran
    var learning: Learning
    /// The app's supporting language ("ur"); nil in a snapshot saved before widgets knew it.
    var language: String?
}

/// Links the widgets open. The app turns each into a tab or a sidebar section.
enum DauraLink: String {
    case today, prayer, tracker, quran, qaida, nazra, hifz, qibla, learn

    var url: URL { URL(string: "daura://\(rawValue)")! }

    init?(url: URL) {
        guard url.scheme == "daura", let host = url.host() else { return nil }
        self.init(rawValue: host)
    }
}

/// The direction of the Kaaba from a place, in degrees clockwise from true north.
enum Qibla {
    static func bearing(latitude: Double, longitude: Double) -> Double {
        let kaaba = (lat: 21.4225 * .pi / 180, lng: 39.8262 * .pi / 180)
        let lat = latitude * .pi / 180
        let dLng = kaaba.lng - longitude * .pi / 180
        let y = sin(dLng)
        let x = cos(lat) * tan(kaaba.lat) - sin(lat) * cos(dLng)
        let degrees = atan2(y, x) * 180 / .pi
        return (degrees + 360).truncatingRemainder(dividingBy: 360)
    }

    static func compass(_ degrees: Double) -> String {
        let points = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"]
        return points[Int((degrees + 22.5) / 45) % 8]
    }
}
