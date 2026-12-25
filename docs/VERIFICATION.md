# Verification

Development replacement. SDK and toolchain installation completed.
Actual build/test results will be recorded below; no physical Android device available.

- Offline host inference via sherpa-onnx 1.12.30: four actual nonempty finite PCM outputs,
  two passages per preset. Host RTF 2.99–8.56 (shared development CPU); not realtime
  on this host and not a claim of phone performance.
- ARM64 JNI and ONNX Runtime: no direct undefined socket/connect/getaddrinfo/sendto/curl/SSL imports
  in the two inspected ELF dynamic symbol tables. This is a limited static audit;
  actual Android network testing remains necessary.
- Source manifest explicitly removes INTERNET and ACCESS_NETWORK_STATE.
- Exact SHA-256 of all packaged model/runtime/reference assets: ASSET-SHA256SUMS.
- Merged debug manifest inspected: only foreground service, media playback,
  wake lock and app-specific non-exported receiver permission; no INTERNET
  or ACCESS_NETWORK_STATE. Both packaged ARM64 libraries have 0x4000 ELF
  load-segment alignment.

## Built artifact

- Gradle 8.13, JDK 17, Android SDK 36: `:app:assembleDebug` succeeded.
- APK: StoryShelf-Carnival-0.1.0-arm64-debug.apk (197570068 bytes).
- SHA-256: ec5bd0b21cb74f2ba5c1c1ab8055ce6370ca7428543af8f3d54dee2449a41b20.
- Android debug signature verified (v2); 16 KiB native ZIP alignment verified.
- APK archive CRC and all staged asset SHA-256 hashes verified.
- APK permissions independently inspected: no INTERNET or ACCESS_NETWORK_STATE.
- Eight host checks passed against compiled application code: chapter offsets,
  Unicode/resume, cross-chapter narration, PCM conversion, EPUB metadata and
  spine/path/text, rejection of XML entity declarations, TXT normalization,
  bounded copying.
- Three additional host checks passed: immutable references for both stock
  voices, invalid reference rejection, append-only voice identity IDs.
- Actual host inference succeeded for four utterances. Physical-device playback,
  custom speech cloning inference, long-form perceptual identity consistency and
  real-time latency are unqualified. Full Android instrumented/Robolectric tests
  were not run.
- This is a debug development artifact, not a production-qualified release.
