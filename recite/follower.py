"""Follow a continuous recitation word by word and stop at the first clear mistake."""
import re
from functools import lru_cache

import numpy as np
from Levenshtein import distance
from quran_transcript import Aya

from checker import LIKELY, MAYBE, RATE, hear, imam, likelihood

TEXT = Aya(1, 1)  # loading the text is slow, so load it once


def surah(number):
    """Every ayah as a list of words."""
    TEXT.set(number, 1)
    count = TEXT.get().num_ayat_in_sura
    ayat = []
    for ayah in range(1, count + 1):
        TEXT.set(number, ayah)
        ayat.append(TEXT.get().uthmani.split(' '))
    return ayat


ISTIADHA = 'أَعُوذُ بِٱللَّهِ مِنَ ٱلشَّيْطَٰنِ ٱلرَّجِيمِ'.split(' ')
BASMALA = surah(1)[0]  # both may be said before any ayah and are never judged
AFTER = 4        # sounds heard after a word before it is judged, so it is never judged half-said
QUIET = 0.8      # seconds of silence that end the last word
BACK = 10        # words a reciter may go back to repeat
WINDOW = 10      # seconds of audio kept before older, finished words are dropped
LONGEST = 28     # seconds the model can take in, less a margin
KEEP = 2         # finished words kept in front of the window, so the next word is heard in context
LOST = 0.5       # share of sounds that may differ before we say we cannot follow


@lru_cache(maxsize=4096)
def phrase(words):
    return imam.expected(list(words))


def brief(text):
    """Without lengths: quick reciters hold a madd for less than the written count, and that is not another word."""
    return re.sub(r'(.)\1+', r'\1', text)


@lru_cache(maxsize=8192)
def sounds(words):
    return brief(phrase(words).phonemes)


def apart(expected, heard):
    """How many sounds differ, when the last word may be only half said."""
    n = len(heard)
    return min(distance(expected, heard), *(distance(expected[:cut], heard) + 1 for cut in range(max(0, n - 4), n + 2)))


