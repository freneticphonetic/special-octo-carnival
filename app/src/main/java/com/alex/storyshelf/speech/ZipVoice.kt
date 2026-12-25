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
        generate("Ready.", 0, 1f)
        return Voices.ids.size
    }
    override fun generate(text: String, voice: Int, speed: Float): Pcm {
        val ref = references.getOrPut(voice) { voices.reference(voice) }
        val audio = ensure().generateWithConfig(text, GenerationConfig(
            referenceAudio = ref.samples, referenceSampleRate = ref.rate, referenceText = ref.transcript,
            speed = speed, numSteps = 4, silenceScale = 0.2f))
        require(audio.samples.isNotEmpty() && audio.sampleRate > 0) { "Voice returned empty audio." }
        return Pcm(audio.sampleRate, pcm16(audio.samples))
    }
    override fun close() { engine?.free(); engine = null; references.clear() }
}
