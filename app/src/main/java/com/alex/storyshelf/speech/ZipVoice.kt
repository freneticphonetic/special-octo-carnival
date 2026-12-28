package com.alex.storyshelf.speech

import android.content.Context
import com.alex.storyshelf.domain.Voices
import com.alex.storyshelf.domain.pcm16
import com.k2fsa.sherpa.onnx.*
import java.io.File

object NarratorFactory { fun create(context: Context): Narrator = ZipVoice(context) }

/** One fixed reference per voice, common generation path for both presets and custom voices. */
class ZipVoice(private val context: Context) : Narrator {
    private val voices = VoiceStore(context)
    private var engine: OfflineTts? = null
    private val references = mutableMapOf<Int, ReferenceVoice>()
    private fun copyTree(asset: String, dest: File) {
        val children = context.assets.list(asset).orEmpty()
        if (children.isNotEmpty()) {
            dest.mkdirs(); children.forEach { child -> copyTree("$asset/$child", File(dest, child)) }
        } else {
            dest.parentFile?.mkdirs()
            context.assets.open(asset).use { src -> dest.outputStream().use { src.copyTo(it) } }
        }
    }
    private fun ensure(): OfflineTts {
        engine?.let { return it }
        val root = File(context.filesDir, "zipvoice-distill-v1")
        val required = listOf("encoder.int8.onnx", "decoder.int8.onnx", "vocos_24khz.onnx", "lexicon.txt", "tokens.txt", "espeak-ng-data")
        if (!File(root, ".ready").isFile || required.any { !File(root, it).exists() }) {
            val stage = File(context.filesDir, "zipvoice-staging").apply { deleteRecursively(); mkdirs() }
            try {
                for (name in required) {
                    val parts = context.assets.list("voice/$name.parts").orEmpty().sorted()
                    if (parts.isNotEmpty()) File(stage, name).outputStream().use { out ->
                        parts.forEach { context.assets.open("voice/$name.parts/$it").use { it.copyTo(out) } }
                    } else copyTree("voice/$name", File(stage, name))
                }
                File(stage, ".ready").writeText("zipvoice-distill-int8-v1")
                root.deleteRecursively(); check(stage.renameTo(root))
            } finally { stage.deleteRecursively() }
        }
        val config = OfflineTtsConfig(model = OfflineTtsModelConfig(
            zipvoice = OfflineTtsZipVoiceModelConfig(
                tokens = File(root,"tokens.txt").path, encoder = File(root,"encoder.int8.onnx").path,
                decoder = File(root,"decoder.int8.onnx").path, vocoder = File(root,"vocos_24khz.onnx").path,
                lexicon = File(root,"lexicon.txt").path, dataDir = File(root,"espeak-ng-data").path),
            numThreads = 4, provider = "cpu", debug = false), maxNumSentences = 1)
        return OfflineTts(config = config).also { engine = it }
    }
    override fun warm(): Int {
        ensure()
        voices.refresh()
        // Prime the native inference kernels off the audio/UI thread, as in StoryShelf 0.5.5.
        generate("Ready.", 0, 1f)
        return Voices.ids.size
    }
    private fun config(voice: Int, speed: Float, retry: Boolean = false): GenerationConfig {
        val ref = references.getOrPut(voice) { voices.reference(voice) }
        return GenerationConfig(
            referenceAudio = ref.samples, referenceSampleRate = ref.rate, referenceText = ref.transcript,
            // Preserve stock voice quality; use distilled four-step generation with an eight-step retry for defective custom output.
            speed = speed, numSteps = if (Voices.isPreset(voice)) 8 else if (retry) 8 else 4, silenceScale = 1f,
            extra = if (Voices.isPreset(voice)) mapOf("max_char_in_sentence" to "220", "min_char_in_sentence" to "60")
            else mapOf("max_char_in_sentence" to "100", "min_char_in_sentence" to "30"))
    }
    private fun usableSpeech(samples: FloatArray): Boolean {
        if (samples.isEmpty() || samples.any { !it.isFinite() }) return false
        // Reject effectively silent output, without removing natural pauses.
        // A single spike must not qualify an otherwise silent passage.
        val window = 2400
        var active = 0
        var total = 0
        var silentRun = 0
        var longestSilence = 0
        for (start in samples.indices step window) {
            val end = minOf(start + window, samples.size)
            var energy = 0.0
            for (i in start until end) energy += samples[i].toDouble() * samples[i]
            total++
            if (energy / (end - start) >= 0.000001) {
                active++
                silentRun = 0
            } else {
                silentRun++
                longestSilence = maxOf(longestSilence, silentRun)
            }
        }
        return active > 0 && active * 5 >= total && longestSilence < 30
    }
    override fun generate(text: String, voice: Int, speed: Float): Pcm {
        val input = spokenInput(text)
        if (!hasSpokenContent(input)) return Pcm(24_000, ShortArray(0))
        val tts = ensure()
        // Retry once before exposing defective PCM to playback or the passage cache.
        repeat(2) {
            val audio = tts.generateWithConfig(input, config(voice, speed, retry = it > 0))
            if (audio.sampleRate == 24_000 && usableSpeech(audio.samples)) {
                return Pcm(audio.sampleRate, pcm16(audio.samples))
            }
        }
        error("Voice returned silent or invalid audio after retry.")
    }
    override fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
        val input = spokenInput(text)
        if (!hasSpokenContent(input)) { emit(SpeechChunk(Pcm(24_000, ShortArray(0)), true)); return }
        if (!Voices.isPreset(voice)) {
            // Let native sentence grouping amortize reference conditioning across the passage.
            val pcm = generate(input, voice, speed)
            if (!emit(SpeechChunk(pcm, false))) return
            emit(SpeechChunk(Pcm(24_000, ShortArray(0)), true))
            return
        }
        val tts = ensure()
        val rate = tts.sampleRate()
        var emitted = false
        var cancelled = false
        val result = tts.generateWithConfigAndCallback(input, config(voice, speed)) { samples ->
            if (samples.isNotEmpty()) {
                emitted = true
                if (!emit(SpeechChunk(Pcm(rate, pcm16(samples)), false))) cancelled = true
            }
            if (cancelled) 0 else 1
        }
        if (cancelled) return
        // The native callback is sentence-granular; do not emit its returned aggregate twice.
        if (!emitted && result.samples.isNotEmpty()) {
            emitted = true
            if (!emit(SpeechChunk(Pcm(result.sampleRate, pcm16(result.samples)), false))) return
        }
        check(emitted) { "Voice returned empty audio." }
        emit(SpeechChunk(Pcm(rate, ShortArray(0)), true))
    }
    override fun close() { engine?.free(); engine = null; references.clear() }
}
