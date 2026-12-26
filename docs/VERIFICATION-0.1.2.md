# Carnival 0.1.2 verification

Base: `fix/carnival-0.1.1` at b49c19b284913f2ad2e338b953c7b0f49be925e3
(the unmerged source of the user's 0.1.1 APK). Existing PR #6 is continued.

## Crash evidence

The packaged ARM64 JNI binary contains the exact callback descriptor
`([F)Ljava/lang/Integer;`. Its pinned upstream source, sherpa-onnx v1.12.30
`sherpa-onnx/jni/offline-tts.cc`, uses that descriptor in `CallCallback`.
DEX inspection of the attached 0.1.1 APK confirms
`ZipVoice$$ExternalSyntheticLambda0.invoke(Object): Object` with no typed
`invoke(float[]): Integer` method. A Kotlin 2.2.21 / JVM 17 probe reproduces the
old lambda's missing method and confirms the adapter exposes
`Integer invoke(float[])`.

Pinned native source:
https://github.com/k2-fsa/sherpa-onnx/blob/v1.12.30/sherpa-onnx/jni/offline-tts.cc#L394

The supplied diagnostic export is from 0.1.0 and has no crash stack trace.
The user's 0.1.1 crashes are device observations; the callback ABI failure is
reproduced independently. No physical-device runtime verification is claimed.

## Validation

Build, test and APK receipts follow.

- Focused Kotlin/JUnit suite: **26 tests passed**, compiling actual application
  source with Kotlin 2.2.21 / JVM target 17. Covers playback, error propagation,
  chunk planning, reserves, listening, voice IDs/reference parsing, diagnostic
  formatting and the concrete JNI adapter. This is a direct host suite, not a
  full Gradle/Robolectric or instrumented Android run.
- Actual host JNI probe under `-Xcheck:jni`: passed old-lambda failure,
  concrete-adapter PCM delivery, cancellation and exception containment checks.
- No connected Android device or practical hardware-accelerated emulator
  (`/dev/kvm` is absent). All six presets and both cadence modes still require
  physical-device acceptance. Existing model/reference assets are unchanged.
- Debug signer differs from the attached 0.1.1 APK (certificate SHA-256
  `e48d98be3f8957fb07ca95e59d1b274676fa1fc66dad9b575d68e7f9c9754c0b`
  versus `5a28552f37d9911c8481feb895b61c3cad7ef490f9fa739e4392c9dc518aca9d`).
  Android requires a fresh install rather than an in-place update for these
  debug artifacts. Signing keys are excluded from source and deliverables.

- Final `:app:assembleDebug --offline` succeeded with Gradle 8.13, JDK 17,
  Android SDK 36 and Build Tools 35.0.0 (5m 27s).
- APK: StoryShelf-Carnival-0.1.2-arm64-debug.apk, 198,201,497 bytes.
- SHA-256: `048f164d54ef2998a13338be26e8212e28ef28bc2b25cf4cee72f1e5ffa32668`.
- APK v2 signature, 16 KiB ZIP alignment, archive CRC and all
  375 model/runtime/reference manifest hashes passed.
- Packaged DEX independently inspected: `NativeAudioCallback` contains
  `invoke([F)Ljava/lang/Integer;`. All six preset WAVs are packaged.
- Package `com.alex.storyshelf.carnival`, versionCode 3, versionName 0.1.2,
  ARM64; no INTERNET permission.
