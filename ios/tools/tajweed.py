"""Finds the letters each rule of tajweed falls on, for the coloured Arabic in Ayah by Ayah.

  python3 tools/tajweed.py            writes Daura/Resources/tajweed.json and checks it

The rules are read from the King Fahd Complex's spelling (mushaf-madinah-words.json), which writes a silent letter, a
hidden nun and a long madd each in its own way. They are then carried over, letter by letter, to the Indo-Pak spelling
(mushaf-text.json). As a check, the rules found in every word are compared with the app's own list of what a teacher
listens for (recite-sounds), which was made from the sounds and not from the letters.

An ayah is taken as read in one breath: rules join its words, and its last word is said as at a stop.
"""
import collections
import json
import os
from multiprocessing import Pool

HERE = os.path.dirname(os.path.abspath(__file__))
FOLDER = os.path.join(HERE, '..', 'Daura', 'Resources')

# One letter for each rule, as the app reads them (TajweedRule in Tajweed.swift).
NECESSARY, JOINED, SEPARATED, STOP, NATURAL = 'N', 'J', 'S', 'A', 'R'
GHUNNAH, IKHFA, IQLAB, MERGE_NASAL, MERGE, QALQALAH, SILENT = 'G', 'I', 'B', 'W', 'D', 'Q', 'H'
MIM_IKHFA, MIM_MERGE, LETTER_MERGE = 'K', 'V', 'M'  # of a mim, and of other letters; only in the file
HEAVY, HEAVY_RA, HEAVY_LAM = 'T', 'E', 'L'   # letters said with a full mouth; these may share a letter with another rule

FATHA, DAMMA, KASRA, SHADDA = '\u064E', '\u064F', '\u0650', '\u0651'
CLEAR = '\u06E1'                             # the sukoon of a letter that is said
NOT_SAID = '\u0652'                          # the small circle over a letter that is not
ONLY_AT_STOP = '\u06E0'                      # the small upright zero: said only when stopping
MADDAH = '\u0653'
DAGGER, SMALL_WAW, SMALL_YEH, HIGH_YEH, HIGH_NUN = '\u0670', '\u06E5', '\u06E6', '\u06E7', '\u06E8'
HAMZA_ABOVE = '\u0654\u0655'
SMALL_MIM = '\u06E2\u06ED'
TANWEEN = '\u064B\u064C\u064D'               # said clearly
TANWEEN_JOINED = '\u0657\u065E\u0656'        # said into the next letter (an, un, in; this font's own use of these three)
AN = '\u064B\u0657'                          # the tanween that a stop turns into an alif
EASED = '\u06EC'                             # a hamza or vowel said lightly
WASL, TATWEEL = '\u0671', '\u0640'
SIGNS = '\u06D6\u06D7\u06D8\u06D9\u06DA\u06DB\u06DC\u06DE\u06E9\u06EA\u06EB\u06E4 '  # pauses, places of sajdah
HAMZAS = 'ءأإؤئ'
BOUNCING = 'قطبجد'
ALWAYS_HEAVY = 'خصضغطقظ'
LEANING = '\u06EA'                           # the sign under the ra of 11:41, said towards i


class Letter:
    def __init__(self, base, word, start):
        self.base, self.word, self.start, self.marks, self.at = base, word, start, '', []

    def add(self, mark, place):
        self.marks += mark
        self.at.append(place)

    def has(self, marks):
        return any(m in self.marks for m in marks)

    @property
    def hamza(self):
        return self.base in HAMZAS or self.has(HAMZA_ABOVE)

    @property
    def vowel(self):
        for m in self.marks:
            if m in FATHA + DAMMA + KASRA:
                return m
        return ''

    @property
    def bare(self):
        return not self.vowel and not self.has(SHADDA + CLEAR + NOT_SAID + ONLY_AT_STOP + TANWEEN + TANWEEN_JOINED + SMALL_MIM + DAGGER)

    def span(self, marks=None):
        """The letter and its marks, or only the marks asked for."""
        if marks is None:
            return [self.start] + [p for m, p in zip(self.marks, self.at) if m not in DAGGER + SIGNS]
        return [p for m, p in zip(self.marks, self.at) if m in marks]


