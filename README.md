# StoryShelf Carnival

An independent Android ebook reader and local neural audiobook narrator, by Frenetic Research.

## Build and install
Kotlin, Jetpack Compose, Android SDK 36, JDK 17, Gradle 8.13 (wrapper included).
Install the SDK platform and build-tools 35.0.0, then run:
```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```
The complete source archive includes the assets. If a checkout lacks large assets, the build-time staging script fetches hash-pinned upstream archives; the installed app never downloads them.
The ARM64 APK is written to `app/build/outputs/apk/debug/`. The app ID is
`com.alex.storyshelf.carnival` so existing StoryShelf installations remain
untouched. This is a development-signed build.

## Features
- Local EPUB/TXT import, shelf, covers, contents, bookmarks, resume, reading preferences.
- Single local ZipVoice-Distill engine through sherpa-onnx; all stock and
  custom reference voices use the same model, vocoder and generation configuration.
- Global narrator selection, per-book overrides, buffered continuous PCM playback,
  media notification, audio focus, sleep timer and pitch-preserving playback controls.
- Custom voice from an accurate transcript and short PCM WAV, after a consent confirmation.
- No INTERNET permission, account, cloud fallback, analytics SDK or automatic downloads.
  The model, native libraries and two references are packaged in the app.
- Established jsoup chapter parser; reused StoryShelf Compose/service architecture.

## Verification
See [dependency provenance](docs/DEPENDENCIES.md) and [verification](docs/VERIFICATION.md).
This is a development build, not a released or certified commercial distribution.
Actual phone latency, extended speaker identity continuity and device playback must be tested.

Ⓐ All User Agency Reserved
