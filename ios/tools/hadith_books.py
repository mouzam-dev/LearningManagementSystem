#!/usr/bin/env python3
"""Makes the six hadith books that the phone apps download: one SQLite file.

    python3 ios/tools/hadith_books.py FOLDER          # makes FOLDER/hadith-books-v2.db from what FOLDER has
    python3 ios/tools/hadith_books.py FOLDER --fetch  # first gets the sources into FOLDER; about 9 minutes

The Arabic, the English, the chapters and the numbers are our server's (/api/sunnah, from Sunnah.com), which answers 60
requests a minute. The Urdu and the scholars' grades are from github.com/fawazahmed0/hadith-api, joined by number. That Urdu
has gaps, and in a few places it is beside the wrong hadith: those are found by comparing its words with the Arabic, and left
out. hadith_urdu.py finds what is missing in the same translations elsewhere: run it after this, and then this again. Where
there is no Urdu the app shows the English. A few hadith that the server lacks or misnumbers are put right: see `mend`.

Upload the file as printed, and put its checksum in HadithBooks.swift. After a change, count `VERSION` up: a phone keeps the
file it has until the name changes.
"""
import collections
import hashlib
import html
import json
import lzma
import math
import re
import sqlite3
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

VERSION = 2
SERVER = "https://duare-shariye.fly.dev/api/sunnah/collections/"
EDITIONS = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions/"
BOOKS = {  # in the order they are usually named
    "bukhari": ("Sahih al-Bukhari", "صحيح البخاري", "صحیح بخاری"),
    "muslim": ("Sahih Muslim", "صحيح مسلم", "صحیح مسلم"),
    "nasai": ("Sunan an-Nasa'i", "سنن النسائي", "سنن نسائی"),
    "abudawud": ("Sunan Abi Dawud", "سنن أبي داود", "سنن ابو داود"),
    "tirmidhi": ("Jami at-Tirmidhi", "جامع الترمذي", "جامع ترمذی"),
    "ibnmajah": ("Sunan Ibn Majah", "سنن ابن ماجه", "سنن ابن ماجہ"),
}
# Whose grade is shown first. All of them are kept.
JUDGES = ["Al-Albani", "Zubair Ali Zai"]
SAHIH, HASAN, WEAK, FABRICATED = range(4)
# Not on our server, but whole in the editions. Which book of the collection each is in.
ABSENT = {"bukhari": {"6940": "89", "7268": "96", "7269": "96", "7270": "96", "7271": "96", "7272": "96"}, "tirmidhi": {"1819": "25"}}
# Mistyped at Sunnah.com: the number there, and the right one. Changed only where the Arabic is that of the right one.
MISTYPED = {"tirmidhi": {"2735": "2535"}, "ibnmajah": {"1955": "1965", "2464": "2064", "2476": "2076", "2477": "2077", "2528": "2435"}}


def fetch(folder):
    last = 0.0

    def get(path):
        nonlocal last
        for _ in range(8):
            time.sleep(max(0, 1.02 - (time.time() - last)))
            last = time.time()
            try:
                return json.load(urllib.request.urlopen(SERVER + path, timeout=60))
            except urllib.error.HTTPError as error:
                if error.code != 429 and error.code < 500:
                    raise
                time.sleep(10)
        sys.exit(f"The server does not answer: {path}")

    for slug in BOOKS:
        for language in ("ara", "urd", "eng"):
            file = folder / f"{language}-{slug}.json"
            if not file.exists():
                request = urllib.request.Request(f"{EDITIONS}{language}-{slug}.min.json", headers={"User-Agent": "curl/8"})
                file.write_bytes(urllib.request.urlopen(request, timeout=100).read())
        file = folder / f"server-{slug}.json"
        if file.exists():
            continue
        out = {"books": get(f"{slug}/books?limit=200")["data"], "hadith": []}
        for book in out["books"]:
            page = 1
            while page:
                got = get(f"{slug}/books/{book['bookNumber']}/hadiths?limit=100&page={page}")
                out["hadith"] += got["data"]
                page = got.get("next")
        file.write_text(json.dumps(out, ensure_ascii=False))
        print(slug, len(out["hadith"]), flush=True)


