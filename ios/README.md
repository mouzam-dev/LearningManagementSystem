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

- A sidebar lists every part of Daura (Today, the Qur'an, Learn, Prayer, Translate, Settings), with the chosen part beside it (`PadViews.swift`).
- Today sets its widgets two to a row, in the order chosen in Customize Today. The surahs are a grid of cards, and Prayer puts the times beside the tracker and prayer tools.
- In landscape the mushafs open as a book: two pages side by side, the odd page on the right, turned a spread at a time.
- Lists and reading screens keep to a readable column (`ReadableWidth` and `ReadableBar` in `Theme.swift`).
- iPad turns every way and runs in Split View, Slide Over and Stage Manager. A narrow window gets the iPhone's tabs.
