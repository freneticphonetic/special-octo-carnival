package com.alex.storyshelf.domain

import java.text.BreakIterator
import java.util.Locale
import kotlin.math.roundToInt

const val MAX_NARRATION_TEMPO = 1.5f

fun narrationTempo(speed: Float, cadence: Cadence): Float = (speed * cadence.rate).coerceIn(0.63f, MAX_NARRATION_TEMPO)

enum class Cadence(val label: String, val rate: Float, val paragraphMs: Int, val chapterMs: Int) {
    BASELINE("Original 0.3.1", 1f, 0, 0),
    READING("Natural reading", 1f, 100, 320),
    CONTEMPLATIVE("Contemplative", 0.95f, 210, 560),
    BEDTIME("Bedtime", 0.9f, 340, 800)
}

data class Bookmark(val id: String, val name: String, val position: Position)
data class ListeningVisit(val time: Long, val position: Position)

fun Book.clamp(position: Position): Position {
    val chapter = position.chapter.coerceIn(chapters.indices)
    val text = chapters[chapter].text
    val offset = position.offset.coerceIn(0, text.length)
    return Position(chapter, if (offset in 1 until text.length && Character.isLowSurrogate(text[offset])) offset - 1 else offset)
}

/** Rough text-based estimate, used for transport before audio has been synthesized. */
fun Book.estimatedSeconds(position: Position, speed: Float): Int {
    val from = clamp(position)
    val characters = chapters[from.chapter].text.length - from.offset +
        (from.chapter + 1..chapters.lastIndex).sumOf { chapters[it].text.length }
    return (characters / (15f * speed.coerceAtLeast(0.5f))).roundToInt()
}

fun Book.jump(position: Position, estimatedSeconds: Int, speed: Float): Position {
    val from = clamp(position)
    val distance = (estimatedSeconds * 15f * speed.coerceAtLeast(0.5f)).roundToInt()
    var chapter = from.chapter
    var offset = from.offset + distance
    while (offset < 0 && chapter > 0) offset += chapters[--chapter].text.length
    while (offset > chapters[chapter].text.length && chapter < chapters.lastIndex) {
        offset -= chapters[chapter++].text.length
    }
    val text = chapters[chapter].text
    offset = offset.coerceIn(0, text.length)
    while (offset > 0 && offset < text.length && !text[offset - 1].isWhitespace()) offset--
    return clamp(Position(chapter, offset))
}

fun Book.sentenceStart(position: Position): Position {
    val from = clamp(position)
    val text = chapters[from.chapter].text
    val sentences = BreakIterator.getSentenceInstance(Locale.US).apply { setText(text) }
    val paragraphStart = if (from.offset == 0) 0 else text.lastIndexOf('\n', from.offset - 1) + 1
    val boundary = if (from.offset == 0) 0 else sentences.preceding(minOf(from.offset, text.length - 1) + 1)
    return from.copy(offset = maxOf(paragraphStart, boundary))
}

object Pronunciation {
    fun parse(text: String): Map<String, String> = buildMap {
        text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val key = line.substringBefore('=').trim()
            val value = line.substringAfter('=', "").trim()
            require(key.isNotEmpty() && value.isNotEmpty() && key.length <= 80 && value.length <= 160) {
                "Use one word or phrase = spoken spelling per line."
            }
            put(key.lowercase(Locale.ROOT), value)
        }
        require(size <= 150) { "Use at most 150 pronunciation entries per dictionary." }
    }

    fun prepare(entries: Map<String, String>): (String) -> String {
        if (entries.isEmpty()) return { it }
        val literals = entries.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val match = Regex("(?<![\\p{L}\\p{N}])(?:$literals)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        return { text -> match.replace(text) { entries[it.value.lowercase(Locale.ROOT)] ?: it.value } }
    }
}

data class PlannedSpeech(val unit: NarrationUnit, val pauseMs: Int)
fun speechPlan(
    book: Book, from: Position, cadence: Cadence,
    paragraphPauseMs: Int = cadence.paragraphMs, chapterPauseMs: Int = cadence.chapterMs
): Sequence<PlannedSpeech> = sequence {
    val units = ChunkPlanner.book(book, from, natural = cadence != Cadence.BASELINE).iterator()
    var next = if (units.hasNext()) units.next() else null
    while (next != null) {
        val unit = next
        next = if (units.hasNext()) units.next() else null
        val pauseMs = when {
            next == null -> 0
            next.start.chapter != unit.start.chapter -> chapterPauseMs
            book.chapters[unit.start.chapter].text.getOrNull(unit.next.offset) == '\n' -> paragraphPauseMs
            else -> 0
        }
        yield(PlannedSpeech(unit, pauseMs))
    }
}
