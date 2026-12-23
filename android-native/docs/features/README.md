# Daura features and workflows

What the iPhone app does, written down so that the Android app can do the same with standard Android screens.
Start here, then open the document for the part you are building. The order of work is in the [plan](../../PLAN.md).

| Document | Covers |
|---|---|
| [01 Shell, Today, prayer, settings](01-shell-today-prayer-settings.md) | Navigation, theme, Today, prayer times, reminders, tracker, Qibla, duas, Learn Salah, settings, widgets |
| [02 Qur'an reading and audio](02-quran-reading-audio.md) | Surah list, flowing reader, three mushafs, search, reciters, translations, downloads |
| [03 Noorani Qaida](03-noorani-qaida.md) | Pages, audio, checking a try, lessons, plans, quizzes, reports, videos |
| [04 Nazra and Hifz](04-nazra-hifz.md) | Practice, lessons, plans, quizzes, reviews, reports, tajweed settings |
| [05 Recitation engine](05-recitation-engine.md) | Sound input, model, following, judging, limits, tests to port |
| [06 Children, profiles, family](06-children-profiles-family.md) | Children, shared device, lock, sign-in, pairing, sync, service contract |
| [07 Learn Arabic](07-learn-arabic.md) | The four-book course: lessons, sound, practice, quizzes, word cards, progress |

**How to read them.** iOS facts come from the code. Anything marked as an Android suggestion is advice and can change.
The [agreed Android rules](#7-agreed-android-rules) come before both.
Every feature has acceptance checks, and every document ends with open points.

**Which iOS version.** Version 1.1.3 (build 9), commit `982cd41` of 23 December 2026. When iOS changes after that, update these
documents with it.

## 1. The app in one page

- **On a shared device** the app starts in Myself, or on the profile screen when the lock is on.
- **Five tabs:** Today, Qur'an, Learn, Ask AI, Settings. Prayer times open from Today.
- **Three ways to learn:** Noorani Qaida (letters), Nazra (reading aloud), Hifz (from memory). All three share the same
  idea: listen, recite, get checked on the device, see a score, repeat what was missed.
- **Works without an account.** Reading, prayer and practice need no sign-in. A family account only connects devices.
- **Voices stay on the device,** unless a parent turns on recording sync.
- **Works offline** once audio, page fonts and the speech model have been downloaded.

### Who is using it

| Person | How they get there | What differs |
|---|---|---|
| One person | The default | Sees everything |
| Myself (parent) | Chosen on the profile screen of a shared device | Sees everything, plans lessons |
| Child's profile | Chosen on the profile screen | Opens on Learn, sees only the places a parent chose, cannot plan |
| Child's own device | Connected with a parent's code | The same child view, for that child only |
| Signed-in parent | Signs in under Account Setup | Can connect devices, see results, comment |

The full permission table is in [06, section 1](06-children-profiles-family.md#1-words-roles-and-permissions).

## 2. Main workflows, end to end

**A new user**
1. Opens on Today. There is no welcome screen or sign-in.
2. iOS asks for location at once. On Android, ask from a button on the prayer card instead.
3. Reads or listens. Audio, fonts and translations download when first needed.
4. The first practice offers the speech model download, then asks for the microphone.

**A parent sets up a child on one device**
1. Settings → Account Setup: add a child, and choose Qaida, Nazra, Hifz and the place reached in each.
2. The app may offer a quiz on earlier content.
3. The parent plans daily lessons: amount a day, days off, repeats, tries, passing score.
4. The parent turns on sharing, and optionally the lock.
5. The child picks their name and starts today's lesson.

**A child does a Qaida lesson**
1. The teacher plays the letter; the child repeats it.
2. The try is checked: right, close or missed. Another try follows if any are left.
3. The next item follows until the end. Closing early keeps the lesson for 7 days.
4. Score, stars, and "practise the missed ones".

**A child does a Nazra or Hifz lesson**
1. Nazra: the reciter reads an ayah and the child repeats it. Hifz: the words are covered and appear as they are recited.
2. Words take their colour as the voice reaches them.
3. The result is saved, with a report to share and a review with sound.

**A family on several devices**
1. The parent signs in and accepts the consent text.
2. "Their Own Device" shows a QR code and a short code, valid once for 10 minutes.
3. The child's device scans or types it. No email or password.
4. Lessons go to the child's device. Results come back, with an alert to the parent.
5. Everything is saved on the device first and sent when online.

## 3. Same feature, Android manners

| iOS | Android |
|---|---|
| Tab bar, large titles | Material navigation bar and top app bar |
| Sheets with Done and Cancel | Modal bottom sheet for choices, full screen for forms; the Back gesture always works |
| Inset grouped lists | Material list items and cards |
| Swipe actions, context menus | Overflow or long-press menus |
| Share sheet | System share sheet with `FileProvider` |
| Face ID, Touch ID, passcode | `BiometricPrompt` with the device's screen lock as fallback |
| Sign in with Apple | Google through Credential Manager, or an emailed code |
| Lock-screen player | `MediaSessionService` and the media notification |
| WidgetKit | Glance |
| Apple push | Firebase Cloud Messaging |
| Apple's Arabic fonts | Bundled fonts only |

## 4. Rules that must be exact

These decide whether the two apps agree. Give each one a test with real data from iOS.

| Rule | Where |
|---|---|
| Qaida item ids are text made from a decimal number, such as `1-30.45-ا`. Write them exactly as iOS does | [03](03-noorani-qaida.md#20-stored-data) |
| Always write every required field, also empty lists and defaults. iOS silently drops a record without them. In Kotlin set `encodeDefaults = true` | [06](06-children-profiles-family.md#12-sync) |
| Sync reads **every** child on the device, not only the visible one. A missing child counts as deleted for the whole family | [06](06-children-profiles-family.md#12-sync) |
| Results are filed by the Gregorian day, whatever calendar the phone uses | [06](06-children-profiles-family.md#19-open-points) |
| Word numbers include the ayah-end signs; bookmarks store a verse index from 0 | [02](02-quran-reading-audio.md#1-shared-data-words-ayat-and-pages) |
| Prayer times are cut to the minute, and the tracker's day turns over at Fajr | [01](01-shell-today-prayer-settings.md#5-prayer-time-calculation) |
| The engine's limits, and how equal edit distances are settled, stay as they are. They were measured together | [05](05-recitation-engine.md#10-the-follower-algorithm) |

## 5. Feature checklist

A feature is done when its acceptance checks pass on the target phones.

### Phase 1: Foundation
- [ ] Shell, tabs and links into the app ([01.1](01-shell-today-prayer-settings.md#1-app-shell-and-navigation))
- [ ] Colours, shared parts and Arabic type ([01.2](01-shell-today-prayer-settings.md#2-look-colours-type-shared-parts), [02.5](02-quran-reading-audio.md#5-arabic-fonts))
- [ ] Shared word, ayah and page data ([02.1](02-quran-reading-audio.md#1-shared-data-words-ayat-and-pages))
- [ ] Downloads ([01.17](01-shell-today-prayer-settings.md#17-downloads-helper))
- [ ] Settings screen and appearance ([01.15](01-shell-today-prayer-settings.md#15-settings))

### Phase 2: Qur'an and prayer
- [ ] Surah list and search ([02.2](02-quran-reading-audio.md#2-quran-tab-and-surah-list), [02.7](02-quran-reading-audio.md#7-search))
- [ ] Flowing reader ([02.3](02-quran-reading-audio.md#3-flowing-reader))
- [ ] Mushaf reader, three kinds ([02.4](02-quran-reading-audio.md#4-mushaf-reader))
- [ ] Index, bookmarks and resume ([02.6](02-quran-reading-audio.md#6-index-bookmarks-and-resume))
- [ ] Reciters, playback and word highlighting ([02.8](02-quran-reading-audio.md#8-reciters), [02.9](02-quran-reading-audio.md#9-playback-and-word-highlighting))
- [ ] Written and spoken translations ([02.10](02-quran-reading-audio.md#10-written-translations), [02.11](02-quran-reading-audio.md#11-spoken-translations))
- [ ] Offline recitations ([02.12](02-quran-reading-audio.md#12-offline-recitations))
- [ ] Today and the next prayer card ([01.3](01-shell-today-prayer-settings.md#3-today), [01.4](01-shell-today-prayer-settings.md#4-next-prayer-card))
- [ ] Prayer times, location and the prayer screen ([01.5](01-shell-today-prayer-settings.md#5-prayer-time-calculation), [01.6](01-shell-today-prayer-settings.md#6-location), [01.7](01-shell-today-prayer-settings.md#7-prayer-times))
- [ ] Data kept per person, ready for profiles ([rule A1](#quran-prayer-and-today))
- [ ] Reminders, tracker and streak ([01.8](01-shell-today-prayer-settings.md#8-prayer-reminders), [01.9](01-shell-today-prayer-settings.md#9-prayer-tracker-and-streak))
- [ ] Qibla, duas and Learn Salah ([01.10](01-shell-today-prayer-settings.md#10-qibla), [01.12](01-shell-today-prayer-settings.md#12-duas), [01.13](01-shell-today-prayer-settings.md#13-learn-salah-text-book))
- [ ] Supporting Language ([01.12](01-shell-today-prayer-settings.md#12-duas))
- [ ] Ask AI ([01.18](01-shell-today-prayer-settings.md#18-ask-ai))

### Phase 3: Noorani Qaida
- [ ] Children on this device: add, edit, remove, choose ([06.2](06-children-profiles-family.md#2-children))
- [ ] Learn hub ([01.11](01-shell-today-prayer-settings.md#11-learn-hub))
- [ ] Pages, audio and page playback ([03.2](03-noorani-qaida.md#2-the-book-pages-marks-audio), [03.4](03-noorani-qaida.md#4-reading-and-playing-a-page))
- [ ] Model download, sound input, voice gate and likeness ([05.18](05-recitation-engine.md#18-model-download), [05.15](05-recitation-engine.md#15-likeness-qaida), [05.16](05-recitation-engine.md#16-voice-gate-qaida))
- [ ] Recite along, checking and quick practice ([03.5](03-noorani-qaida.md#5-recite-along-and-the-voice-coach), [03.6](03-noorani-qaida.md#6-checking-a-try), [03.7](03-noorani-qaida.md#7-quick-practice))
- [ ] Editing and deleting a practised lesson, parent only ([rule A8](#lessons))
- [ ] Lesson setup, single lessons, planning and start place ([03.8](03-noorani-qaida.md#8-lesson-setup), [03.9](03-noorani-qaida.md#9-making-one-lesson), [03.10](03-noorani-qaida.md#10-planning-lessons-day-by-day), [03.11](03-noorani-qaida.md#11-where-the-child-is-start-place))
- [ ] Running a lesson, pausing and continuing later ([03.15](03-noorani-qaida.md#15-running-a-lesson))
- [ ] Attempts, scoring, progress and track ([03.17](03-noorani-qaida.md#17-lesson-screen-attempts-and-scoring), [03.12](03-noorani-qaida.md#12-progress-and-the-track))
- [ ] Quizzes ([03.13](03-noorani-qaida.md#13-quizzes), [03.14](03-noorani-qaida.md#14-quiz-on-earlier-content))
- [ ] Review, report and sound ([03.18](03-noorani-qaida.md#18-review), [03.19](03-noorani-qaida.md#19-sharing-report-sound-video))

### Phase 4: Nazra and Hifz
- [ ] Follower, teacher and rules ([05.9](05-recitation-engine.md#9-the-follower-public-interface) to [05.14](05-recitation-engine.md#14-rules)), with the tests in [05.19](05-recitation-engine.md#19-tests-to-port-and-reference-values)
- [ ] Nazra: Ayah by Ayah and Full Surah ([04.3](04-nazra-hifz.md#3-nazra-ayah-by-ayah), [04.4](04-nazra-hifz.md#4-nazra-full-surah))
- [ ] Hifz practice ([04.5](04-nazra-hifz.md#5-hifz-practice))
- [ ] Lessons home, planning, doing a lesson and scoring ([04.6](04-nazra-hifz.md#6-lessons-home) to [04.9](04-nazra-hifz.md#9-lesson-detail-attempts-and-scoring))
- [ ] Quizzes ([04.10](04-nazra-hifz.md#10-quizzes))
- [ ] Word comparison, review and report ([04.11](04-nazra-hifz.md#11-word-comparison), [04.12](04-nazra-hifz.md#12-review-report-and-video))
- [ ] Tajweed settings ([04.13](04-nazra-hifz.md#13-tajweed-settings))

### Phase 5: Profiles and family
- [ ] Profiles, the parent's check and locked settings ([06.3](06-children-profiles-family.md#3-profiles-on-one-device) to [06.5](06-children-profiles-family.md#5-locked-settings))
- [ ] Account Setup, sign-in and consent ([06.6](06-children-profiles-family.md#6-account-setup) to [06.8](06-children-profiles-family.md#8-consent))
- [ ] Second parent ([06.9](06-children-profiles-family.md#9-a-second-parent))
- [ ] Connecting and disconnecting a device ([06.10](06-children-profiles-family.md#10-connecting-a-childs-own-device), [06.11](06-children-profiles-family.md#11-disconnecting))
- [ ] Sync, results and comments ([06.12](06-children-profiles-family.md#12-sync) to [06.14](06-children-profiles-family.md#14-comments))
- [ ] Alerts and voice recordings ([06.15](06-children-profiles-family.md#15-alerts), [06.16](06-children-profiles-family.md#16-voice-recordings-and-camera-clips))
- [ ] Sign out and delete ([06.17](06-children-profiles-family.md#17-sign-out-and-delete))

### Learn Arabic
- [ ] Course, units, lessons and search ([07.2](07-learn-arabic.md#2-screens), [07.5](07-learn-arabic.md#5-text-in-two-directions))
- [ ] Sound, Qur'an lines and downloads ([07.3](07-learn-arabic.md#3-sound))
- [ ] Quizzes and progress ([07.4](07-learn-arabic.md#4-scores-and-progress))
- [ ] Practice ([07.7](07-learn-arabic.md#7-practice))
- [ ] Learn hub and Today card ([07.6](07-learn-arabic.md#6-learn-and-today))

### Phase 6: Camera, video and widgets
- [ ] Filming a lesson ([03.16](03-noorani-qaida.md#16-filming-with-the-camera)), and camera clip sync ([06.16](06-children-profiles-family.md#16-voice-recordings-and-camera-clips))
- [ ] Lesson videos ([03.19](03-noorani-qaida.md#19-sharing-report-sound-video), [04.12](04-nazra-hifz.md#12-review-report-and-video))
- [ ] Six widgets ([01.16](01-shell-today-prayer-settings.md#16-widgets))

### Not in the first release unless decided
- [ ] Learn Salah 2D animation, hidden on iOS ([01.14](01-shell-today-prayer-settings.md#14-learn-salah-2d-animation-hidden))
- [ ] Reciting along on the mushaf, coded on iOS but never started ([02.13](02-quran-reading-audio.md#13-reciting-along-on-the-mushaf))

## 6. iOS faults not to copy

Found by reading the code. The first two were checked a second time; none was reproduced on a phone.

| Fault | On Android |
|---|---|
| A Qaida quiz can score right answers as 0, because the teacher's audio was never downloaded | Download what the quiz needs before the first question. Never score an item that could not be checked |
| One unreadable lesson empties the whole list, and the next save overwrites it | One database row per lesson; keep and report what cannot be read |
| Prayer reminders are planned 7 days ahead and may not be renewed | Plan the next one each time, and again after restart, update, time or zone change |
| The Hifz end card and the saved score use different formulas | One formula, used in both places |
| 69.6% shows as "70%" and fails a 70% lesson | Round down for display |
| Edits made offline can lose to older ones, or be overwritten by arriving records | Send the time of the latest edit, and compare times before replacing |
| The comment box shows in a child's profile, and what is typed is lost | Show it only to the parent |
| A child's device never asks for notification permission | Ask when it is connected, with a reason |
| The flowing reader does not save the place until the page is scrolled | Save when the surah opens |

The rest are in each document's open points.

## 7. Agreed Android rules

Agreed on 22 December 2026. **Where one of these differs from an iOS fact in the other documents, the rule here wins.**
The "On Android" column in section 6 is agreed too.

### Qur'an, prayer and Today

| No. | Rule | What it means when building |
|---|---|---|
| A1 | **Each person has their own** prayer log, streak, bookmarks, reading place and Today layout | Store them under the person: Myself or the child's id. A new child starts empty. Widgets show the person using the app. Turning sharing off shows Myself's data again and deletes nothing. They stay on the device and are not synced. Reminders, location, theme, font and reciter stay shared |
| A2 | **Prayer times follow the iOS rule first:** Umm al-Qura, Isha 90 minutes after Maghrib, standard Asr | Keep the method in one replaceable place. Other methods and Hanafi Asr come later, in both apps together |
| A3 | **Arabic fonts:** Indo-Pak, Madinah Mushaf and the system font | Three choices instead of seven |
| A4 | **Learn Salah is the text book,** in 64 lessons, as on iOS now | Leave the hidden 2D animation and its files out |
| A5 | **No reciting along on the mushaf** in the first release | Do not show a button for it. Build it later on the recitation engine |

### Lessons

| No. | Rule | What it means when building |
|---|---|---|
| A6 | **Only a parent may delete recordings or discard an unfinished lesson** | A child, in a profile or on a connected device, can only close and "Continue Later". The "Stop Without Saving" choice is not shown to a child. Quick practice is never kept, so a child may leave it |
| A7 | **Starting a quiz again uses a turn** | A turn is used when a new set of questions is shown, not when the quiz is finished. Continuing an unfinished quiz does not use one. If the quiz could not start, for example without internet, no turn is used |
| A8 | **A parent can edit and delete a lesson after it was practised,** with a confirmation | Editing changes future practice only; saved results keep their scores and items. Deleting says that the results and recordings go too |

### Profiles and family

| No. | Rule | What it means when building |
|---|---|---|
| A9 | **A child cannot disconnect their own device** | The child's screen has no such button and says that a parent can do it from theirs. The parent's device keeps "Disconnect" |
| A10 | **Parents sign in with Google or an emailed code** | No Apple button. Both need the setup in the [plan, section 5](../../PLAN.md#5-work-outside-the-android-app) |
| A11 | **Nazra and Hifz quizzes stay on the device they were made on** | The quiz screen says so: "This quiz stays on this phone." Qaida quizzes do sync |

**Effects on the family service and iOS**

- A6 to A9 are kept by the Android app only. An iPhone in the same family still follows the iOS behaviour.
- A7 needs a count of turns used. Qaida quizzes sync, and iOS counts finished attempts, so a phone of each kind can show a
  different number of turns left. Settle this field before phase 3, and do not add it to synced records without checking that iOS keeps it.
- A8: check that iOS accepts a changed lesson that already has results.

### Still needed from you

- **Rights** to offer the Qaida pages (CC BY-SA 4.0), page fonts, recitations, translations, the Salah book and
  word-by-word audio on Google Play.
- **A web page** for deleting an account.
- The questions at the end of the [plan](../../PLAN.md#10-questions-to-settle), and the smaller open points in each document when its phase starts.