def letters(words):
    out = []
    for w, word in enumerate(words):
        for i, ch in enumerate(word):
            if ch in SIGNS:
                continue
            if 0x0621 <= ord(ch) <= 0x064A or ch in WASL + SMALL_WAW + SMALL_YEH + HIGH_YEH + HIGH_NUN:
                if ch in HIGH_YEH + HIGH_NUN and out and out[-1].base == TATWEEL and out[-1].word == w:
                    out[-1].base = ch  # the tatweel only carries it
                    out[-1].at.append(i); out[-1].marks += ' '
                    continue
                out.append(Letter(ch, w, i))
            else:
                out[-1].add(ch, i)
    return out


def rules(words, spelled=False):
    """(word, places, rule, note) for everything found in an ayah. `spelled`: its first word is letters said by name.
    The note says what a merged letter was, for the check."""
    # A few "words" hold two, and then a later one is empty.
    parts = []
    for w, word in enumerate(words):
        start = 0
        for part in word.split(' '):
            if any('\u0621' <= ch <= '\u064A' or ch == WASL for ch in part):
                parts.append((w, start, part))
            start += len(part) + 1
    return [(parts[p][0], tuple(parts[p][1] + x for x in places), rule, note)
            for p, places, rule, note in part_rules([part for _, _, part in parts], spelled)]


