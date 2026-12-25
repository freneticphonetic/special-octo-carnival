package com.alex.storyshelf.domain

import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    @Test fun naturalPassagesKeepParagraphBoundariesAndUtf16Positions() {
        val text = "“Well,” she said, “Dr. Vale knows.” Then 🚲 she left.\nThe hallway was still."
        val units = ChunkPlanner.plan(text, natural = true).toList()
        assertEquals(text.filterNot(Char::isWhitespace), units.joinToString("") { it.text }.filterNot(Char::isWhitespace))
        assertTrue(units.first().text.length <= 56)
        assertTrue(units.none { "\n" in it.text })
        units.forEach { assertEquals(it.text, text.substring(it.start, it.end).trimEnd()) }
    }

    @Test fun dictionariesPreferLongestWholeMatchAndPreserveSource() {
        val source = "DR. VALE met Vale and Valeria."
        val global = Pronunciation.parse("Vale = Vayl\nDr. Vale = Doctor Vayl")
        val book = Pronunciation.parse("Dr. Vale = Doctor Vahl")
        assertEquals("Doctor Vahl met Vayl and Valeria.", Pronunciation.prepare(global + book)(source))
        assertEquals("DR. VALE met Vale and Valeria.", source)
        assertThrows(IllegalArgumentException::class.java) { Pronunciation.parse("broken entry") }
    }

    @Test fun skipClampsAndCrossesChapterBoundary() {
        val book = Book("test", "Test", "", List(2) { Chapter("Chapter", "word ".repeat(90)) })
        assertEquals(Position(0, 0), book.jump(Position(1, 30), -120, 1f))
        assertEquals(1, book.jump(Position(0, 430), 15, 1f).chapter)
        assertEquals(Position(1, 450), book.jump(Position(), 120, 1f))
    }
}
