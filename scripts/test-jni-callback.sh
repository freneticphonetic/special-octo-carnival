#!/bin/sh
# After compiling app + unit test classes: JAVA_HOME=<jdk> scripts/test-jni-callback.sh <classes-classpath> <kotlin-stdlib.jar>
set -eu
: "${JAVA_HOME:?Set JAVA_HOME to a full JDK}"
classes=${1:?Pass app and test classes classpath}
stdlib=${2:?Pass kotlin-stdlib.jar}
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
cc -shared -fPIC -Wall -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    -o "$work/libcallback-probe.so" "$root/tests/jni/callback-probe.c"
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$classes:$stdlib" \
    com.k2fsa.sherpa.onnx.CallbackJniProbe "$work/libcallback-probe.so"
