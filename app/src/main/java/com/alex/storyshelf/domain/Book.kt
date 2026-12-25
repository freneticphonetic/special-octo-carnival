package com.alex.storyshelf.domain

import java.text.BreakIterator
import java.util.Locale

data class Chapter(
    val title: String, val text: String, val href: String? = null,
    val styles: List<TextStyleRange> = emptyList(), val figures: List<Figure> = emptyList()
)
data class Book(val id: String, val title: String, val author: String, val chapters: List<Chapter>, val coverPath: String? = null, val publication: String? = null, val fingerprint: String? = null,
    val contents: List<ContentsEntry> = emptyList(), val landmarks: List<ContentsEntry> = emptyList()) {
    init { require(chapters.isNotEmpty()) }
}
data class Position(val chapter: Int = 0, val offset: Int = 0)
data class Passage(val start: Int, val end: Int, val text: String)
data class NarrationUnit(val start: Position, val next: Position, val text: String)

fun paragraphs(text: String): List<Passage> = Regex("[^\\n]+") .findAll(text)
    .filter { it.value.isNotBlank() }.map { Passage(it.range.first, it.range.last + 1, it.value) }.toList()

/** Keep exact UTF-16 offsets, prefer natural boundaries, never discard non-whitespace. */
object ChunkPlanner {
    fun plan(text: String, offset: Int = 0, quickStart: Boolean = true, natural: Boolean = false): Sequence<Passage> = sequence {
        val sentences = BreakIterator.getSentenceInstance(Locale.US).apply { setText(text) }
        var at = offset.coerceIn(0, text.length)
        if (at in 1 until text.length && Character.isLowSurrogate(text[at])) at--
        var first = quickStart
        while (at < text.length) {
            while (at < text.length && text[at].isWhitespace()) at++
            if (at == text.length) break
            val max = if (first && !natural) 72 else 220
            val limit = (at + max).coerceAtMost(text.length)
            val sentenceEnd = sentences.following(at).let { if (it == BreakIterator.DONE) text.length else it }
            val paraEnd = text.indexOf('\n', at).let { if (it < 0) text.length else it }
            var naturalEnd = if (first && !natural) minOf(sentenceEnd, paraEnd) else {
                var boundary = sentenceEnd
                var best = if (boundary <= limit) boundary else -1
                while (boundary < limit) {
                    val next = sentences.following(boundary)
                    if (next == BreakIterator.DONE || next > limit) break
                    best = next; boundary = next
                }
                if (best > at) best else text.length
            }
            if (natural) naturalEnd = minOf(naturalEnd, paraEnd)
            var end = minOf(naturalEnd, limit)
            if (end == limit && limit < naturalEnd) {
                val punctuation = (at + 16 until limit).lastOrNull { text[it] in ",;:—" && text.getOrNull(it + 1)?.isWhitespace() == true }
                val space = (at + 1 until limit).lastOrNull { text[it].isWhitespace() }
                end = punctuation?.plus(1) ?: space ?: limit
            }
            if (end < text.length && Character.isLowSurrogate(text[end])) end--
            if (end <= at) end = (at + Character.charCount(text.codePointAt(at))).coerceAtMost(text.length)
            val spoken = text.substring(at, end).trimEnd()
            if (spoken.isNotBlank()) { yield(Passage(at, end, spoken)); first = false }
            at = end
        }
    }
    fun book(book: Book, from: Position, natural: Boolean = false): Sequence<NarrationUnit> = sequence {
        var first = true
        for (i in from.chapter.coerceIn(0, book.chapters.size)..book.chapters.lastIndex) {
            for (part in plan(book.chapters[i].text, if (i == from.chapter) from.offset else 0, first, natural)) {
                yield(NarrationUnit(Position(i, part.start), Position(i, part.end), part.text))
                first = false
            }
        }
    }
}
