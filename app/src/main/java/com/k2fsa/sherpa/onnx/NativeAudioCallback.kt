package com.k2fsa.sherpa.onnx

/**
 * sherpa-onnx 1.12.30 looks up invoke([F)Ljava/lang/Integer; with JNI GetMethodID.
 * Kotlin 2.x invokedynamic lambdas only expose invoke(Object): Object. Always pass
 * this concrete Function1 implementation across JNI, including in debug builds.
 *
 * Never unwind a consumer exception through C++: stop generation, then rethrow
 * after the native call returns so the playback worker can report the failure.
 */
internal class NativeAudioCallback(private val consume: (FloatArray) -> Int) : (FloatArray) -> Int {
    private var stopped = false
    private var failure: Throwable? = null

    override fun invoke(samples: FloatArray): Int {
        if (stopped) return 0
        return try {
            consume(samples).also { if (it == 0) stopped = true }
        } catch (t: Throwable) {
            failure = t
            stopped = true
            0
        }
    }

    fun rethrowFailure() { failure?.let { throw it } }
}
