#!/usr/bin/env bash
# Static defense-in-depth audit. Not a substitute for airplane-mode and traffic tests.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_NDK:?Set ANDROID_NDK}"
BIN="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
DIR="${1:-$ROOT/app/src/main/jniLibs/arm64-v8a}"
for tool in llvm-readelf llvm-nm llvm-strings; do test -x "$BIN/$tool"; done
fail(){ echo "AUDIT FAIL: $*" >&2; exit 1; }
[[ -d "$DIR" ]] || fail "Missing library directory"
[[ "$(find "$DIR" -maxdepth 1 -type f -name '*.so' -printf '%f\n' | sort | paste -sd ' ' -)" == "libcarnival.so libneutts.so" ]] || fail "Unexpected native library set"
for f in "$DIR/libcarnival.so" "$DIR/libneutts.so"; do
  "$BIN/llvm-readelf" -h "$f" | grep -Eq 'Machine:.*AArch64' || fail "$f is not AArch64"
  "$BIN/llvm-readelf" -lW "$f" | awk '$1=="LOAD"{n++; if($NF!="0x4000")bad=1} END{exit (!n||bad)}' || fail "$f lacks 16 KiB alignment"
  needed=$("$BIN/llvm-readelf" -d "$f" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p')
  for n in $needed; do
    case "$n" in libc.so|libm.so|libdl.so|liblog.so|libneutts.so) ;; *) fail "$f imports $n";; esac
  done
  # Match exact dynamic symbols including versioned imports, not arbitrary substrings.
  imports=$("$BIN/llvm-nm" -D --undefined-only "$f" | awk '{print $NF}' | sed 's/@.*//')
  if grep -Ex '(socket|socketpair|connect|accept|accept4|bind|listen|send|sendto|sendmsg|recv|recvfrom|recvmsg|getaddrinfo|gethostbyname|gethostbyname2|res_query|curl_.*|SSL_connect|SSL_write|SSL_read|android_getaddrinfofornet)' <<<"$imports"; then fail "$f imports networking functions"; fi
  if "$BIN/llvm-strings" "$f" | grep -Ei 'supabase\.co|neutts-telemetry|https?://[^ ]*(neuphonic|huggingface)'; then fail "$f contains a known remote endpoint"; fi
  sha256sum "$f"
done
echo 'PASS: expected ELF libraries, alignment, dependency allowlist and network symbol/endpoint checks'
