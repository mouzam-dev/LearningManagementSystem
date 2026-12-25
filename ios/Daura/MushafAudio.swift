import AVFoundation
import MediaPlayer
import Speech
import SwiftUI
import UIKit

// Listening and reciting along in the mushaf.
// Playback streams a reciter's surah from Quran.com's audio CDN, or MP3Quran.net's, together with the time of every word,
// so the page highlights each word as it is recited and turns by itself.
// Reciting along listens to the user through Apple's speech recognition and moves the highlight
// to the words they have said.

struct MushafReciter: Identifiable, Hashable {
    let id: Int
    let name: String
    let arabic: String
    let style: String
    /// Photo path on Quran.com's image server, loaded only when the picker is shown, or of a file that comes with the app. Empty: none.
    let photo: String

    var photoURL: URL? {
        if photo.isEmpty { return nil }
        if photo.hasPrefix("reciter-times/") { return Bundle.main.url(forResource: photo, withExtension: nil) }
        return URL(string: "https://static.qurancdn.com/images/reciters/\(photo)")
    }

    static let all: [MushafReciter] = [
        .init(id: 7, name: "Mishary Rashid Alafasy", arabic: "مشاري راشد العفاسي", style: "Murattal", photo: "6/mishary-rashid-alafasy-profile.jpeg"),
        .init(id: 2, name: "AbdulBaset AbdulSamad", arabic: "عبد الباسط عبد الصمد", style: "Murattal", photo: "1/abdelbasset-profile.jpeg"),
        .init(id: 1, name: "AbdulBaset AbdulSamad", arabic: "عبد الباسط عبد الصمد", style: "Mujawwad", photo: "1/abdelbasset-profile.jpeg"),
        .init(id: 3, name: "Abdur-Rahman as-Sudais", arabic: "عبد الرحمن السديس", style: "Murattal", photo: "2/abdul-rahman-al-sudais-profile.jpeg"),
        .init(id: 10, name: "Sa'ud ash-Shuraim", arabic: "سعود الشريم", style: "Murattal", photo: "8/saoud-shuraim-profile.jpeg"),
        .init(id: 6, name: "Mahmoud Khalil Al-Husary", arabic: "محمود خليل الحصري", style: "Murattal", photo: "5/mahmoud-khalil-al-hussary-profile.png"),
        .init(id: 12, name: "Mahmoud Khalil Al-Husary", arabic: "محمود خليل الحصري", style: "Muallim", photo: "5/mahmoud-khalil-al-hussary-profile.png"),
        .init(id: 9, name: "Mohamed Siddiq al-Minshawi", arabic: "محمد صديق المنشاوي", style: "Murattal", photo: "7/mohamed-siddiq-el-minshawi-profile.jpeg"),
        .init(id: 4, name: "Abu Bakr al-Shatri", arabic: "أبو بكر الشاطري", style: "Murattal", photo: "3/abu-bakr-al-shatri-pofile.jpeg"),
        .init(id: 5, name: "Hani ar-Rifai", arabic: "هاني الرفاعي", style: "Murattal", photo: "4/hani-ar-rifai-profile.jpeg"),
        .init(id: 97, name: "Yasser Ad-Dussary", arabic: "ياسر الدوسري", style: "Murattal", photo: "20/yasser-profile.png"),
        .init(id: 161, name: "Khalifah Al-Tunaiji", arabic: "خليفة الطنيجي", style: "Murattal", photo: "11/khalifa-al-tunaiji-profile.jpeg"),
        // From MP3Quran.net, with numbers of our own: Quran.com has no word times for them (see RecitationTimes).
        .init(id: 901, name: "Muhammad Ayyub", arabic: "محمد أيوب", style: "Murattal", photo: "reciter-times/901/photo.png"),
        .init(id: 902, name: "Ali Al-Hudhaify", arabic: "علي الحذيفي", style: "Murattal", photo: "reciter-times/902/photo.jpg"),
    ]
    /// Said under the lists of reciters.
    static let sources = "Recitations, timings and photos from Quran.com. Muhammad Ayyub and Ali Al-Hudhaify from MP3Quran.net."

    static func find(_ id: Int) -> MushafReciter { all.first { $0.id == id } ?? all[0] }
}

