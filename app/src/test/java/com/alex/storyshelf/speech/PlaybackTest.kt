package com.alex.storyshelf.speech

import com.alex.storyshelf.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Simulated bounded audio hardware, driven by wall time; no Android audio API shadow. */
private open class ClockOutput(override val rate: Int = 1000) : AudioOutput {
    val samples = Collections.synchronizedList(mutableListOf<Short>())
    private var played = 0L
    private var playing = false
    private var tick = System.nanoTime()
    @Volatile var closed = false
    @Synchronized private fun advance() {
        val now = System.nanoTime()
        if (playing) played = minOf(samples.size.toLong(), played + (now - tick) * rate / 1_000_000_000)
        // Retain fractional elapsed time by only moving the reference when frames advance.
        if (!playing || now - tick >= 1_000_000_000 / rate) tick = now
    }
    override val head: Long @Synchronized get() { advance(); return played }
    override val underruns = 0
    @Synchronized override fun write(samples: ShortArray, offset: Int, length: Int): Int {
        advance()
        val room = (rate / 5 - (this.samples.size - played).toInt()).coerceAtLeast(0)
        val n = minOf(length, room)
        repeat(n) { this.samples += samples[offset + it] }
        return n
    }
    @Synchronized override fun play() { advance(); playing = true; tick = System.nanoTime() }
    @Synchronized override fun pause() { advance(); playing = false }
    @Synchronized override fun close() { advance(); playing = false; closed = true }
}
private fun waitUntil(test: () -> Boolean) {
    val end = System.nanoTime() + 5_000_000_000
    while (!test()) { if (System.nanoTime() > end) error("Audio test timed out"); Thread.sleep(5) }
}
class PlaybackTest {
    @Test fun preparedOpeningPlaysExactPcmWithoutAnotherInferenceOrAnEarlyAudioTrack() {
        val calls = AtomicInteger(); val outputs = AtomicInteger(); val time = AtomicLong()
        val pcm = ShortArray(150) { 1234 }; val sink = ClockOutput()
        val narrator = object : Narrator {
            override fun warm() = 6
            override fun generate(text: String, voice: Int, speed: Float): Pcm {
                calls.incrementAndGet(); time.addAndGet(3500); return Pcm(1000, pcm)
            }
            override fun close() {}
        }
        val playback = Playback(narrator, { outputs.incrementAndGet(); sink }, time::get)
        val prepared = CountDownLatch(1); val events = CopyOnWriteArrayList<PlaybackEvent>()
        try {
            playback.prepare(book, Position(), 1003) { assertTrue(it.getOrThrow()); prepared.countDown() }
            assertTrue(prepared.await(5, TimeUnit.SECONDS)); assertEquals(0, outputs.get())
            playback.play(book, Position(), 1003, 1f) { events += it }
            waitUntil { events.any { it is PlaybackEvent.Finished } }
            assertEquals(1, calls.get())
            assertTrue(events.contains(PlaybackEvent.OpeningCache(true)))
            assertTrue(events.contains(PlaybackEvent.FirstPcm(0)))
            assertArrayEquals(ShortArray(80) + pcm, sink.samples.toShortArray())
        } finally { playback.close() }
    }

