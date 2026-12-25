package com.alex.storyshelf.domain

import kotlin.math.roundToInt
fun pcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) { i ->
    val x = samples[i].takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
    (x * if (x < 0) 32768f else 32767f).roundToInt().toShort()
}
