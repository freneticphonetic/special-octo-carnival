package com.alex.storyshelf.playback

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.alex.storyshelf.BuildConfig
import com.alex.storyshelf.data.BookDetails
import com.alex.storyshelf.data.DiagnosticExport
import com.alex.storyshelf.data.Library
import com.alex.storyshelf.data.ShelfArchive
import com.alex.storyshelf.domain.*
import com.alex.storyshelf.speech.*
import com.alex.storyshelf.ui.ReaderOptions
import com.alex.storyshelf.ui.ReaderState
import com.alex.storyshelf.ui.ReadingTheme
import com.alex.storyshelf.ui.ReadingTypeface
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReaderController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val beforePlay: () -> Unit,
    narrator: Narrator = NarratorFactory.create(app)
) : AutoCloseable {
    private val library = Library(app)
    private val archive = ShelfArchive(app, library)
    private val settings = app.getSharedPreferences("reader-settings", 0)
    private val voiceStore = VoiceStore(app).apply { refresh() }
    private val diagnostics = SessionDiagnostics(app.filesDir)
    private val mutable = MutableStateFlow(ReaderState(
        voice = defaultVoice(), speed = defaultSpeed(), font = settings.getFloat("font", 20f),
        options = loadOptions()
    ))
    val state = mutable.asStateFlow()
    private val main = Handler(Looper.getMainLooper())
    private val playback = Playback(narrator, diskCache = java.io.File(app.cacheDir, "narration-pcm"))
    private val audioManager = requireNotNull(app.getSystemService(AudioManager::class.java))
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) pause(interrupted = true) }, main)
        .build()
    private var generation = 0L
    private var closed = false
    private var interruptedAt: Long? = null
    private var timer: Job? = null
    private var synthesisStart = 0L
    private var maximumRtf = 0.0
    private val renderRtfs = ArrayDeque<Double>()
    private var renderCount = 0L
    private var renderTotal = 0.0
    private var bufferSince: Long? = null
    private var bufferMs = 0L
    private var pauseSince: Long? = null
    private var pauseMs = 0L
    private var lastEnvironmentSample = 0L
    private var peakThermal = 0
    private fun sampleEnvironment() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastEnvironmentSample < 30_000L && lastEnvironmentSample != 0L) return
        lastEnvironmentSample = now
        val status = thermal()
        peakThermal = maxOf(peakThermal, status ?: 0)
        val battery = app.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val plugged = battery?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
        val temperature = battery?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1)
        val screen = app.getSystemService(android.os.PowerManager::class.java)?.isInteractive
        diagnostics.append("${java.time.Instant.now()} | environment | thermal=$status plugged=$plugged battery temperature tenths C=$temperature screen interactive=$screen\n")
    }
    private var heardMs = 0L
    private var thermalStart: Int? = null
    private var sessionNarration = ""
    private fun thermal(): Int? = if (android.os.Build.VERSION.SDK_INT >= 29)
        app.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus else null
    private var passageStart = Position()
    private val noisyRoute = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause(interrupted = true)
        }
    }

    init {
        ContextCompat.registerReceiver(app, noisyRoute,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            try {
                val (books, details) = withContext(Dispatchers.IO) {
                    val loaded = library.books()
                    loaded to loaded.associate { it.id to library.details(it) }
                }
                val selected = books.firstOrNull { it.id == library.selectedId() }
                val position = selected?.let(library::position) ?: Position()
                val preference = selected?.let { details[it.id] }
                mutable.update {
                    it.copy(books = books, details = details, book = selected, position = position,
                        viewing = selected, viewingPosition = position, hasSession = selected != null, busy = false,
                        voice = preference?.voice ?: defaultVoice(), speed = preference?.speed ?: defaultSpeed(),
                        notice = if (library.damagedEntries == 0) null
                            else "${library.damagedEntries} damaged library records were skipped.")
                }
                prepareOpening()
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, notice = e.message ?: "Library error") }
            }
        }
        warm()
    }

    fun importVoice(uri: Uri, name: String, transcript: String, consent: Boolean) {
        libraryOperation("Voice import failed") {
            val id = withContext(Dispatchers.IO) { voiceStore.add(uri, name, transcript, consent) }
            mutable.update { it.copy(voiceCount = if (it.voiceCount > 0) Voices.ids.size else 0, notice = "Voice saved locally") }
            options(state.value.options.copy(defaultVoice = id))
        }
    }

    fun warm() {
        if (closed) return
        mutable.update { it.copy(status = "Preparing offline voice…", notice = null) }
        playback.warm { result -> main.post {
            if (!closed) result.fold(
                onSuccess = { n -> mutable.update {
                    it.copy(voiceCount = n, voice = Voices.validOrDefault(it.voice), status = "Offline voice ready")
                }; prepareOpening() },
                onFailure = { e ->
                    recordFailure("Voice initialization failed", e)
                    mutable.update {
                        it.copy(voiceCount = 0, status = "Voice unavailable", notice = e.message ?: "Voice initialization failed")
                    }
                }
            )
        } }
    }

    private fun recordFailure(event: String, error: Throwable) {
        // Frames and exception type only: messages may contain publication text or paths.
        val frames = error.stackTrace.take(12).joinToString("; ")
        diagnostics.append("${java.time.Instant.now()} | ${BuildConfig.NARRATOR_LABEL} | $event | exception=${error.javaClass.name} frames=$frames\n")
    }

    private fun prepareOpening(book: Book? = state.value.viewing ?: state.value.book) {
        val s = state.value
        if (book == null || s.playing || s.voiceCount <= 0) return
        val preference = bookDetails(book)
        val position = if (s.book?.id == book.id) s.position else if (s.viewing?.id == book.id) s.viewingPosition else library.position(book)
        val pronunciation = runCatching {
            Pronunciation.parse(s.options.pronunciation) + Pronunciation.parse(preference.pronunciation)
        }.getOrDefault(emptyMap())
        playback.prepare(book, position, preference.voice ?: defaultVoice(),
            preference.cadence ?: s.options.defaultCadence, pronunciation) { result ->
            result.exceptionOrNull()?.let { recordFailure("Opening preparation failed", it) }
        }
    }

    private fun libraryOperation(error: String, action: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true) }
        scope.launch {
            try { action() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { mutable.update { it.copy(notice = e.message ?: error) } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }

    fun import(uri: Uri) = libraryOperation("Import failed") {
        val before = state.value.books
        val book = withContext(Dispatchers.IO) { library.import(uri, before) }
        mutable.update { it.copy(books = (it.books + book).distinctBy(Book::id).sortedBy { b -> b.title.lowercase() }) }
        open(book)
        if (before.any { it.id == book.id }) mutable.update { it.copy(notice = "This publication is already in your library.") }
    }

    fun cover(book: Book, uri: Uri) = libraryOperation("Cannot set cover") {
        replace(withContext(Dispatchers.IO) { library.cover(book, uri) })
    }

    fun metadata(book: Book, title: String, author: String) = libraryOperation("Cannot edit book details") {
        val updated = book.copy(title = title.trim().take(300).ifBlank { book.title }, author = author.trim().take(300))
        withContext(Dispatchers.IO) { library.write(updated) }
        replace(updated)
    }

    private fun replace(updated: Book) = mutable.update { s ->
        s.copy(books = s.books.map { if (it.id == updated.id) updated else it },
            book = if (s.book?.id == updated.id) updated else s.book,
            viewing = if (s.viewing?.id == updated.id) updated else s.viewing)
    }

    fun open(book: Book) {
        val previous = state.value
        val position = if (previous.book?.id == book.id) previous.position else library.position(book)
        details(book, bookDetails(book).copy(opened = System.currentTimeMillis()))
        mutable.update { it.copy(viewing = book, viewingPosition = position, notice = null) }
        if (previous.book == null || !previous.hasSession) activate(book)
        prepareOpening(book)
    }

    fun activate(book: Book) {
        val before = state.value
        if (before.book?.id == book.id) return
        stopPlayback("Changed book")
        cancelTimer()
        interruptedAt = null
        val preference = bookDetails(book)
        val position = if (before.viewing?.id == book.id) before.viewingPosition else library.position(book)
        mutable.update { it.copy(book = book, position = position, hasSession = false, speed = preference.speed ?: defaultSpeed(),
            voice = preference.voice ?: defaultVoice(), status = if (it.voiceCount > 0) "Offline voice ready" else it.status) }
        prepareOpening(book)
    }

    fun shelf() {
        val keep = state.value.hasSession
        mutable.update { it.copy(viewing = null, notice = null, book = if (keep) it.book else null) }
    }

    fun remove(book: Book) = libraryOperation("Remove failed") {
        if (state.value.book?.id == book.id) {
            stopPlayback("Book removed")
            cancelTimer()
            library.select(null)
            mutable.update { it.copy(book = null, hasSession = false) }
        }
        if (state.value.viewing?.id == book.id) shelf()
        withContext(Dispatchers.IO) { library.remove(book) }
        mutable.update { it.copy(books = it.books.filterNot { b -> b.id == book.id }, details = it.details - book.id) }
    }

    private fun cursor(p: Position) {
        val book = state.value.book ?: return
        val position = book.clamp(p)
        mutable.update { it.copy(position = position) }
        library.save(book, position)
    }

    fun seekViewed(p: Position) {
        val book = state.value.viewing ?: return
        if (state.value.book?.id == book.id) seek(p)
        else {
            val position = book.clamp(p)
            mutable.update { it.copy(viewingPosition = position) }
            library.save(book, position)
        }
    }

    fun seek(p: Position) {
        val before = state.value
        if (playback.sleepChapter != null && p.chapter != before.position.chapter) cancelTimer()
        stopPlayback("Position changed")
        interruptedAt = null
        cursor(p)
        if (before.playing) play() else prepareOpening()
    }

    fun chapter(index: Int) {
        val book = state.value.book ?: return
        if (index in book.chapters.indices) seek(Position(index, 0))
    }

    fun jump(seconds: Int) {
        val s = state.value
        s.book?.let { seek(it.jump(s.position, seconds, narrationTempo(s.speed, bookDetails(it).cadence ?: s.options.defaultCadence))) }
    }

    fun repeat(sentence: Boolean) {
        val s = state.value
        val book = s.book ?: return
        seek(if (sentence) book.sentenceStart(s.position) else passageStart.takeIf { synthesisStart > 0 } ?: s.position)
    }

    private fun bookDetails(book: Book): BookDetails = state.value.details[book.id] ?: library.details(book)
    fun details(book: Book, details: BookDetails) {
        mutable.update { it.copy(details = it.details + (book.id to details)) }
        library.saveDetails(book, details)
    }

    fun resetBookReading(book: Book) {
        details(book, bookDetails(book).copy(readingFont = null, readingTypeface = null,
            readingSpacing = null, readingMargin = null, readingHighlight = null))
    }

    fun resetBookNarration(book: Book) {
        bookNarration(book, bookDetails(book).copy(voice = null, speed = null, cadence = null,
            paragraphPauseMs = null, chapterPauseMs = null))
    }

    fun voice(value: Int) {
        val book = state.value.viewing ?: state.value.book ?: return
        if (value in Voices.available) bookNarration(book, bookDetails(book).copy(voice = value))
    }

    fun speed(value: Float) {
        val book = state.value.viewing ?: state.value.book ?: return
        if (value in 0.7f..1.5f) bookNarration(book, bookDetails(book).copy(speed = value))
    }

    fun cadence(book: Book, cadence: Cadence?) = bookNarration(book, bookDetails(book).copy(cadence = cadence))

    fun pauses(book: Book, paragraphMs: Int?, chapterMs: Int?) =
        bookNarration(book, bookDetails(book).copy(paragraphPauseMs = paragraphMs, chapterPauseMs = chapterMs))

    fun bookNarration(book: Book, value: BookDetails) {
        val before = bookDetails(book)
        if (before == value) return
        val active = state.value.book?.id == book.id
        val was = active && state.value.playing
        if (active) stopPlayback("Narration settings changed")
        details(book, value.copy(visits = before.visits, bookmarks = before.bookmarks, completed = before.completed, opened = before.opened))
        if (active) mutable.update { it.copy(voice = value.voice ?: defaultVoice(), speed = value.speed ?: defaultSpeed()) }
        if (was) play() else prepareOpening(book)
    }

    fun bookmark(book: Book, name: String) {
        val details = bookDetails(book)
        val title = name.trim().take(120)
        if (title.isBlank()) return
        if (details.bookmarks.size >= 500) {
            mutable.update { it.copy(notice = "This book already has 500 bookmarks.") }
            return
        }
        val s = state.value
        val position = if (s.book?.id == book.id || s.viewing?.id == book.id) s.positionOf(book) else library.position(book)
        details(book, details.copy(bookmarks = details.bookmarks + Bookmark(UUID.randomUUID().toString(), title, position)))
    }

    fun deleteBookmark(book: Book, id: String) {
        val details = bookDetails(book)
        details(book, details.copy(bookmarks = details.bookmarks.filterNot { it.id == id }))
    }

    fun sleep(minutes: Int?, endChapter: Boolean, fade: Boolean, bookmark: Boolean) {
        val book = state.value.book ?: return
        cancelTimer()
        if (minutes == null && !endChapter) return
        if (bookmark) bookmark(book, "Sleep timer start · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date()))
        if (endChapter) {
            playback.sleepChapter = state.value.position.chapter
            mutable.update { it.copy(sleep = "End of chapter") }
        } else {
            val duration = requireNotNull(minutes).coerceIn(1, 720) * 60_000L
            if (fade) playback.fadeDeadline = SystemClock.elapsedRealtime() + duration
            mutable.update { it.copy(sleep = "${duration / 60_000} min") }
            timer = scope.launch {
                delay(duration)
                cancelTimer()
                pause()
                mutable.update { it.copy(status = "Sleep timer ended") }
            }
        }
    }

    private fun cancelTimer() {
        timer?.cancel()
        timer = null
        playback.fadeDeadline = null
        playback.sleepChapter = null
        mutable.update { it.copy(sleep = null) }
    }

    private fun defaultVoice() = Voices.validOrDefault(settings.getInt("voice", 0))
    private fun defaultSpeed() = settings.getFloat("speed", 1f).takeIf { it in 0.7f..1.5f } ?: 1f

    private fun loadOptions() = ReaderOptions(
        theme = ReadingTheme.entries.firstOrNull { it.name == settings.getString("theme", null) } ?: ReadingTheme.SYSTEM,
        typeface = ReadingTypeface.entries.firstOrNull { it.name == settings.getString("typeface", null) } ?: ReadingTypeface.SERIF,
        lineSpacing = settings.getFloat("lineSpacing", 1.55f),
        margin = settings.getFloat("margin", 22f),
        highlight = settings.getBoolean("highlight", true),
        rewindAfter = settings.getInt("rewindAfter", 0),
        pronunciation = settings.getString("pronunciation", "").orEmpty(),
        defaultVoice = defaultVoice(), defaultSpeed = defaultSpeed(),
        defaultCadence = Cadence.entries.firstOrNull { it.name == settings.getString("cadence", null) } ?: Cadence.BASELINE
    )

    fun options(value: ReaderOptions) {
        val before = state.value
        val preference = before.book?.let(::bookDetails)
        val affectsNarration = before.book != null && (
            preference?.voice == null && before.options.defaultVoice != value.defaultVoice ||
            preference?.speed == null && before.options.defaultSpeed != value.defaultSpeed ||
            preference?.cadence == null && before.options.defaultCadence != value.defaultCadence ||
            before.options.pronunciation != value.pronunciation)
        if (affectsNarration) stopPlayback("Global narration settings changed")
        settings.edit().putString("theme", value.theme.name).putString("typeface", value.typeface.name)
            .putFloat("lineSpacing", value.lineSpacing).putFloat("margin", value.margin)
            .putBoolean("highlight", value.highlight).putInt("rewindAfter", value.rewindAfter)
            .putString("pronunciation", value.pronunciation)
            .putInt("voice", value.defaultVoice).putFloat("speed", value.defaultSpeed)
            .putString("cadence", value.defaultCadence.name).apply()
        mutable.update { it.copy(options = value, voice = preference?.voice ?: value.defaultVoice, speed = preference?.speed ?: value.defaultSpeed) }
        if (affectsNarration && before.playing) play() else if (affectsNarration) prepareOpening()
    }

    fun font(value: Float) {
        mutable.update { it.copy(font = value) }
        settings.edit().putFloat("font", value).apply()
    }

    fun backup(uri: Uri, restore: Boolean) = libraryOperation("Backup operation failed") {
        val books = state.value.books
        if (restore) {
            val (restored, details) = withContext(Dispatchers.IO) {
                val result = archive.restore(uri, books)
                result to result.books.associate { it.id to library.details(it) }
            }
            mutable.update {
                val recovered = restored.sessionBook.takeIf { _ -> !it.hasSession }
                val preferences = recovered?.let { b -> details[b.id] }
                it.copy(books = (it.books + restored.books).sortedBy { b -> b.title.lowercase() },
                    details = it.details + details, options = loadOptions(), font = settings.getFloat("font", 20f),
                    book = recovered ?: it.book,
                    position = recovered?.let(library::position) ?: it.position,
                    hasSession = recovered != null || it.hasSession,
                    speed = if (recovered != null) preferences?.speed ?: defaultSpeed() else it.speed,
                    voice = if (recovered != null) preferences?.voice ?: defaultVoice() else it.voice,
                    notice = "Restored ${restored.books.size} books. Kept ${restored.skipped} existing books.")
            }
        } else {
            withContext(Dispatchers.IO) { archive.export(uri, books) }
            mutable.update { it.copy(notice = "Backup saved.") }
        }
    }

    fun exportOriginal(book: Book, uri: Uri) = libraryOperation("Could not export publication") {
        withContext(Dispatchers.IO) {
            val source = File(requireNotNull(book.publication))
            val target = app.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write publication")
            target.use { output -> source.inputStream().use { it.copyTo(output) } }
        }
        mutable.update { it.copy(notice = "Original publication exported.") }
    }

    fun exportDiagnostics(uri: Uri? = null) = libraryOperation("Could not export diagnostics") {
        val live = summary("Snapshot")
        val s = state.value
        val now = java.time.ZonedDateTime.now()
        val routeTypes = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { it.type }.distinct().sorted().joinToString()
        val context = buildString {
            appendLine("STORYSHELF DIAGNOSTICS")
            appendLine("Export schema: 4")
            appendLine("Exported local: $now")
            appendLine("Exported UTC: ${now.toInstant()}")
            appendLine("App: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
            appendLine("Package: ${app.packageName}")
            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("Security patch: ${android.os.Build.VERSION.SECURITY_PATCH}")
            appendLine("Supported ABIs: ${android.os.Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Engine: ${BuildConfig.NARRATOR_LABEL}; hardware execution unverified")
            appendLine("Available output device type codes (not active route): $routeTypes")
            appendLine("Reported output sample rate: ${audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "unavailable"}")
            appendLine("Reported frames per buffer: ${audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "unavailable"}")
            appendLine("Free app storage bytes: ${app.filesDir.usableSpace}")
            appendLine("Current thermal status: ${thermal() ?: "unavailable"}")
            appendLine()
            appendLine("LIVE STATE")
            appendLine("Playing: ${s.playing}")
            appendLine("Voice count: ${s.voiceCount}")
            appendLine("Narrator status: ${s.status}")
            appendLine("First PCM ms: ${s.pcmMs ?: "unavailable"}")
            appendLine("First heard ms: ${s.audioMs ?: "unavailable"}")
            appendLine("Opening reused from prepared PCM: ${s.openingCached}")
            appendLine("Last chunk RTF: ${s.rtf ?: "unavailable"}")
            appendLine("Queued source audio ms: ${s.queuedMs}")
            appendLine("Underruns: ${s.underruns}")
            appendLine("Refills: ${s.refills}")
            appendLine("Book titles, book text, pronunciation dictionaries and device identifiers are not included.")
            appendLine()
            appendLine("RTF = synthesis time / generated source audio duration; <1 is faster than real time.")
            appendLine("Queued/heard source milliseconds measure PCM frames, not wall-clock listening time.")
            appendLine("Thermal status and output device types are Android API numeric codes.")
            appendLine("Tempo, pitch ratio and synthesis rate are requested settings, not acoustic measurements.")
            appendLine()
        }
        val receipt = withContext(Dispatchers.IO) {
            val report = context + ExitDiagnostics.report(app) + "\n" + DiagnosticFormat.history(diagnostics.read() + live.orEmpty())
            DiagnosticExport(app).save(report, uri)
        }
        mutable.update { it.copy(notice = receipt) }
    }

    fun shareDiagnostics() {
        runCatching { DiagnosticExport(app).share() }
            .onFailure { error -> mutable.update { it.copy(notice = error.message ?: "Cannot share diagnostics.") } }
    }

    fun dismiss() { mutable.update { it.copy(notice = null) } }
    fun pause(interrupted: Boolean = false) {
        if (interrupted && state.value.playing) interruptedAt = SystemClock.elapsedRealtime()
        if (state.value.playing) { pauseSince = SystemClock.elapsedRealtime(); bufferSince?.let { bufferMs += pauseSince!! - it }; bufferSince = null }
        playback.pause()
        audioManager.abandonAudioFocusRequest(focus)
        mutable.update { it.copy(playing = false, status = if (it.playing) "Paused" else it.status) }
    }

    private fun stopPlayback(reason: String) {
        summary(reason)?.let(diagnostics::append)
        synthesisStart = 0L
        generation++
        playback.stop()
        pause()
    }

    private fun summary(reason: String): String? {
        if (synthesisStart == 0L) return null
        val s = state.value
        return "${java.time.Instant.now()} | ${BuildConfig.NARRATOR_LABEL} | $reason | " +
            "session ms=${SystemClock.elapsedRealtime() - synthesisStart} hardware execution=unverified " +
            "first PCM ms=${s.pcmMs} opening cached=${s.openingCached} first heard ms=${s.audioMs} max observed chunk RTF=$maximumRtf mean chunk RTF=${if (renderCount > 0) renderTotal / renderCount else 0.0} recent median chunk RTF=${renderRtfs.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }} rendered chunks=$renderCount " +
            "heard source ms=$heardMs underruns=${s.underruns} refills=${s.refills} " +
            "buffering ms=${bufferMs + (bufferSince?.let { SystemClock.elapsedRealtime() - it } ?: 0L)} paused ms=${pauseMs + (pauseSince?.let { SystemClock.elapsedRealtime() - it } ?: 0L)} thermal peak sampled=$peakThermal thermal start=$thermalStart thermal end=${thermal()} queued source ms=${s.queuedMs}$sessionNarration\n"
    }

    fun play() {
        val before = state.value
        val book = before.book ?: return
        if (before.playing || before.voiceCount <= 0) return
        beforePlay()
        if (audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            mutable.update { it.copy(notice = "Audio focus unavailable") }
            return
        }
        val elapsed = interruptedAt?.let { SystemClock.elapsedRealtime() - it } ?: 0
        interruptedAt = null
        if (elapsed >= 3000 && before.options.rewindAfter > 0 && before.hasSession) {
            stopPlayback("Resuming after interruption")
            cursor(book.jump(before.position, -before.options.rewindAfter, narrationTempo(before.speed, bookDetails(book).cadence ?: before.options.defaultCadence)))
            beforePlay()
            if (audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                mutable.update { it.copy(notice = "Audio focus unavailable") }
                return
            }
        }
        if (playback.resume()) {
            pauseSince?.let { pauseMs += SystemClock.elapsedRealtime() - it }; pauseSince = null
            mutable.update { it.copy(playing = true, status = if (it.audioMs != null) "Reading aloud" else "Starting audio…") }
            return
        }
        val end = state.value.position
        if (end.chapter == book.chapters.lastIndex && end.offset >= book.chapters.last().text.length) cursor(Position())
        val s = state.value
        val token = ++generation
        val preferences = bookDetails(book)
        val pronunciation = runCatching {
            Pronunciation.parse(s.options.pronunciation) + Pronunciation.parse(preferences.pronunciation)
        }.getOrDefault(emptyMap())
        if (!s.hasSession || (preferences.visits.firstOrNull()?.time ?: 0L) < System.currentTimeMillis() - 30 * 60_000L) {
            val visit = ListeningVisit(System.currentTimeMillis(), s.position)
            details(book, preferences.copy(visits = (listOf(visit) + preferences.visits).take(100)))
        }
        library.select(book)
        synthesisStart = SystemClock.elapsedRealtime().coerceAtLeast(1)
        maximumRtf = 0.0
        renderRtfs.clear(); renderCount = 0; renderTotal = 0.0
        bufferSince = null; bufferMs = 0; pauseSince = null; pauseMs = 0; lastEnvironmentSample = 0; peakThermal = 0
        sampleEnvironment()
        heardMs = 0
        thermalStart = thermal()
        passageStart = s.position
        mutable.update { it.copy(playing = true, hasSession = true, status = "Generating first passage…",
            pcmMs = null, audioMs = null, openingCached = false, rtf = null, underruns = 0, queuedMs = 0, refills = 0) }
        val cadence = preferences.cadence ?: s.options.defaultCadence
        val paragraphPause = if (cadence == Cadence.BASELINE) 0 else preferences.paragraphPauseMs ?: cadence.paragraphMs
        val chapterPause = if (cadence == Cadence.BASELINE) 0 else preferences.chapterPauseMs ?: cadence.chapterMs
        sessionNarration = " voice ID=${Voices.id(s.voice)} requested speed=${s.speed} cadence=${cadence.name}" +
            " effective tempo=${narrationTempo(s.speed, cadence)} synthesis rate=1.0 pitch ratio=1.0" +
            " paragraph pause ms=$paragraphPause chapter pause ms=$chapterPause"
        playback.play(book, s.position, s.voice, s.speed, cadence, pronunciation,
            paragraphPause, chapterPause
        ) { event -> main.post {
            if (closed || token != generation) return@post
            when (event) {
                is PlaybackEvent.PassageStarted -> passageStart = event.position
                is PlaybackEvent.Cursor -> cursor(event.position)
                is PlaybackEvent.FirstPcm -> mutable.update { it.copy(pcmMs = event.ms, status = if (it.playing) "Starting audio…" else it.status) }
                is PlaybackEvent.OpeningCache -> mutable.update { it.copy(openingCached = event.hit) }
                is PlaybackEvent.FirstAudio -> mutable.update { it.copy(audioMs = event.ms, status = if (it.playing) "Reading aloud" else it.status) }
                is PlaybackEvent.Render -> {
                    val rtf = event.elapsedMs.toDouble() * event.rate / (event.frames * 1000.0)
                    renderCount++; renderTotal += rtf
                    if (renderRtfs.size >= 1024) renderRtfs.removeFirst()
                    renderRtfs.addLast(rtf)
                    maximumRtf = maxOf(maximumRtf, rtf)
                }
                is PlaybackEvent.Stats -> {
                    sampleEnvironment()
                    maximumRtf = maxOf(maximumRtf, event.rtf)
                    heardMs = maxOf(heardMs, event.heardMs)
                    mutable.update { it.copy(rtf = event.rtf, underruns = event.underruns, queuedMs = event.queuedMs, refills = event.refills) }
                }
                is PlaybackEvent.Buffering -> {
                    val now = SystemClock.elapsedRealtime()
                    if (event.active && state.value.playing) bufferSince = now else {
                        bufferSince?.let { bufferMs += now - it }; bufferSince = null
                    }
                    sampleEnvironment()
                    mutable.update { it.copy(status = if (!it.playing) it.status else if (event.active) "Buffering narration…" else "Reading aloud") }
                }
                PlaybackEvent.ChapterTimerFinished -> {
                    cancelTimer()
                    stopPlayback("Chapter sleep timer")
                    mutable.update { it.copy(status = "Sleep timer ended") }
                }
                PlaybackEvent.Finished -> {
                    cancelTimer()
                    stopPlayback("End of book")
                    details(book, bookDetails(book).copy(completed = true))
                    mutable.update { it.copy(status = "End of book") }
                }
                is PlaybackEvent.Failed -> {
                    cancelTimer()
                    event.cause?.let { recordFailure("Playback failure", it) }
                    stopPlayback("Playback failure")
                    mutable.update { it.copy(status = "Playback stopped", notice = event.message) }
                }
            }
        } }
    }

    override fun close() {
        app.unregisterReceiver(noisyRoute)
        closed = true
        cancelTimer()
        stopPlayback("Service closed")
        playback.close()
        diagnostics.close()
    }
}