/// When a reciter says each word of a surah, as Quran.com's service answers. For a few it comes with the app, in the
/// same form (Resources/reciter-times, made by tools/reciter_times.py).
enum RecitationTimes {
    private static func bundled(_ reciter: Int, _ name: String) -> Data? {
        Bundle.main.url(forResource: name, withExtension: "json", subdirectory: "reciter-times/\(reciter)").flatMap { try? Data(contentsOf: $0) }
    }

    static func load(_ reciter: Int, _ surah: Int) async throws -> Data {
        if let data = bundled(reciter, "\(surah)") { return data }
        let url = URL(string: "https://api.qurancdn.com/api/qdc/audio/reciters/\(reciter)/audio_files?chapter=\(surah)&segments=true")!
        return try await URLSession.shared.data(for: URLRequest(url: url, timeoutInterval: 20)).0
    }

    /// The bytes of each surah's recording, for a reciter whose times come with the app.
    static func sizes(_ reciter: Int) -> [Int: Int]? {
        guard let data = bundled(reciter, "sizes"), let list = try? JSONDecoder().decode([Int].self, from: data) else { return nil }
        return Dictionary(uniqueKeysWithValues: list.enumerated().map { ($0 + 1, $1) })
    }
}

/// A reciter's round photo, with their initials while it loads or when offline.
struct ReciterAvatar: View {
    let reciter: MushafReciter
    var size: CGFloat

    var body: some View {
        AsyncImage(url: reciter.photoURL, transaction: Transaction(animation: .easeOut(duration: 0.2))) { phase in
            if let image = phase.image {
                image.resizable().scaledToFill()
            } else {
                ZStack {
                    Palette.green.opacity(0.15)
                    Text(reciter.name.split(separator: " ").prefix(2).compactMap(\.first).map(String.init).joined())
                        .font(.system(size: size * 0.34, weight: .semibold))
                        .foregroundStyle(Palette.green)
                }
            }
        }
        .id(reciter.photo) // without a photo, the one of the reciter before would stay
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(Palette.gold.opacity(0.5), lineWidth: 1))
        .accessibilityHidden(true)
    }
}

/// Every reciter in a list with photo, Arabic and English name, and style.
struct ReciterPickerSheet: View {
    @Binding var selection: Int
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                if Device.isPad {
                    ReciterGrid(selection: $selection) { dismiss() }
                } else {
                    list
                }
            }
            .navigationTitle("Reciter")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
        .pickerPresentation()
    }

    private var list: some View {
            List {
                Section {
                    ForEach(MushafReciter.all) { reciter in
                        row(reciter)
                    }
                } footer: {
                    Text(MushafReciter.sources)
                }
            }
            .listStyle(.insetGrouped)
            .dauraScreen()
    }

    private func row(_ reciter: MushafReciter) -> some View {
        let selected = reciter.id == selection
        return Button {
            selection = reciter.id
            dismiss()
        } label: {
            HStack(spacing: 14) {
                ReciterAvatar(reciter: reciter, size: 50)
                VStack(alignment: .leading, spacing: 3) {
                    Text(reciter.name)
                        .font(.body.weight(.medium))
                        .foregroundStyle(Palette.ink)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(reciter.arabic)
                            .arabicFont(size: 15, relativeTo: .subheadline)
                            .foregroundStyle(Palette.green)
                            .lineLimit(1)
                        Text(reciter.style)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(reciter.style == "Murattal" ? Palette.muted : Palette.goldDeep)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(Palette.gold.opacity(reciter.style == "Murattal" ? 0.1 : 0.22)))
                    }
                }
                Spacer(minLength: 4)
                if selected {
                    Image(systemName: "checkmark")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Palette.green)
                }
            }
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(reciter.name), \(reciter.style)")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// The ayah the recitation was last at. The place where somebody reads is another one.
@MainActor enum ListeningPlace {
    static let surahKey = "listen.surah", ayahKey = "listen.ayah"
    private static var kept: Int?

    /// Nil until something was played.
    static var now: (surah: Int, ayah: Int)? {
        let defaults = UserDefaults.standard
        let surah = defaults.integer(forKey: surahKey)
        return surah > 0 ? (surah, max(1, defaults.integer(forKey: ayahKey))) : nil
    }

