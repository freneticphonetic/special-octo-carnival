package com.alex.storyshelf.domain
import org.junit.Assert.*
import org.junit.Test
class ChunkPlannerTest {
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
