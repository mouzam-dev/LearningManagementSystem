# 5. Recitation engine and speech model

How the iPhone app hears a recitation and decides, word by word, whether it was right. Everything runs on the phone; no voice is sent
anywhere. This document is enough to port the engine to Kotlin. The screens that use it are in
[4. Nazra and Hifz](04-nazra-hifz.md). Read [the Android plan](../../PLAN.md) first (modules `recite-engine` and `recite-model`).

- **iOS facts** were read from the code on 22 December 2026. Where the text gives a formula, port it exactly: the limits were
  measured with these exact calculations.
- **Android (suggestion)** marks advice, not iOS behaviour.
- "Sound" means one letter-like sound of the model's alphabet, not audio. "Heard" means what the model wrote down.

**Contents**

1. [Overview](#1-overview)
2. [Audio input](#2-audio-input)
3. [The sound picture (mel)](#3-the-sound-picture-mel)
4. [The model](#4-the-model)
5. [From model output to sounds](#5-from-model-output-to-sounds)
6. [The sound alphabet](#6-the-sound-alphabet)
7. [The sounds files and building the reference](#7-the-sounds-files-and-building-the-reference)
8. [Comparing two lists of sounds](#8-comparing-two-lists-of-sounds)
9. [The follower: public interface](#9-the-follower-public-interface)
10. [The follower: algorithm](#10-the-follower-algorithm)
11. [Finding skipped words and lost reciters](#11-finding-skipped-words-and-lost-reciters)
12. [The teacher: remarks on each word](#12-the-teacher-remarks-on-each-word)
13. [Rating a word](#13-rating-a-word)
14. [Rules](#14-rules)
15. [Likeness (Qaida)](#15-likeness-qaida)
16. [Voice gate (Qaida)](#16-voice-gate-qaida)
17. [Checker, threads and session](#17-checker-threads-and-session)
18. [Model download](#18-model-download)
19. [Tests to port and reference values](#19-tests-to-port-and-reference-values)
20. [Android approach](#20-android-approach)
21. [Acceptance checks](#21-acceptance-checks)
22. [Source](#22-source)
23. [Open points](#23-open-points)

---

## 1. Overview

```
microphone → 16 kHz mono → pieces of 0.3 s or more
  → Follower.feed(piece): adds it to the audio it holds (up to 28 s)
      → mel picture → model → 43 numbers per 20 ms → list of sounds with times
      → align with the expected sounds of the surah
      → remarks per word (Teacher) → level per word (rate)
  → Answer: state, words judged now, how far, which word next
```

Each `feed` hears **all** the audio still held, not only the new piece. Finished words are dropped from the front so this stays short.

| Part | Job | Used by |
|---|---|---|
| `Ear` | Mel picture, model, decoding | All |
| `SurahSounds`, `Passage` | Expected sounds of any run of words | Nazra, Hifz, full surah |
| `Follower` | Follows a recitation and judges words | Nazra, Hifz, full surah |
| `Teacher` | Tajweed and letter remarks | Follower |
| `Likeness` | Compares a try with the teacher's recording | Qaida only |
| `VoiceGate` | Notices when a voice begins and ends | Qaida only |

---

## 2. Audio input

| Item | Value |
|---|---|
| Format into the engine | Float, −1 to 1, 16,000 Hz, mono |
| Format from the microphone session | Int16 little-endian, 16,000 Hz, mono; divided by 32768 |
| Silence added inside `Ear.hear` | 6,400 zero samples (0.4 s) before **and** after, on every check |
| Shortest audio judged | 16,000 samples (1 s) held; less only collects |
| Longest audio held | 28 s |

---

## 3. The sound picture (mel)

The Whisper picture: 80 bands, 100 frames a second. Input is the padded audio (`n` samples).

1. **Width** `= min(3000, (n / 160) / 2 * 2)` with whole-number division, so it is even and at most 30 s.
2. **Edges:** mirror 200 samples at each end without repeating the edge sample: before the start come `audio[200] … audio[1]`; after the
   end come `audio[n−2] … audio[n−201]`.
3. **Frames:** 400 samples, one every 160 samples, for `t = 0 ..< width`.
4. **Window** (periodic Hann): `w[i] = 0.5 − 0.5 · cos(2π · i / 400)`.
5. **Power** for 201 bins `k = 0…200`: `re² + im²` of the 400-point Fourier transform.
6. **Filters:** 82 points. `mel_i = 45.245640471924965 · i / 81`;
   `hz_i = mel_i · 200 / 3` when `mel_i < 15`, else `1000 · exp(ln(6.4) / 27 · (mel_i − 15))`.
   Bin frequency `f = k · 40`. For band `b`: `up = (f − hz_b)/(hz_{b+1} − hz_b)`, `down = (hz_{b+2} − f)/(hz_{b+2} − hz_{b+1})`,
   weight `= max(0, min(up, down)) · 2 / (hz_{b+2} − hz_b)`.
7. **Log:** `x = log10(max(x, 1e-10))`.
8. **Scale:** `floor = (largest x in the whole picture) − 8`; value `= (max(x, floor) + 4) / 4`.
9. **Layout:** one row per band: `picture[b · width + t]`.

The floor depends on the loudest value of the whole picture, so a picture cannot simply be joined from older ones after step 7.
iOS does step 5 as one matrix multiplication with prepared sine and cosine waves; the result is the same as a Fourier transform.

---

## 4. The model

| Item | Value |
|---|---|
| Name | HisnLabs Tajweed v2, Hugging Face `HisnLabs/tajweed-v2`, commit `b3b0503`, licence Apache-2.0 |
| Kind | Whisper-base encoder (6 layers, width 512, 8 heads) and one linear layer that names the sound of every 20 ms |
| iOS input | `mel`, Float32, `[1, 80, width]`, width 80 to 3000 |
| iOS output | `logprobs`: natural-log probabilities, frames × 43 (flat, frame by frame). Frames ≈ width / 2 |
| Precision | Half precision on iOS |
| Where it runs on iOS | Processor only. iPhone 17 Pro: loads in 0.1 s, 13 ms a check. The graphics chip took 6 s and 35 ms, and may not run in the background |

The iOS file is Core ML and **cannot be used on Android**. The original ONNX file `onnx/model-fp32.onnx` takes two inputs: `mel`
float32 `[1, 80, T]` and `riwaya` int64 `[1]`, which must be `0` (Hafs). The iOS export fixed that choice inside the model.

In half precision, compute the log-probabilities as `x − logSumExp(x)`. Softmax first and log after it gives log(0) = −∞.

---

## 5. From model output to sounds

`hear(audio)` returns `sounds`, `sure` (one per sound), `times` (one per sound **plus one more at the end**), `chances` (the raw
frames × 43 table) and `frames`.

- `step = padded sample count / 16000 / frames`; `lead = 0.4` seconds.
- For each frame `t`, `best` = the label with the highest value (the first one, if equal).
- `best == 0` means "nothing" (blank).
- If `best != 0`: `end = (t + 1) · step − lead`. If also `best != last`: add the sound, with `sure = exp(value)` and
  `time = (t + 0.5) · step − lead`.
- Then `last = best`, also when it is 0. So the same sound twice needs a blank between.
- After the last frame add `end` to `times`.

**Likelihood** — `likelihood(script)`: how well the audio fits a list of sounds. It is the CTC forward score:

- `2n + 1` labels: blank, sound 1, blank, sound 2, … blank.
- Frame 0: only the first two labels may start.
- Each later frame: stay, or come from one label before, or (only for a sound, and only when it differs from the sound two labels
  before) from two before. Add in log space, then add the frame's value for the label.
- Result: log-sum of the last two labels; for an empty script, the first label.

Use Double for the running values.

---

## 6. The sound alphabet

42 sounds. The id is the place in this list, from 1; 0 is blank.

| Ids | Code points |
|---|---|
| 1–28 | `ء ب ت ث ج ح خ د ذ ر ز س ش ص ض ط ظ ع غ ف ق ك ل م ن ه و ي` |
| 29 | `ا` long a |
| 30, 31 | U+06E6 long i (small ya), U+06E5 long u (small waw) |
| 32, 33, 34 | U+064E fatha, U+064F damma, U+0650 kasra |
| 35, 36, 37 | U+06EA, U+0640, U+0672 (each used once or twice in the whole Qur'an) |
| 38 | U+0687 qalqalah |
| 39 | U+06BA ikhfa |
| 40 | U+06FE iqlab |
| 41, 42 | U+06DC, U+0619 |

A held sound is written several times: a madd of 4 counts is four `ا`.

**Work with code points.** Vowel signs join onto letters when text is read as characters. Turn text into ids at once and compare only
ids. Unknown code points are dropped without an error.

| Set | Members |
|---|---|
| `long` | ا, U+06E5, U+06E6 |
| `vowels` | fatha, damma, kasra |
| `lengthMarks` | ikhfa, iqlab, qalqalah |
| `explained` | `long` + qalqalah, ikhfa, iqlab, ن, م |

`brief(sounds)` removes lengths: a run of the same sound becomes one.

---

## 7. The sounds files and building the reference

### Files

`ios/Daura/Resources/recite-sounds/recite-001.json` … `recite-114.json`: 114 files, 7.9 MB, 77,433 words. They can be copied to the Android app
unchanged. They are made by `recite/export_ios.py` and then `recite/mark_madd_ios.py`; both must run, as the first writes no madd or
qalqalah units.

| Field | Type | Meaning |
|---|---|---|
| `ayat` | `[[String]]` | The words of each ayah, to show and count |
| `forms` | `[[Int]]` | For each word of the surah, 4 numbers: which piece to use |
| `opening` | `[[Int]]` | The same 4 numbers for the 9 opening words: isti'adha (5), basmala (4) |
| `joins` | `[[Int]]` | For each ayah, 4 numbers where the opening meets it |
| `isBasmala` | `[Int]` | 1 when the ayah is itself the basmala (only 1:1), else 0 |
| `pieces` | `[[String, [unit]]]` | The sounds of one word in one form, and what to listen for in it |

**The four forms** of a word are at index `before · 2 + after`, where `before` = 1 when a word of the same breath comes before it and
`after` = 1 when one follows:

| Index | Form |
|---|---|
| 0 | Alone |
| 1 | First of a breath |
| 2 | Last of a breath |
| 3 | In the middle |

**`joins[ayah]`:** 0 = the ayah's first word after the opening, last of the breath; 1 = the same, with a word following; 2 = the last
opening word, first of the breath, going on into the ayah; 3 = the same, with a word before it.

**A unit** is `[s, e, kind, word, golden, rule, sound]`: sounds `s ..< e` of the piece; `word` is 0 in a piece, or −1 for an idgham that
counts for the word before (only in forms 2 and 3); `golden` is the count a teacher expects. One shadda (69:28) reaches into the next word.

| kind | Name | rule | Madd | Accepted counts | Name in remarks |
|---|---|---|---|---|---|
| 0 | madd | 0 | none | – | |
| 1 | qalqalah | 1 | natural | 2 | "natural madd" |
| 2 | ikhfa | 2 | separated | 2, 4, 5 | "separated madd (munfasil)" |
| 3 | iqlab | 3 | joined | 4, 5, 6 | "joined madd (muttasil)" |
| 4 | ghunnah | 4 | joinedAtStop | 4, 5, 6 | "joined madd at a stop" |
| 5 | idghamGhunnah | 5 | necessary | 6 | "necessary madd (lazim)" |
| 6 | shadda | 6 | beforeStop | 2, 4, 6 | "madd before a stop (ʿarid)" |
| 7 | idgham | 7 | soft | 2, 4, 6 | "soft madd (lin)" |
| | | 8 | badal | 2 | "madd after a hamza (badal)" |
| | | 9 | softHamza | 4, 6 | "soft madd before a hamza (lin)" |

The two halves of this table are separate lists. "Soft" means rule 7 or 9.

### Passage

A passage is what may be recited from one ayah on: **opening + the surah from that ayah to its end**.

- `intro` = 5 if that ayah is the basmala, else 9. Word numbers inside a passage count from the first opening word.
- `count` = `intro` + the words from that ayah on.
- `stops` = {5, `intro`, the end of every ayah}.

**`phrase(a, b)`** puts words `a ..< b` together as one breath. For word `i`, with `before = i > a` and `after = i + 1 < b`:

1. `i < intro`: if it is the last opening word and `after`: `joins[first][before ? 3 : 2]`; else `opening[i][before·2 + after]`.
2. `i == intro` and `before`: `joins[first][after ? 1 : 0]`.
3. Otherwise `forms[word in surah][before·2 + after]`.

Add the pieces' sounds one after another; move each unit's `s`, `e` by the sounds before it; add `i − a` to its `word`. Keep each word's
span `(s, e)`.

`sounds(a, b)` = `brief(phrase(a, b).sounds)`. Both are kept in memory: up to 4,096 phrases and 8,192 brief lists, emptied when
more. This matters for speed: the aligner asks for thousands.

**Joining phrases** (stops and repeats): add them one after another, moving spans and units; keep for every word its passage number
(`index`), and mark the last word of each part as a breath end (`ends`).

**`only([ayat])`** makes a small surah of the chosen ayat, in the given order, with words counted from 0. The practice screens use it for one
ayah or a selection.

---

## 8. Comparing two lists of sounds

### `changes(a, b)` — blocks of equal, replace, insert, delete

The usual edit distance (each step costs 1). Several ways are often equally short, and the choice matters. Do it exactly so:

1. Cut the common start, then the common end.
2. Fill the table `d` for the middle.
3. Walk back from the end, while both have sounds left:
   - if `d[i][j] − d[i−1][j] == 1` → **delete**, `i −= 1`;
   - else `j −= 1`; then if `j > 0` and `d[i][j] − d[i−1][j] == −1` (with the new `j`) → **insert**;
   - else `i −= 1`; a **replace** if the sounds differ, nothing if equal.
4. What is left of `a` are deletes, then what is left of `b` are inserts.
5. Join neighbouring steps of the same kind into blocks; fill the gaps with equal blocks.

This copies the Python Levenshtein library, with which the limits were measured.

### `places(ref, heard, changes)` — where each expected sound is in the heard sounds

For each block and each `k` from its `a` start to its `a` end, both included:
`place[k] = b.start + round((k − a.start) · b.length / a.length)`, or `b.start` when the block has no `a`. **Round halves to the even
number** (`Math.rint` in Kotlin). Later blocks overwrite earlier ones. The last place is always the number of heard sounds.

### `apart(expected, heard)` — how many sounds differ when the last word may be half said

Edit distance, but the end of `expected` may be missing for a cost of 1:
`min( d(all of expected), 1 + d(first c of expected) for c from max(0, h − 4) to h + 1 )`, where `h` is the number of heard sounds.
If nothing was heard: 0 when nothing was expected, else 1.

---

## 9. The follower: public interface

```
Follower(surah, ear, start = 0, strict = false, keepGoing = false)
feed(chunk: FloatArray): Answer      // may throw if the model fails
```

| Argument | Meaning |
|---|---|
| `start` | The word to begin from, counted in `surah`. Must be below the number of words |
| `strict` | Also stop at doubtful words. No screen uses it |
| `keepGoing` | Never stop: mark mistakes and missed words, find the reciter again. Used by Ayah by Ayah and Hifz. Full Surah uses `false` |

| `Answer` field | Meaning |
|---|---|
| `state` | `listening`, `mistake`, `lost`, `finished` |
| `done` | Words judged so far. After a mistake or when lost: the word to go on from |
| `at` | The word being recited now, often a little ahead of `done` |
| `words` | Only the words judged (or judged again) in this call |
| `begun` | Whether a recitation was recognised. With `keepGoing` it is true from the start |

| `Word` field | Meaning |
|---|---|
| `index` | Word number, in the surah given |
| `level` | `ok`, `tip`, `maybe`, `likely` |
| `notes`, `rules` | Two lists of the same length: the text, and what it is about |
| `time` | Start and end in seconds of **all** the sound ever given to this follower; nothing if not heard |

| Level | Means | Shown as |
|---|---|---|
| `ok` | Right | "Correct" |
| `tip` | Right word, with a fine point of tajweed | "Correct, with a tajweed tip" |
| `maybe` | Doubtful | "Can be improved" |
| `likely` | Clear mistake, or missed | "Mistake or missed" |

A word can be reported again later with another level. The newest report counts.

---

## 10. The follower: algorithm

### Constants

| Name | Value | Meaning |
|---|---|---|
| likely | 30.0 | How much better the audio must fit the mistake than the right word: clear mistake |
| maybe | 12.0 | The same: doubtful |
| after | 4 | Sounds heard after a word before it is judged |
| quiet | 0.8 s | Silence that ends the last word |
| back | 10 | Words a reciter may go back to repeat |
| window | 10 s | Audio held before old words are dropped |
| longest | 28 s | Most audio held |
| keep | 2 | Finished words kept in front |
| sure | 8 | How well the first sounds must fit before it has begun |
| lost | 0.5 | Share of sounds that may differ |
| leaping | 1.0 | Cost of a jump forward |

### State it holds

`audio`; `origins` (which sample of all the sound each stretch of `audio` came from); `done`; `at`; `starts` (words where the audio may
begin); `suspect`; `leap`; `misses`; `begun`; `missed` (set of words left out).

### Setup

Find the ayah that holds `start`. Make the passage from that ayah. `done = start` as a passage word. Then `starts` =

- `start` is an ayah's first word: {0, 5, `intro`}. The reciter may say isti'adha and basmala, only basmala, or neither.
- otherwise: {`intro`} and every word from `max(intro, done − 10)` to `done`.

### Each `feed`

1. Add the chunk. If less than 1 s is held, answer `listening` with no words.
2. If not `begun`: **wait for the beginning**. Else **follow**.
3. Answer `at` as `max(at, intro)`, in surah words.

### Waiting for the beginning (only without `keepGoing`)

1. Hear the audio. Fewer than 4 sounds: keep only the last 2 s; still listening.
2. Score how well the last sounds heard fit the start. For each of `starts`: take the brief sounds of the next 25 words; align so that it may
   begin anywhere in the heard sounds and must end at the last heard sound; +1 for a match, −1 for a wrong, extra or missing sound.
   Take the best, looking after every expected sound.
3. Score below 8: if 20 s or more are held, or 8 s or more with a score below 4, keep only the last 4 s. Still listening.
4. Otherwise it has begun. If the fit starts at the third-or-later heard sound (index ≥ 3), drop the audio up to 0.1 s before it. If 1 s is still
   held, follow at once.

### Follow

1. **Too long.** More than 28 s held:
   - without `keepGoing` → `lost`;
   - with it: keep the last 15 s, set `misses` to 0, hear, [locate](#locate-where-is-the-reciter-now). Found → jump. Not found → keep the last 4 s.
2. **Hear.** Fewer than 4 sounds: keep the last 2 s, listening.
3. **Align** (below). It gives `parts` (runs of words recited, in order) and `differ` (share of sounds that differ).
4. **Does not fit:** at least 12 sounds heard and `differ > 0.5`: `misses += 1`.
   - without `keepGoing`: `lost` at the 4th miss in a row; before that listening.
   - with it: from the 2nd miss try `locate`. If found: words up to `lastSaid(limit = done + 12)` are reported `ok`, then jump. Else listening.

   Otherwise `misses = 0`.
5. `reached` = last word of the last part. `at = reached`, unless `reached` is one or two words behind `at` (that is doubt, not a repeat).
6. Join the parts' phrases, find `changes`, `places` and the [teacher's remarks](#12-the-teacher-remarks-on-each-word).
7. **Quiet?** `unheard` = seconds held − time of the last sound's end. Quiet when `unheard ≥ 0.8` **and** (`unheard > 3` **or** more than 70% of the
   last 8 tenths of a second are silent). When quiet, cut the audio to 2 s after the last sound, so a long pause does not fill the window.
8. **Judge the words** in order (below).
9. All words done → `finished`.
10. With `keepGoing`, when quiet and words are still waiting: try `gap`, then `locate(unlessAt = done)`; if one is found, jump. No more sound may
    come to prove what was left out.
11. **Trim:** if 10 s or more are held, find the word `min(done, reached − 1) − 2` (its last time in the parts); drop the audio up to 0.1 s
    before it; `starts` = only that word.

**A tenth of a second is silent** when its RMS is below 0.25 × the 75th percentile of all tenths held (percentile with straight-line
interpolation). A long madd also gives no new sounds for a while, so the loudness must really drop.

**A pause** between two heard sounds: at least 3 silent tenths between their times.

### Judging word `k` of the joined parts

1. *Leap* (`keepGoing`): the word is beyond `done` and the word before it in the parts is `done − 1`, so the reciter went on with a later
   ayah. Wait until 4 sounds follow it (or quiet, if it is the last word). The first time, remember it in `leap` and stop here. The second time,
   jump to it.
2. Skip the word if it was judged before (unless it is in `missed`), or if it comes again later in the parts: the last time counts.
3. **Enough heard?** The last word needs quiet **and** `complete` (its brief heard sounds are at least 70% of its brief expected sounds). Any
   other word needs 4 heard sounds after it. If not, stop judging for now.
4. [Rate](#13-rating-a-word) it.
5. If it was in `missed`: when the level is not `likely`, take it out of `missed` and report it. Go on.
6. Level `likely`:
   - First time: remember it as `suspect` and stop here. More audio may clear it.
   - Second time in a row (`suspect` is this word):
     - `keepGoing`: a `gap` → jump from its first missing word; else `locate(unlessAt = word)` → jump; else report `likely`, `done += 1`, go on.
     - otherwise → state `mistake`: with a `gap`, the word reported is the first **missing** one, note "skipped", rule `word`, and `done` is set to
       it; else the word itself.
7. Any other level: report it, `done += 1`.

`suspect` is set again after every pass: to the doubtful word, or to nothing.

### Align: which words were recited

Heard sounds are brief (no lengths). A part is `(a, b)` = words `a ..< b`.

- `limit = min(count, largest start + heard / 3 + 3)`.
- **Cost** of a list of parts = `apart(all their sounds joined, heard)` + a penalty at each border, where the part before ends at `k` and the next begins
  at `a`. When joining, a sound equal to the one before it is left out.

| Border | Penalty |
|---|---|
| `a > k` (jump forward, only `keepGoing`) | 1.0 + 0.3 × ayah ends strictly between |
| `a < k` (goes back) | 3 + 0.1 × words back |
| `a == k` at a stop | **−1** |
| `a == k` elsewhere, a pause was heard within 4 sounds | 0.5 |
| `a == k` elsewhere, no pause | 3 |

1. Best single part: every start below `limit`, every end up to `limit`. The first of equals wins.
2. Then again and again: take each part `(a, b)`, cut it at each `k` in `a+1 … b`, and put in a new part from `j`: each `j` in
   `max(0, k − 10) … k`; plus, with `keepGoing` when `k` is a stop beyond `intro`, the next 3 ayah starts. If the part cut was the last one, the new
   part may end anywhere up to `limit` (up to `j + heard/3 + 3` for a jump forward); otherwise it ends at `b`.
3. Take the best option if it is cheaper than before; else stop.
4. `differ = apart(joined sounds, heard) / heard`, without penalties.

---

## 11. Finding skipped words and lost reciters

### `gap`: were words left out?

Tries leaving out words `p ..< q` in the last part (which begins at `a`):

- `p` from `max(a + 1, done − 1, intro)` to `done + 1`. With `keepGoing` and more than one part, from `a` instead of `a + 1`.
- `q` from `p + 1` to `p + 10`; the audio then ends at a word from `q + 1` to `q + 8`.
- Cost = `apart` of the sounds with the words left out. Smallest cost, then smallest `p`, then smallest `q`.
- Accept only if `cost ≤ differ × heard − 2`: at least 2 sounds better.

### `locate`: where is the reciter now?

1. Take the last 80 brief heard sounds. Fewer than 12: not found.
2. Compare with the brief sounds of the **whole passage** without the opening, built ayah by ayah (each ayah as one breath).
3. Local alignment: +1 match, −1 otherwise, never below 0.
4. A place counts when it reaches one of the last heard sounds (`j ≥ m − 2`, `j` counted from 1) and scores at least 12.
   `rank = score − min(10, words away from done / 12) − (2 if it is behind done)`. It needs rank ≥ 12; the highest wins. The Qur'an repeats phrases, so far places must match better.
5. `unlessAt = w`: not found if the match simply goes through word `w` (first word ≤ `w` ≤ last word + 1).
6. The match may begin inside a word. If it is at most `max(2, half the word's sounds)` in, start at that word and move the heard place back by
   as many sounds. Else start at the next word.

### `lastSaid`: how far did they get before the jump?

Sounds heard before the jump, brief; at least 3, else `done`. For each start and each end from `done − 3` to the limit, cost = the changes against
them (each block counts its longer side). Best cost, only if below 0.4 × those sounds; else `done`.

### `jump`

Drop the audio up to 0.1 s before the new place. `starts` = that word, `at` = that word, clear `misses`, `suspect`, `leap`. If it is ahead: every word from
the first missing one up to it is reported `likely`, note "skipped", rule `word`, and added to `missed`; `done` moves to it. Going back marks
nothing.

---

## 12. The teacher: remarks on each word

A remark has: `clear` (a wrong letter, vowel or word) or not (a fine point of tajweed); `isWord`; `place`; `rule`; `text`.

**Unsure:** when the lowest `sure` of heard sounds `s − 1 … e` (`e` included) is below **0.3**, no remark.
**Onset:** differences in the first **3** expected sounds are never remarked on as letters: a microphone often clips them.

### Tempo

Seconds per count = the median time the natural madds of this phrase were held, divided by 2. Only madds not on a breath's last word, heard as 1 to 3 sounds, held between 0.08 and 2 s; at least 2 of them, else no tempo. The
time includes the short vowel before.

### Units

`near` = the run of the unit's sound around its place, one sound wider on both sides, grown over its neighbours; `n` its length. All
these remarks are fine points except the shadda.

| Kind | Remark when | Rule | Text |
|---|---|---|---|
| madd | `n` is 0 and not soft | by madd (below) | "… dropped: the vowel must be lengthened" |
| madd | `n` is more than 1 from the closest accepted count | by madd | "… too long: N counts instead of M counts" / "… too short: …" |
| qalqalah | none heard near | `qalqalah` | "qalqalah missing on X: let it bounce" |
| ikhfa | none, and a ن was heard | `ikhfa` | "ikhfaʾ: the nun was pronounced clearly; hide it with ghunnah" |
| ikhfa | some, but `n < golden − 1` | `ikhfa` | "ikhfaʾ: the ghunnah is too short" |
| iqlab | none heard near | `iqlab` | "iqlab: the nun becomes a hidden mim with ghunnah before ب" |
| ghunnah | `n < golden` | `ghunnah` | "ghunnah too short: hold the nasal sound for 2 counts" |
| idghamGhunnah | sound is not ن, and more ن heard than expected | `idghamGhunnah` | "idgham: the nun was pronounced; merge it into X" |
| idghamGhunnah | else `n < golden` | `idghamGhunnah` | "idgham with ghunnah: the ghunnah is missing" |
| idgham | more ن heard than expected | `idgham` | "idgham: the nun was pronounced; merge it into X" |
| shadda, idgham | `n` is exactly 1 | `shadda` | **clear:** "the shadda on X was not pronounced" |

Counting a madd's `n`:

1. A soft madd (rule 7, 9) that was heard gets +1.
2. If `n` is 4 or 5 and there is a tempo: counts = held time / tempo; ≥ 8.3 → 6, ≥ 7 → 5, else 4. The model often stops writing at 4.
3. A necessary madd heard as 3 or more (before step 1 and 2) counts as 6.
4. The "M" in the text is `golden` if that is accepted, else the closest accepted count.

"More ن heard": count ن in heard `s−2 ..< e` against expected `s−2 ..< e`.

### Other differences

For each block of `changes` that is not equal:

1. Skip if every expected sound in it belongs to a unit (other than qalqalah and long-vowel madds) and what was heard is only `explained`
   sounds or the expected ones.
2. Skip an insert at a madd that only adds that madd's sound.
3. Skip if it begins in the first 3 sounds.
4. Skip if both sides are equal once lengths, long vowels, ikhfa, iqlab and qalqalah are taken away, or if unsure.
5. Then:

| Block | Remark | Rule |
|---|---|---|
| replace, one short vowel by another | **clear** "wrong vowel: u (damma) instead of a (fatha)" (names: "a (fatha)", "u (damma)", "i (kasra)") | `vowel` |
| replace, other | **clear** "pronounced X instead of Y" | `letter` |
| delete of one long or short vowel | none | |
| delete, other | **clear** "a sound was dropped: X" | `letter` |
| insert at the very start or end | none | |
| insert of 2 or more long vowels only | fine "a vowel lengthened where there is no madd" | `maddExtra` |
| insert of 1 long vowel, or of 1 short vowel | none | |
| insert, other | **clear** "an extra sound: X" | `letter` |

### Whole words

- **Not heard:** the heard sounds of a word are at most a quarter (rounded down) of its expected ones → all its remarks are replaced by one clear
  remark "this word was not heard", rule `word`, `isWord`.
- **Even madds:** for each of separated, joined, beforeStop and badal that occurs at least twice in the audio held, take the lengths as
  the model wrote them (after +1 for soft, before the clock). If the longest and shortest heard differ by 2 or more: one fine remark on the word farthest from the rounded average (first of equals):
  "NAME: keep the same length every time (4 / 2 / 4)", rule `maddEven`.

| Madd | Rule |
|---|---|
| natural | `maddNatural` |
| separated | `maddSeparated` |
| joined, joinedAtStop | `maddJoined` |
| necessary | `maddNecessary` |
| beforeStop | `maddAtStop` |
| soft, softHamza | `maddSoft` |
| badal | `maddBadal` |

---

## 13. Rating a word

The model's first guess marks many good learners wrong, so a clear remark is only a reason to look closer.

1. No clear remarks → `ok`, or `tip` if there are fine ones.
2. Otherwise make 3 versions of the right word, with runs cut to at most 2, 4 and 6 sounds. (A madd held for less than its count is
   not a wrong letter.)
3. `gap = likelihood(all heard sounds) − best likelihood(heard sounds with this word replaced by a right version)`.
4. `gap ≤ 12` → the clear remarks are dropped: `ok` or `tip`.
5. `gap > 12` → the notes are the clear remarks only, and the level is `likely` if `gap > 30` (or `strict`), else `maybe`.
6. **Clipped start:** if the word is the first of a breath and all its clear remarks are in its first 3 sounds, and none is a whole-word
   remark, the level is at most `maybe`.
7. `time` = the word's heard start and end, moved to the clock of all sound given; nothing if the end is not after the start.

---

## 14. Rules

Raw names are stored in lessons and synced, so they must be the same on Android.

`word`, `letter`, `vowel`, `shadda` — the basics, always checked.

`maddNatural`, `maddSeparated`, `maddJoined`, `maddNecessary`, `maddAtStop`, `maddSoft`, `maddBadal`, `maddEven`, `maddExtra`, `ghunnah`,
`ikhfa`, `iqlab`, `idghamGhunnah`, `idgham`, `qalqalah` — tajweed, in this order.

The engine always looks for all of them. The app hides tips afterwards, by mode and settings (see
[Tajweed settings](04-nazra-hifz.md#13-tajweed-settings)). Titles and explanations are there too.

---

## 15. Likeness (Qaida)

Compares a try at a letter or line with the teacher's recording of it, and with the other recordings on the page. Both are heard by
`Ear`; no written reference is used.

- `count` = brief sounds of the teacher's recording; `frames` = frames of the try.
- `fit(x) = likelihood(brief sounds of x) − likelihood(brief sounds of the try)`, both in the try's audio; −∞ if `x` is empty.
- `own = fit(teacher)`; `lead = own − best fit among the others` (+∞ with no others).

| Result | When |
|---|---|
| `nothing` | The try has no sounds |
| `same` | `own ≥ −5·count − 2` and `lead ≥ −3 − 0.5·count` |
| `close` | `own ≥ min(−9·count − 18, −0.6·frames)` and `lead ≥ −12 − 0.8·count` |
| `different` | Otherwise |

Measured on 2,600 tries (changed adult voices, other reciters, a computer voice): 86% of right tries are "same" and 9% "close"; tries at
something else 3% and 12%. **No child's voice was tested.**

---

## 16. Voice gate (Qaida)

Notices the start and end of a try, by how loud the room is. Sound: 16 kHz mono, any piece size. Nazra and Hifz do not use it (they have
their own end-of-turn rule, see document 4).

**Setup:** `VoiceGate(length, room?, wait = 6)`; `length` = seconds the teacher takes.

| Value | Rule |
|---|---|
| Frame | 320 samples (20 ms), through a 120 Hz high-pass (second order, Q 0.7071), then RMS |
| `room` | Given value or 0.003, kept within 0.0004–0.03 |
| patience | 0.7 s if length < 2; 0.9 s if < 6; else 1.3 s |
| longest try | `min(28, max(6, length · 1.8 + 3))` seconds |
| `limit` | `wait + longest` |

**For each frame** (level `v`):

1. Warming up: pass over frames until 5 have had `v > 0.00001` (the microphone starts with pure silence).
2. `smooth += (v − smooth) · 0.35`. Keep the last 200 levels.
3. Room, once 15 levels are kept: `low = max(0.0004, the level at place count/8 when sorted)`. At exactly 15, if no room was given,
   `room = min(low, 0.012)`. Then: `low < room` → `room = low`; else, before the voice or with 200 levels, `room = min(0.05, room + (low − room) · 0.08)`.
4. `loud = max(0.0012, room · 2.6)`.
5. **Before the voice:** `streak + 1` if `v > loud`, else `streak − 2` (not below 0). At 6, with 15 levels: event `began`. Past the deadline (first `wait` seconds): event `silent`.
6. **During:** `peak = max(peak · 0.998, smooth)`. The frame has voice when `smooth` is above
   `max(0.001, room · 1.6, peak · 0.2)`; or, once the try is longer than `length + 0.5` s, above `max(loud, peak · 0.3)`.
7. **End:** quiet for `patience`; or for `patience + min(0.9, length · 0.2)` when the spoken time is not more than 75% of `length`.
   - Fewer than 10 frames of voice, or no pitch: only a noise. Wait again; deadline = `min(limit, max(deadline, now + 3 s))`.
   - else event `finished`.
8. Longest try or `limit` reached: `finished` if there is a pitch, else `silent`.

The try (`voice`) starts 0.5 s before the voice began.

**Pitch test:** high-pass again, halve to 8 kHz (average of pairs), windows of 320 samples every 160. Skip windows with energy ≤ 1e-7. For lags 4 to 80: likeness =
normalised product with the later window. It must fall below 0.2 and after that rise above 0.5 at a lag of 16 or more (500 to 100 Hz). 4 such windows make a voice.

High-pass numbers: `w = 2π·120/16000`, `a = sin w / (2·0.7071)`, `c = cos w`, `n = 1 + a`; `b0 = b2 = (1+c)/2/n`, `b1 = −(1+c)/n`,
`a1 = −2c/n`, `a2 = (1−a)/n`.

---

## 17. Checker, threads and session

### `RecitationChecker`

One for the whole app; it does one thing at a time, away from the screen's thread.

| Call | Does |
|---|---|
| `surah(n)` | Reads a sounds file on another thread, **not** in the checker's queue, so a surah opens while the model still loads |
| `prepare()` | Loads the model once and keeps it. Screens call it early |
| `begin(surah, from, keepGoing)` | Makes a new follower; returns its number |
| `feed(sound, id)` | Int16 sound → `Answer`. Returns nothing if `id` is not the newest: late pieces of an older recitation are dropped |

Missing model or file: "A part of the app is missing. Please install Daura again."

### `ReciteSession` (microphone)

| Item | iOS value |
|---|---|
| Audio session | play and record, mode "measurement" (no processing), speaker, Bluetooth headset allowed |
| Buffer | 2,048 frames in the device's own format, converted to 16 kHz Int16 mono |
| `take()` | Nothing until 0.3 s are waiting; then all of it, at most 25 s |
| Recording kept | In memory only, at most 600 s for each opening of the microphone |
| `levels` | The last 24 values for the animation |

Level: `dB = 10·log10(mean square / 32768² + 1e-9)`; `loudest` = the loudest dB so far (starts at −30); level =
`(dB − loudest + 28) / 28` kept within 0–1, and not below 0.7 × the level before.

**Loop** (in the practice screens): every 50 ms call `take()`; if there is a piece, `feed` it and wait for the answer. Only one feed runs at
a time, so when a check is slow the next piece is simply longer.

**Trouble:** a call, the assistant, or an unplugged headset → the screens pause. Microphone cannot start: "The microphone could not start.
Please try again."

---

## 18. Model download

| Item | iOS value |
|---|---|
| Version | `model-v1` |
| Address | `https://audio.mujassir.com/speech-models/recite/model-v1.bin` (weights only) |
| Size | 41 MB (41,232,790 bytes) |
| SHA-256 | `b258dac7c63d2524281cd8a7105ae0115b95002c542a54b78ce937aeb1928294` |
| Kept in | Application Support `ReciteModel/model-v1.mlmodelc`, not backed up |

1. Not saved yet: the practice screens show a card with a download button (texts in document 4). Nothing downloads by itself.
2. Tap: progress 0–100%. It goes on if the screen is left. A second tap does nothing while it runs.
3. When it has arrived: check the SHA-256. Wrong → error, and the file is deleted.
4. Delete older models, build in a folder called `building`, and only then give it the final name. So a half-made model is never used.
5. Ready: the screens load it at once.

| Error | Text |
|---|---|
| Network | "The download did not finish. Check your internet connection and try again." |
| Server answered badly, wrong checksum, no space | "The speech checker could not be downloaded. Please try again later." |

It cannot go on from where it stopped; a new try starts from 0.

---

## 19. Tests to port and reference values

There are no iOS unit tests for the engine. The Python server has recitation tests; they are the base.

### Follower tests (from `recite/test_follower.py`)

Audio: Husary 64 kbps from everyayah.com, 16 kHz mono, fed in pieces of 0.3 s, then 2 s of silence. Without `keepGoing`.

| Recited | Reference | Start | Expected |
|---|---|---|---|
| Al-Fatihah 1–7 | same | 0 | finished, done 29, no marks |
| 1, 2, 3, 3, 4, 5, 6, 7 (one repeated) | Al-Fatihah | 0 | finished, 29, no marks |
| Ayah 7 only | Al-Fatihah | 24 | finished, 29, no marks |
| 1, 2, 3, 5, 6, 7 (ayah 4 left out) | Al-Fatihah | 0 | mistake at word 10 |
| 1–7 | Al-Fatihah with "an'amta" changed to "an'amtu" | 0 | mistake at word 22 |
| Basmala, An-Naba 1–3 | An-Naba 1–3 | 0 | finished, 9, no marks |
| An-Naba 2–3 | An-Naba 1–3 | 2 | finished, 9, no marks |
| 10 s of silence | Al-Fatihah | 0 | done stays 0 |

These do **not** cover `keepGoing`, tips, `locate`, `jump`, `gap` or `lastSaid`.

### Reference values

Made on 22 December 2026 by compiling the iOS engine files unchanged. Use them as first unit tests.

**Mel.** Input: 6,400 zeros + 16,000 samples of `0.5·sin(2π·440·i/16000) + 0.25·sin(2π·1000·i/16000)` + 6,400 zeros. Width 180.
Allow about ±0.001.

| Band | Frame | Value |
|---|---|---|
| 0 | 0 | −0.56180 (also the lowest) |
| 10 | 90 | 1.34874 |
| 11 | 90 | 1.43820 (the highest) |
| 24 | 90 | 0.99167 |
| 25 | 90 | 1.19061 |
| 40 | 90 | −0.56180 |
| 11 | 39 | 0.37062 |
| 11 | 40 | 1.29267 |
| 11 | 139 | 1.43690 |

**Likelihood.** 4 frames, every value `ln(1/43)`:

| Script | Result |
|---|---|
| [1, 2] | −12.336751 |
| [1, 1] | −13.435363 |
| [] | −15.044801 |

**Changes, places, apart.** Letters stand for their sounds.

| a → b | Blocks (`a` range, `b` range) | Places | apart |
|---|---|---|---|
| كتب → كبت | equal 0–1, 0–1; insert 1–1, 1–2; equal 1–2, 2–3; delete 2–3, 3–3 | 0, 2, 3, 3 | 2 |
| سمن → لسم | insert 0–0, 0–1; equal 0–2, 1–3; delete 2–3, 3–3 | 1, 2, 3, 3 | 2 |
| بتثج → جثتب | insert 0–0, 0–1; replace 0–1, 1–2; equal 1–2, 2–3; replace 2–3, 3–4; delete 3–4, 4–4 | 1, 2, 3, 4, 4 | 4 |

**Passage.** Al-Ikhlas (112) from ayah 1: `intro` 9, `count` 24, `stops` 5, 9, 13, 15, 19, 24. `phrase(9, 13)`: 20 sounds, word spans 0–3, 3–7, 7–14,
14–20; units: shadda 7–9 (word 2, golden 2), natural madd 10–12 (word 2, golden 2), qalqalah 19–20 (word 3, golden 0).

### Android (suggestion): golden files

Record from the iOS engine, for about 20 clips: the 16 kHz sound, the mel picture, the log-probabilities, the sounds with times, and every
`Answer` for 0.3 s pieces. Then test each Kotlin step against its file:

1. Mel within ±0.001.
2. Follower **fed with the iOS log-probabilities**: every answer exactly equal. This separates engine mistakes from model differences.
3. The Android model on the iOS mel: same sound in at least 99% of frames.
4. The whole chain: same states, `done` and levels. Look at every difference.

Include with `keepGoing`: a skipped word, a skipped ayah, going back to it, a jump of several ayat, 30 s of silence, a long pause within an ayah, talking before
the recitation, and a short surah of short ayat.

### What the limits achieve (from `recite/README.md`, Python, 0.3 s pieces, without `keepGoing`)

| Material | Result |
|---|---|
| Juz Amma and Al-Fatihah, Minshawy, 66 min, 2,337 words | 4 false stops |
| 32 surahs, Alafasy, 66 min | 0 false stops |
| 109 correct clips of learners | 20 stopped (18%), 27 finished with a mark, 56 clean, 6 last word never accepted |
| 111 incorrect clips of learners | 68 stopped (61%), 23 marked, 14 passed as clean (13%), 6 last word never accepted |
| A skipped ayah | Noticed about 3.5 s into the next one |

Android must do as well on the same material. The tajweed remarks were not checked with a teacher, and children were not tested.

---

## 20. Android approach

All of this is a suggestion, within the decisions of the plan.

**Built (22 December 2026):** `recite-engine`, `recite-model` and `core.audio.mic`. `recite/golden/make.sh` runs the iOS engine files on a Mac and
writes down its answers; the Android tests compare theirs. Result: every answer equal on 600 made-up recitations (45,323 pieces) and, with
the iOS log-probabilities, on 23 real ones; with the Android model the same state, `done` and levels on those 23. The ONNX Runtime library
for Android reports its use to Microsoft by itself; the manifest of `recite-model` takes that out. Keep it out.

| Topic | Suggestion |
|---|---|
| Modules | `recite-engine`: pure Kotlin, no Android classes, so tests run on the computer. It takes an `interface Ear { hear(FloatArray): Heard }`. `recite-model`: ONNX Runtime and download |
| Model file | Write `recite/export_model_android.py`: Hafs only (fix `riwaya` to 0 inside), half precision, log-probabilities as output, same names `mel` and `logprobs`. Give it a **new name** and checksum, for example `model-android-v1.onnx`. Do not reuse `model-v1.bin` |
| Runtime | ONNX Runtime, processor, start with 4 threads and measure. The sound has another length each time, which accelerators handle badly (iOS found the same). Keep one session open; make it off the main thread |
| Mel speed | The simple matrix way costs about 160,000 multiplications a frame, up to 2,900 frames a check: too slow in plain Kotlin. Use a 400-point FFT (400 = 16 × 25), or put the mel steps into the ONNX model |
| Numbers | Sounds as `ByteArray` or `IntArray`, not lists of boxed values. Double for likelihood. `Math.rint` for rounding halves |
| Fast code | `align` and `apart` run thousands of times a check. Reuse arrays; `apart` allocates nothing on iOS. Add a baseline profile |
| Threads | One coroutine dispatcher with parallelism 1 for model and follower. Microphone reads on its own thread |
| Microphone | `AudioRecord`, source `UNPROCESSED` if the device supports it, else `VOICE_RECOGNITION`; 16 kHz mono 16-bit directly. No noise suppression or gain control |
| Permission | `RECORD_AUDIO`, asked when Start is tapped |
| Interruptions | Audio focus loss, `ACTION_AUDIO_BECOMING_NOISY`, and an `AudioRecordingCallback` reporting that the recording is silenced → pause |
| Bluetooth | Prefer the phone's own microphone. A headset microphone is allowed on iOS, but at lower quality |
| Download | WorkManager with a unique name, network needed, going on from where it stopped (HTTP range), then SHA-256, then rename. Keep in `noBackupFilesDir` |
| Sounds files | Copy the 114 JSON files as assets. If parsing Al-Baqarah is slow, turn them into a binary form at build time |
| Speed goal (plan) | A check below 50 ms for 95% of checks; a 30-minute lesson without slowing from heat |

**Do not copy from iOS:** a new audio engine for every start (that works around an iOS crash); the "measurement" mode; the Core ML
folder building; the message to install the app again when only the model is missing (offer the download instead).

---

## 21. Acceptance checks

- [ ] All reference values in section 19 pass as unit tests.
- [ ] The eight follower tests give the same state, `done` and marks.
- [ ] With the iOS log-probabilities, every answer is equal to the iOS answer for all golden clips.
- [ ] No sounds file loses a sound: every code point in every piece is in the alphabet, and every `forms`, `opening` and `joins` number points to a piece.
- [ ] Silence, a fan or talk for a minute marks no word in Full Surah (without `keepGoing`).
- [ ] With `keepGoing`, a skipped ayah is marked, the follower goes on, and reciting the ayah afterwards clears it.
- [ ] A piece fed with an old number is ignored.
- [ ] A changed byte in the downloaded model is refused, and the app can download it again.
- [ ] Airplane mode: checking works once the model is saved.
- [ ] A check takes less than 50 ms for 95% of checks on the target phones, also after 30 minutes.

---

## 22. Source

| File | What is in it |
|---|---|
| [Ear.swift](../../../ios/ReciteEngine/Ear.swift) | `Ear.hear`, `Ear.mel`, `Heard.likelihood` |
| [Sounds.swift](../../../ios/ReciteEngine/Sounds.swift) | `Alphabet`, `brief`, `changes`, `apart` |
| [SurahSounds.swift](../../../ios/ReciteEngine/SurahSounds.swift) | `SurahSounds`, `Passage`, `Phrase`, `Unit`, `Madd` |
| [Follower.swift](../../../ios/ReciteEngine/Follower.swift) | `Follower` and all its limits |
| [Teacher.swift](../../../ios/ReciteEngine/Teacher.swift) | `Teacher.listen`, `places` |
| [Rule.swift](../../../ios/ReciteEngine/Rule.swift) | `Rule` |
| [Likeness.swift](../../../ios/ReciteEngine/Likeness.swift), [VoiceGate.swift](../../../ios/ReciteEngine/VoiceGate.swift) | Qaida checking |
| [RecitationChecker.swift](../../../ios/Daura/RecitationChecker.swift), [ReciteModel.swift](../../../ios/Daura/ReciteModel.swift) | Checker, download |
| [ReciteView.swift](../../../ios/Daura/ReciteView.swift), [Microphone.swift](../../../ios/Daura/Microphone.swift) | `ReciteSession`, `Microphone`, `MicrophoneTrouble` |
| [recite-sounds/](../../../ios/Daura/Resources/recite-sounds) | The sounds files |
| [recite/README.md](../../../recite/README.md) | Measurements and reasons |
| [follower.py](../../../recite/follower.py), [test_follower.py](../../../recite/test_follower.py) | Python original and its tests |
| [export_ios.py](../../../recite/export_ios.py), [mark_madd_ios.py](../../../recite/mark_madd_ios.py) | Make the sounds files |
| [export_model_ios.py](../../../recite/export_model_ios.py) | Makes the iOS model |

---

## 23. Open points

1. **Changing the model.** The app downloads the 41 MB file that `recite/export_model_android.py` makes (Hafs only, same answers on all 23
   test recitations) from `https://audio.mujassir.com/speech-models/recite/model-android-v1.onnx`, pinned by its SHA-256. For another, upload it under a
   new name and change the four values of `ReciteSource` in
   [ReciteModel.kt](../../recite-model/src/main/kotlin/com/mujassir/daura/recitemodel/ReciteModel.kt).
2. **Levels may differ slightly between iPhone and Android** on the same voice, as the model's numbers differ a little. A family can see both. Decide what
   difference is acceptable.
3. **Speed on a phone is not measured.** On an Apple M4 Pro with 4 threads the model takes about 20 ms a check and the rest 2 ms. Only the
   weights of the exported file are in half precision; it computes in full precision, at the same speed. If a phone needs more than 50 ms, try
   an 8-bit model and compare it with the golden clips.
4. **"Even madd" is judged only within the audio held** (about 10 s), although its text says "every time". Long ayat are not compared from start to end.
5. **Tajweed remarks are not checked by a teacher**, and the app says so ("Tips can be wrong"). Children's voices were never measured, neither for the
   follower nor for likeness.
6. `strict` is not used by any screen. Port it only if wanted.
7. `start` beyond the last word crashes on iOS. The screens never pass it; in Kotlin check it.
8. A missing model gives the text "Please install Daura again", which would not help. The screens normally prevent this case.