    @Test fun matchingInFlightPreparationFinishesOnceInsteadOfBeingDiscardedOnPlay() {
        val started = CountDownLatch(1); val release = CountDownLatch(1); val calls = AtomicInteger()
        val sink = ClockOutput(); val events = CopyOnWriteArrayList<PlaybackEvent>()
        val narrator = object : Narrator {
            override fun warm() = 6
            override fun generate(text: String, voice: Int, speed: Float): Pcm {
                calls.incrementAndGet(); started.countDown(); check(release.await(5, TimeUnit.SECONDS))
                return Pcm(1000, ShortArray(100) { 222 })
            }
            override fun close() {}
        }
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.prepare(book, Position(), 1003)
            assertTrue(started.await(5, TimeUnit.SECONDS))
            playback.play(book, Position(), 1003, 1f) { events += it }
            release.countDown()
            waitUntil { events.any { it is PlaybackEvent.Finished } }
            assertEquals(1, calls.get())
            assertTrue(events.contains(PlaybackEvent.OpeningCache(true)))
        } finally { release.countDown(); playback.close() }
    }

    @Test fun changedVoiceNeverReusesThePreparedVoice() {
        val voices = CopyOnWriteArrayList<Int>(); val prepared = CountDownLatch(1)
        val sink = ClockOutput(); val events = CopyOnWriteArrayList<PlaybackEvent>()
        val narrator = object : Narrator {
            override fun warm() = 6
            override fun generate(text: String, voice: Int, speed: Float): Pcm {
                voices += voice; return Pcm(1000, ShortArray(100) { voice.toShort() })
            }
            override fun close() {}
        }
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.prepare(book, Position(), 1003) { prepared.countDown() }
            assertTrue(prepared.await(5, TimeUnit.SECONDS))
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { events.any { it is PlaybackEvent.Finished } }
            assertEquals(listOf(1003, 1), voices.toList())
            assertTrue(events.contains(PlaybackEvent.OpeningCache(false)))
            assertArrayEquals(ShortArray(80) + ShortArray(100) { 1 }, sink.samples.toShortArray())
        } finally { playback.close() }
    }
    @Test fun synthesisFailureIsReportedWithItsOriginalCause() {
        val failure = IllegalStateException("Voice callback failed")
        val narrator = object : Narrator {
            override fun warm() = 6
            override fun generate(text: String, voice: Int, speed: Float): Pcm = throw failure
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { error("No audio should be opened") }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 0, 1f) { events += it }
            waitUntil { events.any { it is PlaybackEvent.Failed } }
            val event = events.filterIsInstance<PlaybackEvent.Failed>().single()
            assertSame(failure, event.cause)
            assertEquals("Voice callback failed", event.message)
            assertTrue(events.none { it is PlaybackEvent.Finished })
        } finally { playback.close() }
    }
    private val book = Book("page", "Page", "", listOf(Chapter("Page", "One bounded sentence.")))
    @Test fun pauseResumePreservesExactPcmAndDoesNotRegenerate() {
        val sink = ClockOutput(); val calls = AtomicInteger()
        val expected = ShortArray(1200) { (it + 1).toShort() }
        val narrator = object : Narrator {
            override fun warm() = 54
            override fun generate(text: String, voice: Int, speed: Float): Pcm { calls.incrementAndGet(); return Pcm(1000, expected) }
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { sink.head > 140 }
            playback.pause(); Thread.sleep(60)
            val at = sink.head; Thread.sleep(100); assertEquals(at, sink.head)
            assertTrue(playback.resume())
            waitUntil { check(events.none { it is PlaybackEvent.Failed }) { events.toString() }; events.any { it is PlaybackEvent.Finished } }
            assertEquals(1, calls.get())
            assertArrayEquals(ShortArray(80) + expected, sink.samples.toShortArray())
            assertTrue(events.any { it == PlaybackEvent.Cursor(Position(0, book.chapters[0].text.length)) })
            assertFalse(playback.resume())
        } finally { playback.close() }
    }
    @Test fun shortStreamChunksCanQueueBeyondOldTwoPacketLimitAndFinalMarkerIsAudible() {
        val sink = ClockOutput()
        val narrator = object : Narrator {
            override fun warm() = 54
            override fun generate(text: String, voice: Int, speed: Float) = error("stream expected")
            override fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
                repeat(10) { if (!emit(SpeechChunk(Pcm(1000, ShortArray(60) { (it + 1).toShort() }), false))) return }
                emit(SpeechChunk(Pcm(1000, ShortArray(0)), true))
            }
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { check(events.none { it is PlaybackEvent.Failed }) { events.toString() }; events.any { it is PlaybackEvent.Finished } }
            assertEquals(680, sink.samples.size)
            assertTrue(events.filterIsInstance<PlaybackEvent.Stats>().any { it.queuedMs >= 400 })
            assertEquals(0, events.filterIsInstance<PlaybackEvent.Stats>().last().queuedMs)
            assertTrue(events.any { it == PlaybackEvent.Cursor(Position(0, book.chapters[0].text.length)) })
        } finally { playback.close() }
    }
    @Test fun slowProducerRefillsWithoutDroppingOrDuplicatingSamples() {
        val sink = ClockOutput()
        val narrator = object : Narrator {
            override fun warm() = 54
            override fun generate(text: String, voice: Int, speed: Float) = error("stream expected")
            override fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
                if (!emit(SpeechChunk(Pcm(1000, ShortArray(100) { 1 }), false))) return
                Thread.sleep(350)
                emit(SpeechChunk(Pcm(1000, ShortArray(300) { 2 }), true))
            }
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { check(events.none { it is PlaybackEvent.Failed }) { events.toString() }; events.any { it is PlaybackEvent.Finished } }
            assertArrayEquals(ShortArray(80) + ShortArray(100) { 1 } + ShortArray(300) { 2 }, sink.samples.toShortArray())
            assertTrue(events.any { it == PlaybackEvent.Buffering(true) })
            assertTrue(events.filterIsInstance<PlaybackEvent.Stats>().last().refills >= 1)
        } finally { playback.close() }
    }
    @Test fun chapterTimerDrainsWithoutWritingNextChapter() {
        val sink = ClockOutput()
        val narrator = object : Narrator {
            override fun warm() = 54
            override fun generate(text: String, voice: Int, speed: Float) =
                Pcm(1000, ShortArray(200) { if (text.startsWith("One")) 1 else 2 })
            override fun close() {}
        }
        val two = book.copy(chapters = book.chapters + Chapter("Two", "Two."))
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.sleepChapter = 0
            playback.play(two, Position(), 1, 1f) { events += it }
            waitUntil { events.any { it == PlaybackEvent.ChapterTimerFinished } }
            assertArrayEquals(ShortArray(80) + ShortArray(200) { 1 }, sink.samples.toShortArray())
            assertFalse(events.filterIsInstance<PlaybackEvent.Cursor>().any { it.position.chapter == 1 })
        } finally { playback.close() }
    }

    @Test fun refillDoesNotDeadlockWhenTinyChunksFillSafetyQueue() {
        val sink = ClockOutput()
        val narrator = object : Narrator {
            override fun warm() = 54
            override fun generate(text: String, voice: Int, speed: Float) = error("stream expected")
            override fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
                if (!emit(SpeechChunk(Pcm(1000, ShortArray(100) { 1 }), false))) return
                Thread.sleep(350)
                repeat(100) { if (!emit(SpeechChunk(Pcm(1000, ShortArray(10) { 2 }), false))) return }
                emit(SpeechChunk(Pcm(1000, ShortArray(0)), true))
            }
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { check(events.none { it is PlaybackEvent.Failed }) { events.toString() }; events.any { it is PlaybackEvent.Finished } }
            assertArrayEquals(ShortArray(80) + ShortArray(100) { 1 } + ShortArray(1000) { 2 }, sink.samples.toShortArray())
        } finally { playback.close() }
    }

    @Test fun slowProducerDoesNotDeadlockOnFullRefillQueue() {
        val sink = ClockOutput()
        val release = CountDownLatch(1)
        val narrator = object : Narrator {
            override fun warm() = 9
            override fun generate(text: String, voice: Int, speed: Float) = error("stream expected")
            override fun stream(text: String, voice: Int, speed: Float, emit: (SpeechChunk) -> Boolean) {
                if (!emit(SpeechChunk(Pcm(1000, ShortArray(100) { 1 }), false))) return
                check(release.await(5, TimeUnit.SECONDS))
                // Many packets must be consumed while the reserve remains below the
                // adaptive refill target. Otherwise the bounded queue blocks synthesis.
                repeat(100) {
                    if (!emit(SpeechChunk(Pcm(1000, ShortArray(10) { 2 }), false))) return
                }
                emit(SpeechChunk(Pcm(1000, ShortArray(0)), true))
            }
            override fun close() {}
        }
        val events = CopyOnWriteArrayList<PlaybackEvent>()
        val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
        try {
            playback.play(book, Position(), 1, 1f) { events += it }
            waitUntil { events.any { it is PlaybackEvent.Buffering && it.active } }
            release.countDown()
            waitUntil {
                check(events.none { it is PlaybackEvent.Failed }) { events.toString() }
                events.any { it is PlaybackEvent.Finished }
            }
            assertArrayEquals(ShortArray(80) + ShortArray(100) { 1 } + ShortArray(1000) { 2 }, sink.samples.toShortArray())
            assertTrue(events.any { it is PlaybackEvent.Buffering && it.active })
        } finally { release.countDown(); playback.close() }
    }

    @Test fun speedAndCadenceChangeOutputTempoNotSynthesisRate() {
        for (cadence in Cadence.entries) for (speed in listOf(0.7f, 1f, 1.5f)) {
            val speeds = CopyOnWriteArrayList<Float>()
            val requests = CopyOnWriteArrayList<Float>()
            val tempo = narrationTempo(speed, cadence)
            val expectedSpeeds = if (tempo == 1f) emptyList() else listOf(tempo)
            val sink = object : ClockOutput() {
                override fun speed(multiplier: Float) { speeds += multiplier }
                override fun play() {
                    check(speeds.toList() == expectedSpeeds) { "Tempo must be set before playback begins" }
                    super.play()
                }
            }
            val narrator = object : Narrator {
                override fun warm() = 54
                override fun generate(text: String, voice: Int, speed: Float): Pcm {
                    requests += speed
                    return Pcm(1000, ShortArray(120) { 1 })
                }
                override fun close() {}
            }
            val events = CopyOnWriteArrayList<PlaybackEvent>()
            val playback = Playback(narrator, { sink }, { System.nanoTime() / 1_000_000 })
            try {
                playback.play(book, Position(), 1, speed, cadence) { events += it }
                waitUntil {
                    check(events.none { it is PlaybackEvent.Failed }) { events.toString() }
                    events.any { it is PlaybackEvent.Finished }
                }
                assertEquals(listOf(1f), requests)
                assertEquals(expectedSpeeds, speeds)
            } finally { playback.close() }
        }
    }

}
