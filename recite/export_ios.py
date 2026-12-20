"""Writes what the iPhone app needs to check recitations by itself: for every surah, its words and how each sounds.

A phrase sounds like its words put together, each depending only on whether a word comes right before and after it.
So each word is saved in four forms: alone, first of a breath, last of a breath, and in the middle.

  python export_ios.py OUT_FOLDER          (needs the same setup as server.py)
"""
import json
import os
import random
import sys
from multiprocessing import Pool

from checker import imam
from follower import BASMALA, ISTIADHA, surah

KINDS = ['madd', 'qalqalah', 'ikhfa', 'iqlab', 'ghunnah', 'idgham_ghunnah', 'shadda', 'idgham']
RULES = [''] + list(imam.MADD)


def piece(before, word, after):
    """How a word sounds between these neighbours (None: a breath starts or ends there), and its tajweed units."""
    context = [w for w in (before, word, after) if w is not None]
    k = int(before is not None)
    ref = imam.expected(context)
    s, e = ref.spans[k]
    units = [[u.s - s, u.e - s, KINDS.index(u.kind), u.word - k, u.golden, RULES.index(u.rule), u.char]
             for u in ref.units if s <= u.s < e]
    return ref.phonemes[s:e], units


def export(number):
    ayat, pieces, seen = surah(number), [], {}

    def save(*context):
        if context not in seen:
            made = piece(*context)
            key = json.dumps(made)
            if key not in seen:
                seen[key] = len(pieces)
                pieces.append(made)
            seen[context] = seen[key]
        return seen[context]

    def forms(words):
        return [[save(None, w, None), save(None, w, after), save(before, w, None), save(before, w, after)]
                for before, w, after in zip([None] + words[:-1], words, words[1:] + [None])]

    words = [w for a in ayat for w in a]
    joins = []  # for each ayah: its first word after the opening, and the opening's last word before it
    for ayah in ayat:
        opening = ISTIADHA if ayah == BASMALA else ISTIADHA + BASMALA
        second = ayah[1] if len(ayah) > 1 else None
        if second is None:
            at = sum(len(a) for a in ayat[:ayat.index(ayah)]) if ayat.count(ayah) == 1 else None
            if at is None:
                at = next(sum(len(a) for a in ayat[:i]) for i in range(len(joins), len(ayat)))
            second = words[at + 1] if at + 1 < len(words) else None
        joins.append([save(opening[-1], ayah[0], None), save(opening[-1], ayah[0], second),
                      save(None, opening[-1], ayah[0]), save(opening[-2], opening[-1], ayah[0])])
    return number, {'ayat': ayat, 'forms': forms(words), 'opening': forms(ISTIADHA + BASMALA),
                    'isBasmala': [int(a == BASMALA) for a in ayat], 'joins': joins, 'pieces': pieces}


def build(data, first, a, b):
    """The same putting together as the app does: words a..<b of the opening and the surah from ayah `first`."""
    opening = data['opening'][:5] if data['isBasmala'][first] else data['opening']
    skipped = sum(map(len, data['ayat'][:first]))
    text, units = '', []
    for i in range(a, b):
        before, after = i > a, i + 1 < b
        if i < len(opening):
            form = opening[i][before * 2 + after]
            if i == len(opening) - 1 and after:
                form = data['joins'][first][2 + before]
        else:
            form = data['forms'][skipped + i - len(opening)][before * 2 + after]
            if i == len(opening) and before:
                form = data['joins'][first][int(after)]
        sound, marks = data['pieces'][form]
        units += [(s + len(text), e + len(text), KINDS[k], i - a + w, g, RULES[r], c) for s, e, k, w, g, r, c in marks]
        text += sound
    return text, units


def check(job):
    """Random phrases, put together and compared with the real thing."""
    number, data, tries = job
    pick, wrong = random.Random(number), 0
    for _ in range(tries):
        first = pick.randrange(len(data['ayat']))
        ayat = data['ayat'][first:first + 8]
        words = ISTIADHA + ([] if data['isBasmala'][first] else BASMALA) + [w for a in ayat for w in a]
        a = pick.randrange(len(words))
        b = min(len(words), a + pick.randint(1, 14))
        ref = imam.expected(words[a:b])
        want = [(u.s, u.e, u.kind, u.word, u.golden, u.rule, u.char) for u in ref.units]
        wrong += build(data, first, a, b) != (ref.phonemes, want)
    return wrong


if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    with Pool() as pool:
        made = dict(pool.imap_unordered(export, sorted(range(1, 115), key=lambda n: -len(surah(n)))))
        for number, data in made.items():
            with open(os.path.join(out, f'recite-{number:03}.json'), 'w', encoding='utf-8') as f:
                json.dump(data, f, ensure_ascii=False, separators=(',', ':'))
        wrong = sum(pool.imap_unordered(check, [(n, d, 400) for n, d in made.items()]))
    print(f'{len(made)} surahs, {114 * 400} phrases checked, {wrong} wrong')
    sys.exit(wrong > 0)
