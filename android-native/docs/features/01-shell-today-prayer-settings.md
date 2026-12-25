# 1. App shell, Today, Learn, Prayer, Duas, Learn Salah, Settings, widgets

What the iPhone app does today, written so that it can be built again in Kotlin, Jetpack Compose and Material 3. Read
[the Android plan](../../PLAN.md) first: phones only, latest Galaxy S; the iPad layout is left for later.

- **iOS facts** were read from the code on 22 December 2026 and match version 1.1.2 (build 7), commit `b272099`.
- **Android (suggestion)** marks advice. It is not iOS behaviour and can be changed.
- Text in "quotes" or `code` is the exact wording or key in the app.
- Children, profiles and family, the Noorani Qaida, Nazra and Hifz, and reading the Qur'an have their own documents. Here they
  appear only where these screens open or show them.

> **Android differs in places.** The [agreed Android rules](README.md#7-agreed-android-rules) win over the iOS behaviour described here: A1 (data per person), A2 (prayer method), A3 (fonts), A4 (Learn Salah).

**Contents**

1. [App shell and navigation](#1-app-shell-and-navigation)
2. [Look: colours, type, shared parts](#2-look-colours-type-shared-parts)
3. [Today](#3-today)
4. [Next prayer card](#4-next-prayer-card)
5. [Prayer time calculation](#5-prayer-time-calculation)
6. [Location](#6-location)
7. [Prayer times](#7-prayer-times)
8. [Prayer reminders](#8-prayer-reminders)
9. [Prayer tracker and streak](#9-prayer-tracker-and-streak)
10. [Qibla](#10-qibla)
11. [Learn hub](#11-learn-hub)
12. [Duas](#12-duas), and [the list for a child](#the-earlier-list)
13. [Learn Salah: text book](#13-learn-salah-text-book)
14. [Learn Salah: 2D animation (hidden)](#14-learn-salah-2d-animation-hidden)
15. [Settings](#15-settings)
16. [Widgets](#16-widgets)
17. [Downloads helper](#17-downloads-helper)
18. [Stored data](#18-stored-data)
19. [Open points](#19-open-points)

**Who is using the app.** These words are used throughout:

| Word | Meaning |
|---|---|
| No profile | The parent has not shared the device. One person uses the whole app. The default |
| Myself | The device is shared with children and the parent's part is open |
| Child's profile | The device is shared and a child's part is open |
| Choosing | The device is shared and nobody is chosen yet; the profile screen shows |
| Connected device | A child's own phone, connected to a parent with a code. It has no profiles |
| The lock | An extra switch for a shared device: Myself and the parent's settings open only after the parent's check (Face ID, Touch ID or passcode). **Off until a parent turns it on** (`profiles.locked`). See [document 06](06-children-profiles-family.md#4-the-parents-check) |

---

## 1. App shell and navigation

### What it does and who sees it

Five tabs, the same for everyone. There is no onboarding, no sign-in and no welcome screen: a new install opens on Today.

| Order | Tab | iOS symbol | First screen |
|---|---|---|---|
| 1 | "Today" | `sun.horizon` | Today |
| 2 | "Qur'an" | `book` | Surah list (other document) |
| 3 | "Learn" | `graduationcap` | Learn hub |
| 4 | "Ask AI" ("Search" for a child) | `magnifyingglass` | [Ask AI](#18-ask-ai) |
| 5 | "Settings" | `gearshape` | Settings, without a Done button |

Each tab has its own navigation stack, so changing tab keeps the place in each. On iOS 26 the bar shrinks when scrolling down.

### Launch, step by step

1. Move data saved by version 1.0 into the storage shared with widgets (once). *Not needed on Android.*
2. Create the app model: read the saved place, the reminders switch and the Qaida page.
3. Start widget sync, then the family part, then profiles. **The order matters:** profiles need to know whether this is a connected device.
4. Apply the theme (System, Light, Dark).
5. If profiles are on and nobody is chosen, show the profile screen **instead of** the tabs. Otherwise show the tabs.
6. The first time after an update, *What's New* covers everything: the logo, five new things at most, and Continue. It never scrolls; a small
   screen or large text shows fewer. It follows the theme, is for the parent only, not for a new install, and waits until Reading Mode is closed
   when the app reopened there. **For each release** change the version and the items in `LatestNews` (iPhone: `News`), and the list in Settings. If the
   version is not the app's, nothing is shown.
7. In the background: if there is no saved place, ask for location at once (this shows the system permission question on
   first launch); then renew the prayer reminders.

### When the app goes away and comes back

| Moment | What happens |
|---|---|
| To the background | The time is noted. Today will count the next return as a new opening |
| Back to the front | The prayer log is read again (a widget may have changed it); the family is refreshed and synced if this device belongs to one |
| Back after **more than 60 seconds**, in Myself, **with the lock on** | The profile screen shows. With the lock off, Myself stays open. A child's profile always stays open |
| Started again after the app was stopped, on a shared device | Lock off: Myself opens, on Today, whoever used it last. Lock on: the profile screen shows |
| Any change of state | The widgets' data is refreshed |
| Every 30 seconds, only on a connected device in front | The family is refreshed, so a removed device learns it within about half a minute |

### Rules

- **Change of person:** when somebody else starts, all screens are thrown away. Each time somebody is chosen on the profile
  screen, **a child starts on Learn and Myself on Today**, also when it is the same person as before. Exception: if a widget's link opened the app on the profile screen, the tab from the link is kept.
- **Tab restore:** iOS keeps the last tab with the scene, so it returns after the system stopped the app. On a shared device it always starts on Today.
- **Orientation:** iPhone is portrait only.
- **Family message:** a one-off alert titled "Family" with "OK" can show over any screen.

### Links into the app

| Link | Opens on iPhone |
|---|---|
| `daura://today` | Today tab |
| `daura://quran` | Qur'an tab |
| `daura://learn`, `daura://qaida`, `daura://nazra`, `daura://hifz` | Learn tab (the tab only, not the lesson screen) |
| `daura://prayer`, `daura://tracker`, `daura://qibla` | Today, with that screen open |
| `daura://ask` | Ask AI tab |
| `daura://pair?code=ABCD2345` | Connect a device, only when the build has a family service and this device has no family role. Otherwise nothing |

Unknown links are ignored. A pairing link and a tapped "finished a lesson" alert are **for the parent**:

- In Myself or with no profile, it opens at once.
- In a child's profile, the parent's check comes first. Cancelled means the item is dropped. With the lock off there is no question: the app changes to Myself and opens it.
- On the profile screen, it waits. Choosing Myself opens it; choosing a child drops it.

### Data

Tab: scene storage key `tab` = `today`, `quran`, `learn`, `prayer` or `settings`. Everything else is in [Stored data](#18-stored-data).

### Android (suggestion)

- Material 3 `NavigationBar` with Navigation Compose, one saved back stack per tab, predictive back, edge-to-edge. Tapping the
  selected tab again returns to its first screen. A window at least 720 dp wide and 480 dp high
  has a sidebar instead, as on iPad: every section, in the groups Qur'an, Learn and Prayer. It can be hidden. A section always opens at its start; Back from it goes to
  Today. Lessons and quizzes take the whole window. There, Today has two columns from 880 dp, cards stand in grids (at most 1180 dp), and lists and text keep to 760 dp.
- Use Material Symbols. Apple's SF Symbols may not be used on Android.
- Register the `daura` scheme on one `singleTop` activity. Handle a new intent as well as the first one.
- Open the real screen for `tracker`, `qibla`, `qaida`, `nazra` and `hifz`, with the tab's first screen behind it. iOS stops at the tab.
- Use `ProcessLifecycleOwner` for the background and foreground rules. Save the time of leaving, and compare with
  `elapsedRealtime` so that changing the clock does not matter.
- Save the tab in `SavedStateHandle`. On a shared device follow the start rule above. Android stops background apps
  more often: when it restores the same task, return to the child's profile that was open, but never into a locked Myself.
- Do **not** lock the app to portrait: the plan asks for screens that survive rotation, split screen and DeX.
- Do **not** ask for location on first launch. See [Location](#6-location).

### Acceptance checks

- [ ] Fresh install, no network: Today opens and shows prayer times from the time zone.
- [ ] Each tab keeps its place when switching; back from a tab's first screen follows standard Android behaviour.
- [ ] Lock on, Myself, 59 seconds away: still open. 61 seconds: profile screen. Lock off: still open. A child's profile: still open after a day.
- [ ] Shared device, app fully closed in a child's profile and opened again. Lock off: Myself on Today. Lock on: the profile screen.
- [ ] Parent on Settings, then a child is chosen: the child starts on Learn. Myself chosen again starts on Today.
- [ ] With the lock on, a pairing link in a child's profile shows nothing of the parent's part when the check is cancelled.

### Source

[DauraApp.swift](../../../ios/Daura/DauraApp.swift) (`DauraApp`, `RootView`, `AppTab`) ·
[AppModel.swift](../../../ios/Daura/AppModel.swift) (`AppModel`) ·
[Profiles.swift](../../../ios/Daura/Profiles.swift) (`Profiles.cameBack`, `grace`) ·
[FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) (`FamilyDevice`, `FamilyLink`) ·
[SharedStore.swift](../../../ios/Shared/SharedStore.swift) (`DauraLink`) ·
[project.yml](../../../ios/project.yml). Tablet: [PadViews.swift](../../../ios/Daura/PadViews.swift).

---

## 2. Look: colours, type, shared parts

### Colours

| Name | Light | Dark | Used for |
|---|---|---|---|
| green | `#1F6438` | `#68BD84` | Main colour, buttons, selected |
| greenDeep | `#133C29` | same | End of the hero gradient |
| gold | `#A2761C` | `#D9AE55` | Progress, small headings on the hero card |
| goldDeep | `#835D18` | `#E4BF71` | Gold text on paper |
| tip | `#CC8700` | `#FFB329` | Tajweed tips |
| ink | `#232930` | `#F2EDE3` | Text |
| canvas | `#F6F4EF` | `#000000` | Screen background |
| card | `#FFFFFF` | `#1C1C1B` | Cards and rows |
| line | `#E2DCCF` | `#3C3B37` | Outlines |
| stripe | `#EFECE5` | `#131312` | Every second ayah in a long list |
| muted | system secondary label | same | Less important text |

The hero card's gradient runs from `#235A3F` (top left) to greenDeep (bottom right), in light and dark, with a white
eight-pointed star pattern at 7% opacity.

### Shared parts

| Part | iOS values |
|---|---|
| Card | Padding 16, corner radius 22, full width, on `card` |
| Hero card | Padding 20, radius 26, white text |
| Icon tile | Coloured square with a white symbol; radius 27% of the size; 34 in rows |
| Feature row | Icon tile, title, optional Urdu title in green, optional subtitle |
| Badge | Small capsule; the tint at 14% behind text in the tint |
| Section title | Bold, above a card, marked as a heading for screen readers |
| Loading state | Large spinner with a line of text, centred |

### Arabic and Urdu text

- The Arabic font is a choice in Settings (key `arabic.font`, default `indopak`). It applies to all Arabic except the
  15- and 16-line mushafs, which always use Indo-Pak.
- Arabic sizes grow with the system text size. Arabic is right to left and never cut to fewer lines.
- Extra space between lines, as a part of the font size: Indo-Pak 0.25, Mishafi 0.55, all others 0.35.
- **Both bundled Qur'an fonts lack many glyphs.** They draw a blank (Indo-Pak) or a black dot (Madinah) instead of falling back.
  So iOS sets digits and punctuation in a plain Arabic font at 80% of the size, and any word with a missing letter in the plain
  font at 90%. The lists of characters are in `ArabicFont.isPlain`, `blankInIndoPak` and `dotInMadinah`.
- In the Madinah font, sukoon U+0652 is replaced by U+06E1, and U+06DF by U+0652.
- The Bismillah has a different spelling for Indo-Pak and for the others (`ArabicFont.bismillah`).
- Urdu is asked for in Nastaliq, whatever the phone's languages are.

### Android (suggestion)

- One Material 3 colour scheme for light and one for dark from the table; dynamic colour off, as in the plan. Keep gold, tip and
  stripe as extra theme colours.
- Bundle `IndoPakNastaleeq.ttf` and `UthmanicHafs.ttf`. Mishafi, Geeza Pro, Al Nile and Damascus belong to Apple and **are not
  available**. Use a bundled open font such as Noto Naskh Arabic as the plain font, and Noto Nastaliq Urdu for Urdu.
- Build Arabic as an `AnnotatedString` with the same rules for missing glyphs. Do not rely on Android's own fallback; test it.
- Haptics: a light tick where iOS uses "selection", and a confirm effect where iOS uses "success".

### Acceptance checks

- [ ] Duas, verses and Hijri dates show no blank gaps or black dots with either Qur'an font.
- [ ] At 200% text size no Arabic is cut.

### Source

[Theme.swift](../../../ios/Daura/Theme.swift) (`Palette`, `HeroCard`, `IconTile`, `FeatureRow`, `ArabicFont`, `ArabicVerseText`, `ArabicLabel`, `Badge`, `LoadingState`, `Device`)

---

## 3. Today

### What it does and who sees it

The first tab: a scrolling page of cards that each person can show, hide and reorder. Everyone sees it.

### Screen

Title "Today", then a date line, the cards, then the button "Customize Today".

**Date line:** weekday, day and month, such as "Tuesday, 22 December" in the phone's format. When the prayer card is hidden or not
Big, the Hijri date comes first: "13 Rajab 1448 AH · Tuesday, 22 December".

**Cards, in the default order**

| Key | Name in Customize | Shows when | What it does |
|---|---|---|---|
| `prayer` | "Next Prayer" | Always | [Next prayer card](#4-next-prayer-card). Tap opens the prayer times. Long-press: menu for Small, Medium, Big |
| `tracker` | "Prayer Tracker" | Always | Heading "Prayer tracker", then [the tracker](#9-prayer-tracker-and-streak) |
| `quran` | "Qur'an" | Always | Continue reading, and continue listening or the player while a recitation is on |
| `children` | "Children" | At least one child is shown | A row for each child and each place the child learns in |
| `qaida` | "Noorani Qaida" | The Qaida has been opened once | Page and progress. Opens the Qaida home |
| `nazra` | "Nazra Quran" | Always | Surah practised last. Opens Nazra ready to practise |
| `hifz` | "Practice Hifz" | Always | Surah practised last and ayat memorised. Opens Hifz |
| `arabic` | "Learn Arabic" | Once Learn Arabic was opened, and only for Myself | Where the course goes on, see [07](07-learn-arabic.md#6-learn-and-today) |
| `shortcuts` | "Shortcuts" | Always | Six buttons, four in a row |
| `verse` | "Verse of the Day" | Always | Arabic, one translation, reference, share |

**Differences by person.** The Children card lists only the children the current person may see; in a child's profile, that child. In
a child's profile the Nazra and Hifz cards do not show the surah practised last, because free practice is the parent's. The layout, card
size and prayer ticks are the same for everyone on the device. In a child's profile or on a connected device, the Qaida, Nazra and
Hifz cards, and the Nazra and Hifz shortcuts, show only if a parent chose that place for the child (`ChildStore.places`).

### Card details

**Qur'an, reading.** A book tile, "Continue Reading", and "`<mushaf>` · Page N", or "`<surah>` · Ayah N" for flowing text; "Read the Qur'an" before first use.
Tap opens Reading Mode over the last reader, at the ayah reached last with its first word marked, and pauses what plays. The first time it opens the list of surahs.

**Qur'an, listening.** A second card with a place of its own: the reciter's photo (initials until it has loaded), "Continue Listening", the surah and ayah where the recitation stopped, and the
name; "Listen to the Qur'an" before anything was played. The green play button goes on from there, the first time from the reading place. A spinner replaces the play symbol while it starts. Tap opens the last reader at that ayah.

**Qur'an, something playing.** The listening card says "Now Playing" or "Paused", the surah and ayah ("Starting…" until known), the reciter with a phone symbol
(downloaded) or Wi-Fi symbol (streaming), and play or pause.

With Urdu as the supporting language both name the surah and ayah in Urdu: "سورۃ البقرہ · آیت 153" (`Chapter.inUrdu`). A mushaf's name and page stay English.

**Children.** One row per child and place: icon, first name, plan, progress, and at the right:

- "`N`" with a flame, only when the practice streak is **more than 1** day.
- "`N` min today" when there was practice today (seconds ÷ 60, rounded, at least 1), otherwise "Not yet today".
- Plan line, Qaida: "Not finished: …", "Today: …", "Done today · …", "Day off · next …"; without a plan, "Lesson N · name" or "Qaida complete!". Then "`done` of `total`" lessons with a bar.
- Plan line, Nazra and Hifz: "Today: …", "Done today · …", "Day off · next …" or "No lessons planned". Then "Nazra Quran · N ayat passed" or "Practice Hifz · N ayat memorised" ("ayah" for 1).

Tapping a row selects that child and opens the Qaida, Nazra or Hifz.

**Noorani Qaida.** "Noorani Qaida" and "نورانی قاعدہ"; "Page N of 39", or "Start with the single letters" at page 0; a gold bar out of 39.

**Nazra and Hifz.** With Urdu as the supporting language, "ناظرہ قرآن" and "حفظ قرآن" beside the names. Nazra: "Continue `<surah>`", or "Listen to a reciter, then recite". Hifz: "`<surah>` · N of M ayat" with a purple bar, or "Recite a surah from memory".

**Shortcuts, in order:** Qibla, Duas, Salah (Learn Salah), Nazra, Hifz, Prayer (prayer times).

**Verse of the day.** The seven verses are fixed in the app. Which one:

```
index = floor((unix seconds + UTC offset in seconds) / 86400) mod 7
```

so it changes at local midnight. Order: 0 Al-Baqarah 2:152, 1 Ash-Sharh 94:6, 2 Ar-Ra'd 13:28, 3 Ta-Ha 20:114, 4 At-Talaq 65:3, 5 Al-Baqarah 2:286,
6 Az-Zumar 39:53. Shared text: Arabic, blank line, the English in curly quotes, then "— reference".

With Urdu as the supporting language, the card, the shared text (without quotes) and the widget have Muhammad Junagarhi's translation
instead of the English one, and the reference in Urdu: "سورۃ البقرہ 2:152". The heading stays English.

### Workflow: opening Today

1. The first time Today is **on screen** each calendar day, the verse card moves to the top and the page scrolls to the top.
2. It stays there until the app goes to the background. On the next opening that day, the verse is back in its own place.
3. Opening the app on another tab does not use up the day's first opening.
4. A hidden verse card stays hidden.
5. If the app is left open past midnight, the date and verse change by themselves.

### Workflow: Customize Today

1. "Customize Today" opens a sheet with every card, including those not showing now, each with a symbol, name, description, switch and drag handle.
2. Descriptions: `prayer` "Hijri date, now and next prayer, and a timeline"; `tracker` "Tick off the five prayers and keep a streak"; `quran` "Now playing, and continue reading or listening"; `children` "Each child's lesson, progress and practice today. Shows once you've added a child in Settings."; `qaida` "Pick up your lesson. Shows once you've opened the Qaida."; `nazra` "Recite after a reciter, from the surah you practised last"; `hifz` "Recite from memory, with the ayat you've memorised"; `arabic` "Go on with your lesson. Shows once you've opened Learn Arabic."; `shortcuts` "Qibla, duas, Nazra, Hifz and more"; `verse` "A new ayah each day. Comes first when you open Today for the first time that day."
3. Under "Next Prayer", while it is on: Small, Medium, Big.
4. Footer: "Drag to reorder. Turn a widget off to hide it from Today."
5. "Reset to Default" restores the order, shows everything and sets Big. It is off when nothing was changed.
6. Changes apply at once. "Done" closes the sheet.

### Data

| Key | Value |
|---|---|
| `today.layout` | Text: keys in order, separated by commas; a leading `-` means hidden. Default `prayer,tracker,quran,children,qaida,nazra,hifz,arabic,shortcuts,verse` |
| `today.prayerSize` | `small`, `medium` or `big` (default) |
| `today.lastOpened` | Date and time Today was last opened |

Reading the layout: unknown and repeated keys are skipped. A card that is missing (added in a later version) is placed after the card it follows in the default order, and is shown.

### Empty, loading, offline and error states

Every card has text for first use, as above. Today needs no network and shows no location error. Tapping play with no network is covered by the reading and audio document.

### Android (suggestion)

- `LazyColumn` with stable keys and `animateItem`. The plan asks for long-press and drag to reorder on Today itself; keep the sheet too, with "Move up" and
  "Move down" as accessibility actions. Because long-press on the prayer card opens the size menu on iOS, move the size choice to the sheet or an overflow button.
- `ModalBottomSheet` or a full screen for Customize Today; saved in DataStore.
- Update at midnight by waiting until the next local midnight, and again on time or zone changes.
- Share with `Intent.ACTION_SEND` through the system share sheet.

### Acceptance checks

- [ ] First opening of the day on Today: verse first. Background and return: verse in its own place.
- [ ] First opening of the day on the Prayer tab, then Today: verse first.
- [ ] New install: no Children and no Qaida card. Opening the Qaida once shows its card.
- [ ] `verse,-prayer,quran` is read as: verse, prayer (hidden), tracker, quran, children, qaida, nazra, hifz, arabic, shortcuts.
- [ ] On 22 December 2026 (local) the verse is index 5, Al-Baqarah 2:286; on 23 December it is index 6, Az-Zumar 39:53.

### Source

[HomeView.swift](../../../ios/Daura/HomeView.swift) (`HomeView`, `TodayWidget`, `TodayLayout`, `TodayCustomizeSheet`, `PrayerCardSize`, `QuranResume`, `QuranResumeCard`, `NowPlayingCard`, `PracticeCard`, `ChildrenCard`, `VerseOpening`) ·
[DailyVerse.swift](../../../ios/Shared/DailyVerse.swift) (`dailyVerse`) ·
[WidgetSync.swift](../../../ios/Daura/WidgetSync.swift) (`PracticeProgress`)

---

## 4. Next prayer card

### What it does and who sees it

A green card with the prayer time now, the next one, and a live countdown. Everyone sees it on Today,
in the chosen size. The Prayer tab has a ring instead. It never asks for location: without one it uses the phone's time zone.

### Sizes

| Size | Shows |
|---|---|
| Small | "NEXT", name, time, "in 1:23:45", timeline |
| Medium | "NOW" and "NEXT" with names and times, timeline, "since `<time>`" and "in 1:23:45" |
| Big | Medium, plus the Hijri date in English and Arabic, the place, and today's five times in a row |

- Place: a location symbol with the place name, or a **clock** symbol with the city of the time zone when it is an estimate.
- Five times: hours and minutes without AM/PM. The next prayer has a light background. Earlier ones are at 60% opacity.

### Rules

- **This card counts sunrise as a time.** Between Fajr and sunrise it says NOW Fajr, NEXT Sunrise, and no prayer in the row of five is
  marked. The list on the Prayer tab, the reminders and the widgets skip sunrise and say Dhuhr is next.
- "Now" and "next" come from: yesterday's Isha, today's six times, and tomorrow's Fajr. "Now" is the last one that has passed.
- Countdown: hours without a leading zero, then two-digit minutes and seconds. It updates every second and never goes below 0:00:00.
- Progress = (now − from) ÷ (to − from), kept between 0 and 1.
- Screen readers hear "in N hours N minutes", and the timeline as "Time between prayers, N percent passed".

### Android (suggestion)

Compose drawing with one ticker that runs only while the card is on screen. Announce the countdown only on focus, not every second.
Digits of equal width so that the text does not move.

### Acceptance checks

- [ ] 10 minutes before sunrise: "NEXT Sunrise" on the card and "Next" on Dhuhr in the Prayer list.
- [ ] After Isha the card shows NOW Isha and NEXT Fajr with tomorrow's time.
- [ ] Airplane mode and location refused: times for the time zone's city, with the clock symbol.

### Source

[HomeView.swift](../../../ios/Daura/HomeView.swift) (`NextPrayerCard`, `PrayerTimelineBar`, `PrayerSpan`, `PrayerPlace`)

---

## 5. Prayer time calculation

### What it does

Works out six times for a place and a day, on the phone, without a network. The method is Umm al-Qura and cannot be changed by the user.

### Constants

| Time | Rule |
|---|---|
| Fajr | Sun 18.5° below the horizon |
| Sunrise and Maghrib | Sun 0.833° below the horizon |
| Dhuhr | Solar noon, nothing added |
| Asr | Shadow factor 1 (not the Hanafi factor 2) |
| Isha | Exactly 90 minutes after Maghrib, **also in Ramadan** |

### Formula

All angles are in degrees. `lat` and `lng` are the place; `tz` is the UTC offset in hours **on that day**. fixHour and fixAngle bring a value into 0–24 and 0–360.

1. Julian day at 0h of the local calendar date: for January and February use year − 1 and month + 12; `A = floor(y/100)`; `B = 2 − A + floor(A/4)`;
   `JD = floor(365.25(y + 4716)) + floor(30.6001(m + 1)) + day + B − 1524.5`.
2. `jd = JD − lng / 360`. **This one value is used for all six times**; there is no second pass.
3. Sun: `d = jd − 2451545.0`; `g = fixAngle(357.529 + 0.98560028d)`; `q = fixAngle(280.459 + 0.98564736d)`;
   `L = fixAngle(q + 1.915 sin g + 0.020 sin 2g)`; `e = 23.439 − 0.00000036d`;
   `RA = fixHour(atan2(cos e · sin L, cos L) / 15)`; `decl = asin(sin e · sin L)`; `eqt = q/15 − RA`.
4. `noon = fixHour(12 − eqt)`.
5. For an angle `a`: `T(a) = acos((−sin a − sin decl · sin lat) / (cos decl · cos lat)) / 15`. The input of `acos` is kept between −1 and 1.
6. Fajr = `noon − T(18.5)`; sunrise = `noon − T(0.833)`; Maghrib = `noon + T(0.833)`.
7. Asr = `noon + T(a)` with `a = −atan(1 / (1 + tan|lat − decl|))`.
8. Clock time = `fixHour(hours + tz − lng/15)` on that calendar date.
9. **No rounding:** seconds are cut to whole seconds, and the screen shows hours and minutes with the seconds cut off, not rounded.
10. Isha = Maghrib's moment + 5,400 seconds, so it can fall after midnight.

**Far north and south.** There is no special rule. When the sun does not reach the angle, step 5 gives 12 hours, so Fajr lands exactly 12 hours before
Dhuhr (London in June: Dhuhr 13:02:13, Fajr 01:02:13).

**Next prayer:** the first of today's times after now, without sunrise; if none is left, tomorrow's Fajr.

**Hijri date:** the Umm al-Qura calendar, changing at **midnight**, not at sunset. English form "13 Rajab 1448 AH" with these month names: Muharram, Safar, Rabi' al-Awwal, Rabi' al-Thani, Jumada al-Ula,
Jumada al-Akhirah, Rajab, Sha'ban, Ramadan, Shawwal, Dhu al-Qa'dah, Dhu al-Hijjah. The Arabic form is the system's long date for the same calendar.

### Test values

Made by running the iOS calculator itself. The Kotlin version must match to the second.

| Place (lat, lng, zone) | Date | Fajr | Sunrise | Dhuhr | Asr | Maghrib | Isha |
|---|---|---|---|---|---|---|---|
| Makkah (21.4225, 39.8262, Asia/Riyadh) | 2026-03-20 | 05:09:05 | 06:25:12 | 12:28:20 | 15:53:03 | 18:31:28 | 20:01:28 |
| | 2026-06-21 | 04:11:13 | 05:39:15 | 12:22:23 | 15:42:12 | 19:05:31 | 20:35:31 |
| | 2026-12-22 | 05:32:28 | 06:54:09 | 12:18:57 | 15:22:56 | 17:43:44 | 19:13:44 |
| Karachi (24.8607, 67.0011, Asia/Karachi) | 2026-06-21 | 04:11:18 | 05:43:14 | 12:33:40 | 15:55:05 | 19:24:06 | 20:54:06 |
| | 2026-12-22 | 05:48:39 | 07:12:28 | 12:30:12 | 15:28:20 | 17:47:56 | 19:17:56 |
| London (51.5074, −0.1278, Europe/London) | 2026-03-29 (clocks change) | 04:42:44 | 06:43:25 | 13:05:25 | 16:33:47 | 19:27:25 | 20:57:25 |
| | 2026-06-21 | 01:02:13 | 04:43:04 | 13:02:13 | 17:25:02 | 21:21:22 | 22:51:22 |
| | 2026-12-22 | 05:56:24 | 08:04:03 | 11:58:49 | 13:37:46 | 15:53:35 | 17:23:35 |
| New York (40.7128, −74.0060, America/New_York) | 2026-06-21 | 03:13:41 | 05:24:59 | 12:57:47 | 16:58:02 | 20:30:34 | 22:00:34 |
| Jakarta (−6.2088, 106.8456, Asia/Jakarta) | 2026-12-22 | 04:17:42 | 05:36:18 | 11:50:46 | 15:18:05 | 18:05:15 | 19:35:15 |
| Oslo (59.9139, 10.7522, Europe/Oslo) | 2026-06-21 | 01:18:42 | 03:53:44 | 13:18:42 | 18:00:18 | 22:43:40 | 00:13:40 (next day) |

These were run with the day given as 12:00 local. Hijri: 2026-03-20 = 1 Shawwal 1447, 2026-06-21 = 6 Muharram 1448, 2026-12-22 = 13 Rajab 1448.

### Android (suggestion)

A plain Kotlin class with no Android imports, `Double` throughout, shared by the app, reminders and widgets. For Hijri dates use
`java.time.chrono.HijrahDate` (Umm al-Qura) or ICU's `IslamicCalendar` set to Umm al-Qura, with the month names above. Format times with the phone's 12- or 24-hour setting.

### Source

[PrayerCalculator.swift](../../../ios/Shared/PrayerCalculator.swift) (`PrayerKind`, `PrayerMoment`, `PrayerCalculator`)

---

## 6. Location

### What it does and who sees it

One place for the whole device, used for prayer times, reminders, the Qibla and widgets. Location is used only while the app is open, and stays on the phone.

### Workflow

1. **Saved place** (from an earlier time): used at once, with no new request at launch.
2. **No saved place:** the app asks at launch, and again when the Prayer tab or the Qibla opens.
3. iOS shows its permission question with "Daura uses your location for prayer times and the Qibla."
4. Allowed: one reading at about 100 metres accuracy, then the name is looked up as "City, Region". The place and name are saved, the error is
   cleared, reminders are renewed and widgets refreshed.
5. Refused or restricted: "Location is turned off for Daura. In Settings, tap Location and choose While Using the App." (Android names its own steps.) Off for the whole phone has its own text.
6. No reading: "Your location could not be found. Try again outdoors or with Wi-Fi on."
7. Update by hand: pull down on the Prayer tab, "Update Location" there, "Try Again" under an error, or "Location" in Settings. Each of these says how it went:
   - While it looks: "Finding your location…".
   - Found: "You're still in `<place>`. Prayer times are up to date." or "Updated to `<place>`.", for 10 seconds.
   - Not found or off: a dialog with the reason, "Prayer times are still for `<place>`.", and "Try Again" or "Open Settings".
8. If the name cannot be looked up, the old name stays only within 10 km of the old place.

The place never updates by itself after that, even after travelling.

### Without a location

`timezones.txt` has 418 lines, each `Zone/Name latitude longitude`, such as `Asia/Karachi 24.87 67.05`. The line for the phone's zone gives the place. The name is the last part of the zone with `_` as a space.
An unknown zone uses latitude 21.42 and longitude = UTC offset in hours × 15. On iOS this is worked out once per launch.

This estimate feeds the card, the tracker and the widgets. The Prayer list, the reminders and the Qibla need a real location.

### Data

`place.lat`, `place.lng` (numbers) and `place.name` (text). Latitude 0 with longitude 0 counts as nothing saved. Default name: "Your location".

### Android (suggestion)

- Request `ACCESS_COARSE_LOCATION` only. An approximate place is enough for both features; confirm that the few kilometres do not matter for the Qibla of users close to Makkah.
- Ask **from a button** ("Use my location") on the Prayer and Qibla screens, not at launch. Android stops showing the question after repeated refusals; then link to the app's settings page.
- Fused location `getCurrentLocation` with a time limit, or the platform `LocationManager` if Play services are not wanted. Handle location switched off for the whole phone; iOS has no text for that.
- `Geocoder` with its callback form. It needs a network, so save the place even without a name.
- Zone ids: Android can return older names such as `Asia/Calcutta`. The file has `Asia/Kolkata`, `Europe/Kyiv`, `Asia/Ho_Chi_Minh`, `Asia/Kathmandu` and `Asia/Yangon`, so turn the id into its current form with ICU before looking it up.

### Acceptance checks

- [ ] Refused: Today, the tracker and widgets still work; the Prayer tab shows the message and a way to the settings page.
- [ ] Location found with no network: the place is saved and times are right.
- [ ] Device zone `Asia/Calcutta` gives Kolkata's times, not the fallback.

### Source

[AppModel.swift](../../../ios/Daura/AppModel.swift) (`locate`, `savePlace`, `restorePlace`, `Locator`) · [HomeView.swift](../../../ios/Daura/HomeView.swift) (`PrayerPlace`) · [timezones.txt](../../../ios/Daura/Resources/timezones.txt)

---

## 7. Prayer times

Not a tab any more: opened from the next prayer card, the "Prayer" shortcut and `daura://prayer`. Where this document says "Prayer tab", it is this screen.

### What it does and who sees it

Times for any day, the reminders switch, and the way to the Qibla. Same for everyone.

### Screen, from top to bottom

1. A green card with a ring that fills up to the next prayer time (sunrise counts, as on the [next prayer card](#4-next-prayer-card)); not tappable. In the ring: the
   countdown, "left until", the name and the time. Above it: the Hijri date in gold and the place. In the corners: the day's other four prayers; passed ones are dimmed and the
   one whose time it is now has a gold name. While sunrise is next, Fajr is left out. Its text grows only a little with the phone's text size.
2. If there is a location problem: the message, "Try Again", and "Open Settings" when location is refused. With an older place still in use, only the dialog says it (see [Location](#6-location)).
3. **Only with a real location**, the day:
   - Header: arrow back ("Previous day"), the day, arrow forward ("Next day"). The day is "Today" or weekday, day and month, with the Hijri date below. Tapping it returns to today. There is no limit.
   - Six rows: symbol, name, Arabic name, time. Sunrise is in grey. The next prayer is bold with a green background and "Next" below its name.
4. **Only with a real location:** switch "Prayer reminders", footer "A notification at each prayer time, even when Daura is closed."
5. Section "Prayer": "Qibla", "Face the Kaaba".
6. "Update Location", footer "Umm al-Qura method, worked out on this iPhone from `<place>`. Your local mosque may differ by a few minutes." The place is "your location" when it has no name.

Arabic names: الفجر، الشروق، الظهر، العصر، المغرب، العشاء. Symbol colours: Fajr indigo, Sunrise and Asr orange, Dhuhr yellow, Maghrib pink, Isha purple.

The prayer tracker is **not** on this tab on iPhone; it is on Today.

### Rules

- "Next" shows only for today, and only if the next prayer is still today. After Isha, no row is marked.
- The marked row is checked every 30 seconds.
- Moving between days is by the arrows only.

### Android (suggestion)

`PullToRefreshBox`, a list, and `IconButton`s for the days; a date picker or swipe between days could be added. Say "this phone" instead of "this iPhone".
Adding a row for the prayer tracker here would give the `daura://tracker` link a natural place.

### Acceptance checks

- [ ] No location: card, message and Qibla row; no list and no reminders switch.
- [ ] After Isha: nothing marked today, and Fajr is not marked on tomorrow's page.
- [ ] Tapping the day returns to "Today" from any day.

### Source

[PrayerViews.swift](../../../ios/Daura/PrayerViews.swift) (`PrayerTimesView`, `PrayerKind.tint`)

---

## 8. Prayer reminders

### What it does and who sees it

One notification at each of the five prayers (not sunrise). One switch for the whole device, off at first, in two places: the Prayer tab ("Prayer reminders")
and Settings ("Prayer Reminders"). A child's profile can change it too.

### Workflow

1. Turn on. iOS asks for permission to notify (alert and sound).
2. Refused: the switch goes back off, and an alert shows. Title "Notifications are off", text "Prayer reminders need notifications. Allow notifications for Daura in Settings, then turn reminders on.", buttons "Open Settings" and "Not Now".
3. Allowed: all old reminders are removed and new ones planned.
4. Turn off: all planned reminders are removed.

### Rules

- Title: the prayer's name, such as "Fajr". Text: "It is time for Fajr." Default sound; there is no recorded adhan.
- Planned for **today and the next 6 days**, future times only: at most 35. Ids are `azan-0` to `azan-39`.
- Each fires at the **start of the minute** (seconds are dropped).
- They are planned again only at launch, when a location is found, and when switched on. If the app is not launched for 7 days, reminders stop.
- With no real location nothing is planned, even though the switch in Settings can be turned on.
- With the app open in front, iOS shows no banner, because the app does not ask for one.
- Tapping a reminder opens the app where it was.

### Data

`azan`: true or false. Default false.

### Android (suggestion)

- `POST_NOTIFICATIONS` is asked for when the switch is turned on. Use its own channel, "Prayer reminders", so that sound and importance can be changed in the system settings.
- Do not copy the 7-day batch. Plan the **next prayer only** with `AlarmManager.setExactAndAllowWhileIdle`; when it fires, notify and plan the next one. Add a daily WorkManager job as a safety net.
- Exact alarms: `SCHEDULE_EXACT_ALARM` is off by default for new installs. Check `canScheduleExactAlarms()`, explain, and open the system page. If refused, use `setAndAllowWhileIdle` and say reminders may be a few minutes late. Confirm Google Play's current rule before using `USE_EXACT_ALARM`.
- Plan again after: restart, app update, time change, zone change, exact-alarm permission change, a new location.
- Skip a reminder that arrives more than a few minutes late, for example after the phone was off.
- Show the notification with the app open too, and let a tap open the Prayer tab.
- If notifications are turned off later, show the switch as off, or with a warning. iOS leaves it on.
- Without a location, offer to set one, or plan from the time-zone estimate and say so. Do not leave a switch on that does nothing.

### Acceptance checks

- [ ] Reminders arrive in the right minute with the app closed, in Doze, after a restart, and after a zone change.
- [ ] They still arrive on day 8 without opening the app (better than iOS).
- [ ] Permission refused: the switch is off and the way to the settings page works.
- [ ] No reminder at sunrise.

### Source

[AppModel.swift](../../../ios/Daura/AppModel.swift) (`setAzan`, `renewAzan`) · [Theme.swift](../../../ios/Daura/Theme.swift) (`RemindersBlockedAlert`) · [FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) (`FamilyAlerts`)

---

## 9. Prayer tracker and streak

### What it does and who sees it

Tick the five daily prayers and keep a streak of full days. Everyone sees it on Today, in "Prayer Tracker" (the last two weeks) and in a widget. It works without a location.

### Screens

**Card on Today**

- Title: "`N` of 5 prayed", "All five prayed", or "Excused today".
- Before Fajr, also "Yesterday's prayers, until Fajr".
- A flame with "`N` day(s)", only when the streak is above 0.
- Five round ticks: the prayer's symbol when open, a check on green when prayed, 35% opacity when it is not time yet.
- Tapping the header opens the history.

**History, "Prayer Tracker"**

- "Current streak", "`N` day(s)", footer "Days in a row with all five prayers ticked."
- "Last two weeks": 14 rows, newest first, starting with the current prayer day. Each has the weekday, the date, five ticks without names, and a menu.
- Menu: "Mark as Excused" or "Remove Excused". An excused day shows "Excused" in place of the ticks.
- Footer: "Left to right: Fajr, Dhuhr, Asr, Maghrib, Isha. Use the menu to mark a day as excused, such as for a period or illness. It keeps your streak. Your prayers are saved only on this iPhone."

### Rules

| Rule | Detail |
|---|---|
| **The day turns over at Fajr** | Before today's Fajr, the day being tracked is yesterday. Isha prayed at 1 a.m. belongs to the day before |
| When a tick opens | At the prayer's start. Earlier it cannot be ticked. A prayer already ticked can always be unticked |
| Earlier days | All five are open for the 13 days before the current one |
| Late prayers | No difference between on time and late |
| Full day | All five ticked |
| Excused day | Keeps the streak, adds nothing, even with all five ticked. Its ticks are kept |
| Haptics | Selection on each tick; success when the count reaches 5 |

**Streak:**

```
total = 1 if the current day is full and not excused, else 0
go back one day at a time:
    excused  -> continue, add nothing
    full     -> add 1, continue
    else     -> stop
```

So today never breaks the streak: it shows yesterday's total until the fifth tick. There is no limit on length.

The card is checked again every minute. The date uses the Gregorian calendar and the phone's current zone. Times come from the saved location, or from the time-zone estimate.

### Data

Key `prayer.log`, in the storage shared with widgets. One entry per day:

```
"2026-12-20": ["fajr", "dhuhr"]
"2026-12-19": ["excused"]
```

Names: `fajr`, `dhuhr`, `asr`, `maghrib`, `isha`, `excused`, in the order they were ticked. A day with nothing left is removed. It is never synced or sent, and
there is **one log per device, not per person**.

### Android (suggestion)

- A Room table (date text, prayer, primary key on both) or DataStore. The widget runs in the same app, so both can use one repository; no app group is needed.
- Keep the date as `LocalDate` text, never as a moment, so that changing zone does not move old days.
- Bottom sheet or menu for "Mark as Excused". Ticks need a 48 dp touch area and spoken states: "Prayed", "Not ticked", "Not time yet".
- Think about whether health-related wording ("period or illness") belongs in Android's cloud backup; keep the log out of backup if it must stay on the phone.

### Acceptance checks

- [ ] At 00:30 with Fajr at 05:00: the card shows yesterday and Isha can be ticked for it.
- [ ] Days full, excused, full, today 3 of 5: streak 2. After today's fifth tick: 3.
- [ ] Marking a missed day as excused joins the days on both sides.
- [ ] Ticking in the widget shows in the app when it comes to the front, and the reverse.
- [ ] Asr cannot be ticked one minute before its time.

### Source

[PrayerTrackerViews.swift](../../../ios/Daura/PrayerTrackerViews.swift) (`TrackedDay`, `PrayerTrackerCard`, `StreakBadge`, `PrayerTick`, `PrayerHistoryView`) · [PrayerLog.swift](../../../ios/Shared/PrayerLog.swift) (`prayerDay`, `streak`, `toggleExcused`)

---

## 10. Qibla

### What it does and who sees it

A compass that shows which way to turn. Everyone, from the Prayer tab or the Today shortcut. Needs a real location.

### Screen

- A round card that turns with the phone: ticks every 5°, longer every 30°, N (red), E, S, W, and a small Kaaba at the Qibla bearing with a gold line to it. A fixed arrow at the top shows where the phone points.
- Text: "Turn right" or "Turn left" with "`N`° to the right" or "to the left"; or "You are facing the Qibla". Aligned turns the ring, the arrow and the text green.
- Three numbers: "Qibla" and "Heading" in degrees, "Kaaba" in km, all without decimals.
- "Hold your iPhone flat, away from metal and magnets."

### Workflow

1. Opening starts the compass; leaving stops it.
2. No location yet: "Finding your location…".
3. No location and an error: "Location needed", the message, "Try Again", and "Open Settings" if refused.
4. On reaching the Qibla there is one success haptic, and again each time it is reached.

### Rules

- Kaaba: 21.422487, 39.826206.
- Bearing from true north: `x = sin(Δlng) · cos(latK)`, `y = cos(lat) · sin(latK) − sin(lat) · cos(latK) · cos(Δlng)`, `bearing = (atan2(x, y) + 360) mod 360`.
- `turn = ((bearing − heading + 540) mod 360) − 180`. Above 0 is right. **Aligned when |turn| < 5°.**
- Distance: haversine with radius 6371.0088 km.
- Heading: true north when iOS has it, otherwise magnetic north. A new value for every 1° of change.

| Test place | Bearing | Distance |
|---|---|---|
| Karachi | 267.74° | 2800.1 km |
| London | 118.99° | 4793.8 km |
| New York | 58.48° | 10306.3 km |
| Jakarta | 295.15° | 7920.1 km |
| Oslo | 139.03° | 4850.6 km |

### Android (suggestion)

- Rotation-vector sensor for the heading, with `GeomagneticField` added to get true north; Android gives magnetic north. This is needed to match iOS.
- Correct for the screen's rotation, smooth the values, and always animate the short way across north (359° to 1°).
- Show a hint to move the phone in a figure of eight when accuracy is low, and a still picture with the bearing when there is no compass. iOS has neither.
- Use a little margin (for example, on under 5°, off above 7°) so that the haptic does not repeat at the edge.
- For TalkBack, announce turning and alignment, but not every degree. Keep the screen on while it is open.

### Acceptance checks

- [ ] The five bearings and distances match the table.
- [ ] Turning through north never spins the card the long way.
- [ ] Heading agrees with a real compass corrected to true north, within the sensor's accuracy.
- [ ] The sensor stops when the screen is left or the app goes to the background.

### Source

[PrayerViews.swift](../../../ios/Daura/PrayerViews.swift) (`QiblaView`, `QiblaDial`, `KaabaGlyph`, `Compass`) · [PrayerCalculator.swift](../../../ios/Shared/PrayerCalculator.swift) (`Geo`)

---

## 11. Learn hub

> **Learn Arabic** has a row of its own above the prayer group, for Myself only. See [07](07-learn-arabic.md).

### What it does and who sees it

A plain list that leads to everything for learning. A child, in a profile or on a connected device, sees only the places a parent
chose (Qaida, Nazra, Hifz) and **no "Prayer" section**; a section with no rows is left out. Everyone else sees all rows.
When profiles are on, the top bar has a button with
the name of the person ("Myself" or the child's first name) that returns to the profile screen.

### Screen

| Section | Row | Subtitle | Opens |
|---|---|---|---|
| "Start here" | "Noorani Qaida" نورانی قاعدہ, larger, with "أ ب ت" | Footer: "Learn to read Arabic letter by letter, with a recitation for every line." | Qaida home (other document) |
| "Qur'an" | "Nazra Quran" ناظرہ قرآن | "Practice Tilawat: listen, repeat and improve" | Nazra (other document) |
| | "Practice Hifz" حفظ قرآن | "Recite from memory and check each word" | Hifz (other document) |
| "Prayer and Sunnah" | "Duas" | "Daily duas with sound, meaning and source" | [Duas](#12-duas) |
| | "Hadith" احادیث | "Sahih and hasan, with sound and source" | [Hadith](#hadith) |
| | "Learn Salah" | "The prayer step by step" | [Learn Salah](#13-learn-salah-text-book) |

No loading, no network, no stored data.

### Android (suggestion)

Material 3 list items in cards. The profile button is an `AssistChip` or avatar in the top bar.

### Acceptance checks

- [ ] A child who learns only the Qaida sees one row: "Noorani Qaida". Duas, Hadith and Learn Salah are not shown.
- [ ] With profiles off there is no profile button. With profiles on, the button leaves to the profile screen without a check.

### Source

[LearnViews.swift](../../../ios/Daura/LearnViews.swift) (`LearnHubView`) · [ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`SwitchProfileButton`)

---

## 12. Duas

80 duas in 19 sets (54 from the Qur'an), in the look of Learn Salah: the sets, a set, and each dua on a page with its sound, pronunciation,
meaning (English, Roman Urdu or Urdu) and a Reference: ayah or hadith, and who graded it. Going on to the next marks a dua as read. Search
looks in every language, whatever the vowel marks. Everyone but a child, from Learn and the "Duas" shortcut.

- **Text:** `learn-duas.json`, made by `ios/tools/duas.py`; never edit it by hand. **A teacher has not checked the Arabic, meanings and grades yet.
  They must before a release.**
- **Sound:** the Qur'an from the chosen reciter (the one of Learn Arabic), the rest from clips in the app (`arabic/duas/`), Hamdan or Fatima.
  These are computer voices; permission to use them in a released app is still open.
- **Settings:** `dua.*`. On Android: `LearnDuas.kt` in `core/content`, `LearnDua*.kt` in `feature/prayer`.
- [ ] A hadith dua plays in flight mode; a dua from the Qur'an plays just its words. Turning the page stops the sound.

**Supporting Language** (Settings; `SupportLanguage.kt`): English, or Urdu, which shows the Urdu names beside the English ones in Learn, on Today
and in the lessons, and turns the translations of Learn Salah, Duas and Hadith to it. Choosing Urdu in any of those asks once whether to change the
setting.

### Hadith

100 short hadith in 16 sets, 81 of them from Bukhari and Muslim, on the same screens as Duas (`LearnBook.Hadith`): title, who told it, the Arabic, pronunciation,
meaning, and a Reference with the book, number and grade. Only sahih and hasan ones; in a set the strongest come first. Everyone but a child, from Learn.

- **Text:** `learn-hadith.json`, made by `ios/tools/hadith.py`; never edit it by hand. **A scholar has not checked the meanings, titles, pronunciation
  and clips yet. They must before a release.**
- **Sound:** clips in the app (`arabic/hadith/`), Hamdan or Fatima, computer voices like those of Duas.
- **Settings:** `hadith.*`, apart from those of Duas.
- **The search** is an icon, beside the tabs here and beside "Duas for every day" there. It opens a field with the keyboard; the cross closes it.
- **The green card** can be closed, in Duas and Hadith apart, and comes back after five days. The pronunciation is off until it is chosen.
- [ ] Reading a hadith changes nothing in Duas, and the other way round.

**Sihah Sitta**, the second tab: the six books complete, 34,178 hadith in Arabic, English and, but for 210, Urdu. `core/content/.../hadith/`, `HadithBookScreens.kt`.

- **The file** (16 MB) is the one of the iOS app, and how it is made is in [`ios/README.md`](../../../ios/README.md). It is downloaded once when Hadith is opened (with
  Data Saver only when the tab is opened), and checked by its SHA-256. `VERSION` and `CHECKSUM` in `HadithLibrary.kt` change together with those of iOS.
- **The search** has an index of the words, made on the phone. Android 10 has no FTS5, so the app brings its own SQLite (`androidx.sqlite:sqlite-bundled`).
- **Memory:** a low-cost phone gives the app 48 MB, and a search finds hadith in very many chapters. Never keep more than one chapter unpacked.
- [ ] Search "patience" in Sihah Sitta, open a result, and go back: on Android 10 too.
- [ ] In flight mode the tab says that the download did not finish, and "Try Again" gets it later. What was downloaded is read and searched in flight mode.

### The earlier list

Where Ask AI opens a dua, and all that a child's view can reach.

### What it does and who sees it

22 duas with Arabic, pronunciation, meaning and source. Everyone, from Learn or the Today shortcut. Works offline. No audio and no favourites.

### Screen

- Title "Duas"; a search field that is always visible, "Search duas"; a row of chips, one chosen at a time:
  All, Morning & evening, After salah, Mosque, Home, Food, Travel, Sleep, Knowledge, From the Qur'an.
- Each dua: title; a badge such as "3 times" when it has one; Arabic; pronunciation in italics; meaning; source.
- Long-press: "Copy" (Arabic, new line, meaning) and "Share" (title, blank line, Arabic, blank line, meaning, new line, "— source"). Text can also be selected.
- Nothing found: the system's standard "no results" page with the words searched for.

### Rules

- Search looks in the **title and meaning only**, ignoring capitals, inside the chosen category. It does not look in the Arabic, pronunciation or source.
- Order is the order in the file. The category and search are not remembered.

### Data

`duas.json`: a list of objects with `title`, `category`, `arabic`, `translit`, `meaning`, `source`, and in two of them `times` ("3 times", "7 times"). Titles are unique and serve as ids.
Per category, in the order of the chips: 4, 3, 2, 3, 3, 1, 2, 2, 2.

### Android (suggestion)

Material search bar, `FilterChip` row, `LazyColumn`. Offer Copy and Share as visible buttons or a menu, since long-press also selects text.

### Acceptance checks

- [ ] "eating" with All finds the duas about eating; the same search under Travel shows no results.
- [ ] Shared text matches the format above, with the Arabic unbroken.

### Source

[PrayerViews.swift](../../../ios/Daura/PrayerViews.swift) (`DuasView`, `Dua`) · [duas.json](../../../ios/Daura/Resources/duas.json)

---

## 13. Learn Salah: text book

### What it does and who sees it

A book about the prayer with pictures, in **11 chapters and 64 short lessons**, in English, Roman Urdu or Urdu. Everyone, from Learn or
the "Salah" shortcut. Works offline.

### Screens

1. **"Learn Salah"**: the cover with the hadith and how much was read; "Start here" or "Continue", the lesson to go on with; the chapters.
2. **A chapter**: its lessons, with how many points, duas and pictures each has, and a tick on the ones read. A chapter of one lesson opens it.
3. **A lesson**: numbered points, duas in Arabic with pronunciation and meaning, pictures and footnotes. Swipe, or "Previous" and "Next Lesson".
   The last two lessons are the pictures of the whole prayer, side by side.
4. **The menu**, on each: language, pronunciation, pictures and notes on or off, mark as read, "Start the Book Again".

### Rules

- Going on to the next lesson marks the one before as read. What was read, the lesson opened last and the choices are kept on the phone
  (`salah.*` in the settings).
- The lessons are the book's own headings, given shorter names and put together where they are only a line long: `SalahBook.kt`, the same as
  `SalahBook` on the iPhone. A lesson's id is its page and place in the printed book, such as `24.2`.
- `<red>` is shown in gold and bold, `<b>` and `<i>` as they are, `<ar>` in the Arabic font. `(3)` after a word is a footnote below the lesson.
- Urdu is laid out from the right in Noto Nastaliq Urdu, which comes with the app (`core/design/src/main/assets`).

### Data

`salah.json`: `chapters` and `pages`, by page number, each with `ur` (Urdu) and `roman` (Roman Urdu), and `salah-en.json` with the English by
the Roman text. Pictures are named `.png` in the file but are `.jpg` in the folder `salah/`.

### Acceptance checks

- [ ] All 64 lessons open in all three languages, no tag such as `<red>` is visible, and the pictures show.
- [ ] After the last lesson, the book offers what was passed over.
- [ ] With the largest text, and in Urdu, nothing is cut off.

### Source

[SalahViews.swift](../../../ios/Daura/SalahViews.swift) · [salah.json](../../../ios/Daura/Resources/salah.json) · Android: `core/content/prayer/SalahBook.kt`, `feature/prayer/Salah*.kt`

---

## 14. Learn Salah: 2D animation (hidden)

**Not visible to anyone on iOS now.** The code is complete, but `SalahView.showsAnimation` is false. **Android (suggestion):** leave it out of the first release, and decide first whether it comes back.
This section holds enough to plan it.

### What it does

Four lessons in which a drawn figure moves from step to step, with instructions in three languages and optional reading aloud. The steps follow the Hanafi school.

| Lesson | Subtitle | Steps |
|---|---|---|
| "Wudu" | "Getting ready for prayer" | 10 |
| "2 Rak'ahs" | "Fard of Fajr" | 26 |
| "3 Rak'ahs" | "Fard of Maghrib" | 34 |
| "4 Rak'ahs" | "Fard of Dhuhr, Asr and Isha" | 41 |

**Order in a prayer**

1. First rak'ah: `stand`, `niyyah`, `takbeer`, `sana`, `taawwuz`. Later ones: `rise`.
2. `fatiha`; then `surah`, only in the first two rak'ahs.
3. `ruku`, `qauma`, `sajdah1`, `jalsa`, `sajdah2`.
4. After the second rak'ah of 3 or 4: `tashahhud_first`.
5. At the end: `tashahhud_last`, `durood`, `dua`, `salam_right`, `salam_left`, `after`.

### Screen

- The figure, with "Rak'ah N" at the top left. Numbered gold dots mark things to check on the body; tapping one shows its text. Dots are hidden while playing or sliding. Points marked `men` are left out for a woman or girl.
- A language strip: English, اردو, Roman Urdu. Then the step's title, a tag (Fard, Wajib, Sunnah, Condition), how many times, the instruction, and "Common mistake" when there is one.
- One card for each recitation: Arabic, pronunciation, meaning (Urdu in Urdu, otherwise English), source.
- At the bottom: a slider over the steps, previous, "N of M", play or pause, read aloud, next.
- A menu for the person: Man, Woman, Boy, Girl. Women's instructions and poses are used where they differ.

### Rules

- Playing: at least 3 seconds per step, and until reading aloud is finished. It stops at the last step; play from there starts again. The screen stays on while playing.
- A move takes 1.1 seconds, easing in and out. A jump of several steps moves only from the neighbouring step. With reduced motion there is no movement.
- "Times": 1 is "Once"; 3 is "3 times"; in wudu for a fard step, "3 times is sunnah". In a prayer the number is shown on the tasbeeh only.
- Read aloud is off at first, starts 0.5 seconds after a step settles, and pauses the Qur'an player. It reads the title, the instruction and the mistake, **never the Arabic**.
- English uses the phone's voice (British or American, a man's voice if there is one, 90% speed, 0.35 seconds between sentences).
- Urdu **and Roman Urdu** use recorded clips. If they cannot be downloaded, a Hindi voice reads the `spoken` text.

### Voice clips

`https://audio.mujassir.com/salah/ur-1/<name>.m4a`, 74 names, about 1 MB in all. Names: `<step id>-title`, `<step id>-text`, `<step id>-women`, `<step id>-mistake`, and `mistake-title`.
Each is downloaded on first need, checked for `ftyp` at byte 4, and kept outside backups in `SalahVoice/ur-1`. The clips of the next step are fetched early.

### Figure

A side view facing right, in a square from 0 to 1 with the ground at 0.92. A pose is a set of joint angles (0° ahead, 90° up), so limbs bend and never stretch.
The face is left blank on purpose.

- Lengths: shin 0.19, thigh 0.20, torso 0.29, neck to head 0.095, upper arm 0.15, forearm 0.145, foot 0.06. The shoulder is 0.035 below the neck. The hands are placed by working back from a target point.
- Between poses, each angle turns the short way, and the figure is lifted if any part would pass below the ground.
- Wudu steps have two poses and swing between them in a 3.2-second cycle: rest, move, rest, move back, a quarter each.
- Children are drawn at 76% with a head 1.28 times larger. Wudu is zoomed 1.3 times (1.16 for children).

The exact poses, colours and shapes are in `SalahPose.named`, `SalahPose.wudu`, `SalahPerson` and the drawing functions of `SalahFigure`; port them number by number to a Compose `Canvas`.

### Data

- `salah-steps.json`: `recitations` (21, by id: `title`, `ar`, `translit`, `en`, `ur`, `source`), `wudu` (10 steps), `prayer` (20 steps). A step has `id`, `pose`, `title`, `text`, `say` (recitation ids), `points` (`at`, `en`, `ur`, `ro`, optional `men`), and optional `women`, `tag`, `times`, `mistake`. Texts have `en`, `ur`, `ro` and often `spoken`.
- Settings: `salah.language` (`en`, `ur`, `ro`; default `en`), `salah.person` (`man`, `woman`, `boy`, `girl`; default `man`), `salah.aloud` (default false).

### Android (suggestion)

`Canvas` with `Animatable`, `TextToSpeech` for English, and Media3 for clips. Android may have an Urdu voice on some phones; the clips are still the safer choice.

### Acceptance checks (if built)

- [ ] The four lessons have 10, 26, 34 and 41 steps, and the third and fourth rak'ahs have no surah step.
- [ ] Moving quickly through steps does not start a sentence for each one.

### Source

[SalahAnimationView.swift](../../../ios/Daura/SalahAnimationView.swift) (`SalahLesson`, `SalahLessonView`, `SalahSteps`) · [SalahFigure.swift](../../../ios/Daura/SalahFigure.swift) (`SalahPose`, `SalahPerson`, `SalahFigure`) · [SalahVoice.swift](../../../ios/Daura/SalahVoice.swift) (`SalahVoice`, `SalahClips`) · [salah-steps.json](../../../ios/Daura/Resources/salah-steps.json)

---

## 15. Settings

### What it does and who sees it

The fifth tab, one page. What a person sees depends on who is using the app:

| Section | No profile, Myself | Child's profile | Connected device |
|---|---|---|---|
| "Profile" | Only in Myself | Yes | No |
| "Account Setup" | Yes | Behind the lock, in "For Parents" | Yes, "Connected to a parent" |
| "Lesson Setup" | Not here | Behind the lock, in "For Parents" | Not here |
| "Recitation Checking" | In "Qur'an" | Behind the lock, in "For Parents" | In "Qur'an", **not locked** |
| Everything else | Yes | Yes | Yes |

### Screen, from top to bottom

1. **"Profile"**: who is using the app, and "Switch Profile", which goes to the profile screen.
2. **"Account Setup"**, with a line on the current state: "Connected to a parent", "One more step" (consent is still missing), "Just me", "You and 3 children on this iPhone", or "You and 3 children, 1 on their own device". Opens the family document's screen.
   In a child's profile instead: **"For Parents"** with "Account Setup", "Lesson Setup" and "Recitation Checking", each with a lock symbol when the lock is on.
3. **"Appearance"**: System, Light, Dark. Applies at once.
4. **"Qur'an"**:
   - "Recitation Checking": other document.
   - "Tajweed Colours", On or Off: [reading](02-quran-reading-audio.md#tajweed-colours).
   - "Arabic Font", with the current choice.
   - "Offline Recitations": other document.
5. **"Prayer"**: "Prayer Reminders" switch, see [Prayer reminders](#8-prayer-reminders); "Location" with the place name, tap to update. Footer: "Tap Location to update it for prayer times and the Qibla.", or the location problem in red with "Open Settings" when refused.
6. **"About"**: "What's New", "Support" (opens <https://mujassir.com/daura-ilmiyah/support/> in the browser), "Privacy", "Terms of Service", "Check for Updates" with the version and build, such as "1.1.2 (7)".
7. "Daura" and "Daura-e-Ilmiyah Shariyah" at the bottom.

### Locked settings

With the lock **off**, the three rows show an arrow instead of a lock and open at once, still as a visit. With the lock **on**:

1. Tap a locked row. The parent's check opens and starts by itself: "For parents", "Unlock", "Cancel".
2. Passed: the setting opens for **this visit only**, with "Done". Planning is allowed until it closes.
3. Cancelled: back to Settings, nothing changed.
4. More than 60 seconds in the background ends the visit.

### Arabic Font

A list of the fonts that the phone has, each with its name, description and the Bismillah at size 28, with a check on the chosen one. Footer: "Used for all Arabic text in the app. The 15- and 16-line mushafs always use Indo-Pak, as in print."

| Key | Name | Description | On Android |
|---|---|---|---|
| `indopak` (default) | "Indo-Pak" | "As in mushafs from Pakistan and India" | Bundled |
| `madinah` | "Madinah Mushaf" | "As in the Madinah Mushaf and Quran.com" | Bundled |
| `mishafi` | "Mishafi" | "Calligraphic, like a printed mushaf" | Not available |
| `geeza` | "Geeza Pro" | "Clear and traditional" | Not available |
| `nile` | "Al Nile" | "Rounded and open" | Not available |
| `damascus` | "Damascus" | "Modern and light" | Not available |
| `system` | "System" | "iPhone's own Arabic font" | The phone's own font |

A saved choice that the phone does not have falls back to Geeza Pro; an unknown one to Indo-Pak.

### Check for Updates

Asks `https://itunes.apple.com/lookup?bundleId=com.mujassir.daura` and compares version numbers. A spinner shows meanwhile. Answers: "Version X is available on the App Store. You have Y.",
"You are up to date. Daura Y is the latest version." (also when there is no listing), or "Could not check for updates." with the reason. It has no button to open the store.

### What's New, Privacy, Terms

- **What's New:** fixed lists for 1.1.2, 1.1.1, 1.1.0 and 1.0.0. Version 1.1.2 has "Profiles on one device" and "Just their own lessons". The "Family" item (1.1.1) shows only when the build has a family service.
- **Privacy:** "Read the Full Privacy Policy" (opens <https://mujassir.com/daura-ilmiyah/privacy/> in the browser), then fixed text on: no ads or analytics; location; recitation checked on the phone; camera; Apple speech recognition; search words sent to Daura's server; download sources; data kept on the phone; the parent's lock; and, with a family service, seven paragraphs on what is kept on the server and how to delete it.
- **Terms:** "Read the Full Terms" (opens <https://mujassir.com/daura-ilmiyah/terms/>), four short paragraphs, then "Sources and credits", and "Licences" read from `recite-license.txt`, `uthmanic-hafs-license.txt` and `islam-basics-license.txt`.

### Data

`appearance` (`system`, `light`, `dark`; default `system`), `arabic.font`, and `azan`.

### Android (suggestion)

- Theme with `UiModeManager.setApplicationNightMode`, so that the start screen follows it too.
- Offer three fonts: Indo-Pak, Madinah Mushaf, and a bundled plain Naskh. Read unknown keys as Indo-Pak.
- Replace Check for Updates with Google Play's in-app updates, or a row that opens the Play listing. Do not call Apple's address.
- The parent's check is `BiometricPrompt` with the phone's screen lock as fallback; see the profiles document.
- **Write the Privacy, Terms and What's New texts again for Android.** The iOS text names Apple, Face ID, iOS and iPhone. It must match the Play Data safety form.
- Follow Android's per-app language setting once there is more than one language.

### Acceptance checks

- [ ] Each column of the table above, checked with a real profile and a connected device.
- [ ] Dark is kept after a restart, with no light flash at start.
- [ ] Changing the font changes the duas, the verse and the Hijri date, and not the 15- and 16-line mushafs.
- [ ] With the lock on, a row under "For Parents" never shows its content before the check passes.
- [ ] No text on any screen says iPhone, iOS, Apple or Face ID, except where it is about an iPhone in the family.

### Source

[SettingsViews.swift](../../../ios/Daura/SettingsViews.swift) (`SettingsView`, `Appearance`, `ArabicFontPicker`, `WhatsNewView`, `PrivacyView`, `TermsView`, `Credits`, `StoreLookup`) · [ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`ProfileSection`, `LockedSettingView`, `ParentGate`) · [Theme.swift](../../../ios/Daura/Theme.swift) (`ArabicFont`)

---

## 16. Widgets

Phase 6 in the plan.

### What it does and who sees it

Six widgets. They work without opening the app, from data the app saved last. Until the app was opened once they say "Open Daura to set up".

| Widget | iOS sizes | Shows | Tap opens |
|---|---|---|---|
| "Prayer Times": "The next prayer with a countdown, and today's times." | Small, medium, lock screen (round, rectangle, line) | Next prayer without sunrise, its time and time left. Medium adds the five times | Prayer tab |
| "Salah Tracker": "Tick off today's prayers and keep your streak." | Small, medium, large, lock screen (round, rectangle) | Count, streak, ticks. Large adds Arabic names and times | Prayer tab |
| "Qur'an": "Carry on reading, or listen from where you stopped." | Small, medium | Last reader and place, or what is playing; reciter; play or pause | Qur'an tab |
| "Learning": "Your progress in the Noorani Qaida, Nazra and Hifz." | Small, medium | Small: Qaida page and bar. Medium: Qaida, Nazra (last surah), Hifz ("N ayat memorised") | Learn tab; in medium each part has its own link |
| "Verse of the Day": "A new ayah each day, with its meaning." | Small, medium, large, lock screen (rectangle) | Small and lock screen: the translation only. Others: Arabic and the translation. It is English, or Urdu with that [supporting language](#12-duas) | Today |
| "Qibla": "The direction of the Qibla from true north." | Lock screen (round, line) | Fixed bearing and one of 8 directions, such as "268° W". **Not a live compass** | Prayer tab |

### Actions without opening the app

- **Tick a prayer:** medium and large tracker only. The same rules as in the app: not before its time. The small one has no ticks to tap.
- **Play or pause:** runs in the app. If nothing is playing, it starts from where reading stopped, as on Today.

### When they update

1. At every prayer time (sunrise too) for the next 24 hours, and at midnight for the verse.
2. When the app saves new data that differs from the last: place, reading, recitation state, a new ayah while playing (not each word), Qaida page, practice.
3. When a prayer is ticked, in the app or a widget.

### Profiles

The Learning widget follows the person:

- Choosing: nothing personal (page 0, no surah, 0 ayat).
- Child's profile: the child's Qaida page, the surah of the next planned Nazra lesson (or else Hifz), and the ayat passed in Hifz.
- Otherwise: the parent's own practice.

The tracker, place and reading place are the same for everyone.

### Data

Shared storage `group.com.mujassir.daura`: `widget.snapshot` as JSON, and `prayer.log`.

```
place    { latitude, longitude, name, isEstimate }
quran    { reader, place, reciter, state: idle|loading|playing|paused, playing? }
learning { qaidaPage, qaidaPages (39), qaidaStarted, surah?, memorised }
```

Prayer times are worked out by the widget itself from the place. "Qur'an" memorised total: the ticked ayat of all 114 surahs.

### Android (suggestion)

- Glance with one repository shared with the app; no snapshot file is required, but do not load the Qur'an text in a widget update.
- Update at the next prayer time and at midnight with an alarm, together with the reminders' planning. Do not rely on `updatePeriodMillis`, which cannot be under 30 minutes. For a running countdown use a `Chronometer` through `AndroidRemoteViews`, or show only the time.
- Tick: `actionRunCallback`. Play: start or control the Media3 session service; check the rules for starting audio from the background.
- Give each widget resizable sizes instead of iOS families, preview images, and light, dark and Daura colours. The lock-screen forms have no direct match; check what One UI 9 allows, and offer the Qibla on the home screen instead.
- Bundled Arabic fonts are hard to use in widgets. Draw the Arabic verse to a picture with a spoken description if the system font is not good enough. iOS uses the system font there.
- Make links open the real screen, as in [Links into the app](#links-into-the-app).

### Acceptance checks

- [ ] The prayer widget moves to the next prayer within a minute with the app closed, and after a restart.
- [ ] Ticking from the widget changes the count, the streak and the app.
- [ ] Before Fajr the tracker widget says "Yesterday's prayers, until Fajr" (medium, large).
- [ ] On the profile screen, the Learning widget shows nothing of the last person.

### Source

[DauraWidgets.swift](../../../ios/DauraWidgets/DauraWidgets.swift) (`DauraEntry`, `DauraProvider`, `OpenAppPrompt`) · [PrayerWidgets.swift](../../../ios/DauraWidgets/PrayerWidgets.swift) · [MoreWidgets.swift](../../../ios/DauraWidgets/MoreWidgets.swift) · [WidgetIntents.swift](../../../ios/Shared/WidgetIntents.swift) · [WidgetSync.swift](../../../ios/Daura/WidgetSync.swift) · [SharedStore.swift](../../../ios/Shared/SharedStore.swift) (`WidgetSnapshot`, `Qibla`)

---

## 17. Downloads helper

### What it does

Shared by features that download files, including the Salah clips. No screen of its own. It downloads one file with progress from 0 to 1, accepts only HTTP 200, and moves the file
to a temporary place. It does not resume, repeat or check a checksum; callers check the content themselves. Folders for downloaded files are kept out of backups.

### Android (suggestion)

One downloader with resume, checksum and a write to a temporary name before renaming, as the plan asks. Keep files in `noBackupFilesDir`, or exclude their folder in the backup rules.

### Acceptance checks

- [ ] A download cut off half way never leaves a file that looks complete.
- [ ] A Wi-Fi sign-in page answering with 200 is not saved as audio.

### Source

[Download.swift](../../../ios/Daura/Download.swift) (`Download.file`, `Download.makeFolder`)

---

## 18. Stored data

Only the keys that these screens own or read. iOS keeps them in UserDefaults; nothing moves from iOS to Android.

| Key | Type | Default | Used by |
|---|---|---|---|
| `tab` | Text (scene) | `today` | Shell |
| `appearance` | Text | `system` | Settings |
| `arabic.font` | Text | `indopak` | All Arabic |
| `place.lat`, `place.lng`, `place.name` | Numbers, text | None | Prayer, Qibla, widgets |
| `azan` | True or false | false | Reminders |
| `today.layout`, `today.prayerSize`, `today.lastOpened` | Text, text, date | See [Today](#3-today) | Today |
| `prayer.log` | Map of day to list | Empty | Tracker, widget |
| `widget.snapshot` | JSON | None | Widgets |
| `salah.language`, `salah.person`, `salah.aloud` | Text, text, true or false | `en`, `man`, false | Hidden animation |
| `qaida-page`, `qaida-started` | Number, true or false | 0, false | Read here; owned by the Qaida |
| `quran.lastReader`, `flowing.surah`, `flowing.ayah`, `mushaf.<kind>.page`, `listen.place` | Text, numbers | None | Read here; owned by reading |
| `recite.lastSurah`, `hifz.ayat.<surah>` | Number, text list | None | Read here; owned by Nazra and Hifz |
| `profiles.on`, `profiles.locked` | True or false | false, false | Owned by profiles |

**Network addresses used by these screens:** `itunes.apple.com/lookup` (update check) and `audio.mujassir.com/salah/ur-1/` (hidden animation). Everything else here works offline, except looking up a place name.

**Android (suggestion):** Preferences DataStore for settings, Room for the prayer log. Names need not match iOS.

---

## 19. Open points

Things that look like mistakes, gaps or choices. None were changed on iOS.

**Look like bugs or gaps**

| No. | Point | Where |
|---|---|---|
| 1 | Reminders are planned for 7 days, and only again at launch, when a location is found, or when switched on. Returning to an app that was still in memory does not renew them, so they can run out | `AppModel.renewAzan`, `RootView.task` |
| 2 | "Prayer Reminders" in Settings can be on with no real location. Nothing is planned and nothing says so | `renewAzan` |
| 3 | Reminders do not show while the app is open in front, because the notification handler does not ask for them | `FamilyAlerts` |
| 5 | The saved place is never refreshed by itself, so a traveller sees the old city's times | `RootView.task` |
| 6 | Where Isha falls after midnight (Oslo in June, 00:13), between midnight and Isha the card treats that Isha as "now", and the list goes straight to Fajr | `PrayerSpan`, `PrayerCalculator.next` |
| 7 | Widget and tab links to the tracker, Qibla, Qaida, Nazra and Hifz open only the tab on iPhone. The Prayer tab has no tracker | `AppTab.init(_:)` |
| 8 | On a connected device, "Recitation Checking" is open to the child, while in a child's profile it is behind the parent's lock | `SettingsView` |
| 9 | After Isha, the medium prayer widget marks **today's** Fajr row as next, beside tomorrow's time. Before Fajr its list shows yesterday's times | `PrayerTimesView.medium` (widgets) |
| 10 | When a day is excused on the Today card, the title changes but the ticks stay active. In the history they are hidden | `PrayerTrackerCard` |
| 11 | Two slightly different Kaaba positions: 21.422487, 39.826206 in the app and 21.4225, 39.8262 in the widget. The difference does not matter; use one | `Geo`, `Qibla` |

**Need a decision**

| No. | Question |
|---|---|
| 12 | **Decided: [A1](README.md#7-agreed-android-rules).** The prayer log, the streak, the Today layout and the reminders are shared by everyone on the device. A child who ticks a prayer changes the parent's streak. Should Android keep one log per person? |
| 13 | **Decided: [A2](README.md#7-agreed-android-rules).** Isha is 90 minutes after Maghrib all year. The Umm al-Qura calendar uses 120 minutes in Ramadan. Keep the iOS rule so both apps agree, or change both? |
| 14 | **Decided: [A2](README.md#7-agreed-android-rules).** There is no choice of method, no Hanafi Asr, no adjustment in minutes, and no rule for the far north. Is that acceptable for the first Android users? |
| 15 | The card says "NEXT Sunrise", while the list, the reminders and widgets skip sunrise. Keep both? |
| 16 | **Decided: [A4](README.md#7-agreed-android-rules).** The text book follows al-Albani's book on the Prophet's prayer, while the hidden animation follows the Hanafi school. Which one should Android lead with, and may the book and its pictures be distributed on Google Play? The credits do not name the book |
| 17 | **Decided: [A4](README.md#7-agreed-android-rules).** Does the hidden 2D animation come back? If not, its files can be left out of the Android build |
| 18 | Should the text book show the Urdu script, footnotes and red emphasis that are in the file but not shown on iOS? |
| 19 | Lock-screen widgets: which forms does One UI 9 allow on the target phones? To be tested |

---

## 18. Ask AI

### What it does and who sees it

A question in one's own words, typed or spoken, in English, Roman Urdu, Urdu or Arabic. The app shows the ayat, hadith, duas and lessons that cover
it, and a tap opens the exact place. **The AI only names places; every word shown is the app's own.** The service is in
[`search/`](../../../search/README.md). On Android it is the module `feature:ask`; the address is `daura.askApiUrl` in `gradle.properties`,
and without one the app searches by words.

### Rules

- **Asked first.** Before the first question a sheet says what is sent and to whom. "Search Without AI" searches by words. The menu turns it on and off.
- **Sent:** the question (300 characters at most), a random number for the phone, the last two questions with the places found for them, and, for
  "Show More", the places already shown. For hadith also short pieces of those found on the phone. Nothing else.
- **Hadith:** the service gives words to search with, the phone looks for them in its six books, and the AI chooses among what was found (`/v1/hadith`).
  Only sahih and hasan. If it does not answer, the best by words. "Bukhari 52" needs nobody. Without the books a card offers the download.
- **Known without asking:** an ayah by its number (2:255), and three or more words of the Qur'an, whatever their spelling and vowels.
- **By words** (`AskLibrary`): titles count three times as much as texts, and rare words more than common ones. Also when the service cannot be
  reached or the day's limit is used up; a line says so. An adult's words also go to Daura's own server, which finds them in translations.
- **A child's view** is named "Search", never uses a server, and finds only what is in the places a parent chose.
- **Voice** is the phone's own speech recognition (`SpeechRecognizer`), in English, Urdu or Arabic. Not every phone has all three; it then says so.

### Acceptance checks

- [ ] Nothing is sent before "Allow".
- [ ] "Where does the Qur'an speak about patience?", then "and in hardship?" as a follow-up, then Show More.
- [ ] In flight mode the results are by words, with the line that says so.
- [ ] A child finds a Qaida lesson, but no dua or hadith, and no request leaves the phone.
- [ ] Asking by voice in each language, and with the microphone refused.

### Source

[AskView.swift](../../../ios/Daura/AskView.swift) · [AskPlaces.swift](../../../ios/Daura/AskPlaces.swift) · [AskService.swift](../../../ios/Daura/AskService.swift)
