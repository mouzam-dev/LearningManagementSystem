# 07. Learn Arabic

A course of four books: 65 units, 588 lessons, 2,993 dialogue lines, 8,169 words and 2,662 quiz questions, with meanings
in English, Roman Urdu and Urdu script. Dialogues can be practised out loud. Issues [#63](https://github.com/mouzam-dev/LearningManagementSystem/issues/63) (Android) and
[#62](https://github.com/mouzam-dev/LearningManagementSystem/issues/62) (iOS).

**Who has it.** Myself only. A child's profile, also while a parent visits it, and a child's own device do not show it
(`Who.hasArabicCourse`). Nothing in the course is locked.

## 1. Content

The text comes with the app. Both apps use the same files, `ios/Daura/Resources/arabic/`, written by
`ios/tools/arabic_course.py`. The build copies them into the assets. **Never edit them by hand or keep a second copy.**

| File | Holds |
|---|---|
| `index.json` | Every unit: book, title, size of its clips, and its lessons with their counts |
| `b1u01.json` … | One unit's lessons: intro, dialogue, words, quiz |
| `*.mp3` | Clips that exist nowhere else |

`ArabicCourse.kt` in `core:content` has the rules without any Android in them; `ArabicContent.kt` reads the files.

## 2. Screens

All in `feature:arabic`.

| Screen | What it does |
|---|---|
| Home | Day streak, stars, words learned; Start here or Continue; the four books and their units; search |
| Unit | Lessons done, the next lesson, word cards, the lessons, the unit test, download for offline |
| Lesson | Learn, Dialogue and Words, only those the lesson has. From 820 dp of its own width, words stand beside the dialogue. The menu at the top right has the quiz and Options |
| Practice | A dialogue said out loud, see [section 7](#7-practice) |
| Word cards | A unit, or a book with a choice of unit. Hide meanings, shuffle. A new order hides opened meanings again |
| Quiz | One question at a time; the first answer counts and the right one is always shown; then the stars |
| Options | Meanings, pronunciation, reciter, the audio on this phone |

Search takes Arabic, English and Urdu in both kinds of letters. It ignores vowel marks, the spelling of alef, ة and ى, and
dots under Latin letters, and takes ی, ک and ہ from an Urdu keyboard for the Arabic letters. It opens the lesson at the part
where the text was found. The course opens at the book of the last lesson.

With very large text, word cards are one in a row and the numbers on Home shrink to stay on one line.

## 3. Sound

Where a line's sound comes from, in this order:

1. `quran`: **only a reciter's own recording** of the quoted words. If it cannot play, the app says why. No clip and no
   computer voice ever takes its place.
2. `audio` that starts with `@`: a clip in the app.
3. `audio` with a `/`: `https://audio.mujassir.com/arabic/<audio>.mp3`.
4. Other `audio`: `https://duare-shariye.fly.dev/learn-arabic/audio/<audio>.mp3`.
5. If the clip cannot be had: the phone's own Arabic voice. Without one: "This needs an internet connection."

- The course has its own reciter setting, Al-Husary (Muallim) at first. Where a reciter's word times are missing, the
  message suggests another reciter.
- A clip is kept after it was first played, in `noBackupFilesDir/ArabicAudio`. Web pages and files cut short are refused.
- Units share many clips. Deleting a unit keeps those another saved or downloading unit has.
- Play All fetches the next clip while one plays, and stops at a line that cannot play.
- Sound stops when the screen is left, the app goes to the background, a call comes or headphones are unplugged.
- Starting a line pauses the Qur'an player. A Qur'an line uses that same player, so a paused recitation is closed by it.

## 4. Scores and progress

- A score is a whole percent, and the best one is kept. **3 stars from 90, 2 from 60, otherwise 1.** A lesson is done from 60.
- A unit's test is 10 questions from all its lessons. Questions and answers are shuffled.
- After a lesson comes the next one, then the unit's test, then the next unit.
- The streak counts days on which a quiz was finished. Yesterday's stands until today is over.

| Setting | Holds |
|---|---|
| `arabic.progress` | JSON with the iPhone app's names: `scores` (`b1u01-1`, `b1u01-test`), `days`, `last`, `opened`. Myself's |
| `arabic.book` | The book shown on Home. Myself's |
| `arabic.meaning` | `both` (English and Roman Urdu), `bothUrdu` (English and Urdu script), `en`, `ur` (Roman Urdu) or `urdu` (Urdu script) |
| `arabic.pronunciation` | On or off |
| `arabic.reciter` | Reciter of the Qur'an lines |
| `arabic.practice.playFirst` | Play My Line First. Off at first |
| `arabic.practice.check` | Check My Words. On at first |

Progress stays on the phone and is not synced.

## 5. Text in two directions

Meanings and questions hold Arabic words inside English or Roman Urdu. `MixedRuns` cuts the text where Arabic starts and
ends. Text with Latin letters is laid out from the left, and what stands between two Arabic words gets U+200E on both
sides, so that «مِصْر → مِصْرِيّ» reads from the left. Left out: blanks to fill (`_`), dots, `←` and a lone `-`, which stand
inside one Arabic sentence. Text all in Arabic is laid out from the right.

**Urdu script** is laid out from the right in Noto Nastaliq Urdu, which comes with the app (`core/design/src/main/assets`,
SIL Open Font License, shown under Terms). Arabic words inside it are marked `{like this}` in the course files and are in the
chosen Arabic font. Text without Urdu script shows Roman Urdu. It fills the width and starts from the right, except next to the
ring on a unit's page and in quiz answers with English, where it takes only the width it needs.

Quiz answers are Arabic, or "Fine / Theek". With Urdu script chosen, the second kind shows the English part and `urduOptions`.

## 6. Learn and Today

- **Learn:** the group "Arabic language" with one row, "Learn Arabic" عربی سیکھیں, above the prayer group.
- **Today:** the card `arabic`, between Hifz and Shortcuts, shows once the course was opened: the lesson to go on with and
  how much of its unit is done.

## 7. Practice

**Practice** beside Play All opens the choice of how. A dialogue with a male and a female part (32 of them, `part` in the course
files) can be shared out; any other is for one person.

| Way | Who says what |
|---|---|
| Myself | One person says every line. Only where it cannot be shared |
| Male, Female | One person says that part and the lines for everyone; the app says the rest |
| Side by Side | Two people, one microphone |
| Face to Face | Two people, the phone lying between them. Each has half of the screen, turned to them, and the nearest microphone. Whoever speaks first has the near end |

In a shared story, the app says the narrator's lines.

**Turns** (`LineTurn.kt` in `recite-engine`, the same as the iPhone app's `LineTurn.swift`: change both). The microphone hears a voice come and
go, also next to a fan. With the speech checker on the phone, what was said counts too: each word is marked as it is said, a pause before
the last word is not the end, and people talking nearby do not count. The voice of a line is learned against how loud the room is, which is kept
from turn to turn.

**Checking** (`Talk.kt` in `recite-engine`, the same as `Talk.swift`: change both). With the speech checker (41 MB, offered in the choice), each
word becomes green (right), brown (not sure) or red (different). Practice never stops for it. Endings may be dropped, and lengths do not
count. It was measured with the course's own computer voices only, not with learners. `TalkClipsTest` says how to run it again.

**Options:** colours on or off, and hearing each line first.

**The report** comes at the end (`Report.kt`, `ReportScreen.kt`): how many words were right, the words to work on, and every line to hear again,
as it should sound and as it was said. It can be shared as sound, video or PDF (`ReportFiles.kt`), with the meanings in English, Urdu or
both. A tap on a word opens its panel, to hear it said
correctly, as the learner said it, or both.

- The learner's voice is only in memory, until practice is closed. Nothing is sent, and a file is only made when they share it.
- A line that cannot play pauses practice, with the message that says why.
- Leaving the app, a call or unplugged headphones pause it. The screen stays on.
- Without the microphone, one taps Next Line. It is asked for again at every line, so allowing it in Settings is enough.
- `Microphone.start(end = …)` asks for the top or bottom microphone. Phones that do not say where theirs are use the usual one.
- TalkBack says whose turn it is once for each line, as the microphone would hear more.

## 8. Acceptance checks

- [ ] A child's profile and a child's own device show Learn Arabic neither in Learn nor on Today.
- [ ] Offline, a new line is read by the phone's voice, and a Qur'an line only says that it needs a connection.
- [ ] A Qur'an line plays just the quoted words, and Play All goes on after it.
- [ ] A call, or unplugged headphones, stops the sound, and it does not start again by itself.
- [ ] A downloaded unit plays in flight mode, also after another unit was deleted.
- [ ] Turning the phone during a quiz keeps the question and the answer.
- [ ] After the last lesson comes the unit test, and after the test the next unit.
- [ ] With the largest text nothing is cut off, and TalkBack names every button.
- [ ] Practice alone: the app says the other part, notices when yours is said, and goes on by itself.
- [ ] Practice in a noisy room, and with a soft voice.
- [ ] Face to Face: the top half can be read and tapped from the other side, and both voices are heard.
- [ ] A call, the Home button or unplugged headphones pause practice. Music from another app does not come back between lines.
- [ ] Without the microphone, Next Line goes on. Once it is allowed in Settings, practice listens again.
