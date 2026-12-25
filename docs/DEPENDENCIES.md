# Dependency intake and security
NeuTTS source was retrieved for local inspection at 508ae30ef672c0c523365d1671fbbd29851ada4d. No upstream runtime or weights have been approved for redistribution.

Candidate sources:
- Readium: https://github.com/readium/kotlin-toolkit
- Media3: https://github.com/androidx/media
- NeuTTS: https://github.com/neuphonic/neutts
- Existing StoryShelf: inspect authorized repository before porting.

NeuTTS Mini 1 upstream documents Android ARM64 native builds, preset and cloned voices, streaming and word timing. Its NeuTTS Open License 1.1 is restricted, not presumed OSI-compatible. Gated model access and redistribution terms require explicit approval; do not accept terms or publish weights automatically. Audit runtime and model licenses separately.

For each dependency record exact commit/version, source URL, SHA-256, license text, transitive dependencies, patches, acquisition date and verification result. Retain permitted source and artifacts in controlled local archives. No secrets or access tokens in Git or APK. Pin Gradle, SDK, NDK, CMake, native dependencies and model artifacts; avoid floating versions. Audit acquisition scripts before running, isolate downloads from offline builds, verify hashes, inspect native symbols and merged manifest, scan artifacts and record findings. Remove telemetry implementations rather than rely on opt-out flags. Review WebView, intents and backup behavior. Test network isolation both with connectivity enabled and in airplane mode. Maintain SBOM and notices before distribution. The existing MIT LICENSE applies to our original code; public visibility is not permission to reuse third-party code.

## Self-contained checkout
Prefer committing all required redistributable model weights, default voice assets, vendored source and native/library binaries directly to the repository when within GitHub's ordinary Git file-size limit (100 MiB per file) and practical repository limits. Do not exclude dependencies merely by extension. Keep private samples, credentials and generated outputs outside tracked paths. For assets that cannot be committed, document the exact licensing or size blocker, pinned hash and local provisioning procedure. Do not silently substitute downloads or Git LFS for a self-contained checkout. Aim for an offline build after cloning with the documented local toolchain installed; verify this before claiming it works.
