#!/usr/bin/env python3
"""Makes the duas of Learn Dua for the iPhone app from tools/duas/duas.json, and checks them.

    python3 ios/tools/duas.py

Writes ios/Daura/Resources/learn-duas.json. A dua from the Qur'an is not typed: `quran` says which words, from an ayah and
a word in it to another, and the text is taken from the app's own Qur'an (Resources/mushaf-text.json). It is played from a
reciter, never a computer's voice. `refs` are the hadith the words of the others are from. Everything else is ours to edit.
"""
import json
import re
from pathlib import Path

IOS = Path(__file__).resolve().parent.parent
OUT = IOS / "Daura/Resources/learn-duas.json"
BOOKS = {"bukhari": "Bukhari", "muslim": "Muslim", "abudawud": "Abu Dawud", "tirmidhi": "Tirmidhi"}
BOOKS_UR = {"bukhari": "صحیح بخاری", "muslim": "صحیح مسلم", "abudawud": "سنن ابو داود", "tirmidhi": "جامع ترمذی"}
GRADES_RO = {
    "Al-Albani": "Shaykh Albani", "Al-Tirmidhi": "Imam Tirmidhi", "Zubair Ali Zai": "Shaykh Zubair Ali Zai",
    "sahih": "sahih", "hasan": "hasan", "hasan sahih gharib": "hasan sahih gharib", "sahih chain": "sanad sahih hai",
    "sahih, without its ending": "sahih, aakhri hisse ke siwa",
    "weak chain, supported by another report": "sanad zaeef hai, doosri riwayat se is ki taaeed hoti hai",
}
GRADES_UR = {
    "Al-Albani": "شیخ البانی", "Al-Tirmidhi": "امام ترمذی", "Zubair Ali Zai": "شیخ زبیر علی زئی",
    "sahih": "صحیح", "hasan": "حسن", "hasan sahih gharib": "حسن صحیح غریب", "sahih chain": "سند صحیح ہے",
    "sahih, without its ending": "صحیح، آخری حصے کے سوا",
    "weak chain, supported by another report": "سند ضعیف ہے، دوسری روایت سے اس کی تائید ہوتی ہے",
}

made = json.loads((IOS / "tools/duas/duas.json").read_text())


def add_roman():
    """Adds the Urdu in Latin letters, from tools/duas/roman.txt, as `ro` beside every `ur`. Both must say the same."""
    names, duas = {}, {}
    for row in (IOS / "tools/duas/roman.txt").read_text().splitlines():
        kind, rest = row[:1], row[2:].strip()
        if kind == "=":
            name, text = rest.split(" | ")
            names[name] = text
        elif kind == "#":
            name, title, when = rest.split(" | ")
            assert name not in duas, f"{name} is twice in roman.txt"
            dua = duas[name] = {"title": title, "when": when, "lines": [], "note": None}
        elif kind == "-":
            dua["lines"].append(re.fullmatch(r"(?:\[(.+?)\] )?(.+)", rest).groups())
        elif kind == "~":
            dua["note"] = rest

    def put(text, roman, where):
        assert roman and re.fullmatch("[A-Za-z0-9 ,.:!'\"()ﷺ-]+", roman), f"{where}: {roman}"
        # The same sentences, numbers and about as many words: catches a line left out or put elsewhere.
        ends = lambda s: re.sub("[^.!:,()]", "", s.replace("۔", ".").replace("،", ","))
        assert ends(text["ur"]) == ends(roman), f"{where}: other sentences\n{text['ur']}\n{roman}"
        assert re.findall(r"\d+", text["ur"]) == re.findall(r"\d+", roman), f"{where}: other numbers"
        urdu = re.sub(" (گا|گے|گی)(?![\\w])", r"\1", text["ur"])  # karenge is one word in Latin letters
        assert abs(len(urdu.split()) - len(roman.split())) <= 1 + len(roman.split()) // 12, f"{where}: more or fewer words\n{text['ur']}\n{roman}"
        text["ro"] = roman

    put(made["cover"], names.pop("cover"), "cover")
    for group in made["sets"]:
        put(group, names.pop(group["id"]), group["id"])
    for dua in made["duas"]:
        roman = duas.pop(dua["id"])
        put(dua["title"], roman["title"], dua["id"])
        put(dua["when"], roman["when"], dua["id"])
        assert len(roman["lines"]) == len(dua["lines"]), f"{dua['id']}: other lines"
        for line, (who, text) in zip(dua["lines"], roman["lines"]):
            put(line, text, dua["id"])
            assert bool(who) == ("who" in line), f"{dua['id']}: who says it"
            if who:
                put(line["who"], who, dua["id"])
        assert bool(roman["note"]) == bool(dua.get("note")), f"{dua['id']}: note"
        if roman["note"]:
            put(dua["note"], roman["note"], dua["id"])
    assert not names and not duas, f"Only in roman.txt: {[*names, *duas]}"


