# Architecture
Status: proposed, not implemented.

## Reuse first
Start with the Readium Kotlin example application after license and dependency review (https://github.com/readium/kotlin-toolkit). Use Media3 (https://github.com/androidx/media) for decoding, audio focus, media sessions and background playback. Inspect existing StoryShelf for proven pronunciation, pacing, lifecycle and local diagnostic code. Prefer direct library use or licensed extraction; independently implement functionality when copying is not permitted.

## Single engine
Qualify the native Android/C++ NeuTTS Mini 1 runtime (https://github.com/neuphonic/neutts) before integrating. Preset and cloned voice profiles use the same synthesis backbone and decoder; the voice encoder is a component of that engine. Keep one model session alive; serialize native access, support cancellation and deterministic cleanup. No engine registry or alternate backend. If qualification fails, replace the candidate, not supplement it.

## Narration
Readium locators identify original text. Segment at natural clause and paragraph boundaries within verified engine limits; preserve source spans and map normalized spoken words back to original text. Queue bounded local audio ahead of playback; persist source locator and playback offset. Cache keys include text, model revision, voice profile, pronunciation and segmentation versions. Invalidate stale audio on voice changes. Handle seek, pause, interruption and process death without skipping or repeating text. Media3 handles playback speed independently of synthesis. Use local diagnostics and explicit export only.

## Voice management
Global voice selection, local sample import and transcript, preview, naming, deletion and explicit export. Production consent before encoding: user confirms ownership or authorization from speaker and relevant rights holders. No remote verification. Keep recordings and profiles private to the app; exclude sensitive files from automatic backup.

## Boundaries
Native Android ARM64 first, distinct application ID from existing StoryShelf. Local storage for publications, progress, models, profiles and bounded cache. No network permission, external browser delegation for inference, system cloud TTS, remote configuration or telemetry. Treat EPUB content as untrusted; disable remote resources and unnecessary scripting. No mandatory CI service.
