# Dependencies and provenance

- Existing StoryShelf 0.4.1 source archive (Alexandria's Library), GPL-3.0;
  reused Android reader, Compose UI, playback and tests. Original Carnival
  implementation is retained in repository history, not included as a second engine.
- sherpa-onnx v1.12.30: https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.30
  Official Android release archive and matching upstream Kotlin binding; Apache-2.0
  with third-party components, including eSpeak NG and ONNX Runtime. Prebuilt ARM64
  JNI and ONNX Runtime libraries are packaged.
- ZipVoice model: https://github.com/k2-fsa/ZipVoice ; development model weights
  CC BY-NC 4.0; not cleared for commercial redistribution.
  Model archive: https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-zipvoice-distill-int8-zh-en-emilia.tar.bz2
  Vocos: https://github.com/k2-fsa/sherpa-onnx/releases/download/vocoder-models/vocos_24khz.onnx
  Decoder split into 64 MiB files for repository storage. Reassembled locally during first launch.
- Default references sourced from LibriSpeech (CC BY 4.0), speaker 1272,
  utterance 1272-128104-0000, and speaker 211, from
  https://huggingface.co/datasets/resproj007/librispeech_female .
  Reference clips are development defaults, not assertions of individual endorsement.
- jsoup 1.19.1: https://jsoup.org/ ; MIT, local parsing only.
- AndroidX/Compose dependencies pinned in `gradle/libs.versions.toml`.
- Prior MIT distribution for historical Carnival source remains available in history.

The complete source archive additionally contains the upstream sherpa-onnx
v1.12.30 source tarball (SHA-256
`d3374efc3bca2d34b79258c6174a42c674ee8415a7e9e182eb606bc1ebde4a1e`),
downloadable from https://github.com/k2-fsa/sherpa-onnx/archive/refs/tags/v1.12.30.tar.gz .
Second reference: dataset revision dd8e10c0fee7d8ebe00a62bb95371a6939819cd4,
default/train row 48. Both references are resampled to 24 kHz signed PCM WAV. Aster and Iris are application preset names, not the speakers’ personal names.

Four additional reference clips are generated offline by FFmpeg’s Flite filter (CMU Flite 2.2): Rowan = awb, Sage = rms, Linden = kal16, Wren = slt. These are explicitly labeled synthetic references, not recordings of additional live speakers. See FLITE-NOTICE.txt. They are 24 kHz signed PCM WAV, using the original test sentence in the accompanying .txt files.

## 0.1.3 update

StoryShelf 0.5.5's actual source was inspected for warm-up, continuous playback
and the dialogue-tail fix; see CARNIVAL-0.1.3.md for the source archive hash.
Wren's earlier Flite slt reference is replaced by the authorized excerpt of the
supplied synthetic voice comparison; Rowan/Sage/Linden remain Flite references.
See WREN-0.1.3.md for the exact clip and transcript. No Android runtime dependency
was added. Local faster-whisper 1.2.1 / Whisper base.en is development-only
recognition tooling; neither is bundled or called by the app.
