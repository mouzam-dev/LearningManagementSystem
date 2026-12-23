import AVFoundation
import Observation

/// Progress in Learn Arabic, kept on this device. It is Myself's: children do not have the course yet.
@MainActor @Observable
final class ArabicStore {
    static let shared = ArabicStore()

    private(set) var progress = ArabicProgress()

    /// The book shown on the course's first screen.
    static let bookKey = "arabic.book"
    /// Whether whoever is using the app has Learn Arabic.
    static var isShown: Bool { !Family.isChildDevice }

    private static let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("arabic-progress.json")

    private init() {
        guard let data = try? Data(contentsOf: Self.file), let saved = try? JSONDecoder().decode(ArabicProgress.self, from: data) else { return }
        progress = saved
    }

    func opened() { change { $0.opened = true } }
    func opened(_ place: ArabicPlace) {
        change { $0.last = place }
        // The course opens at the book of the lesson.
        if let book = ArabicCourse.unit(place.unit)?.book { UserDefaults.standard.set(book, forKey: Self.bookKey) }
    }
    func finished(_ place: ArabicPlace, percent: Int) { change { $0.record(percent, for: place) } }

    private func change(_ edit: (inout ArabicProgress) -> Void) {
        var next = progress
        edit(&next)
        guard next != progress else { return }
        progress = next
        try? FileManager.default.createDirectory(at: Self.file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? JSONEncoder().encode(next).write(to: Self.file, options: .atomic)
    }
}

/// The course's clips. Each is kept once it was played or its unit downloaded, outside iCloud backups.
@MainActor @Observable
final class ArabicClips {
    static let shared = ArabicClips()

    /// How far the download of a unit is, 0...1.
    private(set) var progress: [String: Double] = [:]
    /// Units whose every clip is on the device.
    private(set) var saved: Set<String> = []
    private(set) var bytes: Int64 = 0
    /// Units whose download did not finish.
    private(set) var failed: Set<String> = []
    @ObservationIgnored private var downloads: [String: Task<Void, Never>] = [:]
    /// Goes up when the clips are deleted, so that one still on its way is not kept.
    @ObservationIgnored private var turn = 0

    private static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("ArabicAudio", isDirectory: true)
    private static let savedKey = "arabic.savedUnits"

    private init() {
        saved = Set(UserDefaults.standard.stringArray(forKey: Self.savedKey) ?? [])
        // Restored from a backup the list is there and the clips are not.
        if !FileManager.default.fileExists(atPath: Self.folder.path) { saved = [] }
        measure()
    }

    nonisolated private static func file(_ name: String) -> URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("ArabicAudio/\(name.replacingOccurrences(of: "/", with: "-")).mp3")
    }

    private static func source(_ name: String) -> URL {
        name.contains("/") ? URL(string: "https://audio.mujassir.com/arabic/\(name).mp3")!
            : URL(string: "https://duare-shariye.fly.dev/learn-arabic/audio/\(name).mp3")!
    }

    /// The clip on this device, from the app or downloaded before.
    func local(_ name: String) -> URL? {
        if name.hasPrefix("@") { return ArabicCourse.folder.appendingPathComponent("\(name.dropFirst()).mp3") }
        let file = Self.file(name)
        return FileManager.default.fileExists(atPath: file.path) ? file : nil
    }

    func fetch(_ name: String) async throws -> URL {
        if let here = local(name) { return here }
        let began = turn
        var request = URLRequest(url: Self.source(name))
        request.timeoutInterval = 15
        let (data, response) = try await URLSession.shared.data(for: request)
        // A website may answer with a page of its own, so look at the file itself.
        guard (response as? HTTPURLResponse)?.statusCode == 200, data.count > 500,
              data.starts(with: Data("ID3".utf8)) || (data[data.startIndex] == 0xFF && data[data.startIndex + 1] & 0xE0 == 0xE0) else {
            throw URLError(.badServerResponse)
        }
        guard began == turn else { throw CancellationError() }
        try Download.makeFolder(Self.folder)
        let file = Self.file(name)
        try data.write(to: file, options: .atomic)
        bytes += Int64(data.count)
        return file
    }

    // MARK: A whole unit

