import Foundation

/// One sound of the model's phonetic alphabet, as its place in the model's output (0 is "nothing").
typealias Sound = UInt8

enum Alphabet {
    /// In the order the model was trained with (config.json). Code points, as vowel signs would merge into letters.
    static let scalars: [Unicode.Scalar] = Array("ءبتثجحخدذرزسشصضطظعغفقكلمنهويا".unicodeScalars)
        + ["\u{06E6}", "\u{06E5}", "\u{064E}", "\u{064F}", "\u{0650}", "\u{06EA}", "\u{0640}", "\u{0672}", "\u{0687}", "\u{06BA}", "\u{06FE}", "\u{06DC}", "\u{0619}"]
    private static let ids = Dictionary(uniqueKeysWithValues: scalars.enumerated().map { ($1, Sound($0 + 1)) })

    static func sounds(_ text: String) -> [Sound] { text.unicodeScalars.compactMap { ids[$0] } }
    static func one(_ scalar: Unicode.Scalar) -> Sound { ids[scalar]! }
    static func text(_ sounds: some Sequence<Sound>) -> String {
        var text = String.UnicodeScalarView()
        for sound in sounds { text.append(scalars[Int(sound) - 1]) }
        return String(text)
    }

    static let nun = one("ن"), ikhfa = one("\u{06BA}"), iqlab = one("\u{06FE}"), qalqalah = one("\u{0687}")
    static let fatha = one("\u{064E}"), damma = one("\u{064F}"), kasra = one("\u{0650}")
    static let long: Set<Sound> = [one("ا"), one("\u{06E5}"), one("\u{06E6}")]
    static let vowels: Set<Sound> = [fatha, damma, kasra]
    static let lengthMarks: Set<Sound> = [ikhfa, iqlab, qalqalah]
    static let explained: Set<Sound> = long.union([qalqalah, ikhfa, iqlab, nun, one("م")])
}

extension Array {
    /// Python's a[from:to]: out of range is cut off, and a negative end counts from the back.
    func cut(_ from: Int, _ to: Int) -> ArraySlice<Element> {
        let low = Swift.min(count, Swift.max(0, from < 0 ? from + count : from))
        let high = Swift.min(count, Swift.max(0, to < 0 ? to + count : to))
        return low < high ? self[low..<high] : []
    }
}

/// Without lengths: quick reciters hold a madd for less than the written count, and that is not another word.
func brief(_ sounds: some Sequence<Sound>) -> [Sound] {
    var out: [Sound] = []
    for sound in sounds where out.last != sound { out.append(sound) }
    return out
}

// MARK: - Comparing

struct Change {
    enum Kind { case equal, replace, insert, delete }
    var kind: Kind
    var a: Range<Int>
    var b: Range<Int>
}

/// How to turn `a` into `b`, in blocks. Where several ways are equally short it picks the one the Levenshtein
/// library does, as the limits in the checker were measured with it.
func changes(_ a: [Sound], _ b: [Sound]) -> [Change] {
    var front = 0
    while front < a.count, front < b.count, a[front] == b[front] { front += 1 }
    var back = 0
    while back < a.count - front, back < b.count - front, a[a.count - 1 - back] == b[b.count - 1 - back] { back += 1 }
    let n = a.count - front - back, m = b.count - front - back

    var d = [Int32](repeating: 0, count: (n + 1) * (m + 1)) // d[i * (m + 1) + j]
    let w = m + 1
    for j in 0...m { d[j] = Int32(j) }
    if n > 0 {
        for i in 1...n {
            d[i * w] = Int32(i)
            if m > 0 {
                for j in 1...m {
                    let same = a[front + i - 1] == b[front + j - 1]
                    d[i * w + j] = min(d[(i - 1) * w + j - 1] + (same ? 0 : 1), d[(i - 1) * w + j] + 1, d[i * w + j - 1] + 1)
                }
            }
        }
    }

    var steps: [(kind: Change.Kind, i: Int, j: Int)] = []
    var i = n, j = m
    while i > 0, j > 0 {
        if d[i * w + j] - d[(i - 1) * w + j] == 1 {
            i -= 1
            steps.append((.delete, i, j))
        } else {
            j -= 1
            if j > 0, d[i * w + j] - d[(i - 1) * w + j] == -1 {
                steps.append((.insert, i, j))
            } else {
                i -= 1
                if a[front + i] != b[front + j] { steps.append((.replace, i, j)) }
            }
        }
    }
    while i > 0 { i -= 1; steps.append((.delete, i, j)) }
    while j > 0 { j -= 1; steps.append((.insert, i, j)) }
    steps.reverse()

    var out: [Change] = [], x = 0, y = 0, k = 0
    while k < steps.count {
        let kind = steps[k].kind, si = steps[k].i + front, sj = steps[k].j + front
        if x < si || y < sj { out.append(Change(kind: .equal, a: x..<si, b: y..<sj)) }
        x = si; y = sj
        repeat {
            if kind != .insert { x += 1 }
            if kind != .delete { y += 1 }
            k += 1
        } while k < steps.count && steps[k].kind == kind && steps[k].i + front == x && steps[k].j + front == y
        out.append(Change(kind: kind, a: si..<x, b: sj..<y))
    }
    if x < a.count || y < b.count { out.append(Change(kind: .equal, a: x..<a.count, b: y..<b.count)) }
    return out
}

/// How many sounds differ, when the last word may be only half said.
func apart(_ expected: [Sound], _ heard: [Sound]) -> Int {
    let n = heard.count
    if n == 0 { return expected.isEmpty ? 0 : 1 }
    return withUnsafeTemporaryAllocation(of: Int32.self, capacity: n + 1) { row in
        for j in 0...n { row[j] = Int32(j) }
        var best = Int32.max
        let firstCut = max(0, n - 4)
        if firstCut == 0 { best = Int32(n) + 1 }
        expected.withUnsafeBufferPointer { expected in
            heard.withUnsafeBufferPointer { heard in
                for i in 0..<expected.count {
                    var corner = row[0], left = Int32(i + 1)
                    row[0] = left
                    let sound = expected[i]
                    for j in 0..<n {
                        let above = row[j + 1]
                        left = min(corner &+ (sound == heard[j] ? 0 : 1), min(above, left) &+ 1)
                        row[j + 1] = left
                        corner = above
                    }
                    if i + 1 >= firstCut, i + 1 <= n + 1 { best = min(best, row[n] + 1) }
                }
            }
        }
        return Int(min(best, row[n])) // row[n]: all of it was said
    }
}
