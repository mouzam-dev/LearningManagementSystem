import AppIntents
import Foundation
import WidgetKit

/// Ticks a prayer, or unticks it, from the Salah tracker widget. Runs in the widget, without opening the app.
struct TogglePrayerIntent: AppIntent {
    static let title: LocalizedStringResource = "Mark Prayer as Prayed"
    static let description = IntentDescription("Ticks off a prayer in Daura's prayer tracker.")
    static let isDiscoverable = false

    @Parameter(title: "Prayer") var prayer: String
    @Parameter(title: "Day") var day: Date

    init() {}

    init(prayer: PrayerKind, day: Date) {
        self.prayer = prayer.rawValue
        self.day = day
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        guard let kind = PrayerKind(rawValue: prayer) else { return .result() }
        let log = PrayerLog.shared
        log.reload()
        log.toggle(kind, on: day)
        return .result()
    }
}

/// Plays or pauses the Qur'an from the widget. An audio intent, so iOS runs it in the app, where the player is.
struct PlayQuranIntent: AudioPlaybackIntent {
    static let title: LocalizedStringResource = "Play or Pause the Qur'an"
    static let description = IntentDescription("Plays the Qur'an from where you stopped reading, or pauses it.")
    static let isDiscoverable = false

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult {
        await QuranWidgetBridge.handler?()
        return .result()
    }
}

/// Set by the app at launch; the widget never runs the audio itself.
@MainActor
enum QuranWidgetBridge {
    static var handler: (@MainActor () async -> Void)?
}
