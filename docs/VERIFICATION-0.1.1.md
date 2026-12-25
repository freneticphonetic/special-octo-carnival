# Carnival 0.1.1 verification

## Repository / APK

- Model and ARM64 runtime: 375 blobs, 229,741,633 bytes; all local/remote asset Git blob hashes matched. The one-time vendoring workflow succeeded and was removed.
- Gradle 8.13, Android SDK 36, JDK 17: `:app:assembleDebug` succeeded using the existing dependency cache.
- Kotlin/JUnit direct-run against compiled application classes: 22 tests passed (chunk planner, listening, voice IDs, audio reserve, diagnostic format, playback, voice store). Full Gradle Robolectric test task blocked by missing cached test dependency jars.
- APK: com.alex.storyshelf.carnival, versionCode 2, versionName 0.1.1, ARM64. APK v2 signature and 16 KiB alignment verified. Every asset SHA-256 manifest entry verified inside the APK; no INTERNET permission.
- Debug signing key differs from 0.1.0. Android will reject an in-place update signed with the new debug certificate. Preserve existing app data before any uninstall. Original key was not available in this environment.

## Native inference

ZipVoice CPU host, 4 threads, same model, same reference, 4 steps. One sequential benchmark (old first, new second); the run order and shared CPU load are uncontrolled. Natural reading first PCM: old 70.979 s for 12.448 s PCM, new 17.777 s for 2.464 s PCM (75% lower observed first-PCM latency). This measures opening latency rather than sustained RTF or device performance. All four new synthetic reference voices returned nonempty, finite, non-silent PCM in actual inference.

No physical Android device playback or speaker-identity continuity testing was available. The user's Pixel 9 evidence is baseline only; remeasure on device to determine whether the regression is resolved in practice.
