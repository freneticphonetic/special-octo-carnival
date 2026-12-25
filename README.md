# StoryShelf Alternate

**Frenetic Research — codename Carnival**

An autonomous Android ebook and audiobook reader. Independent of the existing StoryShelf application.

## Product contract
- Local EPUB reading and audiobook playback, chapters, bookmarks and resume.
- Exactly one neural synthesis engine for globally selectable preset and custom voices. No fallback engine.
- Natural prose, stable speaker identity across passages, uninterrupted background playback, pitch-preserving speed and synchronized reading position.
- No accounts, analytics, telemetry, automatic downloads or INTERNET permission in the distributed APK. Fully provisioned installations work offline from first launch.
- Production voice creation requires confirmation of ownership or permission before encoding; development uses authorized samples.
- Reuse mature compatible implementations rather than reinventing readers, codecs or inference runtimes.

## Proposed stack
Readium Kotlin Toolkit, AndroidX Media3, Kotlin/C++ and ARM64. NeuTTS Mini 1 is the first candidate to qualify, not an accepted production dependency. Its restricted license, gated weights and native runtime require review. Existing Kokoro StoryShelf is an external quality baseline only.

## Status
Engine qualification prototype source is present, including bounded prefetch and passage-boundary resume. Native ARM64 runtime and JNI linking completed locally, and both binaries passed the static audit. No approved weights or device qualification yet; restricted native artifacts are not published in this checkout. Reader integration follows only after passing continuity and offline gates.

- [Engine qualification](docs/ENGINE-QUALIFICATION.md)
- [Model intake](docs/MODEL-INTAKE.md)
- [Narration queue](docs/NARRATION-QUEUE.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Acceptance criteria](docs/ACCEPTANCE.md)
- [Dependency policy](docs/DEPENDENCIES.md)
- [Roadmap](docs/ROADMAP.md)

Ⓐ All User Agency Reserved
