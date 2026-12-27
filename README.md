# SpeakWrite AI — Native Android

> একটি native Java Android app — কোনো WebView নেই। Bengali/English voice-to-text, Gemini text transformation, Firebase Auth/RTDB sync, History এবং floating voice overlay সহ।

## Screenshots

<p align="center">
  <img src="docs/screenshots/home-voice.jpg" alt="SpeakWrite AI voice screen" width="360">
  <img src="docs/screenshots/intro-onboarding.jpg" alt="SpeakWrite AI onboarding" width="360">
</p>

## Features

- Android `SpeechRecognizer` এবং native `MediaRecorder`
- Live/record voice capture, partial text reveal এবং duplicate merge
- 13 built-in text transformation mode
- Settings থেকে প্রতিটি mode-এর নাম ও Gemini task prompt edit
- Gemini `generateContent` এবং audio transcription
- Multiple Gemini API keys এবং model selection
- Firebase Email/Password + Realtime Database sync
- Voice History, Favorites, Search, Copy, Share ও Delete
- Floating voice overlay, edge-snap bubble এবং compact capture pill
- Light/Dark theme, Hind Siliguri font এবং glass-style interface
- Android Views UI — no WebView, no React Native wrapper

## Prompt architecture

প্রতিটি Gemini request-এ **shared global rules + selected mode prompt** যায়:

```text
systemInstruction:
  GLOBAL RULES
  MODE-SPECIBLE INSTRUCTIONS (<mode-id>)
  optional target-language instruction

contents:
  role: user
  text: USER_TEXT
```

Original mode-এর default prompt Bengali output নিশ্চিত করে। অন্য mode prompt-এর জন্য target language পৃথকভাবে যোগ হয়। Custom mode-এ ব্যবহারকারীর instruction আলাদা করে `CUSTOM INSTRUCTIONS` অংশে যায়। Future mode যোগ করলেও `GLOBAL_RULES` স্বয়ংক্রিয়ভাবে request-এ যুক্ত হবে।

## Download

Latest signed APK:

- [SpeakWrite-Native.apk](./SpeakWrite-Native.apk)
- Package: `com.speakwrite.sahinshazi`
- minSdk: 26
- targetSdk: 34
- Version: 1.0.0

## Build from source (Termux/Linux)

```bash
pkg install aapt2 openjdk-21 gradle? 2>/dev/null || true
cp local.properties.example local.properties
```

`local.properties`-এ private Firebase and signing settings দিন:

```properties
FIREBASE_API_KEY=YOUR_FIREBASE_WEB_API_KEY
FIREBASE_RTDB_URL=https://YOUR_PROJECT-default-rtdb.firebaseio.com
KEYSTORE_PASS=YOUR_LOCAL_KEYSTORE_PASSWORD
```

Then:

```bash
bash build.sh
```

Required tools: `aapt2`, `javac`, `d8`, `jar`, `keytool`, `apksigner` এবং Android platform 34 `android.jar`।

## Security

- `local.properties`, `*.jks`, signing passwords এবং APK outputs gitignore করা আছে।
- Firebase API key is a public client configuration; secure Firebase Auth/Realtime Database rules are required.
- Restrict the Gemini API key to Android package names/app fingerprints and required APIs.
- Gemini API keys entered in-app are user-provided; never commit or publish a real Gemini key.
- Firebase rules must allow `users/{uid}` only to `auth.uid == uid`.

## Project structure

```text
src/com/speakwrite/sahinshazi/  Java source
res/drawable/                  vector icons and UI assets
res/drawable-nodpi/            generated illustrations and logo
assets/fonts/                  Hind Siliguri fonts
docs/screenshots/              README screenshots
build.sh                       local/offline Termux build script
AndroidManifest.xml            permissions and native app manifest
```

## Permissions

- `INTERNET`
- `RECORD_AUDIO`
- `MODIFY_AUDIO_SETTINGS`
- `SYSTEM_ALERT_WINDOW` for floating voice bubble
- `FOREGROUND_SERVICE_MICROPHONE`

## Limitations

- Android speech recognition accuracy depends on the installed Android speech service, device microphone, language, network and noise.
- Floating overlay requires "Display over other apps" permission.
- Firebase Realtime Database data paths and security rules must match the project configuration.

## License

License chưa নির্ধারিত; public repository-এর আগে appropriate LICENSE যোগ করা উচিত।
