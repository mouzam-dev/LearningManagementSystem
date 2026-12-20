# Mobile apps

Capacitor shells for Daura-e-Ilmiyah Shariyah. The apps carry the site's pages; data comes from
the live API at https://duare-shariye.fly.dev. Rebuild when the icon, name, version, plugins or
bundled pages change. `www/offline.html` shows when a remote load fails.

## iPhone app

The iPhone project lives in `ios/` (Swift Package Manager, iOS 15+). Bundle id
`org.dauraeilmiyah.shariyah`, same as Android. Version `1.5.2` (build 8) matches the current
Android app.

```bash
cd mobile
npm install
npm --prefix ../lms-angular install
npm run web
npx cap sync ios
npx cap open ios          # then Run in Xcode, or:
xcodebuild -project ios/App/App.xcodeproj -scheme App -configuration Debug \
  -destination 'id=<device-udid>' -allowProvisioningUpdates build
```

Unlock the phone before launching from the Mac. First install from this Mac may ask you to
trust the developer certificate under Settings → General → VPN & Device Management.

The iPhone build does not use the Android APK update banner. Live translate, speech and prayer
notifications use the same Capacitor plugins as Android, with microphone and speech permission
prompts on first use.

## Build the APK (Windows)

Needs Java 21 and the Android SDK (platform 36, build-tools 36):

```powershell
$env:JAVA_HOME = (Get-ChildItem "$env:LOCALAPPDATA\Java\jdk-21*")[0].FullName
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
npm install
npm run apk     # -> android/app/build/outputs/apk/release/app-release.apk
```

## Releasing a new Android version

1. Bump `versionCode` (+1) and `versionName` in `android/app/build.gradle`, then `npm run apk`.
2. Copy `android/app/build/outputs/apk/release/app-release.apk` to
   `lms-angular/public/app/Daura-e-Ilmiyah.apk` and set the same `versionCode` / `versionName`
   (and a one-line `notes`) in `lms-angular/public/app/version.json`.
3. Deploy the site. Phones running an older app see a "New app version" banner with a Download
   button; the APK is always at https://duare-shariye.fly.dev/app/Daura-e-Ilmiyah.apk.

## What the apps add over the website

- Downloads (certificate PDF, CSV exports) open the system share sheet: save, print, WhatsApp.
- Live classes open in an in-app browser tab (camera and microphone work there).
- Live translate, speech recognition, and prayer-time notifications, when those plugins are present.
- Android update banner (above). Push notifications once Firebase is set up (below).

## Push notifications (Firebase)

The server already sends every in-app notification as a push (`FcmPushSender`); it stays off
until both halves exist:

1. Firebase console -> Add project -> Add app -> Android, package `org.dauraeilmiyah.shariyah`.
   Download `google-services.json` into `android/app/` (it is not a secret).
2. `npm install @capacitor/push-notifications@8`, bump the version, `npm run apk`, release.
   (The plugin is left out until step 1: without the file it would crash on start-up.)
3. Firebase -> Project settings -> Service accounts -> Generate new private key, then
   `./deploy/fly/set-firebase-push.ps1 -KeyFile <the downloaded .json>` and delete the file.

## Signing key - back it up

`android/daura-release.keystore` + `android/keystore.properties` sign the app. They are not in git.
Phones only accept an update signed with the same key, so keep a copy somewhere safe (e.g. a private
drive). Without them a new build can't be installed over the old app.
