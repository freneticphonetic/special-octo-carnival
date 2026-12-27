# Wren 0.1.3 reference

Alex supplied Calliope-Previous-Phrasing-Comparison.wav for Wren's reference.
The recording is 8.825 seconds, 24 kHz mono PCM16. Local faster-whisper 1.2.1 with
Whisper base.en transcribed:

- Please preserve the beginning of every word.
- This voice is ready for the next sentence.
- A quiet moment and a voice of your own.

Preset 1003 uses the final complete utterance, source interval 6.05–8.60 seconds
(2.55 seconds), including its natural lead-in and tail. The exact reference text
is `A quiet moment and a voice of your own.` No pitch shift, voice blending,
per-utterance normalization or artificial intonation was applied. Shortening
the reference reduces neural conditioning work while retaining a whole phrase.
The full private source recording is not bundled; the authorized reference
excerpt and transcript are included in the same repository asset paths as before.

The source transcript was obtained locally, without uploading audio to a
recognition service. Speech-recognition tooling is a development tool and is
not added to the Android APK. New WAV/text hashes are in ASSET-SHA256SUMS.

## Actual host inference

Same ZipVoice-distill INT8 model and sherpa-onnx 1.12.30, CPU four threads,
four flow steps, source-rate synthesis 1.0. One sequential comparison, old first
and new second, with uncontrolled shared-host load and native stochastic output:

- Old reference: first PCM 4.585 s for a 2.827 s utterance.
- Supplied-voice excerpt: first PCM 2.336 s for a 2.336 s utterance.
- Three-sentence new-voice preview: first PCM 12.297 s, total 17.547 s,
  output duration 7.456 s.

All outputs were nonempty, finite and non-silent. These are host observations,
not Pixel measurements or a controlled voice-quality/latency benchmark. The
prepared opening path avoids repeating inference at Play; this does not make
all uncached ZipVoice synthesis instantaneous. The preview is for listening
acceptance and must not be treated as proof of subjective naturalness.
