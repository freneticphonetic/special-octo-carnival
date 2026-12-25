# NeuTTS Mini 1 qualification — 0.1.0
This is a foreground test harness, not a finished reader. The existing StoryShelf is unaffected.

## Source evidence
- NeuTTS checkout: https://github.com/neuphonic/neutts at 508ae30ef672c0c523365d1671fbbd29851ada4d.
- ggml submodule: d9fe7bff3d2bf4d077e25c654486d02c321734aa.
- Upstream runtime/scripts/get_models.sh pins model revision 0d00c58515ae2063ef41a9781a64005a0bab6ed0.
- The runtime's CMake defaults enable usage counting; Android packaging includes a provider, Java sender and separate JNI telemetry probe. Merely disabling the provider is insufficient for our policy. Our build recipe replaces the counter implementation with no-op functions, forces the native telemetry default to -1 and URL to empty, and copies only the synthesis library and our bridge (not the upstream AAR or probe). The bridge rejects an enabled or nonempty-URL runtime before opening models.
- Actual model manifest request returned HTTP 401; gated terms and authenticated access are required. No model or restricted runtime redistributed. The repository's existing MIT license governs our original code, not NeuTTS.

## Build (local, after approval)
Use JDK 17, Gradle 8.11.1, Android SDK platform 35, build tools 35.0.0, NDK r28+, CMake 3.20+ and a host compiler. Acquire the pinned NeuTTS source with its submodule, review its license and build-time ICU acquisition. Run `scripts/build-native.sh /path/to/neutts`, then `./gradlew :app:assembleDebug`. Native build and static binary checks passed locally (see final follow-up below). Gradle packaging rejects missing native libraries/data. Original MIT code can be compiled without weights with `./gradlew :app:compileDebugJavaWithJavac`. Host tests: `scripts/test-host.sh`. Models may be bundled under app/src/main/assets/models when redistribution is approved, or imported locally by the harness. Import the authenticated SHA256SUMS from the same pinned upstream release together with the weights. The harness validates each model against it before use; the operator must independently establish the manifest provenance. The final release must pin trusted hashes in the repository.

## Device procedure
Install the debug build on ARM64. Import the exact authorized backbone, decoder and encoder GGUF files with their authenticated SHA256SUMS; import an authorized stock MTV profile and its exact transcript, or a PCM16 WAV voice recording and transcript. Select the language, create voice locally if needed and read the corpus. Repeat different passages with the same profile, record passage timing and listen for identity drift. The harness synthesizes bounded passages independently and refuses truncated audio; it now has passage prefetch and passage-boundary resume (see follow-up), but does not yet stream within a passage, manage global voice persistence, provide a bookshelf, or do background playback. Stop is cooperative between synthesis calls. Custom samples are private and backup is disabled. No INTERNET permission. Production consent and profile management remain pending.

## Qualification state
Android native linking and static ELF checks passed locally. Model quality, runtime networking tests, device playback, thermal behavior and continuity are pending. No claim of a fully self-contained checkout until the allowed dependencies are included and a fresh offline build is demonstrated.

## Initial verification (2026-12-25)
- Host tests passed with Temurin JDK 17: lossless segmentation including surrogate pairs and PCM WAV decoding/rejection.
- All four Java sources compiled directly against the installed Android 35 android.jar with javac 17.
- C++ bridge and no-op telemetry replacement passed host g++ C++20 syntax checks against the actual pinned upstream header; bash scripts passed bash -n.
- Gradle 8.11.1 and Google SDK platform/build tools 35 installed; Gradle compile task could not resolve AGP 8.7.3 plugin in this environment on first attempt. This is not a passing Android Gradle build.
- Model acquisition blocked by HTTP 401; no native inference or speaker continuity test performed. No release APK built or signed.

- The NDK r28c compiled both the JNI bridge and no-op telemetry implementation to ELF64 AArch64 object files. Full native library linking remains pending.
- Added host regression test for SHA-256 verification and rejection of tampered weights; all five Java sources recompiled against Android 35. The manifest itself must be authenticated by the operator until release hashes can be pinned.
- Installed official SDK platform 35, Build Tools 35.0.0, NDK r28c and CMake 3.22.1. Native build was attempted: fetched the pinned ggml submodule and ICU archives and entered host ICU compilation. Stopped this long dependency build at the qualification-source milestone; no linked Android synthesis library was produced.
- Diagnosed stale injected Gradle proxy settings and Java TLS trust failure; a direct Java HTTPS request succeeded after using the current proxy and importing the environment-approved CA certificates into a separate local trust store. No machine-specific proxy or trust files are committed.