    static func save(_ verse: Int, text: MushafText) {
        guard verse != kept else { return }
        kept = verse
        UserDefaults.standard.set(text.verseSurah[verse], forKey: surahKey)
        UserDefaults.standard.set(text.verseAyah[verse], forKey: ayahKey)
    }
}

@Observable @MainActor
final class MushafAudio {
    static let shared = MushafAudio()

    enum State { case idle, loading, playing, paused }

    var state: State = .idle {
        didSet { if state != oldValue { WidgetSync.refresh() } }
    }
    /// The word being recited, as a mushaf word id.
    var word: Int? {
        didSet {
            guard word != oldValue else { return }
            WidgetSync.wordChanged(word)
            // A lesson, or a part asked for in practice, is not where somebody was listening.
            if let word, let text, lesson == nil, last == nil { ListeningPlace.save(text.verseIndex(forWord: word), text: text) }
        }
    }
    var error: String?
    /// True while playing a surah saved on the iPhone, false while streaming.
    var playingOffline = false
    var reciterID: Int = UserDefaults.standard.object(forKey: "mushaf.reciter") as? Int ?? 7 {
        didSet { UserDefaults.standard.set(reciterID, forKey: "mushaf.reciter") }
    }

    var reciter: MushafReciter { .find(reciterID) }

    /// One ayah by itself, for a student. Called when it has been recited, not when it is stopped.
    @ObservationIgnored private var lesson: (@MainActor () -> Void)?
    /// How fast a lesson is recited, at the same pitch: 1 is the reciter's own speed.
    var speed: Float = 1 {
        didSet {
            guard lesson != nil, let player else { return }
            player.defaultRate = speed
            if state == .playing { player.rate = speed }
        }
    }

    /// Whose translation is read after each ayah; 0 for Arabic only.
    private(set) var voiceID: Int = UserDefaults.standard.integer(forKey: "mushaf.translationVoice")
    var voice: TranslationVoice? { .find(voiceID) }
    /// The written translation shown over the mushaf while listening; 0 for none.
    private(set) var translationID: Int = UserDefaults.standard.object(forKey: "mushaf.translation") as? Int
        ?? TranslationVoice.find(UserDefaults.standard.integer(forKey: "mushaf.translationVoice"))?.textID ?? 0
    var translation: QuranTranslation? { .find(translationID) }
    /// True while the translation is being read.
    private(set) var translating = false

    private struct Segment { let word: Int; let from: Double; let to: Double }
    private struct VerseTiming { let verse: Int; let from: Double; let to: Double; let segments: [Segment] }
    private struct Chapter { let url: URL; let verses: [VerseTiming] }

    @ObservationIgnored private var player: AVPlayer?
    /// The translation of the current ayah, loaded while its Arabic plays.
    @ObservationIgnored private var clip: AVPlayer?
    @ObservationIgnored private var clipObservers: [NSObjectProtocol] = []
    @ObservationIgnored private var clipStatus: NSKeyValueObservation?
    /// The ayah being played before its translation, as a place in the surah's timings; nil when playing Arabic only.
    @ObservationIgnored private var stretch: Int?
    @ObservationIgnored private var timeObserver: Any?
    @ObservationIgnored private var endObserver: NSObjectProtocol?
    @ObservationIgnored private var failObserver: NSObjectProtocol?
    @ObservationIgnored private var itemStatus: NSKeyValueObservation?
    @ObservationIgnored private var cache: [String: Chapter] = [:]
    @ObservationIgnored private var current: Chapter?
    @ObservationIgnored private var surah = 0
    /// The ayah to stop after, when only a part was asked for.
    @ObservationIgnored private var last: Int?
    @ObservationIgnored private var cursor = 0
    @ObservationIgnored private var text: MushafText?
    @ObservationIgnored private var withTranslation = true
    @ObservationIgnored private var request = 0
    /// Whose recitation is playing: the chosen reciter, or the one a lesson asked for.
    @ObservationIgnored private var playingReciter = 0
    @ObservationIgnored private var hooked = false
    @ObservationIgnored private var shownVerse = -1
    @ObservationIgnored private var interrupted = false
    @ObservationIgnored private var artwork: [Int: MPMediaItemArtwork] = [:]