    private static func names(_ unit: String) -> [String] {
        let lines = ArabicCourse.lessons(unit).flatMap { ($0.dialogue ?? []) + ($0.words ?? []) }
        return Array(Set(lines.compactMap(\.audio).filter { !$0.hasPrefix("@") }))
    }

    func download(_ unit: String) {
        guard downloads[unit] == nil else { return }
        failed.remove(unit)
        progress[unit] = 0
        downloads[unit] = Task {
            let names = Self.names(unit).filter { local($0) == nil }
            var left = names.makeIterator(), done = 0, missing = 0
            await withTaskGroup(of: Bool.self) { group in
                func add() {
                    guard !Task.isCancelled, let name = left.next() else { return }
                    group.addTask {
                        for _ in 0..<2 where !Task.isCancelled { if (try? await self.fetch(name)) != nil { return true } }
                        return false
                    }
                }
                for _ in 0..<6 { add() }
                while let got = await group.next() {
                    done += 1
                    if !got { missing += 1 }
                    if missing >= 6 { group.cancelAll(); break } // no connection: not one by one through hundreds
                    if !Task.isCancelled { progress[unit] = Double(done) / Double(names.count) }
                    add()
                }
            }
            guard !Task.isCancelled else { return }
            downloads[unit] = nil
            progress[unit] = nil
            if missing == 0 { keep(saved.union([unit])) } else { failed.insert(unit) }
        }
    }

    func cancel(_ unit: String) {
        downloads[unit]?.cancel()
        downloads[unit] = nil
        progress[unit] = nil
    }

    /// Takes a unit's clips off the device, but for those another downloaded unit has too.
    func delete(_ unit: String) {
        let others = Set(saved.subtracting([unit]).flatMap(Self.names))
        for name in Self.names(unit) where !others.contains(name) { try? FileManager.default.removeItem(at: Self.file(name)) }
        keep(saved.subtracting([unit]))
        measure()
    }

    func deleteAll() {
        turn += 1
        for unit in Array(downloads.keys) { cancel(unit) }
        try? FileManager.default.removeItem(at: Self.folder)
        keep([])
        failed = []
        measure()
    }

    private func keep(_ units: Set<String>) {
        saved = units
        UserDefaults.standard.set(units.sorted(), forKey: Self.savedKey)
    }

