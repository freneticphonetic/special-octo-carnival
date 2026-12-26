package com.alex.storyshelf.speech

import org.junit.Assert.*
import org.junit.Test

class SpokenInputTest {
    @Test fun dialogueClosingQuoteDoesNotBecomeAnotherUtterance() {
        val original = "“The clipboard is ready.”"
        assertEquals("The clipboard is ready.", spokenInput(original))
        assertEquals("“The clipboard is ready.”", original)
    }
    @Test fun contractionsAndWordInternalApostrophesRemainIntact() {
        assertEquals("I'll read Saoirse's note. Don't wait.", spokenInput("‘I’ll read Saoirse’s note.’ “Don’t wait.”"))
    }
    @Test fun nonverbalFragmentsDoNotRequestSpeech() {
        listOf("”", "'", "...", "—", "***", "\n  ").forEach { assertFalse(hasSpokenContent(spokenInput(it))) }
        assertTrue(hasSpokenContent(spokenInput("Chapter 2.")))
    }
}