    /// Plays from the start of an ayah and carries on through the following surahs, or stops after the ayah `through`.
    /// `translated`: read the translation after each ayah, if one is chosen.
    /// `lesson`: recite only that ayah, then call this. `reciter`: someone other than the chosen reciter.
    func play(fromVerse verse: Int, through: Int? = nil, translated: Bool = true, reciter: Int? = nil, lesson: (@MainActor () -> Void)? = nil, text: MushafText) async {
        self.text = text
        withTranslation = translated && lesson == nil
        last = lesson == nil ? through : verse
        if lesson != nil { stopPlayerOnly() } // an earlier ayah must not go on while this one loads
        self.lesson = lesson
        playingReciter = reciter ?? reciterID
        request += 1
        let ticket = request
        error = nil
        state = .loading
        let surah = text.verseSurah[verse]
        guard let chapter = await chapter(surah, text: text), ticket == request else {
            if ticket == request {
                state = .idle
                error = error ?? "The recitation could not load. Check your connection."
            }
            return
        }
        let offset = chapter.verses.first(where: { $0.verse == verse })?.from ?? 0
        start(chapter, surah: surah, at: lesson == nil && verse == text.verseIndex(surah: surah, ayah: 1) ? 0 : offset)
    }

    /// Shows a translation, and reads it aloud if it has a recording and that was not turned off; 0 for Arabic only.
    func setTranslation(_ id: Int) {
        let defaults = UserDefaults.standard
        translationID = id
        defaults.set(id, forKey: "mushaf.translation")
        defaults.set(id != 0, forKey: FlowingLook.translationKey)
        if id != 0 { defaults.set(id, forKey: "quran.translation") }
        let aloud = defaults.object(forKey: "mushaf.readTranslation") as? Bool ?? true
        setVoice(aloud ? QuranTranslation.find(id)?.voice?.id ?? 0 : 0)
    }

    /// Turns reading aloud on or off, keeping the written translation.
    func readAloud(_ on: Bool, translation id: Int) {
        UserDefaults.standard.set(on, forKey: "mushaf.readTranslation")
        setTranslation(id)
    }

    /// Changes the voice, going on from the same ayah.
    private func setVoice(_ id: Int) {
        guard id != voiceID else { return }
        voiceID = id
        UserDefaults.standard.set(id, forKey: "mushaf.translationVoice")
        guard withTranslation, let text, let word else { return }
        if state == .playing {
            let verse = text.verseIndex(forWord: word), through = last
            Task { await play(fromVerse: verse, through: through, text: text) }
        } else if state == .paused {
            stop()
        }
    }

    func pause() {
        player?.pause()
        clip?.pause()
        if state == .playing { state = .paused }
        updateNowPlaying()
    }

    func resume() {
        guard let player else { return }
        activateSession()
        if translating, let clip { clip.play() } else { player.play() }
        state = .playing
        updateNowPlaying()
    }

    func togglePlayPause() {
        if state == .playing { pause() } else { resume() }
    }

    /// Moves to the next or previous ayah. Going back more than two seconds into an ayah restarts it.
    func skipAyah(_ step: Int) {
        guard lesson == nil, let player, let verses = current?.verses, !verses.isEmpty else { return }
        let now = player.currentTime().seconds * 1000
        var target = cursor + step
        if step < 0, verses.indices.contains(cursor), translating || now - verses[cursor].from > 2000 { target = cursor }
        guard verses.indices.contains(target) else {
            if step > 0 { finishedSurah() }
            return
        }
        seek(to: verses[target].from)
    }

    private func seek(to milliseconds: Double) {
        guard lesson == nil else { return }
        if stretch != nil, let verses = current?.verses {
            playStretch(verses.lastIndex { $0.from <= milliseconds } ?? 0, at: milliseconds)
            return
        }
        player?.seek(to: CMTime(value: CMTimeValue(max(0, milliseconds)), timescale: 1000),
                     toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            Task { @MainActor in self?.updateNowPlaying() }
        }
    }

