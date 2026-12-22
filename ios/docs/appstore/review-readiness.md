# App Review readiness: Daura 1.0

Checked on 21 December 2026 against the App Review Guidelines and the code in `ios/`. The App Store Connect record has **not** been checked yet: the browser was not signed in.

**Verdict: the code is ready to archive.** The website, screenshots, review notes and screen recording are done. What is left is the App Store Connect setup, the build upload and the decisions under "Risks to decide".

## Checklist: project

| Area | Guideline | Status |
|---|---|---|
| Crash on the last Noorani Qaida page (big letter player, "Next letter" on page 39) | 2.1 | **Fixed.** The range `40...39` trapped; now an empty range. |
| Recitation showed "playing" in silence when the stream failed (offline replay) | 2.1 | **Fixed.** Playback now stops with "The recitation could not play. Check your connection." |
| Full Surah kept the microphone open after pressing Home | 2.1, 5.1.1 | **Fixed.** Listening stops when the app goes to the background. |
| Microphone screens said "Listening" after a call, Siri or unplugged headset | 2.1 | **Fixed.** Nazra, Hifz and Full Surah pause on an audio interruption. |
| Location denied from the system prompt gave no message | 2.1 | **Fixed.** The message shows at once, with Try Again and Open Settings. |
| Prayer Reminders switch flipped back silently when notifications are off | 2.1 | **Fixed.** An alert explains why and offers Open Settings. |
| Location row in Settings did nothing visible when location is off | 2.1 | **Fixed.** The reason shows under the row. |
| Voice instructions in the Qaida could wait forever for a voice | 2.1 | **Fixed.** Gives up after 8 seconds. |
| Search server slow to wake (one HTTP 500 in 12 test requests) | 2.1 | **Fixed** in the app: one automatic retry and a plain error message. The server itself is unchanged. |
| Privacy manifest (`PrivacyInfo.xcprivacy`) | 5.1.1, ITMS-91053 | **Fixed.** Added: no tracking, no collected data, UserDefaults reason CA92.1. It is in the built app. |
| Device ID header sent to every server, including Quran.com | 5.1.1, 5.1.2 | **Fixed.** Removed. The app now sends no identifier anywhere. |
| "Check for Updates" said the app "is not on the App Store yet" | 2.2 | **Fixed.** Says "You are up to date". |
| In-app Privacy text | 5.1.1 | **Fixed.** Rewritten to match what the code does. |
| Third-party content credits | 5.2.1 | **Fixed.** Settings → Terms of Service ends with "Sources and credits" and the licences. |
| Leftovers from removed features (sign-in, Hadith, Mosques, Translate) | 2.3.1 | **Fixed.** Permission prompts, Terms, Privacy and a VoiceOver label updated. |
| Usage descriptions (location, microphone, speech recognition) | 5.1.1 | OK. Each is used and specific. |
| Accounts, purchases, user-generated content | 5.1.1(v), 3.1.1, 1.2 | Not applicable. None in the app. |
| Third-party SDKs, analytics, ads | 5.1.2 | OK. None. |
| Export compliance key | — | OK. `ITSAppUsesNonExemptEncryption` is NO. |
| Background audio mode | 2.5.4 | OK. Used for recitation playback. |
| Speech model downloaded after install (41 MB) | 2.5.2, 4.2.3 | OK. Data only, checksum verified, size shown before download. |
| App icon | — | OK. 1024 × 1024, no alpha. |
| Debug hooks or logging in Release | 2.1 | OK. None found. |
| Release build | — | OK. Builds; 31 MB. |
| Version and build | — | OK. 1.0 (1), matching the App Store Connect version 1.0. |
| Devices | — | iPhone (portrait) and iPad (all orientations). Mac and Vision Pro are off. |

Not tested on a device after these fixes: I checked them by reading the code and by building. The Qaida range fix was also confirmed in a small Swift test.

## Risks to decide (you)

| Area | Guideline | What to decide |
|---|---|---|
| Who publishes the app | 5.2.1, 4.1 | **Decided.** Daura is an independent app. The review notes say it is not affiliated with any source, school or organisation. The Noorani Qaida cover still shows the "Daura-e-Ilmiyah Shariyah" name and logo; if Apple asks, it is the app's own branding. |
| Noorani Qaida audio | 5.2.1 | The lesson recordings on `audio.mujassir.com` have no credit in the app. Confirm you own them or may use them. |
| Reciter photos | 5.2.1 | Loaded from Quran.com's image server and credited to Quran.com. Low risk, but they are photos of real people that Daura has no licence for. Initials are shown if you prefer to drop them. |
| Offline recitation downloads | 5.2.3 | Audio is saved from Quran.com, EveryAyah and QuranEnc, which publish it for free reuse. Low risk. |
| Search server | 2.1 | `duare-shariye.fly.dev` must stay up during review. It answered in about 1.5 s when checked. |
| Qaida lesson sharing | 1.3 | Lessons are made by a parent and keep a child's recordings on the device; Share sends the report or audio through the share sheet. Daura is not in the Kids category. If it ever is, add a parental gate before Share. |
| Unreachable code | — | `MushafReciteFollower` (follow your recitation in a mushaf) can no longer be started from any screen. Harmless; remove it when convenient. |

