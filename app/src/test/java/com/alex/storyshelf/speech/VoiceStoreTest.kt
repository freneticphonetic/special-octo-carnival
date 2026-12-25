package com.alex.storyshelf.speech

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceStoreTest {
    private fun clip(): ByteArray {
        val frames = 16000*3
        val b = ByteBuffer.allocate(44+frames*2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(b.capacity()-8); b.put("WAVEfmt ".toByteArray())
        b.putInt(16); b.putShort(1); b.putShort(1); b.putInt(16000); b.putInt(32000)
        b.putShort(2); b.putShort(16); b.put("data".toByteArray()); b.putInt(frames*2)
        repeat(frames) { b.putShort((if(it % 10 < 5) 1000 else -1000).toShort()) }
        return b.array()
    }
    @Test fun localReferenceRetainsIdentityInputs() {
        val a = parseWave(clip(), "An exact transcript.")
        assertEquals(16000,a.rate)
        assertEquals(48000,a.samples.size)
        assertEquals("An exact transcript.",a.transcript)
        assertArrayEquals(a.samples,parseWave(clip(),a.transcript).samples,0f)
    }
    @Test fun rejectsTruncatedAndUntranscribedAudio() {
        assertTrue(runCatching { parseWave(clip().copyOf(50),"Test") }.isFailure)
        assertTrue(runCatching { parseWave(clip(),"") }.isFailure)
    }
}