    func stop() {
        request += 1
        player?.pause()
        if let timeObserver { player?.removeTimeObserver(timeObserver) }
        timeObserver = nil
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        endObserver = nil
        dropFailureWatch()
        player = nil
        dropClip()
        lesson = nil
        stretch = nil
        current = nil
        word = nil
        state = .idle
        shownVerse = -1
        updateNowPlaying()
    }

    private func start(_ chapter: Chapter, surah: Int, at milliseconds: Double) {
        stopPlayerOnly()
        current = chapter
        playingOffline = chapter.url.isFileURL
        self.surah = surah
        cursor = 0
        activateSession()
        let item = AVPlayerItem(url: chapter.url)
        item.audioTimePitchAlgorithm = .timeDomain // made for voices
        stretch = withTranslation && voice != nil
            ? chapter.verses.lastIndex { $0.from <= milliseconds } ?? 0 : nil
        if lesson != nil, let timing = chapter.verses.first(where: { $0.verse == last }) {
            item.forwardPlaybackEndTime = CMTime(value: CMTimeValue(end(of: timing)), timescale: 1000)
        } else if stretch == nil, let last, let end = chapter.verses.first(where: { $0.verse == last })?.to, last != chapter.verses.last?.verse {
            item.forwardPlaybackEndTime = CMTime(value: CMTimeValue(end), timescale: 1000)
        }
        let player = AVPlayer(playerItem: item)
        self.player = player
        if lesson != nil { player.defaultRate = speed }
        if milliseconds > 0 {
            player.seek(to: CMTime(value: CMTimeValue(milliseconds), timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero)
        }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 20), queue: .main) { [weak self] time in
            MainActor.assumeIsolated { self?.tick(time.seconds * 1000) }
        }
        endObserver = NotificationCenter.default.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: item, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.arabicEnded() }
        }
        // Without a connection the recitation cannot load: stop and say so, rather than "play" in silence.
        failObserver = NotificationCenter.default.addObserver(forName: AVPlayerItem.failedToPlayToEndTimeNotification, object: item, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.playbackFailed(item) }
        }
        itemStatus = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in self?.playbackFailed(item) }
        }
        if let stretch { limit(to: stretch) }
        player.play()
        state = .playing
        hookSystem()
        shownVerse = -1
        updateNowPlaying()
        loadArtwork()
    }

    private func dropFailureWatch() {
        if let failObserver { NotificationCenter.default.removeObserver(failObserver) }
        failObserver = nil
        itemStatus?.invalidate()
        itemStatus = nil
    }

    private func playbackFailed(_ item: AVPlayerItem) {
        guard player?.currentItem === item else { return }
        stop()
        error = "The recitation could not play. Check your connection."
    }

    private func stopPlayerOnly() {
        player?.pause()
        if let timeObserver { player?.removeTimeObserver(timeObserver) }
        timeObserver = nil
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        endObserver = nil
        dropFailureWatch()
        player = nil
        dropClip()
    }

    // MARK: Translation after each ayah

    /// Makes the Arabic stop at the end of this ayah, and gets its translation ready.
    private func limit(to index: Int) {
        guard let verses = current?.verses, verses.indices.contains(index), let voice, let text, let player else { return }
        stretch = index
        cursor = index
        player.currentItem?.forwardPlaybackEndTime = CMTime(value: CMTimeValue(verses[index].to), timescale: 1000)
        dropClip()
        let ayah = text.verseAyah[verses[index].verse]
        let item = AVPlayerItem(url: RecitationStore.shared.localClip(voice.id, surah, ayah) ?? voice.url(surah: surah, ayah: ayah))
        clip = AVPlayer(playerItem: item)
        for name in [AVPlayerItem.didPlayToEndTimeNotification, AVPlayerItem.failedToPlayToEndTimeNotification] {
            clipObservers.append(NotificationCenter.default.addObserver(forName: name, object: item, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.clipEnded() }
            })
        }
    }

    private func dropClip() {
        clip?.pause()
        clip = nil
        clipStatus = nil
        clipObservers.forEach(NotificationCenter.default.removeObserver)
        clipObservers = []
        translating = false
    }

    private func playStretch(_ index: Int, at milliseconds: Double? = nil) {
        guard let verses = current?.verses, verses.indices.contains(index), let player else { return }
        limit(to: index)
        let time = CMTime(value: CMTimeValue(milliseconds ?? verses[index].from), timescale: 1000)
        player.seek(to: time, toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] done in
            Task { @MainActor in
                guard let self, done, self.stretch == index else { return }
                if self.state == .playing { self.player?.play() }
                self.updateNowPlaying()
            }
        }
    }

    /// Where the ayah ends. Al-Husary's Muallim leaves seconds of silence after each one, when the student should
    /// already be reciting. Only there: other reciters' last word can go on long after its time is said to be over.
    private func end(of timing: VerseTiming) -> Double {
        guard playingReciter == 12, let said = timing.segments.last?.to, timing.to - said > 1500, let text,
              timing.segments.last?.word == text.verseFirst[timing.verse] + text.verseWords(timing.verse).count - 2 else { return timing.to }
        return said + 900
    }

    private func arabicEnded() {
        if let lesson {
            stop()
            lesson()
            return
        }
        guard stretch != nil, let clip, let item = clip.currentItem else {
            finishedSurah()
            return
        }
        translating = true
        // Without a connection the translation cannot load: go on with the Arabic.
        clipStatus = item.observe(\.status, options: [.initial, .new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in
                guard let self, self.clip?.currentItem === item else { return }
                self.clipEnded()
            }
        }
        if state == .playing { clip.play() }
    }

    private func clipEnded() {
        guard translating, let stretch, let verses = current?.verses else { return }
        if verses[stretch].verse == last || stretch + 1 >= verses.count {
            finishedSurah()
        } else {
            playStretch(stretch + 1)
        }
    }

    private func finishedSurah() {
        guard last == nil, let text, surah < 114, let next = text.verseIndex(surah: surah + 1, ayah: 1) else {
            stop()
            return
        }
        Task { await play(fromVerse: next, text: text) }
    }

    private func tick(_ ms: Double) {
        guard let verses = current?.verses, !verses.isEmpty else { return }
        if cursor >= verses.count || verses[cursor].from > ms { cursor = 0 }
        while cursor + 1 < verses.count && verses[cursor + 1].from <= ms { cursor += 1 }
        if let stretch { cursor = stretch } // the next ayah only after the translation
        let timing = verses[cursor]
        guard ms >= timing.from - 50 else { return }
        if lesson != nil, timing.verse != last { return } // the edge of the next ayah
        var found = timing.segments.first?.word
        for segment in timing.segments where segment.from <= ms { found = segment.word }
        if let found, found != word { word = found }
        if timing.verse != shownVerse {
            shownVerse = timing.verse
            updateNowPlaying()
        }
    }

    // MARK: Lock screen, Control Center and CarPlay

    /// Connects the system's play, pause and skip buttons, and pauses for calls or unplugged headphones.
    private func hookSystem() {
        guard !hooked else { return }
        hooked = true
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.resume() }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.pause() }
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.togglePlayPause() }
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipAyah(1) }
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.skipAyah(-1) }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let seconds = event.positionTime
            Task { @MainActor in self?.seek(to: seconds * 1000) }
            return .success
        }

        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            let type = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init)
            let options = AVAudioSession.InterruptionOptions(rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
            Task { @MainActor in
                guard let self else { return }
                if type == .began, self.state == .playing {
                    self.interrupted = true
                    self.pause()
                } else if type == .ended, self.interrupted {
                    self.interrupted = false
                    if options.contains(.shouldResume) { self.resume() }
                }
            }
        }
        NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            let reason = (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt).flatMap(AVAudioSession.RouteChangeReason.init)
            // Headphones unplugged or a car disconnected: pause rather than play out loud.
            guard reason == .oldDeviceUnavailable else { return }
            Task { @MainActor in self?.pause() }
        }
    }

    /// What the lock screen, Control Center and CarPlay show: surah and ayah, reciter, photo and progress.
    private func updateNowPlaying() {
        let center = MPNowPlayingInfoCenter.default()
        guard state != .idle, let text, let current, let player else {
            center.nowPlayingInfo = nil
            center.playbackState = .stopped
            return
        }
        let verse = current.verses.indices.contains(cursor) ? current.verses[cursor].verse
            : (text.verseIndex(surah: surah, ayah: 1) ?? 0)
        let chapter = text.chapter(surah)
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: "\(chapter?.name ?? "Surah \(surah)") · Ayah \(text.verseAyah[verse])",
            MPMediaItemPropertyArtist: MushafReciter.find(playingReciter).name,
            MPMediaItemPropertyAlbumTitle: "Surah \(surah) · \(chapter?.meaning ?? "")",
            MPNowPlayingInfoPropertyElapsedPlaybackTime: max(0, player.currentTime().seconds),
            MPNowPlayingInfoPropertyPlaybackRate: state == .playing ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue,
        ]
        if let duration = player.currentItem?.duration.seconds, duration.isFinite, duration > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = duration
        } else if let last = current.verses.last {
            info[MPMediaItemPropertyPlaybackDuration] = last.to / 1000
        }
        if let art = artwork[playingReciter] { info[MPMediaItemPropertyArtwork] = art }
        center.nowPlayingInfo = info
        center.playbackState = state == .playing ? .playing : .paused
    }

    private func loadArtwork() {
        let id = playingReciter
        guard artwork[id] == nil, let url = MushafReciter.find(id).photoURL else { return }
        Task {
            guard let (data, _) = try? await URLSession.shared.data(from: url), let image = UIImage(data: data) else { return }
            artwork[id] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            updateNowPlaying()
        }
    }

    private func activateSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio)
        try? session.setActive(true)
    }

    private struct Response: Decodable {
        let audio_files: [File]
        struct File: Decodable {
            let audio_url: String
            let verse_timings: [Timing]
        }
        struct Timing: Decodable {
            let verse_key: String
            let timestamp_from: Double
            let timestamp_to: Double
            let segments: [[Double]]?

            enum CodingKeys: String, CodingKey { case verse_key, timestamp_from, timestamp_to, segments }
            init(from decoder: Decoder) throws {
                let c = try decoder.container(keyedBy: CodingKeys.self)
                verse_key = try c.decode(String.self, forKey: .verse_key)
                timestamp_from = try c.decode(Double.self, forKey: .timestamp_from)
                timestamp_to = try c.decode(Double.self, forKey: .timestamp_to)
                segments = try? c.decode([[Double]].self, forKey: .segments)
            }
        }
    }

    private func chapter(_ surah: Int, text: MushafText) async -> Chapter? {
        // A downloaded surah plays from the iPhone; anything else streams.
        let store = RecitationStore.shared
        let local = store.localAudio(playingReciter, surah)
        let key = "\(playingReciter)-\(surah)-\(local == nil ? "stream" : "saved")"
        if let cached = cache[key] { return cached }
        do {
            let data: Data
            if local != nil, let saved = store.localTimings(playingReciter, surah) {
                data = saved
            } else {
                data = try await RecitationTimes.load(playingReciter, surah)
            }
            let response = try JSONDecoder().decode(Response.self, from: data)
            guard let file = response.audio_files.first, let audio = local ?? URL(string: file.audio_url) else { return nil }
            var verses: [VerseTiming] = []
            for timing in file.verse_timings {
                let parts = timing.verse_key.split(separator: ":").compactMap { Int($0) }
                guard parts.count == 2, let verse = text.verseIndex(surah: parts[0], ayah: parts[1]) else { continue }
                let first = text.verseFirst[verse]
                let segments = (timing.segments ?? []).compactMap { row -> Segment? in
                    guard row.count >= 3, row[0] >= 1 else { return nil }
                    return Segment(word: first + Int(row[0]) - 1, from: row[1], to: row[2])
                }
                verses.append(VerseTiming(verse: verse, from: timing.timestamp_from, to: timing.timestamp_to, segments: segments))
            }
            let chapter = Chapter(url: audio, verses: verses.sorted { $0.from < $1.from })
            cache[key] = chapter
            return chapter
        } catch {
            return nil
        }
    }
}