def part_rules(words, spelled):
    found, all_ = [], letters(words)
    last_word = len(words) - 1

    def tag(word, places, rule, note=''):
        if places:
            found.append((word, tuple(sorted(places)), rule, note))

    if spelled:
        for l in [l for l in all_ if l.word == 0]:
            if l.has(MADDAH):
                tag(0, l.span(), NECESSARY)
            elif l.base != 'ا':
                tag(0, l.span(), NATURAL)
            if l.base in ALWAYS_HEAVY + 'ر':
                tag(0, l.span(), HEAVY_RA if l.base == 'ر' else HEAVY)
        all_ = [l for l in all_ if l.word]

    n = len(all_)
    received = set()  # letters already coloured for what merged into them
    for i, l in enumerate(all_):
        before = next((x for x in reversed(all_[:i]) if not x.has(NOT_SAID)), None)
        after = all_[i + 1] if i + 1 < n else None
        same = after if after and after.word == l.word else None
        final = l.word == last_word
        ends = after is None

        # Letters written but not said.
        if l.has(NOT_SAID):
            tag(l.word, l.span(), SILENT)
            continue
        if l.has(ONLY_AT_STOP):
            tag(l.word, l.span(), NATURAL if ends else SILENT)
            continue
        if l.base == WASL:
            if i:
                tag(l.word, l.span(), SILENT)
            continue

        # Long vowels.
        long = None
        if l.has(DAGGER):
            long = l.span(DAGGER + MADDAH) + ([l.start] if l.base in 'ىو' and not l.vowel and not l.has(SHADDA) else [])
            if l.base == 'ي' and not l.vowel and not l.has(SHADDA):
                long.append(l.start)
        elif l.base in SMALL_WAW + SMALL_YEH + HIGH_YEH and not l.vowel and not l.has(SHADDA):
            long = None if ends and l.base in SMALL_WAW + SMALL_YEH else l.span()
        elif l.base == 'أ' and l.has(MADDAH) and not l.vowel:
            long = l.span()  # a hamza and its alif, drawn as one
        elif l.bare and not l.hamza and not l.has(EASED) and before and before.word == l.word:
            if (l.base in 'اى' and before.vowel == FATHA and not before.has(DAGGER + SMALL_MIM)) \
                    or (l.base == 'و' and before.vowel == DAMMA) or (l.base in 'يى' and before.vowel == KASRA):
                long = l.span()
            elif l.base in 'اى' and ends and (before.has(AN) or before.has(FATHA) and before.has(SMALL_MIM)):
                long = l.span()  # the tanween of a stop is said as an alif
        if long:
            nxt = after
            while nxt and (nxt.has(NOT_SAID) or nxt.has(ONLY_AT_STOP) or nxt.base in 'اى' and nxt.bare and nxt.word == l.word and not nxt.hamza):
                nxt = all_[all_.index(nxt) + 1] if all_.index(nxt) + 1 < n else None
            within = nxt if nxt and nxt.word == l.word else None
            if nxt and not within and nxt.base == WASL:
                continue  # dropped before the next word
            if within and within.has(CLEAR) and within.hamza and not l.has(MADDAH):
                continue  # the small alif only carries the hamza
            stretched = l.has(MADDAH) and l.base != 'أ'
            if stretched and nxt and nxt.hamza:
                calling = words[l.word].lstrip('۞ ')
                apart = not within or (calling.startswith(('يَٰٓ', 'وَيَٰٓ', 'هَٰٓأَنتُمۡ', 'هَٰٓؤُ', 'وَهَٰٓؤُ', 'أَهَٰٓؤُ')) and l.has(DAGGER) and [x for x in all_ if x.word == l.word].index(l) <= 1)
                tag(l.word, long, SEPARATED if apart else JOINED)
            elif stretched and within:
                tag(l.word, long, NECESSARY)
            elif stretched:
                tag(l.word, long, NATURAL if not nxt else '?')
            elif final and within and nxt is all_[-1]:
                tag(l.word, long, STOP)
            elif final and within and all_.index(nxt) == n - 2 and all_[-1].base in SMALL_WAW + SMALL_YEH:
                tag(l.word, long, STOP)  # the long vowel of his/him is left out at a stop
            else:
                tag(l.word, long, NATURAL)
            if not l.has(DAGGER) or l.start in long or l.base == 'أ':
                continue
        if final and l.base in 'وي' and l.has(CLEAR) and before and before.vowel == FATHA and same \
                and (same is all_[-1] or i + 2 == n - 1 and all_[-1].base in SMALL_WAW + SMALL_YEH):
            tag(l.word, l.span(), STOP)  # the soft madd, said long only at a stop
            continue

        # Tanween, by the letter after it.
        if l.has(TANWEEN_JOINED + TANWEEN + SMALL_MIM) and l.base != 'ن' or l.base == 'ن' and l.has(TANWEEN_JOINED + TANWEEN) \
                or l.base == 'ن' and l.vowel and l.has(SMALL_MIM):
            nxt = next((x for x in all_[i + 1:] if x.word > l.word), None)
            if nxt:
                if l.has(SMALL_MIM):
                    tag(l.word, l.span(SMALL_MIM + FATHA + DAMMA + KASRA), IQLAB)
                elif l.has(TANWEEN_JOINED):
                    if nxt.base in 'لر':
                        tag(l.word, l.span(TANWEEN_JOINED), MERGE, 'nun')
                    elif nxt.base in 'يومن':
                        tag(l.word, l.span(TANWEEN_JOINED), MERGE_NASAL, 'nun')
                        tag(nxt.word, nxt.span(), MERGE_NASAL, nxt.base)
                        received.add(id(nxt))
                    else:
                        tag(l.word, l.span(TANWEEN_JOINED), IKHFA)
        # A nun or mim without a vowel.
        elif l.base == 'ن' and l.has(SMALL_MIM):
            tag(l.word, l.span(), IQLAB)
            continue
        elif l.base in 'ن' + HIGH_NUN and l.bare and after:
            if after.base in 'لر':
                tag(l.word, l.span(), MERGE, 'nun')
            elif after.base in 'يومن':
                tag(l.word, l.span(), MERGE_NASAL, 'nun')
                tag(after.word, after.span(), MERGE_NASAL, after.base)
                received.add(id(after))
            else:
                tag(l.word, l.span(), IKHFA)
            continue
        elif l.base == 'م' and l.bare and after:
            if after.base == 'م':
                tag(l.word, l.span(), MERGE_NASAL, 'first mim')
                tag(after.word, after.span(), MERGE_NASAL, 'mim')
                received.add(id(after))
            elif after.base == 'ب':
                tag(l.word, l.span(), IKHFA, 'mim')
            else:
                tag(l.word, l.span(), '?')
            continue
        # A letter that merges into the one after it.
        elif l.bare and after and not l.hamza and after.has(SHADDA) and l.base not in 'اى':
            if after.base == 'م' and l.base == 'ب':
                tag(l.word, l.span(), MERGE, 'ba')  # 11:42; the mim keeps its own ghunnah
            elif l.base == 'ل' and after.word == l.word:
                if after.base != 'ل':
                    tag(l.word, l.span(), SILENT)
            else:
                tag(l.word, l.span(), MERGE)
            continue

        # (An ayah's first letter is doubled only by the ayah before it.)
        if l.base in 'نم' and l.has(SHADDA) and i and id(l) not in received:
            # The tanween above keeps its own colour.
            tag(l.word, [p for p in l.span() if not any(p in f[1] and f[0] == l.word for f in found[-2:])], GHUNNAH)
        stopped = final and (ends or all(x.base in SMALL_WAW + SMALL_YEH for x in all_[i + 1:])) and not l.has(AN)
        if l.base in BOUNCING and (l.has(CLEAR) or l.bare and ends or stopped and not l.has(DAGGER)):
            tag(l.word, l.span(), QALQALAH)

    for i, l in enumerate(all_):
        full = l.span() + l.span(DAGGER)
        if l.base in ALWAYS_HEAVY:
            tag(l.word, full, HEAVY)
        elif l.base == 'ر' and heavy_ra(all_, i, words):
            tag(l.word, full, HEAVY_RA)
        elif l.base == 'ل' and l.has(SHADDA) and is_allah(words[l.word]) and all_[i - 1].base == 'ل' and i + 1 < n and all_[i + 1].base == 'ه' \
                and sound_before(all_, i) != KASRA:
            tag(l.word, all_[i - 1].span() + full, HEAVY_LAM)
    return found


