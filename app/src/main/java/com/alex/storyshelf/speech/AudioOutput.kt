package com.alex.storyshelf.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import com.alex.storyshelf.domain.MAX_NARRATION_TEMPO
import kotlin.math.ceil

/** Injectable output boundary for real producer/consumer regression tests. */
interface AudioOutput : AutoCloseable {
    val rate: Int
    val head: Long
    val underruns: Int
    fun write(samples: ShortArray, offset: Int, length: Int): Int
    fun play()
    fun volume(gain: Float) {}
    fun speed(multiplier: Float) {}
    fun pause()
}
class AndroidAudioOutput(override val rate: Int) : AudioOutput {
    private val track: AudioTrack
    init {
        val minimum = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minimum > 0) { "Unsupported audio sample rate $rate" }
        val bytesPerFrame = Short.SIZE_BYTES
        // Streaming AudioTrack requires proportionally more capacity at higher speeds.
        val minimumFramesAtMaxTempo = ceil(minimum.toDouble() * MAX_NARRATION_TEMPO / bytesPerFrame).toInt()
        val bufferBytes = maxOf(minimumFramesAtMaxTempo * bytesPerFrame, rate * 2 / 5)
        track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(bufferBytes).setTransferMode(AudioTrack.MODE_STREAM).build()
        check(track.state == AudioTrack.STATE_INITIALIZED) { "Audio output not initialized" }
        if (Build.VERSION.SDK_INT >= 31) runCatching { track.setStartThresholdInFrames((rate * 80 / 1000).coerceIn(1, track.bufferSizeInFrames)) }
    }
    override val head: Long get() = track.playbackHeadPosition.toLong() and 0xffffffffL
    override val underruns: Int get() = track.underrunCount
    override fun write(samples: ShortArray, offset: Int, length: Int): Int = track.write(samples, offset, length, AudioTrack.WRITE_NON_BLOCKING)
    override fun play() = track.play()
    override fun volume(gain: Float) { track.setVolume(gain) }
    override fun speed(multiplier: Float) {
        track.playbackParams = android.media.PlaybackParams().setSpeed(multiplier).setPitch(1f).setAudioFallbackMode(android.media.PlaybackParams.AUDIO_FALLBACK_MODE_FAIL)
    }
    override fun pause() = track.pause()
    override fun close() { runCatching { track.pause(); track.flush() }; track.release() }
}
