# 07. Learn Arabic

A course of four books: 65 units, 588 lessons, 2,993 dialogue lines, 8,169 words and 2,662 quiz questions, with meanings
in English and Roman Urdu. Issues [#63](https://github.com/mouzam-dev/LearningManagementSystem/issues/63) (Android) and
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
| Lesson | Learn, Dialogue and Words, only those the lesson has. From 820 dp of its own width, words stand beside the dialogue |
| Word cards | A unit, or a book with a choice of unit. Hide meanings, shuffle. A new order hides opened meanings again |
| Quiz | One question at a time; the first answer counts and the right one is always shown; then the stars |
| Options | Meanings, pronunciation, reciter, the audio on this phone |

Search ignores vowel marks, the spelling of alef, ة and ى, and dots under Latin letters. It opens the lesson at the part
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
| `arabic.meaning` | `both`, `en` or `ur` |
| `arabic.pronunciation` | On or off |
| `arabic.reciter` | Reciter of the Qur'an lines |

Progress stays on the phone and is not synced.

## 5. Text in two directions

Meanings and questions hold Arabic words inside English or Roman Urdu. `MixedRuns` cuts the text where Arabic starts and
ends. Text with Latin letters is laid out from the left, and what stands between two Arabic words gets U+200E on both
sides, so that «مِصْر → مِصْرِيّ» reads from the left. Left out: blanks to fill (`_`), dots, `←` and a lone `-`, which stand
inside one Arabic sentence. Text all in Arabic is laid out from the right.

## 6. Learn and Today

- **Learn:** the group "Arabic language" with one row, above the prayer group.
- **Today:** the card `arabic`, between Hifz and Shortcuts, shows once the course was opened: the lesson to go on with and
  how much of its unit is done.

## 7. Acceptance checks

- [ ] A child's profile and a child's own device show Learn Arabic neither in Learn nor on Today.
- [ ] Offline, a new line is read by the phone's voice, and a Qur'an line only says that it needs a connection.
- [ ] A Qur'an line plays just the quoted words, and Play All goes on after it.
- [ ] A call, or unplugged headphones, stops the sound, and it does not start again by itself.
- [ ] A downloaded unit plays in flight mode, also after another unit was deleted.
- [ ] Turning the phone during a quiz keeps the question and the answer.
- [ ] After the last lesson comes the unit test, and after the test the next unit.
- [ ] With the largest text nothing is cut off, and TalkBack names every button.
