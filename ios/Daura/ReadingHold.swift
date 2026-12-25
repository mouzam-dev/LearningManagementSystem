/// Keeps the place while the reader tries words again. Once a couple of words are read, repeating some of them, or the ayah
/// before, leaves the mark where it is. It goes back only with a reader who does: from more than one ayah back, and for
/// some ten words on.
struct ReadingHold {
    /// Words read on from where the mark came to, before it holds. Until then it may have come to a wrong place.
    private static let settled = 2
    /// Words between one answer and the next that still are reading on.
    private static let near = 5
    /// Words read on from an earlier place, before the mark goes there.
    private static let sure = 9

    private var at: (word: Int, verse: Int)?
    private var arrived = 0
    /// Where they are reading while the mark is held.
    private var again: (from: Int, verse: Int, last: Int)?

    /// Whether the mark goes to the word heard. Both are numbers in the Qur'an.
    mutating func follows(word: Int, verse: Int) -> Bool {
        guard let at, word < at.word, at.word - arrived >= Self.settled else {
            if at.map({ word < $0.word || word - $0.word > Self.near }) ?? true { arrived = word }
            at = (word, verse)
            again = nil
            return true
        }
        var run = again ?? (word, verse, word)
        if abs(word - run.last) <= Self.near { run.last = max(run.last, word) } else { run = (word, verse, word) }
        again = run
        guard at.verse - run.verse > 1, run.last - run.from >= Self.sure else { return false }
        self.at = (word, verse)
        arrived = run.from
        again = nil
        return true
    }
}