def sound_before(all_, i):
    """The short vowel heard last before letter i, where words are joined. Fatha at the start, as in Allah."""
    for x in reversed(all_[:i]):
        if x.has(NOT_SAID) or x.base == WASL:
            continue
        if x.has(TANWEEN + TANWEEN_JOINED):
            return KASRA  # the nun of the tanween is given an i before a joined word
        if x.vowel or x.has(DAGGER):
            return x.vowel or FATHA
    return FATHA


def heavy_ra(all_, i, words):
    """Whether this ra is heavy: by its own vowel, or by what comes before it when it has none or loses it at the stop."""
    l, after = all_[i], all_[i + 1] if i + 1 < len(all_) else None
    if LEANING in words[l.word] and l.has(DAGGER) or l.base == 'ر' and words[l.word].startswith('مَجۡر۪'):
        return False
    rest = [x for x in all_[i + 1:] if x.base not in SMALL_WAW + SMALL_YEH and not x.has(NOT_SAID)]
    stopped = not rest and not l.has(AN)
    if not stopped:
        if l.vowel or l.has(TANWEEN + TANWEEN_JOINED + DAGGER):
            return l.vowel != KASRA and not l.has('\u064D\u0656')
    before = [x for x in all_[:i] if not x.has(NOT_SAID)]
    if stopped and before and before[-1].word == l.word:
        x = before[-1]
        if x.base in 'يى' and not x.vowel and not x.has(DAGGER) or x.base == HIGH_YEH:
            return False  # after a ya without a vowel, as in khayr and qadir
    if before and before[-1].base == WASL:
        return True  # the vowel before it only joins the words
    if sound_before(all_, i) != KASRA:
        return True
    return bool(not stopped and after and after.word == l.word and after.base in ALWAYS_HEAVY and after.vowel != KASRA)


def load(name):
    with open(os.path.join(FOLDER, name), encoding='utf-8') as f:
        return json.load(f)


def ayat():
    """(surah, ayah, first word's number, Uthmani words, Indo-Pak words), without the ayah-end signs."""
    text, hafs = load('mushaf-text.json'), load('mushaf-madinah-words.json')['hafs']
    verses = text['verses']
    for i, (s, a, first) in enumerate(verses):
        end = verses[i + 1][2] if i + 1 < len(verses) else len(hafs) + 1
        yield s, a, first, hafs[first - 1:end - 2], text['words'][first - 1:end - 2]


def is_spelled(words):
    return MADDAH[0] in words[0] and not any(m in words[0] for m in FATHA + DAMMA + KASRA) or words[0].strip('۞ ') == 'طه'


