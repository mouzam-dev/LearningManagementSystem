#!/usr/bin/env python3
"""The Urdu that the editions of hadith_books.py do not have, from islamicurdubooks.com: the same translations.

    python3 ios/tools/hadith_urdu.py FOLDER          # matches what FOLDER has, and writes FOLDER/urdu-more.json
    python3 ios/tools/hadith_urdu.py FOLDER --fetch  # first gets the pages, two each second; about 25 minutes

Run hadith_books.py before it, which writes FOLDER/no-urdu.json, and again after it. The numbers of the two are not always the
same, so a text is taken only when its Arabic is that of our hadith, and only from the translator named here.
"""
import collections
import gzip
import html
import json
import re
import sys
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

SITE = "https://islamicurdubooks.com/hadith/"
IDS = {"bukhari": 1, "muslim": 2, "abudawud": 3, "ibnmajah": 4, "nasai": 5, "tirmidhi": 6}
TRANSLATORS = {"bukhari": "داود راز", "muslim": "جلالپوری"}
FARYWAI = "فریوائی"


def get(folder, name, path):
    file = folder / f"{name}.gz"
    if file.exists():
        return gzip.decompress(file.read_bytes()).decode(errors="ignore")
    for wait in (3, 15, 40, 0):
        begun = time.time()
        try:
            data = urllib.request.urlopen(urllib.request.Request(SITE + path, headers={"User-Agent": "Mozilla/5.0"}), timeout=40).read()
            file.write_bytes(gzip.compress(data))
            time.sleep(max(0, 1 - (time.time() - begun)))
            return data.decode(errors="ignore")
        except OSError as error:
            print(name, error, flush=True)
            time.sleep(wait)
    return ""


def number(folder, wanted):
    """The serial number of those that have another at Sunnah.com ("Introduction 8"), found by the Arabic of the editions."""
    for slug in IDS:
        lost = [one for one in wanted if one["slug"] == slug and not one["keys"]]
        if not lost:
            continue
        place = collections.defaultdict(list)
        sizes = {}
        for h in json.loads((folder / f"ara-{slug}.json").read_text())["hadiths"]:
            if h["text"].strip():
                mine = runs(h["text"])
                sizes[str(h["hadithnumber"])] = len(mine)
                for run in mine:
                    place[run].append(str(h["hadithnumber"]))
        for one in lost:
            ours = runs(one["ar"])
            common = collections.Counter(k for run in ours for k in place.get(run, ()))
            best = sorted(common, key=lambda k: -2 * common[k] / (len(ours) + sizes[k]))[:1]
            one["keys"] = [k for k in best if 2 * common[k] / (len(ours) + sizes[k]) >= 0.6]
        print(slug, "without a number:", sum(not one["keys"] for one in lost), "of", len(lost), flush=True)
    for one in wanted:
        one["keys"] = list(dict.fromkeys(k.split(".")[0] for k in one["keys"]))


def fetch(folder, wanted):
    folder.mkdir(exist_ok=True)
    jobs = []
    # Nasa'i is numbered differently there, and most of the gaps are in it: whole chapters.
    chapters = sorted(set(map(int, re.findall(r"bc_id=(\d+)", get(folder, "nasai-index", "index.php?bookid=5")))))

    def pages(chapter):
        """How many pages a chapter has. Each links only to the next few, so the last one linked is opened until there is none after it."""
        last = 1
        while True:
            page = get(folder, f"nasai-{chapter}-{last}", f"book.php?bc_id={chapter}&page={last}")
            linked = max(map(int, re.findall(rf"bc_id={chapter}&(?:amp;)?page=(\d+)", page)), default=1)
            if linked <= last:
                return chapter, last
            last = linked

    with ThreadPoolExecutor(2) as pool:
        for chapter, last in pool.map(pages, chapters):
            jobs += [(f"nasai-{chapter}-{n}", f"book.php?bc_id={chapter}&page={n}") for n in range(1, last + 1)]
        print("pages of Nasa'i:", len(jobs), flush=True)
        for one in wanted:
            if one["slug"] != "nasai":
                jobs += [(f"{one['slug']}-n{k}", f"hadith-.php?tarqeem=1&bookid={IDS[one['slug']]}&hadith_number={k}") for k in one["keys"]]
        # Where the edition has no Arabic either, a number cannot be found by it: all of those of Muslim.
        for h in json.loads((folder.parent / "ara-muslim.json").read_text())["hadiths"]:
            if not h["text"].strip():
                k = str(h["hadithnumber"]).split(".")[0]
                jobs.append((f"muslim-n{k}", f"hadith-.php?tarqeem=1&bookid=2&hadith_number={k}"))
        jobs = list(dict.fromkeys(jobs))
        print("pages in all:", len(jobs), flush=True)
        for done, _ in enumerate(pool.map(lambda job: len(get(folder, *job)), jobs), 1):
            if done % 100 == 0:
                print(done, flush=True)


