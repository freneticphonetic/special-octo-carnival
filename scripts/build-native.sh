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
"$WORK/runtime/scripts/build_android.sh" --abi arm64-v8a --out "$WORK/out"
BIN="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$BIN/aarch64-linux-android26-clang++" -std=c++20 -shared -fPIC -O2 \
  -I"$WORK/out/include" "$ROOT/app/src/main/cpp/bridge.cpp" \
  -L"$WORK/out/libs/arm64-v8a" -lneutts -Wl,-z,defs -static-libstdc++ -o "$WORK/libcarnival.so"
if strings "$WORK/out/libs/arm64-v8a/libneutts.so" | grep -F 'supabase.co' >/dev/null; then
  echo "Unexpected telemetry endpoint in binary" >&2; exit 1
fi
DEST="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/app/src/main/assets"
mkdir -p "$DEST" "$ASSETS/neutts-licenses"
cp "$WORK/out/libs/arm64-v8a/libneutts.so" "$WORK/libcarnival.so" "$DEST/"
cp -R "$WORK/out/neutts-data" "$ASSETS/"
cp -R "$WORK/out/LICENSE" "$WORK/out/THIRD_PARTY_NOTICES.md" "$WORK/out/licenses" "$ASSETS/neutts-licenses/"
( cd "$DEST"; sha256sum libneutts.so libcarnival.so )
echo "Local native artifacts staged; inspect licenses and binaries before committing."