def plain(text):
    """Without tags and marks of direction. Paragraphs stay."""
    text = re.sub(r"\s+", " ", text or "")
    text = html.unescape(re.sub("<[^>]+>", "", re.sub(r"(?i)</p>|<br\s*/?>", "\n", text)))
    text = re.sub("[\u200b-\u200f\u202a-\u202e\u2066-\u2069\ufeff]", "", text)
    lines = (re.sub(r"\s+", " ", line).strip() for line in text.split("\n"))
    return "\n".join(line for line in lines if line)


def words(text):
    text = re.sub("[\u064b-\u065f\u0670\u0640\u0610-\u061a]", "", text)
    for found, letter in (("[أإآٱ]", "ا"), ("[ىیئ]", "ي"), ("ک", "ك"), ("[ہھةۃ]", "ه"), ("ؤ", "و")):
        text = re.sub(found, letter, text)
    return {word for word in re.findall("[\u0621-\u06d3]{3,}", text)}


def misplaced(arabic, urdu):
    """The numbers whose Urdu is that of a neighbour. Names and terms are written alike in both languages, so a run of five or
    more that fit a neighbour clearly better than their own hadith is out of place; two on either side are left out with it."""
    keys = [k for k in arabic if arabic[k].strip()]
    ar, ur = [words(arabic[k]) for k in keys], [words(urdu.get(k, "")) for k in keys]
    count = len(keys)
    seen = collections.Counter(word for one in ar for word in one)

    def fit(i, j):
        return sum(math.log(count / seen[w]) for w in ur[i] & ar[j]) / (1 + math.sqrt(len(ar[j]))) if 0 <= j < count else 0

    fits = {d: [fit(i, i + d) for i in range(count)] for d in range(-4, 5)}
    out = set()
    for d in fits:
        i = 0 if d else count
        while i < count:
            j = told = i
            told = 0
            while j < count and (not ur[j] or fits[d][j] > fits[0][j] * 1.05):
                told += bool(ur[j])
                j += 1
            if told >= 5 and sum(fits[d][i:j]) > 1.35 * sum(fits[0][i:j]):
                out |= set(keys[max(0, i - 2):j + 2])
            i = j + 1
    return out


def strength(grade):
    """None for one that is not plainly any of the four."""
    grade = grade.lower()
    if re.search("mawdu|maudu|fabricat", grade):
        return FABRICATED
    if re.search("da.?if|munkar|shadh|weak|batil|mursal|munqati", grade):
        return WEAK
    if "sahih" in grade:
        return SAHIH
    return HASAN if "hasan" in grade else None


def labels(number):
    """"272, 273" is two, and "8 a" is 8a."""
    return [re.sub(r"(?<=\d)\s+(?=[a-z]{1,2}$)", "", " ".join(part.split())) for part in number.split(",") if part.strip()]


def keys_of(label):
    """How the editions write a number: 8a is 8.01."""
    found = re.fullmatch(r"(\d+)([a-z]{0,2})", label)
    if not found:
        return []
    place = 0
    for letter in found[2]:  # aa comes after z
        place = place * 26 + ord(letter) - 96
    return [f"{found[1]}.{place:02d}", found[1]] if place else [found[1]]


def each(number):
    """All that a reader may ask for: "5709-5712" is four numbers, "598 a-b" is 598a and 598b, "1697/1698a" is two."""
    out = labels(number)
    for part in re.split("[,/]", number):
        part = "".join(part.split())
        if found := re.fullmatch(r"(\d+)-(\d+)", part):
            out += [str(n) for n in range(int(found[1]), int(found[2]) + 1)]
        elif found := re.fullmatch(r"(\d+)([a-z])-([a-z])", part):
            out += [found[1] + chr(c) for c in range(ord(found[2]), ord(found[3]) + 1)]
        elif re.fullmatch(r"\d+[a-z]{0,2}", part):
            out.append(part)
    return list(dict.fromkeys(out))


