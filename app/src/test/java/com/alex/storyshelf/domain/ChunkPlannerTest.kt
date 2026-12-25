package com.alex.storyshelf.domain
import org.junit.Assert.*
import org.junit.Test
class ChunkPlannerTest {
    @Test fun naturalCadenceAlsoStartsWithShortPassage() {
        val text = "A gentle morning arrived, and the garden was quiet. ".repeat(8)
        val first = ChunkPlanner.plan(text, natural = true).first()
        assertTrue(first.text.length <= 56)
        assertEquals(text.filterNot(Char::isWhitespace),
            ChunkPlanner.plan(text, natural = true).joinToString("") { it.text }.filterNot(Char::isWhitespace))
    }
    @Test fun preservesAllNonWhitespace() {
        val text = "A long story, with a quiet opening. ".repeat(90) + "😳"
        val parts = ChunkPlanner.plan(text).toList()
        assertTrue(parts.first().text.length <= 72)
        assertEquals(text.filterNot(Char::isWhitespace), parts.joinToString("") { it.text }.filterNot(Char::isWhitespace))
        assertTrue(parts.zipWithNext().all { (a,b) -> a.end <= b.start })
    }
    @Test fun continuesAcrossChapters() {
        val b = Book("a","A","",listOf(Chapter("One","First."),Chapter("Two","Second.")))
        assertEquals(listOf("First.","Second."),ChunkPlanner.book(b,Position()).map { it.text }.toList())
    }
    @Test fun pcmClamps() { assertArrayEquals(shortArrayOf(-32768,0,32767), pcm16(floatArrayOf(-2f,0f,2f))) }
}
