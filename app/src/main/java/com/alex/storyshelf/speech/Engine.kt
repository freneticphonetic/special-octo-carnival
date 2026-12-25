package com.alex.storyshelf.speech


data class Pcm(val rate: Int, val samples: ShortArray)
data class SpeechChunk(val pcm: Pcm, val final: Boolean = true)
interface Narrator : AutoCloseable {
    fun warm(): Int
    fun generate(text: String, voice: Int, speed: Float): Pcm
    fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
        emit(SpeechChunk(generate(text, voice, speed)))
    }
}
