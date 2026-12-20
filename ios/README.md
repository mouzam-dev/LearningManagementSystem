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
