package com.k2fsa.sherpa.onnx

/** Host JNI boundary check; run with -Xcheck:jni and a compiled callback-probe.c. */
object CallbackJniProbe {
    private external fun invokeNative(callback: (FloatArray) -> Int): Int

    @JvmStatic fun main(args: Array<String>) {
        System.load(args.single())
        val old: (FloatArray) -> Int = { 1 }
        check(invokeNative(old) == -1) { "Expected old Kotlin 2.2 indy lambda to miss JNI descriptor" }
        var calls = 0
        val bridge = NativeAudioCallback {
            check(it.contentEquals(floatArrayOf(0.25f, -0.25f)))
            calls++
            1
        }
        check(invokeNative(bridge) == 1 && calls == 1)
        val failure = IllegalStateException("consumer failure")
        val failing = NativeAudioCallback { throw failure }
        check(invokeNative(failing) == 0)
        check(invokeNative(failing) == 0)
        check(runCatching { failing.rethrowFailure() }.exceptionOrNull() === failure)
        println("JNI callback regression passed: old descriptor fails; concrete adapter delivers PCM and contains errors.")
    }
}
