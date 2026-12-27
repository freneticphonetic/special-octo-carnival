package com.alex.storyshelf.domain
import org.junit.Assert.*
import org.junit.Test
class AudioReserveTest {
    @Test fun readyAudioIncludesCurrentPacketUntilItsFramesAreHeard() {
        val reserve = AudioReserve()
        reserve.produced(24000, 24000, 500)
        assertEquals(1000, reserve.readyMs())
        reserve.heard(6000); assertEquals(750, reserve.readyMs())
        reserve.heard(4000); assertEquals(750, reserve.readyMs())
        reserve.heard(24000); assertEquals(0, reserve.readyMs())
    }
    @Test fun slowDeliveryAndStarvationIncreaseBoundedLookahead() {
        val reserve = AudioReserve()
        reserve.produced(24000, 24000, 2500)
        assertTrue(reserve.targetMs > 18000)
        repeat(20) { reserve.starved() }
        assertEquals(45000, reserve.targetMs)
        assertTrue(reserve.refillMs() in 4000..16000)
    }
    @Test fun refillCoversSlowChunkDeliveryAndPlaybackTempo() {
        val reserve = AudioReserve()
        reserve.produced(120000, 24000, 4000)
        assertTrue(reserve.refillMs() >= 5000)
        assertTrue(reserve.refillMs(1.5f) >= 7500)
        reserve.produced(24000, 24000, 0)
        assertTrue(reserve.refillMs() > 3000)
    }
    @Test fun refillAllowsForSlowNarrationWithoutUnboundedReserve() {
        val reserve = AudioReserve()
        reserve.produced(240000, 24000, 18500)
        reserve.starved()
        assertEquals(16000, reserve.refillMs())
        assertTrue(reserve.targetMs <= 45000)
    }
    @Test fun shortLinesAreGroupedWithoutLosingTextOrOffsets() {
        val text = "First line.\n" + "Another small line.\n".repeat(40)
        val parts = ChunkPlanner.plan(text).toList()
        assertTrue(parts.first().text.length <= 72)
        assertTrue(parts.drop(1).any { it.text.count { c -> c == '\n' } > 1 })
        assertTrue(parts.all { it.text.length <= 220 })
        assertEquals(text.filterNot(Char::isWhitespace), parts.joinToString("") { it.text }.filterNot(Char::isWhitespace))
        parts.forEach { assertEquals(it.text, text.substring(it.start, it.end).trimEnd()) }
    }
}
