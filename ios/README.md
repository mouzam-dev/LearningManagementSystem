# Daura for iPhone

Native SwiftUI app for Daura-e-Ilmiyah Shariyah. It is separate from the Capacitor project in `mobile/ios`.

- Bundle id: `com.mujassir.daura`
- API: `https://duare-shariye.fly.dev`
- Qur'an text: `https://api.quran.com/api/v4`
- Prayer times: Umm al-Qura, calculated on the phone
- Noorani Qaida voices: bundled with the app, so letters play without a network connection

Open `ios/Daura.xcodeproj` in Xcode, or regenerate it:

```bash
cd ios && xcodegen generate
```

## iPad

The same app runs on iPad with its own layout; the iPhone's screens are unchanged.

- A sidebar lists every part of Daura (Today, the Qur'an, Learn, Prayer, Settings), with the chosen part beside it (`PadViews.swift`).
- Today sets its widgets two to a row, in the order chosen in Customize Today. The surahs are a grid of cards, and Prayer puts the times beside the tracker and prayer tools.
- In landscape the mushafs open as a book: two pages side by side, the odd page on the right, turned a spread at a time.
- Lists and reading screens keep to a readable column (`ReadableWidth` and `ReadableBar` in `Theme.swift`).
- iPad turns every way and runs in Split View, Slide Over and Stage Manager. A narrow window gets the iPhone's tabs.

## Family

Settings → Family (issue #15) lets a parent's device and the children's share lessons and results through the
family service in [`family/`](../family/README.md). The app stays fully usable without it, and the Family screen is
only there when the build has `FAMILY_API_URL` set in `project.yml`.

- **A parent** signs in (Apple, Google or an emailed code: `FamilySignIn.swift`), agrees to what is kept, and adds
  children as before. "Connect a Device" shows a QR code and a short code for one child (`FamilyViews.swift`).
- **A child's device** scans or types the code and becomes that child's: no email, no password. It shows only that
  child, and planning, changing and deleting are hidden (`.parentOnly()`, and the stores refuse them too).
- **Sync** (`FamilySync.swift`, `FamilyStores.swift`): the lesson stores stay the one place lessons and results
  are kept. Every save tells the sync, which sends what changed and takes in what changed elsewhere; it works
  offline and sends later. A parent sees who practised today, scores, missed items and streaks, and is alerted
  when a lesson is finished (`FamilyApp.swift`).
- **Recordings** leave a child's device only if a parent turns on "Sync Voice Recording"; camera clips only with "Sync Video Recording",
  as small copies (`FamilyClip.swift`), over Wi-Fi, kept on the server for 30 days.
- Signing out, disconnecting a device or deleting the family's data never deletes what is on a device.

To turn it on: set `FAMILY_API_URL` (and `GOOGLE_CLIENT_ID` if Google is offered) in `project.yml`, run
`xcodegen generate`, and give the app id the Sign in with Apple and Push Notifications capabilities.

## Noorani Qaida lessons

A parent makes lessons inside the Qaida (the checklist button), on the same iPhone or iPad. No account or server.

- A lesson runs from a page and letter or line to another, with how many times each item plays (1–3), tries per item (1–3), a minimum score, an optional child's name and the speed (`QaidaLessons.swift`).
- Practice plays each item, listens, and checks the try on the device with the speech checker (`QaidaLessonRunner.swift`). Green scores 1, brown ½, red or skipped 0; the lesson's score is the average. Reaching the minimum passes it, with 1–3 stars. "Practise the missed ones" runs the red and brown items again.
- Every attempt is kept with its date, score, time and the result of each item. The child's best try at each item is kept in Application Support, outside backups, and can be deleted.
- The report (`QaidaLessonReport.swift`) is an image when it fits on one page and a PDF when longer, like the Nazra and Hifz reports. The audio is the child's tries in order, or teacher then child, as one file.
- Titles and lines of 30 seconds or more are left out of lessons: the checker cannot compare them. Checking was measured on adult voices, so keep a child's minimum around 60–70%.
