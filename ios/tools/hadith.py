#!/usr/bin/env python3
"""Makes the hadith of Learn for the phone apps from tools/hadith, and checks them.

    python3 ios/tools/hadith.py
    python3 ios/tools/hadith.py --add bukhari/2/39     # collection/book/number: keeps its text and grade in source.json

Writes ios/Daura/Resources/learn-hadith.json, in the form of learn-duas.json. The Arabic is not typed: hadith.txt says from
which words to which, and the text is taken from source.json, the hadith as our own server has them (/api/sunnah, from
Sunnah.com). Only hadith graded sahih or hasan pass. The meanings in English, Urdu and Roman Urdu are ours to edit.
"""
import html
import json
import re
import sys
import urllib.request
from pathlib import Path

IOS = Path(__file__).resolve().parent.parent
HERE = IOS / "tools/hadith"
OUT = IOS / "Daura/Resources/learn-hadith.json"
SOURCE = HERE / "source.json"
BOOKS = {"bukhari": ("Bukhari", "صحیح بخاری"), "muslim": ("Muslim", "صحیح مسلم"), "abudawud": ("Abu Dawud", "سنن ابو داود"), "tirmidhi": ("Tirmidhi", "جامع ترمذی")}
# Where the grade is from, for the books that are graded one by one. Our server does not keep who gave it.
JUDGE = "Sunnah.com"
GRADES = {"sahih": ("sahih", "sahih", "صحیح"), "hasan": ("hasan", "hasan", "حسن"), "hasan sahih": ("hasan sahih", "hasan sahih", "حسن صحیح")}
MARKS = "[\u064b-\u065f\u0670]"
source = json.loads(SOURCE.read_text()) if SOURCE.exists() else {}


def add(place):
    collection, book, number = place.split("/")
    page = 1
    while page:
        got = json.load(urllib.request.urlopen(f"https://duare-shariye.fly.dev/api/sunnah/collections/{collection}/books/{book}/hadiths?limit=100&page={page}", timeout=60))
        for one in got["data"]:
            if one["hadithNumber"].replace(" ", "") == number:
                source[f"{collection}:{number}"] = {"book": book, "grade": one["grade"], "ar": plain(one["bodyAr"]), "en": plain(one["bodyEn"])}
                SOURCE.write_text(json.dumps(dict(sorted(source.items())), ensure_ascii=False, indent=1) + "\n")
                return
        page = got.get("next")
    sys.exit(f"{place} was not found")


def plain(text):
    text = re.sub("[\u200b-\u200f\u202a-\u202e\u2066-\u2069\u0640]", "", html.unescape(re.sub("<[^>]+>", " ", text)))
    return re.sub(r"\s+", " ", text).strip()


def key(word):
    """A word without its marks, however its alef and ya are written."""
    word = re.sub("[أإآٱ]", "ا", re.sub(MARKS, "", word)).replace("ى", "ي")
    return re.sub("[^\u0621-\u064a]", "", word)


def quoted(text, words):
    """The words of the hadith from the first to the last ones named."""
    first, last = ([key(w) for w in part.split()] for part in words.split(" … "))
    all_words = text.split(" ")
    kept = [(i, key(w)) for i, w in enumerate(all_words) if key(w)]
    keys = [k for _, k in kept]
    spans = []
    for start in range(len(keys)):
        if keys[start:start + len(first)] == first:
            # The same words may be the first and the last: لا تغضب.
            ends = (end for end in range(start if first == last else start + len(first), len(keys)) if keys[end:end + len(last)] == last)
            if (end := next(ends, None)) is not None:
                spans.append((kept[start][0], kept[end + len(last) - 1][0] + 1))
    if not spans:
        sys.exit(f"Not in the hadith: {words}")
    start, end = min(spans, key=lambda span: span[1] - span[0])
    found = re.sub(r'\s*[".،]+(?:\s*[".،]+)*\s*', "، ", " ".join(all_words[start:end])).strip("، ")
    found = re.sub("(?<=قَالَ)،(?= )", ":", found)
    # As it is written outside Egypt: شَيْء for شَىْء.
    return re.sub("ى(?=[\u064b-\u0650\u0651\u0652])", "ي", found)


LETTERS = {"ب": "b", "ث": "th", "ج": "j", "ح": "ḥ", "خ": "kh", "د": "d", "ذ": "dh", "ر": "r", "ز": "z", "س": "s", "ش": "sh", "ص": "ṣ",
           "ض": "ḍ", "ط": "ṭ", "ظ": "ẓ", "ع": "‘", "غ": "gh", "ف": "f", "ق": "q", "ك": "k", "م": "m"}


def bones(text, latin):
    """The letters that are always heard, to see that the Arabic and its pronunciation are the same words."""
    if latin:
        found = re.findall("th|kh|dh|sh|gh|[bjḥdrzsṣḍṭẓ‘fqkm]", re.sub("(?<=[tdsk])-(?=h)", " ", text.lower()))
    else:
        found = [LETTERS[c] for c in text if c in LETTERS]
    return re.sub(r"(\S+)( \1)+(?= |$)", r"\1", " ".join(found))


def words_of(name):
    return dict(zip(("en", "ur", "ro"), (part.strip() for part in name.split(" | "))))


