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
Foundation documentation only. No app, APK, weights, native build or device verification yet. First milestone: audited single-engine Android qualification prototype. Integration follows only after passing continuity and offline gates.

- [Architecture](docs/ARCHITECTURE.md)
- [Acceptance criteria](docs/ACCEPTANCE.md)
- [Dependency policy](docs/DEPENDENCIES.md)
- [Roadmap](docs/ROADMAP.md)

Ⓐ All User Agency Reserved
