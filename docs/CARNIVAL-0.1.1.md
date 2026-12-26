# Carnival 0.1.1 — startup and voice correction

Pixel 9 evidence from 0.1.0: first heard 5.310, 9.665 and 14.072 seconds, two sessions with one underrun each. Natural cadence bypassed the short opening chunk and ZipVoice inherited the whole-result stream fallback. The original StoryShelf design already supported streaming audio, cancellation and short opening chunks.

- First passage capped at 56 characters for all cadences; subsequent natural paragraph/sentence handling retained.
- ZipVoice's native callback provides PCM for completed native chunks as soon as they are available. It is not frame-level streaming. Native long-sentence subchunks capped at 100 characters; no duplicate playback of the aggregate result. The same four distillation steps and source-pitch playback remain.
- Removed throwaway warm-up inference; loading stays on the inference executor, with a single model instance. A cold model can still require native initialization.
- Named original slots 0/1 (Aster/Iris), plus four new explicit synthetic-reference presets with reserved IDs 1000–1003. Custom IDs 2–101 remain compatible.
- Model assets are committed directly in the repository; the complete manifest verifies their bytes. The one-time vendoring workflow was removed after succeeding.
- No phone-side benchmark or verified hardware acceleration is claimed. ZipVoice is still CPU inference. Use the same included test page, same cadence, same narrator and session temperature to compare first PCM, first heard, RTF and underruns.

Run `./gradlew :app:assembleDebug :app:testDebugUnitTest` and `sha256sum -c docs/ASSET-SHA256SUMS`.
Host benchmark: `python scripts/benchmark-startup.py` with matching sherpa-onnx 1.12.30 and numpy installed. It compares latency for the first Natural reading passage; it is not a phone benchmark.