/// Follows the user's own recitation: each word they say moves the highlight forward on the page.
@Observable @MainActor
final class MushafReciteFollower {
    static let shared = MushafReciteFollower()

    var active = false
    /// The last word the user has said, as a mushaf word id.
    var word: Int?
    /// The next word the user is expected to say.
    var next = 1
    var error: String?

    @ObservationIgnored private let listener = SpeechListener()
    @ObservationIgnored private var text: MushafText?
    @ObservationIgnored private var consumed = 0
    @ObservationIgnored private var misses = 0
    @ObservationIgnored private var failures: [Date] = []

    func start(from wordID: Int, text: MushafText) async {
        error = nil
        guard await listener.request() else {
            error = "Allow the microphone and speech recognition for Daura in Settings to recite along."
            return
        }
        MushafAudio.shared.stop()
        self.text = text
        next = skipMarkers(from: wordID)
        word = nil
        consumed = 0
        misses = 0
        failures = []
        active = true
        UIApplication.shared.isIdleTimerDisabled = true
        begin()
    }

    func stop() {
        listener.stop()
        active = false
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func begin() {
        listener.contextualStrings = upcomingPhrases()
        listener.start(locale: Locale(identifier: "ar-SA")) { [weak self] transcript, final in
            self?.heard(transcript, final: final)
        } onError: { [weak self] message in
            self?.recover(message)
        }
    }

    private func recover(_ message: String) {
        guard active else { return }
        let now = Date()
        failures = failures.filter { now.timeIntervalSince($0) < 10 } + [now]
        if failures.count > 4 {
            error = message
            stop()
            return
        }
        consumed = 0
        listener.contextualStrings = upcomingPhrases()
        listener.rollover()
    }

    private func heard(_ transcript: String, final: Bool) {
        guard active, let text else { return }
        let said = MushafText.normalize(transcript).split(separator: " ").map(String.init)
        // The last word of a partial result can still change, so it is only matched once it is final.
        let settled = final ? said.count : max(0, said.count - 1)
        if consumed < settled {
            for spoken in said[consumed..<settled] { match(spoken, text: text) }
            consumed = settled
        }
        if final {
            consumed = 0
            listener.contextualStrings = upcomingPhrases()
            listener.rollover()
        }
    }

    /// Looks a few words ahead for the spoken word, so a skipped or misheard word does not stop the highlight.
    private func match(_ spoken: String, text: MushafText) {
        let window = misses >= 3 ? 14 : 6
        var id = next
        var looked = 0
        while looked < window && id <= text.words.count {
            let expected = MushafText.normalize(text.word(id))
            if expected.isEmpty {
                id += 1
                continue
            }
            if Self.similar(spoken, expected) {
                word = id
                next = skipMarkers(from: id + 1)
                misses = 0
                return
            }
            looked += 1
            id += 1
        }
        misses += 1
    }

    private func skipMarkers(from id: Int) -> Int {
        guard let text else { return id }
        var id = id
        while id <= text.words.count && MushafText.normalize(text.word(id)).isEmpty { id += 1 }
        return id
    }

    private func upcomingPhrases() -> [String] {
        guard let text else { return [] }
        var out: [String] = []
        var id = next
        while out.count < 40 && id <= text.words.count {
            let plain = MushafText.normalize(text.word(id))
            if !plain.isEmpty { out.append(plain) }
            id += 1
        }
        return out
    }

    /// Words match when their letters, without long vowels, are close: speech recognition writes
    /// standard spelling, while the mushaf keeps the Qur'anic spelling.
    static func similar(_ a: String, _ b: String) -> Bool {
        if a == b { return true }
        let x = skeleton(a), y = skeleton(b)
        if x.isEmpty || y.isEmpty { return false }
        if x == y { return true }
        let distance = levenshtein(x, y)
        let longest = max(x.count, y.count)
        return Double(distance) / Double(longest) <= (longest <= 3 ? 0.34 : 0.4)
    }

    private static func skeleton(_ word: String) -> [Character] {
        var letters = Array(word.replacingOccurrences(of: "ال", with: "", options: .anchored))
        letters.removeAll { "اويى".contains($0) }
        return letters.isEmpty ? Array(word) : letters
    }

    private static func levenshtein(_ a: [Character], _ b: [Character]) -> Int {
        var previous = Array(0...b.count)
        for (i, ca) in a.enumerated() {
            var row = [i + 1]
            for (j, cb) in b.enumerated() {
                row.append(min(previous[j + 1] + 1, row[j] + 1, previous[j] + (ca == cb ? 0 : 1)))
            }
            previous = row
        }
        return previous[b.count]
    }
}
