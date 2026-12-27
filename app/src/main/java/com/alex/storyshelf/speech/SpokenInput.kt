package com.alex.storyshelf.speech

/** Port the 0.5.5 dialogue-tail repair without changing source text or positions. */
internal fun spokenInput(text: String): String = buildString(text.length) {
    for ((index, char) in text.withIndex()) {
        when (char) {
            '"', '“', '”', '„', '‟', '«', '»', '‹', '›' -> append(' ')
            '\'', '‘', '’', '‚', '‛' -> {
                if (text.getOrNull(index - 1)?.isLetterOrDigit() == true &&
                    text.getOrNull(index + 1)?.isLetterOrDigit() == true) append('\'')
                else append(' ')
            }
            else -> append(char)
        }
    }
}.replace(Regex("\\s+"), " ").trim()

internal fun hasSpokenContent(text: String): Boolean = text.any(Char::isLetterOrDigit)
