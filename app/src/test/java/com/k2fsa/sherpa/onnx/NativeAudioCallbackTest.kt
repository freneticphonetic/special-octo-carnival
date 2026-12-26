package com.k2fsa.sherpa.onnx

import org.junit.Assert.*
import org.junit.Test

class NativeAudioCallbackTest {
    @Test fun concreteCallbackExposesExactNativeDescriptor() {
        val samples = floatArrayOf(0.25f, -0.25f)
        val bridge = NativeAudioCallback { assertSame(samples, it); 1 }
        val method = bridge.javaClass.getMethod("invoke", FloatArray::class.java)
        assertEquals(java.lang.Integer::class.java, method.returnType)
        assertEquals(1, method.invoke(bridge, samples))
    }

    @Test fun consumerFailureStopsWithoutThrowingThroughNativeFrames() {
        val failure = IllegalStateException("output failed")
        var calls = 0
        val bridge = NativeAudioCallback { calls++; throw failure }
        assertEquals(0, bridge(floatArrayOf(1f)))
        assertEquals(0, bridge(floatArrayOf(2f)))
        assertEquals(1, calls)
        try { bridge.rethrowFailure(); fail("Failure must reach playback after JNI returns") }
        catch (t: IllegalStateException) { assertSame(failure, t) }
    }

    @Test fun cancellationRemainsStoppedForLaterNativeCallbacks() {
        var calls = 0
        val bridge = NativeAudioCallback { calls++; 0 }
        repeat(3) { assertEquals(0, bridge(floatArrayOf(1f))) }
        bridge.rethrowFailure()
        assertEquals(1, calls)
    }
}
