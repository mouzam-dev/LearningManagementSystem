# 4. Nazra and Hifz practice

Nazra is reading the Qur'an aloud from the page; Hifz is reciting from memory. This document says what the iPhone app does, so that it can be
built again in Kotlin, Jetpack Compose and Material 3. How a recitation is checked is in [5. Recitation engine](05-recitation-engine.md). Read
[the Android plan](../../PLAN.md) first: phones only.

- **iOS facts** were read from the code on 22 December 2026.
- **Android (suggestion)** marks advice, not iOS behaviour.
- Text in "quotes" is the exact wording. `N`, `X`, `NAME` stand for a value. `NAME` is the child's first name.
- "Your [device]" shows the device's kind ("iPhone"). On Android write "phone".
- The Noorani Qaida, reading the Qur'an with its audio, and children, profiles and family have their own documents. Here is only what these
  screens need from them.

> **Android differs in places.** The [agreed Android rules](README.md#7-agreed-android-rules) win over the iOS behaviour described here: A6 (what a child may delete), A7 (quiz turns), A8 (editing lessons), A11 (quizzes stay on the device).

**Contents**

1. [Who sees what, and entry points](#1-who-sees-what-and-entry-points)
2. [Downloading the speech checker](#2-downloading-the-speech-checker)
3. [Nazra: Ayah by Ayah](#3-nazra-ayah-by-ayah)
4. [Nazra: Full Surah](#4-nazra-full-surah)
5. [Hifz practice](#5-hifz-practice)
6. [Lessons home](#6-lessons-home)
7. [Planning lessons](#7-planning-lessons)
8. [Doing a lesson](#8-doing-a-lesson)
9. [Lesson detail, attempts and scoring](#9-lesson-detail-attempts-and-scoring)
10. [Quizzes](#10-quizzes)
11. [Word comparison](#11-word-comparison)
12. [Review, report and video](#12-review-report-and-video)
13. [Tajweed settings](#13-tajweed-settings)
14. [Data](#14-data)
15. [Android approach](#15-android-approach)
16. [Acceptance checks](#16-acceptance-checks)
17. [Source](#17-source)
18. [Open points](#18-open-points)

**Words used**

| Word | Meaning |
|---|---|
| Myself | The person using the phone, not a child. In the data: no `childID` |
| Free practice | Practice that saves no result |
| Lesson | A range of ayat in one surah, for one person, with a score to pass |
| Attempt | One recitation of a lesson, with a result for each word |
| Track | Where a person is in one practice, and how their lessons were planned last |
| Take | One go at a quiz |

---

## 1. Who sees what, and entry points

| Person | Nazra | Hifz |
|---|---|---|
| Parent, "Myself" chosen | "Ayah by Ayah", "Full Surah", "Lessons" | "Practice", "Lessons" |
| Parent, a child chosen | Only that child's lessons | Only that child's lessons |
| Child's profile, or a child's connected device | Only their lessons; no planning, editing or deleting | The same |

`Family.canPlan` is false on a child's connected device and in a child's profile. Everything marked **parent only** below is then hidden, and
the store refuses the change as well.

**The person row** at the top: "Myself" and one chip for each child learning in this place. If the child chosen elsewhere is not learning here, the
screen falls back to "Myself".

**Only where they learn.** The entry points in Learn, Today and the Qur'an reader show Nazra only if the person learning may use Nazra, and
the same for Hifz (`ChildStore.places`): a child's profile or device shows only that child's places.
See [document 06](06-children-profiles-family.md#3-profiles-on-one-device).

| Entry point | Opens |
|---|---|
| Learn tab, "Nazra Quran" (ناظرہ قرآن, "Practice Tilawat: listen, repeat and improve") | Nazra |
| Learn tab, "Practice Hifz" (حفظ قرآن, "Recite from memory and check each word") | Hifz |
| Today, practice cards | Nazra on its practice, not on Lessons; Hifz |
| Today, a child's row | That child is chosen, then Nazra or Hifz |
| Today, shortcuts | Nazra or Hifz |
| Qur'an reader, ⋯ menu, "Practice" | Nazra or Hifz, with the surah being read already chosen |
| Settings, "Recitation Checking" (not in a child's profile) | [Tajweed settings](#13-tajweed-settings) |

**Today cards:** Nazra says "Continue SURAH", or "Listen to a reciter, then recite" before any practice. Hifz says "Recite a surah from memory" before any,
and later shows a bar: ayat ticked for that surah / ayat in it. Both use the last surah practised.

---

## 2. Downloading the speech checker

Every practice needs the speech model once. Until it is saved, a card takes the place of the Start button.

| State | Shows |
|---|---|
| Not downloaded | "To check your recitation, Daura needs its speech checker. It is downloaded once, and your voice never leaves your [device]." and "Download (41 MB)" |
| The same in Full Surah | "To check your recitation, Daura needs its speech checker. It is downloaded once and then works without internet. Your voice never leaves your [device]." |
| Downloading | "Downloading the speech checker… N%" with a bar |
| Failed | The error text (document 5, section 18) and "Try Again" |
| Saved | The normal controls. The model is loaded at once, so Start is quick |

**What needs internet:** the model (once), the reciter's voice unless that surah was downloaded, and the clear reading of single words. Checking itself does not.

---

## 3. Nazra: Ayah by Ayah

### What it does

A teacher's way: the reciter reads one ayah, the student repeats it, the words take their colours, then the next ayah.

### Screen

From top to bottom, on a phone:

1. Surah and ayah: surah name (tap: "Choose a Surah", search "Surah name or number"), arrows "Previous ayah" and "Next ayah", "Ayah N of M" or
   "Ayah N · K of M selected", and "Selected ayat" ("All N" or ranges such as "1–5, 8"). While running this folds into one line, which opens the panel again.
2. After an attempt, when not running: the report card.
3. The Bismillah in grey, in the chosen font (not for At-Tawbah, nor above 1:1, which is the Bismillah). It is not marked. Then the ayah in large letters. Hint "Tap a word to hear it." The word being recited is highlighted.
4. Settings, with the reciter's name and "Reciter · STYLE", "Speed" (0.5×, 0.75×, 1×), "Repeat" ("1 time", "2 times", "3 times", "5 times"), "Mode" (Basic, Tajweed).
   Under Repeat: "You recite each ayah once, then the next one begins." or "You recite each ayah N times, then the next one begins."
5. "Your Attempts", newest first: "Ayah N · Attempt M", "X of Y correct", the marked words, a button to hear it. Footer: "Tap a word to compare it
   with your own voice. Your recitations are not saved."
6. Bar at the bottom: status and "Start"; or "Stop" and "Pause"; or "Stop" and "Continue".

**Choosing ayat:** a list with checkboxes and "All ayat", fields "From" and "To" for long surahs, "Touch and hold an ayah to select only that one, or from it to the end." (menu "Only This Ayah",
"From Here to the End"). Title "All N Ayat", "1 Ayah Selected" or "N Ayat Selected". Errors: "“To” must not be before “From”." and "This surah has ayat 1 to N." All ticked is saved as none ticked.

### States

```
setup ──Start──► listening ──reciter ends──► reciting ──turn ends──► marked (2 s) ─┬─► listening (repeat or next ayah)
  ▲                  │                          │                       │         └─► setup (end, message)
  │                  └──────── Pause ───────────┴───────────────────────┘
  └──── Stop ──── paused ◄──────────┘   Continue goes back to the same turn
```

| State | Text |
|---|---|
| listening | "Loading the reciter…", then "Listen to the reciter" |
| reciting | "Get ready…" until the microphone is open, "Your turn: recite now" until a word is heard, then "Listening to you…" |
| marked | The result (below) |
| paused | "Paused" |
| any running state, repeat above 1 | "Time N of M" |

### Workflow

1. **Start.** Round 1. The reciter plays the ayah at the chosen speed, same pitch. In a quiz the reciter is skipped.
2. **When the ayah ends:** ask for the microphone the first time, then listen. Only this ayah is checked, and the checker never stops at a mistake
   (`keepGoing`). Words take their colour as they are judged.
3. **The turn ends** when the last word is finished, or by silence (below).
4. **Mark**, shown for **2 seconds**:
   - Nothing heard: "Not heard. Listen once more." and the same turn again (quiz: "Not heard. Recite once more."). The **third** time in a row: stop, "Your
     recitation was not heard. Move closer to your [device], then tap Start."
   - Otherwise words not heard count as missed (`likely`, note "skipped", rule `word`), and the attempt is added to the list.
5. **Then:** repeat until the number of times is reached; else the next selected ayah; else the end.
6. **End:** "Surah finished. Masha'Allah!" or "Selected ayat finished. Masha'Allah!". The place goes back to the first ayah.

| Result | Text |
|---|---|
| All right, no tips | "Masha'Allah! All correct" |
| All right with tips | "All correct, with a tajweed tip" / "All correct, with N tajweed tips" |
| Words to improve | "1 word to work on" / "N words to work on" |

### When a turn ends by silence

Worked out for each piece of sound (0.3 s or more). Level = the loudest tenth of a second in it (RMS); it is quiet when below **0.15** × the loudest so far in this turn.

| Case | Ends when |
|---|---|
| A word was recognised | Quiet for **2.5 s** (**5 s** if the ayah has more than 10 words), or the same word for **12 s** |
| No word yet | 12 s passed and quiet for 2.5 s, or 20 s passed |

### Pause, interruption, errors

| Event | Result |
|---|---|
| Pause; app to the background; call or headset unplugged; opening the surah, ayat, reciter or rules screens; tapping a word | Paused. "Continue" starts the **same turn from the beginning of the ayah** (listening or reciting). Paused while marked: goes on to the next step |
| Changing the reciter | Continues with listening to the new one |
| Reciter paused from the lock screen | Paused |
| Reciter stops by itself | Stops: the audio error ("The recitation could not load. Check your connection.") or "The recitation stopped." |
| Microphone not allowed | Stops: "Microphone access is off. Allow it in Settings." |
| Words cannot be loaded | "The words could not be loaded", the reason, "Try Again" |
| An arrow while running | Goes on from that ayah at once |
| App closed | The attempts are gone. The place is kept |

The screen stays on while running. A phone vibration marks each change of state.

### Rules

- Default reciter: number **12**, Al-Husary, teaching style (Muallim). Its recording leaves a gap for the student: when the last word ended more than 1.5 s
  before the ayah's end, the ayah is cut 0.9 s after the last word.
- Only the newest **30** attempts keep their sound.
- An ayah of more than 15 words scrolls by itself to the word being recited.
- "Correct" in every count means `ok` or `tip`.
- "Practise Ayah N Again" / "Practise These N Ayat Again" selects the ayat with mistakes in their last attempt and starts.

---

## 4. Nazra: Full Surah

### What it does

The student recites a whole surah; the checker follows and **stops at the first clear mistake**. For "Myself" only. Nothing is saved.

### Screen

Surah picker, reciter with "Listen" / "Stop", the surah as flowing text ("Tap any word to hear its ayah recited."), "N of M words", colour legend, controls. After stopping: the report.

### States and texts

| State | Text | Buttons |
|---|---|---|
| No surah | "Choose a surah, then start." | |
| Ready | "Tap Start, then recite." | "Start" |
| Opening | "Getting ready…" | "Stop", "Pause", both off for now |
| Waiting | "Waiting for you to begin…" | "Stop", "Pause" |
| Following | "Listening…" | "Stop", "Pause" |
| At a mistake | "Check the marked word, then tap Continue to go on from it." | "Stop", "Continue", "It Was Right" |
| Lost, some words done | "The checker lost its place. Tap Continue and go on from the marked word." | "Stop", "Continue" |
| Lost at the start | "The checker could not follow. Tap Continue and start again." | "Stop", "Continue" |
| Paused | "Paused" | "Stop", "Continue" |
| Stopped | "Stopped. Your report is above." | "Start Again" |
| Finished | "Surah finished. Masha'Allah!" | "Start Again" |

### Rules

- The checker starts at word 0. Isti'adha and basmala may be said or left out. Noise before the recitation is ignored, however long.
- **Continue** starts a new recitation at the marked word (underlined) and clears the marks from there on. The student may also go back up to 10 words or to the ayah's start.
- **It Was Right** makes the word `ok` and goes on after it. On the last word this finishes the surah.
- Pauses on the same events as Ayah by Ayah. Recordings are kept in memory, at most 20 minutes together; the oldest are dropped.

### Report

Score = correct words / words **checked**. Lines: "X of Y words correct"; "Recited up to ayah X of Y" if not finished; "Stopped once at a mistake" / "Stopped N times at a mistake".

| Case | Finished | Not finished |
|---|---|---|
| All correct | "Masha'Allah! Surah complete" | – |
| ≥ 90% | "Surah complete, very good" | "Very good so far" |
| ≥ 60% | "Surah complete, keep going" | "Good, keep going" |
| Less | "Surah complete, keep practising" | "Keep practising" |

---

## 5. Hifz practice

### What it does

The words are covered. The student recites from memory; each word appears as it is recited, in its colour. It never stops at a mistake.

### Screen before starting

Surah, ayat ("All N ayat" or "Ayat 1–5"), "Listen first" with a reciter and "Listen" / "Stop", the choice "Words", the mode, and the ayat with covered words.

| Words | Text | `shown` |
|---|---|---|
| "Hidden" (default) | "Each word appears when you recite it." | 0 |
| "First Word" | "You see how each ayah begins. The rest appears when you recite it." | 1 |
| "Shown" | "You see all the words, to warm up before hiding them." | 2 |

"Tap a covered word to peek, or an ayah's number to hear the ayah." Covered words keep their width, so nothing moves when they appear.

"Listen first" uses the reciter chosen for the mushaf, not the lesson's. Ayat that follow each other play without a break.

### States

`setup → reciting ⇄ paused → done`. "Choose Other Ayat" goes from done to setup.

| State | Shows |
|---|---|
| reciting | "Get ready…"; "Recite from memory" until the first word; "Listening to you…"; after **7 s** without progress "Stuck? Tap Hint for the next word." Buttons "Stop", "Hint", "Pause" |
| paused | "Paused", "Stop", "Continue" |
| done | Report, then "Try Again", "Practise N" or "N Weak Ayat", "Choose Other Ayat" |
| always while running | "SURAH · AYAT", "N of M words", number of hints |

### Workflow

1. **Start.** Any other audio is paused (the checker would hear it). The whole selection is one passage, checked with `keepGoing`.
2. Words appear as they are judged. Skipped words are marked and the student goes on; going back to recite them clears the marks.
3. **Hint** shows the next hidden word. Not offered when the words are Shown, nor in a quiz.
4. **Tapping a covered word:** before Start it is a peek and does not count. While reciting or paused it **counts as a hint**. Not possible in a quiz.
5. **Pause** (same events as Nazra) closes the microphone. **Continue** goes on from the first word not judged; what was heard before stays.
6. **Stop**, or the last word finished: done.

### Score of free practice

- `asked` = words heard, and words hinted. Words never reached do not count.
- `remembered` = asked words that are not `likely` and not hinted.
- **score = (remembered − ½ × `maybe` words) / asked**, shown as a percent rounded **down**.

| Headline | When |
|---|---|
| "Masha'Allah! All remembered" | Score 100%, no weak ayat, all recited |
| "Masha'Allah! So far, all remembered" | The same, stopped early |
| "Masha'Allah! Remembered, with words to polish" | No weak ayat, below 100% |
| "Very good" / "Good, keep going" / "Keep practising" | ≥ 90% / ≥ 60% / less |

Lines: "X of Y words from memory"; "1 hint asked for" / "N hints asked for"; "Go over ayah 3" / "Go over ayat 3, 5–6". A hinted word shows as "to improve".

Nothing heard: "Nothing was heard" / "Move closer to your [device] and try again."

After Stop: "Tap a word to compare it with your own voice, or an ayah's number to hear the ayah." At most 20 minutes of sound are kept.

---

## 6. Lessons home

The "Lessons" tab, and the only screen for a child. Order: today's card, "Revise today" (Hifz only), "Coming up", progress, "Lesson history", "Quizzes".

**Menu** "Lesson options" (parent only): "Plan Lessons", "Make One Lesson", "New Quiz", "Where NAME Is" / "Where I Am".

### Today's card

Rules, in this order:

1. Take the lessons with a day that are not passed. The first one whose day is today **or earlier** is today's lesson. `late` = how many of those are from before today.
2. Else, if a lesson with a day was passed today → done. Nazra looks at the last attempt; Hifz at the **first passing** attempt, as later ones are revision.
3. Else the next planned lesson → day off.
4. Else nothing.

| Case | Title | Buttons and texts |
|---|---|---|
| Lesson | "Today’s lesson", or "From yesterday" / "From Tue 22 Dec" | "Start Lesson" or "Try Again · best X%"; menu "Day Off Today" (parent only), "Lesson Details"; parent only: "1 lesson behind. Move the plan to today" / "N lessons behind. Move the plan to today" |
| Done | "Done for today!", lesson and best score | "Do the Next One Early", or without a next one "Plan the Next Lessons" (parent only) |
| Day off | "Day off", "Next: DAY · LESSON" | "Practise It Today" |
| Nothing, child's device or profile | "No lesson today", "Lessons a parent plans appear here." | |
| Nothing, place known | "No lessons planned", "Assign the next days in one go." | "Plan Lessons" |
| Nothing, place not known | "Where is NAME today?" / "Where are you today?" with "Choose the surah and ayah to read next. Lessons go on from there." (Hifz: "… to memorise next. Lessons go on from there, towards Al-Fatihah.") | "Set Where NAME Is" / "Set Where I Am"; "Start from Al-Fatihah" (Hifz "Start from An-Nas") |

### Revise today (Hifz)

Lessons learnt **before** today, in the order they were first passed.

- **Sabqi · learnt lately:** the last 3, newest first.
- **Manzil · learnt earlier:** one of the older ones, number `day % count`, where `day` counts days with 1 January of year 1 as day 1. On Android `LocalDate.toEpochDay() + 719163` gives the same number (checked: 22 December 2026 = 739972).
- Done today: "Sabqi · X% today" with a tick.
- "Sabqi is the last few lessons. Manzil is one older lesson, another each day, so that everything learnt comes round again."

### Coming up

Days from today on, with lessons and "Day off" rows. 5 rows, then "Show All N Days" / "Show Less"; day-off rows are added only while there are fewer than 60 rows. Empty: "Nothing planned after today". Button "Plan More" (parent only).
Row menu: "Open Lesson"; parent only "Make It a Day Off", and "Delete Lesson" if it has no attempts.

### Progress

| Figure | Rule |
|---|---|
| "ayat passed" | Different ayat (surah:ayah) in passed lessons |
| "days in a row" | Days with any attempt, back from today; if none today, back from yesterday |
| "min this week" | Seconds of all attempts of the last 7 days, in minutes, rounded up |
| 7 circles | The last 7 days, today last; filled if practised |

Quiz answers are not counted.

### Lesson history

Holds lessons without a day, lessons whose day is today or earlier, and any that were tried. Untried lessons still ahead are under Coming up instead. Tabs:

| Tab | Lessons |
|---|---|
| "Passed" | Passed |
| "Due" | Not passed, and its day is **before** today |
| "To do" | All others: not passed, for today, later or without a day, tried or not |

Latest first, by the last attempt, else the day, else when it was made. Empty tab: "No lessons here."
Row: title "Al-Mulk · Ayat 1–5"; "5 lines · 1 time each ayah" (Hifz "5 lines · from memory"); "Not started · pass at 70%" or "N attempts · last DAY · pass at 70%".

---

## 7. Planning lessons

### Length of an ayah

Lengths are in lines of the 15-line mushaf (`mushaf-15.json`). Each word is 1 / (words on its line) of a line; the end sign is not counted as a word of the ayah.

- **weight** of an ayah = `max(1, round(lines × 10))`, in tenths of a line.
- Shown as lines rounded to halves, at least 0.5: "1 line", "2.5 lines".
- **Minutes** = `max(1, round(Σ over ayat of (words × 3 + 8) × repeats / 60))`.

**Order of ayat:** Nazra 1:1 to 114:6. Hifz: surah 114, 113, … 1, each from its first ayah.

### Where a person is

"Where Is NAME?" / "Where Are You?": surah and ayah. "The first ayah not read yet. New lessons go on from there."

**Position** = the later of the place set, and one after the furthest lesson made **since the place was set** (`created ≥ startSet`); at most the last ayah.

After saving a child's place, if something comes before it and there is no quiz yet on exactly that stretch, the app offers [a quiz on it](#quiz-on-what-is-already-known).

### Plan Lessons (parent only)

| Part | Values |
|---|---|
| "Start from" | Surah and ayah, first the position. "Goes on from where NAME is. Change it to repeat something or jump ahead." |
| Pace, Nazra | "Easy" 3, "Steady" 5, "More" 10 lines a day |
| Pace, Hifz | "Easy" 1, "Steady" 2, "More" 3 lines a day |
| "Lines a day" | 1 to 30 |
| "Number of lessons" | 1, 3, 5, 7, 14 (default 5) |
| "First day" | Today; tomorrow if today is done; after the last planned day if there is one |
| "Practice days" | Weekdays. None left: "Choose at least one practice day." |
| "Lessons" | One row a day, menu: "Skip This Day" (then "Undo") and "Amount": Nazra 2, 3, 5, 7, 10, 15 lines; Hifz 1, 2, 3, 5, 7 |
| "Lesson setup" | Below |
| Button | "Assign 1 Lesson" / "Assign N Lessons" |

Texts: "Suggested: Steady, REASON. Lines are those of the 15-line mushaf. A lesson always ends at the end of an ayah, and stays within one surah." and "Tap ••• on a day to skip it or change how much there is. Nothing is lost: the rest moves on."

**Suggestion.** With 3 or more full attempts, average the last 3 scores (their own scores, without missed rounds):

| Case | Pace | Reason |
|---|---|---|
| Below 65% | Easy | "the last lessons were hard" |
| 90% or more | More | "the last lessons went very well" |
| Between | Steady | "the last lessons went well" |
| Fewer attempts: age up to 6 / up to 10 / older | Easy / Steady / More | "age N" |
| No age | Steady | "a good start for most" |

### Lesson setup

| Setting | Values | Default |
|---|---|---|
| Reciter (Nazra) | All mushaf reciters | 12 |
| Speed (Nazra) | 0.5, 0.75, 1 | 1 |
| Repeat (Nazra) | 1, 2, 3, 5. "How many times each ayah is listened to and recited. The best recitation counts." | 1 |
| Words (Hifz) | Hidden, First Word, Shown | Hidden |
| Mode | Basic, Tajweed | Basic |
| Score to pass | 40% to 100%, steps of 5% | 70% |

### Planner maths

**Where a lesson ends** (`amount` in tenths; `scrap = max(1, amount / 3)` in whole numbers). Add ayat one by one:

1. Stop before an ayah of another surah.
2. If the next ayah would go over `amount` (and there is at least one): when all that is left of the surah is at most `scrap`, take it along; else stop.
3. So a lesson has at least one ayah, however long, and may be over the amount by a third.

**Days.** From the first day on: a skipped day is listed as free; days that already have a lesson and weekdays off are passed over; every other day gets the next lesson, until there are enough or the Qur'an ends. With all 7 weekdays off there is no plan.

**Moving lessons**

| Action | What moves | Where to |
|---|---|---|
| Day off (today) | All open lessons, late ones too | After today |
| Day off (another day) | That day's and all later ones | After that day |
| "Move the plan to today" | All open lessons | From today, today included |

New days = the days those lessons already have after that day (and the day itself for the last action), then the following practice days; sorted; first come first served.

**Days and time:** a lesson's day is saved as **12:00 local time** on that day. All comparisons use the start of the day on the phone's calendar.

### Make or edit one lesson

"New Lesson" / "Edit Lesson": surah, from and to ayah, "For a certain day" with "Day", setup. The end is first set to about 5 lines. Below: "5 lines · about 8 min". After the first attempt the ayat are fixed: "The ayat cannot change once the lesson has been practised."

---

## 8. Doing a lesson

The same practice screens open over everything, with these changes:

| | Nazra lesson | Hifz lesson |
|---|---|---|
| Title | The child's name, "Lesson" for Myself, "Missed Ayat" | The same |
| Fixed | Surah, ayat, repeat | Surah, ayat, words shown |
| Settings used | The lesson's own; free practice settings are not touched | The same |
| Hint before start | "The score is saved when every ayah is done." | |
| Saved when | The last ayah is done | Stop is tapped or the last word is finished, if at least one word was asked |
| Closing with unsaved work | "Stop the lesson?" / "The score is saved when every ayah is done." | "Stop the lesson?" / "The score is saved when you tap Stop or reach the last ayah." |
| | "Stop Without Saving", "Keep Practising" | The same |
| After saving | "Lesson passed with X%. Masha'Allah!" or "Saved: X%. Y% passes." | The same, with "Try Again" and "Done" |

If the app is closed or killed in the middle, a lesson not yet saved is lost. Free practice never writes a lesson.

**What a Nazra lesson saves**, for each ayah of the plan:

- The attempt with the most correct words of this round (the **first** of equals); `tries` = how many there were.
- An ayah passed over with the arrows: every word `likely`, `tries` 0, no recording.
- Recording: from 0.3 s before the first word heard to 0.6 s after the last.

**What a Hifz lesson saves:**

- Word level: hinted → `maybe`; heard → its level; **never reached → `likely`**.
- The recordings between pauses are joined into one take and cut into ayat: at the middle of the gap between two ayat, 0.3 s before the first, 0.6 s after the last.
- One gain for the whole take: `min(8, 29000 / highest sample)`. Pieces of 800 samples or fewer are not saved.
- `starts`: when each word begins in its ayah's file. `flow` = true: the files follow each other without a gap.

---

## 9. Lesson detail, attempts and scoring

### Screens

**Lesson:** status and day, title, length, "Best X%", then:

- "Review the Recitation" for a passed lesson with recordings: the best attempt (the latest of equals).
- "Start Lesson" / "Practise Again".
- "Practise the Missed Ayah (N)" (N = the ayah) / "Practise the Missed Ayat (N)" (N = how many).
- One attempt: shown here. More: "History", rows "Attempt N" or "Attempt N + missed ayat", time and duration.
- Menu (parent only): edit, delete.
- Footer: "Your child’s best recitation of each ayah is kept on this [device] only, and leaves it only when you tap Share." or, when recordings sync, "… is kept on this [device], and synced to the family’s parents."
- "Lesson deleted" if it is gone (deleted on another device).

**Attempt:** report card, review, share buttons, a parent's comments (family document), "Delete Attempt" (parent only): "Delete this attempt?" / "Its score and recordings are deleted, with the missed ayat practised after it."

Report lines: "X of Y words correct"; "Passed · 70% passes" / "Not passed yet · 70% passes"; attempt and duration. Headlines: "Masha'Allah! All correct", "Masha'Allah! Lesson passed", "Good, keep going" (≥ 60%), "Keep practising".

### Scoring rules

1. **Attempt score** = words with `ok` or `tip` / **all** words of the attempt. `maybe` and `likely` are wrong. Tips never lower it.
2. **Missed round** (`kind` = `missed`): completes the full attempt before it. Start from that attempt; for each later round in order, an ayah replaces the old one if it has **at least as many** correct words. Seconds are added up.
3. **Best** = the highest score of all attempts, each completed as in 2 (the first of equals).
4. **Passed** when best ≥ `minimum − 0.0001`.
5. **Missed ayat** = ayat not fully right after the last attempt, completed.
6. Percent is rounded to the nearest whole number. Stars: 3, filled up to score × 3, partly too.
7. Colours: ≥ 90% green, ≥ 60% gold, less red.

---

## 10. Quizzes

A quiz asks from ayat picked at random. The recitation screens are the same, without help.

### New Quiz (parent only)

| Field | Values | Default |
|---|---|---|
| "Covers" | "Ayat" (one surah), "Surahs", "Parah" | Ayat. Nazra: the child's surah, 1 to the child's ayah. Hifz: the whole surah |
| "Ask at least" | 1 to min(50, ayat covered) | Nazra 5, Hifz 10 |
| "In a row" | 1 to 30 | Nazra 3, Hifz 10 |
| "Passing marks" | 40% to 100%, steps of 5% | 70% |
| "Allowed retries" | 1 to 3. "How many more times the quiz may be taken if it is not passed. The best one counts." | 2 |
| "Checking" | Basic, Tajweed | Basic |
| "Require camera" | "NAME is filmed on the front camera while answering. The quiz does not start without it." | On |
| "Due date" | From today on | None |

Hifz needs at least 2 ayat. Names: "Al-Mulk · Ayat 1–10", "Al-Mulk", "Al-Mulk – Al-Haqqah", "Parah 30", "Parah 29–30".

### Picking questions

`run` = "In a row"; `size` = run (Hifz: run + 1, as the first ayah is recited **to** the child).

1. Pick a random place where `size` ayat fit: inside one surah, all covered, none used already.
2. Go on until `run × questions ≥ ask`. If stuck, start again, up to 40 times.
3. Still not possible: one question, as long as fits, at most `ask` (Hifz + 1).

### Taking it

1. "Getting the quiz ready…". Camera needed: ask for it now. Not possible: "This quiz has to be filmed. Allow the camera for Daura in Settings, then start again." with "Open Settings" and "Close"; or "This quiz has to be filmed, and there is no front camera here."; or "The quiz could not be made. Check what it covers."
2. "Question N of M". A small picture of the camera with "REC" in the corner.
3. **Nazra question:** each ayah is read once, without the reciter. The arrows can pass over an ayah; it counts as wrong.
4. **Hifz question:** "Go on after ayah N", that ayah is shown and recited, "Question N of M: recite the next K ayat from memory." Then the microphone opens. If the reciter cannot play, it goes on by itself after 25 s. No hints, no peeking.
5. "Answer saved." or "Not answered.", then "Next Question" / "Complete the Quiz".
6. One camera film for each question.

**Closed before the end:** nothing is kept, no turn is used, the questions are deleted.

### Result

- **Score** = correct words of all questions / words of all questions. A question not answered counts as 0.
- **Passed** when the best take ≥ minimum − 0.0001. **Left** = passed ? 0 : 1 + retries − takes.
- "Quiz complete": "Quiz passed. Masha’Allah!" with "70% was needed.", or "Not passed yet" with "70% passes. N retries left." / "No retries are left."

Row in the list: "Asks 5 ayat at random · pass at 70% · 2 retries · camera"; "Passed" / "Not passed · no retries left" / "Not started · pass at 70%" / "N retries left"; "Due DAY" / "Was due DAY".

Parent only: "Delete Quiz Result" ("Its score, recordings and camera recordings are deleted. The quiz can then be taken again.") and "Delete Quiz" ("Its results, recordings and camera recordings are deleted too.").

**Quizzes stay on the phone where they were made.** They are not synced, neither the quiz, its questions, nor its films.

### Quiz on what is already known

Offered after a parent sets a child's place, or adds a child who does not start at the beginning: "Check what NAME already knows", "NAME does not start at the beginning. A quiz picks at random from everything before, back to the start."

| | Nazra | Hifz |
|---|---|---|
| Covers | From 1:1 to the ayah before the place | All surahs after the current one, to An-Nas, and the learnt part of the current one (`also`) |
| Ask | min(5, ayat) | min(10, ayat) |
| In a row | max(1, min(3, middle surah length)) | max(1, min(10, middle surah length − 1)) |

Buttons "Not Now", "Make Quiz" / "Make N Quizzes" (one for each place the child learns in).

---

## 11. Word comparison

Tap a word in an attempt. A panel opens and plays the clear reading, then the student's own.

| Part | Text or rule |
|---|---|
| Title | The word's level, or "Word N of M" |
| Arrows | The **left** arrow is the "Next word" |
| Buttons | "Clear Reading", "Your Voice", "Compare Both" |
| Not recited yet | "After you recite the ayah, tap a word in your attempt to compare it with your own voice." |
| Not heard | "This word was not heard in this attempt." |
| Help | Each rule once: name in English and Arabic, what was heard, meaning, tip |
| For a tip | "Tips can be wrong. Ask your teacher when you are unsure." |

"What was heard": "The vowel was not lengthened" when it was dropped; "Held for about N counts instead of M" for a length; else nothing. The engine's other notes are **not** shown.

- **Clear reading:** `https://audio.qurancdn.com/wbw/SSS_AAA_WWW.mp3` (surah, ayah, word from 1, three digits each). Kept in the cache folder `Words`.
- 350 ms between the clear reading and the own voice.
- **Own voice:** from 0.06 s before the word to 0.03 s after (0.3 s after the last word), gain `min(8, 29000 / highest sample)`, 10 ms fades. 800 samples or fewer: none.
- Errors: "This word could not load. Check your internet connection."; "There is no recording of this word by itself." (ayat whose words are counted differently in the recordings, for example 37:130); "This recording could not be played."

---

## 12. Review, report and video

### Review

Full screen: the child's voice, ayah after ayah (0.5 s between them; none for `flow`). Words take their colour when they are said. Slider, "Back 5 seconds", "Play" / "Pause", "Forward 5 seconds"; tap an ayah to go there. A quiz film plays in the corner.

- With `starts`: a word colours at its time; a word not heard colours with the next one heard.
- Without `starts` (Nazra): the sound is trimmed (above 0.02 RMS, 0.2 s kept at each side) and the times are estimated: each word takes a share by its letters + 1.5, with 0.2 s quiet at both ends.
- Loudness (not for `flow`): highest sample to 0.9, at most × 8.
- "Preparing…"; "No recording" / "Nothing was kept of this attempt to play back."

### Report card and sharing

Score ring, headline, lines, bar with "correct", "with a tip" (Tajweed only), "to improve", "missed"; "Ayat" in colours; "Words to work on" (12 on the card, then "Show All N Words"; "Tap a word to hear it and see what to improve."); "Tajweed to practise".

An ayah's colour, from its last recitation: any `likely` → red; not recited to the end → dashed grey ("A dashed ayah was not recited to the end."); any `maybe` → gold; else green.

"Tajweed to practise" compares the first and last recitation of each ayah: "3 → 1 word", "Corrected". None: "No tips on the rules that were checked. Masha'Allah!"

| From | Buttons | Files |
|---|---|---|
| Free practice | "Share Report", "Share Recording" | PNG if one A4 page is enough, else PDF; m4a |
| Attempt | "Share PDF", "Share Audio", "Share Video" | PDF, m4a, mp4 |

Page: A4, 595 × 842 points, margin 36. At most 24 words to work on. File name "TITLE – SURAH AYAT", with "/" changed to "-". Failure: "Could not prepare it".

### Video

| Item | Value |
|---|---|
| Size | 720 × 1280 (360 × 640 points × 2), 15 pictures a second |
| Format | H.264, 900 kbit/s, key picture every 2 s; AAC sound; mp4 |
| Cover | 2 s |
| Each ayah | The length of the voice + 0.6 s (none added for `flow`); without a recording 1.5 s |
| Report slides | 6 ayat for 7 s, then 12 on each further slide for 5 s |
| Quiz film | Bottom left corner, 118 × 118 points |

The screen stays on while it is made. A progress figure shows; leaving cancels it.

---

## 13. Tajweed settings

**Mode**, chosen separately for Nazra and Hifz, and in each lesson:

| Mode | Text |
|---|---|
| "Basic" (default) | "Checks the words, letters and vowels." |
| "Tajweed" | "Also gives tips on tajweed. Tips do not lower the score." |

**Rules:** one list for both practices, and for lessons too. The basics are always on; the others have a switch; "Turn All Rules Off" / "Turn All Rules On". In the practice settings, in Tajweed mode, the row "Tajweed Rules" opens the list without the modes and the basics.

| Section | Text below it |
|---|---|
| "Mode" | "Choose what is checked when you recite. Tajweed includes everything in Basic." |
| "Basic Rules" | "Always checked, in both modes. These make up the score." |
| "Tajweed Rules" | "Checked in Tajweed mode only. They give tips and do not lower the score. Tips can be wrong, so ask your teacher when you are unsure." |

**Language:** with Urdu as the supporting language, the rules, tips and the "Tajweed to practise" part of reports are in Urdu, and a rule's name is only in Arabic. Buttons and titles stay in English.

**How a tip is shown or hidden** (`Checking.judge`): only words with level `tip` change. Keep the notes whose rule is on, and only in Tajweed mode. None left → the level becomes `ok`. This happens **before** saving, so a lesson done in Basic has no tips stored.

Always on ("Basic Rules"):

| Raw name | Title | Arabic | What is checked | Meaning (in help) | Tip |
|---|---|---|---|---|---|
| `word` | Word | كلمة | Every word is recited, and in order. | The word was left out or not heard. | Listen to the word, then recite the ayah again without a gap. |
| `letter` | Letter | حرف | Each letter sounds right, with none dropped or added. | A letter did not sound right, or one was dropped or added. | Listen to the word and copy where each letter comes from. |
| `vowel` | Vowel | حركة | Fatha, kasra, damma and sukun. | A short vowel (fatha, kasra or damma) did not sound right. | Listen for the vowel, then say the word slowly. |
| `shadda` | Shadda | شدّة | The letter with a shadda is doubled. | A letter with a shadda is said twice, joined together. | Rest on the letter for a moment before you go on. |

Group "Madd" (مدّ):

| Raw name | Title | Arabic | Meaning | Tip |
|---|---|---|---|---|
| `maddNatural` | Natural Madd | مدّ طبيعي | A long vowel with no hamza or sukun after it. | Hold it for 2 counts, no more and no less. |
| `maddSeparated` | Madd Munfasil | مدّ منفصل | A long vowel ends a word and the next word begins with a hamza. | Hold it for 4 or 5 counts. Some ways of reciting use 2. |
| `maddJoined` | Madd Muttasil | مدّ متّصل | A long vowel with a hamza after it in the same word. | Hold it for 4 or 5 counts, never as short as 2. |
| `maddNecessary` | Madd Lazim | مدّ لازم | A long vowel before a letter that always has a sukun or shadda. | Hold it for a full 6 counts. |
| `maddAtStop` | Madd ʿArid | مدّ عارض للسكون | A long vowel before the last letter, when you stop on the word. | Hold it for 2, 4 or 6 counts, and keep to one of them. |
| `maddSoft` | Madd Lin | مدّ لين | A وْ or يْ after a fatha, before the last letter when you stop. | Hold it softly for 2, 4 or 6 counts when you stop. |
| `maddBadal` | Madd Badal | مدّ بدل | A long vowel straight after a hamza. | Hold it for 2 counts, like a natural madd. |
| `maddEven` | Even Madd | تسوية المدود | Every madd of the same kind is held equally long in one recitation. | Pick one length for this kind of madd and keep it to the end. |
| `maddExtra` | Extra Madd | مدّ زائد | A short vowel was stretched where there is no madd. | Keep the vowel short and go straight to the next letter. |

Group "Nun, Mim and Tanwin" (نون وميم وتنوين), then group "Letters" (حروف) with `qalqalah`:

| Raw name | Title | Arabic | Meaning | Tip |
|---|---|---|---|---|
| `ghunnah` | Ghunnah | غنّة | The nasal sound of نّ and مّ. | Hold the sound in your nose for 2 counts. |
| `ikhfa` | Ikhfa | إخفاء | A نْ or tanwin before one of 15 letters is hidden, between clear and merged. | Keep your tongue off the ن and hold the sound in your nose for 2 counts. |
| `iqlab` | Iqlab | إقلاب | A نْ or tanwin before ب turns into a hidden م. | Close your lips lightly and hold the sound in your nose for 2 counts. |
| `idghamGhunnah` | Idgham with Ghunnah | إدغام بغنّة | A نْ or tanwin merges into ي ن م و with a nasal sound. | Do not say the ن. Go into the next letter and hold it in your nose for 2 counts. |
| `idgham` | Idgham without Ghunnah | إدغام بلا غنّة | A نْ or tanwin merges into ل or ر with no nasal sound. | Do not say the ن. Go straight into the ل or ر. |
| `qalqalah` | Qalqalah | قلقلة | The letters ق ط ب ج د bounce lightly when they have a sukun. | Let the letter bounce, without adding a vowel. |

**Colours:** `ok` green, `tip` amber, `maybe` dark gold, `likely` red. Legend: "Correct", "Tajweed tip", "Can be improved", "Mistake or missed".

---

## 14. Data

### Settings (iOS UserDefaults; suggestion: DataStore with the same names)

| Key | Values | Default |
|---|---|---|
| `nazra.tab` | `lessons`, `ayah`, `full` | `ayah`; an old install with `nazra.fullSurah` = true gives `full` |
| `hifz.tab` | `practice`, `lessons` | `practice` |
| `recite.lastSurah` | 1–114, shared by Nazra and Hifz | 1; not set = never practised |
| `lesson.reciter` | Reciter number | 12 |
| `lesson.speed` | 0.5, 0.75, 1 | 1 |
| `lesson.repeat` | 1, 2, 3, 5 (0 = repeat for ever, no longer offered) | 1 |
| `lesson.ayah.<surah>` | The ayah the student is at | 1 |
| `lesson.ayat.<surah>` | "1,2,5"; empty = all | empty |
| `hifz.ayat.<surah>` | The same for Hifz | empty |
| `hifz.prompt` | 0, 1, 2 | 0 |
| `check.nazra`, `check.hifz` | `basic`, `tajweed` | `basic` |
| `check.tajweed.off` | Raw names of rules turned off, with commas | empty |

A running lesson uses two separate stores, `nazra-lesson` and `hifz-lesson`, so free practice settings stay. On Android pass the values in memory instead (suggestion).

### Files

Folder `Application Support/QuranLessons/`:

| File | Content |
|---|---|
| `lessons.json` | List of lessons, with their attempts, and the questions of quizzes |
| `tracks.json` | Object; keys `nazra-<child id>`, `hifz-<child id>`, and `nazra-none`, `hifz-none` for Myself |
| `quizzes.json` | List of quizzes |
| `Recordings/<attempt id>/001.wav` | One ayah: WAV, 16 kHz, 16-bit, mono, 44-byte header; the name is the ayah in 3 digits. Not backed up |
| `Recordings/<attempt id>/camera.mp4` | Quiz film: 480 × 480, H.264, 15 pictures a second, 500 kbit/s, no sound |
| `Recordings/<attempt id>/camera.txt` | When its first picture was taken: seconds since 1 January 2001 UTC, as text |

**JSON rules:** field names exactly as below. Dates: ISO 8601 in UTC, whole seconds in files (`2026-12-22T12:00:00Z`); read dates with parts of a second too, as the service sends them. Ids are UUIDs in upper case inside records. An empty optional is left out. All fields not marked "?" are required when reading.

**QuranLessonPlan**

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `created` | Date | |
| `practice` | String | `nazra`, `hifz` |
| `child` | String | Name; "" for Myself |
| `childID`? | UUID | None for Myself |
| `surah`, `surahName` | Int, String | |
| `from`, `to` | Int | Ayat, both included; read them in either order |
| `lines`? | Double | Length, to show |
| `repeats` | Int | 1 |
| `minimum` | Double | 0–1; 0.7 |
| `reciter`? | Int | 12 if missing |
| `speed`? | Double | 1 if missing |
| `tajweed`? | Bool | false if missing |
| `shown`? | Int | 0, 1, 2; 0 if missing |
| `attempts` | [QuranAttempt] | Sorted by date after a sync |
| `due`? | Date | 12:00 local time of the day |
| `quiz`? | UUID | The quiz this is a question of |
| `picked`? | [Int] | Ayat of a question |
| `lead`? | Int | Hifz question: the ayah recited to the child |

**QuranAttempt:** `id` UUID, `date` Date, `kind` String (`full`, `missed`), `seconds` Double, `ayat` [QuranAyahOutcome], `tajweed`? Bool, `flow`? Bool.

**QuranAyahOutcome**

| Field | Type | Notes |
|---|---|---|
| `ayah` | Int | |
| `levels` | [String] | One for each word: `ok`, `tip`, `maybe`, `likely` |
| `tips`? | Object | Key = word place from 0 **as text**, value = list of rule raw names |
| `tries` | Int | |
| `recording`? | String | File name |
| `attempt`? | UUID | Set only when several attempts are put together; not in saved data |
| `starts`? | [Double or null] | Seconds in the recording; Hifz only |
| `at`? | Double | When the recording begins: seconds since 1 January 2001 UTC |

**QuranTrack:** `surah`? Int, `ayah`? Int, `startSet`? Date, `amount`? Int (tenths of a line), `daysOff`? [Int] (1 = Sunday … 7 = Saturday, any order), `setup`? { `repeats`, `minimum`, `reciter`, `speed`, `tajweed`, `shown` }.

**QuranQuiz:** `id`, `created`, `practice`, `child`, `childID`?, `scope` (`surah`, `surahs`, `parah`), `from`, `to` (ayat counted through the whole Qur'an from 0, both included), `also`? [first, last], `name`, `ask`, `minimum`, `retries`, `camera`, `due`?, `tajweed`, `reciter`, `carry`, `takes` [{ `id`, `date`, `seconds`, `parts` [{ `lesson` UUID, `words` Int }] }].

Seconds since 2001: `Unix seconds − 978307200`.

### What happens to the data

- Renaming a child renames their lessons. Removing a child removes their tracks; their lessons stay and show under "Myself".
- Deleting a lesson or attempt deletes its recordings.
- **Family sync** (family document) sends, for children only: lessons without attempts, attempts, tracks, and recordings. Not sent: Myself, quizzes and their questions, settings, free practice. Lessons and tracks come from the parent; attempts from anyone.
- Merging: a lesson that comes in keeps the attempts already here; attempts are added by id, never changed.
- Along with an attempt are sent `score` and `passed` (completed), `right`, `total`, and `missed` as "surah:ayah" of ayat not fully right.

---

## 15. Android approach

All suggestions, within the plan's decisions.

| iOS | Android |
|---|---|
| Segmented control | `SingleChoiceSegmentedButtonRow` |
| Person chips | `FilterChip` row |
| Practice over everything | Own full-screen destination; `BackHandler` shows the "Stop the lesson?" dialog; predictive back when nothing is unsaved |
| Sheets for surah, ayat, reciter, word | `ModalBottomSheet`; the ayat list as a full screen |
| ⋯ menus | `DropdownMenu`; long press for the ayat menu |
| Swift dates | `DatePicker`; Material date dialog |
| Vibration | `HapticFeedbackConstants.CONFIRM`, `REJECT` |
| Stars, ring, bar | Compose `Canvas` |
| Share | `FileProvider` and the system share sheet |
| Report picture and PDF | Draw once on a `Canvas`: `Bitmap` or `PdfDocument` |
| Video | Media3 `Transformer` with overlays, or `MediaCodec` with a surface |
| Quiz camera | CameraX, front camera, no audio, 480 × 480 |

**Structure**

- One `ViewModel` for each practice screen holding a sealed state (setup, listening, reciting, marked, paused, done). Each step is a coroutine; cancel it instead of iOS's `go` counter.
- Room for lessons, attempts, tracks and quizzes, with the JSON field names used for sync. Voices as files. Keep them out of backup (`noBackupFilesDir`).
- Do the scoring, planner, quiz picking and end-of-turn rule as plain Kotlin functions with a clock and random source given from outside, so they can be tested.

**Permissions:** `RECORD_AUDIO` when Start is tapped, `CAMERA` when a filmed quiz starts. Refused for good: show the text with a button to the app's settings.

**Background:** do not record in the background and do not start a foreground service for the microphone. Pause on `ON_STOP`, as iOS does. Keep the screen on with `keepScreenOn` while running.

**Audio:** play the reciter with Media3 `ExoPlayer`; `PlaybackParameters(speed, 1f)` keeps the pitch. Stop playing before the microphone opens. Ask for audio focus; lose it → pause.

**Arabic text:** one `Text` with an `AnnotatedString`, a colour for each word and a link for each tap; right to left. Hifz: measure each word and draw a cover over it, so that nothing moves.

**Do better than iOS, do not copy**

- Save a running lesson so that a killed app can go on (iOS loses it).
- Keep sounds of long lessons on disk instead of dropping all but 30 attempts.
- One bad record must not empty the whole list when reading.
- "Delete" with an undo snackbar where nothing is lost for others.
- Leave out the iPad layout.

---

## 16. Acceptance checks

**Practice**

- [ ] First use without the model shows the download card; after the download Start works without leaving the screen.
- [ ] In airplane mode, with model and surah saved, a whole Hifz practice works; Nazra shows the audio error if the reciter is not saved.
- [ ] Ayah by Ayah with repeat 3 plays and listens 3 times for each ayah, then goes on.
- [ ] Silence in the student's turn: "Not heard…" twice, then it stops with the third.
- [ ] A phone call, an unplugged headset and the home button pause every practice; Continue starts the same ayah again.
- [ ] Full Surah stops at a wrong word; "It Was Right" goes on after it.
- [ ] Hifz: skipping an ayah marks it, reciting it afterwards clears it.
- [ ] Hifz: 10 words asked, 8 right, 1 `maybe`, 1 `likely` → (9 − 0.5) / 10 = 85%.
- [ ] Turning Tajweed off never changes a score.

**Lessons**

- [ ] Amount 50; ayat of 20, 20, 20, 10 left in the surah: the lesson takes two ayat (rest 30 is above the scrap 16).
- [ ] Amount 50; ayat of 20, 20, 15 left in the surah: the lesson takes all three (rest 15 is within the scrap 16).
- [ ] A lesson never crosses into another surah.
- [ ] Hifz after An-Nas goes on with Al-Falaq 1.
- [ ] "Day Off Today" moves every open lesson to later practice days, one a day.
- [ ] A lesson at 60% with a missed round that puts all right becomes 100% and passed.
- [ ] A child's profile shows no plan, edit or delete.
- [ ] A lesson made on iPhone opens on Android with the same score, colours and voice, and the other way round.
- [ ] Manzil shows the same lesson on both on the same day.

**Quizzes**

- [ ] Questions never overlap and never cross a surah.
- [ ] A quiz closed halfway leaves no lesson, recording or film.
- [ ] With 2 retries it can be taken 3 times; passing ends it.

---

## 17. Source

| File | What is in it |
|---|---|
| [NazraView.swift](../../../ios/Daura/NazraView.swift) | `NazraView`, Ayah by Ayah, `Silence`, `AyahPicker`, download card |
| [ReciteView.swift](../../../ios/Daura/ReciteView.swift) | Full Surah, `SurahPicker`, `FlowWords`, `ReciteSession` |
| [HifzView.swift](../../../ios/Daura/HifzView.swift) | Hifz practice, `saveLesson`, `CoveredAyah` |
| [QuranLessons.swift](../../../ios/Daura/QuranLessons.swift) | `QuranLessonPlan`, `QuranAttempt`, `QuranTrack`, `QuranProgress`, `QuranLines`, `QuranLessonStore` |
| [QuranLessonViews.swift](../../../ios/Daura/QuranLessonViews.swift) | Lessons home, plan, editor, detail, attempt |
| [QaidaPlanner.swift](../../../ios/Daura/QaidaPlanner.swift) | `end`, `days`, `slots` (Nazra and Hifz use `strict: true`) |
| [QuranQuiz.swift](../../../ios/Daura/QuranQuiz.swift), [EarlierQuiz.swift](../../../ios/Daura/EarlierQuiz.swift) | Quizzes, quiz on what is known |
| [WordCompare.swift](../../../ios/Daura/WordCompare.swift) | `WordPlayer`, `WordPanel`, `Recording` |
| [Tajweed.swift](../../../ios/Daura/Tajweed.swift) | `CheckMode`, `Checking`, rule texts, `TajweedRulesView`, `WordHelp` |
| [PracticeReport.swift](../../../ios/Daura/PracticeReport.swift) | Report, sharing, `PracticeSummaryCard` |
| [LessonReview.swift](../../../ios/Daura/LessonReview.swift) | Review |
| [QuranLessonVideo.swift](../../../ios/Daura/QuranLessonVideo.swift), [QaidaLessonVideo.swift](../../../ios/Daura/QaidaLessonVideo.swift) | Video, `QaidaVideoWriter` |
| [QaidaCamera.swift](../../../ios/Daura/QaidaCamera.swift) | Quiz camera |
| [MushafAudio.swift](../../../ios/Daura/MushafAudio.swift) | `play(fromVerse:reciter:lesson:)` for one ayah |
| [FamilyStores.swift](../../../ios/Daura/FamilyStores.swift), [FamilyAPI.swift](../../../ios/Daura/FamilyAPI.swift) | What is synced, `FamilyJSON` |
| [HomeView.swift](../../../ios/Daura/HomeView.swift), [LearnViews.swift](../../../ios/Daura/LearnViews.swift), [QuranViews.swift](../../../ios/Daura/QuranViews.swift) | Entry points |

---

## 18. Open points

**Look like mistakes on iOS; decide before copying**

1. **Two scores for one Hifz lesson.** The card at the end uses the free practice formula (half for `maybe`, only words asked, rounded down). The saved score counts `maybe` and hints as wrong and all words. The card can say 90% and the message below it 70%.
2. **Rounding.** 69.6% shows as "70%" and still fails a lesson that passes at 70%.
3. **Long Nazra lessons lose voices.** Only the newest 30 attempts keep sound, so with more ayat or repeats the first ones are saved without a recording.
4. **Hifz over 20 minutes.** The oldest recordings are emptied, but their word times are still used to cut the take, so the cuts after them can be wrong.
5. **One bad record empties the list.** If a record cannot be read, the whole of `lessons.json` loads as empty, and the next change overwrites it.
6. **Tajweed tips were never checked with a teacher**, but they are saved in lessons and shared in reports. The app does warn that they can be wrong.

**Need a decision**

7. **Decided: [A11](README.md#7-agreed-android-rules).** **Quizzes are not synced.** A quiz made on the parent's phone cannot be taken on the child's own. The code says "not shared yet". Android can do the same first.
8. **A Nazra quiz can be passed over with the arrows**; those ayat count as wrong. Intended?
9. A lesson that is running is lost when the app is closed. Keep, or improve on Android?
10. "Myself" lists the lessons of a removed child together with the parent's own, and they count in the parent's progress.
11. The clear reading of words comes from a public server (`audio.qurancdn.com`); the rights and limits of using it in the Android app were not checked.
12. The recitation model for Android does not exist yet (see [document 5](05-recitation-engine.md#23-open-points)). The size "41 MB" in the button must follow the real file.
