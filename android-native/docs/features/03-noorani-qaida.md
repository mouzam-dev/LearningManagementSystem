# 03. Noorani Qaida

What the iPhone app does today in the Noorani Qaida, and how to build the same on Android. Read [the Android plan](../../PLAN.md) first.

- Everything not marked **Suggestion** or placed under "Android" is what the iOS code does now.
- Words in "quotes" are the exact text on screen. `{x}` is a value filled in. iOS uses curly apostrophes (’) where this document has straight ones, and says "iPhone" or "iPad" where Android should say "phone".
- "Place" means the position of an item in the list of practisable items, from 0.
- Documented elsewhere, and only referred to here: the recitation engine, Nazra and Hifz, children, profiles, and family sync.

> **Android differs in places.** The [agreed Android rules](README.md#7-agreed-android-rules) win over the iOS behaviour described here: A6 (what a child may delete), A7 (quiz turns), A8 (editing lessons).

**Contents**

1. [Who sees what](#1-who-sees-what)
2. [The book: pages, marks, audio](#2-the-book-pages-marks-audio)
3. [Qaida home](#3-qaida-home)
4. [Reading and playing a page](#4-reading-and-playing-a-page)
5. [Recite along and the voice coach](#5-recite-along-and-the-voice-coach)
6. [Checking a try](#6-checking-a-try)
7. [Quick practice](#7-quick-practice)
8. [Lesson setup](#8-lesson-setup)
9. [Making one lesson](#9-making-one-lesson)
10. [Planning lessons, day by day](#10-planning-lessons-day-by-day)
11. [Where the child is (start place)](#11-where-the-child-is-start-place)
12. [Progress and the track](#12-progress-and-the-track)
13. [Quizzes](#13-quizzes)
14. [Quiz on earlier content](#14-quiz-on-earlier-content)
15. [Running a lesson](#15-running-a-lesson)
16. [Filming with the camera](#16-filming-with-the-camera)
17. [Lesson screen, attempts and scoring](#17-lesson-screen-attempts-and-scoring)
18. [Review](#18-review)
19. [Sharing: report, sound, video](#19-sharing-report-sound-video)
20. [Stored data](#20-stored-data)
21. [Open points](#21-open-points)

---

## 1. Who sees what

| Person | How the app knows | What differs in the Qaida |
|---|---|---|
| **Myself, learning alone** | No child selected, and no child learns in the Qaida | Full home: today card, quick play, progress, lessons, track |
| **Myself, a parent** | No child selected, at least one child learns in the Qaida | Short home: quick play and a card for each child. Own progress is behind the menu |
| **A child, on a parent's screen** | A child chip is selected | Child's today card, plan, progress, history, track. No quick play |
| **Child view** | A paired child's device, or a child's profile on a shared device (`Family.isChildDevice`) | Only that child. Planning, making, marking complete and deleting attempts are hidden. The store refuses these actions too |

- `Family.canPlan` is the opposite of `Family.isChildDevice`. Check it in the store **and** hide the button.
- The app always opens on "Myself", unless it is a child view.
- Not guarded on iOS: discarding an unfinished lesson and deleting recordings. A child can do both (see [open points](#21-open-points)).

**Ways in:** the Learn tab ("Start here", "Noorani Qaida"); the Today card "Noorani Qaida" (only once the Qaida was opened; "Page {n} of 39" or "Start with the single letters"); a child's row on Today; and a "finished a lesson" alert, which opens the lesson screen.

In a child view, the Learn and Today entries show only if a parent chose the Qaida for that child (`ChildStore.places`).

**Source:** [FamilySession.swift](../../../ios/Daura/FamilySession.swift) `Family`; [FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) `parentOnly`; [LearnViews.swift](../../../ios/Daura/LearnViews.swift) `LearnHubView`; [HomeView.swift](../../../ios/Daura/HomeView.swift) `qaidaCard`, `ChildrenCard`; [Children.swift](../../../ios/Daura/Children.swift) `ChildStore.places`

---

## 2. The book: pages, marks, audio

### Files

| What | Where | Format |
|---|---|---|
| Pages | [Resources/qaida](../../../ios/Daura/Resources/qaida) `00.webp` to `39.webp` | 40 pictures of 1200 × 1738, 3.8 MB in all. `00` is the cover |
| Marks | [Resources/qaida-marks.json](../../../ios/Daura/Resources/qaida-marks.json) | One JSON array, 1,384 marks, already in book order |
| Teacher's voice | `https://audio.mujassir.com/qaida/{video}.m4a` | 27 files of 0.8 to 14.7 MB, about 112 MB in all. One per book lesson. Not in the app |

### A mark (`QaidaMark`)

| Field | Type | Meaning |
|---|---|---|
| `video` | String | Audio file name without extension, such as `lesson-15-qamari-and-shamsi` |
| `page` | Int | 1 to 39 |
| `start`, `end` | Double | Seconds in the audio file |
| `label` | String | An Arabic letter, `joined shapes of ت`, `lesson 2, part 41`, or a title such as `Bismillah` |
| `boxes` | [[Double]] | One or two boxes, each `[left, top, right, bottom]` in pixels of the 1200 × 1738 picture |
| `recite` | Bool? | `false` for titles and explanations: played, never practised. Missing means true |
| `quiet` | Double? | When the voice stops, if well before `end` (199 marks) |

Derived values:

- **Id:** `"{page}-{start}-{label}"`, for example `1-30.45-ا`, `39-1443.85-lesson 27, part 27`. These ids are stored in lessons and synced, so Android must make exactly the same text. Whole seconds print as `5.0`. Do not format with a locale. All ids are unique.
- **Voice end:** `quiet`, or else `end`.
- **Book lesson number:** the number after the first `-` in `video`. Pages 27, 29 and 30 hold two lessons each, so never work this out from the page.
- **Letter:** the label has only characters U+0600 to U+06FF and spaces. Drawn as text. Everything else is drawn as a crop of the page.
- **Phrase:** `end - start >= 8` seconds.
- **Practisable:** `recite` is not false, **and** shorter than 30 seconds, **and** the label contains Arabic, or starts with "lesson " (ignoring case) and contains "part". 1,136 marks, of which 304 are phrases. Pages 28 and 37 have none.
- **Weight** for planning: phrase 3, anything else 1.

Names:

| Text | Rule |
|---|---|
| Item title | Letter: the letter. `joined shapes of X`: "Joined X". Label ending in a number: "Phrase N" or "Word N". Otherwise the label |
| Place name | "Page 3, Word 4" or "Page 1, letter ب" |
| Description | "8 letters · 5 words · 2 phrases", leaving out zeros and using the singular for 1. A letter is any non-phrase item of book lesson 1 |
| Minutes | `max(1, round(sum((end - start) × (repeats + 1.5) + 6) / 60))` |

### The 27 book lessons

"Items" is practisable items. "By practice" says whether practising can complete the lesson: practisable items × 2 ≥ marks that are not `recite: false`, and there is at least one item.

| No. | English | Arabic | Page | Items | By practice |
|---|---|---|---|---|---|
| 1 | Single letters | الحروف المفردة | 1 | 83 | yes |
| 2 | Joined letters | الحروف المركبة | 3 | 160 | yes |
| 3 | Harakat | الحركات | 7 | 126 | yes |
| 4 | Letters of madd | حروف المد | 10 | 252 | yes |
| 5 | Letters of leen | حروف اللين | 16 | 80 | yes |
| 6 | Practice | التمرين | 18 | 23 | yes |
| 7 | Tanween | التنوين | 19 | 89 | yes |
| 8 | Tanween and noon sakin | التنوين والنون الساكنة | 20 | 36 | yes |
| 9 | Izhar | الإظهار | 21 | 11 | yes |
| 10 | Ikhfa | الإخفاء | 22 | 10 | yes |
| 11 | Jazm | الجزم | 23 | 38 | yes |
| 12 | Practice: sukoon | تمرين السكون | 24 | 20 | yes |
| 13 | Tashdeed | التشديد | 25 | 51 | yes |
| 14 | Rules of raa | أحكام الراء | 26 | 24 | yes |
| 15 | Qamari and shamsi | القمرية والشمسية | 27 | 9 | yes |
| 16 | Name of Allah | لفظ الجلالة | 27 | 9 | yes |
| 17 | Rules of waqf | أحكام الوقف | 28 | 0 | **no** |
| 18 | Tashdeed after tashdeed | التشديد بعد التشديد | 29 | 6 | yes |
| 19 | Madd | المد | 29 | 7 | yes |
| 20 | Tashdeed after madd | التشديد بعد المد | 30 | 0 | **no** |
| 21 | Huroof muqattaat | الحروف المقطعة | 30 | 14 | yes |
| 22 | Meem sakin | الميم الساكنة | 31 | 5 | **no** |
| 23 | Iqlab | الإقلاب | 32 | 3 | **no** |
| 24 | Idgham | الإدغام | 33 | 16 | **no** |
| 25 | Rasm ul khatt | رسم الخط | 35 | 56 | yes |
| 26 | Signs of waqf | علامات الوقف | 37 | 0 | **no** |
| 27 | Applying all the rules | تطبيق الأحكام | 38 | 8 | **no** |

The seven "no" lessons are completed only when a parent marks them, or when they are before the child's start place.

### Downloading the audio

1. The file is downloaded the first time it is played, then kept. Only the lesson being played is downloaded.
2. Two requests for the same file share one download.
3. The answer must be HTTP 200, and bytes 4 to 7 of the file must be `ftyp`. Otherwise the file is deleted and it counts as a bad answer from the server.
4. Kept in Application Support `QaidaAudio/{video}.m4a`, left out of backups. No checksum, no resume, and no screen to delete them.
5. While waiting: "Loading audio… {n}%" and "Only the first time for each lesson".

Errors, on the page and in a lesson:

| Case | Text |
|---|---|
| No connection | "This lesson needs internet the first time it is played. Check your connection and try again." |
| Bad answer from the server | "This lesson could not be downloaded. Please try again later." |
| The file does not play | "This recitation could not be played." |

### Letter crops

Used in the big player, tiles, lessons and reports. For each box:

1. Crop the box, scaled from 1200 × 1738 to the real picture size, on whole pixels.
2. Paint white any ruled table line in the outer 18% (at least 3 pixels) of each side. A row or column counts when at least 88% of it is darker than 140 with an unbroken dark run (darker than 160) of at least 80%; or at least 92% is darker than 248 with a run of at least 88%. Widen over up to 4 grey neighbours on each side that are at least 30% darker than 235. Also whiten the outermost 3 rows or columns if at least 85% is darker than 248.
3. Enlarge 3× (Lanczos), blur with sigma 1.35, then apply this curve to each colour channel: `t = clamp((v - 70) / 175)`, `out = round(t^1.35 × 255)`.
4. Keep in a memory cache.

Letter cards are always white with black ink, also in dark mode.

### Android

- **Suggestion:** make all crops at build time with a script, and ship them. This removes slow pixel work on the phone and gives the same picture everywhere.
- **Suggestion:** use WorkManager or a resumable OkHttp download with a stored size and checksum, and add a "Download all Qaida audio (112 MB)" choice. Keep the files in `noBackupFilesDir`.
- Decode a page once at screen width. Keep the current page and its two neighbours ready.

### Acceptance checks

- The app finds 1,384 marks, 1,136 practisable items and 304 phrases, and the item counts in the table above.
- Every id made on Android equals the iOS id (compare against a list exported from iOS).
- A web page returned with status 200 instead of audio is refused and leaves no file behind.

**Source:** [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaBook`; [QaidaView.swift](../../../ios/Daura/QaidaView.swift) `QaidaMark`, `QaidaLesson`, `QaidaGlyph`, `QaidaAudioLoader`; [QaidaAudio.swift](../../../ios/Daura/QaidaAudio.swift); [Download.swift](../../../ios/Daura/Download.swift)

---

## 3. Qaida home

Title "Noorani Qaida" with "نورانی قاعدہ" in Urdu type.

### What is on it, top to bottom

| Myself, alone | Myself, a parent | A child |
|---|---|---|
| | Chips: "Myself", then each child | Chips (hidden in a child view) |
| Today card | If anything is planned for Myself: today card, "Coming up", "Quick play". Otherwise the large green quick play card | Today card |
| "Coming up", if anything is planned | "Children": "{n} of {m} practised today" and a card for each child | "Coming up", if anything is planned |
| "Quick play" | "My lessons", if any | Progress card |
| Progress card | | "Lesson history" |
| "My lessons", if any | | "{Name}'s track": 5 lessons, "See All 27" |
| "My track": 5 lessons, "See All 27" | | |

Menu (label "Qaida options", hidden in a child view): "Plan Lessons", "Make One Lesson", "New Quiz", "Where {Name} Is" or "Where I Am", "My Progress" (only on a parent's Myself), then "Lesson Setup".

Choosing a chip switches the whole screen: the child, the history tab back to "To do", and the page to that child's page (or 1). If the selected child no longer learns in the Qaida, the screen goes back to Myself.

### Today card

`today(child)` is worked out in this order:

1. **Lesson:** the earliest lesson that has a day, is not passed, and whose day is today or before. `late` = how many such lessons have a day other than today.
2. **Done:** else, the last lesson in the stored list that has a day, is passed, and whose latest attempt was today.
3. **Free:** else, the next planned lesson, on a later day.
4. **Nothing.**

Quick practices and quizzes never count here.

| State | Shown |
|---|---|
| Lesson | "Today's lesson" or "From {day}"; topic in English and Arabic; "{description} · ~{n} min"; the first 12 items; button "Start Lesson", "Continue · 4 of 10 done" or "Try Again · best 60%". Menu: "Day Off Today" (parent), "Lesson Details" |
| Lesson, late, parent | Also "1 lesson behind. Move the plan to today" or "{n} lessons behind. Move the plan to today" |
| Done | "Done for today!", "{topic} · {best}". Opens the lesson. Button "Do the Next One Early" if one is planned, else "Plan the Next Lessons" (parent) |
| Free | "Day off", "Next: {day} · {topic}", button "Practise It Today" |
| Nothing, child view | "No lesson today", "Lessons a parent plans appear here." |
| Nothing, placed | "No lessons planned", "Assign the next days in one go.", button "Plan Lessons" |
| Nothing, not placed | "First step", "Where is {Name} today?", "Choose the first letter or word not learnt yet. Lessons go on from there.", button "Set Where {Name} Is", and "Start from the beginning", which opens the planner |

"Placed" is true for Myself, for a child whose start is set, and for a child who has any lesson that is not a quick practice.

Day names: "today", "tomorrow", "yesterday", or "Tue 22 Dec".

### Coming up

- One row per day from today, with "Day off" for days without a lesson. The lesson already on the today card is left out, and so are late lessons.
- Shows 5 rows, then "Show All {n} Days" and "Show Less". Empty: "Nothing planned after today". At most about 60 rows of free days are filled in.
- Row: topic, description, "· own setup" when it has its own, and its first and last item. Menu: "Open Lesson", "Make It a Day Off" (parent), and "Delete Lesson" (parent, only if never practised; no question asked).
- Header button "Plan More" (parent).

### Quick play

Page picture, lesson name, "Page {n} of 39", and:

- **"Listen":** opens the page and plays it.
- **"Practise":** up to 10 items (see [section 7](#7-quick-practice)). Off when there is nothing to practise.
- **"Improve {n}":** up to 10 weak items. Hidden at 0.

The page is limited to 1 to 39, because the cover has nothing to play.

### Child card (parent's Myself)

- Ring: completed book lessons out of 27. "Lesson {n} of 27 · {name}" or "Qaida complete!". A flame with the streak when it is more than 1. Seven dots for the last 7 days, today last.
- Button by state: "Continue", "Catch up" or "Start today's"; "Done today"; "Next {day}"; or "Plan".
- "Practised today" means more than 0 seconds in attempts finished today.

### Lessons and history

| | Myself: "My lessons" | Child: "Lesson history" |
|---|---|---|
| Which lessons | Without a child, or of a child no longer in the list. Not passed, and either without a day or belonging to a removed child | Quizzes, lessons whose day has come or that have no day, and any with an attempt or an unfinished one |
| Tabs | None | "To do", "Due", "Passed" |

- Tab: passed is **Passed**; day before today is **Due**; otherwise **To do**. A lesson for today is still "To do".
- Order: newest first by last attempt, else the day, else when it was made. "No lessons here." when a tab is empty. The section is hidden when there are no lessons at all.
- Row: ring with the best score, topic, three stars if passed, Arabic name, range ("Pages 5–6 · 10 words"), and one line of detail:
  - "4 of 10 done · continue by 29 Dec", with "Missed ones: " in front for a round of missed ones
  - "Not started · pass at 70%", with "· due 22 Dec" for a quiz
  - "2 attempts · last today · pass at 70%"
- Round button: play; repeat when passed; an arrow to open it when a quiz has no turns left.
- "New" menu (parent): "New Lesson", "New Quiz".

### Android

- Top app bar with an overflow menu, filter chips for the children, cards in a `LazyColumn`, and a segmented button row for the tabs. Bottom sheets or full-screen dialogs for the editors.
- Recalculate "today" when the date or time zone changes and when the screen comes back, so an app left open overnight is right.
- **Tablets:** the track stands beside the lessons from 860 dp, as on iPad.

### Acceptance checks

- With one lesson for yesterday and one for today, both open: the card shows yesterday's, with "1 lesson behind".
- Passing today's lesson changes the card to "Done for today!" without reopening the screen.
- A child view shows no menu, no "Plan More", no "New" and no "Delete Attempt".

**Source:** [QaidaHomeView.swift](../../../ios/Daura/QaidaHomeView.swift); [QaidaMyselfView.swift](../../../ios/Daura/QaidaMyselfView.swift); [QaidaPlanView.swift](../../../ios/Daura/QaidaPlanView.swift) `QaidaTodayCard`, `QaidaScheduleCard`, `QaidaPlanDate`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `LessonHistoryTab`, `today(for:)`

---

## 4. Reading and playing a page

For everyone. Opens from quick play, "Listen", or a book lesson in the track.

### Screen

- The page picture, scrolling up and down. The mark being played has a yellow highlight (RGB 0.99, 0.83, 0.30, multiplied over the page).
- Top: "Pages and lessons" and "Playback".
- Bottom: lesson name in Arabic, "{lesson} · Page {n} of 39" (opens the pages list); next page (left arrow), "Big letter player", play or stop, "1×" or "0.75×", previous page (right arrow).
- For a page with two book lessons, the last one is named. The cover is "الغلاف", "Cover".
- The bottom navigation bar is hidden here.

**There is no zoom on iOS.** [PLAN.md](../../PLAN.md) lists pinch to zoom for Android, so it is new work there.

### Turning pages

- Arabic order: dragging to the **right** goes to the **next** page, and the next-page arrow points left.
- iOS counts a drag of more than 50 points that is 1.2 times wider than high. A page turn stops the sound and is remembered for the person shown.

### Touching a letter

The tapped mark is the **smallest** box that holds the point. It plays from there, and goes on to the next marks until the page ends or Stop is pressed.

### Playback rules

The position is read every 50 ms, and a mark counts as over 50 ms before its end.

| Settings | What happens |
|---|---|
| Repeat 1, no pause | Continuous sound. The highlight moves when the next mark's `start` is reached |
| Repeat 2 or 3 | At the mark's `end`: pause, wait 0.6 s, play again |
| Pause between letters | At `end`: pause, wait the chosen time, play the next |
| Page has two audio files | Plays the next file when the mark ends |
| End of the page | Stops. In the big player it turns to the next page with marks, waits 0.6 s and goes on |

Speed 0.75× keeps the pitch natural. It changes at once while playing.

### Big letter player

A card over the page: lesson, "Page {n} · {i} of {total}", the letter large on white, a progress bar, and next (left), play or pause, previous (right). Letters slide in Arabic order. Opening it starts playing if nothing plays. "Previous" on the first letter plays that letter again.

### Pages list

Title "Pages", search "Page number or lesson". Groups: "Start" (the cover), then "Lesson {n}" or "Lessons {a}–{b}" with the Arabic name. Each page has a small picture and a tick on the current one. A number finds that page; text finds an English or Arabic lesson name, or "cover".

### Playback sheet

| Setting | Choices | Default | Key |
|---|---|---|---|
| Speed | "Normal" 1.0, "Slower" 0.75 | 1.0 | `qaida-speed` |
| Repeat | "1 time", "2 times", "3 times" | 1 | `qaida-repeat` |
| Recite along | on, off | off | `qaida-recite-along` |
| Check my recitation (only with Recite along) | on, off | on | `qaida-check` |
| Voice Instructions (only with Recite along) | on, off | off | `qaida-voice-instructions` |
| Pause between letters (only without Recite along) | "None - no pause" 0, "Small - 1 sec" 1, "Medium - 2.5 sec" 2.5, "Long - 5 sec" 5 | 0 | `qaida-letter-delay` |

A speed below 0.75 becomes 0.75. A stored delay moves to the nearest choice. These settings are for the device, not per child, and lessons do not use them.

### Android

- `HorizontalPager` with `reverseLayout = true` (or right-to-left layout), so the page follows the finger. The iOS back-swipe block is not needed, but system back gestures start at both screen edges: leave them alone, and keep the arrow buttons.
- Media3 ExoPlayer with exact seeking and `PlaybackParameters(speed)`. **Suggestion:** use clipped media items or a player message at the end time, so that the end does not depend on a 50 ms timer.
- Request audio focus; pause on loss and when headphones are unplugged (`ACTION_AUDIO_BECOMING_NOISY`).
- **Suggestion:** the iOS page view does not pause on a phone call or keep the screen on. On Android do both while playing.
- TalkBack: each mark is a button named "Listen: {label}". Use the item title ("Word 13"), which reads better than the raw label.

### Acceptance checks

- On page 1, tapping ب plays from 31.45 s, and then ت without a gap.
- Tapping where a small box lies on a larger one picks the small one.
- At repeat 3 a letter plays exactly three times.
- A downloaded letter sounds within 100 ms of the tap (target from the plan).

**Source:** [QaidaView.swift](../../../ios/Daura/QaidaView.swift) `QaidaView`, `QaidaPagesSheet`, `QaidaFocusPlayer`, `QaidaPlaybackSheet`, `QaidaPageCanvas`, `QaidaPlayer`; [AppModel.swift](../../../ios/Daura/AppModel.swift) `rememberQaida`

---

## 5. Recite along and the voice coach

On a page, with "Recite along" turned on. For everyone. Nothing is saved, and it does not count as progress.

### Steps

1. The mark plays, as many times as Repeat says. The last time it stops at the **voice end** (`quiet`), not at `end`.
2. A popup shows the letter, a pulsing microphone and "Listening…".
3. The app listens (see [section 6](#6-checking-a-try)).
4. The result is shown, and the next step follows from it:

| Result | Words | Sign | Then |
|---|---|---|---|
| Not checked | "Good" | thumbs up, green | 0.9 s, next letter |
| Same | "Well done" | tick, green | 0.9 s, next letter |
| Close | "Nearly! Listen once more" | thumbs up, brown | 1.4 s, plays once more |
| Different | "Listen again, then try" | ear, red | 1.4 s, plays once more |
| Nothing heard as speech | "I couldn't hear that clearly. Listen again, then try" | ear, red | 1.4 s, plays once more |
| Third try not right | "Let's go on, and come back to it later" | as the result | 0.9 s, next letter |
| Silence | none | none | next letter at once |

"Checking…" is shown while it checks. The number of tries here is always 3 and is not a setting.

"Close" on the popup, or "Skip" in the big player, stops listening and plays the next letter after **5 seconds**.

### Voice coach

With "Voice Instructions" on, the phone speaks in English:

- "Now you try." before listening (after 0.35 s, with the microphone off)
- "Nearly. Listen once more." or "Listen again, then try."
- After a good try: "Very nice." and "You are doing good." in turn, then "Next."

iOS uses a male Indian English voice (Rishi or Aman), rate 0.55, pitch 1.18, with bass cut and 3.4 kHz raised, and gives up after 8 seconds if no voice answers.

### Permission and errors

- The microphone is asked for the first time listening starts. Refused: "Allow the microphone in Settings to recite along." and playing stops.
- Cannot start: "The microphone could not start."
- Checking needs the speech checker. Without it there is a button "Download speech checker (41 MB)", then "Downloading the speech checker…". Reciting along still works, with every try "Good".

### Android

- `RECORD_AUDIO`, asked when the person turns the switch on or first recites, with a short reason. After a second refusal, link to app settings.
- `TextToSpeech` with locale `en-IN` and rate and pitch near normal. **Do not copy** the iOS equaliser. **Suggestion:** record these six lines once as audio files, so they sound the same on every phone and need no speech engine.
- Stop listening when the app goes to the background.

### Acceptance checks

- Three wrong tries on one letter move on, and the next letter starts with a fresh count.
- Silence moves on without a mark or a message.
- With the checker missing and the phone offline, reciting along works on downloaded audio.

**Source:** [QaidaView.swift](../../../ios/Daura/QaidaView.swift) `beginListen`, `finishListen`, `continueAfterSilence`, `closeListening`, `QaidaListeningPopup`, `QaidaVoiceCoach`

---

## 6. Checking a try

Used by recite along, quick practice, lessons and quizzes. All on the device; nothing is sent.

### Listening

What the Qaida needs from the listener (`QaidaReciteListener` around `VoiceGate`, 16 kHz mono):

1. The microphone is **already on while the teacher plays**, so a child who answers at once is not cut off. Sound from before the teacher's voice left the speaker (now + output delay + 0.05 s) is thrown away.
2. `length` = the mark's length ÷ min(1, speed). From it:

| Value | Rule |
|---|---|
| Wait for a voice to begin | 6 s; noises that are not a voice add 3 s from then, up to the limit |
| Quiet that ends a try | `length` under 2 s: 0.7 s; under 6 s: 0.9 s; otherwise 1.3 s |
| The try is much shorter than the teacher (up to 75%) | Add `min(0.9, length × 0.2)` s to that quiet |
| Longest try | `length × 1.8 + 3` s, at least 6 and at most 28 |
| Sound kept before the voice | 0.5 s |
| Safety stop, if the microphone gives nothing | wait + longest + 2 s, counted as silence |

3. The answer is *heard* or *silent*. How loud the room is carries over from one try to the next.

### Comparing

1. Cut the teacher's recording of the mark (`start` to `end`) from the saved file as 16 kHz mono.
2. Compare the try with it, and with the **other marks on the same page** that have a different label and are shorter than 30 s, titles included.
3. The engine answers `same`, `close`, `different` or `nothing`. For reference, with `n` = number of sounds in the teacher's recording, `own` = how much worse the teacher's sounds fit than the try's best reading, and `lead` = `own` minus the best of the others:
   - **same:** `own ≥ -5n - 2` and `lead ≥ -3 - 0.5n`
   - **close:** `own ≥ min(-9n - 18, -0.6 × frames)` and `lead ≥ -12 - 0.8n`
   - **different:** otherwise. **nothing:** no sound of speech was found in the try.
4. **No answer** when the model is missing, the lesson's audio is not on the device, or something fails.

| Engine | On a page | In a lesson or quiz | Label | Points |
|---|---|---|---|---|
| same | right | `right` | "Correct" | 1 |
| close | close | `close` | "Nearly" | ½ |
| different, nothing | different | `missed` | "Listen again" | 0 |
| no answer | "Heard", thumbs up | `skipped` | "Skipped" | 0 |

### Speech checker download

About 41 MB, once, shared with Nazra and Hifz (`ReciteModel`). A lesson cannot start without it. The lesson shows "Download the speech checker", "Lessons check each try on this device, with Daura's speech checker. It is downloaded once (41 MB)." and a "Download" button. The download goes on if the screen is left. Errors: "The download did not finish. Check your internet connection and try again." and "The speech checker could not be downloaded. Please try again later."

### Android

- One `AudioRecord` at 16 kHz mono, source `VOICE_RECOGNITION` or `UNPROCESSED` (the plan asks to test both), kept running from before the teacher plays until the lesson ends.
- With Bluetooth headphones, play through them but listen with the phone's own microphone (`setPreferredDevice`), as iOS does.
- Use `AudioRecord.getTimestamp` and the player's output delay on one clock for the "throw away" rule. Without this, the teacher's own voice is judged as the child's.
- Prepare the page's teacher recordings in the background, so the first check is quick.
- Tell "could not be checked" apart from "skipped". See [open points](#21-open-points).

### Acceptance checks

- A set of recorded tries gives the same answer on Android as on iOS for every mark in the set.
- A child who starts 100 ms after the teacher stops is heard from the first sound.
- The teacher's voice from the speaker alone, with nobody reciting, ends as silence.

**Source:** [QaidaCheck.swift](../../../ios/Daura/QaidaCheck.swift); [QaidaView.swift](../../../ios/Daura/QaidaView.swift) `QaidaReciteListener`; [VoiceGate.swift](../../../ios/ReciteEngine/VoiceGate.swift); [Likeness.swift](../../../ios/ReciteEngine/Likeness.swift); [ReciteModel.swift](../../../ios/Daura/ReciteModel.swift); [Microphone.swift](../../../ios/Daura/Microphone.swift)

---

## 7. Quick practice

A checked practice without making a lesson. It uses the same lesson screen as [section 15](#15-running-a-lesson).

| Started from | Name | Items |
|---|---|---|
| "Practise" in quick play | "Quick practice" | The first 10 practisable items not learnt yet, from the current page on. If none are left, the first 10 on this page |
| "Improve {n}" | "Letters to improve" | The first 10 weak items |
| "Practise" in a track lesson's menu | The lesson's English name | The first 10 items of that book lesson not learnt yet, or its first 10 if all are |

Rules:

- Stored as a lesson with `quick` = its name and `chosen` = the item ids. It never shows in lists, plans or the today card.
- Its results **count** towards learnt items, weak items, streak and minutes.
- No recordings and no video are kept.
- It cannot be continued later. Closing it early loses it: "This practice is only saved once every item has been practised."
- It always uses 1 play, 2 tries, 70% and normal speed. The person's Lesson Setup is not used.
- Starting one removes older quick practices that have no attempts. The same name, items and child use the same record again, so attempts add up in it.
- A child's screen has no quick play. "Practise" in the track is the only way there.

**Acceptance check:** finish a quick practice with every item right; those items count as learnt at once and the next "Practise" offers the ones after them.

**Source:** [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `quick(_:_:)`, `QaidaProgress.next`; [QaidaHomeView.swift](../../../ios/Daura/QaidaHomeView.swift) `quickPlay`

---

## 8. Lesson setup

For parents, and for Myself. From the Qaida menu "Lesson Setup", and from a child's profile after the parent check.

| Setting | Choices | Default | Help text |
|---|---|---|---|
| Repeat | "1 time" to "3 times" | 1 | "How many times each item plays before your child recites" |
| Tries | "1 try" to "3 tries" | 2 | "After a try that is not right, it plays once more. The best try counts" |
| Score to pass | 40% to 100%, steps of 5 | 70% | |
| Speed | "Normal" 1.0, "Slower" 0.75 | Normal | |
| Record video | on, off | off | "Films your child on the front camera while they recite, to show in a corner of the shared video. The clips stay on this iPhone." |

Summary line: "Plays 1× · 2 tries · pass at 70%", then "· slower" and "· camera" when they apply.

Rules:

- A lesson has its own setup (`own` = true) or follows the defaults (`own` = false). Changing the defaults changes every lesson with `own` = false that has no attempts and no unfinished one. `own` missing is an old lesson that keeps what it has.
- In a lesson, changing any value makes the setup its own. Changing it back to match the defaults makes it follow them again.
- An unfinished lesson keeps the setup it began with.
- "Reset to Daura's Defaults" is off when nothing differs.
- Keep the score as whole percents while editing: adding 0.05 repeatedly drifts, and 70% might then fail at 70%.
- Turning on "Record video" asks for the camera **now**, with the parent present. Refused: it turns itself off, with "Daura cannot use the camera" and "Allow the camera for Daura in Settings, then turn this on again." ("Open Settings", "OK").
- Footer: "Used by every lesson, unless you give one its own setup. Lessons already practised keep the setup they had. Checking was tested on adult voices, so with a child start with 60–70% to pass."

**Android:** a settings screen with segmented buttons, a slider or stepper for the score, and switches. Store the defaults in DataStore.

**Acceptance check:** change the default to 3 tries; an untouched planned lesson shows 3, a lesson with its own setup and a practised lesson do not change.

**Source:** [QaidaPlanView.swift](../../../ios/Daura/QaidaPlanView.swift) `QaidaSetupFields`, `QaidaDefaultsView`, `QaidaSetupPanel`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaLessonSetup`, `defaults`

---

## 9. Making one lesson

Parents and Myself. Menu "Make One Lesson" or "New", "New Lesson".

1. **Who it is for:** "Myself", each child in the Qaida, or "Add Child". Choosing someone else moves From and To to that person's next lesson.
2. **"Letters and words":** "From" and "To". Each opens the pages (only pages with something to practise), then the page: "Tap a letter or word", or the button "Start of This Page" or "End of This Page". Footer: "{description} · about {n} min".
3. **"For a certain day":** off at first. Turning it on picks today; any day may be chosen.
4. **"Lesson setup":** closed, showing its summary.
5. "Make" saves it and opens the lesson. Off while the range has no items.

Rules:

- It starts at the person's position ([section 10](#10-planning-lessons-day-by-day)) and holds one day's amount.
- From and To may be given in either order. The range is every practisable item between them, both included.
- Topic = the English name of the book lesson that `from` is in. "Quiz · " goes in front for a quiz.
- The title of a lesson is the quick practice name, or the child's name, or the topic.

The editor also has "Edit Lesson" and "Edit Quiz" titles and locks the range once practised ("This cannot change once the lesson has been practised."), but no screen opens it for an existing lesson.

**Android:** full-screen dialog with a top app bar and "Save". Date with the Material date picker.

**Acceptance check:** choosing To before From gives the same lesson as the right order.

**Source:** [QaidaLessonViews.swift](../../../ios/Daura/QaidaLessonViews.swift) `QaidaLessonEditor`, `QaidaMarkChooser`, `QaidaMarkSheet`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaBook.range`

---

## 10. Planning lessons, day by day

Parents and Myself. Title "Plan for {Name}" or "Plan Lessons".

### Screen

1. **"Start from":** the person's position. "Goes on from where {Name} is. Change it to repeat something or jump ahead."
2. **"Each day":** three cards, "Easy" 5, "Steady" 10, "More" 15, each with "~{n} min" and "Suggested" on one. Then "Letters a day" or "Words a day", 2 to 30. Footer: "Suggested: Steady, age 7. A long phrase counts as three words."
3. **"Days":** "Number of lessons" 1, 3, 5, 7 or 14 (default 5); "First day", from today; "Practice days", seven circles in the order of the phone's week.
4. **"Lessons":** the result, one row per day. Row menu: "Skip This Day", or another amount from 3, 5, 8, 10, 12, 15, 20 and the current ones. A skipped day shows "Day off" and "Undo". "Choose at least one practice day." when all seven are off.
5. **"Lesson setup".**
6. Button "Assign {n} Lessons".

### Numbers

**Position** (where new lessons go on from):

- `start` = place of the track's start mark, or 0. If the mark is not practisable, the next one that is.
- `last` = the furthest end of any lesson of that person that is not quick and not a quiz, and was made at or after the start was set.
- Position = `min(max(start, last + 1), 1135)`. It does **not** look at what was passed or learnt.

**Suggested amount:**

| Case | Amount | Reason shown |
|---|---|---|
| Last 3 full attempts average under 65% | 5 | "the last lessons were hard" |
| Average 90% or more | 15 | "the last lessons went very well" |
| Otherwise, with 3 attempts | 10 | "the last lessons went well" |
| Fewer than 3, age 5 or less / 6 to 9 / 10 or more | 5 / 10 / 15 | "age {n}" |
| Fewer than 3, no age | 10 | "a good start for most" |

The three attempts are of any lesson that is not a quick practice, so quizzes count. The amount used last time (`track.amount`) is chosen at first instead of the suggestion, if there is one.

**First day:** today; tomorrow if today is already "done"; or the day after the last planned lesson, if that is later.

**Where a day's lesson ends** (`QaidaPlanner.end`), with `scrap = max(1, amount / 3)` in whole numbers. Go item by item, adding weights:

1. At the first item of a new book lesson: stop if more than `scrap` has been collected. Otherwise go on into it.
2. If the next item would pass `amount`: look at what is left of the book lesson that item is in. If that is at most `scrap`, and it is the same book lesson as the item before, take it all along. Otherwise stop.
3. A lesson always has at least one item.

**Which days** (`QaidaPlanner.days`): walk forward from the first day. A skipped day is listed as free. A day that already has a lesson, or a weekly day off, is passed over and not listed. Stop after the number of lessons, or at the end of the book.

**Assign:** makes the lessons, each with its day at **noon** local time, and remembers `amount` and `daysOff` in the track. All get the same `created` time.

### Moving the plan

| Action | Which lessons move | To |
|---|---|---|
| "Day Off Today" | All not passed with a day, late ones too | Days after today |
| "Make It a Day Off" on a later day | Those on that day or after | Days after that day |
| "Move the plan to today" | All not passed with a day | Today, then on |

New days (`QaidaPlanner.slots`): the days these lessons already have after that day (plus that day itself when moving to today), then the practice days that follow. Weekly days off are skipped only for the added days. Lessons keep their order.

Weekday numbers are 1 for Sunday to 7 for Saturday. Java's `DayOfWeek` starts with Monday = 1, so convert.

### Android

- Pure Kotlin with `java.time.LocalDate` for all of the maths. Turn into an instant at 12:00 local time only when storing.
- **Suggestion:** port these functions first, with tests against the values below.

### Acceptance checks

| Start place | Amount | Lessons, as places from–to (end not included) |
|---|---|---|
| 0 | 10 | 0–10, 10–20, 20–30, 30–40, 40–50 |
| 70 | 10 | **70–83** (takes the last 3 letters along), 83–93, 93–103 |
| 243 | 15 | 243–258, 258–273, 273–278, 278–287, 287–302 |

- Lessons on Mon, Tue, Wed; "Day Off Today" on Mon, no days off: they move to Tue, Wed, Thu.
- After a change of time zone of a few hours, lessons stay on their day.

**Source:** [QaidaPlanner.swift](../../../ios/Daura/QaidaPlanner.swift); [QaidaPlanView.swift](../../../ios/Daura/QaidaPlanView.swift) `QaidaPlanView`, `QaidaPace`, `QaidaWeekdayPicker`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `position`, `assign`, `takeOff`, `catchUp`, `noon`

---

## 11. Where the child is (start place)

Parents, and Myself. "Where Is {Name}?" or "Where Are You?" from the today card or the menu. Also in the child editor as "Today at".

1. Choose a page, then the **first letter or word not learnt yet**.
2. It is saved at once: `start` = the mark, `startSet` = now, `page` = its page. The Qaida opens at that page.
3. For a child, if the place changed, is past the beginning, and no quiz covers exactly this yet, the same sheet offers a quiz on what comes before ([section 14](#14-quiz-on-earlier-content)). Otherwise it closes. Myself is never offered one.

Effects: everything before the place counts as known (not as recited right), book lessons entirely before it show "Known before", and planning goes on from it. Lessons made earlier no longer decide the position.

**Android:** the same page picker as for lessons. The sheet cannot go back once the place is saved.

**Acceptance check:** set the start to the first item of book lesson 3: lessons 1 and 2 show "Known before", and the planner starts there.

**Source:** [QaidaPlanView.swift](../../../ios/Daura/QaidaPlanView.swift) `QaidaStartSheet`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `setStart`; [Children.swift](../../../ios/Daura/Children.swift) `ChildEditor`

---

## 12. Progress and the track

### Screens

- **Progress card:** "Lesson {n} of 27", "{n} completed", a bar of 27 parts (green done, gold current); "{n} of 1136 learnt", "days in a row", "min this week"; and the last 7 days with a tick for each day practised.
- **Track screen** ("{Name}'s Track", "My Track"): ring with completed ÷ 27; "completed", "days practised", time "in all", "started"; then all 27 lessons as a line. Opens at the current lesson when that is after 5. When all are done: "Qaida complete!", "Every lesson, from start to end."
- **Track row:** "Completed 3 Dec 2026", "Known before", "Page 7 · 12 of 126 learnt", or "Page 7". Tapping opens the page. Menu: "Open Page {n}", "Practise" (if it has items), and for a parent "Mark as Complete" or "Undo Mark as Complete".
- Footer: "A lesson is complete once 80% of it has been recited right. A few lessons have lines too long to check: mark those complete from the ••• menu."
- The home shows 5 rows: one before the current lesson, and the next ones.

### Rules

Worked out each time from all lessons **and** quick practices of that person. Attempts in which every item was skipped do not count at all.

| Value | Rule |
|---|---|
| Learnt | Recited `right` at least once, ever, or before the start place. A later miss does not undo it |
| Weak | Items whose latest result that was not `skipped` is `close` or `missed`. Latest first |
| Completed lesson | "By practice" is yes in [section 2](#the-27-book-lessons), and learnt items (those before the start included) ≥ 80% of its items. Its date is that of the attempt that got there |
| Marked by a parent | Also completed. With both, the earlier date is shown |
| Known | Every item (or every mark, if it has no items) is before the start place |
| Current lesson | The first of the 27 that is neither completed nor known |
| Streak | Days in a row with an attempt, ending today, or yesterday if there is none today |
| Minutes this week | Seconds of the last 7 days, today included, ÷ 60, rounded **up** |
| Days practised, time in all, started | Different days, sum of seconds, date of the first attempt |

A day is midnight to midnight in the phone's current time zone. An attempt belongs to the day it was **finished**, with all its seconds. An unfinished lesson counts for nothing yet.

The same letter in two places of the book is two items, each learnt on its own.

**Android:** put this in a pure Kotlin class with the lessons, track, clock and time zone given to it. **Suggestion:** save the result and update it when an attempt is added, since it reads the whole history.

**Acceptance checks**

- 66 of the 83 items of lesson 1 right: not complete. 67: complete (80% is 66.4).
- Practice yesterday and the day before, none today: streak 2. Still none at midnight: 0.
- Lesson 17 can only become complete by marking it, or by a start place after it.

**Source:** [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaProgress`, `mark(_:complete:)`; [QaidaTrackView.swift](../../../ios/Daura/QaidaTrackView.swift); [QaidaHomeView.swift](../../../ios/Daura/QaidaHomeView.swift) `QaidaProgressCard`

---

## 13. Quizzes

Made by a parent (or for Myself): menu "New Quiz". Answered in the lesson screen.

### Making one

Same editor as a lesson, title "New Quiz", with "Due date" and these in place of the setup:

| Field | Choices | Default |
|---|---|---|
| "Ask at least" | 1 to the number of items in the range | 10, or fewer if the range is smaller |
| "Passing marks" | 40% to 100%, steps of 5 | 70% |
| "Allowed retries" | 1, 2, 3 | 2 |
| "Require camera" | on, off | **on** |

- Range at first: from the start place to the item before the position. If that is empty, the whole book lesson they are in.
- Footer: "Letters and words are picked at random from the range and asked once each, without the teacher reciting first."
- "Make" asks for the camera permission if the camera is required.

### Rules

- Items: shuffle the range, take `ask`. New ones each time it is started afresh. The order asked is the shuffled order. "At least" is only wording: exactly `ask` are asked.
- One try per item, no teacher's voice, even after a wrong answer.
- Turns: `1 + retries` full attempts in all. Left = 0 once passed. "The best one counts."
- A quiz is not part of the plan: it is not on the today card, not in "Coming up", and does not move the position. It can be taken before or after its due date.
- No "Practise the Missed Ones" and no "Work on next" on its screen.
- An unfinished quiz can be continued for 7 days with the same items, and does not use a turn until it is finished.

Texts: "Start Quiz", "Take the Quiz Again", "It can be taken 3 times in all.", "2 retries left.", "Passed. The quiz is over.", "Not passed, and no retries are left."; at the end "Quiz passed. Masha'Allah!" or "Not passed yet. 1 retry left."

Summary: "Asks 10 at random · pass at 70% · 2 retries · camera".

**Android:** the same screens. Download the audio of every book lesson in the range **before** the quiz begins. iOS does not, which is a fault (see [open points](#21-open-points)).

**Acceptance checks**

- 2 retries: after three failed quizzes the button is off. After a pass it is off at once.
- With the camera required and refused, the quiz does not start.
- A quiz on audio never played on this phone still scores right answers as right.

**Source:** [QaidaLessonViews.swift](../../../ios/Daura/QaidaLessonViews.swift) `quiz(for:)`, `quizFields`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaQuiz`, `quizLeft`, `quizItems`

---

## 14. Quiz on earlier content

Offered to a parent right after setting a child's place, in the start sheet or when adding or editing a child. A child with several tracks sees one part per track; Nazra and Hifz are described in their own document.

- "Check what {Name} already knows". "{Name} does not start at the beginning. A quiz picks at random from everything before, back to the start."
- One section per track with a switch (on), "Pages 1–6" or "Page 1", the amount ("83 letters · 40 words"), and "Ask at least": 1 to the smaller of 50 and the count, default the smaller of 10 and the count.
- Shared by all: "Passing marks" 70%, "Allowed retries" 2, "Require camera" on, "Due date" off (from today on).
- "Not Now", or "Make Quiz" ("Make 2 Quizzes"). There is no way back: the place is already saved.

Rules:

- Range: item 0 to the item before the place. Nothing is offered at the very beginning.
- Not offered when the child has any quiz with exactly this `from` and `to`, passed or not.
- When editing a child, only a changed place counts. For an existing child who had no place, choosing the first item does not count as a change.
- The quiz is stored with `own` = true, `tries` 1, `repeats` 1. The camera permission is asked for at once if needed.

**Acceptance check:** setting the same place twice offers the quiz only the first time, if it was made.

**Source:** [EarlierQuiz.swift](../../../ios/Daura/EarlierQuiz.swift) `EarlierContent.qaida`, `EarlierQuizOffer`; [Children.swift](../../../ios/Daura/Children.swift) `offerQuizzes`

---

## 15. Running a lesson

Full screen, for lessons, rounds of missed ones, quizzes and quick practices. The screen stays on. Swiping it away is not possible.

### Screen

- Progress bar, "3 of 10", then "Missed ones" or "Quiz" when it applies, and "Try 1 of 2" while running if there is more than one try.
- White card with the item. Its border is green while listening, gold while playing or checking, and the result's colour after.
- Status picture and words, then errors or "Loading audio…".
- Buttons: "Skip this item" (only while playing or listening) and start, pause or resume.
- Top: "Close", or "Done" at the end.

| Moment | Words |
|---|---|
| Ready | "Press Start. Listen, then recite."; quiz "Press Start, then recite each one."; continued "Press Start to go on."; no items "Nothing to practise" |
| Playing | "Listen…" |
| Listening | "Now you try"; quiz "Recite it" |
| Checking | "Checking…" |
| Right | "Well done" |
| Close | "Nearly! Listen once more"; no tries left "Nearly!" |
| Missed | "Listen again, then try"; no tries left "Let's go on, and come back to it later" |
| Nothing heard | "I didn't hear anything. Listen, then try"; no tries left "Let's go on" |
| Paused | "Paused" |

### One item

1. Play it `repeats` times, 0.6 s between plays. A quiz does not play it. Playing stops at the voice end.
2. Start the camera clip if filming, and listen at once.
3. Check the try, and show the result for **0.9 s** if right, else **1.4 s**.
4. If it is not right and tries are left: play it **once** and listen again.
5. Silence uses up a try. The count of tries stored (`tries`) counts only those that were heard.
6. Keep the best try. Of two equally good ones, the later. Order: right, close, missed, skipped.
7. "Skip" ends the item. An earlier try of this item still counts; otherwise it is `skipped`.
8. Save the sound (and clip) of the best try, unless it is `skipped` or a quick practice.

### State machine

```mermaid
stateDiagram-v2
    [*] --> ready
    ready --> playing: Start, lesson
    ready --> listening: Start, quiz
    ready --> paused: app not active, or a permission is refused
    playing --> playing: next repeat, after 0.6 s
    playing --> listening: played the last time
    playing --> paused: sound failed
    listening --> checking: voice ended
    listening --> verdict: silence, result skipped
    listening --> paused: microphone failed
    checking --> verdict: judged
    verdict --> playing: not right, tries left
    verdict --> playing: next item, lesson
    verdict --> listening: next item, quiz
    verdict --> finished: last item
    playing --> finished: Skip on the last item
    listening --> finished: Skip on the last item
    paused --> playing: Resume, lesson
    paused --> listening: Resume, quiz
    finished --> [*]
```

"Skip" while playing or listening goes straight to the next item, without a verdict. Pause, a call or leaving the app goes to `paused` from every running state.

### Pausing and stopping

- **Pause** stops the microphone, sound and camera. **Resume starts the current item again from its first play and first try.** Tries already made at that item are lost, good ones too.
- It pauses by itself when the app is not in front, on a phone call or assistant, and when headphones are unplugged. It never resumes by itself.
- Seconds count only while running.
- **After every item except the last**, the attempt so far is saved in the lesson as `started`. A crash loses at most one item. The last item makes it an attempt.
- **Close** with nothing new done since opening: closes at once. Otherwise it pauses and asks "Stop the lesson?":
  - "Continue Later" (not for a quick practice). "{n} of {m} done. Continue from here within 7 days."
  - "Stop Without Saving": also removes what was done in earlier sittings
  - "Keep Practising": stays paused
- An unfinished lesson can be continued for **7 days from the last item done**. After that it is hidden, and removed with its recordings the next time the app starts.
- Only one unfinished attempt per lesson. Finishing any attempt of the lesson, or starting another and doing one item, removes the older one.

### First use, permissions, errors

1. No speech checker: the download page ([section 6](#speech-checker-download)) in place of the lesson.
2. Microphone asked at the first Start. Refused: "Allow the microphone in Settings to practise a lesson.", paused.
3. The lesson's audio downloads at the first play. Offline: the message from [section 2](#downloading-the-audio), paused; Resume tries again.
4. Camera: see [section 16](#16-filming-with-the-camera).

### End

- Passed: stars and "Lesson passed!" ("Well done!" for a quick practice).
- The result card ([section 17](#17-lesson-screen-attempts-and-scoring)).
- "Practise the Missed Ones ({n})", which starts a new round in the same screen.
- "Done".

### Android

- A `ViewModel` with one `StateFlow<RunnerState>`, and the lesson as one coroutine. Cancel it to pause. Put the steps in a plain Kotlin class with the player, listener, checker, camera and clock passed in, so tests can run it without a phone.
- Save each item in one Room transaction. Rotation must not restart anything.
- Pause on `ON_STOP`, on audio focus loss and on `ACTION_AUDIO_BECOMING_NOISY`. Android stops microphone and camera in the background anyway. **Do not copy** pausing whenever the app is only "not active": opening the notification shade need not stop a lesson.
- System back does the same as "Close", with the question. This means no predictive back preview while there is something to lose.
- `FLAG_KEEP_SCREEN_ON` while the screen is open.
- Haptics: a light tick on a new item, stronger on right. Respect "Remove animations".

### Acceptance checks

- Kill the app on item 4 of 10: the lesson shows "3 of 10 done" and continues at item 4.
- A call during listening pauses; Resume plays the item again.
- Tries 2, first close, then missed: the item is stored as `close`, `tries` 2, with the first recording.
- "Stop Without Saving" after continuing removes the earlier part and its files.

**Source:** [QaidaLessonRunner.swift](../../../ios/Daura/QaidaLessonRunner.swift); [QaidaLessonViews.swift](../../../ios/Daura/QaidaLessonViews.swift) `QaidaPracticeView`; [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaUnfinished`, `keep`, `add`, `discard`

---

## 16. Filming with the camera

Only for a lesson with "Record video", or a quiz with "Require camera". Never for a quick practice.

| | Lesson, "Record video" | Quiz, "Require camera" |
|---|---|---|
| When asked | When a parent turns it on | When the quiz is made, and again at Start if not decided |
| Not allowed at Start | Goes on without filming | Does not start: "This quiz has to be filmed. Allow the camera for Daura in Settings, then start again." |
| No front camera | Goes on | "This quiz has to be filmed, and there is no front camera here." |
| Turn off during it | "Turn the camera off" on the preview, for this sitting. Earlier clips stay | Not possible |

- The preview is a small square on the item card: "Camera", or "REC" with a red dot and border while listening.
- Only the tries are filmed, not the teacher. One clip per try; only the best try's clip is kept, and only with its sound.
- Clip: MP4, H.264, 480 × 480, cut to a square, 15 frames a second, 500 kbit/s, a key frame each second, **mirrored** as in the preview, **no sound**.
- `clipStart` = where in the clip the kept sound begins, in seconds: `max(0, voice start + quiet trimmed off the front - time of the clip's first picture)`. All on one clock.
- Clips stay on the device and out of backups. They leave it in a shared video, or as small copies if a parent turned on video sync (240 × 240, HEVC, 70 kbit/s, over Wi-Fi; see the family document).

### Android

- CameraX, front camera, no audio. `CAMERA` permission, asked at the same moments as iOS.
- **Suggestion:** record with `VideoCapture` without audio, or `ImageAnalysis` with `MediaCodec` if start-up is too slow. Take the first frame's sensor time and `AudioRecord.getTimestamp`, both with the boot-time clock. Check whether the camera reports `SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME`; if not, measure the difference.
- Write the mirrored picture into the file, so iOS shows it the same way.
- Synced clips from iOS are HEVC. The target phones play it.

### Acceptance checks

- Clap on camera at the start of a try: picture and sound match within 100 ms in review and in the shared video, on both chips.
- Refusing the camera for a lesson still lets the lesson run.

**Source:** [QaidaCamera.swift](../../../ios/Daura/QaidaCamera.swift); [QaidaLessonRunner.swift](../../../ios/Daura/QaidaLessonRunner.swift) `cameraRequired`, `turnCameraOff`; [FamilyClip.swift](../../../ios/Daura/FamilyClip.swift)

---

## 17. Lesson screen, attempts and scoring

### Scoring

| Rule | Value |
|---|---|
| Item points | right 1, close ½, missed 0, skipped 0 |
| Score | Sum of points ÷ number of items |
| Passed | score ≥ minimum − 0.0001 |
| Shown percent | Rounded to a whole number |
| Stars | Three stars filled to `score × 3`, with part stars: 90% fills two and most of the third. Shown only when passed |
| Score colour | 90% or more green, 60% or more gold-brown, below that red |
| Best of a lesson | The highest score over its attempts, each completed as below |

**Practising the missed ones** (`kind` = `missed`) completes the full attempt before it. The combined result starts with all items of that full attempt. For each later round, an item takes the new result if it is better, or if it is equally good and either the new one has a recording or the old one has none. Seconds add up. Items keep a note of which attempt they came from. Everywhere a round is shown, it is this combined result that is shown and that decides passing.

**Missed list:** the latest result of each item since, and including, the last full attempt; all that are not `right`, in lesson order. Skipped items are included.

**"Work on next":** items with an average under 0.999 over **every** attempt (skipped counts as 0), lowest first, at most 8.

**Status:** passed, "Passed". No attempts and nothing unfinished, "To do". Otherwise "In progress".

### Lesson screen

1. Status and day, stars, topic, range, setup summary, "Best 85%".
2. If passed and recordings are kept: "Review the Recitation" (the best attempt; the latest of equals).
3. Main button: "Start Lesson", "Practise Again" or "Continue · 4 of 10 done".
4. If unfinished: "Lesson not finished. Kept until Tuesday 29 Dec." and "Start Again". That asks "Start the lesson again?", "What is done so far is removed, with its recordings."
5. "Practise the Missed Ones ({n})", unless a round of them is unfinished.
6. "Work on next".
7. With exactly one attempt, its result is here. Otherwise "History", newest first: "Attempt 2" or "Attempt 2 + missed ones", score, time, length, and a strip of coloured dots. Empty: "Every attempt is kept here, with its score and how each item went."
8. "Recordings": the size, and "Delete All Recordings". Asks "Delete all recordings of this lesson?", "The scores and history stay." An unfinished lesson is removed with them. Hidden when there is exactly one attempt and nothing unfinished.

Missing lesson: "Lesson deleted".

### Attempt

- Ring with the score, "Passed" or "Not yet", "Minimum 70% · 3 min 20 s", counts per result, and "Missed ones this time: 60%" for a round.
- "Every item": a tile for each, from the right. Tap to hear the child's best try. "Tap an item to hear your child's best try." or "No recordings are kept for this attempt."
- "Review the Recitation", sharing ([section 19](#19-sharing-report-sound-video)), comments from the family (see the family document).
- "Delete Attempt" (parent): "Delete this attempt?". Deleting a full attempt deletes the rounds after it, and an unfinished round if it was the last full one. Deleting a round keeps the full attempt. Shared files made earlier are cleared.

Lengths of time: "45 s", "3 min", "3 min 20 s".

### Recordings kept

- One WAV per item: 16 kHz, mono, 16-bit, with a 44-byte header. Name `000.wav`: the item's place in the attempt, three digits. The clip is `000.mp4`.
- Quiet at both ends is cut, keeping 0.2 s: 20 ms pieces louder than 0.02 (RMS) count as voice. Sounds of 800 samples or fewer are not saved.

### Android

- Colour is never the only sign: use an icon or label with each result.
- **Suggestion:** a restrained celebration on a pass, as in the plan.

### Acceptance checks

- 10 items: 6 right, 2 close, 2 missed is 70% and passes at 70%.
- Full attempt 60%, then a round with all missed ones right: the lesson shows 100%, "Attempt 1 + missed ones", passed, and sound for every item.
- A child's device cannot delete an attempt.

**Source:** [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) `QaidaLessonPlan`, `QaidaAttempt`, `QaidaItemResult`, `deleteAttempt`, `QaidaWave`; [QaidaLessonViews.swift](../../../ios/Daura/QaidaLessonViews.swift) `QaidaLessonDetailView`, `QaidaAttemptSummary`; [QaidaLessonReport.swift](../../../ios/Daura/QaidaLessonReport.swift) `QaidaLessonReport`, `QaidaStars`, `QaidaItemTile`; [PracticeReport.swift](../../../ios/Daura/PracticeReport.swift) `PracticeSummaryCard.color`

---

## 18. Review

Full screen, for anyone who can open an attempt with recordings.

1. "Preparing…", then it plays by itself. The screen stays on.
2. The child's best tries only, one after another, 0.7 s apart, made equally loud (up to 8× louder, to a peak of 0.9).
3. The current item is large, with "Reciting…" while heard, then its result. "2 of 9" above.
4. If any item was filmed, the clip plays beside it, in step with the sound. Without a clip for this item: a crossed-out camera.
5. All items below; each takes its colour when it has been heard. Tap one to go to it.
6. Slider, "0:12" and "1:05", back 5 s, play or pause, forward 5 s. Play at the end starts again.
7. "{n} of {m} items have a recording." when some are missing. Nothing to play: "No recording", "Nothing was kept of this attempt to play back."

The clip follows the sound. It is moved when more than 0.3 s off while playing, or 0.05 s while paused.

**Android:** ExoPlayer for the sound, a second muted one for the clip, corrected in the same way. Keep the current clip and prepare the next.

**Acceptance check:** jumping to the last item shows its clip at the right moment, and all earlier tiles in colour.

**Source:** [LessonReview.swift](../../../ios/Daura/LessonReview.swift) `QaidaReviewView`, `ReviewPlayer`, `ReviewScreen`, `ReviewClip`

---

## 19. Sharing: report, sound, video

Three closed groups on an attempt. Sound and video only show when at least one recording file is on the device. The words change to "Your voice" and "Teacher, then you" for Myself.

| Group | Choice | Result |
|---|---|---|
| "Share the report" | "Picture" | One PNG, as long as needed |
| | "PDF" | A4 pages (595 × 842 points, margin 36) |
| "Share the recording" | "Child's voice" | M4A, best tries in order, 0.7 s apart |
| | "Teacher, then child" | M4A, each item twice: teacher, 0.5 s, child, 1.2 s |
| "Share the video" | "Child's voice" | MP4 |
| | "Teacher, then child" | MP4. Switch "Show my child" (on) when a clip is on the device |

While making: "Getting it ready…", "Making the video… 40%". The app must stay open. Failure: "Could not prepare it", "Please try again, and keep the app open. The teacher's voice may need the internet the first time."

File name: `Qaida – {lesson name} – {date}`, `/` changed to `-`, then ` – with teacher` and ` – on camera` as they apply.

**Report:** name, range, date; score ring, "Passed" or "Not passed yet", attempt, setup; counts; "Work on next"; every item as a coloured tile from the right; a legend at the foot, with page numbers when more than one.

**Video:** 720 × 1280, 15 frames a second, H.264 at 900 kbit/s, a key frame every 2 s, AAC sound, light colours always.

1. Cover, 2 s: "Noorani Qaida", name or "My recitation", topic, range.
2. One slide per recitation: "3 of 10" with a bar, the item, "Teacher" or the child's first name, a sound wave of 40 bars that fills as it plays, the result (child only), and the items recited so far collecting below (last 48). The child in the bottom left corner, 118 × 118 of a 360 × 640 canvas. While the teacher recites, the child is a still picture.
3. The report: 7 s for the first slide, 5 s for each further one.

### Android

- `FileProvider` and the system share sheet (`ACTION_SEND`). Clean old files from the cache folder.
- Report: draw to a `PdfDocument` and a bitmap. Keep the picture under about 15,000 pixels high, as iOS does.
- Video: `MediaCodec` with an input `Surface` and `MediaMuxer`, or Media3 Transformer. **Suggestion:** run it in a foreground service or long-running WorkManager job with a notification, so the app need not stay open.

### Acceptance checks

- Sound and picture stay together to the end of a 30-item video.
- WhatsApp shows the picture and plays the video.
- Items without a recording are left out of sound and video, but are in the report.

**Source:** [QaidaLessonReport.swift](../../../ios/Daura/QaidaLessonReport.swift) `QaidaLessonExporter`; [QaidaLessonVideo.swift](../../../ios/Daura/QaidaLessonVideo.swift); [PracticeReport.swift](../../../ios/Daura/PracticeReport.swift) `ReportExporter`; [QaidaLessonViews.swift](../../../ios/Daura/QaidaLessonViews.swift) `shareOptions`

---

## 20. Stored data

### Files on iOS (Application Support)

| File | Holds |
|---|---|
| `QaidaLessons/lessons.json` | Array of `QaidaLessonPlan`, attempts inside. Quick practices and quizzes too |
| `QaidaLessons/tracks.json` | Object: child id (upper-case UUID) or `none` for Myself → `QaidaTrack` |
| `QaidaLessons/Recordings/{attempt id, upper case}/000.wav`, `000.mp4` | Best tries. Out of backups |
| `QaidaAudio/{video}.m4a` | Teacher's audio. Out of backups |

Dates in these files are ISO 8601 in UTC, whole seconds: `2026-12-22T12:00:00Z`.

### Settings on iOS

| Key | Type | Holds |
|---|---|---|
| `qaida-page` | Int | Page open now. 0 is the cover |
| `qaida-started` | Bool | Whether the Qaida was ever opened |
| `qaida-setup` | JSON | Default `QaidaLessonSetup` |
| `child` | String | Selected child's id, or empty |
| the six playback keys | | See [section 4](#playback-sheet) |

### Models

"Needed" means iOS **fails to read the record without it**, even though the code gives it a default. Optional fields are left out when empty, not written as `null`.

**`QaidaLessonPlan`** (synced)

| Field | Type | Needed | Default for a new one | Notes |
|---|---|---|---|---|
| `id` | UUID | yes | new | |
| `created` | Date | yes | now | |
| `child` | String | yes | `""` | Name, kept for reading later |
| `childID` | UUID | | | Capital `ID`. Missing = Myself |
| `from`, `to` | String | yes | | Mark ids |
| `repeats` | Int | yes | 1 | 1 to 3 |
| `tries` | Int | yes | 2 | 1 to 3 |
| `minimum` | Double | yes | 0.7 | 0 to 1 |
| `speed` | String | yes | `normal` | `normal`, `slower` |
| `camera` | Bool | | | Missing = off |
| `attempts` | [QaidaAttempt] | yes | `[]` | Always `[]` when synced |
| `started` | QaidaUnfinished | | | Never synced |
| `quick` | String | | | Name of a quick practice |
| `chosen` | [String] | | | Its mark ids |
| `due` | Date | | | Noon, local time |
| `own` | Bool | | | true, false, or missing (old lesson: keeps its own) |
| `quiz` | QaidaQuiz | | | Present = a quiz |

**`QaidaQuiz`:** `ask` Int (10), `retries` Int (2), `camera` Bool (true). All needed.

**`QaidaAttempt`** (synced): `id` UUID, `date` Date (when finished), `kind` String (`full`, `missed`), `seconds` Double, `items` [QaidaItemOutcome]. All needed.

**`QaidaItemOutcome`**

| Field | Type | Needed | Notes |
|---|---|---|---|
| `mark` | String | yes | Mark id |
| `result` | String | yes | `right`, `close`, `missed`, `skipped` |
| `tries` | Int | yes | Tries that were heard |
| `recording` | String | | File name, `003.wav` |
| `attempt` | UUID | | Only in combined results. Not stored |
| `clip` | String | | `003.mp4` |
| `clipStart` | Double | | Seconds |

**`QaidaUnfinished`** (this device only): `id` UUID (the attempt it becomes), `kind`, `date` Date, `seconds` Double, `marks` [String], `items` [QaidaItemOutcome], `setup` QaidaLessonSetup. Open while there is at least one item, fewer than all, under 7 days old, and every mark still exists.

**`QaidaLessonSetup`:** `repeats`, `tries`, `minimum`, `speed`, `camera` (optional), as above.

**`QaidaTrack`** (synced)

| Field | Type | Needed | Notes |
|---|---|---|---|
| `page` | Int | | |
| `marked` | Object | yes | Book lesson number **as text** → Date: `{"17": "2026-12-22T09:00:00Z"}` |
| `start` | String | | Mark id |
| `startSet` | Date | | |
| `amount` | Int | | Last daily amount |
| `daysOff` | [Int] | | 1 = Sunday. In any order |

### What sync needs

The envelope belongs to the family document. For the Qaida:

- **Lesson:** kind `qaida`, `plan` = the lesson with `attempts: []` and without `started`, plus `childId`, `due` and `quick`. Lessons of Myself are never sent. A quick practice is sent only once it has an attempt.
- **Attempt:** written once and never changed. `result` = the attempt **as practised**. `score` and `passed` use the **combined** result; `right`, `total` and `missed` (mark ids not right) use this attempt alone. `day` = the child's local date.
- **Track:** id `{child id}:qaida`. A child's device may change only `page`. Arriving fields are laid over the local ones, so leaving a field out does not clear it.
- **Ids:** lower case in the envelope, upper case inside iOS documents. Compare ids without regard to case, and use lower case in the envelope.
- **Taking in a lesson:** keep the local attempts and unfinished one, replace the rest. Attempts are added once and sorted by date.
- Deleting recordings on one device does not change the attempt on others.

### Android

- Room tables for lessons, attempts, outcomes and tracks, with JSON only at the sync edge. Keep unknown fields from the server and send them back, so an older Android app does not erase what a newer iOS app wrote.
- Set `encodeDefaults = true` and `explicitNulls = false` in `kotlinx.serialization`. Otherwise needed fields at their default are left out, and iOS drops the whole record.
- Recordings and audio in `noBackupFilesDir`.
- **Do not copy:** iOS reads `lessons.json` as a whole. One record it cannot read makes the list empty, and the next save writes over the file. On Android a bad record must never harm the others.

### Acceptance checks

- A lesson, a quiz, a quick practice, an attempt with clips, and a track, each saved from real iOS data, are read and written back on Android with no field lost.
- A lesson made on Android with all defaults is read by iOS.

**Source:** [QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift); [FamilyStores.swift](../../../ios/Daura/FamilyStores.swift) `records`, `apply`; [FamilyAPI.swift](../../../ios/Daura/FamilyAPI.swift) `JSONValue`, `FamilyJSON`

---

## 21. Open points

### Look like faults in iOS: do not copy, and decide what is right

1. **A quiz can score right answers as 0.** A quiz never plays the teacher, so it never downloads the lesson's audio. The checker needs that audio, gives no answer without it, and the item is stored as `skipped`. A new child's first quiz on earlier content is the likely case.
2. **"Could not be checked" is stored as `skipped`.** The code comment says it is not the child's mistake, yet it scores 0, and the screen says "I didn't hear anything".
3. **A quiz for Myself with a due date disappears.** It opens once after it is made, then no list shows it: "My lessons" leaves out own items with a day, and "Coming up" leaves out quizzes.
4. **Passed lessons of Myself cannot be opened again**, except from "Done for today!" on the same day. The code says Myself keeps no history on purpose; confirm this for someone learning alone.
5. **Decided: [A8](README.md#7-agreed-android-rules).** **A lesson that was practised cannot be deleted, and none can be edited.** The code expects both on the lesson screen, but no button is there. Decide whether Android adds "Edit" and "Delete".
6. **Pausing loses the current item's tries**, good ones too, and gives all tries back.
7. **Recite along also listens after titles and explanations** (`recite: false`), such as "Opening dua". Those over 30 s always get "Good".

### Rules to confirm

8. Quick practices ignore the person's Lesson Setup and always use the built-in values. Intended?
9. **Decided: [A7](README.md#7-agreed-android-rules).** "Stop Without Saving" and "Start Again" do not use up a quiz turn and pick new items, so a child can start over until the items are easy. Deleting a failed attempt also gives a turn back.
10. **Decided: [A6](README.md#7-agreed-android-rules).** A child view can delete all recordings and discard an unfinished lesson. Should only a parent?
11. **Decided: round down for display.** A score such as 69.6% shows as "70%" and "Not yet" at a minimum of 70%.
12. Practising an old planned lesson again on a day with nothing due shows "Done for today!".
13. A lesson spread over several days counts all its minutes, and its streak day, on the day it is finished.
14. An attempt received without its sound files still says "Tap an item to hear your child's best try", and "Review the Recitation" then shows "No recording".
15. "Ask at least" asks exactly that many.

### Documents that no longer match the code

16. [ios/README.md](../../../ios/README.md) says the Qaida voices come with the app (they are downloaded), speaks of a "checklist button" (it is now a menu), and of 1–3 stars (they fill in parts).

### New work for Android

17. Pinch to zoom on a page is in the plan but not on iOS. With zoom, decide how it goes together with page turns.
18. The CC BY-SA 4.0 licence of the pages (original by Qamar Apps, as credited in the iOS settings) applies to Android too. Ship the credit and check the terms before release.
19. No child's voice was tested in the checker's own measurements. Test children's voices before fixing the default pass score.