def is_allah(word):
    plain = ''.join(ch for ch in word if 0x0621 <= ord(ch) <= 0x064A or ch == WASL)
    return plain.endswith('لله') or plain.endswith('للهم')


# The Indo-Pak spelling writes long vowels with these where the other may write a letter, or the other way round.
LONG = {DAGGER: 'ا', '\u0656': 'ي', '\u0657': 'و'}
SMALL_NUN_ALIF = '\uF61F'                    # an alif with the small nun that joins a tanween to it
ALIKE = {WASL: 'ا', 'أ': 'ا', 'إ': 'ا', 'آ': 'ا', 'ی': 'ي', 'ى': 'ي', 'ئ': 'ي', 'ؤ': 'و', SMALL_WAW: 'و', SMALL_YEH: 'ي',
         HIGH_YEH: 'ي', HIGH_NUN: 'ن', SMALL_NUN_ALIF: 'ا', 'ء': 'ء', TATWEEL: 'ء'}


class Piece:
    """A letter, or a small sign that stands for a long vowel."""
    def __init__(self, word, place, base, sign):
        self.word, self.place, self.base, self.sign, self.marks, self.at = word, place, base, sign, '', []
        self.line = word  # the word it lines up with in the other spelling

    @property
    def kind(self):
        return LONG[self.base] if self.sign else ALIKE.get(self.base, self.base)


def pieces(words, indo):
    out = []
    for w, word in enumerate(words):
        ended = False
        letter = None
        for i, ch in enumerate(word):
            if ch == ' ' and indo and letter:
                ended = True  # what follows the space are pause signs
            is_letter = 0x0621 <= ord(ch) <= 0x064A or ch in 'ی' + WASL + SMALL_WAW + SMALL_YEH + HIGH_YEH + HIGH_NUN + SMALL_NUN_ALIF
            if indo and ch in SMALL_WAW + SMALL_YEH:
                is_letter = False
            if ch == TATWEEL and indo and not any(m in HAMZA_ABOVE for m in word[i + 1:i + 4]):
                continue  # only stretches the line
            if ch in HIGH_YEH + HIGH_NUN and letter and letter.base == TATWEEL and letter.place == i - 1:
                letter.base = ch
                letter.marks += ' '
                letter.at.append(i)
                continue
            if is_letter:
                letter = Piece(w, i, ch, False)
                out.append(letter)
                ended = False
            elif ch in (LONG if indo else DAGGER) and letter:
                out.append(Piece(w, i, ch, True))
            elif letter and not ended:
                if ch in SIGNS and not (indo and ch == '\u06E4'):
                    continue
                # A sign over a small long vowel belongs to it.
                owner = out[-1] if out[-1].sign and ch in '\u0653\u06E4' else letter
                owner.marks += ch
                owner.at.append(i)
    # The Indo-Pak spelling writes a small alif before the letter it stands on, the other after it.
    for i in range(len(out) - 1):
        x, y = out[i], out[i + 1]
        if indo and x.sign and x.base == DAGGER and y.word == x.word and y.kind in 'وي' and not y.sign and not y.marks \
                and not (i + 2 < len(out) and out[i + 2].sign and out[i + 2].word == y.word):
            out[i], out[i + 1] = y, x
    # In three ayat the other spelling counts two words as one.
    if not indo:
        for w, word in enumerate(words):
            if word.startswith('بَعۡدَ ') or word == '' and w != len(words) - 1:
                for x in out:
                    x.line += x.word > w or x.word == w and x.place > word.index(' ')
    return out


def line_up(a, b):
    """Pairs of pieces that are the same letter in the two spellings."""
    def cost(x, y):
        return letter_cost(x, y) + (3 if x.line != y.word else 0)

    def letter_cost(x, y):
        if x.kind == y.kind:
            return 0 if x.sign == y.sign else 0.3
        if x.kind in 'اويء' and y.kind in 'اويء':
            return 1.1
        return 5
    n, m = len(a), len(b)
    best = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(n + 1):
        lo = max(0, i - 60) if i else 0
        for j in range(m + 1):
            if not i or not j:
                best[i][j] = (i + j) * 1.0
            elif abs(i - j) > 60:
                best[i][j] = 1e9
            else:
                best[i][j] = min(best[i - 1][j - 1] + cost(a[i - 1], b[j - 1]), best[i - 1][j] + 1, best[i][j - 1] + 1)
    pairs, i, j = {}, n, m
    while i and j:
        if best[i][j] == best[i - 1][j - 1] + cost(a[i - 1], b[j - 1]):
            pairs[id(a[i - 1])] = b[j - 1]
            i, j = i - 1, j - 1
        elif best[i][j] == best[i - 1][j] + 1:
            i -= 1
        else:
            j -= 1
    return pairs


