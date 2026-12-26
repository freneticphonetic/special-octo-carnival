# Carnival 0.1.3 verification

Base main: `9db2ffbc76e2c53d1cf6266f1564811ba07a585e`, after Alex merged 0.1.2.

## Device evidence supplied by Alex

0.1.2 no longer crashes during Aster/Wren playback. Screenshot shows first PCM
3516 ms, first heard proxy 3758 ms, last chunk RTF 0.79, ready audio 503 ms,
three underruns and three refills. Diagnostic export returned a success notice
without an observable file; no trace from that operation was available. Wren
was intelligible but perceived as somewhat monotone. These are the reported
baseline observations, not 0.1.3 measurements.

## Source and host checks

- Focused host suite compiles actual Kotlin source with Kotlin 2.2.21 / JVM 17,
  using JUnit 4.13.2. Covers prepared PCM reuse, matching in-flight preparation,
  voice-change invalidation, continuous playback/pause/cancellation, adaptive
  refill, source-safe quote input, reference parsing, diagnostic formatting,
  exact UTF-8 persistence and negative write/close/readback outcomes.
- Native JNI regression probe under `-Xcheck:jni` retains the 0.1.2 callback fix.
- Real ZipVoice inference produced nonempty finite non-silent PCM from the new
  supplied Wren reference. Exact host timings and their limitations are recorded
  in WREN-0.1.3.md. The preview's spoken words were also recognized locally and
  matched the requested passage; this does not validate perceived identity.
- Source dialogue text/UTF-16 offsets and existing/custom voice IDs are preserved.
  Stock Wren ID 1003 has the explicitly requested new reference.

## Device acceptance still required

No physical Android device or hardware-accelerated emulator was available.
Host checks do not establish Android Downloads-provider behavior, actual route
latency, zero underruns, long-form voice identity or perceptual naturalness.
Full Gradle Robolectric/instrumented tests were not run; the targeted host suite
and Android compilation are separate checks.

1. Use a fresh install for this debug artifact: its signer differs from 0.1.2.
   Preserve any wanted app data before uninstalling. The new key is retained
   locally, outside source control, for subsequent builds.
2. In Advanced diagnostics, Export diagnostic log should stay in-app and show
   the actual filename in Downloads. Confirm a nonempty text file exists there.
   Share latest diagnostic log should offer the retained copy as a text attachment.
3. After opening a book/selecting Wren and allowing opening preparation, Play
   should reuse prepared PCM. Check Prepared opening used and first PCM/heard
   values in the new exported log. Also test an immediate cold Play separately.
4. Try Aster and Wren in Original and Natural reading; pause/resume, change voice,
   seek and cross a chapter. Check for stale/duplicated speech and audible gaps.
5. Compare Wren's preview and sustained narration with the supplied voice sample.

Final focused suite: **39 tests passed** (JUnit 4.13.2; 11.152 seconds).
The real JNI regression probe also passed. Build/package receipts follow.

Android storage implementation reference:
https://developer.android.com/training/data-storage/shared/media
(Downloads ownership, pending publication and shared-storage behavior).

## Final build and package

- Gradle 8.13 / JDK 17 / Android SDK 36 / Build Tools 35.0.0:
  `:app:assembleDebug --offline` passed (7m 9s).
- APK: StoryShelf-Carnival-0.1.3-arm64-debug.apk, 198,179,283 bytes;
  package com.alex.storyshelf.carnival, versionCode 4, versionName 0.1.3, ARM64.
- SHA-256: `135107c43390b9cae220e85fbbb52ca3e4aeeda50cddf6decc73067c404abb70`.
- APK v2 signature, 16 KiB ZIP alignment, archive CRC and all 375
  model/runtime/reference asset hashes passed. All six reference WAVs included.
- Packaged DEX retains the concrete JNI callback descriptor. Packaged manifest
  and diagnostic_paths resource contain the expected diagnostics FileProvider
  authority and restricted app-private export directory. No INTERNET or external
  storage permission is packaged.
- New development certificate SHA-256:
  `89259f75ab9473bc0589e7fe0d05c02f2f5f457777dd6951e96f1d6480ea1b9c`.
  It differs from 0.1.2; the APK requires a fresh install. The private key is
  retained locally in an ignored signing directory and is not published.
- Wren-0.1.3-preview.wav: 7.456 s, 24 kHz mono PCM16, 357,932 bytes;
  SHA-256 `1d2bf4fce24f8f0f52d1686d5a08f178bf438db186a6d6850abd74611a3d844e`.
