# Daura for Android: plan

A new, fully native Android app with the features of the iPhone app in [`ios/`](../ios/README.md). What each feature does,
step by step, is in [`docs/features/`](docs/features/README.md), with a checklist for each phase below and the
[agreed Android rules](docs/features/README.md#7-agreed-android-rules). They describe iOS version 1.1.2.

- **Application id:** `com.mujassir.daura`, the same as iOS
- **Language and UI:** Kotlin and Jetpack Compose. No WebView screens, no Capacitor
- **Separate from** the Capacitor app in `mobile/` (`org.dauraeilmiyah.shariyah`). Both can be installed at once, and
  nothing moves from one to the other by itself
- **First release:** the latest Samsung Galaxy S phones only. Other phones, tablets and foldables come later, in phase 8

## Target phones and quality bar

| | Phones | Role |
|---|---|---|
| **Built and tuned for** | Galaxy S26, S26+ and S26 Ultra | Every target below is measured on these |
| **Also checked** | Galaxy S25 series | Must work well before release |
| **Not in the first release** | Other Android phones, tablets, foldables | Phase 8 |

The S26 phones have 12 GB of memory or more, 120 Hz screens, and run Android 17 (One UI 9). The Ultra uses a Snapdragon
chip while the S26 and S26+ use Samsung's Exynos in many regions, so **test on one phone of each chip**.

**As solid as iOS means these numbers, on a release build:**

| Measure | Target |
|---|---|
| Scrolling, page turns and animations | 120 frames a second: 99% of frames ready within 8.3 ms, no visible stutter |
| Cold start to a usable Today screen | Under 500 ms |
| Opening a saved mushaf page | Under 100 ms |
| One recitation check | Under 50 ms for 95% of checks (the iPhone 17 Pro takes about 13 ms) |
| Tapping a downloaded word or letter to sound | Under 100 ms |
| A 30-minute lesson | No slowdown from heat, no growing memory use |
| Stability | At least 99.8% of sessions without a crash, and no "app not responding" in testing |

These are starting targets. Phase 0 measures the same actions on the iPhone app, and the stricter number is kept.

## 1. Decisions

| Topic | Choice | Why |
|---|---|---|
| Minimum Android | 10 (API 29) | Tried on an Android 10 emulator. Android 8 and 9 need more changes. Before Android 12 the app is always light |
| Target Android | 17 (API 37) | What the target phones run. Google Play requires at least 36 |
| Design | Standard Material 3 components with Daura's colours, type and shapes | Feels like Android, looks like Daura |
| State | `ViewModel` + `StateFlow`, one-way data flow | Closest to the iOS `@Observable` stores |
| Storage | Room for lessons, attempts and sync; DataStore for settings; files for audio and video | iOS keeps JSON files; Room makes history and sync queries simpler |
| Network | Ktor or OkHttp with `kotlinx.serialization` | Settle in phase 0 |
| Injection | Hilt | Standard, works with WorkManager |
| Audio | Media3 (ExoPlayer and `MediaSessionService`) | Background play, lock screen, headset buttons |
| Recitation model | ONNX Runtime for Android | The model is already published as ONNX, and `recite/` runs it that way |
| Widgets | Glance | Compose-style widgets |
| Background work | WorkManager; AlarmManager for prayer reminders | |

Pin the newest stable library versions when the project is created. They are not listed here because they would go out of date.

## 2. What is reused

**As it is**

- Mushaf text and layouts, Qaida pages and marks, duas, Salah steps and clips, reciter sounds (`ios/Daura/Resources`,
  about 19 MB)
- Qaida recitations (`audio.mujassir.com/qaida`), downloaded on first play
- Quran.com, QuranEnc and EveryAyah sources
- The family service in `family/`, with the additions in section 5

**Rewritten in Kotlin, with the same behaviour**

- `ReciteEngine`: 8 files. `Ear` and `VoiceGate` use Apple's Accelerate, so their signal processing is written again
- Prayer times, prayer log, Qibla, lesson planners, scoring, quizzes and sync rules

**Keep one copy of the content.** Move the shared resource files to a neutral folder such as `content/` that both apps
build from, or have Gradle copy them from `ios/Daura/Resources`. Start with the copy: it does not touch the iOS project.

## 3. Project layout

```
android-native/
├── app/                 Application, navigation, dependency wiring
├── core/
│   ├── design/          Theme, components, motion, haptics, Arabic text
│   ├── data/            Room, DataStore, downloads, API clients
│   ├── audio/           Player, microphone, recording
│   └── content/         Mushaf, Qaida, duas, Salah files and their readers
├── recite-engine/       Pure Kotlin: following, rules, scoring. No Android imports
├── recite-model/        ONNX Runtime, model download
├── feature/             today, quran, qaida, practice (Nazra + Hifz), prayer, arabic, family, settings
├── widgets/             Glance
└── benchmark/           Startup, scrolling, recitation speed
```

## 4. Look and feel

**Identity.** Deep green `#1F6438`, warm gold `#A2761C`, paper `#F6F4EF`, with the dark-mode values from
`ios/Daura/Theme.swift`. Colours taken from the wallpaper stay off by default, because green, brown and red carry
meaning in recitation marks. Never rely on colour alone: pair each mark with a shape or icon.

**Standard Android first.** Use Material 3 components for bars, sheets, dialogs, lists, pickers and menus. Custom drawing is
only for what Android has no component for: mushaf and Qaida pages, recitation marks, the Qibla and the Salah figure. Do
not copy iOS controls or gestures; copy what the feature does.

**Navigation.** Five places, as on iOS: Today, Qur'an, Learn, Prayer, Settings, in a standard bottom bar. The first release
is designed for phones held upright, plus landscape for the mushaf. Screens still have to survive rotation, split screen
and DeX without breaking, but have no special large-screen layout yet.

**Native interactions**

| Where | Interaction |
|---|---|
| Everywhere | 120 Hz motion, edge-to-edge, predictive back, shared-element transitions, haptics, light and dark |
| Today | Long-press and drag to reorder cards; live countdown to the next prayer |
| Mushaf | Right-to-left page swipes, larger lines in landscape, tap a word to play, long-press for actions, controls that hide while reading |
| Player | Mini-player that expands into a full sheet; media notification and lock-screen controls |
| Qaida | Pinch to zoom, letters that respond to touch, page turns that follow the finger |
| Practice | Words that take their colour as they are recited, a live microphone level, stars and a restrained celebration on a pass |
| Prayer | Compass that moves smoothly and ticks when it meets the Qibla; prayer ticks with haptics |
| Settings | System pickers, per-app language support, themed app icon |

**Standards.** TalkBack labels in English and Arabic, 48 dp touch targets, text up to 200%, "Remove animations"
respected, and the performance targets above.

## 5. Work outside the Android app

These block Android features and are easy to miss.

| Change | Where | Detail |
|---|---|---|
| **Android notifications** | `family/src/push.ts`, `push_tokens` table | The service sends only through Apple. It also lowercases tokens and accepts only hexadecimal ones, so it would reject Firebase tokens. Add a provider column, validation per provider, and Firebase sending |
| **Google sign-in** | Google Cloud, `family/wrangler.jsonc` | Create Android and Web OAuth clients. Add the Web client id to `GOOGLE_CLIENT_IDS`; the Android app requests its token for that id |
| **Parents who use Apple sign-in** | Family sign-in | The service joins accounts by verified email, so Google or an emailed code reaches the same family. This fails for parents who chose Apple's "Hide My Email". Let them join as a second parent by invitation, or add Apple's web sign-in later |
| **Email sign-in** | `family/wrangler.jsonc` | Codes by email are off until `EMAIL_FROM` is set. Without it, Google is the only way to sign in on Android |
| **Account deletion page** | Web | Google Play asks for a web page where an account can be deleted. The service has none |
| **Recitation model** | `recite/` | Add `export_model_android.py`: Hafs only, half precision like iOS (about 41 MB). Host it beside the iOS model with a new name and checksum |
| **Madinah page fonts** | App only | iOS downloads WOFF2, which Android's font loader does not officially support. Quran.com also serves TTF, but files are larger (page 1 is about 619 KB instead of 41 KB). Test TTF first; consider hosting smaller converted files if the licence allows |

## 6. Phases

Each phase ends with something that can be installed and used. A phase is finished when its "Done when" is true.

### Phase 0: Prove the hard parts

Small throwaway tests, before building screens.

1. **Recitation:** run the ONNX model on a Snapdragon and an Exynos Galaxy S. Compare full and half precision, on the processor and with acceleration, for speed, heat, memory and accuracy.
2. **Mushaf:** draw one page each of 15-line, 16-line and Madinah, and compare with the iPhone.
3. **Sync:** read and write one lesson and one attempt with a local family service.
4. **iPhone baseline:** time the actions in the quality table on the iPhone app.

**Done when**

- The model meets the recitation target on both chips, checking 10 seconds of sound at a time.
- The three mushaf pages match iOS word for word and line for line.
- A record written by Android is read by iOS without loss, and the reverse.

### Phase 1: Foundation and design (latest Galaxy S only)

- Gradle project, modules, signing, debug and release builds, and automatic build checks
- Theme, Arabic type, cards, rows, sheets, motion and haptics, shown in one component gallery
- Bottom-bar navigation, settings storage, content readers, resumable downloads with checksums
- Speed built in from the start: Baseline Profiles, R8, and automatic measurements of startup and scrolling

**Done when**, on a Galaxy S26-series phone:

- The five sections open in light and dark, with standard Android back, text-size and TalkBack behaviour.
- The component gallery and a long Arabic list meet the 120 Hz target.
- Cold start meets its target, and later slowdowns are caught by the automatic measurements.

### Phase 2: Qur'an and prayer (first useful app)

- Surah list, search, flowing text, translations, three mushafs, bookmarks and resume
- Reciters, word highlighting, background play, spoken translations and offline downloads
- Prayer times, tracker and streak, reminders, Qibla, duas, Learn Salah
- Today, with cards that can be reordered
- Prayer log, bookmarks, reading place and Today layout stored per person from the start, ready for profiles in phase 5

**Done when** reading, downloaded audio and prayer times work in airplane mode, prayer times match iOS to the minute for a
set of cities and dates, and reminders survive a restart, a time-zone change and battery saver.

### Phase 3: Noorani Qaida

- Children on this device: adding, editing and choosing, because lessons belong to a child
- Pages with tappable letters, audio, speed, repeat and progress
- The parts of the recitation engine the Qaida needs (sound input, model, comparing), and the model download
- Lessons, plans, tracks, quizzes, attempts, scoring, stars and "practise the missed ones"
- Interrupted lessons that continue later

**Done when** a child can finish a planned lesson offline, and the same recordings give the same result as on iOS.

### Phase 4: Nazra and Hifz

- The rest of the recitation engine: following, judging and tajweed rules
- Ayah and full-surah practice, hidden words, hints, tajweed tips and rule choices
- Lessons, plans and quizzes for both
- Review with coloured words, playback and word comparison
- Reports as image, PDF and audio

**Done when** the checks in `recite/test_follower.py` pass in Kotlin, along with a fixed set of recordings that includes
children's voices and noisy rooms.

### Phase 5: Profiles and family

- Profiles on one device, an optional fingerprint, face or screen-lock check, and locked settings
- Google and email sign-in, consent, second parent, QR and typed pairing codes
- Sync, results, comments, notifications and optional voice sync
- Sign out, disconnect, delete family data and delete account

**Done when** an Android parent works with an iPhone child and the reverse, including offline changes and conflicts.

### Phase 6: Camera, video and widgets

- Lesson filming with CameraX, small copies for sync, and Wi-Fi-only upload
- Shareable lesson videos with Media3 or MediaCodec
- Six widgets: prayer times, Salah tracker, Qur'an player, learning, verse and Qibla

**Done when** videos keep sound and picture together on both chips, and widgets update on time on the One UI home screen.

### Phase 7: Release

- Speed, battery, accessibility and security passes; crash reporting only if the privacy policy covers it
- Store listing, screenshots, privacy policy, Data safety form and content rating
- Limit the Google Play device list to the Galaxy S models that were tested
- Internal test, closed test, then a staged release

**Done when** every number in the quality table and the release checks in section 8 pass, and Google Play grants production
access.

### Phase 8: More devices (after the first release)

- Lower the minimum Android version, then open the device list in steps: other recent flagships, mid-range, low-cost
- Smaller or slower-paced recitation checking where a phone needs it
- Tablet and foldable layouts: navigation rail or drawer, lists beside details, two-page mushaf

**Done when** each group of devices has its own agreed targets and passes them.

**Suggested first public release: phases 1 to 5.** Camera, video and widgets can follow as an update. If you want something
out sooner, phase 2 is a complete Qur'an and prayer app.

## 7. Main risks

| Risk | What to do |
|---|---|
| Recitation is fast on one chip and slow on the other | Measure both in phase 0. Use the plain processor path unless acceleration is faster and gives the same results on both |
| Long lessons heat the phone | Check less often during silence, stop work when the screen is left, and run the 30-minute test in every phase from 3 on |
| Choices for Galaxy S make phase 8 costly | Keep Samsung-only features out of the core, and keep sizes and check speed adjustable rather than fixed in code |
| Android changes the microphone sound | Record from the unprocessed or voice-recognition source, and test on each target phone |
| Arabic text breaks across lines or phones | Bundle fonts, draw mushaf lines from the layout data, compare screenshots |
| Prayer reminders arrive late | Ask for exact-alarm access only when reminders are turned on, fall back to inexact ones, reschedule after restart, app update, time or zone change |
| One UI's battery saving stops background work | Use media and WorkManager as intended; explain battery settings only when a problem is detected |
| Sync data differs between platforms | Save real JSON from iOS as test files. Check dates, missing fields, unknown fields and id letter case |
| iOS keeps changing | Freeze a feature list at each phase start; add later iOS changes to the next phase |

## 8. Google Play

- **Closed test:** personal developer accounts created after 13 November 2023 need at least 12 testers opted in for 14
  days in a row before asking for production access. With the limited device list, each needs a supported Galaxy S, so start
  recruiting during phase 5, or allow more models for the closed test only.
- **Children:** lessons for children probably bring the app under the Families policy. Review it before choosing the
  target age groups, and avoid advertising and tracking libraries.
- **Declarations:** camera, microphone, location, foreground media playback and account deletion, including a deletion
  page on the web. Confirm the current rule for exact alarms before choosing that permission.
- **Signing:** use Play App Signing, and keep the upload key and its password backed up outside the repository.
- **Content rights:** confirm that the Qaida pages, page fonts, recitations and photos may be distributed on Android too.

**Release checks**

- Unit tests for the recitation engine, prayer times, planners, scoring and sync
- Screenshot tests for the mushafs and main screens in light, dark and large text
- Real devices: an S26-series phone of each chip and an S25-series phone, on the newest One UI. An emulator does not count for speed
- Upgrade test from the previous version with real lessons and history

## 9. Setup on this Mac

- **Ready:** Android Studio 2026.2 with its own Java, SDK platforms 36 and 37, and an API 37 emulator
- **Needed:** a physical S26-series phone of each chip from phase 0, an S25-series phone before release, a Firebase project (phase 5) and a Google Play
  developer account (phase 7)

## 10. Questions to settle

1. Is `mobile/` retired once this app is released, or do both stay available?
2. Which Galaxy S phones do you have for testing, and in which region were they bought? The region can decide the chip.
3. Is the first public release phases 1 to 5, or the smaller phase 2 app?
4. Is the Google Play account personal or an organisation's, and when was it created?