add_roman()
mushaf = json.loads((IOS / "Daura/Resources/mushaf-text.json").read_text())
names = {row[0]: row[1] for row in mushaf["chapters"]}
names_ar = {row[0]: row[2] for row in mushaf["chapters"]}
starts = {(s, a): first - 1 for s, a, first in mushaf["verses"]}
ends = dict(zip(starts, [*list(starts.values())[1:], len(mushaf["words"])]))


def ayah(s, a):
    """The words of an ayah, without the sign at its end and the signs for stopping."""
    # The last one is the sign. A sign for stopping comes after a space.
    return [word.split(" ")[0] for word in mushaf["words"][starts[s, a]:ends[s, a] - 1]]


def quoted(quote):
    """The quoted words. A dua goes on to the end of its ayah, unless marked as a `part` of it: anything else is a wrong number."""
    s, (first, start), (last, end) = quote["s"], quote["from"], quote["to"]
    assert quote.pop("part", False) or end == len(ayah(s, last)), f"{s}:{last} has {len(ayah(s, last))} words, not {end}"
    words = [w for a in range(first, last + 1) for i, w in enumerate(ayah(s, a), 1) if (first, start) <= (a, i) <= (last, end)]
    # A letter doubled only because of the word before it, as in وَقُلْ رَّبِّ.
    return re.sub("^(.)\u0651", r"\1", " ".join(words))


cover = made["cover"]
cover["ar"] = quoted(cover["quran"])
cover["source"] = f"{names[cover['quran']['s']]} {cover['quran']['s']}:{cover['quran']['from'][0]}"
del cover["quran"]
sets = [s["id"] for s in made["sets"]]
assert len({d["id"] for d in made["duas"]}) == len(made["duas"]), "Two duas have the same id"
assert len({d["title"]["en"] for d in made["duas"]}) == len(made["duas"]), "Two duas have the same title"
assert [d["set"] for d in made["duas"]] == sorted((d["set"] for d in made["duas"]), key=sets.index), "The duas are not in the order of the sets"
for dua in made["duas"]:
    where = dua["id"]
    assert dua["set"] in sets, where
    if quote := dua.get("quran"):
        assert len(dua["lines"]) == 1 and "ar" not in dua["lines"][0], f"{where}: the Qur'an is not typed"
        dua["lines"][0]["ar"] = quoted(quote)
        (a, _), (b, _) = quote["from"], quote["to"]
        quote["name"] = names[quote["s"]]
        place = f"{quote['s']}:{a}" + (f"–{b}" if b != a else "")
        dua["source"] = [f"{quote['name']} {place}"]
        # The marks keep the numbers in their order in a line that runs from the right.
        dua["sourceUr"] = [f"سورۃ {names_ar[quote['s']]} \u2066{place}\u2069"]
    dua["source"] = dua.get("source", []) + [f"{BOOKS[r.split(':')[0]]} {r.split(':')[1]}" for r in dua["refs"]]
    dua["sourceUr"] = dua.get("sourceUr", []) + [f"{BOOKS_UR[r.split(':')[0]]} {r.split(':')[1]}" for r in dua["refs"]]
    dua["gradesUr"] = [[GRADES_UR[part] for part in grade] for grade in dua["grades"]]
    dua["gradesRo"] = [[GRADES_RO[part] for part in grade] for grade in dua["grades"]]
    assert dua["source"], f"{where}: no source"
    only_books = {r.split(":")[0] for r in dua["refs"]}
    assert dua.get("quran") or dua["grades"] or only_books <= {"bukhari", "muslim"}, f"{where}: no grade"
    for text in [dua["title"], dua["when"], *dua["lines"], *filter(None, [dua.get("note")])]:
        assert text["en"] and text["ur"], f"{where}: a meaning is missing"
        assert not re.search("[A-Za-z]", text["ur"]), f"{where}: Latin letters in {text['ur']}"
    for line in dua["lines"]:
        assert line["tr"], where
        assert not re.search("[()\\[\\]0-9٠-٩A-Za-z]", line["ar"]), f"{where}: not only the dua's words"

assert all(any(d["set"] == s for d in made["duas"]) for s in sets), "An empty set"
OUT.write_text(json.dumps(made, ensure_ascii=False, separators=(",", ":")) + "\n")
quran = sum("quran" in d for d in made["duas"])
print(f"{len(made['duas'])} duas in {len(sets)} sets: {quran} from the Qur'an, {len(made['duas']) - quran} from hadith, "
      f"{sum(d.get('new', False) for d in made['duas'])} new. {OUT.stat().st_size // 1024} KB")
