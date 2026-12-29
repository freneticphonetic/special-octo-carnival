package com.alex.storyshelf.speech

import android.os.SystemClock
import com.alex.storyshelf.domain.*
import java.util.ArrayDeque
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed interface PlaybackEvent {
    data class Cursor(val position: Position) : PlaybackEvent
    data class PassageStarted(val position: Position) : PlaybackEvent
    data class FirstPcm(val ms: Long) : PlaybackEvent
    data class FirstAudio(val ms: Long) : PlaybackEvent
    data class OpeningCache(val hit: Boolean) : PlaybackEvent
    data class Stats(val rtf: Double, val underruns: Int, val queuedMs: Int, val refills: Int = 0, val heardMs: Long = 0) : PlaybackEvent
    data class Render(val elapsedMs: Long, val frames: Int, val rate: Int) : PlaybackEvent
    data class Buffering(val active: Boolean) : PlaybackEvent
    data object ChapterTimerFinished : PlaybackEvent
    data object Finished : PlaybackEvent
    data class Failed(val message: String, val cause: Throwable? = null) : PlaybackEvent
}

/** One inference owner, continuous output, duration-bounded lookahead and sample-preserving pause. */
class Playback(
    private val narrator: Narrator,
    private val output: (Int) -> AudioOutput = ::AndroidAudioOutput,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val diskCache: java.io.File? = null
) : AutoCloseable {
    private val infer = Executors.newSingleThreadExecutor()
    private val audio = Executors.newSingleThreadExecutor()
    private val cacheIo = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue<Runnable>(8), java.util.concurrent.ThreadPoolExecutor.DiscardPolicy())
    // Accessed only by the inference executor. Keys include every synthesis input.
    private val recent = LinkedHashMap<SpeechKey, List<SpeechChunk>>(16, 0.75f, true)
    private var recentFrames = 0
    private data class SpeechKey(val book: String, val text: String, val voice: Int, val rate: Float)
    private class Preparation(val key: SpeechKey) { val cancelled = AtomicBoolean(false) }
    @Volatile private var preparation: Preparation? = null
    private val maxRecentFrames = 24_000 * 300

    private fun cacheFile(key: SpeechKey): java.io.File? = diskCache?.takeIf { Voices.isPreset(key.voice) }?.let { dir ->
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val hash = digest.digest("zipvoice-int8-validated-v3|${key.book}|${key.voice}|${key.rate}|${key.text}".toByteArray()).joinToString("") { "%02x".format(it) }
        java.io.File(dir, hash + ".pcm")
    }
    private fun diskRead(key: SpeechKey): List<SpeechChunk>? = runCatching {
        val file = cacheFile(key) ?: return null
        if (!file.isFile || file.length() > 6_000_000) return null
        java.io.DataInputStream(file.inputStream().buffered()).use { input ->
            val count = input.readInt(); require(count in 1..256)
            var frames = 0
            List(count) {
                val rate = input.readInt(); val size = input.readInt(); val final = input.readBoolean()
                require(rate == 24000 && size in 0..maxRecentFrames && frames + size <= maxRecentFrames)
                frames += size
                SpeechChunk(Pcm(rate, ShortArray(size) { input.readShort() }), final)
            }.also { require(frames > 0 && it.last().final && it.dropLast(1).none { chunk -> chunk.final } && input.read() == -1); file.setLastModified(System.currentTimeMillis()) }
        }
    }.getOrNull()
    private fun diskWrite(key: SpeechKey, chunks: List<SpeechChunk>) {
        runCatching {
            val file = cacheFile(key) ?: return
            val dir = file.parentFile!!; dir.mkdirs()
            val tmp = java.io.File(dir, file.name + ".tmp")
            try {
                java.io.DataOutputStream(tmp.outputStream().buffered()).use { out ->
                    out.writeInt(chunks.size)
                    chunks.forEach { c -> out.writeInt(c.pcm.rate); out.writeInt(c.pcm.samples.size); out.writeBoolean(c.final); c.pcm.samples.forEach { out.writeShort(it.toInt()) } }
                }
                check(tmp.renameTo(file))
            } finally { tmp.delete() }
            val files = dir.listFiles()?.filter { it.extension == "pcm" }?.sortedBy { it.lastModified() }.orEmpty()
            var bytes = files.sumOf { it.length() }
            for (old in files) { if (bytes <= 256L * 1024 * 1024) break; val size = old.length(); if (old.delete()) bytes -= size }
        }
    }
    private fun streamCached(key: SpeechKey, cancelled: () -> Boolean, diskHit: List<SpeechChunk>? = null, diskChecked: Boolean = false, emit: (SpeechChunk) -> Boolean) {
        if (cancelled()) return
        (recent[key] ?: diskHit ?: if (diskChecked) null else diskRead(key))?.let { cached ->
            for (chunk in cached) if (cancelled() || !emit(chunk)) break
            return
        }
        val recording = mutableListOf<SpeechChunk>()
        var frames = 0
        var complete = true
        var cacheable = true
        var sawFinal = false
        narrator.stream(key.text, key.voice, key.rate) { part ->
            if (cancelled()) { complete = false; return@stream false }
            check(!sawFinal) { "Narrator emitted audio after final chunk" }
            sawFinal = part.final
            frames += part.pcm.samples.size
            if (cacheable && frames <= maxRecentFrames && recording.size < 256) {
                recording += part
            } else {
                cacheable = false
                recording.clear()
            }
            emit(part).also { if (!it) complete = false }
        }
        if (!cancelled() && complete) {
            require(frames > 0 && sawFinal) { "Narrator returned incomplete or empty speech" }
        }
        if (!cancelled() && complete && cacheable && frames in 1..maxRecentFrames && recording.lastOrNull()?.final == true) {
            while (recent.isNotEmpty() && (recentFrames + frames > maxRecentFrames || recent.size >= 100)) {
                val oldest = recent.entries.iterator()
                recentFrames -= oldest.next().value.sumOf { it.pcm.samples.size }
                oldest.remove()
            }
            // Disk persistence is best effort; never block the next inference on storage.
            cacheIo.execute { diskWrite(key, recording) }
            recent[key] = recording
            recentFrames += frames
        }
    }
    private class Session(val start: Long) {
        val cancelled = AtomicBoolean(false)
        val paused = AtomicBoolean(false)
        val queue = ArrayBlockingQueue<Packet>(64)
        val reserve = AudioReserve()
        @Volatile var producerDone = false
    }
    private sealed interface Packet {
        data class Sound(val unit: NarrationUnit, val pcm: Pcm, val elapsed: Long, val first: Boolean, val final: Boolean) : Packet
        data class Mark(val position: Position) : Packet
        data object End : Packet
        data class Error(val cause: Throwable) : Packet
    }
    private data class Boundary(val frame: Long, val position: Position, val start: Boolean = false)

    @Volatile var sleepChapter: Int? = null
    @Volatile var fadeDeadline: Long? = null
    @Volatile private var active: Session? = null
    fun warm(done: (Result<Int>) -> Unit) { infer.execute { done(runCatching { narrator.warm() }) } }
    fun pause() { active?.paused?.set(true) }
    fun resume(): Boolean {
        val session = active ?: return false
        return !session.cancelled.get() && session.paused.compareAndSet(true, false)
    }
    fun stop() {
        active?.cancelled?.set(true); active = null
        preparation?.cancelled?.set(true); preparation = null
    }

    /** Prepare one short source-aligned opening, never a chapter or a second inference owner. */
    fun prepare(
        book: Book, from: Position, voice: Int, cadence: Cadence = Cadence.BASELINE,
        pronunciation: Map<String, String> = emptyMap(), done: (Result<Boolean>) -> Unit = {}
    ) {
        if (active?.cancelled?.get() == false) return
        val unit = speechPlan(book, from, cadence).firstOrNull()?.unit ?: return
        val key = SpeechKey(book.id, Pronunciation.prepare(pronunciation)(unit.text), voice, 1f)
        if (preparation?.let { it.key == key && !it.cancelled.get() } == true) return
        preparation?.cancelled?.set(true)
        val request = Preparation(key).also { preparation = it }
        infer.execute {
            if (request.cancelled.get() || active?.cancelled?.get() == false) {
                if (preparation === request) preparation = null
                done(Result.success(false))
                return@execute
            }
            try {
                streamCached(key, request.cancelled::get) { !request.cancelled.get() }
                if (!request.cancelled.get()) done(Result.success(recent.containsKey(key) || diskRead(key) != null))
            } catch (t: Throwable) {
                if (!request.cancelled.get()) done(Result.failure(t))
            } finally { if (preparation === request) preparation = null }
        }
    }
    fun play(
        book: Book, from: Position, voice: Int, speed: Float,
        cadence: Cadence = Cadence.BASELINE, pronunciation: Map<String, String> = emptyMap(),
        paragraphPauseMs: Int = cadence.paragraphMs, chapterPauseMs: Int = cadence.chapterMs,
        event: (PlaybackEvent) -> Unit
    ) {
        // Let an already-running matching opening finish and enter the cache. Cancelling
        // it here would discard its PCM and force the same inference again on Play.
        active?.cancelled?.set(true)
        val firstUnit = speechPlan(book, from, cadence).firstOrNull()?.unit
        val opening = firstUnit?.let { SpeechKey(book.id, Pronunciation.prepare(pronunciation)(it.text), voice, 1f) }
        if (preparation?.key != opening) { preparation?.cancelled?.set(true); preparation = null }
        val session = Session(clock()); active = session
        val tempo = narrationTempo(speed, cadence)
        fun publish(e: PlaybackEvent) { if (!session.cancelled.get()) event(e) }
        fun offer(p: Packet): Boolean {
            while (!session.cancelled.get()) if (session.queue.offer(p, 30, TimeUnit.MILLISECONDS)) return true
            return false
        }
        infer.execute {
            try {
                var firstAudio = true
                var firstUnit = true
                val spokenText = Pronunciation.prepare(pronunciation)
                for ((unit, pauseMs) in speechPlan(book, from, cadence, paragraphPauseMs, chapterPauseMs)) {
                    while (!session.cancelled.get() && (session.reserve.readyMs() >= session.reserve.targetMs)) Thread.sleep(10)
                    if (session.cancelled.get()) break
                    var tick = clock(); var firstPart = true
                    var lastRate = 0
                    val spoken = spokenText(unit.text)
                    val key = SpeechKey(book.id, spoken, voice, 1f)
                    val diskHit = if (recent.containsKey(key)) null else diskRead(key)
                    val cacheHit = recent.containsKey(key) || diskHit != null
                    tick = clock()
                    if (firstUnit) { publish(PlaybackEvent.OpeningCache(cacheHit)); firstUnit = false }
                    streamCached(key, session.cancelled::get, diskHit, diskChecked = true) { part ->
                        if (part.pcm.rate > 0 && part.pcm.samples.isNotEmpty()) lastRate = part.pcm.rate
                        if (session.cancelled.get()) false else if (part.pcm.samples.isEmpty() && part.final) {
                            require(lastRate > 0) { "Voice returned no speech audio" }
                            if (pauseMs == 0) offer(Packet.Mark(unit.next)) else true
                        } else {
                            require(part.pcm.rate > 0 && part.pcm.samples.isNotEmpty()) { "Voice returned empty audio" }
                            val elapsed = (clock() - tick).coerceAtLeast(0)
                            if (firstAudio) { publish(PlaybackEvent.FirstPcm(clock() - session.start)); firstAudio = false }
                            if (!cacheHit) publish(PlaybackEvent.Render(elapsed, part.pcm.samples.size, part.pcm.rate))
                            session.reserve.produced(part.pcm.samples.size, part.pcm.rate, if (cacheHit) null else elapsed)
                            val accepted = offer(Packet.Sound(unit, part.pcm, elapsed, firstPart, part.final && pauseMs == 0))
                            firstPart = false; tick = clock()
                            accepted
                        }
                    }
                    if (pauseMs > 0 && lastRate > 0 && !session.cancelled.get()) {
                        val pause = Pcm(lastRate, ShortArray((lastRate * pauseMs * tempo / 1000).toInt()))
                        session.reserve.produced(pause.samples.size, pause.rate, null)
                        offer(Packet.Sound(unit, pause, 0, false, true))
                    }
                }
                session.producerDone = true; offer(Packet.End)
            } catch (t: Throwable) { session.producerDone = true; offer(Packet.Error(t)) }
        }
        audio.execute {
            var track: AudioOutput? = null
            var written = 0L; var lastHead = 0L; var firstAudio = false; var startupFrames = 0L
            var started = false; var restart = false; var refills = 0; var drySince: Long? = null
            var chapterTimerFinished = false
            var emptySince = clock()
            var volume = 1f
            val boundaries = ArrayDeque<Boundary>()
            fun updateHead() {
                val tr = track ?: return
                val targetVolume = fadeDeadline?.let { ((it - clock()) / 5000f).coerceIn(0f, 1f) } ?: 1f
                if (kotlin.math.abs(targetVolume - volume) > 0.015f || targetVolume == 1f && volume != 1f) {
                    volume = targetVolume
                    tr.volume(volume)
                }
                val raw = tr.head
                var extended = (lastHead and -0x100000000L) + raw
                if (extended + 0x80000000L < lastHead) extended += 0x100000000L
                lastHead = maxOf(lastHead, extended)
                session.reserve.heard((lastHead - startupFrames).coerceAtLeast(0))
                if (!firstAudio && lastHead > startupFrames) { firstAudio = true; publish(PlaybackEvent.FirstAudio(clock() - session.start)) }
                while (boundaries.isNotEmpty() && boundaries.first.frame <= lastHead) {
                    val boundary = boundaries.removeFirst()
                    val position = boundary.position
                    if (chapterTimerFinished) break
                    if (sleepChapter?.let { position.chapter > it } == true) {
                        chapterTimerFinished = true
                        tr.pause()
                        publish(PlaybackEvent.ChapterTimerFinished)
                        session.cancelled.set(true)
                        break
                    }
                    if (boundary.start) publish(PlaybackEvent.PassageStarted(position))
                    publish(PlaybackEvent.Cursor(position))
                }
            }
            fun waitForResume() {
                if (!session.paused.get()) return
                if (started) track?.pause()
                while (session.paused.get() && !session.cancelled.get()) Thread.sleep(10)
                if (started && !restart && !session.cancelled.get()) track?.play()
            }
            fun startIfReady(endOfPacket: Boolean = false) {
                val tr = track ?: return
                if ((!started || restart) && written > lastHead && (written - lastHead >= tr.rate / 10 || endOfPacket)) {
                    if (!started && tempo != 1f) tr.speed(tempo)
                    tr.play()
                    started = true
                    if (restart) publish(PlaybackEvent.Buffering(false))
                    restart = false
                }
            }
            fun stats() {
                track?.let {
                    val heardMs = (lastHead - startupFrames).coerceAtLeast(0) * 1000 / it.rate
                    publish(PlaybackEvent.Stats(session.reserve.lastRtf, it.underruns, session.reserve.readyMs(), refills, heardMs))
                }
            }
            fun write(data: ShortArray) {
                val tr = requireNotNull(track); var offset = 0
                val packet = (tr.rate / 50).coerceAtLeast(1)
                var lastWrite = clock()
                while (offset < data.size && !session.cancelled.get()) {
                    val wasPaused = session.paused.get()
                    waitForResume(); if (session.cancelled.get()) break
                    if (wasPaused) lastWrite = clock()
                    val n = tr.write(data, offset, minOf(packet, data.size - offset))
                    check(n >= 0) { "AudioTrack write error $n" }
                    if (n == 0) { check(clock() - lastWrite < 5000) { "Audio output stalled" }; Thread.sleep(5) }
                    else { offset += n; written += n; lastWrite = clock() }
                    // A paused output may be full before the nominal startup threshold.
                    // Resume on backpressure so the consumer can make space.
                    startIfReady(offset == data.size || (n == 0 && written > lastHead)); updateHead()
                }
            }
            fun drain() {
                // Draining after a refill must start queued output even if the final packet
                // never reached the normal 100 ms start threshold.
                startIfReady(endOfPacket = true)
                var lastProgress = clock()
                var previous = lastHead
                while (lastHead < written && !session.cancelled.get()) {
                    val wasPaused = session.paused.get()
                    waitForResume()
                    if (session.cancelled.get()) break
                    if (wasPaused) lastProgress = clock()
                    Thread.sleep(10)
                    updateHead()
                    if (lastHead > previous) {
                        previous = lastHead
                        lastProgress = clock()
                    }
                    check(clock() - lastProgress < 5000) { "Audio playback stalled" }
                }
            }
            try {
                loop@ while (!session.cancelled.get()) {
                    val wasPaused = session.paused.get()
                    waitForResume(); if (session.cancelled.get()) break
                    if (wasPaused) emptySince = clock()
                    updateHead()
                    // Rebuild a bounded source-audio reserve before resuming after starvation.
                    // The producer can continue while output is paused; release on queue
                    // backpressure or completion so short packets cannot deadlock the refill.
                    if (restart && !session.producerDone && session.queue.remainingCapacity() > 0 &&
                        session.reserve.readyMs() < session.reserve.refillMs(tempo) &&
                        clock() - emptySince < 15_000L) {
                        Thread.sleep(10)
                        continue@loop
                    }
                    when (val p = session.queue.poll(10, TimeUnit.MILLISECONDS)) {
                        null -> {
                            val tr = track
                            if (!session.producerDone && (tr == null || written <= lastHead)) check(clock() - emptySince < 60_000L) { "Narration synthesis timed out. Stop and reopen the app before retrying." } else emptySince = clock()
                            if (tr != null && started && !restart && !session.producerDone && written <= lastHead) {
                                val since = drySince ?: clock().also { drySince = it }
                                if (clock() - since >= 40) {
                                    tr.pause(); restart = true; refills++; session.reserve.starved()
                                    publish(PlaybackEvent.Buffering(true)); stats()
                                    // The audio consumer must actually dequeue packets for its reserve to grow.
                                    // Waiting for reserve.readyMs() here deadlocks a producer that is blocked
                                    // on a full packet queue and can falsely fail a healthy long session.
                                    // Keep the output paused until at least one packet arrives; the normal
                                    // startIfReady path restarts it after writing PCM.
                                    emptySince = clock()
                                    drySince = null
                                    // Remain buffering until actual PCM restarts the output.
                                }
                            } else drySince = null
                            continue@loop
                        }
                        is Packet.Error -> throw p.cause
                        is Packet.Mark -> { boundaries.addLast(Boundary(written, p.position)); updateHead() }
                        Packet.End -> {
                            startIfReady(endOfPacket = true)
                            drain()
                            if (!session.cancelled.get()) {
                                stats()
                                publish(if (sleepChapter != null) PlaybackEvent.ChapterTimerFinished else PlaybackEvent.Finished)
                            }
                            break@loop
                        }
                        is Packet.Sound -> {
                            emptySince = clock()
                            if (sleepChapter?.let { p.unit.start.chapter > it } == true) {
                                drain()
                                if (!session.cancelled.get() && sleepChapter?.let { p.unit.start.chapter > it } == true) {
                                    stats()
                                    publish(PlaybackEvent.ChapterTimerFinished)
                                    break@loop
                                }
                                if (session.cancelled.get()) break@loop
                            }
                            drySince = null
                            if (track == null) {
                                track = output(p.pcm.rate)
                                val tr = requireNotNull(track)
                                val pad = ShortArray(tr.rate * 80 / 1000)
                                // Account for pad before its head can advance; every utterance shares this one timeline.
                                val count = tr.write(pad, 0, pad.size)
                                check(count >= 0); written += count; startupFrames = count.toLong()
                            }
                            check(requireNotNull(track).rate == p.pcm.rate) { "Voice sample rate changed" }
                            if (p.first) boundaries.addLast(Boundary(written, p.unit.start, start = true))
                            if (p.final) boundaries.addLast(Boundary(written + p.pcm.samples.size, p.unit.next))
                            write(p.pcm.samples); stats()
                        }
                    }
                }
            } catch (t: Throwable) { publish(PlaybackEvent.Failed(t.message ?: t.javaClass.simpleName, t)) }
            finally { session.cancelled.set(true); session.queue.clear(); track?.close() }
        }
    }
    override fun close() { stop(); audio.shutdown(); infer.execute { recent.clear(); narrator.close() }; infer.shutdown(); cacheIo.shutdown() }
}