def runs(text):
    found = re.findall("[\u0621-\u06d3]+", re.sub("[\u064b-\u065f\u0670\u0640\u0610-\u061a]", "", text))
    return {tuple(found[i:i + 3]) for i in range(len(found) - 2)}


def mend(slug, hadith, own):
    """Puts right the numbers, and puts in what the server does not have."""
    for h in hadith:
        if right := MISTYPED.get(slug, {}).get(h["hadithNumber"].strip()):
            here, there = runs(h["bodyAr"] or ""), runs(own["ara"][right]["text"])
            if len(here & there) >= 0.9 * len(there):
                h["hadithNumber"] = right
                print(slug, "number put right:", right)
    for number, book in ABSENT.get(slug, {}).items():
        if any(number in each(h["hadithNumber"]) for h in hadith):
            continue
        one = {"bookNumber": book, "hadithNumber": number, "bodyAr": own["ara"][number]["text"],
               "bodyEn": re.sub(r"^(Narrated [^:]{1,60}):\s*(?=\S)", r"\1:<br>", own["eng"][number]["text"])}
        after = [i for i, h in enumerate(hadith) if h["bookNumber"] == book and (n := re.match(r"\d+", h["hadithNumber"])) and int(n[0]) < int(number)]
        first = next(i for i, h in enumerate(hadith) if h["bookNumber"] == book)
        hadith.insert(after[-1] + 1 if after else first, one)
        print(slug, "put in:", number)


