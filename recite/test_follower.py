"""Self-check: python test_follower.py (streams recitations from everyayah.com in 0.3 s pieces, like the page does)."""
import copy
import io
import urllib.request
from functools import lru_cache

import numpy as np

from faster_whisper.audio import decode_audio

from checker import RATE
from follower import Follower, surah

URL = 'https://everyayah.com/data/Husary_64kbps/{:03}{:03}.mp3'
AYAT = surah(1)


@lru_cache(maxsize=None)
def clip(surah, ayah):
    return decode_audio(io.BytesIO(urllib.request.urlopen(URL.format(surah, ayah), timeout=30).read()), sampling_rate=RATE)


quiet = np.zeros(2 * RATE, np.float32)


def recite(order, ayat=AYAT, start=0):
    f, marks, step = Follower(ayat, start), [], int(0.3 * RATE)
    audio = np.concatenate([clip(*a) if isinstance(a, tuple) else clip(1, a) for a in order] + [quiet])
    for i in range(0, len(audio), step):
        r = f.feed(audio[i:i + step])
        marks += [w['level'] for w in r['words'] if w['level'] in ('maybe', 'likely')]
        if r['state'] != 'listening':
            break
    return r['state'], r['done'], marks


def expect(got, want):
    assert got[:len(want)] == want, f'expected {want}, got {got}'


expect(recite(range(1, 8)), ('finished', 29, []))
expect(recite([1, 2, 3, 3, 4, 5, 6, 7]), ('finished', 29, []))  # an ayah repeated
expect(recite([7], start=24), ('finished', 29, []))  # going on from the start of the ayah after a mistake
expect(recite([1, 2, 3, 5, 6, 7]), ('mistake', 10))  # ayah 4 skipped

# Expect "an'amtu" while the reciter says "an'amta": the same gap as a student swapping the vowel.
wrong = copy.deepcopy(AYAT)
wrong[6][2] = wrong[6][2].replace('تَ', 'تُ')
expect(recite(range(1, 8), wrong), ('mistake', 22))

# An-Naba: the basmala first, a very short word before a long one, and starting from a later ayah.
naba = surah(78)[:3]
expect(recite([(1, 1), (78, 1), (78, 2), (78, 3)], naba), ('finished', 9, []))
expect(recite([(78, 2), (78, 3)], naba, start=2), ('finished', 9, []))

f = Follower(AYAT)
assert all(f.feed(quiet[:RATE])['done'] == 0 for _ in range(10)), 'silence was accepted'
print('ok')
