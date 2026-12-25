#!/usr/bin/env python3
"""Makes core/content/src/main/assets/quran/tajweed-shapes.json from ios/Daura/Resources/tajweed.json.

tajweed.json says which characters of a word a rule falls on. Android shapes a word that is coloured in pieces piece by
piece, which moves marks off their letters, so the app draws such words from their outlines instead (TajweedInk.kt). This
file has the same words and rules, with places counted in outlines: 0 is the first contour of the word's leftmost glyph.

Needs `hb-shape` (brew install harfbuzz). Run it again whenever tajweed.json, a word or one of the two fonts changes; a
unit test says when that was forgotten.
"""
import hashlib, json, re, struct, subprocess, unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "ios/Daura/Resources"
OUT = ROOT / "android-native/core/content/src/main/assets/quran/tajweed-shapes.json"
SOURCES = ["tajweed.json", "mushaf-text.json", "mushaf-madinah-words.json", "IndoPakNastaleeq.ttf", "UthmanicHafs.ttf"]


def contours(font: Path) -> list[int]:
    """How many contours each glyph has that can be seen: Android leaves out those that are a single point."""
    data = font.read_bytes()
    tables = {}
    for i in range(struct.unpack(">H", data[4:6])[0]):
        tag, _, offset, size = struct.unpack(">4sLLL", data[12 + 16 * i:28 + 16 * i])
        tables[tag.decode()] = data[offset:offset + size]
    count = struct.unpack(">H", tables["maxp"][4:6])[0]
    long = struct.unpack(">h", tables["head"][50:52])[0]
    loca = struct.unpack(f">{count + 1}{'L' if long else 'H'}", tables["loca"][:(count + 1) * (4 if long else 2)])
    if not long: loca = [2 * at for at in loca]
    glyf = tables["glyf"]

    def of(glyph: int) -> int:
        if loca[glyph] == loca[glyph + 1]: return 0
        body = glyf[loca[glyph]:loca[glyph + 1]]
        number = struct.unpack(">h", body[:2])[0]
        if number >= 0:
            ends = struct.unpack(f">{number}H", body[10:10 + 2 * number])
            return sum(end - start >= 1 for start, end in zip((0, *(e + 1 for e in ends)), ends))
        at, total, more = 10, 0, True
        while more:
            flags, part = struct.unpack(">HH", body[at:at + 4])
            total += of(part)
            at += 4 + (4 if flags & 1 else 2) + (2 if flags & 8 else 4 if flags & 0x40 else 8 if flags & 0x80 else 0)
            more = bool(flags & 0x20)
        return total

    return [of(glyph) for glyph in range(count)]


# لا: Indo-Pak draws it as one glyph, and so it stays. The font's other joined pairs, such as فی, are drawn as single letters
# in coloured words, so that each can have its own colour. `TajweedText.features` in the app and iOS have the same rule.
LAM_ALIF = re.compile("ل[\u064b-\u065f\u0670\u06d6-\u06ed]*[اأإآٱ]")
STRETCHED = "NJSAR"


def shape(font: Path, words: list[str], joined: bool) -> list[list[tuple[int, int]]]:
    """The glyphs of every word from left to right, each with the character it is from."""
    done = subprocess.run(["hb-shape", "--no-glyph-names", "--no-positions", "--no-advances", "--cluster-level=2", "--direction=rtl", "--script=arab", "--language=ar", *([] if joined else ["--features=-liga"]), str(font)],
                          input="\n".join(words) + "\n", capture_output=True, text=True, check=True).stdout.splitlines()
    assert len(done) == len(words), (len(done), len(words))
    return [[tuple(map(int, glyph.split("="))) for glyph in line.strip("[]").split("|") if glyph] for line in done]


def convert(word: str, way: str, glyphs: list[tuple[int, int]], parts: list[int]) -> tuple[str, int]:
    """The rules of a word, now by contour, and whether a rule fell on nothing that can be seen."""
    starts, total = [], 0
    for glyph, _ in glyphs:
        starts.append(total)
        total += parts[glyph]
    froms = sorted({at for _, at in glyphs})
    out, missed = [], 0
    for run in way.split():
        first, length = map(int, run[1:].split(":"))
        own = {at for at in range(first, first + length) if at in froms}
        for at in range(first, first + length):
            if at in froms or not froms: continue
            before = max((f for f in froms if f < at), default=None)
            # A mark drawn with the one before it, or with its letter.
            if unicodedata.category(word[at]) != "Lo": own |= {before} - {None}
            # The alif of لا: the pair is stretched as a whole, but a silent alif must not silence the ل.
            elif run[0] in STRETCHED and (pair := next((m for m in LAM_ALIF.finditer(word) if m.end() - 1 == at), None)): own.add(pair.start())
        hit = sorted(at for (glyph, its), start in zip(glyphs, starts) if its in own for at in range(start, start + parts[glyph]))
        if not hit: missed += 1
        begin = None
        for i, at in enumerate(hit):
            if begin is None: begin = at
            if i + 1 == len(hit) or hit[i + 1] != at + 1:
                out.append(f"{run[0]}{begin}:{at + 1 - begin}")
                begin = None
    return f"{total} " + " ".join(out) if out else str(total), missed


def main():
    rules = json.loads((RES / "tajweed.json").read_text())
    texts = {"indopak": json.loads((RES / "mushaf-text.json").read_text())["words"], "hafs": json.loads((RES / "mushaf-madinah-words.json").read_text())["hafs"]}
    fonts = {"indopak": RES / "IndoPakNastaleeq.ttf", "hafs": RES / "UthmanicHafs.ttf"}
    ways: dict[str, int] = {}
    result = {"source": hashlib.sha256(b"".join((RES / name).read_bytes() for name in SOURCES)).hexdigest()}
    for face, words in texts.items():
        parts = contours(fonts[face])
        unique = list(dict.fromkeys(words))
        apart = {word for word in unique if face == "indopak" and not LAM_ALIF.search(word)}
        # Android shapes what is before and after a space, such as a pause mark, on its own.
        shaped = {word: [] for word in unique}
        for joined in (True, False):
            some = [(word, part.start(), part[0]) for word in unique if (word not in apart) == joined for part in re.finditer("[^ ]+", word)]
            for (word, start, _), glyphs in zip(some, shape(fonts[face], [part for *_, part in some], joined) if some else []):
                # A pause mark has no rule, so the app need not know its outlines: some have lines too thin to count on.
                if start and not any(unicodedata.category(letter) == "Lo" for letter in word[start:]): continue
                shaped[word][:0] = [(glyph, at + start) for glyph, at in glyphs]
        row, missed, absent = [], 0, 0
        for word, way in zip(words, rules[face]):
            absent += any(glyph == 0 for glyph, _ in shaped[word])
            text, lost = convert(word, rules["ways"][way], shaped[word], parts)
            missed += lost
            row.append(ways.setdefault(text, len(ways)))
        result[face] = row
        print(f"{face}: {len(words)} words, {len(unique)} different; {absent} with a missing glyph; {missed} rules on nothing seen")
    result["ways"] = list(ways)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(result, separators=(",", ":")))
    print(f"{len(ways)} ways, {OUT.stat().st_size / 1e6:.1f} MB")


main()