def build(folder):
    file = folder / f"hadith-books-v{VERSION}.db"
    file.unlink(missing_ok=True)
    db = sqlite3.connect(file)
    db.executescript("""
        PRAGMA page_size = 4096;
        CREATE TABLE book(id INTEGER PRIMARY KEY, slug TEXT, en TEXT, ar TEXT, ur TEXT, count INTEGER);
        CREATE TABLE chapter(id INTEGER PRIMARY KEY, book INTEGER, number TEXT, en TEXT, ar TEXT, first INTEGER, count INTEGER, span TEXT, data BLOB);
        CREATE TABLE place(book INTEGER, label TEXT, hadith INTEGER, PRIMARY KEY(book, label)) WITHOUT ROWID;
    """)
    more = json.loads((folder / "urdu-more.json").read_text()) if (folder / "urdu-more.json").exists() else {}
    without = []
    identity = chapter = 0
    for number, (slug, names) in enumerate(BOOKS.items(), 1):
        server = json.loads((folder / f"server-{slug}.json").read_text())
        edition = {l: json.loads((folder / f"{l}-{slug}.json").read_text())["hadiths"] for l in ("ara", "eng", "urd")}
        own = {l: {str(h["hadithnumber"]): h for h in hadith} for l, hadith in edition.items()}
        wrong = misplaced({k: h["text"] for k, h in own["ara"].items()}, {k: h["text"] for k, h in own["urd"].items()})
        by_number = {}
        for key, h in own["ara"].items():
            by_number.setdefault(str(h.get("arabicnumber", key)), key)
        mend(slug, server["hadith"], own)
        found = collections.Counter()
        rows = collections.defaultdict(list)
        for h in server["hadith"]:
            ar, en = plain(h["bodyAr"]), plain(h["bodyEn"])
            if not ar and not en:
                found["empty, left out"] += 1
                continue
            one = {"n": ", ".join(labels(h["hadithNumber"])), "ar": ar, "en": en}
            for short, long in (("ca", "chapterAr"), ("ce", "chapterEn")):
                if title := plain(h.get(long)).replace("\n", " "):
                    one[short] = title
            matches = []
            for label in each(h["hadithNumber"]):
                key = next((by_number[k] for k in keys_of(label) if k in by_number), None)
                # The number alone is not enough: the Arabic must be the same hadith.
                if key and (a := words(own["ara"][key]["text"])) and len(a & words(ar)) >= 0.6 * min(len(a), len(words(ar))):
                    matches.append(key)
            urdu = list(dict.fromkeys(plain(own["urd"][k]["text"]) for k in matches if k in own["urd"] and k not in wrong))
            if urdu := "\n".join(text for text in urdu if text):
                one["ur"] = urdu
            else:
                # The id is the text itself: a few numbers are there twice.
                key = hashlib.sha256(f"{slug} {one['n']} {ar}".encode()).hexdigest()[:16]
                nearest = (next((by_number[k] for k in keys_of(l) if k in by_number), None) for l in each(h["hadithNumber"]))
                without.append({"id": key, "slug": slug, "n": one["n"], "ar": ar, "keys": list(dict.fromkeys(k for k in nearest if k))})
                if key in more:
                    one["ur"] = more[key]["ur"]
                    found["Urdu from Islamic Urdu Books"] += 1
            grades = {g["name"]: g["grade"] for k in matches for g in own["eng"].get(k, {}).get("grades", [])}
            if slug in ("bukhari", "muslim"):
                # The introduction of Muslim is not held to the conditions of the book.
                if h["bookNumber"] != "introduction":
                    one["k"] = SAHIH
            else:
                order = sorted(grades, key=lambda name: (JUDGES.index(name) if name in JUDGES else len(JUDGES), name))
                if not order and h.get("grade"):
                    order, grades = ["Sunnah.com"], {"Sunnah.com": h["grade"]}
                if order:
                    one["g"] = [[name, grades[name]] for name in order]
                    if (kind := strength(grades[order[0]])) is not None:
                        one["k"] = kind
            found["hadith"] += 1
            found["Urdu"] += "ur" in one
            found["English"] += bool(en)
            found["Arabic"] += bool(ar)
            found["no grade"] += "k" not in one
            found[("sahih", "hasan", "weak", "fabricated")[one["k"]] if "k" in one else "-"] += 1
            rows[h["bookNumber"]].append(one)
        db.execute("INSERT INTO book VALUES(?,?,?,?,?,?)", (number, slug, *names, found["hadith"]))
        listed = {b["bookNumber"]: b for b in server["books"]}
        # The introductions of Muslim and Ibn Majah come before their first book.
        for name in sorted(rows, key=lambda n: (n != "introduction", list(listed).index(n))):
            b, hadith = listed[name], rows[name]
            chapter += 1
            data = lzma.compress(json.dumps(hadith, ensure_ascii=False, separators=(",", ":")).encode(), preset=6)
            first, last = hadith[0]["n"].split(", ")[0], hadith[-1]["n"].split(", ")[-1]
            db.execute("INSERT INTO chapter VALUES(?,?,?,?,?,?,?,?,?)", (chapter, number, name, plain(b["nameEn"]), plain(b["nameAr"]),
                                                                       identity + 1, len(hadith), first if first == last else f"{first}–{last}", data))
            for one in hadith:
                identity += 1
                for label in each(one["n"]):
                    # A few numbers are there twice; the first is meant.
                    db.execute("INSERT OR IGNORE INTO place VALUES(?,?,?)", (number, label, identity))
        print(slug, dict(found), "Urdu out of place:", len(wrong), flush=True)
    (folder / "no-urdu.json").write_text(json.dumps(without, ensure_ascii=False))
    db.execute(f"PRAGMA user_version = {VERSION}")
    db.commit()
    db.execute("VACUUM")
    db.close()
    data = file.read_bytes()
    print(f"{identity} hadith in {chapter} chapters\n{file}\n{len(data)} bytes, sha256 {hashlib.sha256(data).hexdigest()}")


if __name__ == "__main__":
    where = Path(sys.argv[1])
    where.mkdir(parents=True, exist_ok=True)
    if "--fetch" in sys.argv:
        fetch(where)
    build(where)
