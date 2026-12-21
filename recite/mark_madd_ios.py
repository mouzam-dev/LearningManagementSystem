"""Adds the madd and qalqalah units to the files export_ios.py wrote, which come out without them.

The script of each word already has every length written out (Hafs, with a munfasil and muttasil of 4), so the rule
follows from the length and from what comes next. It also corrects the soft madd (lin) of يَوْم at a stop, which was
taken for an idgham with ghunnah. Running it twice changes nothing.

  python mark_madd_ios.py ../ios/Daura/Resources/recite-sounds          (needs nothing but Python)
"""
import collections
import glob
import json
import os
import re
import sys

MADD, QALQALAH, IDGHAM_GHUNNAH = 0, 1, 5  # as KINDS in export_ios.py
# As Madd in the app's SurahSounds.swift.
NATURAL, SEPARATED, JOINED, JOINED_AT_STOP, NECESSARY, BEFORE_STOP, SOFT, BADAL, SOFT_LETTER = range(1, 10)
LONG, VOWELS = 'اۥۦ', 'َُِ'
# يَـٰٓأَيُّهَا and هَـٰٓؤُلَآءِ are written as one word but are two, so their madd is a separated one. Not هَآؤُمُ.
TWO_WORDS = re.compile('(?:[وف]َ)?(?:يَاااا|هَاااا(?!ءُمُ))ء')


def rule(sounds, i, j):
    """The madd of the run of one sound at i..<j, or None."""
    c, length, end = sounds[i], j - i, j == len(sounds)
    before, after = sounds[:i], sounds[j:]
    if c in LONG:
        if length == 6:
            return NECESSARY
        if length == 2:
            return BADAL if len(before) >= 2 and before[-2] == 'ء' and before[-1] in VOWELS else NATURAL
        if end:
            return SEPARATED
        if after[0] == 'ء':
            first = TWO_WORDS.match(sounds)
            return SEPARATED if first and first.end() - 1 == j else JOINED_AT_STOP if after == 'ء' else JOINED
        return BEFORE_STOP
    if c in 'وي' and before.endswith('َ'):
        return {3: SOFT, 5: SOFT_LETTER}.get(length)  # 5: the letter ʿayn that opens a surah
    return None


def mark(sounds, units):
    units = [u for u in units if u[2] not in (MADD, QALQALAH)]
    for run in re.finditer(r'(.)\1*', sounds):
        i, j = run.span()
        found = rule(sounds, i, j)
        if found:
            units = [u for u in units if not (u[2] == IDGHAM_GHUNNAH and u[0] == i)]
            units.append([i, j, MADD, 0, j - i + (found in (SOFT, SOFT_LETTER)), found, sounds[i]])
        elif run[1] == 'ڇ':
            units.append([i, j, QALQALAH, 0, 0, 0, 'ڇ'])
    return sorted(units, key=lambda u: u[0])


if __name__ == '__main__':
    total = collections.Counter()
    for path in glob.glob(os.path.join(sys.argv[1], 'recite-*.json')):
        with open(path, encoding='utf-8') as f:
            data = json.load(f)
        for piece in data['pieces']:
            piece[1] = mark(*piece)
            total.update((u[2], u[5]) for u in piece[1])
        with open(path, 'w', encoding='utf-8') as f:
            json.dump(data, f, ensure_ascii=False, separators=(',', ':'))
    print(sorted(total.items()))