TANWEEN_SMALL_MIM = SMALL_MIM + '\uF65D\uF64B'


def carried(found, hafs, indo, doubts):
    """The same rules on the Indo-Pak words."""
    a, b = pieces(hafs, False), pieces(indo, True)
    pairs = line_up(a, b)
    where = {}
    for x in a:
        for place in [x.place] + x.at:
            where[(x.word, place)] = x
    out, last = [], b[-1]

    def full(y):
        return [y.place] + y.at

    for w, places, rule, note in found:
        xs = []
        for place in places:
            x = where.get((w, place))
            if x and x not in xs:
                xs.append(x)
        ys = [pairs[id(x)] for x in xs if id(x) in pairs]
        if not ys and note == 'nun' and places[0] and xs and xs[0].place not in places:
            # The hamza that carries the tanween is one with the alif here.
            ys = [y for y in b if y.word == xs[0].line and any(m in y.marks for m in TANWEEN)]
        doubt = None
        if not ys:
            # Letters only one spelling writes: nothing to colour when they are silent.
            if rule != SILENT:
                doubts.append((rule, 'no letter', hafs[w]))
            continue
        y = ys[0]
        if rule == SILENT:
            if any(m in y.marks for m in FATHA + DAMMA + KASRA + SHADDA + '\u0652') or y.base == SMALL_NUN_ALIF or y.sign:
                continue  # said here, as after a pause
            if y.kind not in 'الوي':
                doubt = 'odd silent letter'
            spots = full(y)
        elif rule in (NATURAL, JOINED, SEPARATED, NECESSARY, STOP):
            for y in list(ys):  # the small alif and the letter it stands on
                at = b.index(y)
                for z in b[max(0, at - 1):at] + b[at + 1:at + 2]:
                    if z not in ys and z.word == y.word and (z.sign and z.base == DAGGER and not y.sign and (not is_spelled(hafs) or b.index(z) > at)
                                            or y.sign and y.base == DAGGER and z.kind in 'وي' and not z.marks and b.index(z) < at):
                        ys.append(z)
            if rule == SEPARATED and not any(MADDAH in y.marks or '\u06E4' in y.marks for y in ys):
                rule = NATURAL  # this print pauses here, so it is not made longer
            spots = [p for y in ys for p in full(y)]
            if rule in (JOINED, SEPARATED) and not any(('\u0653' if rule == JOINED else '\u06E4') in y.marks for y in ys):
                doubt = 'other sign of length'
            elif not all(y.sign or y.kind in 'اوي' for y in ys) and not is_spelled(hafs):
                doubt = 'not a long vowel'
            elif rule != STOP and any(m in y.marks for y in ys for m in FATHA + DAMMA + KASRA) and not any(y.sign for y in ys):
                doubt = 'long vowel with a short one'
        elif xs[0].place not in places:  # a tanween
            spots = [p for m, p in zip(y.marks, y.at) if m in TANWEEN + TANWEEN_SMALL_MIM]
            if not spots:
                doubt = 'no tanween'
        else:
            spots = full(y)
            if rule in (HEAVY, HEAVY_RA, HEAVY_LAM):
                ys = [y for y in ys if y.sign or y.kind not in 'اوي']  # not a full alif where the other spelling has a small one
                at = b.index(ys[-1])  # with the small alif that carries the heavy sound on
                if b[at + 1:at + 2] and b[at + 1].sign and b[at + 1].base == DAGGER and b[at + 1].word == y.word and b[at + 1] not in ys:
                    ys.append(b[at + 1])
                spots = [p for y in ys for p in full(y)]
            want = {HEAVY: ALWAYS_HEAVY, HEAVY_RA: 'ر', HEAVY_LAM: 'ل', QALQALAH: BOUNCING, GHUNNAH: 'نم', IQLAB: 'ن', IKHFA: 'نم'}.get(rule)
            if want and y.kind not in want:
                doubt = 'odd letter'
            elif rule == GHUNNAH and SHADDA not in y.marks:
                doubt = 'not doubled'
            elif rule in (IKHFA, IQLAB) and any(m in y.marks for m in FATHA + DAMMA + KASRA):
                continue  # 21:88, where this print writes the nun as a sign of its own
        if doubt:
            doubts.append((rule, doubt, hafs[w], indo[y.word]))
        if spots:
            out.append((y.word, tuple(sorted(spots)), rule, note))

    # The long vowel of Allah, which the other spelling leaves out.
    rest = [f for f in out if f[2] not in (HEAVY, HEAVY_RA, HEAVY_LAM)]
    for i, y in enumerate(b):
        if y.sign and is_allah(indo[y.word]) and y.base == DAGGER and not any(y.word == f[0] and y.place in f[1] for f in rest):
            at_stop = y.word == len(indo) - 1 and b[-1].base == 'ه'
            out.append((y.word, tuple(sorted(full(y))), STOP if at_stop else NATURAL, ''))
        elif MADDAH in y.marks and i + 1 < len(b) and b[i + 1].kind == 'ء' and not any(y.word == f[0] and y.place in f[1] for f in rest):
            out.append((y.word, tuple(sorted(full(y))), JOINED, ''))  # 17:7, where the other spelling leaves the letter out
        elif (y.sign or MADDAH in y.marks or '\u06E4' in y.marks) and not any(y.word == f[0] and y.place in f[1] for f in rest):
            doubts.append(('-', 'long vowel left plain', indo[y.word], ''))
    return sorted(out)


