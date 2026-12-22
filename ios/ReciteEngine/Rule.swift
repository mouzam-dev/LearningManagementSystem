import Foundation

/// What a remark on a word is about.
public enum Rule: String, Sendable, CaseIterable {
    // The recitation itself, checked in every mode.
    case word, letter, vowel, shadda
    // Tajweed, each of which can be switched off.
    case maddNatural, maddSeparated, maddJoined, maddNecessary, maddAtStop, maddSoft, maddBadal, maddEven, maddExtra
    case ghunnah, qalqalah, ikhfa, iqlab, idghamGhunnah, idgham

    /// The rules of tajweed the checker listens for, in the order they are usually taught.
    public static let tajweed: [Rule] = [
        .maddNatural, .maddSeparated, .maddJoined, .maddNecessary, .maddAtStop, .maddSoft, .maddBadal, .maddEven, .maddExtra,
        .ghunnah, .ikhfa, .iqlab, .idghamGhunnah, .idgham, .qalqalah,
    ]
}

extension Madd {
    var teaches: Rule {
        switch self {
        case .none, .natural: .maddNatural
        case .separated: .maddSeparated
        case .joined, .joinedAtStop: .maddJoined
        case .necessary: .maddNecessary
        case .beforeStop: .maddAtStop
        case .soft, .softHamza: .maddSoft
        case .badal: .maddBadal
        }
    }
}
