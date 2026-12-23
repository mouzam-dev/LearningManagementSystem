#!/usr/bin/env python3
"""Writes Daura/Resources/salah-en.json, the English of Learn Salah's book, from tools/salah-english/*.txt.

Each line is `page.paragraph text`, counted as in salah.json (`c1` is a chapter's name). Checks that every paragraph
shown in the app has its English and that the marks (rulings in red, notes) match the Urdu.
"""
import json, re, pathlib

root = pathlib.Path(__file__).resolve().parent
book = json.loads((root / "../Daura/Resources/salah.json").read_text())
english = {}
for file in sorted((root / "salah-english").glob("*.txt")):
    for line in file.read_text().splitlines():
        if line.strip():
            key, text = line.split(" ", 1)
            assert key not in english, f"twice: {key}"
            english[key] = text.strip()

wanted = {f"c{c['id']}" for c in book["chapters"]}
problems = []
for page in range(3, 49):
    for index, block in enumerate(book["pages"][str(page)]["ur"]):
        if block["t"] == "image":
            continue
        key = f"{page}.{index}"
        wanted.add(key)
        roman = book["pages"][str(page)]["roman"][index]["ur"]
        text = english.get(key, "")
        for tag in ("<red>", "ﷺ"):
            if text.count(tag) != roman.count(tag):
                problems.append(f"{key}: {tag} {roman.count(tag)} in the book, {text.count(tag)} in English")
        if re.findall(r"(?<=[^\s(])\((\d+)\)", text) != re.findall(r"(?<=[^\s(])\((\d+)\)", roman):
            problems.append(f"{key}: notes differ")
        if text.count("<red>") != text.count("</red>"):
            problems.append(f"{key}: a mark is not closed")
print("missing:", sorted(wanted - english.keys()), "unknown:", sorted(english.keys() - wanted))
print("\n".join(problems) or "marks match")
if wanted == english.keys():
    out = root / "../Daura/Resources/salah-en.json"
    out.write_text(json.dumps(english, ensure_ascii=False, separators=(",", ":")))
    print("written:", len(english), "texts,", out.stat().st_size // 1024, "KB")
