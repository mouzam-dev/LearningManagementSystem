# Recitation checker

The service behind the site's "Recite & check" page. A person presses Recite once and reads on; it follows word by word
and stops at the first clear mistake. The site's API (`ReciteController`) signs people in and passes their sound on.
Sound is checked in memory and never saved.

## Run it on a PC

1. `python -m venv recite\.venv` (Python 3.12), then install `recite\requirements-test.txt` into it.
2. From https://huggingface.co/HisnLabs/tajweed-v2 (commit `b3b0503`) put `imam.py` and `config.json` in `recite\model\`,
   and `onnx/model-fp32.onnx` in `recite\model\onnx\`. Licence: Apache-2.0.
3. `recite\.venv\Scripts\python.exe recite\server.py`, next to the API and the Angular site. Self-check:
   `test_follower.py` the same way; `test_qaida.py` for the Qaida check (its teacher sounds, `qaida-teacher.json`,
   are made by `make_qaida_teacher.py` from `ios/QaidaAudio`).

## On Fly.io

A private app of its own, `duare-shariye-recite`: `fly deploy recite --flycast --ha=false`. It needs a dedicated
(performance) CPU and sleeps when nobody recites (waking takes 1 to 2 s). Measured there: 0.33 s a step for one person,
0.58 s for two at once, 0.77 s for three; a fourth is asked to wait. From the PC used for testing, the trip to Singapore adds about
0.5 s, so a step is 0.8 to 0.9 s of sound. With 0.9 s steps 23 of the 109 correct learner clips below were stopped, not 20.
Minshawy's Juz Amma (2,308 words) had no false stop at that length, and 16 words marked to check.

## How it decides

`follower.py` hears about the last 10 seconds three times a second and works out which word has been reached, allowing
pauses, repeats, the isti'adha and the basmala. A word is judged once the next one has begun. The model's own first guess
wrongly flags about a third of good learners' words, so a mistake counts only if it fits the sound clearly better than the
correct word (above 30: stop, above 12: mark and go on). A doubt about only the first sounds after a breath never stops.

## Results, streamed in 0.3 s pieces like the page does

Correct recitation by well-known reciters (everyayah.com). Every stop here is a false one:

| | Recitation | False stops |
|---|---|---|
| Juz Amma and Al-Fatihah, Minshawy | 66 min, 2,337 words | 4 |
| 32 other surahs, Alafasy: 36, 55 and 67 whole, 2:253-257, 2:280-286, the openings of 28 others | 66 min | 0 |

Before the last fixes, all of Juz Amma by Husary, Alafasy and Minshawy gave 22 false stops in 6,924 words. Most of the
other surahs have only had their openings tested, or nothing.

How soon it stops: about 3.5 s into the next ayah when a slow reciter skips one (168 skips).

Learners, one ayah per clip, 9 short Juz Amma surahs, human-labelled (RetaSy/quranic_audio_dataset):

| | Labelled correct (109) | Labelled incorrect (111) |
|---|---|---|
| Stopped or lost | 20 (18%) | 68 (61%) |
| Finished, with a word marked to check | 27 | 23 |
| Finished with nothing marked | 56 | 14 (13%) |
| Last word never accepted | 6 | 6 |

Correct clips stopped: 6 of 25 by women, 1 of 21 by men (the rest don't say). Too few to be sure, but worth testing.
The model's authors list this dataset among theirs, so it may have learned from some of these clips. They and the reciters above were also used to find and fix faults, so expect somewhat worse on new voices.

Limits: the first three sounds after pressing Recite or Continue are not judged (a rule in `imam.py`); tajweed tips have
not been checked against a teacher; a real microphone and children have not been tested.
