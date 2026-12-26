package com.alex.storyshelf.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alex.storyshelf.domain.*
import com.alex.storyshelf.data.BookDetails
import com.alex.storyshelf.playback.NarrationService
import com.alex.storyshelf.playback.ReaderController
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ReadingTheme(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark"), CONTRAST("High contrast"), QUIET("Low stimulation")
}

enum class ReadingTypeface(val label: String) { SERIF("Serif"), SANS("Sans serif"), MONO("Monospace") }

data class ReaderOptions(
    val theme: ReadingTheme = ReadingTheme.SYSTEM,
    val typeface: ReadingTypeface = ReadingTypeface.SERIF,
    val lineSpacing: Float = 1.55f,
    val margin: Float = 22f,
    val highlight: Boolean = true,
    val rewindAfter: Int = 0,
    val pronunciation: String = "",
    val defaultVoice: Int = 0,
    val defaultSpeed: Float = 1f,
    val defaultCadence: Cadence = Cadence.BASELINE
)

data class ReaderState(
    val books: List<Book> = emptyList(), val book: Book? = null, val position: Position = Position(),
    val busy: Boolean = true, val playing: Boolean = false, val status: String = "Preparing offline voice…",
    val voiceCount: Int = 0, val voice: Int = 0, val speed: Float = 1f, val font: Float = 20f,
    val notice: String? = null, val pcmMs: Long? = null, val audioMs: Long? = null,
    val openingCached: Boolean = false,
    val rtf: Double? = null, val underruns: Int = 0, val queuedMs: Int = 0, val refills: Int = 0,
    val viewing: Book? = null, val viewingPosition: Position = Position(), val hasSession: Boolean = false,
    val options: ReaderOptions = ReaderOptions(), val details: Map<String, BookDetails> = emptyMap(),
    val sleep: String? = null
) {
    fun positionOf(book: Book): Position = if (this.book?.id == book.id) position else viewingPosition
}

/** UI binding only: the service owns the model and audio workers. */
class ReaderModel(private val app: Application) : AndroidViewModel(app) {
    private val mutable = MutableStateFlow(ReaderState())
    val state = mutable.asStateFlow()
    private var controller: ReaderController? = null
    private var observer: Job? = null
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val owner = (binder as NarrationService.LocalBinder).service.controller
            controller = owner
            mutable.value = owner.state.value
            observer?.cancel()
            observer = viewModelScope.launch { owner.state.collect { mutable.value = it } }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            controller = null; observer?.cancel()
            mutable.value = mutable.value.copy(playing = false, voiceCount = 0, status = "Connecting to narrator…")
        }
    }
    init {
        bound = app.bindService(Intent(app, NarrationService::class.java), connection, Context.BIND_AUTO_CREATE)
    }
    fun importVoice(uri: Uri, name: String, transcript: String, consent: Boolean) { controller?.importVoice(uri, name, transcript, consent) }
    fun warm() { controller?.warm() }
    fun import(uri: Uri) { controller?.import(uri) }
    fun cover(book: Book, uri: Uri) { controller?.cover(book, uri) }
    fun open(book: Book) { controller?.open(book) }
    fun shelf() { controller?.shelf() }
    fun remove(book: Book) { controller?.remove(book) }
    fun seek(p: Position) { controller?.seekViewed(p) }
    fun activate(book: Book) { controller?.activate(book) }
    fun jump(seconds: Int) { controller?.jump(seconds) }
    fun repeat(sentence: Boolean) { controller?.repeat(sentence) }
    fun sleep(minutes: Int?, endChapter: Boolean, fade: Boolean, bookmark: Boolean) {
        controller?.sleep(minutes, endChapter, fade, bookmark)
    }
    fun bookmark(book: Book, name: String) { controller?.bookmark(book, name) }
    fun deleteBookmark(book: Book, id: String) { controller?.deleteBookmark(book, id) }
    fun details(book: Book, details: BookDetails) { controller?.details(book, details) }
    fun resetBookReading(book: Book) { controller?.resetBookReading(book) }
    fun resetBookNarration(book: Book) { controller?.resetBookNarration(book) }
    fun pauses(book: Book, paragraphMs: Int?, chapterMs: Int?) { controller?.pauses(book, paragraphMs, chapterMs) }
    fun cadence(book: Book, cadence: Cadence?) { controller?.cadence(book, cadence) }
    fun bookNarration(book: Book, details: BookDetails) { controller?.bookNarration(book, details) }
    fun metadata(book: Book, title: String, author: String) { controller?.metadata(book, title, author) }
    fun options(options: ReaderOptions) { controller?.options(options) }
    fun backup(uri: Uri, restore: Boolean) { controller?.backup(uri, restore) }
    fun exportDiagnostics(uri: Uri) { controller?.exportDiagnostics(uri) }
    fun saveDiagnostics() { controller?.exportDiagnostics() }
    fun shareDiagnostics() { controller?.shareDiagnostics() }
    fun exportOriginal(book: Book, uri: Uri) { controller?.exportOriginal(book, uri) }
    fun chapter(index: Int) { controller?.seekViewed(Position(index, 0)) }
    fun voice(value: Int) { controller?.voice(value) }
    fun speed(value: Float) { controller?.speed(value) }
    fun font(value: Float) { controller?.font(value) }
    fun dismiss() { controller?.dismiss() }
    fun pause() { controller?.pause() }
    fun play() { NarrationService.command(app, NarrationService.PLAY) }
    fun play(book: Book) {
        if (state.value.book?.id == book.id && state.value.playing) pause()
        else { activate(book); play() }
    }
    fun toggle() { if (state.value.playing) pause() else play() }
    override fun onCleared() {
        observer?.cancel()
        if (bound) app.unbindService(connection)
        controller = null
        super.onCleared()
    }
}