# What the app's sound list calls each rule: its kind, and for a madd its type.
KINDS = ['madd', QALQALAH, IKHFA, IQLAB, GHUNNAH, MERGE_NASAL, 'shadda', MERGE]
MADDS = ['', NATURAL, SEPARATED, JOINED, JOINED, NECESSARY, STOP, STOP, NATURAL, STOP]


def heard(cache={}):
    """For each ayah, each word's rules in the sound list."""
    for s in range(1, 115):
        d = load(f'recite-sounds/recite-{s:03}.json')
        k = 0
        for a, words in enumerate(d['ayat'], 1):
            out = []
            for i in range(len(words)):
                form = d['forms'][k][(i > 0) * 2 + (i + 1 < len(words))]
                k += 1
                got = []
                for u in d['pieces'][form][1]:
                    kind = KINDS[u[2]]
                    if kind != 'shadda':
                        got.append(MADDS[u[5]] if kind == 'madd' else kind)
                out.append(got)
            yield s, a, words, out


def as_heard(found, count):
    """The rules found, put the way the sound list puts them: a merged nun is on the word it merges into."""
    by = [collections.Counter() for _ in range(count + 1)]
    for w, places, rule, note in found:
        if rule in (SILENT, HEAVY, HEAVY_RA, HEAVY_LAM) or rule == MERGE_NASAL and note in ('nun', 'first mim') or note == 'ba':
            continue
        if rule == MERGE:
            w = w + 1
        elif rule == MERGE_NASAL and note == 'mim':
            rule = GHUNNAH
        elif rule == IKHFA and note == 'mim':
            rule = IQLAB
        by[w][rule] += 1
    return by


