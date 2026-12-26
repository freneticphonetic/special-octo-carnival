# Carnival 0.1.2: repair the streaming callback crash

The 0.1.1 streaming path passed a Kotlin 2.2 invokedynamic lambda directly to
sherpa-onnx 1.12.30. Its JNI implementation looks up
`invoke([F)Ljava/lang/Integer;`; the generated lambda exposes only
`invoke(Object): Object`. The JNI lookup fails for every voice and cadence.
The native code leaves the lookup exception pending and continues JNI work,
which can abort the process under Android CheckJNI.

Both native callback entry points now wrap consumers in a concrete
`NativeAudioCallback` with the required typed method. Callback exceptions are
retained locally, return cancellation to native code, and are rethrown only
after native generation returns. Cancellation remains latched if native code
calls again. Initialization returning a null handle now fails in Kotlin before
any native getter or synthesis call can dereference it.

The short opening passages, six named voices, immutable references, embedded
model files, CPU inference and existing cadence behavior remain in place.

Diagnostics now include narrator status, voice availability, initialization and
playback exception types/stack frames, and Android process-exit reason/status
metadata (Android 11+). Exception messages are omitted from persisted error
records because they can contain publication content. The diagnostics dialog
provides a retry action when initialization is unavailable. This does not make
native crashes catchable in Kotlin; OS exit metadata is collected on export.

## Reproduce and verify the JNI boundary

`NativeAudioCallbackTest` checks the exact reflected return/argument types,
exception containment and cancellation. `CallbackJniProbe` plus
`tests/jni/callback-probe.c` performs the actual JNI lookup and PCM callback under
`-Xcheck:jni`. The old lambda returns the expected missing-method result; the
adapter delivers samples and returns cancellation without a pending exception.
After compiling app and unit-test classes, run:

```sh
JAVA_HOME=<full-jdk> scripts/test-jni-callback.sh \
  '<app-classes>:<test-classes>' '<kotlin-stdlib.jar>'
```

Device acceptance: launch, select each preset, play the included sample in
Original and Natural reading modes, pause/resume, change voices while playing,
then export diagnostics. There should be audible PCM, no process exit, and
cursor progress. This remains a physical-device acceptance step.
