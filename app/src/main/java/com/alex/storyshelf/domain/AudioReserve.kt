package com.alex.storyshelf.domain

import java.util.concurrent.atomic.AtomicLong

/** Includes queued PCM, the packet being written, and frames in the hardware buffer. */
class AudioReserve {
    private val generated = AtomicLong(0)
    private val heard = AtomicLong(0)
    @Volatile var rate: Int = 24000
        private set
    @Volatile var targetMs: Int = 12000
        private set
    @Volatile var lastRtf: Double = 0.0
        private set
    private var averageRtf = 0.6
    @Volatile private var renderMs = 0.0
    fun produced(frames: Int, sampleRate: Int, elapsedMs: Long?) {
        require(frames > 0 && sampleRate > 0)
        if (generated.get() > 0) require(rate == sampleRate) { "Voice sample rate changed" }
        rate = sampleRate
        generated.addAndGet(frames.toLong())
        if (elapsedMs == null) return
        lastRtf = elapsedMs.toDouble() * sampleRate / (frames * 1000.0)
        // Keep recent slow-chunk latency; cached PCM (0 ms) must not erase it at once.
        renderMs = maxOf(elapsedMs.toDouble(), renderMs * 0.85)
        averageRtf = averageRtf * 0.75 + lastRtf * 0.25
        val desired = (8000 + (averageRtf - 0.6).coerceAtLeast(0.0) * 16000).toInt().coerceIn(12000, 30000)
        targetMs = maxOf(desired, targetMs - 500)
    }
    fun heard(frames: Long) { heard.updateAndGet { maxOf(it, frames.coerceAtLeast(0)) } }
    fun readyMs(): Int = ((generated.get() - heard.get()).coerceAtLeast(0) * 1000 / rate).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    fun starved() { targetMs = (targetMs + 6000).coerceAtMost(30000) }
    fun refillMs(tempo: Float = 1f): Int = maxOf(targetMs / 4,
        (renderMs * tempo.coerceAtLeast(0.63f) * 1.25).toInt()).coerceIn(2000, 8000)
}
