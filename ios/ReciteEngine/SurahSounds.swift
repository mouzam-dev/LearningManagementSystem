import Foundation

enum UnitKind: Int { case madd, qalqalah, ikhfa, iqlab, ghunnah, idghamGhunnah, shadda, idgham }

enum Madd: Int {
    case none, natural, separated, joined, joinedAtStop, necessary, beforeStop, soft, badal, softHamza

    /// The counts a teacher accepts.
    var allowed: [Int] {
        switch self {
        case .none: []
        case .natural, .badal: [2]
        case .separated: [2, 4, 5]
        case .joined, .joinedAtStop: [4, 5, 6]
        case .necessary: [6]
        case .beforeStop, .soft: [2, 4, 6]
        case .softHamza: [4, 6]
        }
    }

    var name: String {
        switch self {
        case .none: ""
        case .natural: "natural madd"
        case .separated: "separated madd (munfasil)"
        case .joined: "joined madd (muttasil)"
        case .joinedAtStop: "joined madd at a stop"
        case .necessary: "necessary madd (lazim)"
        case .beforeStop: "madd before a stop (ʿarid)"
        case .soft: "soft madd (lin)"
        case .badal: "madd after a hamza (badal)"
        case .softHamza: "soft madd before a hamza (lin)"
        }
    }

    var isSoft: Bool { self == .soft || self == .softHamza }
}

/// One thing a teacher listens for, at s..<e of the expected sounds.
struct Unit {
    var s: Int, e: Int
    var kind: UnitKind
    var word: Int
    var golden: Int
    var rule: Madd
    var sound: Sound
}

/// What a correct recitation of some words sounds like.
struct Phrase {
    var sounds: [Sound] = []
    var spans: [(s: Int, e: Int)] = [] // per word
    var units: [Unit] = []
    var index: [Int] = []              // per word: its place in the passage (a repeated word appears twice)
    var ends: Set<Int> = []            // words a breath ends on

    static func joined(_ parts: [(Phrase, Int)]) -> Phrase {
        var all = Phrase()
        for (part, first) in parts {
            let o = all.sounds.count, w = all.spans.count
            all.index += (0..<part.spans.count).map { first + $0 }
            all.spans += part.spans.map { ($0.s + o, $0.e + o) }
            all.units += part.units.map { u in
                var u = u
                u.s += o; u.e += o; u.word += w
                return u
            }
            all.sounds += part.sounds
            all.ends.insert(all.spans.count - 1)
        }
        return all
    }
}

/// A surah's words and how each sounds, made by recite/export_ios.py. Each word has four forms: alone, first of a
/// breath, last of a breath, and in the middle; a phrase is its words' forms put together.
public struct SurahSounds: Sendable {
    public private(set) var ayat: [[String]]
    fileprivate var forms: [[Int]], opening: [[Int]], joins: [[Int]], isBasmala: [Bool]
    fileprivate let pieces: [Piece]

    fileprivate struct Piece: Sendable, Decodable {
        var sounds: [Sound]
        var units: [Unit]

        init(from decoder: Decoder) throws {
            var parts = try decoder.unkeyedContainer()
            sounds = Alphabet.sounds(try parts.decode(String.self))
            var list = try parts.nestedUnkeyedContainer()
            units = []
            while !list.isAtEnd {
                var u = try list.nestedUnkeyedContainer()
                units.append(Unit(s: try u.decode(Int.self), e: try u.decode(Int.self), kind: UnitKind(rawValue: try u.decode(Int.self))!,
                                  word: try u.decode(Int.self), golden: try u.decode(Int.self), rule: Madd(rawValue: try u.decode(Int.self))!,
                                  sound: Alphabet.sounds(try u.decode(String.self)).first ?? 0))
            }
        }
    }

    private struct File: Decodable {
        var ayat: [[String]], forms: [[Int]], opening: [[Int]], joins: [[Int]], isBasmala: [Int], pieces: [Piece]
    }

    public init(contentsOf url: URL) throws {
        let file = try JSONDecoder().decode(File.self, from: Data(contentsOf: url))
        ayat = file.ayat; forms = file.forms; opening = file.opening; joins = file.joins; pieces = file.pieces
        isBasmala = file.isBasmala.map { $0 == 1 }
    }

    /// Some ayat by themselves, counted from 1, to be recited one after the other. Their words are counted from 0.
    public func only(_ chosen: [Int]) -> SurahSounds {
        var starts = [0]
        for words in ayat { starts.append(starts[starts.count - 1] + words.count) }
        var some = self
        some.ayat = chosen.map { ayat[$0 - 1] }
        some.forms = chosen.flatMap { forms[starts[$0 - 1]..<starts[$0]] }
        some.joins = chosen.map { joins[$0 - 1] }
        some.isBasmala = chosen.map { isBasmala[$0 - 1] }
        return some
    }

    public func only(_ ayah: Int) -> SurahSounds { only([ayah]) }
}

/// The words a recitation from one ayah on may hold: the isti'adha, the basmala, then the surah from that ayah.
final class Passage {
    static let istiadha = 5
    let intro: Int
    let count: Int
    let skipped: Int
    /// Places where an ayah, or part of the opening, ends.
    let stops: Set<Int>
    private let surah: SurahSounds, first: Int
    private var phrases: [Int: Phrase] = [:], briefs: [Int: [Sound]] = [:]

    init(_ surah: SurahSounds, from first: Int) {
        self.surah = surah
        self.first = first
        intro = surah.isBasmala[first] ? Self.istiadha : surah.opening.count
        skipped = surah.ayat[..<first].reduce(0) { $0 + $1.count }
        var stops: Set<Int> = [Self.istiadha, intro], at = intro
        for ayah in surah.ayat[first...] { at += ayah.count; stops.insert(at) }
        self.stops = stops
        count = at
    }

    func phrase(_ a: Int, _ b: Int) -> Phrase {
        let key = a << 32 | b
        if let known = phrases[key] { return known }
        var out = Phrase()
        for i in a..<b {
            let before = i > a, after = i + 1 < b
            let form: Int
            if i < intro {
                form = i == intro - 1 && after ? surah.joins[first][before ? 3 : 2] : surah.opening[i][(before ? 2 : 0) + (after ? 1 : 0)]
            } else if i == intro && before {
                form = surah.joins[first][after ? 1 : 0]
            } else {
                form = surah.forms[skipped + i - intro][(before ? 2 : 0) + (after ? 1 : 0)]
            }
            let piece = surah.pieces[form], o = out.sounds.count
            out.units += piece.units.map { u in
                var u = u
                u.s += o; u.e += o; u.word += i - a
                return u
            }
            out.sounds += piece.sounds
            out.spans.append((o, out.sounds.count))
        }
        if phrases.count > 4096 { phrases.removeAll() }
        phrases[key] = out
        return out
    }

    /// The words' sounds without lengths.
    func sounds(_ a: Int, _ b: Int) -> [Sound] {
        let key = a << 32 | b
        if let known = briefs[key] { return known }
        let out = brief(phrase(a, b).sounds)
        if briefs.count > 8192 { briefs.removeAll() }
        briefs[key] = out
        return out
    }
}
