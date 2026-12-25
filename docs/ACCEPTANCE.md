# Acceptance gates
Initial host regressions, Android source compilation, full ARM64 native linking and static ELF audit have passed; see [verification evidence](ENGINE-QUALIFICATION.md). Device, inference, long-form and release gates remain pending.

## Engine qualification
Use public-domain literary passages (Dickens, Austen) and authorized custom voice samples. Compare with existing StoryShelf/Kokoro outside the new APK. Test independent requests, long sentences, dialogue, punctuation, normalization, paragraph and chapter boundaries, fixed and varying seeds, and restart. Preserve exact source text coverage. Require no perceptible speaker identity drift, no missing or duplicated text, no material narration regression and no audible buffer underruns. Embedding similarity may supplement listening, not replace it. Reject candidate if continuity fails.

Measure cold/warm latency, real-time factor, peak memory, thermal behavior and battery on actual ARM64 devices; record model hashes, device, settings and corpus. Initial two-hour sustained playback test. Test custom voice encoding entirely offline and repeated profile reuse.

## Application
Import EPUB and local audio; navigate chapters; resume exact location after process death; seek, pause, change speed, handle audio focus, screen lock and Bluetooth controls. Verify synchronized highlighting including normalized numbers and abbreviations. Verify cache invalidation on voice change. Test malformed books and bounded storage.

## Security and release
Inspect merged APK manifest for absence of INTERNET; audit native and managed code, dependencies, permissions and network behavior. Fully provisioned first launch, voice creation and playback must work in airplane mode. Test connected device for unexpected traffic. Verify build provenance, checksums, notices and local rebuild. Production consent must precede voice encoding; deletion and export must work. No production claim until evidence recorded.