    private func measure() {
        let files = (try? FileManager.default.contentsOfDirectory(at: Self.folder, includingPropertiesForKeys: [.fileSizeKey])) ?? []
        bytes = files.reduce(0) { $0 + Int64((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
    }
}

/// Plays the lines and words of the course, one at a time: a clip, a reciter for words of the Qur'an, or where there
/// is no clip or no connection the device's own Arabic voice. That voice never reads the Qur'an.
@MainActor @Observable
final class ArabicPlayer: NSObject {
    static let shared = ArabicPlayer()

    static let reciterKey = "arabic.reciter"
    /// Al-Husary's teaching recitation: slow and clear.
    static let standardReciter = 12
    static var reciter: Int { UserDefaults.standard.object(forKey: reciterKey) as? Int ?? standardReciter }

    /// One thing to play. Its id says where on the screen it is.
    struct Item: Equatable {
        var id: String
        var line: ArabicLine
    }

    /// What is being said, or is loading.
    private(set) var current: String?
    private(set) var isLoading = false
    /// Going through a whole dialogue.
    private(set) var isPlayingAll = false
    var error: String?

    @ObservationIgnored private var task: Task<Void, Never>?
    @ObservationIgnored private var player: AVPlayer?
    @ObservationIgnored private var waiting: CheckedContinuation<Bool, Never>?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []
    @ObservationIgnored private var failure: NSKeyValueObservation?
    @ObservationIgnored private let voice = AVSpeechSynthesizer()
    /// What the voice says now: an earlier one may report its end late.
    @ObservationIgnored private var spoken: ObjectIdentifier?
    @ObservationIgnored private var recitations: [String: Recitation] = [:]

    private override init() {
        super.init()
        voice.delegate = self
        let center = NotificationCenter.default
        // A call, or headphones pulled out: stop rather than go on out loud.
        center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            guard note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue else { return }
            MainActor.assumeIsolated { self?.stop() }
        }
        center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            guard note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue else { return }
            MainActor.assumeIsolated { self?.stop() }
        }
    }

    /// Plays one line, or stops it if it is the one playing.
    func toggle(_ item: Item) {
        if current == item.id, !isPlayingAll { stop() } else { play([item], all: false) }
    }

    func playAll(_ items: [Item]) { play(items, all: true) }

    /// Plays one line to its end, or until it is stopped.
    func playToEnd(_ item: Item) async {
        play([item], all: false)
        await task?.value
    }

    /// Practice has the microphone open between lines, so it sets up the sound for both itself.
    @ObservationIgnored var leavesSession = false

    private func play(_ items: [Item], all: Bool) {
        stop()
        error = nil
        MushafAudio.shared.pause()
        isPlayingAll = all
        task = Task {
            for (index, item) in items.enumerated() {
                guard !Task.isCancelled else { return }
                current = item.id
                // The next clip loads while this one plays.
                if index + 1 < items.count, let next = items[index + 1].line.audio, ArabicClips.shared.local(next) == nil {
                    Task { _ = try? await ArabicClips.shared.fetch(next) }
                }
                await say(item.line)
                if all, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(350)) }
            }
            guard !Task.isCancelled else { return }
            (current, isPlayingAll) = (nil, false)
        }
    }

    func stop() {
        task?.cancel()
        task = nil
        player?.pause()
        spoken = nil
        voice.stopSpeaking(at: .immediate)
        ended(false)
        (current, isLoading, isPlayingAll) = (nil, false, false)
    }

    private func say(_ line: ArabicLine) async {
        if let quotes = line.quran {
            for quote in quotes where !Task.isCancelled { await recite(quote) }
            return
        }
        if let name = line.audio {
            isLoading = ArabicClips.shared.local(name) == nil
            let url = try? await ArabicClips.shared.fetch(name)
            guard !Task.isCancelled else { return }
            isLoading = false
            if let url, await play(url) { return }
            guard !Task.isCancelled else { return }
        }
        await speak(line.ar)
    }

    private func activate() {
        guard !leavesSession else { return }
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio)
        try? session.setActive(true)
    }

    // MARK: Clips

    /// Plays a file, or a part of it in milliseconds. False if it could not, or was stopped.
    private func play(_ url: URL, from: Double? = nil, to: Double? = nil) async -> Bool {
        activate()
        let item = AVPlayerItem(url: url), player = AVPlayer(playerItem: item)
        self.player = player
        if let to { item.forwardPlaybackEndTime = CMTime(value: CMTimeValue(to), timescale: 1000) }
        if let from {
            isLoading = true
            // The player can only seek once it knows the file.
            for _ in 0..<200 where item.status == .unknown && !Task.isCancelled { try? await Task.sleep(for: .milliseconds(100)) }
            guard item.status == .readyToPlay, !Task.isCancelled else { return false }
            await player.seek(to: CMTime(value: CMTimeValue(from), timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero)
            guard !Task.isCancelled else { return false }
            isLoading = false
        }
        return await withCheckedContinuation { continuation in
            waiting = continuation
            for (name, whole) in [(AVPlayerItem.didPlayToEndTimeNotification, true), (AVPlayerItem.failedToPlayToEndTimeNotification, false)] {
                observers.append(NotificationCenter.default.addObserver(forName: name, object: item, queue: .main) { [weak self] _ in
                    MainActor.assumeIsolated { self?.ended(whole) }
                })
            }
            failure = item.observe(\.status) { [weak self] item, _ in
                guard item.status == .failed else { return }
                Task { @MainActor in if self?.player?.currentItem === item { self?.ended(false) } }
            }
            player.play()
        }
    }

    private func ended(_ whole: Bool) {
        observers.forEach(NotificationCenter.default.removeObserver)
        observers = []
        failure?.invalidate()
        failure = nil
        player = nil
        waiting?.resume(returning: whole)
        waiting = nil
    }

    // MARK: The device's voice

    private static func arabicVoice() -> AVSpeechSynthesisVoice? {
        AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("ar") }.max { $0.quality.rawValue < $1.quality.rawValue }
    }

    private func speak(_ text: String) async {
        guard let voice = Self.arabicVoice() else {
            error = "This needs an internet connection."
            return
        }
        activate()
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice
        utterance.rate = 0.42
        _ = await withCheckedContinuation { continuation in
            waiting = continuation
            spoken = ObjectIdentifier(utterance)
            self.voice.speak(utterance)
        }
    }

    // MARK: The Qur'an

    private struct Recitation {
        struct Ayah { var from: Double; var to: Double; var words: [(word: Int, from: Double, to: Double)] }
        var url: URL
        var ayat: [Int: Ayah]

        /// When the quoted words are said, in milliseconds.
        func span(_ quote: ArabicQuote) -> (from: Double, to: Double)? {
            guard let first = ayat[quote.from[0]], let last = ayat[quote.to[0]],
                  let start = first.words.first(where: { $0.word == quote.from[1] }),
                  // A reciter may say words twice: the first time after the start is the one.
                  let end = last.words.first(where: { $0.word == quote.to[1] && $0.to > start.from }) else { return nil }
            // The last word of an ayah rings on after its time is said to be over.
            let isLast = end.word == last.words.map(\.word).max()
            return (start.from, isLast ? max(end.to, min(last.to, end.to + 700)) : end.to)
        }
    }

    private struct Response: Decodable {
        struct File: Decodable { var audio_url: String; var verse_timings: [Timing] }
        struct Timing: Decodable {
            var verse_key: String; var timestamp_from: Double; var timestamp_to: Double; var segments: [[Double]]
            enum CodingKeys: String, CodingKey { case verse_key, timestamp_from, timestamp_to, segments }
            init(from decoder: Decoder) throws {
                let from = try decoder.container(keyedBy: CodingKeys.self)
                verse_key = try from.decode(String.self, forKey: .verse_key)
                timestamp_from = try from.decode(Double.self, forKey: .timestamp_from)
                timestamp_to = try from.decode(Double.self, forKey: .timestamp_to)
                segments = (try? from.decode([[Double]].self, forKey: .segments)) ?? [] // some ayat have none
            }
        }
        var audio_files: [File]
    }

    private func recitation(_ reciter: Int, _ surah: Int) async throws -> Recitation {
        let store = RecitationStore.shared, local = store.localAudio(reciter, surah)
        let key = "\(reciter)-\(surah)-\(local != nil)"
        if let kept = recitations[key] { return kept }
        let data: Data
        if local != nil, let saved = store.localTimings(reciter, surah) {
            data = saved
        } else {
            let url = URL(string: "https://api.qurancdn.com/api/qdc/audio/reciters/\(reciter)/audio_files?chapter=\(surah)&segments=true")!
            data = try await URLSession.shared.data(for: URLRequest(url: url, timeoutInterval: 20)).0
        }
        guard let file = try JSONDecoder().decode(Response.self, from: data).audio_files.first,
              let url = local ?? URL(string: file.audio_url) else { throw URLError(.badServerResponse) }
        var ayat: [Int: Recitation.Ayah] = [:]
        for timing in file.verse_timings {
            guard let ayah = timing.verse_key.split(separator: ":").last.flatMap({ Int($0) }) else { continue }
            ayat[ayah] = .init(from: timing.timestamp_from, to: timing.timestamp_to,
                               words: timing.segments.filter { $0.count >= 3 }.map { (Int($0[0]), $0[1], $0[2]) })
        }
        let made = Recitation(url: url, ayat: ayat)
        recitations[key] = made
        return made
    }

    private func recite(_ quote: ArabicQuote) async {
        isLoading = true
        guard let found = try? await recitation(Self.reciter, quote.s) else {
            if !Task.isCancelled { (isLoading, error) = (false, "The recitation needs an internet connection.") }
            return
        }
        guard !Task.isCancelled else { return }
        guard let span = found.span(quote) else {
            (isLoading, error) = (false, "\(MushafReciter.find(Self.reciter).name)’s recitation cannot be played word by word here. Choose another reciter in Options.")
            return
        }
        let whole = await play(found.url, from: span.from, to: span.to)
        guard !Task.isCancelled else { return }
        isLoading = false
        if !whole { error = "The recitation could not play. Check your connection." }
    }
}

extension ArabicPlayer: AVSpeechSynthesizerDelegate {
    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let id = ObjectIdentifier(utterance)
        Task { @MainActor in
            guard self.spoken == id else { return }
            self.spoken = nil
            self.ended(true)
        }
    }
    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {}
}
