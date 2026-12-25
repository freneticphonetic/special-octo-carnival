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
  Decoder split into 64 MiB files for GitHub. Reassembled locally during first launch.
- Default references sourced from LibriSpeech (CC BY 4.0), speaker 1272,
  utterance 1272-128104-0000, and speaker 211, from
  https://huggingface.co/datasets/resproj007/librispeech_female .
  Reference clips are development defaults, not assertions of individual endorsement.
- jsoup 1.19.1: https://jsoup.org/ ; MIT, local parsing only.
- AndroidX/Compose dependencies pinned in `gradle/libs.versions.toml`.
- Prior MIT distribution for historical Carnival source remains available in history.