def text(part):
    part = re.sub(r'<span class="reference.*?</span>', "", part, flags=re.S)
    part = html.unescape(re.sub("<[^>]+>", "", re.sub(r"<br\s*/?>", "\n", re.sub(r"\s+", " ", part))))
    part = re.sub("[\u200b-\u200f\u202a-\u202e\u2066-\u2069\ufeff]", "", part)
    return "\n".join(line for line in (re.sub(r"\s+", " ", l).strip() for l in part.split("\n")) if line)


def blocks(page, slug):
    """(number there, Arabic, Urdu) of every hadith on a page."""
    for part in re.split(r'(?=<div id="tashkeel_\w+_with")', page)[1:]:
        arabic = re.match(r'<div id="tashkeel_\w+_with"[^>]*>(.*?)</div>', part, re.S)
        number = re.search(r'data-no="([^"]*)"', part)
        for tab, name in re.findall(r"href='#(tabcontent\w+)' role='tab'>([^<]*)<", part):
            if TRANSLATORS.get(slug, FARYWAI) in name:
                found = re.search(rf"id='{tab}'[^>]*>\s*<div[^>]*>(.*?)</div>", part, re.S)
                if arabic and found and (urdu := text(found[1])):
                    yield number[1] if number else "", text(arabic[1]), urdu
                break


def runs(arabic):
    arabic = re.sub("[\u064b-\u065f\u0670\u0640\u0610-\u061a]", "", arabic)
    for found, letter in (("[أإآٱ]", "ا"), ("[ىیئ]", "ي"), ("ؤ", "و")):
        arabic = re.sub(found, letter, arabic)
    found = re.findall("[\u0621-\u06d3]+", arabic)
    return {tuple(found[i:i + 3]) for i in range(max(1, len(found) - 2))}


def match(folder, wanted):
    out, report = {}, collections.defaultdict(collections.Counter)
    for slug in IDS:
        there = {}
        for file in sorted(folder.glob(f"{slug}-*.gz")):
            for number, arabic, urdu in blocks(gzip.decompress(file.read_bytes()).decode(errors="ignore"), slug):
                there.setdefault((number, arabic), urdu)
        there = [(number, runs(arabic), urdu) for (number, arabic), urdu in there.items()]
        place = collections.defaultdict(list)
        for i, one in enumerate(there):
            for run in one[1]:
                place[run].append(i)
        for one in (w for w in wanted if w["slug"] == slug):
            ours = runs(one["ar"])
            common = collections.Counter(i for run in ours for i in place.get(run, ()))
            # How much of the two together is in both; of two with the same words, the one with our number.
            likes = sorted(((2 * c / (len(ours) + len(there[i][1])), there[i][0] in one["keys"], i) for i, c in common.items()), reverse=True)
            texts, score, has = [], 0, 0
            if likes and likes[0][0] >= 0.75:
                score, texts = likes[0][0], [there[likes[0][2]]]
                has = len(texts[0][1] & ours)
            # One of ours may be several of theirs, each of them whole within it.
            inside = sorted((i for i, c in common.items() if c >= 0.75 * len(there[i][1]) and len(there[i][1]) > 5 and there[i][0] in one["keys"]),
                            key=lambda i: one["keys"].index(there[i][0]))
            covered = set().union(*(there[i][1] for i in inside)) & ours if inside else set()
            if len(covered) >= 0.7 * len(ours) and (not texts or len(inside) > 1 and len(covered) > has):
                score, texts, has = len(covered) / len(ours), [there[i] for i in inside], len(covered)
            # Of several, all or none: half of a translation would pass for the whole.
            if len(one["keys"]) > 1 and len(texts) < len(one["keys"]) and has < 0.9 * len(ours) or sum(len(t[2]) for t in texts) < 20:
                texts = []
            report[slug]["found" if texts else "not found"] += 1
            if texts:
                out[one["id"]] = {"ur": "\n".join(dict.fromkeys(t[2] for t in texts)), "there": [t[0] for t in texts], "score": round(score, 2), "n": one["n"], "slug": slug}
        print(slug, len(there), "read;", dict(report[slug]), flush=True)
    return out


if __name__ == "__main__":
    where = Path(sys.argv[1])
    missing = json.loads((where / "no-urdu.json").read_text())
    number(where, missing)
    if "--fetch" in sys.argv:
        fetch(where / "urdu-pages", missing)
    (where / "urdu-more.json").write_text(json.dumps(match(where / "urdu-pages", missing), ensure_ascii=False, indent=0))