def check(text, where):
    """English, Urdu and Roman Urdu say the same: the last two have the same sentences, and about as many words."""
    assert set(text) == {"en", "ur", "ro"} and all(text.values()), f"{where}: a language is missing"
    assert not re.search("[A-Za-z]", text["ur"]), f"{where}: Latin letters in {text['ur']}"
    assert re.fullmatch("[A-Za-z0-9 ,.:?!'\"()ﷺ-]+", text["ro"]), f"{where}: {text['ro']}"
    ends = lambda s: re.sub("[^.!:,?]", "", s.replace("۔", ".").replace("،", ",").replace("؟", "?"))
    assert ends(text["ur"]) == ends(text["ro"]), f"{where}: other sentences\n{text['ur']}\n{text['ro']}"
    urdu, roman = re.sub(" (گا|گے|گی)(?![\\w])", r"\1", text["ur"]).split(), text["ro"].split()
    assert abs(len(urdu) - len(roman)) <= 1 + len(roman) // 10, f"{where}: more or fewer words\n{text['ur']}\n{text['ro']}"


def made():
    out, tellers, one = {"cover": None, "sets": [], "duas": []}, {}, None
    for row in (HERE / "hadith.txt").read_text().splitlines():
        kind, rest = row[:1], row[2:].strip()
        if kind == "@":
            name, text = rest.split(" | ", 1)
            tellers[name] = words_of(text)
        elif kind == "=":
            name, text = rest.split(" | ", 1)
            out["sets"].append({"id": name, **words_of(text)})
        elif kind == "#":
            name, ref, teller, words = rest.split(" | ")
            one = {"id": name, "set": out["sets"][-1]["id"], "ref": ref, "words": words, "when": tellers[teller], "line": {}}
            out["duas"].append(one)
        elif kind == "T":
            one["title"] = words_of(rest)
        elif kind == "N":
            one["note"] = words_of(rest)
        elif kind in "PEUR" and row:
            one["line"][{"P": "tr", "E": "en", "U": "ur", "R": "ro"}[kind]] = rest
    return out, tellers


def build():
    out, tellers = made()
    for name, teller in tellers.items():
        check(teller, name)
    for group in out["sets"]:
        check({k: group[k] for k in ("en", "ur", "ro")}, group["id"])
    taken = {dua["id"] for dua in json.loads((IOS / "tools/duas/duas.json").read_text())["duas"]}
    for index, one in enumerate(out["duas"]):
        where, ref = one["id"], one.pop("ref")
        assert where not in taken, f"{where} is there twice"
        taken.add(where)
        kept, (book, number) = source[ref], ref.split(":")
        line = one.pop("line")
        line = {"ar": quoted(kept["ar"], one.pop("words")), **{k: line[k] for k in ("tr", "en", "ur", "ro")}}
        check(one["title"], where)
        check({k: line[k] for k in ("en", "ur", "ro")}, where)
        if "note" in one:
            check(one["note"], where)
        arabic, latin = bones(line["ar"], False), bones(line["tr"], True)
        assert arabic == latin, f"{where}: other words\n{line['ar']}\n{line['tr']}\n{arabic}\n{latin}"
        number = re.sub("[a-z]+$", "", number)
        one |= {"lines": [line], "source": [f"{BOOKS[book][0]} {number}"], "sourceUr": [f"{BOOKS[book][1]} {number}"], "grades": [], "gradesRo": [], "gradesUr": []}
        if book in ("bukhari", "muslim"):
            assert kept["grade"] == "Sahih", where
            one["rank"] = 0
        else:
            grade = GRADES[kept["grade"].lower()]  # Anything weaker is not in GRADES, and stops here.
            for name, text in zip(("grades", "gradesRo", "gradesUr"), grade):
                one[name] = [[JUDGE, text]]
            one["rank"] = 1 if "sahih" in kept["grade"].lower() else 2
    order = [s["id"] for s in out["sets"]]
    # In a set the strongest come first: Bukhari and Muslim, then the other sahih ones, then the hasan ones.
    out["duas"].sort(key=lambda one: (order.index(one["set"]), one["rank"]))
    for one in out["duas"]:
        del one["rank"]
    assert len({one["title"]["en"] for one in out["duas"]}) == len(out["duas"]), "Two have the same title"
    # The cover is an ayah, from the app's own Qur'an.
    mushaf = json.loads((IOS / "Daura/Resources/mushaf-text.json").read_text())
    start = next(first for s, a, first in mushaf["verses"] if (s, a) == (59, 7)) - 1
    words = [w.split(" ")[0] for w in mushaf["words"][start + 23:start + 31]]
    assert words[0].startswith("وَمَا") and words[-1].startswith("فَانْتَهُوْا"), words
    out["cover"] = {"ar": " ".join(words), "tr": "Wa mā ātākumur-rasūlu fakhudhūh, wa mā nahākum ‘anhu fantahū", "en": "Take what the Messenger gives you, and leave what he forbids you.",
                    "ur": "رسول تمہیں جو دیں وہ لے لو، اور جس سے روکیں اس سے رک جاؤ۔", "ro": "Rasool tumhein jo dein woh le lo, aur jis se rokein us se ruk jao.", "source": "Al-Hashr 59:7"}
    check({k: out["cover"][k] for k in ("en", "ur", "ro")}, "cover")
    print(out["cover"]["ar"])
    OUT.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")) + "\n")
    books = {}
    for one in out["duas"]:
        name = one["source"][0].rsplit(" ", 1)[0]
        books[name] = books.get(name, 0) + 1
    print(f"{len(out['duas'])} hadith in {len(out['sets'])} sets: {books}. {OUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    if sys.argv[1:2] == ["--add"]:
        for place in sys.argv[2:]:
            add(place)
    else:
        build()
