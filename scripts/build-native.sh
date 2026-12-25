#!/usr/bin/env bash
# Build from a separately acquired, license-reviewed NeuTTS checkout. No weights are downloaded.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REV=508ae30ef672c0c523365d1671fbbd29851ada4d
SOURCE="${1:?Usage: scripts/build-native.sh /path/to/neutts-checkout}"
SOURCE="$(cd "$SOURCE" && pwd)"
: "${ANDROID_NDK:?Set ANDROID_NDK to r28 or later}"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
[[ "$(git -C "$SOURCE" rev-parse HEAD)" == "$REV" ]] || { echo "Unexpected upstream revision" >&2; exit 1; }
[[ -z "$(git -C "$SOURCE" status --porcelain)" ]] || { echo "Use a clean upstream checkout" >&2; exit 1; }
[[ "$(git -C "$SOURCE/runtime/third_party/ggml" rev-parse HEAD 2>/dev/null)" == d9fe7bff3d2bf4d077e25c654486d02c321734aa ]] || { echo "Initialize the pinned ggml submodule first" >&2; exit 1; }
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
cp -a "$SOURCE/runtime" "$WORK/runtime"
# Replace all counter collection with no-op ABI-compatible functions. Do not package upstream AAR
# Java telemetry classes or its probe library, even though the upstream build script builds them.
cp "$ROOT/scripts/telemetry-disabled.cpp" "$WORK/runtime/src/telemetry.cpp"
export NEUTTS_TELEMETRY_DEFAULT=-1 NEUTTS_TELEMETRY_URL='' NEUTTS_OFFICIAL_BUILD=OFF
export CC="${CC:-gcc}" CXX="${CXX:-g++}"
# Keep the expensive ICU source/build cache outside the throwaway patched checkout.
# A custom cache may also be supplied, e.g. for a verified offline rebuild.
export ICU_WORK_DIR="${ICU_WORK_DIR:-$ROOT/cache/icu-78.3}"
mkdir -p "$ICU_WORK_DIR"
# Upstream detects a host cross-build configuration before checking if its tools finished.
# Remove interrupted host configuration only; retain verified archives.
if [[ ! -f "$ICU_WORK_DIR/linux-trimmed/BUILD.txt" && -f "$ICU_WORK_DIR/build/linux-trimmed/config/icucross.mk" && ! -f "$ICU_WORK_DIR/linux-trimmed/lib/libicudata.a" ]]; then
  echo "Incomplete ICU host build in $ICU_WORK_DIR; finish it or remove its incomplete build/linux-trimmed directory" >&2
  exit 1
fi
"$WORK/runtime/scripts/build_android.sh" --abi arm64-v8a --out "$WORK/out"
BIN="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$BIN/aarch64-linux-android26-clang++" -std=c++20 -shared -fPIC -O2 \
  -I"$WORK/out/include" "$ROOT/app/src/main/cpp/bridge.cpp" \
  -L"$WORK/out/libs/arm64-v8a" -lneutts -Wl,-z,defs -static-libstdc++ -o "$WORK/libcarnival.so"
mkdir "$WORK/audit"
cp "$WORK/out/libs/arm64-v8a/libneutts.so" "$WORK/libcarnival.so" "$WORK/audit/"
"$ROOT/scripts/audit-native.sh" "$WORK/audit"
DEST="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/app/src/main/assets"
mkdir -p "$DEST" "$ASSETS/neutts-licenses"
cp "$WORK/out/libs/arm64-v8a/libneutts.so" "$WORK/libcarnival.so" "$DEST/"
cp -R "$WORK/out/neutts-data" "$ASSETS/"
cp -R "$WORK/out/LICENSE" "$WORK/out/THIRD_PARTY_NOTICES.md" "$WORK/out/licenses" "$ASSETS/neutts-licenses/"
( cd "$DEST"; sha256sum libneutts.so libcarnival.so )
echo "Local native artifacts staged; inspect licenses and binaries before committing."