- Gradle recovery succeeded: `:app:compileDebugJavaWithJavac` completed with exit 0 (15/15 actionable tasks executed, 3m 53s), including manifest and resource processing. AGP also installed SDK Build Tools 34.0.0 after license verification. This is an Android Java compile pass, not a native link or APK build.

## Follow-up qualification
- Confirmed public model card describes three CPU/voice-encoder GGUFs, each smaller than the normal per-file GitHub limit; gated authorization and separate redistribution review remain required. See [Model intake](MODEL-INTAKE.md).
- Added a bounded narration queue, file-bound checkpoint, private corpus import/persistence, and session-level AudioTrack reuse; host tests passed for resume order, stopping mid-passage, failure propagation and voice identity invalidation. See [Narration queue](NARRATION-QUEUE.md).
- Static ELF auditor passed a locally cross-compiled benign ARM64 fixture and rejected a second fixture importing the socket function. This was a fixture test, not an audit of the NeuTTS library.
- Host ICU compilation was resumed but interrupted by an execution environment reset. The temporary SDK, NDK, Gradle distribution and ICU cache were lost; the project source survived. Full native linking and actual device inference remain pending. The revised build script retains ICU cache under the ignored project cache directory by default and audits the native libraries before staging them.
- After recovery, the host tests were rerun successfully with the available Java 21 compiler targeting Java 17 bytecode. Android Gradle recompilation of these follow-up changes remains pending until the SDK/toolchain is restored.
- Recovered official Android SDK platform 35 (`platform-35_r02.zip`, published SHA-1 `0bb560a90a7a2cbd0dd8348224d518b638fe7949` verified) in persistent workspace storage. All eight Java source files successfully compiled against its android.jar with Java 21 compiler targeting Java 17 bytecode; this checks the follow-up Android source but is not a Gradle package build.
- New host test `scripts/test-telemetry-stub.sh /path/to/neutts` compiled the replacement against the pinned upstream header and invoked model, synthesis, voice, error and lifecycle events. No report or enabled state resulted. This verifies the replacement's behavior, not yet the full linked binary.


## Completed ARM64 native build and binary audit (2026-12-25)

- Recovered official NDK r28c (28.2.13676358; package SHA-1 `a7b54a5de87fecd125a17d54f73c446199e72a64`) and CMake 3.22.1 (package SHA-1 `fd0a48b4a758310df8c7aa51f59840ed48fe7ed8`) and verified against SDK repository metadata before extracting. Used Android API 26 and the pinned upstream revisions above.
- Pinned ICU 78.3 source and data checksums passed; the trimmed Linux host and Android ARM64 builds both completed. All three ggml CPU tiers (baseline, armv8.2-a+fp16, armv8.2-a+fp16+dotprod) compiled and linked, 28/28 targets each. The complete upstream shared-library/CLI build executed 204/204 targets. Our JNI bridge linked with the full shared library and undefined-symbol checking.
- The build recipe returned exit 0 and staged only the two intended shared libraries, normalizer data and license notices; upstream AAR, diagnostic/telemetry probe and Java telemetry code were not staged. Static ELF audit passed twice on the actual built files: AArch64, 16 KiB LOAD alignment, expected library set, allowlisted dynamic dependencies, no identified networking imports or known telemetry endpoints. Upstream build output reported telemetry default -1 and an empty reporting URL. The no-op stub also passed an independent executable host test.
- `libneutts.so` (10,310,360 bytes): SHA-256 `5edfaccd2f3858071f4ffb9fe2a86d6ae58178f873f40c1153d694d48f1557b5`; NEEDED libc.so, libm.so, libdl.so.
- `libcarnival.so` (1,753,800 bytes): SHA-256 `44a74b05e1caabf970ccf49d68f2c50a03af4d828c8b69a39a17875d175d104f`; NEEDED libneutts.so, libc.so, libm.so, libdl.so.
- Native assets are local and not committed: NeuTTS license and model distribution terms require owner review and approved distribution. All eligible files may later be included individually within GitHub size limits. The binary hashes above are evidence for this build, not a guarantee of byte-identical rebuilds.
- No APK was packaged or signed, no device was connected, and no gated model was acquired. Actual native inference, custom voice encoding, long-form listening, runtime traffic inspection and complete reader integration are still unverified. Static symbol/endpoint inspection does not prove absence of all networking at runtime. Next step: authorized weights and model license, then offline ARM64 device qualification.
