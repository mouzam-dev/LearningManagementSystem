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

`urdu` is the Roman Urdu text in Urdu script, from arabic-urdu/ (one file for a unit, looked up by the Roman text). There
{1}, {2}… stand for the Arabic words of the Roman text, in order; the app gets them as {the words} and shows them in its
Arabic font. A text without one is left out, and the app shows the Roman Urdu.
"""
import json
import re
from pathlib import Path

IOS = Path(__file__).resolve().parent.parent
DATA = IOS.parent / "src/LMS.Infrastructure/Persistence/Seeding/Data"
WEBSITE_CLIPS = IOS.parent / "lms-angular/public/learn-arabic/audio"
OUT = IOS / "Daura/Resources/arabic"

clips = json.loads((IOS / "tools/arabic-clips.json").read_text())
quran = json.loads((IOS / "tools/arabic-quran.json").read_text())
website = json.loads((DATA / "arabic-audio.json").read_text())


ARABIC = re.compile(r"[\u0600-\u06ff]+(?:[ .!]+[\u0600-\u06ff]+)*")
urdu, missing = {"texts": {}, "options": {}}, set()
for file in sorted((IOS / "tools/arabic-urdu").glob("*.json")):
    for kind, found in json.loads(file.read_text()).items():
        for roman, text in found.items():
            # The first unit's words are kept, so that the same text reads the same everywhere.
            urdu[kind].setdefault(roman, text)


def in_urdu(roman, kind="texts"):
    """The text in Urdu script, or None."""
    words = ARABIC.findall(roman)
    count = iter(range(1, len(words) + 1))
    shape = ARABIC.sub(lambda _: f"{{{next(count)}}}", roman)
    text = urdu[kind].get(shape)
    if text is None:
        missing.add((kind, shape))
        return None
    used = sorted(int(n) for n in re.findall(r"\{(\d+)\}", text))
    if kind == "options" and " / " in roman:
        # Such an answer says it in English and in Urdu, so an Arabic word can be in it twice.
        assert {words[n - 1] for n in used} == set(words), f"Arabic words lost in: {text}"
    else:
        assert used == list(range(1, len(words) + 1)), f"Arabic words lost or repeated in: {text}"
    assert not re.search("[A-Za-z]", text), f"Latin letters in: {text}"
    return re.sub(r"\{(\d+)\}", lambda m: "{" + words[int(m[1]) - 1] + "}", text)


def with_urdu(words):
    """Words in Arabic, English and Roman Urdu, with the Urdu script added where there is one."""
    text = in_urdu(words["ur"])
    return {**words, "urdu": text} if text else words


def question(q):
    made = {"q": with_urdu({k: q["q"][k] for k in ("en", "ur")}), "options": q["options"], "answer": q["answer"]}
    options = [in_urdu(o, "options") if re.search("[A-Za-z]", o) else None for o in q["options"]]
    if any(options): made["urduOptions"] = options
    return made


# Who says a line of a dialogue, for practising it as the male or the female part.
SPEAKERS = {
    "m": """البائِع|يوسُف|كَريم|هِشام|طارِق|ياسِر|عُمَر|ماجِد|الأَب|نَبيل|أَبو بَكْر|سامي|سُلَيْمان|خالِد|مازِن|فَهْد|عُثْمان|عادِل|بِلال|رَشيد
        |المُشْتَري|القاضي|طَلال|الجَدّ|الزَّوْج|طالِب ١|طالِب ٢|عَلِيّ|عَبْد الرَّحْمٰن|زِياد|المُدَرِّس|سَعيد|حامِد|الطّالِب|فارِس|رَيّان|نَوّاف|إِبْراهيم
        |إِدْريس|المُوَظَّف|المُرْشِد|بَشير|الطَّبيب|مَنْصور|عَمّار|مُصْطَفى|إِسْماعيل|ناصِر|المُتَحَدِّث|المُسافِر|مُعاذ|أُسامَة|فَيْصَل|الضّابِط|ط١|ط٢|العَمّ|حَسَن
        |أَنَس|يوناس|فادي|جَعْفَر|الزّائِر|الصَّيّاد|ماهِر|بَسّام|عَبْدُ الرَّحْمٰن|زَيْد|صالِح|أَمير|ماركوس|صاحِبُهُ المُؤْمِن|سالِم|سُلْطان|سَلْمان|المُدير|هِنْري|سَليم
        |جَمال|الشّاعِر|ريتشارْد|رامي|صاحِبُ الجَنَّتَيْن|النَّجاشِيّ|الضَّيْف|حَمْزَة|ط ١|ط ٢|مُدَرِّس الحاسوب|وَليد|سُهَيْل|طَلْحَة|باسِل|نُعْمان|نُعْمان وَحَسّان
        |سامِر|مُدَرِّس الدّين|مُدَرِّس العُلوم|مُدَرِّس التّاريخ|مُدَرِّس الرِّياضَة|الحاجِب""",
    "f": """الأُمّ|سَلْمى|نورَة|هُدى|لَيْلى|سارَة|رَنا|المُعَلِّمَة|مَرْيَم|سُعاد|هِنْد|الجَدَّة|الزَّوْجَة|هالَة|فاطِمَة|المُوَظَّفَة|ماري|المُضيفَة|هاجَر|الطَّبيبَة|نَدى
        |المُدَرِّسَة|الخالَة|مُنى|حَنان|خَديجَة|رَهَف|أُمُّ خالِدٍ|خَوْلَة|أُنَيْسَة|الطّالِبات|عائِشَة""",
    # Everyone together.
    "all": "سُلْطان وَحَنان|الطُّلّاب|الجَميع",
    # Not a person: a text, an example, a heading.
    "": """النَّص|النَّصّ|مِثال|سُؤال|السُّؤال|جَواب|قاعِدَة|جُمْلَة|الخَبَر|تَرْتيب|رَفْع|نَصْب|جَزْم|تَدْريب|الفِقْرَة|آيَة|تَرْقيم|القِسْمُ الأَوَّل|القِسْمُ الثّاني
        |تَوْكيد مَعْنَوِيّ|تَوْكيد لَفْظِيّ|كِلا وَكِلْتا|أ|ب|ج|نَشاط|حَديث|بَيْتُ شِعْر|جُمْلَة ١|جُمْلَة ٢|جُمْلَة ٣|جُمْلَة ٤|بَدَل كُلٍّ مِنْ كُلّ|بَدَل بَعْضٍ مِنْ كُلّ
        |بَدَل اشْتِمال|القاعِدَة ١|القاعِدَة ٢|القاعِدَة ٣|القاعِدَة ٤|١|٢|٣|٤""",
}
PART = {name.strip(): part for part, names in SPEAKERS.items() for name in names.split("|")}


def dump(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, separators=(",", ":")))


def item(source, key, clip, new):
    """One line or word, with where its sound is. `new` is its name if it was made for the app."""
    made = {name: source[name] for name in ("who", "ar", "tr", "en", "ur", "src") if source.get(name)}
    if made.get("ur"): made = with_urdu(made)
    # Stops at a speaker not in the list, who would otherwise be left out of practice without a word.
    if made.get("who") and PART[made["who"]]: made["part"] = PART[made["who"]]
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
        whole = {"n": n, "title": with_urdu(lesson["title"]), "intro": with_urdu({k: lesson["intro"][k] for k in ("en", "ur")}),
                 "quiz": [question(q) for q in lesson["quiz"]]}
        if dialogue: whole["dialogue"] = dialogue
        if words: whole["words"] = words
        lessons.append(whole)
        listed.append({"n": n, "title": with_urdu(lesson["title"]), "lines": len(dialogue), "words": len(words), "questions": len(lesson["quiz"])})
    dump(OUT / f"{unit['id']}.json", {"id": unit["id"], "lessons": lessons})
    units.append({"id": unit["id"], "book": unit["book"], "unit": unit["unit"], "title": with_urdu(unit["title"]),
                  "bytes": sum(sounds.values()), "lessons": listed})

units.sort(key=lambda u: (u["book"], u["unit"]))
dump(OUT / "index.json", units)
print(f"{len(units)} units, {sum(len(u['lessons']) for u in units)} lessons, {silent} lines left to the device's voice, "
      f"{sum(u['bytes'] for u in units) / 1e6:.0f} MB of clips, {sum(f.stat().st_size for f in OUT.iterdir()) / 1e6:.1f} MB in the app")
print(f"{len(missing)} texts and answers without Urdu script")
