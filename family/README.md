# Daura family service

The server behind **Settings → Account Setup** in the Daura apps ([ios/](../ios/) and [android-native/](../android-native/)): a parent signs in, connects each child's
device with a one-time code, plans lessons that appear on the child's device, and sees the results. It implements
issues #15 (what it does) and #16 (Stage 1: everything on Cloudflare).

The app talks only to this service. What is behind it can change later without an app update.

| Part | Cloudflare product | What for |
|---|---|---|
| API | Workers | Every request from the app |
| Database | D1 | Accounts, families, children, devices, lessons, results |
| Files | R2 | Voice recordings and camera clips (each only when a parent turns them on) and the daily exports |
| Jobs | Queues | Notifications and large clean-ups, after the request that caused them |
| Email | Email Sending | Sign-in codes |
| Timers | Cron Triggers | Weekly summaries, the daily export, the size check |

## What you need to provide

Everything is developed and tested against local stand-ins. To go live, these have to exist:

1. **Workers Paid plan** on the Cloudflare account (Queues and the larger D1 limits need it).
2. **A D1 database.** Put its id in `wrangler.jsonc` where it says `REPLACE-WITH-D1-DATABASE-ID`.
   ```bash
   npx wrangler d1 create daura-family
   ```
3. **Two R2 buckets.**
   ```bash
   npx wrangler r2 bucket create daura-family-recordings
   ```
   ```bash
   npx wrangler r2 bucket create daura-family-exports
   ```
4. **A queue.**
   ```bash
   npx wrangler queues create daura-family-jobs
   ```
5. **An address of your own** on a domain in the Cloudflare account, for example `family.example.com`. Uncomment
   `routes` in `wrangler.jsonc` and put it there. The app is built with this address, so choose one to keep.
6. **Apple push key** (Apple Developer → Keys → Apple Push Notifications service). Three secrets:
   ```bash
   npx wrangler secret put APNS_KEY
   ```
   ```bash
   npx wrangler secret put APNS_KEY_ID
   ```
   ```bash
   npx wrangler secret put APNS_TEAM_ID
   ```
   `APNS_KEY` is the whole text of the `.p8` file. Without these the service works; it just sends no notifications.
7. **An admin token** of your own making (long and random), for the status and restore routes:
   ```bash
   npx wrangler secret put ADMIN_TOKEN
   ```
8. **Optional: email sign-in.** Turn on Email Sending for the domain, then set `EMAIL_FROM` in `wrangler.jsonc`
   (for example `signin@example.com`) and the name beside it, `EMAIL_FROM_NAME`. Left empty, the app offers no email sign-in.
9. **Optional: Google sign-in.** Create an iOS OAuth client for bundle id `com.mujassir.daura` in Google Cloud,
   put its client id in `GOOGLE_CLIENT_IDS` here and in `GOOGLE_CLIENT_ID` in `ios/project.yml`. Left empty, the
   app offers no Google button. (App Store rule: offering Google requires offering Apple, which is always on.)
   For **Android**, also create a *Web* OAuth client, plus one Android client for the package `com.mujassir.daura` with
   each signing SHA-1 (debug, upload and Play). Add the **Web** client id to `GOOGLE_CLIENT_IDS`, separated by a comma,
   and set it as `daura.googleWebClientId` in `android-native/gradle.properties`. The Android app has no Apple button, so
   it needs Google or email sign-in to be on.
10. **Optional: a size warning.** `ALERT_WEBHOOK` (a secret) receives a JSON message when the database passes
    `SIZE_ALERT_BYTES` (4 GB). Without it the warning only goes to the logs.
11. **Optional: notifications on Android.** In a Firebase project with the Android app `com.mujassir.daura`: Project
    settings → Service accounts → Generate new private key. The whole JSON file is one secret:
    ```bash
    npx wrangler secret put FCM_SERVICE_ACCOUNT < service-account.json
    ```
    Delete the file afterwards. Without the secret everything else works; Android phones then sync when they are opened
    and in the background now and then. The app needs its half too: see the `daura.firebase…` lines in
    `android-native/gradle.properties`.

In the Apple Developer account, the app id `com.mujassir.daura` needs the **Sign in with Apple** and
**Push Notifications** capabilities. In the app, set `FAMILY_API_URL` in `ios/project.yml` to the address from
step 5 and run `xcodegen generate` in `ios/`. While it is empty the app has no Family screen at all.

## Commands

```bash
npm install
```
```bash
npm test
```
```bash
npm run typecheck
```
```bash
npm run dev
```
```bash
npm run migrate
```
```bash
npm run deploy
```

`migrate` applies `migrations/` to the live database; run it before the first `deploy`, and **before** the `deploy` that
needs a new migration (`0003_push_provider.sql` is needed by the version that sends to Android).

