# StoryShelf Carnival

An independent Android ebook reader and local neural audiobook narrator, by Frenetic Research.

## Build and install
Kotlin, Jetpack Compose, Android SDK 36, JDK 17, Gradle 8.13 (wrapper included).
Install the SDK platform and build-tools 35.0.0, then run:
```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```
The source includes the hash-pinned ZipVoice assets and native ARM64 runtime; verify with `sha256sum -c docs/ASSET-SHA256SUMS`. The build-time staging script supports recovery from an incomplete checkout; the installed app never downloads them.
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
  The model, native libraries and six named references are packaged in the app. Aster and Iris retain the two original reference speakers; Rowan, Sage and Linden use offline Flite-generated references; Wren uses the supplied synthetic voice comparison excerpt.
- Direct, verified diagnostic saves to Downloads on Android 10+, with a shareable local fallback.
- Off-thread warm-up and one prepared opening reused from the bounded PCM cache.
- Established jsoup chapter parser; reused StoryShelf Compose/service architecture.

## Verification
See [0.1.3 changes](docs/CARNIVAL-0.1.3.md), [dependency provenance](docs/DEPENDENCIES.md) and [current verification](docs/VERIFICATION-0.1.3.md).
This is a development build, not a released or certified commercial distribution.
Actual phone latency, extended speaker identity continuity and device playback must be tested.

Ⓐ All User Agency Reserved