## Checklist: App Store Connect

Not checked. Sign in to App Store Connect in the browser pane and I will go through it.

| Area | Guideline | Status |
|---|---|---|
| App record for `com.mujassir.daura` | — | **To check** (needs you signed in). |
| Privacy policy URL | 5.1.1 | **Done.** `https://mujassir.com/daura-ilmiyah/privacy/` returns 200. Enter it in App Information. |
| Support URL | 1.5 | **Done.** `https://mujassir.com/daura-ilmiyah/support/` returns 200. Marketing URL (optional): `https://mujassir.com/daura-ilmiyah/`. |
| App Privacy answers | 5.1.1 | **To do (you).** "Data Not Collected" matches the code. You must click Publish. |
| iPhone screenshots (1206 × 2622 or 1179 × 2556) | 2.3.3 | **Done.** 11 shots at 1206 × 2622 in `docs/appstore/screenshots/iphone/`. Upload in file order (practice and reports first); the slot takes up to 10, so leave one out. |
| iPad 13" screenshots (2064 × 2752) | 2.3.3 | **Done.** 10 shots in `docs/appstore/screenshots/ipad/`. |
| Name, subtitle, keywords, description | 2.3.7 | **To do.** Avoid other apps' names (for example Tarteel, Quran.com as a brand in keywords). |
| Content Rights | — | **To do (you).** The app contains third-party content; answer yes and that you have the rights. |
| Age rating | 2.3.6 | **To do (you).** |
| Review notes | 2.1 | **Done.** `docs/appstore/review-notes.md`, 3,992 characters (updated for Qaida lessons: enter the new text again). Section 1 describes the recording as recorded. Entered and saved in App Store Connect. |
| Screen recording attachment | 2.1 | **Recorded.** `ScreenRecording_Daura.mp4`: 88 s, 1206 × 2622, HEVC with sound, 99 MB. It shows Today, Learn, Prayer, Al-Fatihah with translation and recitation, a Nazra lesson with its report and Practice Hifz with its report. Not in it: Noorani Qaida, the Lock Screen player, a mushaf page, the Qibla and Settings. Attach it under App Review Information. |
| Build uploaded | — | **To do.** Archive in Xcode and upload. |
| Pricing, availability, EU trader status | — | **To do (you).** |

## Screen recording: what to record

Record on a physical iPhone. Save with a lowercase `.mp4` extension.

1. Start Screen Recording from Control Center and go to the Home Screen.
2. Open Daura. Show Today.
3. Qur'an tab: open Al-Fatihah, show the translation, tap Play.
4. Swipe down from the top-left to show the Lock Screen player, then return. Do not lock the phone: that stops the recording.
5. Open the 15-Line Mushaf and turn a page.
6. Learn → Noorani Qaida: tap two letters.
7. Learn → Nazra Quran: Start, allow the microphone, recite one ayah, show the report.
8. Learn → Practice Hifz: tap Start, recite a line, tap Stop, show the report.
9. Prayer tab: times, then Qibla.
10. Settings: Privacy, and Terms of Service with its credits.

## Optional

- TestFlight pass on an iPhone and an iPad before submitting.
- Remove the unused mushaf follower code.
- Replace the deprecated `allowBluetooth` audio option in `QaidaView.swift` (a warning only).

## Family (issue #15): what changes for review

Applies to the first build with `FAMILY_API_URL` set. Until then the notes above stand.

| Item | Guideline | Status |
|---|---|---|
| Sign in with Apple beside Google | 4.8 | **Done.** Apple is always offered; Google only if configured. |
| Account deletion in the app | 5.1.1(v) | **Done.** Settings → Account Setup → Account and Data → Delete My Account. |
| App usable without an account | 5.1.1(v) | **Done.** Nothing outside Family needs one. |
| Parental consent before a child's data is sent | 5.1.4 | **Done** in the app. **To do (you):** have the consent wording and the privacy policy checked against the children's privacy law where you publish (COPPA, GDPR-K and others). |
| Privacy manifest | 5.1.1 | **Done.** Lists name, email, user id, device id, audio and other user content, not for tracking. |
| App Privacy answers | 5.1.1 | **To do (you).** No longer "Data Not Collected"; see `metadata.md`. |
| Privacy policy on the website | 5.1.1 | **To do (you).** Publish the new `privacy-policy.md`, with the contact address filled in. |
| Capabilities | — | **To do (you).** Sign in with Apple and Push Notifications on the app id; the push key on the service. |
| Camera usage description | 5.1.1 | **Done.** Used only to scan the connection code. |
| Reviewer access | 2.1 | **To do (you).** See "Family" in `review-notes.md`. |
| Built and run in Xcode | 2.1 | **Not done.** The Family screens were written without Xcode; the sync underneath was compiled and run on Linux against the service. Build, and try parent and child on two devices, before submitting. |
