import Foundation
import ReciteEngine

/// Checks recitations on the phone: nothing is sent anywhere. Works off the main thread, one piece of sound at a time.
actor RecitationChecker {
    static let shared = RecitationChecker()
    private var ear: Ear?
    private var follower: Follower?
    private var current = 0

    struct Missing: LocalizedError {
        var errorDescription: String? { "A part of the app is missing. Please install Daura again." }
    }

    /// The surah's words, and how each should sound. Apart from the checker's own work, so that a surah opens at once
    /// even while the model is still loading, which can take seconds.
    static func surah(_ number: Int) async throws -> SurahSounds {
        try await Task.detached(priority: .userInitiated) { try read(number) }.value
    }

    private static func read(_ number: Int) throws -> SurahSounds {
        guard let url = Bundle.main.url(forResource: "recite-" + String(format: "%03d", number), withExtension: "json", subdirectory: "recite-sounds") else { throw Missing() }
        return try SurahSounds(contentsOf: url)
    }

    /// Loads the model, which must have been downloaded (ReciteModel). The screen asks for it early.
    @discardableResult
    func prepare() throws -> Ear {
        if let ear { return ear }
        guard let url = ReciteModel.saved else { throw Missing() }
        let made = try Ear(model: url)
        ear = made
        return made
    }

    /// Begins a recitation at a word. Its number goes with every piece of sound, so late pieces of an earlier one are dropped.
    /// `keepGoing`: mark mistakes and missed words without stopping for them.
    func begin(_ surah: SurahSounds, from word: Int, keepGoing: Bool) throws -> Int {
        follower = Follower(surah, ear: try prepare(), start: word, keepGoing: keepGoing)
        current += 1
        return current
    }

    /// 16 kHz, 16-bit mono sound.
    func feed(_ sound: Data, id: Int) throws -> Follower.Answer? {
        guard id == current, let follower else { return nil }
        return try follower.feed(sound.withUnsafeBytes { $0.bindMemory(to: Int16.self).map { Float($0) / 32768 } })
    }
}
