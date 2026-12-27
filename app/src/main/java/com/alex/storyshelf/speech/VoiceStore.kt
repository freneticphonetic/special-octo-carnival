package com.alex.storyshelf.speech

import android.content.Context
import android.net.Uri
import com.alex.storyshelf.domain.Voices
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ReferenceVoice(val samples: FloatArray, val rate: Int, val transcript: String)

/** Local-only immutable reference clips; no upload, no remote service. */
class VoiceStore(private val context: Context) {
    private val root = File(context.filesDir, "custom-voices").apply { mkdirs() }
    @Synchronized fun refresh() {
        val names = generateSequence(0) { it + 1 }.map { File(root, "$it/name.txt") }
            .takeWhile { it.isFile }.map { it.readText() }.toList()
        Voices.replaceCustom(names)
    }
    @Synchronized fun add(uri: Uri, name: String, text: String, consent: Boolean): Int {
        require(consent) { "Permission is required before importing a voice." }
        require(name.isNotBlank() && name.length <= 80 && text.isNotBlank() && text.length <= 2000)
        refresh()
        val index = Voices.customCount
        require(index < 100) { "Voice limit reached." }
        val stage = File(root, ".staging").apply { deleteRecursively(); mkdirs() }
        try {
            val wav = File(stage, "sample.wav")
            context.contentResolver.openInputStream(uri)?.use { src ->
                wav.outputStream().use { dst ->
                    val b = ByteArray(32768); var total = 0
                    while (true) { val n = src.read(b); if (n < 0) break; total += n
                        require(total <= 12_000_000) { "Choose a short WAV recording." }; dst.write(b, 0, n)
                    }
                }
            } ?: error("Could not open voice sample")
            parseWave(wav.readBytes(), text.trim())
            File(stage, "transcript.txt").writeText(text.trim())
            File(stage, "name.txt").writeText(name.trim())
            File(stage, "consent.txt").writeText("User confirmed ownership or permission before creation.")
            check(stage.renameTo(File(root, "$index"))) { "Could not save voice" }
            refresh()
            return index + Voices.STOCK_COUNT
        } finally { stage.deleteRecursively() }
    }
    fun reference(id: Int): ReferenceVoice {
        val (bytes, transcript) = if (Voices.isPreset(id)) {
            val base = "voice/references/$id"
            context.assets.open("$base.wav").use { it.readBytes() } to
                context.assets.open("$base.txt").bufferedReader().use { it.readText() }
        } else {
            val dir = File(root, "${id - Voices.STOCK_COUNT}")
            File(dir, "sample.wav").readBytes() to File(dir, "transcript.txt").readText()
        }
        val reference = parseWave(bytes, transcript.trim())
        return if (Voices.isPreset(id)) reference else conditionCustomReference(reference)
    }
}
fun parseWave(bytes: ByteArray, transcript: String): ReferenceVoice {
    require(bytes.size >= 44 && transcript.isNotBlank()) { "WAV and accurate transcript required." }
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun tag(offset: Int) = String(bytes, offset, 4, Charsets.US_ASCII)
    require(tag(0) == "RIFF" && tag(8) == "WAVE") { "Select a PCM WAV recording." }
    var pos = 12; var rate = 0; var channels = 0; var bits = 0; var format = 0
    var dataStart = -1; var dataBytes = 0
    while (pos <= bytes.size - 8) {
        val size = b.getInt(pos + 4)
        require(size >= 0 && size <= bytes.size - pos - 8) { "Invalid WAV chunk" }
        when (tag(pos)) {
            "fmt " -> { require(size >= 16); format = b.getShort(pos+8).toInt()
                channels = b.getShort(pos+10).toInt(); rate = b.getInt(pos+12); bits = b.getShort(pos+22).toInt() }
            "data" -> { dataStart = pos + 8; dataBytes = size }
        }
        pos += 8 + size + (size and 1)
    }
    require(format == 1 && bits == 16 && channels in 1..2 && rate in 8000..96000 && dataStart >= 0) { "Use 16-bit mono or stereo PCM WAV." }
    val frames = dataBytes / (2 * channels)
    require(frames in rate*2..rate*30) { "Use a clear voice sample lasting 2–30 seconds." }
    val samples = FloatArray(frames) { i ->
        var sum = 0f
        repeat(channels) { ch -> sum += b.getShort(dataStart + (i*channels+ch)*2) / 32768f }
        sum / channels
    }
    require(samples.any { kotlin.math.abs(it) > 0.02f }) { "The reference clip is silent." }
    return ReferenceVoice(samples, rate, transcript)
}

/** Remove only exterior quiet regions, retaining 200 ms of context at either edge.
 * Never crop spoken content to an arbitrary duration or change the transcript. */
internal fun conditionCustomReference(ref: ReferenceVoice): ReferenceVoice {
    val samples = ref.samples
    val window = (ref.rate / 100).coerceAtLeast(1)
    var first = -1
    var last = -1
    for (start in samples.indices step window) {
        val end = minOf(start + window, samples.size)
        var peak = 0f
        for (i in start until end) peak = maxOf(peak, kotlin.math.abs(samples[i]))
        if (peak >= 0.005f) {
            if (first < 0) first = start
            last = end
        }
    }
    if (first < 0) return ref
    val pad = ref.rate / 5
    val from = (first - pad).coerceAtLeast(0)
    val to = (last + pad).coerceAtMost(samples.size)
    if (to - from < ref.rate * 2) return ref
    return ref.copy(samples = samples.copyOfRange(from, to))
}
