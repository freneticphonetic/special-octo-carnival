# NeuTTS Mini 1 intake — decision required before distribution

The current candidate is **not unrestricted open source**. Keep the original MIT Carnival code separate from separately licensed dependencies.

## Evidence and interpretation

- Runtime: pinned public source [508ae30](https://github.com/neuphonic/neutts/tree/508ae30ef672c0c523365d1671fbbd29851ada4d); [license](https://github.com/neuphonic/neutts/blob/508ae30ef672c0c523365d1671fbbd29851ada4d/LICENSE).
- The NeuTTS Open License 1.1 (2026-12-22), sections 2, 4 and 5, grants source/object redistribution subject to retaining license, attribution, modified-file markings and a commercial revenue limitation. Its definition of threshold is annual revenue of USD 1 million or more; the commercial-use restriction is not just a restriction on the price of the app. The model license itself is gated: inspect the exact downloaded copy before any redistribution, rather than assuming the public runtime terms are identical.
- [Model card](https://huggingface.co/neuphonic/neutts-mini-1): access requires an account, agreement and sharing account information with the provider. No credentials or automatic downloads in Carnival. The published voice encoder is Apache 2.0; the backbone and decoder are NeuTTS Open License 1.1. Upstream asset attribution includes Qwen3-TTS (Apache 2.0), FLEURS (CC BY 4.0), FLoRes transcripts (CC BY-SA 4.0) and Common Voice (CC0).
- Authenticated model manifest is not yet available to this project. Do not obtain gated weights from unofficial mirrors. Do not publish the runtime, weights, or encoded presets until provenance, distribution terms and project owner approval are established. Provisioning an authenticated local copy for evaluation is separate from publishing it.

## Exact files for Android English-first evaluation

| File | Published decimal size | Required |
|---|---:|---|
| neutts-backbone-q8_0.gguf | 54.1 MB | Synthesis |
| neutts-decoder-q8_0.gguf | 24.5 MB | Synthesis |
| neutts-voice-encoder-q8_0.gguf | 49.2 MB | Local cloning |
| SHA256SUMS | Small manifest | Integrity |

Each of the three GGUF files is individually beneath GitHub's 100 MiB limit. Apple Neural Engine models and the optional Japanese dictionary are not necessary to qualify English narration.

If the owner accepts the terms, use the authenticated account directly on a trusted development machine. The pinned upstream script checks downloaded data before saving it:

```sh
# From the pinned NeuTTS checkout; only after accepting the model's terms:
hf auth login
runtime/scripts/get_models.sh --cpu-only --cloning --revision 0d00c58515ae2063ef41a9781a64005a0bab6ed0 /private/path/carnival-models
```

Transfer the three GGUFs and SHA256SUMS through local file storage or an authorized private file library. Do not share access credentials in chat, source control, or the APK. Save the actual license and any gated access conditions alongside the private files for review. Authenticated manifest hashes must be pinned before production. Built-in voice files and their exact transcripts can be retrieved from the pinned source under applicable terms; retain source dataset notices.
