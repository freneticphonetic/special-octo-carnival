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
