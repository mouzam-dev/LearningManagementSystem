import Foundation
import WidgetKit

/// Keeps the widgets' snapshot up to date and answers the widgets' play button.
@MainActor
enum WidgetSync {
    private weak static var model: AppModel?

    /// Called once at launch, before any widget asks for anything.
    static func start(_ model: AppModel) {
        self.model = model
        QuranWidgetBridge.handler = {
            let audio = MushafAudio.shared
            if audio.state == .idle {
                await QuranResume.listen()
            } else {
                audio.togglePlayPause()
            }
            refresh()
        }
        refresh()
    }

    private static var lastVerse: Int?

    /// Refreshes the Qur'an widget when the recitation reaches a new ayah, not on every word.
    static func wordChanged(_ word: Int?) {
        let verse = word.flatMap { MushafModel.shared.text?.verseIndex(forWord: $0) }
        guard verse != lastVerse else { return }
        lastVerse = verse
        refresh()
    }

    /// Writes what the widgets show and reloads them if it changed.
    static func refresh() {
        guard let model else { return }
        let place = PrayerPlace.current(model)
        let snapshot = WidgetSnapshot(
            place: .init(latitude: place.latitude, longitude: place.longitude, name: place.name, isEstimate: place.isEstimate),
            quran: quran,
            learning: learning(model)
        )
        if SharedStore.save(snapshot) {
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    private static var quran: WidgetSnapshot.Quran {
        let audio = MushafAudio.shared
        let state: WidgetSnapshot.Quran.State = switch audio.state {
        case .idle: .idle
        case .loading: .loading
        case .playing: .playing
        case .paused: .paused
        }
        var playing: String?
        if state != .idle, let word = audio.word, let text = MushafModel.shared.text {
            let verse = text.verseIndex(forWord: word)
            playing = text.reference(verse)
        }
        return .init(reader: QuranResume.title, place: QuranResume.place, reciter: audio.reciter.name,
                     state: state, playing: playing)
    }

    private static func learning(_ model: AppModel) -> WidgetSnapshot.Learning {
        let surah = PracticeProgress.lastSurah.map { MushafModel.shared.text?.chapter($0)?.name ?? "Surah \($0)" }
        return .init(qaidaPage: model.qaidaPage, qaidaPages: 39, qaidaStarted: model.qaidaStarted,
                     surah: surah, memorised: PracticeProgress.memorisedTotal)
    }
}

/// Progress in Nazra and Hifz, read from what those screens save.
enum PracticeProgress {
    /// The surah practised last in Nazra or Hifz, if either has been used.
    static var lastSurah: Int? {
        let defaults = UserDefaults.standard
        guard defaults.object(forKey: "recite.lastSurah") != nil else { return nil }
        return max(1, defaults.integer(forKey: "recite.lastSurah"))
    }

    static func memorised(surah: Int) -> Int {
        (UserDefaults.standard.string(forKey: "hifz.ayat.\(surah)") ?? "").split(separator: ",").count
    }

    static var memorisedTotal: Int { (1...114).reduce(0) { $0 + memorised(surah: $1) } }
}
