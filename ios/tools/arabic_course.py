#!/usr/bin/env python3
"""Makes the Arabic course for the iPhone app from the website's course data, which it only reads.

    python3 ios/tools/arabic_course.py

Writes ios/Daura/Resources/arabic: index.json (books, units, lessons and sizes) and one file for each unit.

A line's `audio` is one of:
    571df738642f9875         the website's clip
    book1/b1u01-l04-01       a clip made for the app, on audio.mujassir.com/arabic (arabic-clips.json: name and bytes)
    @b2u06-l07-06            a clip that comes with the app, in Resources/arabic
and is left out when there is none: the device's own voice reads it. A line that quotes the Qur'an has `quran`
instead (arabic-quran.json): the words to play from a reciter's recording. It never gets a computer's voice.
"""
import json
from pathlib import Path

IOS = Path(__file__).resolve().parent.parent
DATA = IOS.parent / "src/LMS.Infrastructure/Persistence/Seeding/Data"
WEBSITE_CLIPS = IOS.parent / "lms-angular/public/learn-arabic/audio"
OUT = IOS / "Daura/Resources/arabic"

clips = json.loads((IOS / "tools/arabic-clips.json").read_text())
quran = json.loads((IOS / "tools/arabic-quran.json").read_text())
website = json.loads((DATA / "arabic-audio.json").read_text())


def dump(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, separators=(",", ":")))


def item(source, key, clip, new):
    """One line or word, with where its sound is. `new` is its name if it was made for the app."""
    made = {name: source[name] for name in ("who", "ar", "tr", "en", "ur", "src") if source.get(name)}
    if key in quran:
        made["quran"] = quran[key]
    elif f"@{new}" in clips:
        made["audio"] = f"@{new}"
    elif clip:
        made["audio"] = clip.removesuffix(".mp3")
    elif new in clips:
        made["audio"] = new
    return made


OUT.mkdir(parents=True, exist_ok=True)
units, silent = [], 0
for file in sorted((DATA / "arabic").glob("*.json")):
    unit = json.loads(file.read_text())
    lessons, listed, sounds = [], [], {}
    for lesson in unit["lessons"]:
        n = lesson["n"]
        audio = website.get(unit["id"], {}).get(str(n), {})

        def make(field, short):
            items = []
            found = audio.get(short, [])
            for i, source in enumerate(lesson.get(field) or []):
                name = f"{unit['id']}-l{n:02}-{i + 1:02}"
                new = name if f"@{name}" in clips else f"book{unit['book']}/{name}"
                made = item(source, f"{unit['id']}-{n}-{short}-{i + 1}", found[i] if i < len(found) else None,
                            new if short == "d" else "")
                items.append(made)
            return items

        dialogue, words = make("dialogue", "d"), make("vocab", "v")
        for made in dialogue + words:
            sound = made.get("audio")
            if not sound:
                silent += "quran" not in made
            elif not sound.startswith("@"):
                sounds[sound] = clips[sound] if "/" in sound else (WEBSITE_CLIPS / f"{sound}.mp3").stat().st_size
        whole = {"n": n, "title": lesson["title"], "intro": {k: lesson["intro"][k] for k in ("en", "ur")},
                 "quiz": [{"q": {k: q["q"][k] for k in ("en", "ur")}, "options": q["options"], "answer": q["answer"]} for q in lesson["quiz"]]}
        if dialogue: whole["dialogue"] = dialogue
        if words: whole["words"] = words
        lessons.append(whole)
        listed.append({"n": n, "title": lesson["title"], "lines": len(dialogue), "words": len(words), "questions": len(lesson["quiz"])})
    dump(OUT / f"{unit['id']}.json", {"id": unit["id"], "lessons": lessons})
    units.append({"id": unit["id"], "book": unit["book"], "unit": unit["unit"], "title": unit["title"],
                  "bytes": sum(sounds.values()), "lessons": listed})

units.sort(key=lambda u: (u["book"], u["unit"]))
dump(OUT / "index.json", units)
print(f"{len(units)} units, {sum(len(u['lessons']) for u in units)} lessons, {silent} lines left to the device's voice, "
      f"{sum(u['bytes'] for u in units) / 1e6:.0f} MB of clips, {sum(f.stat().st_size for f in OUT.iterdir()) / 1e6:.1f} MB in the app")