def check():
    differs, seen, unsure = collections.defaultdict(list), collections.Counter(), []
    for (s, a, first, hafs, indo), (_, _, sw, sounds) in zip(ayat(), heard()):
        found = rules(hafs, is_spelled(hafs))
        for w, places, r, note in found:
            seen[r] += 1
            if r == '?':
                unsure.append((s, a, hafs[w]))
        if len(sw) != len(hafs):
            print('words differ', s, a)
            continue
        by = as_heard(found, len(hafs))
        for w in range(len(hafs)):
            mine, theirs = by[w], collections.Counter(sounds[w])
            if theirs - mine and is_allah(hafs[w]):
                theirs -= collections.Counter({NATURAL: 1})  # this spelling leaves out the long vowel of Allah
            if mine != theirs:
                differs[''.join(sorted((mine - theirs).elements())) + ' / ' + ''.join(sorted((theirs - mine).elements()))].append((s, a, w, hafs[w], hafs[w + 1] if w + 1 < len(hafs) else '.'))
    print(dict(seen)); print('unsure', len(unsure), unsure[:12])
    print('words that differ', sum(map(len, differs.values())))
    for k, v in sorted(differs.items(), key=lambda x: -len(x[1]))[:45]:
        print(f'{k:14} {len(v):6}', *[f'{s}:{a}:{w + 1} {x} {y} |' for s, a, w, x, y in v[:6]])


def both(ayah):
    """An ayah's rules in the two spellings, and what was doubtful."""
    s, a, first, hafs, indo = ayah
    found, doubts = rules(hafs, is_spelled(hafs)), []
    return first, found, carried(found, hafs, indo, doubts), [d + (f'{s}:{a}',) for d in doubts]


def in_file(rule, note):
    if rule == IKHFA and note == 'mim':
        return MIM_IKHFA
    if rule == MERGE_NASAL and note.endswith('mim'):
        return MIM_MERGE
    if rule == MERGE and note != 'nun':
        return LETTER_MERGE
    return rule


def write(made):
    """tajweed.json: the different ways a word can be coloured, and which one each word has in each spelling (by its number
    in the mushaf's words, counted from 1). A way is "H0:1 S4:2": rule H on 1 character from 0, rule S on 2 from 4. The
    heavy letters come first and may lie under another rule, which is drawn over them."""
    texts = {'hafs': load('mushaf-madinah-words.json')['hafs'], 'indopak': load('mushaf-text.json')['words']}
    count = len(texts['hafs'])
    ways, places = {'': 0}, {'hafs': [0] * count, 'indopak': [0] * count}
    for first, hafs, indo, _ in made:
        for name, found in (('hafs', hafs), ('indopak', indo)):
            words, under = collections.defaultdict(dict), collections.defaultdict(dict)
            # The shorter one wins, as where a doubled letter also carries a tanween.
            for w, spots, rule, note in sorted(found, key=lambda f: -len(f[1])):
                (under if rule in (HEAVY, HEAVY_RA, HEAVY_LAM) else words)[w].update(dict.fromkeys(spots, in_file(rule, note)))
            for w in sorted(set(words) | set(under)):
                colours = words[w]
                # The font sets the small mim of an iqlab and a pause sign after it as one, so they share a colour.
                word = texts[name][first - 1 + w]
                for i in list(colours):
                    if name == 'hafs' and word[i] == '\u06ED' and word[i + 1:i + 2] == '\u06DA':
                        colours[i + 1] = colours[i]
                runs = []
                for layer in (under[w], colours):
                    for i in sorted(layer):
                        if runs and runs[-1][0] == layer[i] and runs[-1][1] + runs[-1][2] == i:
                            runs[-1][2] += 1
                        else:
                            runs.append([layer[i], i, 1])
                way = ' '.join(f'{r}{i}:{n}' for r, i, n in runs)
                places[name][first - 1 + w] = ways.setdefault(way, len(ways))
    path = os.path.join(FOLDER, 'tajweed.json')
    with open(path, 'w', encoding='utf-8') as f:
        json.dump({'ways': list(ways), **places}, f, separators=(',', ':'))
    print('written', len(ways), 'ways', os.path.getsize(path) // 1000, 'KB')


def check_carried(made):
    doubts = []
    count = collections.Counter()
    for first, _, indo, d in made:
        count.update(f[2] for f in indo)
        doubts += d
    print('Indo-Pak', dict(count), 'doubts', len(doubts))
    by = collections.defaultdict(list)
    for d in doubts:
        by[d[:2]].append(d[2:])
    for k, v in sorted(by.items(), key=lambda x: -len(x[1])):
        print(*k, len(v), v[:7])


if __name__ == '__main__':
    check()
    with Pool(4) as pool:
        made = pool.map(both, ayat(), chunksize=60)
    check_carried(made)
    write(made)
