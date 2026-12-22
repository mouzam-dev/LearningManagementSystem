# 06. Children, profiles and family

How the iPhone app handles the people who use it: children, sharing one device, the parent's lock, signing in, a child's
own device, sync, comments, alerts and recordings. Written so the same features can be built in Kotlin, Compose and
Material 3 without opening the iOS code. The overall plan is [android-native/PLAN.md](../../PLAN.md) (this is mostly phase 5).

**Which version this describes.** Version 1.1.2 (build 7), commit `b272099` of 22 December 2026. The profile code changed several times that afternoon: **the app's own 4-digit PIN
was removed**, and **the lock is now off until a parent turns it on**. See [Open points](#19-open-points), item 1.

**How to read it.** Plain statements are iOS or service facts. Anything under **Android (suggestion)** is advice.
`<device>` in quoted text is "iPhone" or "iPad" on iOS; use "phone" on Android.

> **Android differs in places.** The [agreed Android rules](README.md#7-agreed-android-rules) win over the iOS behaviour described here: A1 (data per person), A6 (what a child may delete), A9 (disconnecting), A10 (sign-in).

## Contents

1. [Words, roles and permissions](#1-words-roles-and-permissions)
2. [Children](#2-children)
3. [Profiles on one device](#3-profiles-on-one-device)
4. [The parent's check](#4-the-parents-check)
5. [Locked settings](#5-locked-settings)
6. [Account Setup](#6-account-setup)
7. [Signing in](#7-signing-in)
8. [Consent](#8-consent)
9. [A second parent](#9-a-second-parent)
10. [Connecting a child's own device](#10-connecting-a-childs-own-device)
11. [Disconnecting](#11-disconnecting)
12. [Sync](#12-sync)
13. [Seeing results, and the overview](#13-seeing-results-and-the-overview)
14. [Comments](#14-comments)
15. [Alerts](#15-alerts)
16. [Voice recordings and camera clips](#16-voice-recordings-and-camera-clips)
17. [Sign out and delete](#17-sign-out-and-delete)
18. [Service contract](#18-service-contract)
19. [Open points](#19-open-points)

---

## 1. Words, roles and permissions

There are two separate ideas. Keep them separate in the Android code too.

| Idea | Values | Needs an account? |
|---|---|---|
| **Role of the device** (`FamilyRole`) | `none`, `parent` (signed in), `child(id)` (connected with a code) | `parent` and `child` do |
| **Profile in use** (`Profiles.Current`) | `choosing` (nobody chosen), `myself`, `child(id)` | No |

A connected child's device never has profiles. A signed-in parent's device may have them.

Questions the rest of the app asks:

| Name | True when |
|---|---|
| `Family.isPairedDevice` | The role is `child` |
| `Profiles.isOn` | Sharing is turned on **and** at least one child practises on this device |
| `Profiles.isLimited` | `isOn`, the profile is not Myself, and no locked setting is being visited |
| `Family.isChildDevice` | `isPairedDevice` or `isLimited` |
| `Family.canPlan` | Not `isChildDevice` |
| `FamilySession.managesChildren` | Service set up, role `parent`, consent given |

### Permission matrix

"After the parent's check" applies while the lock is on. **The lock is off by default**; the check then lets everyone through,
and anyone can open Myself.

| | Myself (no account) | Signed-in parent, in Myself | Child's profile on a shared device | Connected child's device | Nobody chosen |
|---|---|---|---|---|---|
| Children shown | All | All | Only that child | Only that child | Names on the profile screen only |
| Qaida, Nazra and Hifz shown | All | All | Only the child's own tracks | Only the child's own tracks | None |
| Practise lessons, quick practice | Yes | Yes | Yes | Yes | No |
| Plan, change, delete lessons; day off; catch up | Yes | Yes | No | No | No |
| Set where a child is; mark a Qaida lesson complete | Yes | Yes | No | No | No |
| Change which Qaida page is open | Yes | Yes | Yes | Yes | No |
| Delete an attempt | Yes | Yes | No | No | No |
| Delete a Qaida lesson's recordings on this device | Yes | Yes | Yes, not blocked | Yes, not blocked | No |
| Add, edit, remove a child | Yes | Yes | No | No | No |
| Account Setup, Recitation Checking | Yes | Yes | After the parent's check | **Yes, with no check** | No |
| Lesson Setup | Yes | Yes | After the parent's check | Hidden | No |
| Write or delete a comment | No | Yes | No (but see Open points, 5) | No, reads only | No |
| Connect or disconnect a child's device, alerts, recordings switches | No | Yes | After the parent's check | Only disconnect itself | No |
| Delete the family's data | No | Only the parent who made the family | After the check, same rule | No | No |
| Theme, font, offline recitations, prayer settings | Yes | Yes | Yes | Yes | No |

The rules are enforced twice: controls are hidden (`.parentOnly()`), and the stores refuse the change
(`guard Family.canPlan`). The service checks again for a connected device.

**Android (suggestion).** One `PermissionPolicy` class with `canPlan`, `isChildView` and `managesChildren` as
`StateFlow`s, read by the ViewModels and checked again in the repositories.

**Source.** [FamilySession.swift](../../../ios/Daura/FamilySession.swift) (`FamilyRole`, `Family`),
[Profiles.swift](../../../ios/Daura/Profiles.swift), [FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) (`parentOnly`),
[access.ts](../../../family/src/access.ts).

---

## 2. Children

**What and who.** A list of children kept on the device, shared by the Qaida, Nazra and Hifz. Whoever can plan may change it.

### Screens

**Add Child / Edit Child** (a sheet, `ChildEditor`):

| Part | Content |
|---|---|
| Buttons | "Cancel"; "Add" for a new child, "Save" for an existing one |
| Relation | "Son" / "Daughter" side by side; tapping the chosen one clears it |
| Fields | "Full name"; "Age (optional)", number keyboard. The name is focused for a new child |
| Footer | "Each child has their own lessons and progress. They stay on this \<device>." With a family: "Each child has their own lessons and progress, shared with your family's devices." |
| "Learning now" | Three switches, each with its place under it when on |

| Switch | Caption | Place when on | Footer when on | Default place |
|---|---|---|---|---|
| Noorani Qaida | "Learning to read, letter by letter" | "Today at": a Qaida item | "The first letter or word not learnt yet. Everything before it counts as known. Leave it for a beginner." | First item |
| Nazra Quran | "Reading the Qur'an with a reciter" | Surah, ayah | "The first ayah not read yet. Lessons go on from there." | Surah 1, ayah 1 |
| Practice Hifz | "Memorising the Qur'an" | Surah, ayah | "The first ayah not memorised yet. Lessons go on from there, towards Al-Fatihah." | Surah 114, ayah 1 |

Under Hifz when it is off: "Choose at least one." if nothing is on, otherwise "Turn on every one your child is learning.
Turning one off keeps what was done there."

**Remove alert:** title "Remove \<name>?", buttons "Remove" and "Cancel".
- Without a family: "Their track and progress are deleted. Lessons they have not passed yet stay under Myself."
- With a family: "Their track and progress are deleted for the whole family, and their device is disconnected. Lessons
  they have not passed yet stay under Myself."

### Workflow

1. Open Add Child from Account Setup (or a child switcher elsewhere). Fill in, tap Add.
2. The place in each chosen track is stored only if it matters: Qaida when it changed, or always for a new child; Nazra
   and Hifz when surah or ayah changed.
3. The child is saved and, if new, selected at once.
4. If a track was placed past its beginning, the sheet goes on to an offer of quizzes on the earlier content (documented
   with quizzes); otherwise it closes.

### Rules

- Save is possible only with a non-blank name, at least one track, and an age that is empty or 1 to 120.
- The list is sorted by name, using the device language's natural order.
- `firstName` is the text before the first space. Buttons and titles use it.
- The app always opens on "Myself"; the last selected child is not restored.
- A name change is copied into that child's lessons. Lessons keep the name so history stays readable after removal.
- Removing: the child leaves the list, their tracks and Qaida quick practices are deleted, planned lessons stay on the
  device and show under Myself.
- **`all` and `children` are different lists.** `all` is everything kept. `children` is what may be shown: only one child
  in a child's view, everyone during a locked-setting visit. Sync must read `all`, or a hidden child would be sent as deleted.

### Data

`Child`, in `Application Support/children.json` (older location: `QaidaLessons/children.json`):

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `name` | String | Service limit 80 characters |
| `age` | Int? | 1 to 120 |
| `relation` | `son` \| `daughter`, optional | Icon: figure, blue or pink; a grey person when empty |
| `stage` | `qaida` \| `nazra` \| `hifz`, optional | First place. Empty means `qaida` |
| `stages` | list of the same, optional | Every place, always in the order qaida, nazra, hifz. If empty, use `stage` |

Short titles: "Qaida", "Nazra", "Hifz".

**Android (suggestion).** A Room table, `Collator` for sorting, a full-height `ModalBottomSheet` or full-screen dialog, single-choice
segmented buttons for the relation (allowing none). Limit the name to 80 characters in the field; iOS does not.

**Checks**
- Age 0, 121 and "abc" cannot be saved; empty can.
- Switching Nazra off and on again keeps earlier lessons.
- Removing a child leaves their planned lessons under Myself.

**Source.** [Children.swift](../../../ios/Daura/Children.swift) (`Child`, `ChildStore`, `ChildEditor`, `removeChildAlert`),
[EarlierQuiz.swift](../../../ios/Daura/EarlierQuiz.swift).

---

## 3. Profiles on one device

**What and who.** A parent and children share one device. Off by default. No account and no server; nothing is synced.
It is a convenience, not a security boundary: a child can still delete the app.

### Screens

**Profile screen** (`ProfilesScreen`) replaces the whole app until somebody is chosen:

- "Daura", then "Who is using Daura?"
- An optional notice (below)
- **The parent**: the full name on the parent's account, with "Myself - Parent" under it. Without a name: "Myself - Parent" alone.
  A lock icon when the lock is on, otherwise an arrow
- One row per child who practises here: icon, full name, short track names joined with ", "

**Switching.** A button at the top of Learn shows "Myself" or the child's first name. Settings starts with a "Profile"
section with the current person (the parent's account name, or "Myself") and "Switch Profile". Both go straight to the profile screen, with no question.

**Turning it on** (Account Setup, only when at least one child practises here, and not during a visit from a child's profile):

| Element | Text |
|---|---|
| Switch | "Share With My Children", subtitle "Each child opens their own lessons with a tap" |
| Footer, sharing off | "You plan the lessons in Myself. Switch Profile opens a child's." |
| Second switch, once sharing is on | "Use Face ID" (or "Use Touch ID", "Use \<device> passcode"), **off at first** |
| Footer, lock off | "Anyone can open any profile, Myself too, and plan or delete lessons there. Turn on Face ID to keep Myself to you." |
| Footer, locked | "Planning stays with you, behind Face ID. If Face ID does not work, this \<device>'s passcode opens it, so keep the passcode from your children." Without biometrics: "Planning stays with you, behind \<device> passcode. Keep it from your children." |
| Alert when changing the lock with no device passcode | "Set a passcode first": "The lock uses Face ID, Touch ID or the passcode. Set one up in this \<device>'s Settings, then turn this on." |

### Workflow

1. The parent turns sharing on. No check is asked, the lock is set to off, and the parent stays in Myself.
2. Optionally, the parent turns on "Use Face ID". Without a device passcode the alert shows and nothing changes.
3. The parent's check runs **now**, so the system's permission question comes here and not later at the lock. If it
   fails, nothing changes and no message shows. Turning the lock off needs the same check.
4. Later, a child taps their name, lands on Learn, and gets the same view as a connected child's device.
5. To return, tap the switch button, then Myself, and pass the check if the lock is on.
6. Turning sharing off needs the check too, if the lock is on.

### Rules

| Situation | What happens |
|---|---|
| App restarted, lock off | Myself opens on Today, whoever used it last |
| App restarted, lock on | The profile screen shows, whoever used it last |
| Myself in the background for **more than 60 seconds**, lock on | The profile screen shows |
| The clock went backwards while away | Treated as too long |
| Lock off | Myself never closes by itself while the app runs |
| A child's profile in the background | Stays open, however long |
| Somebody is chosen on the profile screen | The app starts on **Learn for a child, Today for Myself**, with no screen of the last person open. The same for the person who used it last |
| The child in use gets their own device | Profile screen with "\<First name> has their own device now. What was practised here is kept." |
| The child in use is removed elsewhere | "That child was removed by a parent. The lessons made for them are kept." |
| Every child has their own device, or none are left | No profile screen; the app is the parent's. Sharing stays on and returns when a child practises here again |
| The device is connected as a child's own | Sharing is turned off |

- A child with a connected device is **not** on the profile screen: a child is in one place at a time.
- **A child sees only the tracks a parent chose for them** (`ChildStore.places`), in their profile and on their own connected
  device: in Learn, in the Today cards and shortcuts, and in the Qur'an practice menu. Learn also leaves out Duas and Learn Salah for a child. Everyone else, and a locked-setting visit, sees all three.
- The Qaida opens at the page of whoever is using the app.
- Widgets show nothing personal while nobody is chosen, and only that child's learning in a child's profile.
- Sync runs whichever profile is open, for all the children.

### Links and alerts while a profile is open

- **A pairing link or a tapped result alert is for the parent.** In Myself it opens. In a child's profile the parent's check
  appears first (with the lock off it opens at once); cancelling drops the item. On the profile screen it waits: choosing Myself opens it, choosing a child drops it.
- **A widget link** on the profile screen is remembered and used after somebody is chosen.

### Data

| Key (`UserDefaults`) | Value |
|---|---|
| `profiles.on` | Bool |
| `profiles.locked` | Bool, default false. Set to false each time sharing is turned on |

The person using the app, `isVisiting`, `notice` and the time the app left are in memory only.

**Android (suggestion)**
- Keep this state in an application-scoped holder so rotation does not reset it. Read `ProcessLifecycleOwner`, and measure
  the 60 seconds with `SystemClock.elapsedRealtime()`, which removes the clock problem.
- Android stops background apps more often than iOS. When the system restores the same task, return to the child's profile
  that was open; otherwise follow the restart rule. Never restore into a locked Myself.
- Build a new `NavHost` each time somebody is chosen. Back on the profile screen must leave the app, never return to the last person.
- Do not use Android's multiple users or work profiles for this.
- Decide what a restored backup does with these keys. iOS restores them as they were.
- Consider suggesting the lock right after sharing is turned on: with it off, a child can plan and delete in Myself.

**Checks**
- With the lock on, 59 seconds away keeps Myself and 61 shows the profile screen. With it off, neither does.
- A child who learns only the Qaida sees no Nazra or Hifz anywhere.
- A child's profile survives a night in the background.
- The app is fully closed in a child's profile and opened again: Myself with the lock off, the profile screen with it on.
- Choosing a child opens Learn; choosing Myself opens Today.
- Back never shows the previous person's screen.
- On a signed-in parent's phone, opening one child's profile and syncing deletes nothing for the others.

**Source.** [Profiles.swift](../../../ios/Daura/Profiles.swift) (`Profiles`),
[ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`ProfilesScreen`, `SwitchProfileButton`, `ProfileSection`,
`SharingSection`), [DauraApp.swift](../../../ios/Daura/DauraApp.swift) (`RootView`),
[Children.swift](../../../ios/Daura/Children.swift) (`ChildStore.places`), [LearnViews.swift](../../../ios/Daura/LearnViews.swift),
[AppModel.swift](../../../ios/Daura/AppModel.swift) (`showQaidaPageOfProfile`), [WidgetSync.swift](../../../ios/Daura/WidgetSync.swift).

---

## 4. The parent's check

**What.** An optional lock on Myself and the parent's settings, off by default. Face ID or Touch ID, with the device passcode as the system's own fallback. The app only learns yes or no. **There
is no PIN of the app's own, so there are no wrong-PIN waits:** the system limits wrong tries.

**Screen** (`ParentGate`): biometric icon, "For parents", an "Unlock" button, "Cancel". The system prompt's reason is
"Open the parent's part of Daura."

**Workflow**
1. The gate opens and starts the check by itself, once, as soon as the app is in front (not while a link is still opening it).
2. Success continues. Cancel closes the gate.
3. A failed or cancelled prompt leaves the gate open; "Unlock" tries again. No error text shows.
4. If the device no longer has a passcode: "Set a passcode in this \<device>'s Settings first, then come back." Myself
   stays closed until one is set.
5. With the lock turned off, the gate lets everyone through at once, showing nothing.

**Android (suggestion)**
- `BiometricPrompt` with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`. This matches iOS, covers Samsung face unlock, and needs
  no PIN screen. With device credentials allowed, a negative button must not be set.
- `BiometricManager.canAuthenticate(...)` returning `BIOMETRIC_ERROR_NONE_ENROLLED` is the "no screen lock" case. Offer
  `Settings.ACTION_BIOMETRIC_ENROLL` instead of only explaining.
- Android does not reliably say whether face or fingerprint will be used. Do not copy "Use Face ID"; write "Use screen
  lock" or take the label from `BiometricManager.getStrings`.
- The credential screen can send the app to the background. Do not count that as leaving.
- This is a screen gate: no Keystore key needs to depend on it. No permission is asked of the person.

**Checks**
- Fingerprint, face and screen-lock PIN each open Myself. Cancelling does not.
- Remove the phone's screen lock while the lock is on: the gate explains, and does not open or crash.

**Source.** [ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`ParentGate`),
[Profiles.swift](../../../ios/Daura/Profiles.swift) (`Biometrics`).

---

## 5. Locked settings

**What and who.** In a child's profile, Settings has a "For Parents" section in place of the usual rows:

| Row | Opens |
|---|---|
| "Account Setup" | [Account Setup](#6-account-setup), without the sharing switches |
| "Lesson Setup" | The defaults of Qaida lessons |
| "Recitation Checking" | The tajweed rule choices |

Each has a lock icon (an arrow when the lock is off) and the accessibility hint "Asks for a parent".

**Workflow**
1. Tap a row; the parent's check covers the screen. Passing starts a **visit** and shows the setting with "Done".
2. During the visit planning is allowed and all children are visible.
3. Done, or leaving the screen, ends the visit. The child's profile is still open behind it.
4. More than 60 seconds in the background ends the visit and closes the screen (only when the lock is on).

Every row asks again. One check never covers two visits.

**Android (suggestion).** A separate full-screen destination with its own `NavHost`, so Back ends the visit and cannot reach it again.

**Checks**
- After Done, adding a child or deleting a lesson is impossible again.
- Rotation and split screen do not end a visit; 61 seconds away does.

**Source.** [SettingsViews.swift](../../../ios/Daura/SettingsViews.swift) (`SettingsView`),
[ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`LockedSetting`, `LockedSettingView`).

---

## 6. Account Setup

**What and who.** Settings → Account Setup is the one place for people. It works without an account. Everything about
signing in is hidden when the build has no service address.

The Settings row's subtitle is the first that applies:

| Case | Subtitle |
|---|---|
| Connected child's device | "Connected to a parent" |
| Signed in, consent missing | "One more step" |
| No children | "Just me" |
| All children here | "You and 3 children on this \<device>" ("1 child") |
| Some elsewhere | "You and 3 children, 1 on their own device" |

### Sections, in order

| Section | Shown when | Content |
|---|---|---|
| Sharing switches | A child practises here or sharing is on; not in a visit | Section 3 |
| **People** | Not a connected child's device | "Myself" ("This \<device>", plus " · Face ID" when shared and locked), each child, "Add Child" |
| **Parents**, **Account** | Signed in and consented | Members, invite, join; alerts, account, status |
| **Account** (signed out) | Service set up, otherwise | "Sign In": "For a child's own device, or another parent". Or "One More Step": "Before your children's results are shared". Footer: "Daura works fully without an account. Nothing leaves this \<device> unless you sign in." |
| Connect this device | Role `none` and sharing off | "This Is My Child's \<device>": "Connect it with the code on a parent's device". Footer: "No email and no password. The \<device> opens as theirs." |
| The child's page | Connected child's device: this replaces everything above | Section 11 |

- People footer: "Each child has their own lessons and progress." when empty, else "Open a name to choose where they
  practise. Swipe it to edit or remove."
- A child's row: name; "This \<device>", "Own iPhone" or "Own iPad" plus track names, joined with " · "; an icon per
  kind of connected device. Swipe or long-press for Edit and Remove.
- Account rows: "Alerts and Recordings", "Account and Data", "Signed in as" (if there is an email), "Synced".

**"Synced" status:** "Syncing…"; the error message; "\<n> waiting to send"; "Syncing recordings…"; the time of the last
sync; or "Not yet". The time is not kept across restarts.

### A child's page (`FamilyChildView`)

1. Icon, name, "Age 7 · Son" (or "Age not set").
2. "Learning Now": one line per track. Qaida: "Page 12 · Joined letters". Qur'an: "Al-Mulk · Ayah 5", or "…" while loading.
3. "Where \<First name> Practises":
   - "This \<device>", ticked when there is no connected device
   - Each connected device: name, "Connected since 3 Dec", "Online just now" (under 60 seconds) or "Last online …", and a disconnect button
   - "Their Own Device", only when none is connected. It shows a code, or the sign-in screen first
   - Footer without a device: "Their own device shows only \<First name>'s lessons, and sends you the results. Nothing is
     lost when you change this." With one: "\<First name> uses their own device. Choose this \<device> to have them practise here instead."
4. "Remove Child". "Edit" is at the top.

Opening Account Setup, or pulling to refresh: signed out loads the sign-in options; otherwise it refreshes the family and syncs.
Errors show as red text at the bottom of the form.

**Android (suggestion).** A `LazyColumn` of Material list items. Give each row an overflow menu as well as swipe.
Show "Android phone" for connected Android devices. Use `PullToRefreshBox`.

**Checks**
- With no service address, only People and sharing show.
- Turning sharing on hides "This Is My Child's …".
- The subtitle is right for 0, 1 and 3 children, and with one on their own device.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`AccountSetupView`, `FamilyChildRow`,
`FamilyChildView`), [SettingsViews.swift](../../../ios/Daura/SettingsViews.swift) (`accountSubtitle`).

---

## 7. Signing in

**What and who.** A parent only. Children never sign in. The service offers Apple, Google and an emailed code.

### Screen (`FamilySignInScreen`, "Sign In")

- Heading: "Plan here, practise on another device". When it was opened to connect a child: "To send lessons to \<First name>'s
  own device, sign in first".
- "Plan a lesson here and it appears on your child's iPad or iPhone. When they finish, you see their score and what they missed. Another parent can plan too."
- Section "For a parent": the Apple button, then "Sign in with Google". Footer: "Children do not sign in. Sign in here, add
  your children, then connect each child's device with a code."
- Section "Or with your email": "Email", "Email Me a Code". After sending: "6-digit code", "Sign In", "Use another email",
  and "We sent a code to \<email>. It works for 10 minutes."

### Workflow

1. `GET /v1/auth/options` says which buttons to show. If it fails, the defaults apply: Apple only.
2. The parent signs in; the service returns a key.
3. The app clears any old sync state, stores the key, sets the role to `parent`, sends the time zone (`PATCH /v1/family`), and syncs.
4. With consent missing, the same sheet turns into the consent screen. Once consent exists it closes by itself.
5. If it was opened to connect a child, that child's code screen opens next.

| Problem | Text shown |
|---|---|
| Google returned nothing usable | "Google did not sign you in. Try again." |
| Apple failed | "Apple did not sign you in. Try again." |
| The person closed Apple's or Google's sheet | Nothing |
| No connection (any call) | "No connection. Check the internet and try again." |
| Wrong or expired email code | "That code is not right, or it has run out. Ask for a new one." |
| Too many tries | "Too many tries. Wait a while, then try again." |
| Session ended later | Alert "Family": "You were signed out of your family. Sign in again to go on sharing lessons." |

### Rules

- Accounts are joined by **checked email**: the same address through Google, Apple or email is the same parent.
- "Email Me a Code" needs an "@"; "Sign In" needs 6 characters. A code lasts 10 minutes and allows 5 wrong tries. A new
  code replaces the old one.
- Code requests: 5 an hour per address, 20 an hour per internet address. Checks: 40 an hour per internet address.
- A session lasts 180 days and is extended by use, at most once an hour.

### Data

| Where | What |
|---|---|
| Keychain: service `com.mujassir.daura.family`, account `family-key` | The key (`p_…` parent, `d_…` child's device). Readable after the first unlock, this device only, not in backups |
| `UserDefaults` `family.role` | `parent`, or absent |
| `UserDefaults` `family.child` | The child's UUID on a connected device |
| `Application Support/Family/family.json` | The last `GET /v1/family` answer, for offline use |

At start: no key means role `none`, and both settings are cleared (the restored-backup case). A key without a role is a
leftover from an earlier install and is deleted.

**Android (suggestion)**
- **Google:** Credential Manager with `GetSignInWithGoogleOption`; `serverClientId` is the **Web** client id. Send the ID
  token to `POST /v1/auth/google`. Do not copy the iOS browser and PKCE flow. The service ignores a nonce for Google.
- **Google Cloud:** a Web client, plus Android clients for the package name with the debug, upload and Play signing
  SHA-1s. Add the Web id to `GOOGLE_CLIENT_IDS` (comma-separated).
- **Apple:** hide it in the first release even though the service always answers `apple: true`. Adding it needs a Services
  ID, a web flow, and a service change: the service accepts only the bundle id as audience.
- **Email:** offer it when `email` is true. It is **false in production now** because `EMAIL_FROM` is empty, so Google
  would be the only way in on Android. Turning email on also gives Apple parents with a visible address a way in.
- **Hide My Email:** the account's email is Apple's relay address, so Google or email creates a *different* account. Tell
  them to join by invitation (section 9, including its trap).
- **The key:** encrypt with an AES-GCM key in Android Keystore, without requiring user authentication, because sync runs in
  the background. Exclude the ciphertext, role and sync state from Auto Backup and device transfer. If decryption fails,
  become role `none`, as iOS does.
- Permission: `INTERNET` only.

**Checks**
- The same Google account on iPhone and Android shows one family with the same children.
- Restoring a backup to a new phone gives a signed-out app with its lessons, not a broken session.
- With a wrong code five times, the right code no longer works.

**Source.** [FamilySignIn.swift](../../../ios/Daura/FamilySignIn.swift), [FamilySession.swift](../../../ios/Daura/FamilySession.swift)
(`signedIn`, `FamilyKeychain`), [auth.ts](../../../family/src/auth.ts), [idtoken.ts](../../../family/src/idtoken.ts), [email.ts](../../../family/src/email.ts).

---

## 8. Consent

**What and who.** Nothing about a child is sent until a parent agrees. It follows sign-in, titled "One More Step".

**Screen** (`FamilyConsentSections`). Use this wording:

> **Before your children's results are shared**
> - **What is kept.** Each child's name and age as you entered them, the lessons you plan, and their results: when they
>   practised, for how long, their score, and which letters, words or ayat they missed.
> - **What is not.** Voice recordings and camera clips stay on the child's device unless you turn them on later. No
>   location, no contacts, no advertising, no tracking.
> - **Who sees it.** You, another parent you invite, and each child's own device. Nobody else.
> - **Deleting.** You can delete your family's data, or your account, here at any time. It is removed from our servers;
>   backups are gone within 30 days.

Then a switch, off at first: "I am the parent or guardian of these children and agree to their results being kept as
described"; "Agree and Continue", enabled only with the switch on; "See the privacy policy in Settings for the details."; and "Sign Out".

**Workflow**
1. Agree sends `PATCH /v1/family {consent: true, timeZone}`.
2. The app asks for notification permission, and everything about the children on this device is sent.
3. Cancelling leaves the parent signed in without consent: nothing syncs, and Account Setup shows "One More Step".

**Rules.** The consent version is `2026-12`. If the service raises it, `consentAt` becomes null and every parent is asked
again. Consent belongs to the family, so a second parent joining a consented family is not asked for that family. The
service answers `consent_required` (403) to a parent's sync or pairing request without it.

**Android (suggestion).** Same words. Ask for `POST_NOTIFICATIONS` after agreeing, not before. Add a link that opens the privacy policy.

**Checks.** Before agreeing, a network capture shows no child's name. After agreeing, existing children and results arrive once.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`FamilyConsentSections`), [family.ts](../../../family/src/family.ts) (`CONSENT_VERSION`, `requireConsent`).

---

## 9. A second parent

**What and who.** Any consented parent can invite. The other parent signs in on their own device and joins.

### Screens

- **Parents section:** each member's name (else email, else "Parent"), the email below, "You" for oneself. Footer: "Another
  parent sees the same children and can plan lessons too."
- **"Add Another Parent":** opening it makes a code at once. Shows the code and "Send the Code", which shares: "Join our family in
  Daura: sign in under Settings, Account Setup, then choose "Join a Family With a Code" and enter \<code>."
  Footer: "The other parent signs in on their own device under Settings, Account Setup, then chooses "Join a Family With a
  Code". The code works once, for two days. They will see the children and their results, and can plan lessons."
- **"Join a Family With a Code":** only while the family has one member. Field "Code from the other parent"; button "Join" /
  "Joining…", enabled from 6 characters. Footer: "You will see that family's children and their results. Children you added
  only on this \<device> are added to that family too."

### Rules

| Rule | Value |
|---|---|
| Invitation code | 10 characters, once, 48 hours. Each visit to the screen makes another; earlier ones stay valid |
| Join tries | 10 an hour per account |
| Joining with children, or another parent, in one's own family | Refused, 409 `has_family`: "This account already has a family with children. Delete its data first, then join." |
| After joining | The joiner's old empty family is deleted, sync state is cleared, and everything is fetched |
| Roles | `owner` made the family; `parent` joined it. They differ only in deleting the family's data and removing a parent |
| Removing a parent | Owner only, by swipe, **with no confirmation on iOS**. The owner cannot leave |
| A removed parent | Stays signed in; the service gives them a new empty family at their next request |

**The trap.** To reach "Join", a parent must first sign in and consent to their *own* family. Consent sends any children on
the device at once, and joining is then refused. So the footer's promise about local children only works for children added
while offline. See Open points, 7.

**Android (suggestion).** Offer "I have a code from another parent" on the consent screen, before consent and before the
first upload. Use the system share sheet. Ask before removing a parent.

**Checks**
- An iPhone parent invites an Android parent, and the reverse. Both see the same children and either can plan.
- The same code fails the second time. A second parent sees no "Delete My Family's Data".

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`FamilyInviteView`, `FamilyJoinView`), [family.ts](../../../family/src/family.ts) (`invite`, `join`, `removeMember`).

---

## 10. Connecting a child's own device

**What and who.** A signed-in parent shows a code for one child. The child's device scans or types it and becomes that child's,
with no email and no password.

### On the parent's device ("Connect a Device")

1. Child's page → "Their Own Device". The app syncs first, so the child exists on the service, then asks for a code.
2. It shows: "On \<name>'s iPad or iPhone, open Daura, then Settings, Account Setup, and choose "This Is My Child's iPad" (or
   iPhone). Scan this code, or type the letters." Then the QR code, the letters as "ABCD EFGH", and "Works once, for 9:41".
3. When the time runs out, the countdown becomes "Make a New Code".
4. The app asks the service every **3 seconds** whether a new device has appeared.
5. When one has: "Connected", "The device is now \<name>'s. Lessons you plan for \<name> appear on it under Today." It closes after 1 second.
6. If a code could not be made: the error and "Try Again".

### On the child's device ("Connect to a Parent")

1. Account Setup → "This Is My Child's \<device>". It shows a camera scanner where the device supports one, and always a field.
2. Scanner footer: "Point the camera at the code on the parent's device: Settings, Account Setup, the child, Their Own Device."
3. The field: header "Or type the code" ("Type the code from the parent's device" without a camera), placeholder "8 letters and numbers".
   It writes capitals, adds a space after the fourth, and accepts a pasted link.
4. It connects by itself once 8 characters are there. Footer: "It connects by itself once the code is complete. This
   \<device> will show only that child. Lessons come from the parent, and results are sent to them: when your child practised,
   their score, and what they missed. Planning and deleting stay with the parent." While working: "Checking the code…".
5. The screen closes. Lessons arrive in the background: "Getting \<name>'s lessons…" shows in Account Setup.

| Problem | Behaviour |
|---|---|
| Wrong, used or expired | "That code did not work. Codes work once and for a few minutes: ask the parent to make a new one." The same code is not tried again until the field changes |
| Offline or another error | The message and "Try Again" with the same code |
| Opened by a link | It does **not** connect by itself, because a link can come from anywhere: "Make this \<device> your child's?", "Connect", "Use Another Code" |
| Link on a device already signed in or connected | Ignored silently |

### Rules

| Rule | Value |
|---|---|
| Code | 8 characters from `23456789ABCDEFGHJKMNPQRSTUVWXYZ` (no 0, O, 1, I, L), once, 10 minutes |
| New code for the same child | Cancels the earlier one |
| Tries | 20 per 10 minutes per internet address |
| QR content | `daura://pair?code=ABCD2345`, error correction M |
| Devices per child | The app allows one: the option is hidden while one is connected. The service does not limit it |
| Typing | Capitals and spaces do not matter to the service |

**On connecting, the device:** clears sync state, stores its `d_` key and the child's id, adds the child, turns sharing off,
shows only that child, registers for notifications, and syncs. Other children already on the device are hidden, not deleted.

**Android (suggestion)**
- Scan with the Google code scanner (no camera permission), or CameraX with ML Kit for an in-page preview (needs
  `CAMERA`). Limit it to QR codes, and always keep the field.
- Read **the same `daura://` text**: iPhone parents show it. Accept bare letters too.
- Add an intent filter for scheme `daura`, host `pair`. Phone camera apps may not open custom schemes, so do not rely on
  it. A verified `https` app link would work from any camera but needs the service's `link`, a hosted `assetlinks.json` and an iOS change.
- Draw the QR in black on white in dark mode too. Keep the screen awake while the code shows.
- Send `platform: "Android"` and a name of at most 80 characters (longer is refused). A model name such as "Galaxy S26" is enough.
- iOS shows any platform other than `iPadOS` as an iPhone, so an Android child would read "Own iPhone" until iOS changes.

**Checks**
- All four pairs: iPhone or Android parent, with iPhone or Android child.
- A code used once, one 10 minutes old, and one replaced by a newer one all fail with the message above.
- Turn on airplane mode, type the code, turn it off, tap Try Again: it connects.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`ConnectDeviceView`, `PairDeviceView`, `CodeField`),
[FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) (`FamilyLink`, `QRCode`, `FamilyDevice.locked`), [family.ts](../../../family/src/family.ts) (`startPairing`, `pair`), [crypto.ts](../../../family/src/crypto.ts).

---

## 11. Disconnecting

**From the parent's device**
- The device's button: "Disconnect \<device name>?" / "It stops receiving \<First name>'s lessons and sending results, and goes
  back to being a device of its own. You can connect it again with a new code."
- Or tap "This \<device>": "Have \<First name> practise on this \<device>?" / "\<device names> is disconnected from \<First name>.
  Lessons and results already sent are here; anything not sent yet stays on it." Button "Use This \<device>". It disconnects every device of that child.
- If the service answers 404, the device had already left: refresh and show no error.

**From the child's device.** Account Setup shows only:
- "This is \<name>'s \<device>" / "Lessons a parent plans appear under Today. Results are sent to the parent when this
  \<device> is online; practice works without the internet too."
- With recordings on: "A parent has turned on recordings: the voice recordings of practice are sent to them as well." With
  videos: "A parent has turned on recordings: the voice recordings of practice, and the camera clips of Noorani Qaida lessons, are sent to them as well."
- "Synced", then "Disconnect This \<device>": "Disconnect this \<device>?" / "Lessons stop arriving and results are no longer
  sent. What was practised here stays on this \<device>. A parent can connect it again with a new code." No parent's check is asked.

**Rules**
- The key stops working at once. A connected device in use checks every **30 seconds**, and whenever it is opened or syncs.
- When refused (401), it shows once: "A parent disconnected this \<device>. What was practised here stays on it."
- Leaving clears the key, role, family info and sync state. Lessons, results and recordings stay. All children on the device are visible again.
- Removing a child, or deleting the family's data, disconnects the devices too.
- The app leaves even if telling the service fails. The parent then still sees the device until they remove it.

**Android (suggestion).** Prefer the push plus a check on open. Poll only while the app is in front.

**Checks.** Disconnect from the parent: an open child's device shows the notice within about 30 seconds, keeps its history, and can plan again.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`bringBack`, `remove`, `child(_:)`), [FamilySession.swift](../../../ios/Daura/FamilySession.swift) (`keyRefused`, `leave`), [DauraApp.swift](../../../ios/Daura/DauraApp.swift).

---

## 12. Sync

**What and who.** Signed-in, consented parents and connected children's devices. Everything is saved on the device first;
sync sends differences and takes in what changed elsewhere. The lesson stores stay the only copy of lessons and results.

### When it runs

| Trigger | Detail |
|---|---|
| Something was saved | 1.5 seconds after the last save, so a run of changes goes together |
| The app comes to the front | Family refresh, then sync |
| A push arrives | Also in the background |
| Sign-in, consent, joining, connecting, changing a recordings switch, making a pairing code, opening Account Setup or a tapped result | At once |
| Back on free Wi-Fi | Only when video sync is on |

Only one sync runs at a time. One asked for meanwhile runs 1.5 seconds after the first ends. iOS has **no** retry after a
failure other than these triggers.

### Steps

1. **First time only:** send `{cursor, full: true, changes: []}` and take in pages until `more` is false. Everything is
   fetched before anything is sent. If interrupted, it continues from the saved cursor.
2. Compare each local record's fingerprint with what the service is known to have. The differences are pending.
3. Order them child, lesson, attempt, track, comment; send at most **50** at a time.
4. Handle `rejected`, then take in `changes`, then save the state.
5. Repeat until fewer than 50 were pending and `more` is false (at most 200 rounds).
6. Start recordings separately (section 16).

**Data-loss guard.** If the pending changes would delete every known child (2 or more), or more than 10 lessons that are
over half of those known, the app assumes it lost its data. It forgets its sync state and fetches everything instead.

### What each record holds

The service reads the outer fields; `plan`, `result` and `track` are the app's own models, stored as sent.

| Type | Id | `data` sent | A child's device may send |
|---|---|---|---|
| `child` | child UUID | `name`, `age?`, `relation?`, `stage?`, `stages?`. Other fields are dropped by the service | No |
| `lesson` | lesson UUID | `childId`, `kind`, `due`, `quick`, `plan` | Only `quick: true` |
| `attempt` | attempt UUID | `lessonId`, `childId`, `part`, `practisedAt`, `day`, `seconds`, `score`, `passed`, `right`, `total`, `missed`, `result` | Yes |
| `track` | `<child UUID>:<kind>` | `childId`, `kind`, `track` | Only the Qaida `page` |
| `comment` | comment UUID | `attemptId`, `childId`, `body` | No |

- `kind`: `qaida`, `nazra`, `hifz`. `part`: `full`, `missed`.
- `score` is 0 to 1, and with `passed` describes the **whole lesson** after this attempt: for `missed` it is the last full
  attempt improved by the rounds after it (`complete`). `passed` means `score >= minimum - 0.0001`.
- `right` and `total` count this attempt alone: items for the Qaida, words for the Qur'an.
- `missed`: Qaida item ids that were not `right`, or `"surah:ayah"`.
- `day` is the practising device's calendar day. `seconds` is limited to 0 to 86400.

**Not sent**
- Lessons without a child, or of a child no longer on the list
- An unfinished Qaida attempt (`started`)
- A quick practice with no attempts
- **Qur'an quizzes and their questions** (they stay on the device they were taken on). Qaida quizzes are ordinary lessons and do sync
- Lesson Setup defaults, tajweed choices, free practice, bookmarks, prayer log

### The models inside

The lesson documents describe these fully. This is what sync needs. **Bold** fields are required: iOS drops the whole record if one is missing.

| Model | Fields |
|---|---|
| Qaida `plan` | **`id`, `created`, `child`** (name)**, `from`, `to`, `repeats`, `tries`, `minimum`, `speed`** (`normal`\|`slower`)**, `attempts`** (always `[]`); `childID`, `camera`, `quick` (title), `chosen` (item ids), `due`, `own`, `quiz` {**`ask`, `retries`, `camera`**} |
| Qaida `result` | **`id`, `date`, `kind`, `seconds`, `items`** of {**`mark`, `result`** (`right`\|`close`\|`missed`\|`skipped`)**, `tries`**, `recording`, `attempt`, `clip`, `clipStart`} |
| Qaida `track` | **`marked`** (lesson number as text → date); `page`, `start`, `startSet`, `amount`, `daysOff` (1 is Sunday) |
| Qur'an `plan` | **`id`, `created`, `practice`** (`nazra`\|`hifz`)**, `child`, `surah`, `surahName`, `from`, `to`, `repeats`, `minimum`, `attempts`** (`[]`); `childID`, `lines`, `reciter`, `speed`, `tajweed`, `shown`, `due`, `quiz`, `picked`, `lead` |
| Qur'an `result` | **`id`, `date`, `kind`, `seconds`, `ayat`** of {**`ayah`, `levels`** (`ok`\|`tip`\|`maybe`\|`likely`)**, `tries`**, `tips` (word place as text → list), `recording`, `attempt`, `starts` (may hold nulls), `at`}; `tajweed`, `flow` |
| Qur'an `track` | `surah`, `ayah`, `startSet`, `amount` (tenths of a line), `daysOff`, `setup` {`repeats`, `minimum`, `reciter`, `speed`, `tajweed`, `shown`} |

`at` is seconds since **1 January 2001 UTC**, not 1970. Subtract 978307200 from Unix seconds.

### Merging what arrives

| Record | Rule |
|---|---|
| Child | Replaces the local one. Its new name goes into its lessons |
| Lesson | Replaces the local one, but **keeps local attempts and the unfinished attempt**. The outer `id` and `childId` win over those in `plan` |
| Attempt | Added if its id is new; attempts are kept in date order. Never changed. Skipped if its lesson is unknown |
| Qaida track | Fields that arrive replace local ones; absent fields stay |
| Qur'an track | Replaces the local one |
| Comment | Replaces the one with the same id |
| Deleted lesson or attempt | Removed, with its local recordings |
| Deleted child | As removing locally: planned lessons stay under Myself |

### Conflicts on the service

- Lessons, children, tracks, comments: the later `changedAt` wins; equal times are accepted. A time in the future becomes now.
- Attempts are written once. Sending one again changes nothing and is not an error.
- A child's device's `page` is merged into the stored track and is not compared by time.
- Deleted records stay deleted. A lesson cannot move to another child or change its `kind`.

| `rejected` reason | Meaning | What the app does |
|---|---|---|
| `stale` | The service has a later one | Treats it as settled; the current record is in `changes` |
| `deleted` | It was deleted | The same; the deletion is in `changes` |
| `forbidden` | Not allowed, or the id belongs to another family | The same; for another family's id nothing is sent back |
| `invalid` | Not acceptable as it is | Keeps it, and does not send it again until it changes |
| `gone` | Its child, lesson or attempt is not there | The same as `invalid` |

### Deleting

- A parent's device sends deletes for known records that are no longer here. What goes with a deleted child or lesson is not sent separately.
- A child's device never sends deletes; it only forgets that it knew the record.
- Deleting only the *recordings* of an attempt is local and is never sent.

### Errors

| Case | Result |
|---|---|
| Offline | Status "No connection. Check the internet and try again."; changes wait |
| 401 | The device leaves the family with a notice (sections 7, 11) |
| `consent_required` | Family refreshed; "One More Step" shows |
| Other | The service's message, or "Could not sync." |

### Data

`Application Support/Family/sync.json`: `cursor`, `started`, `known` (key → fingerprint, child, lesson), `changed` (key → time),
`refused` (key → fingerprint), `uploaded` and `fetched` (recordings). A key is `type:id` in lower case. The fingerprint is
FNV-1a of the record's JSON; it never leaves the device, so Android can use any method.

### Writing JSON that iOS can read

| Rule | Why |
|---|---|
| Write every required field, even at its default | kotlinx.serialization leaves defaults out unless `encodeDefaults = true`. iOS then **silently drops the record**. `attempts: []` is the easy one to miss |
| Leave out empty optionals (`explicitNulls = false`) | Matches iOS; null is accepted too |
| `ignoreUnknownKeys = true`, and keep the original JSON | iOS may add fields. Sending a lesson back without them would delete them for everyone |
| Never invent an enum value | An unknown value makes iOS drop the record |
| Dates inside models: `2026-12-22T10:00:00Z`. Outer times: with milliseconds, `…10:00:00.000Z`. Always UTC | iOS reads both forms |
| Ids in lower case outside; compare ignoring case | iOS writes capitals inside models. The service accepts either and answers in lower case |
| `day` from `LocalDate`, as `yyyy-MM-dd`, digits 0 to 9 | Not the display calendar or locale |
| Sort sets such as `daysOff` | Otherwise the fingerprint changes when the data did not |

**Android (suggestion)**
- Room holds records plus an outbox with the time of the **latest** edit. Write the record and its outbox row in one transaction.
- WorkManager: one unique sync job, with a network constraint and backoff, so changes go out without opening the app. A foreground sync for quick feedback.
- Before taking in a record, check for an unsent local edit and keep the later one. iOS does not (Open points, 10).
- Keep each request under 2 MB as well as under 50 changes; iOS checks only the count.
- Clear the sync state whenever the family id changes, or consent disappears.
- Save a record that cannot be read for later, instead of dropping it.

**Checks**
- Run every row of the models table from iOS to Android and back; nothing is lost, including an unknown field.
- Practise offline on an Android child, then connect: the iPhone parent gets one attempt with the same score, `missed` and day.
- Two parents edit the same lesson offline: both devices end with the later edit.
- A parent deletes a lesson while the child practises it offline: it stays deleted on both.
- 301 or more changes arrive over several pages with none missing.
- Kill the app during the first fetch: it continues, with no duplicates.

**Source.** [FamilySync.swift](../../../ios/Daura/FamilySync.swift), [FamilyStores.swift](../../../ios/Daura/FamilyStores.swift),
[QaidaLessons.swift](../../../ios/Daura/QaidaLessons.swift) and [QuranLessons.swift](../../../ios/Daura/QuranLessons.swift) (models, `merge`, `complete`),
[QuranQuiz.swift](../../../ios/Daura/QuranQuiz.swift), [sync.ts](../../../family/src/sync.ts), [db.ts](../../../family/src/db.ts).

---

## 13. Seeing results, and the overview

**What the iOS app does.** After sync, a child's results are in the normal lesson screens and in the "Children" card on
Today (documented elsewhere). There is **no separate overview screen**: the service has `GET /v1/overview`, but the app never calls it.

**A tapped "finished a lesson" alert** opens the lesson, for a parent only (section 3):
1. "Getting the result…" while it syncs.
2. The Qaida or Qur'an lesson.
3. If it is still missing: "Not here yet" / "The result has not reached this \<device>. Try again when you are online." The button is "Close".

**What the endpoint offers** (section 18): today's totals, seven days of seconds, a streak, the last attempt, up to 12 missed items
from the last 3 attempts, and the number of devices. The streak counts days in a row up to today, or up to yesterday if today has none yet, and looks back 400 days.

**Android (suggestion).** Match iOS first and calculate from local data, which works offline. Use the endpoint only if a summary screen is added on purpose.

**Checks.** Tap an alert with the app closed, in Myself, in a child's profile, and on the profile screen.

**Source.** [ProfileViews.swift](../../../ios/Daura/ProfileViews.swift) (`FinishedLessonView`), [HomeView.swift](../../../ios/Daura/HomeView.swift) (`ChildrenCard`), [overview.ts](../../../family/src/overview.ts).

---

## 14. Comments

**What and who.** A signed-in parent writes notes on an attempt; the child's device shows them.

**Screen** (a card on an attempt, Qaida and Qur'an)
- Parent: "Your Comments", each with its date and a delete button; "Write a comment" (1 to 4 lines) and "Send".
- Child's device: "From Your Parent", read only; hidden when there are none.
- Hidden without a role, or for an attempt without a child.

**Rules.** Trimmed, 1 to 1000 characters. Oldest first. A comment cannot be edited in the app; it is deleted without a confirmation. Every parent in the family
can delete any comment, and the card does not say who wrote it. Deleting the attempt, lesson or child deletes its comments. A **new** comment alerts the child's device.

**Data.** `Application Support/Family/comments.json`: `id`, `attempt`, `child`, `body`, `date`. The service also returns `authorId` and `createdAt`; the date shown on other devices is `createdAt`.

**Android (suggestion).** Kotlin's `String.length` counts as the service does, so it is the right limit. Show the composer only when `canPlan` and the role is `parent`. Offer Undo on delete.

**Checks.** An iPhone parent comments and an Android child sees it, and the reverse. A 1000-character comment with emoji is accepted.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`FamilyCommentsSection`), [FamilyStores.swift](../../../ios/Daura/FamilyStores.swift) (`FamilyComment`, `FamilyComments`).

---

## 15. Alerts

**Screen** ("Alerts and Recordings", signed-in parents): "A Lesson Is Finished" and "Weekly Summary", both on by default. Footer:
"The weekly summary comes on Sunday evening." They belong to the account, not the device.

| Message | Goes to | Text | `data` |
|---|---|---|---|
| Lesson finished | Parents with it on, except the session that made it | "\<Name> finished a lesson" or "\<Name> practised the missed ones" / "Noorani Qaida · 85% · Passed" (or "Not passed yet"; "Nazra Quran", "Hifz") | `kind: attempt`, `childId`, `lessonId`, `attemptId`, `practice` |
| The same, silent | Parents with it off | None | The same |
| New comment | That child's devices | "A note on your lesson" / the comment, cut to 140 characters | `kind: comment`, `childId`, `attemptId` |
| Something changed | The child's devices (all, for a recordings switch) and the other parents | None; wakes the app to sync | `kind: refresh` |
| Weekly summary | Parents with it on | "This week in Daura" / one line per child: "Sara: 4 days, 35 min, 3 lessons passed" or "Sara: no practice this week" | `kind: weekly` |

**Rules**
- A quick practice sends no alert.
- Only `attempt` alerts open something when tapped. The others just open the app.
- iOS shows no banner while the app is open.
- The weekly summary goes out in the hour that is Sunday 18:00 in the family's time zone, which is the zone of the last parent device that reported a change.
- The app registers its address at every launch. The system permission is asked after consent and when an alert switch is turned on.
- A connected child's device registers for messages but **never asks to show them** (Open points, 6).
- Signing out, disconnecting, joining and removal delete the address.

**Service work needed for Android**

[push.ts](../../../family/src/push.ts) sends only through Apple. It lowercases the token and accepts only 32 to 200 hexadecimal characters, so a
Firebase token gets 400 "The notification token is not valid.". Needed:
- A `provider` column in `push_tokens` (`apns` for existing rows), and `provider` in `POST /v1/push`
- Validation per provider, keeping Firebase tokens' letter case
- Sending through FCM HTTP v1, and removing the token when Firebase answers `UNREGISTERED`
- `collapse` → `collapse_key`

**Android (suggestion)**
- Send Firebase **data messages** and build the notification in the app, so text, channel and tap work in every state. Use high priority only for visible alerts.
- Channels: "Lesson finished", "Weekly summary", "Notes from a parent".
- Ask for `POST_NOTIFICATIONS` where the parent turns alerts on, and on a child's device after connecting.
- Register again from `onNewToken` and at launch. A `refresh` message enqueues the sync job.
- Do not show a lesson result over a child's profile on a shared phone without thought: it names the child and score.

**Checks**
- An iPhone child finishes; the Android parent is alerted once, and the tap opens that lesson. And the reverse.
- With the alert off, the result still appears without a banner.
- Uninstall, then finish a lesson: the service forgets the token.

**Source.** [FamilyApp.swift](../../../ios/Daura/FamilyApp.swift) (`FamilyAppDelegate`, `FamilyAlerts`), [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`FamilyAlertsView`),
[jobs.ts](../../../family/src/jobs.ts), [maintenance.ts](../../../family/src/maintenance.ts) (`scheduled`).

---

## 16. Voice recordings and camera clips

**What and who.** Off by default; a signed-in parent turns each on for the family. Until then only scores and missed items leave a device.

**Screen** ("Recordings" in "Alerts and Recordings"): "Sync Voice Recording" and "Sync Video Recording".
- Turning video on asks: "Sync your child's videos?" / "Camera clips of your child will be kept on Daura's server for 30 days,
  where only your family's parents and that child's device can get them. Voice recordings are synced with them." Buttons "Sync Videos", "Cancel".
- Footer: "Off: only scores and what was missed leave a child's device. / Voice: you can listen to their practice and leave a
  comment. Recordings stay until you delete the attempt or your family's data. / Video: small copies of the camera clips of
  Noorani Qaida lessons and quizzes, sent over Wi-Fi and kept on the server for 30 days. Turning either off stops sending; turning voice off also turns video off."

### Workflow

1. After each sync, recordings run on their own; nobody waits. The status is "Syncing recordings…".
2. **Voices first**, then clips, and clips only on a network that is neither metered nor in data-saving mode.
3. **Sending:** for a file here, not yet sent, whose attempt the service has: make a small copy and upload it.
4. **Fetching:** for a file the attempt names but this device lacks: list the attempt's files, download, convert. The **12 latest** attempts per round.
5. If only some files were there, the attempt is asked again at later syncs until it is 2 days old.
6. If the service says `recordings_off` or `videos_off`, stop. Another refusal skips that file, and it is tried at the next sync.

### Rules

| | Voice | Camera clip |
|---|---|---|
| On the device that made it | `NNN.wav`, 16-bit mono (16 kHz for the Qaida) | `NNN.mp4` |
| Number `NNN` | Qaida: item's place; Qur'an: the ayah | Same as its voice |
| Sent as | `NNN.m4a`: AAC, mono, 32 kbit/s, same sample rate | `NNN.mp4`: HEVC, 240 × 240, about 70 kbit/s, a key frame each second, no sound, original frame times |
| Kept after fetching as | 16-bit mono WAV under the original name | As it came |
| Network | Any | Free Wi-Fi or cable |
| Largest upload | 10 MB | 25 MB |
| Kept on the service | Until the attempt, lesson, child or family is deleted | 30 days after it was sent |
| Too old to send | No limit | Practised more than 30 days ago |

- A clip that is already smaller than its copy goes as it is. A clip goes only if its voice exists.
- Video needs voice: the service turns voice on with video, and video off with voice.
- Turning a switch off keeps what was already sent (clips still expire). Children's devices learn of it with the next sync.
- Older files may be on the service as `NNN.wav`. Look for the `.m4a` first, then the original name.

**Data.** `Application Support/QaidaLessons/Recordings/<ATTEMPT UUID>/` and `QuranLessons/Recordings/…`, left out of backups.
`uploaded` holds `attempt/name`; `fetched` holds `attempt` for voice and `attempt/video` for clips.

**Android (suggestion)**
- Media3 Transformer or MediaCodec for the copies. Do not copy `withoutFiller`: it repairs a quirk of Apple's file writer.
- HEVC from Android must play on iPhone, which needs the `hvc1` tag. Test it; if any target phone fails, send H.264, which every iPhone plays.
- WorkManager with `NetworkType.UNMETERED` for clips and `CONNECTED` for voice. Long uploads need a `dataSync` or user-initiated job.
- Send a real `Content-Length`; the service refuses an upload without one (400 "The recording is empty.").
- Files in `filesDir`, excluded in `dataExtractionRules`.
- Clips belong to phase 6 of the plan, but build the names, flags and fetching in phase 5.

**Checks**
- With both off, a capture shows no request to `/v1/recordings`.
- An Android child's voice plays on an iPhone and the reverse; word highlighting stays in step.
- Clips wait on mobile data and go on Wi-Fi. Voice and picture stay together on the other platform.

**Source.** [FamilyClip.swift](../../../ios/Daura/FamilyClip.swift) (`FamilyClip`, `FamilyNetwork`), [FamilySync.swift](../../../ios/Daura/FamilySync.swift) (`transferRecordings`, `transfer`), [recordings.ts](../../../family/src/recordings.ts).

---

## 17. Sign out and delete

"Account and Data":

| Action | Who | Text | Effect |
|---|---|---|---|
| "Sign Out" | Any parent | "Lessons and results stay on this \<device> and with your family." No confirmation | Ends this session only |
| "Delete My Family's Data" | Owner | "Delete your family's data?" / "Every child, lesson, result and recording kept on our servers is deleted, and the children's devices are disconnected. What is on each device stays on it. This cannot be undone." Then: "Your family's data was deleted from our servers." | The account and family stay, both recording switches go off, and consent is asked again |
| "Delete My Account", owner | Owner | "Delete your account?" / "Your account and everything kept for your family on our servers are deleted, and the children's devices are disconnected. What is on each device stays on it. This cannot be undone." | Family and account deleted. A second parent stays signed in with a new empty family |
| "Delete My Account", second parent | Second parent | "Your account is deleted and you leave the family. The family's data stays with the parent who made it." | Account deleted |

**Rules**
- **Nothing on a device is ever deleted by these.** After deleting the family's data and agreeing again, what is on this device is sent again.
- Sign out works offline: the app leaves even if the request fails, and the session then ends by age. Deleting needs a connection.
- Nightly exports are kept 30 days. A restore deletes again whatever was deleted since.

**Android (suggestion).** Same three actions. Google Play also needs a **web page** for account deletion; the service has none. Revoke nothing at Google, but call `clearCredentialState()` on sign-out.

**Checks**
- Delete the family's data on Android: an iPhone child shows the disconnected notice and keeps its history.
- Sign out in airplane mode, sign in again: no duplicates.

**Source.** [FamilyViews.swift](../../../ios/Daura/FamilyViews.swift) (`FamilyAccountView`), [family.ts](../../../family/src/family.ts) (`eraseFamily`), [auth.ts](../../../family/src/auth.ts) (`deleteAccount`), [db.ts](../../../family/src/db.ts).

---

## 18. Service contract

Base address: a build setting (`FAMILY_API_URL` in [project.yml](../../../ios/project.yml)). Empty hides everything about families.
`Authorization: Bearer <key>`, JSON bodies, 30-second timeout on iOS. "Empty" below is status 204 with no body.

### Endpoints

| Method and path | Key | Request | Answer |
|---|---|---|---|
| `GET /v1/auth/options` | None | | `{apple, google, email}` as booleans |
| `POST /v1/auth/apple` | None | `{identityToken, nonce, name?, deviceName}` | Signed in |
| `POST /v1/auth/google` | None | `{idToken, deviceName}` | Signed in |
| `POST /v1/auth/email/start` | None | `{email}` | Empty |
| `POST /v1/auth/email/verify` | None | `{email, code, name?, deviceName}` | Signed in |
| `POST /v1/auth/signout` | Parent | `{}` | Empty |
| `PATCH /v1/account` | Parent | `{name?, notifyLessons?, notifyWeekly?}` | `{account}` |
| `DELETE /v1/account` | Parent | | Empty |
| `GET /v1/family` | Any | | Family |
| `PATCH /v1/family` | Parent | `{consent?: true, recordings?, videos?, timeZone?}` | Family |
| `POST /v1/family/erase` | Owner | `{confirm: true}` | Empty |
| `POST /v1/family/invites` | Parent | `{}` | `{code, expiresAt}` |
| `POST /v1/family/join` | Parent | `{code}` | Empty |
| `DELETE /v1/family/members/{accountId}` | Owner, or oneself | | Empty |
| `POST /v1/children/{childId}/pairing` | Parent | `{}` | `{code, link, expiresAt}` |
| `POST /v1/pair` | None | `{code, name, platform}` | `{key, device: {id}, child, family: {recordings, videos}}` |
| `DELETE /v1/devices/{deviceId}` | Parent | | Empty; 404 if already gone |
| `DELETE /v1/device` | Child's device | | Empty |
| `POST /v1/sync` | Any | Below | Below |
| `GET /v1/overview?day=2026-12-22` | Any | | Below. Not used by iOS |
| `POST /v1/push` | Any | `{token, environment}` | Empty |
| `PUT /v1/recordings/{attemptId}/{name}` | Any | File bytes | Empty |
| `GET /v1/recordings/{attemptId}` | Any | | `{recordings: [{name, size}]}` |
| `GET /v1/recordings/{attemptId}/{name}` | Any | | File bytes |
| `DELETE /v1/recordings/{attemptId}` | Parent | | Empty. Not used by iOS |

`name` of a recording: three digits and `.m4a`, `.wav` or `.mp4`.

### Shapes

**Signed in:** `{"token": "p_…", "created": true, "account": {"id", "email", "name"}}`

**Family, for a parent**
```json
{
  "role": "owner",
  "account": {"id": "…", "email": "…", "name": "…", "notifyLessons": true, "notifyWeekly": true},
  "family": {"id": "…", "recordings": false, "videos": false, "timeZone": "Asia/Riyadh", "consentAt": "2026-12-22T10:00:00.000Z", "consentVersion": "2026-12"},
  "members": [{"id": "…", "role": "owner", "name": "…", "email": "…", "me": true}],
  "children": [{"id": "…", "name": "Sara", "age": 7, "stages": ["qaida"]}],
  "devices": [{"id": "…", "childId": "…", "name": "…", "platform": "iOS", "connectedAt": "…", "lastSeenAt": "…"}]
}
```
`role` is `owner`, `parent` or `child`. iOS ignores `children` here and takes them from sync.

**Family, for a child's device:** `{"role": "child", "device": {"id"}, "child": {…}, "family": {"recordings", "videos"}}`

**Sync request**
```json
{"cursor": 120, "full": false, "changes": [
  {"type": "attempt", "id": "3f0c…", "changedAt": "2026-12-22T10:00:00.000Z", "data": {"lessonId": "…"}},
  {"type": "lesson", "id": "91ab…", "changedAt": "2026-12-22T10:01:00.000Z", "deleted": true}
]}
```

**Sync answer**
```json
{"cursor": 134, "more": false,
 "changes": [{"type": "lesson", "id": "…", "changedAt": "…", "data": {"childId": "…", "kind": "qaida", "due": null, "quick": false, "plan": {}}}, {"type": "comment", "id": "…", "deleted": true}],
 "rejected": [{"type": "child", "id": "…", "reason": "stale", "message": "…"}],
 "family": {"recordings": false, "videos": false}}
```
- `changes` come in the order child, lesson, attempt, track, comment. Attempts also carry `kind`, taken from their lesson.
- `cursor` is a place in one change log; keep the larger of the old and new. A page is 300 log entries, and several about one record arrive as one.
- What this session or device sent is left out, unless `full` is true.
- A child's device is sent only its own child's records.

**Overview:** `{day, children: [{id, name, today: {attempts, seconds, score, passed, kinds}, week: [{day, seconds} × 7], streak, lastPractisedAt, last: {attemptId, lessonId, kind, score, passed}, missed: [{kind, item}], devices}]}`.
`score` is an average, or null.

### Limits

| | |
|---|---|
| Changes in one sync | 100 (iOS sends 50) |
| Sync request | 2 MB; other JSON requests 64 KB |
| `plan`, `result`, `track` | 64 KB, 256 KB, 16 KB |
| `missed` | 500 items of up to 40 characters; the rest are dropped |
| Names of children, parents, devices | 80 characters |
| `platform` | 20 characters |

### Errors

Always `{"error": {"code", "message"}}`. Show `message`; act on `code`.

| Status | Codes |
|---|---|
| 400 | `invalid` |
| 401 | `unauthorized`, `device_disconnected`, `invalid_token`, `wrong_code` (email) |
| 403 | `forbidden`, `consent_required`, `recordings_off`, `videos_off`, `video_expired` |
| 404 | `not_found`, `wrong_code` (pairing, invitation) |
| 409 | `has_family` |
| 413 | `too_large` |
| 429 | `too_many` |
| 500, 502, 503 | `server_error`, `email_failed`, `not_configured` |

Treat 401 as "leave the family" only for calls made with a key. `wrong_code` and `invalid_token` come from calls without one.

### Where the service or iOS app assumes Apple

| Place | Needed for Android |
|---|---|
| `push.ts`, `push_tokens` | Section 15 |
| `GOOGLE_CLIENT_IDS` has only the iOS client | Add the Web client id |
| `EMAIL_FROM` is empty | Set it up, or Android has only Google |
| `APPLE_BUNDLE_ID` is the only Apple audience | Change only if Apple sign-in comes to Android |
| `auth/options` always says `apple: true` | Android ignores it |
| `pair` calls an unnamed device "iPhone" | Always send a name |
| Pairing `link` is `daura://` only | Works in the app's scanner; see section 10 |
| iOS shows every non-iPad as an iPhone, and its texts say "iPad or iPhone" | Teach iOS `platform: "Android"` and change the wording |
| "Check for Updates" asks the App Store | Use Play In-App Updates |
| Privacy text says Apple delivers alerts and iOS checks the lock | Rewrite for Google and Android |

**Source.** [index.ts](../../../family/src/index.ts), [http.ts](../../../family/src/http.ts), [FamilyAPI.swift](../../../ios/Daura/FamilyAPI.swift),
[0001_init.sql](../../../family/migrations/0001_init.sql), [0002_videos.sql](../../../family/migrations/0002_videos.sql), [family/README.md](../../../family/README.md).

---

## 19. Open points

Found by reading the code, and not fixed. Decide each one before building the Android version of it.

**To decide**

1. **The lock.** Commit `a8c81cd` had a 4-digit PIN: PBKDF2-SHA256 with 100,000 rounds and a 16-byte salt in the Keychain,
   and waits of 30 seconds after the 3rd wrong try, 60 after the 4th, and 300 after each one from the 5th. Commit `6e02f91` removed
   it, with the lock on by default. Commit `cff8d97` makes the lock off by default,
   and this document follows it. [PLAN.md](../../PLAN.md) phase 5 now follows the new lock.
2. **Decided: [A9](README.md#7-agreed-android-rules).** **A connected child's device can be disconnected by the child**, with no check. Intended?
3. **Decided: [A6](README.md#7-agreed-android-rules).** **A child can delete a Qaida lesson's recordings** in a child's profile or on their own device. Only attempts are protected.
4. **Remove alert and code differ.** The alert says only lessons not passed yet stay under Myself. The stores keep every planned lesson, passed ones too.

**Likely bugs in the iOS app: do not copy**

5. **Comment box in a child's profile.** On a signed-in parent's shared device the comment card checks only that the device is a
   parent's. A child sees "Your Comments", the field and the delete buttons. Nothing is saved, but typed text disappears.
6. **Child's device alerts.** It never asks for notification permission, so "A note on your lesson" is not shown unless
   prayer reminders were allowed before.
7. **Joining with local children** is refused in the normal order of steps (section 9), although the screen promises they are added.
8. **Changed family, old sync state.** When the owner removes a second parent or deletes the family's data, that parent's device keeps
   its `known` list. After agreeing again it does not resend what it thinks is there, and new results can be refused as `gone`.
   A removed parent's copies also keep ids that belong to the old family, which the service refuses as `forbidden`.
9. **Time of an offline edit.** The time of the *first* unsent edit is kept. A record edited at 10:00 and 12:00 is sent as
   10:00, and loses to another parent's edit at 11:00.
10. **Arriving records overwrite unsent local edits** without comparing times: during the first fetch, for edits made while a request is on its way, or
    with more than 50 pending.
11. **`daysOff` order.** Swift writes a set in a different order each run (checked). A track with two or more days off can look
    changed after a restart, be sent with a new time, and overwrite a newer one.
12. **`day` uses the device's calendar.** With an Islamic calendar set, it gives the year 1448 (checked), which the service
    accepts. Summaries and streaks for that child are then wrong.
13. **A track from the parent carries the parent's copy of `page`,** so changing a child's plan can move the child's open Qaida page back.
14. **Deleting two or more children at once,** when they are all of them, looks like data loss. They come back.
15. **An attempt whose recordings never reach the service** is asked about at every sync. Twelve of those hold up fetching of older ones.
16. **Names over 80 characters** are refused as `invalid`, and that child's lessons as `gone`, with nothing shown to the parent.
17. **Large requests.** 50 long attempts can pass 2 MB. The whole request is refused, again at every sync.

**Service**

18. **Debug push.** iOS debug builds send `environment: "development"`; the service knows only `sandbox` and treats it as production.
19. **"Online just now" is rarely right.** `lastSeenAt` is updated at most once an hour.
20. **Weekly summary and daylight saving.** The hour is worked out only when a time zone is sent, and the app sends it only when it changes. It is an hour off after a clock change.
21. **A second parent cannot leave** from the app, although the service allows it. Their only way out is deleting their account.
22. **READMEs.** `family/README.md` describes an overview the app never requests; the app's "What's New" text makes a similar promise.

**Not verified here.** Nothing was run against the live service. How Samsung's camera treats `daura://` codes, and whether HEVC clips from
the target phones play on iPhone, need real devices.
