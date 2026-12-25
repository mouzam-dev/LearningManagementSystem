#!/usr/bin/env python3
"""Makes the sound of Learn Dua's hadith duas and of Hadith, in the voices of the Arabic course's own clips.

    pip3 install edge-tts
    python3 ios/tools/dua_voices.py          # only the clips whose words changed
    python3 ios/tools/dua_voices.py --all

Writes ios/Daura/Resources/arabic/duas/<dua>-<line>-<voice>.mp3, and the same in arabic/hadith, which come with the app. Duas from the Qur'an are left
out: those are always a reciter's. The words sent to the voice are kept in voices.json of tools/duas and tools/hadith, to see what changed.
Run tools/duas.py and tools/hadith.py first.
"""
import asyncio
import json
import re
import sys
from pathlib import Path

import edge_tts

IOS = Path(__file__).resolve().parent.parent
VOICES = {"hamdan": "ar-AE-HamdanNeural", "fatima": "ar-AE-FatimaNeural"}


def pause(part, tr):
    """A phrase as it is said when stopping after it, unless its pronunciation keeps the last vowel."""
    if re.search("[aiu]$", tr or ""):
        return part
    if part.endswith("\u064b\u0627"):
        return part[:-2] + "\u064e\u0627"
    # No sukun in its place: with one, these voices swallow the last letter.
    return re.sub("[\u064b-\u0650]+$", "", part)


def spoken(line):
    parts, trs = line["ar"].split("، "), line["tr"].split(", ")
    return "، ".join(pause(p, trs[i] if len(trs) == len(parts) else None) for i, p in enumerate(parts)) + "."


async def make(folder, name, voice, text, gate):
    async with gate:
        for attempt in range(3):
            try:
                await edge_tts.Communicate(text, VOICES[voice]).save(str(folder / f"{name}-{voice}.mp3"))
                return
            except Exception:
                if attempt == 2:
                    raise
                await asyncio.sleep(2)


async def clips(book):
    """`book`: duas or hadith."""
    out, kept = IOS / "Daura/Resources/arabic" / book, IOS / "tools" / book / "voices.json"
    duas = json.loads((IOS / f"Daura/Resources/learn-{book}.json").read_text())["duas"]
    texts = {f"{d['id']}-{i}": spoken(line) for d in duas if "quran" not in d for i, line in enumerate(d["lines"])}
    made = json.loads(kept.read_text()) if kept.exists() and "--all" not in sys.argv else {}
    out.mkdir(parents=True, exist_ok=True)
    wanted = {f"{name}-{voice}.mp3" for name in texts for voice in VOICES}
    for file in out.glob("*.mp3"):
        if file.name not in wanted:
            file.unlink()
    gate = asyncio.Semaphore(4)
    todo = [(n, v, t) for n, t in texts.items() for v in VOICES if made.get(n) != t or not (out / f"{n}-{v}.mp3").exists()]
    await asyncio.gather(*(make(out, n, v, t, gate) for n, v, t in todo))
    kept.write_text(json.dumps(texts, ensure_ascii=False, indent=1) + "\n")
    size = sum(f.stat().st_size for f in out.glob("*.mp3"))
    print(f"{book}: {len(todo)} clips made, {len(wanted)} in all for {len(texts)} lines. {size / 1e6:.1f} MB")


async def main():
    for book in ("duas", "hadith"):
        await clips(book)


asyncio.run(main())