def align(words, stops, starts, heard, pauses=()):
    """Which words were recited so far, with stops and repeats: [(from, to), ...] and the share of sounds that differ.
    stops: positions where an ayah ends. starts: words the recitation may begin from.
    heard: without lengths, like pauses: the places in it where the reciter was silent."""
    limit = min(len(words), max(starts) + len(heard) // 3 + 3)

    def cost(parts):
        text, penalty = '', 0
        for n, (a, b) in enumerate(parts):
            if n:
                k = parts[n - 1][1]
                # Going back: the nearest place with these words. Stopping at the end of an ayah is usual; elsewhere we need to hear the silence, or 3 sounds must prove it.
                silent = any(abs(len(text) - p) <= 4 for p in pauses)
                penalty += 3 + 0.1 * (k - a) if a < k else -1 if k in stops else 0.5 if silent else 3
            text += sounds(tuple(words[a:b]))
        return apart(brief(text), heard) + penalty

    best = min(([(a, b)] for a in starts for b in range(a + 1, limit + 1)), key=cost)
    while True:
        options = []
        for i, (a, b) in enumerate(best):
            last = i == len(best) - 1
            for k in range(a + 1, b + 1):
                for j in range(max(0, k - BACK), k + 1):
                    for end in range(j + 1, limit + 1) if last else [b]:
                        if j < end:
                            options.append(best[:i] + [(a, k), (j, end)] + best[i + 1:])
        new = min(options, key=cost, default=best)
        if cost(new) >= cost(best):
            return best, apart(brief(''.join(sounds(tuple(words[a:b])) for a, b in best)), heard) / len(heard)
        best = new


class Follower:
    """feed() audio as it arrives; each call returns {done, at, words, state}.
    done: words judged so far. at: the word being recited now, a little ahead of that.
    state: listening, mistake (stopped at words[-1]), lost (cannot match the audio), finished."""

    def __init__(self, ayat, start=0, strict=False):
        """strict: also stop at words that are only doubtful (memorising), not just clear mistakes.
        start: the word to begin from. At the start of an ayah the isti'adha and basmala may come first;
        elsewhere a reciter may go on from the start of that ayah or a few words back."""
        first = 0  # the ayah that holds the start word
        while start >= len(ayat[first]) + sum(map(len, ayat[:first])):
            first += 1
        skipped = sum(map(len, ayat[:first]))
        basmala = [] if ayat[first] == BASMALA else BASMALA
        intro = len(ISTIADHA) + len(basmala)
        self.words = ISTIADHA + basmala + [w for a in ayat[first:] for w in a]
        self.stops = {len(ISTIADHA), intro}
        for a in ayat[first:]:
            self.stops.add(max(self.stops) + len(a))
        self.intro, self.before = intro, skipped - intro
        self.done = self.at = start - self.before
        if start == skipped:
            self.starts = sorted({0, len(ISTIADHA), intro})
        else:
            self.starts = sorted({intro, *range(max(intro, self.done - BACK), self.done + 1)})
        self.audio = np.zeros(0, np.float32)
        self.suspect = None
        self.misses = 0
        self.strict = strict

    def feed(self, chunk):
        self.audio = np.concatenate([self.audio, chunk])
        state, judged = 'listening', []
        if len(self.audio) >= RATE:
            state, judged = self._judge()
        return {'state': state, 'done': self.done + self.before, 'at': max(self.at, self.intro) + self.before,
                'words': [{**w, 'index': w['index'] + self.before} for w in judged]}

    def _judge(self):
        if len(self.audio) > LONGEST * RATE:
            return 'lost', []
        heard, probs, times, lp = hear(self.audio)
        if len(heard) < AFTER:
            self.audio = self.audio[-2 * RATE:]  # nothing recited yet
            return 'listening', []
        parts, differ = align(self.words, self.stops, self.starts, brief(heard), self._pauses(heard, times))
        if len(heard) >= 12 and differ > LOST:
            self.misses += 1
            return ('lost' if self.misses >= 4 else 'listening'), []
        self.misses = 0
        reached = parts[-1][1] - 1
        if not self.at - 2 <= reached < self.at:  # one or two words back is doubt, not a repeat: hold still
            self.at = reached
        ref = imam._join([(phrase(tuple(self.words[a:b])), a) for a, b in parts])
        said = imam.listen(ref, heard, heard_probs=probs, heard_times=times, min_prob=0.3, langs=('en',))
        at = imam._boundaries(ref.phonemes, heard)
        quiet = self._quiet(len(self.audio) / RATE - times[-1])
        if quiet:  # a long pause must not fill the window
            self.audio = self.audio[:int((times[-1] + 2) * RATE)]
        judged, suspect = [], None
        for k, w in enumerate(said):
            start, end = ref.spans[k]
            if w['index'] != self.done or w['index'] in ref.index[k + 1:]:
                continue  # already judged, or said again later: judge the last time
            last = k == len(said) - 1
            complete = len(brief(heard[at[start]:at[end]])) >= 0.7 * len(brief(ref.phonemes[start:end]))
            # The last word may still be going on, and the first sounds of the next one can look like its mistakes.
            if not (quiet and complete if last else len(heard) - at[end] >= AFTER):
                break
            word = self._rate(w, ref, (start, end), at, heard, lp, breath=k == 0 or k - 1 in ref.ends)
            if word['level'] == 'likely':
                if self.suspect != w['index']:  # heard once: make sure with a little more audio
                    suspect = w['index']
                    break
                return 'mistake', self._skipped(parts, heard, differ) or judged + [word]
            judged.append(word)
            self.done += 1
        self.suspect = suspect
        if self.done == len(self.words):
            return 'finished', judged
        self._trim(ref, at, times, parts[-1][1])
        return 'listening', judged

    def _skipped(self, parts, heard, differ):
        """If leaving words out explains the audio clearly better, name the first missing word instead."""
        heard, a = brief(heard), parts[-1][0]
        before = ''.join(sounds(tuple(self.words[x:y])) for x, y in parts[:-1])
        gaps = [(apart(brief(before + sounds(tuple(self.words[a:p])) + sounds(tuple(self.words[q:end]))), heard), p, q)
                for p in range(max(a + 1, self.done - 1, self.intro), self.done + 2)
                for q in range(p + 1, min(len(self.words), p + 11))
                for end in range(q + 1, min(len(self.words), q + 8) + 1)]
        best, p, q = min(gaps, default=(len(heard), 0, 0))
        if best > differ * len(heard) - 2:
            return None
        self.done = p
        return [{'index': p, 'word': self.words[p], 'level': 'likely', 'notes': ['skipped: ' + ' '.join(self.words[p:q])]}]

    def _silent(self):
        """Per 0.1 s: did the sound really drop? A long madd also gives the model nothing new for a while."""
        blocks = self.audio[:len(self.audio) // 1600 * 1600].reshape(-1, 1600)
        level = np.sqrt((blocks ** 2).mean(1))
        return level < 0.25 * np.percentile(level, 75)

    def _quiet(self, unheard):
        return unheard >= QUIET and (unheard > 3 or self._silent()[-int(QUIET * 10):].mean() > 0.7)

    def _pauses(self, heard, times):
        silent, places, n = self._silent(), [], 1
        for i in range(1, len(heard)):
            if silent[max(0, int(times[i - 1] * 10)):int(times[i] * 10) + 1].sum() >= 3:
                places.append(n)
            n += heard[i] != heard[i - 1]
        return places

    def _rate(self, w, ref, span, at, heard, lp, breath):
        """The model's first guess flags many good learners, so a mistake counts only if it fits the audio clearly better than the right word."""
        serious = [n for n in w['notes'] if n['severity'] == 'jali']
        notes, level = [n for n in w['notes'] if n['severity'] != 'jali'], 'ok'
        if serious:
            # A madd or ghunnah held for less than its full count is not a wrong letter, so try shorter ones too.
            word = ref.phonemes[span[0]:span[1]]
            right = {re.sub(r'(.)\1{%d,}' % n, lambda m: m[1] * n, word) for n in (2, 4, 6)}
            gap = likelihood(lp, heard) - max(likelihood(lp, heard[:at[span[0]]] + w + heard[at[span[1]]:]) for w in right)
            if gap > MAYBE:
                # The first sounds after a breath are often clipped by the microphone: never stop for those alone.
                clipped = breath and all(n['rule'] != 'word' and n['pos'] < span[0] + imam.ONSET for n in serious)
                # Strict (memorising): any clear doubt stops too, but still never clipped first sounds.
                notes, level = serious, 'likely' if (gap > LIKELY or self.strict) and not clipped else 'maybe'
        if level == 'ok' and notes:
            level = 'tip'
        return {'index': w['index'], 'word': w['word'], 'level': level, 'notes': [n['msg']['en'] for n in notes]}

    def _trim(self, ref, at, times, reached):
        keep = min(self.done, reached - 1) - KEEP
        if len(self.audio) < WINDOW * RATE or keep not in ref.index:
            return
        k = len(ref.index) - 1 - ref.index[::-1].index(keep)
        cut = max(0.0, times[at[ref.spans[k][0]]] - 0.1)
        self.audio = self.audio[int(cut * RATE):]
        self.starts = [keep]