## How it is built

- `src/index.ts` — the routes.
- `src/access.ts` — **who may do what, in one place.** A parent plans, changes and deletes; a child's device may
  only add results, make its own quick practice, say which page is open, and read its own child's data.
- `src/db.ts` — **every SQL statement, in one place**, in plain SQL that also runs on Postgres (numbered
  placeholders, text ids, text UTC times, no SQLite-only functions). Moving the heavy part to Supabase later
  (issue #16, Stage 2) means rewriting this file and nothing else.
- `src/auth.ts`, `src/idtoken.ts`, `src/email.ts` — parents sign in with Apple, Google or an emailed code. The
  service checks Apple's and Google's signed tokens itself and keeps its own sessions; there is no auth library
  to migrate away from later.
- `src/family.ts` — families, consent, the second parent, connecting and disconnecting devices, deleting data.
- `src/sync.ts` — the one sync route (below).
- `src/overview.ts` — who practised today, streaks, missed items, from the daily summaries.
- `src/push.ts`, `src/fcm.ts`, `src/jobs.ts` — notifications through Apple's push service and, for Android, Firebase
  Cloud Messaging; and the queue. `POST /v1/push` takes `{token, provider, environment}`; `provider` is `fcm` on Android
  and may be left out for Apple's (`apns`). Android gets data messages only: the notice's `data`, with `title` and
  `body` in it when there is something to show, and the app builds the notification.
- `src/recordings.ts` — voice recordings and camera clips in R2, refused unless the family turned them on. Clips
  are deleted after 30 days (`VIDEO_DAYS`).
- `src/maintenance.ts` — the daily export, restore, and the size check.

### Signing in and connecting

A parent's session and a child's device each hold a random key; only its SHA-256 is stored. A parent asks for a
**pairing code** for one child: 8 letters and digits, good once, for 10 minutes, shown as a QR code
(`daura://pair?code=…`). The child's device trades it for its own key. A parent can cancel a device's key at any
time; the device then keeps what is on it and stops syncing.

Nothing about a child is accepted until a parent has agreed to the consent text in the app (`consent_required`).

### Sync

`POST /v1/sync` with `{ cursor, changes }` both sends and fetches. The app saves on the device first and sends
when it is online; sending the same thing twice changes nothing.

- Ids are made on the device (UUIDs). Times are UTC. Every record carries when it last changed.
- Lessons, children, tracks and comments: the later change wins. Results (attempts) are only ever added or
  deleted, never changed.
- Every accepted change is written to a change log; `cursor` is a place in it. A device gets what changed since
  its cursor, 300 records a page.
- A change that is not allowed comes back in `rejected` with a reason, along with the record as it stands.
- Each new result updates that child's summary for the day, which the overview and the weekly summary read.

### Backups and restore

Every night the whole database is exported to the exports bucket as one file per table (`exports/<day>/`), kept
for `EXPORT_KEEP_DAYS` (30). To check a restore, or to do one, deploy to an **empty** database and call:

```bash
curl -X POST https://family.example.com/admin/restore -H "Authorization: Bearer $ADMIN_TOKEN" -H "Content-Type: application/json" -d '{"day":"2026-12-21"}'
```

Every deletion (a family's data, or an account) is also noted in the exports bucket under `erasures/`. A restore
deletes again whatever was deleted after the export was made, so an older export cannot bring a family back. The
test suite exports from one instance and restores into another; do the same against the live exports from time
to time.

```bash
curl https://family.example.com/admin/status -H "Authorization: Bearer $ADMIN_TOKEN"
```

shows the database size and the last export.

### Deleting

`POST /v1/family/erase` (the app's "Delete My Family's Data") removes every child, lesson, result, device and
recording of the family. `DELETE /v1/account` deletes the account, and the family with it if this parent made it.

## Tests

`npm test` runs the Worker as Cloudflare does, locally (Miniflare), with a real D1 and R2 and stand-ins for
Apple's and Google's push services and for Apple's and Google's signing keys: sign-in, consent, pairing, permissions between
families and between a parent and a device, sync conflicts and paging, summaries and streaks, notifications,
recordings, deletion, export and restore. `test/android-records.json` holds records written by the Android app's own
code (its tests keep the file up to date), and `test/android-records.test.mjs` sends them through the service.

## Not built yet

- **Teachers** (the end of phase 4 in issue #15). The roles are in one place (`access.ts`) to add one.
- **Stage 2** of issue #16 (Supabase). Deliberately left: nothing here depends on it.
- Not tried against the real services from this repository: Apple's push service, Firebase, Email Sending, and real
  Apple and Google sign-in tokens. They are tested against stand-ins that follow the documented formats.
