#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SOURCE="$(cd "${1:?Usage: scripts/test-telemetry-stub.sh /path/to/neutts-checkout}" && pwd)"
[[ "$(git -C "$SOURCE" rev-parse HEAD)" == 508ae30ef672c0c523365d1671fbbd29851ada4d ]]
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
"${CXX:-g++}" -std=c++20 -DNEUTTS_TELEMETRY_DEFAULT=-1 -DNEUTTS_TELEMETRY_FIELDS=2 \
    -I"$SOURCE/runtime/include" -I"$SOURCE/runtime/src" \
    "$ROOT/scripts/telemetry-disabled.cpp" "$ROOT/tests/TelemetryDisabledTest.cpp" -o "$out/test"
"$out/test"
echo "PASS: telemetry stub reports nothing after model, synthesis, voice and error events"
