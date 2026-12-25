#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/org/freneticresearch/carnival/{Passages,Wav,ModelIntegrity,NarrationQueue,NarrationIdentity}.java tests/QualificationTest.java
java -cp "$out" org.freneticresearch.carnival.QualificationTest
