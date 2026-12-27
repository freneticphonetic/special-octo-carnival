package com.alex.storyshelf.ui

import android.view.accessibility.AccessibilityManager
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.alex.storyshelf.data.BookImport
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alex.storyshelf.data.BookDetails
import com.alex.storyshelf.domain.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val touch = Modifier.heightIn(min = 48.dp)
private val heading = Modifier.semantics { heading() }
private val publicationTypes = arrayOf("application/epub+zip", "text/plain", "application/octet-stream")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(s: ReaderState, model: ReaderModel) {
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::import) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        if (it != null) model.backup(it, false)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) model.backup(it, true)
    }
    val log = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        if (it != null) model.exportDiagnostics(it)
    }
    var coverTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val cover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val book = s.books.firstOrNull { it.id == coverTarget }
        if (uri != null && book != null) model.cover(book, uri)
        coverTarget = null
    }
    var exportTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val book = s.books.firstOrNull { it.id == exportTarget }
        if (uri != null && book != null) model.exportOriginal(book, uri)
        exportTarget = null
    }
    var voiceUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var voiceName by rememberSaveable { mutableStateOf("") }
    var voiceTranscript by rememberSaveable { mutableStateOf("") }
    var voiceConsent by rememberSaveable { mutableStateOf(false) }
    val chooseVoice = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { voiceUri = it }
    var screen by rememberSaveable { mutableStateOf("shelf") }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<Book?>(null) }
    val playingBook = s.book?.takeIf { s.hasSession }
    val book = s.viewing ?: if (screen == "listen") playingBook else null
    val position = book?.let(s::positionOf) ?: Position()
    val details = book?.let { s.details[it.id] } ?: BookDetails()
    fun shelf() { model.shelf(); screen = "shelf" }
    fun open(book: Book) { model.open(book); screen = "details" }
    fun listen(book: Book) { model.open(book); screen = "listen" }
    fun seek(book: Book, p: Position) {
        if (s.viewing?.id != book.id) model.open(book)
        model.seek(p)
    }

    BackHandler(screen != "shelf") {
        if (screen == "listen" && s.viewing != null) screen = "read" else shelf()
    }

    Scaffold(topBar = {
        if (screen == "shelf") {
            TopAppBar(title = { Text("StoryShelf", heading) }, actions = {
                TextButton({ import.launch(publicationTypes) }, touch, enabled = !s.busy) { Text("Import book") }
                ToolbarMenu("Library options", listOf("Settings" to { dialog = "settings" }))
            })
        } else {
            TopAppBar(
                navigationIcon = { IconButton(::shelf) { Text("‹", Modifier.semantics { contentDescription = "Library" }, style = MaterialTheme.typography.headlineMedium) } },
                title = { Text(when (screen) { "read" -> "Reading"; "listen" -> "Listening"; else -> "Book details" }, heading) },
                actions = {
                    if (book != null && screen != "details") {
                        val opposite = if (screen == "read") "Listening player" else "Read along"
                        TextButton({ screen = if (screen == "read") "listen" else "read" }, touch) { Text(if (screen == "read") "Listen" else "Read") }
                        ToolbarMenu("Book options", listOf(
                            "Contents" to { dialog = "contents" },
                            "Find in book" to { dialog = "book-search" },
                            "Bookmarks and listening history" to { dialog = "bookmarks" },
                            opposite to { screen = if (screen == "read") "listen" else "read" },
                            "Book settings" to { dialog = "book-settings" },
                            "Global settings" to { dialog = "settings" }
                        ))
                    } else if (book != null) {
                        ToolbarMenu("Book options", listOf("Book settings" to { dialog = "book-settings" }, "Global settings" to { dialog = "settings" }))
                    }
                }
            )
        }
    }, bottomBar = {
        if (playingBook != null && screen != "listen") {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).clickable(onClickLabel = "Listening player") { listen(playingBook) }.heightIn(min = 48.dp),
                        verticalArrangement = Arrangement.Center) {
                        Text(playingBook.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(if (s.voiceCount == 0) s.status else "Listening player", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    FilledTonalButton(model::toggle, enabled = s.voiceCount > 0) { Text(if (s.playing) "Pause" else "Resume") }
                }
            }
        }
    }) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        when {
            screen == "shelf" || book == null -> Shelf(s, content, ::open)
            screen == "details" -> BookDetailsScreen(book, details, content,
                read = { screen = "read" }, listen = { screen = "listen" },
                cover = { coverTarget = book.id; cover.launch(arrayOf("image/*", "application/epub+zip")) },
                edit = { dialog = "metadata" },
                export = if (book.publication == null) null else { {
                    exportTarget = book.id
                    export.launch(book.title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").take(100).trim()
                        .ifBlank { "publication" } + "." + book.publication.substringAfterLast('.'))
                } },
                remove = { remove = book })
            screen == "read" -> Reading(book, position, s, content, { model.seek(it) })
            else -> Listening(book, position, s, content,
                play = { model.play(book) },
                jump = model::jump, repeat = model::repeat,
                chapter = { seek(book, Position(it)) }, timer = { dialog = "sleep" },
                settings = { dialog = "book-settings" }, bookmarks = { dialog = "bookmarks" }, retry = model::warm)
        }
    }

    if (s.notice != null) DialogPanel("StoryShelf", model::dismiss) { Text(s.notice) }
    remove?.let { target ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remove ${target.title}?") },
            text = { Text("The library copy, saved positions, and bookmarks for this book will be deleted.") },
            confirmButton = { TextButton({ model.remove(target); remove = null; shelf() }, touch) { Text("Remove") } },
            dismissButton = { TextButton({ remove = null }, touch) { Text("Cancel") } })
    }
    val close = { dialog = null }
    when (dialog) {
        "settings" -> SettingsSheet("Settings", close) {
            SectionHeading("Reading and listening defaults")
            ReadingControls(s.options, s.font, model::options, model::font)
            HorizontalDivider()
            SectionHeading("Narration defaults")
            Choice("Narrator", Voices.label(s.options.defaultVoice), Voices.available, Voices::label) {
                model.options(s.options.copy(defaultVoice = it))
            }
            Action("Create custom voice") { voiceUri = null; voiceName = ""; voiceTranscript = ""; voiceConsent = false; dialog = "custom-voice" }
            LabeledSlider("Playback speed", s.options.defaultSpeed, 0.7f..1.5f, 7,
                { model.options(s.options.copy(defaultSpeed = it)) }, defer = true)
            Choice("Cadence", s.options.defaultCadence.label, Cadence.entries, Cadence::label) {
                model.options(s.options.copy(defaultCadence = it))
            }
            Text("Defaults apply to books without their own overrides. Speed and cadence preserve the narrator's natural pitch.", style = MaterialTheme.typography.bodySmall)
            Choice("Rewind after interruptions", rewindLabel(s.options.rewindAfter), listOf(0, 5, 10, 15, 30, 60), ::rewindLabel) {
                model.options(s.options.copy(rewindAfter = it))
            }
            Action("Global pronunciation") { dialog = "global-pronunciation" }
            HorizontalDivider()
            SectionHeading("Library and support")
            Action("Create offline backup", enabled = !s.busy) { backup.launch("StoryShelf-backup.zip") }
            Action("Restore offline backup", enabled = !s.busy) { dialog = "restore" }
            Action("Advanced diagnostics") { dialog = "diagnostics" }
            Action("Open-source licenses") { dialog = "licenses" }
        }
        "custom-voice" -> SettingsSheet("Create a custom voice", close) {
            Text("Choose a clear 2–30 second PCM WAV recording and enter the exact words spoken. Everything stays on this device.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = voiceConsent, onCheckedChange = { voiceConsent = it })
                Text("I own this voice sample or have permission from its owner to create a synthetic voice.")
            }
            OutlinedTextField(voiceName, { voiceName = it }, label = { Text("Voice name") }, singleLine = true)
            OutlinedTextField(voiceTranscript, { voiceTranscript = it }, label = { Text("Exact transcript") }, minLines = 3)
            Action(if (voiceUri == null) "Choose WAV sample" else "Replace selected WAV", enabled = voiceConsent) { chooseVoice.launch(arrayOf("audio/wav", "audio/x-wav", "application/octet-stream")) }
            Button(onClick = {
                voiceUri?.let { model.importVoice(it, voiceName, voiceTranscript, voiceConsent) }; close()
            }, enabled = voiceConsent && voiceUri != null && voiceName.isNotBlank() && voiceTranscript.isNotBlank() && !s.busy) { Text("Create voice") }
        }
        "restore" -> DialogPanel("Restore backup", close) {
            Text("Restore imports books that are missing from this device and fills in preferences you have yet to set. Existing books and their progress take precedence.")
            Action("Choose backup ZIP", enabled = !s.busy) { close(); restore.launch(arrayOf("application/zip", "application/octet-stream")) }
        }
        "book-settings" -> if (book != null) SettingsSheet("Book settings", close) {
            Text(book.title, style = MaterialTheme.typography.titleMedium)
            SectionHeading("Reading")
            Text("Changes here apply only to this book. Reset a section to inherit the global defaults.", style = MaterialTheme.typography.bodySmall)
            val local = readingOptions(s.options, details)
            Choice("Typeface", local.typeface.label, listOf(null) + ReadingTypeface.entries, { it?.label ?: "Use global default" }) {
                model.details(book, details.copy(readingTypeface = it?.name))
            }
            LabeledSlider("Text size in sp", details.readingFont ?: s.font, 16f..36f, 9,
                { model.details(book, details.copy(readingFont = it)) }, defer = true)
            LabeledSlider("Line spacing", local.lineSpacing, 1.2f..2f, 7,
                { model.details(book, details.copy(readingSpacing = it)) }, defer = true)
            LabeledSlider("Side margins in dp", local.margin, 12f..40f, 6,
                { model.details(book, details.copy(readingMargin = it)) }, defer = true)
            Choice("Follow narration", if (local.highlight) "On" else "Off", listOf(null, true, false),
                { when(it) { true -> "On"; false -> "Off"; null -> "Use global default" } }) {
                model.details(book, details.copy(readingHighlight = it))
            }
            Action("Reset reading to global defaults") { model.resetBookReading(book) }
            HorizontalDivider()
            SectionHeading("Listening")
            val currentVoice = details.voice ?: s.options.defaultVoice
            val cadence = details.cadence ?: s.options.defaultCadence
            Choice("Narrator", Voices.label(currentVoice), listOf(null) + Voices.available, { it?.let(Voices::label) ?: "Use global default" }) {
                model.bookNarration(book, details.copy(voice = it))
            }
            LabeledSlider("Playback speed", details.speed ?: s.options.defaultSpeed, 0.7f..1.5f, 7,
                { model.bookNarration(book, details.copy(speed = it)) }, defer = true)
            Choice("Cadence", cadence.label, listOf(null) + Cadence.entries, { it?.label ?: "Use global default" }) {
                model.bookNarration(book, details.copy(cadence = it))
            }
            Text("Effective tempo: ${"%.2f".format(narrationTempo(details.speed ?: s.options.defaultSpeed, cadence))}× · Original pitch", style = MaterialTheme.typography.bodySmall)
            if (cadence != Cadence.BASELINE) {
                Choice("Paragraph pause", pauseLabel(details.paragraphPauseMs),
                    listOf(null, 0, 100, 200, 350, 500, 800), ::pauseLabel) {
                    model.bookNarration(book, details.copy(paragraphPauseMs = it))
                }
                Choice("Chapter pause", pauseLabel(details.chapterPauseMs),
                    listOf(null, 0, 250, 500, 750, 1000, 1500), ::pauseLabel) {
                    model.bookNarration(book, details.copy(chapterPauseMs = it))
                }
            }
            Action("Book pronunciation") { dialog = "book-pronunciation" }
            Action("Reset voice, speed, cadence and pauses") { model.resetBookNarration(book) }
        }
        "global-pronunciation", "book-pronunciation" -> {
            val global = dialog == "global-pronunciation"
            EditPronunciation(if (global) s.options.pronunciation else details.pronunciation, close) { text ->
                if (global) model.options(s.options.copy(pronunciation = text))
                else if (book != null) model.bookNarration(book, details.copy(pronunciation = text))
                close()
            }
        }
        "sleep" -> if (book != null) SleepDialog(s.sleep, close,
            select = { minutes, end, fade, bookmark ->
                if (s.book?.id != book.id) model.activate(book)
                model.sleep(minutes, end, fade, bookmark)
                close()
            })
        "bookmarks" -> if (book != null) DialogPanel("Bookmarks and listening history", close) {
            var name by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(name, { name = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Bookmark name") }, singleLine = true)
            Action("Save bookmark", enabled = name.isNotBlank()) { model.bookmark(book, name); name = "" }
            if (details.bookmarks.isEmpty()) Text("No saved bookmarks.")
            details.bookmarks.forEach { mark ->
                Action(mark.name) { seek(book, mark.position); close() }
                Action("Delete bookmark ${mark.name}") { model.deleteBookmark(book, mark.id) }
            }
            HorizontalDivider()
            Text("Listening history", heading, style = MaterialTheme.typography.titleMedium)
            if (details.visits.isEmpty()) Text("No listening sessions yet.")
            details.visits.forEach { visit ->
                val chapter = book.chapters[book.clamp(visit.position).chapter].title
                Action("${DateFormat.getDateTimeInstance().format(Date(visit.time))} · $chapter") { seek(book, visit.position); close() }
            }
        }
        "book-search" -> if (book != null) BookSearch(book, close) { seek(book, it); close() }
        "contents" -> if (book != null) {
            AlertDialog(onDismissRequest = close, title = { Text("Contents") }, text = {
                LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    val entries = book.contents.ifEmpty {
                        book.chapters.mapIndexed { index, chapter -> ContentsEntry(chapter.title, Position(index)) }
                    }
                    items(entries) { entry ->
                        SectionLink(entry) { seek(book, it); close() }
                    }
                    if (book.landmarks.isNotEmpty()) {
                        item { Text("Landmarks", heading, style = MaterialTheme.typography.titleMedium) }
                        items(book.landmarks) { entry ->
                            SectionLink(entry) { seek(book, it); close() }
                        }
                    }
                }
            }, confirmButton = { TextButton(close, touch) { Text("Close") } })
        }
        "metadata" -> if (book != null) {
            DialogPanel("Edit book details", close) {
                var title by rememberSaveable(book.id) { mutableStateOf(book.title) }
                var author by rememberSaveable(book.id) { mutableStateOf(book.author) }
                var collection by rememberSaveable(book.id) { mutableStateOf(details.collection) }
                var complete by rememberSaveable(book.id) { mutableStateOf(details.completed) }
                OutlinedTextField(title, { title = it.take(300) }, label = { Text("Title") })
                OutlinedTextField(author, { author = it.take(300) }, label = { Text("Author") })
                OutlinedTextField(collection, { collection = it.take(100) }, label = { Text("Collection") })
                Toggle("Completed", complete) { complete = it }
                Action("Save changes", enabled = !s.busy && title.isNotBlank()) {
                    model.metadata(book, title, author)
                    model.details(book, details.copy(collection = collection.trim(), completed = complete))
                    close()
                }
            }
        }
        "diagnostics" -> DialogPanel("Advanced diagnostics", close) {
            Text(com.alex.storyshelf.BuildConfig.NARRATOR_LABEL)
            Text("Hardware execution unverified")
            Text("Status: ${s.status}")
            Text("Available voices: ${s.voiceCount}")
            Text("Prepared opening used: ${if (s.openingCached) "Yes" else "No"}")
            if (s.voiceCount == 0) Action("Retry narrator initialization") { model.warm() }
            Text("First PCM: ${s.pcmMs?.let { "$it ms" } ?: "Unavailable"}")
            Text("First heard audio: ${s.audioMs?.let { "$it ms" } ?: "Unavailable"}")
            Text("Last chunk ready RTF: ${s.rtf?.let { "%.2f".format(it) } ?: "Unavailable"}")
            Text("Ready audio: ${s.queuedMs} ms")
            Text("Underruns: ${s.underruns} · Refills: ${s.refills}")
            Action("Export diagnostic log", enabled = !s.busy) {
                if (android.os.Build.VERSION.SDK_INT >= 29) model.saveDiagnostics()
                else log.launch(DiagnosticFormat.filename())
            }
            Action("Share latest diagnostic log", enabled = !s.busy) { model.shareDiagnostics() }
        }
        "licenses" -> {
            val context = LocalContext.current
            val text by produceState("Loading notices…") {
                value = withContext(Dispatchers.IO) {
                    runCatching { context.assets.open("notices/THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() } }
                        .getOrDefault("Notices could not be read.")
                }
            }
            DialogPanel("Open-source licenses", close) { Text(text) }
        }
    }
}

@Composable
private fun Shelf(s: ReaderState, modifier: Modifier, open: (Book) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var sorted by rememberSaveable { mutableStateOf("Title") }
    var filter by rememberSaveable { mutableStateOf("All books") }
    var collection by rememberSaveable { mutableStateOf("") }
    val available = remember(s.details) { s.details.values.map { it.collection }.filter { it.isNotBlank() }.distinct().sorted() }
    val books = remember(s.books, s.details, query, sorted, filter, collection) {
        val visible = s.books.filter { book ->
            val details = s.details[book.id] ?: BookDetails()
            (book.title.contains(query.trim(), true) || book.author.contains(query.trim(), true) ||
                details.collection.contains(query.trim(), true)) &&
                (collection.isEmpty() || collection !in available || details.collection == collection) &&
                when (filter) {
                    "Completed" -> details.completed
                    "In progress" -> details.opened > 0 && !details.completed
                    "Unread" -> details.opened == 0L
                    else -> true
                }
        }
        when (sorted) {
            "Recently opened" -> visible.sortedByDescending { s.details[it.id]?.opened ?: 0 }
            "Author" -> visible.sortedBy { it.author.lowercase() }
            else -> visible.sortedBy { it.title.lowercase() }
        }
    }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search library") }, singleLine = true, shape = RoundedCornerShape(28.dp))
            Choice("Sort", sorted, listOf("Title", "Author", "Recently opened"), { it }) { sorted = it }
            Choice("Reading status", filter, listOf("All books", "Unread", "In progress", "Completed"), { it }) { filter = it }
            if (available.isNotEmpty()) Choice("Collection", collection.ifBlank { "All collections" }, listOf("") + available,
                { it.ifBlank { "All collections" } }) { collection = it }
            if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Library operation in progress" })
            if (!s.busy && books.isEmpty()) Text(if (s.books.isEmpty()) "Import an EPUB or TXT to begin." else "No matching books.")
        }
        items(books, key = Book::id) { book ->
            Card({ open(book) }, modifier = Modifier.fillMaxWidth(), enabled = !s.busy, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BookCover(book, Modifier.size(56.dp, 78.dp).clearAndSetSemantics {}, thumbnail = true)
                    Column(Modifier.weight(1f)) {
                        Text(book.title, style = MaterialTheme.typography.titleMedium)
                        if (book.author.isNotBlank()) Text(book.author, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        val details = s.details[book.id]
                        if (details?.completed == true) Text("Completed", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        if (!details?.collection.isNullOrBlank()) Text(details!!.collection)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookDetailsScreen(
    book: Book, details: BookDetails, modifier: Modifier, read: () -> Unit, listen: () -> Unit,
    cover: () -> Unit, edit: () -> Unit, export: (() -> Unit)?, remove: () -> Unit
) {
    ScrollPanel(modifier) {
        BookCover(book, Modifier.fillMaxWidth().height(220.dp).clearAndSetSemantics {})
        Text(book.title, heading, style = MaterialTheme.typography.headlineSmall)
        if (book.author.isNotBlank()) Text(book.author)
        if (details.collection.isNotBlank()) Text(details.collection)
        Button(read, touch.fillMaxWidth()) { Text("Read") }
        FilledTonalButton(listen, touch.fillMaxWidth()) { Text("Listen") }
        Action("Edit book details", onClick = edit)
        Action("Choose cover", onClick = cover)
        if (export != null) Action("Export original publication", onClick = export)
        Action("Remove from library", onClick = remove)
    }
}

@Composable
private fun Reading(
    book: Book, position: Position, s: ReaderState, modifier: Modifier, seek: (Position) -> Unit
) {
    val details = s.details[book.id] ?: BookDetails()
    val options = readingOptions(s.options, details)
    val font = details.readingFont ?: s.font
    val chapter = book.chapters[position.chapter]
    val passages = remember(book.id, chapter) { paragraphs(chapter.text) }
    val figures = remember(chapter, passages) {
        chapter.figures.groupBy { figure ->
            val found = passages.binarySearchBy(figure.offset) { it.start }
            if (found >= 0) found else -found - 1
        }
    }
    val styles = remember(chapter, passages) {
        val grouped = mutableMapOf<Int, MutableList<TextStyleRange>>()
        chapter.styles.forEach { range ->
            val found = passages.binarySearchBy(range.from) { it.start }
            var index = if (found >= 0) found else (-found - 2).coerceAtLeast(0)
            while (index < passages.size && passages[index].start < range.to) {
                if (passages[index].end > range.from) grouped.getOrPut(index) { mutableListOf() }.add(range)
                index++
            }
        }
        grouped
    }
    val current = passages.indexOfLast { it.start <= position.offset }.coerceAtLeast(0)
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    val running = s.playing && s.book?.id == book.id
    key(book.id, position.chapter) {
        val list = rememberLazyListState(initialFirstVisibleItemIndex = if (current == 0) 0 else current + 1)
        LaunchedEffect(current) {
            if (passages.isNotEmpty() && (!running || options.highlight && manager?.isTouchExplorationEnabled != true) &&
                list.layoutInfo.visibleItemsInfo.none { it.index == current + 1 }) {
                list.scrollToItem(if (current == 0) 0 else current + 1)
            }
        }
        val latestIndex by rememberUpdatedState(current)
        val listening by rememberUpdatedState(running)
        val updateReadingPosition by rememberUpdatedState(seek)
        LaunchedEffect(list, passages) {
            var scrolling = false
            snapshotFlow { list.isScrollInProgress to list.firstVisibleItemIndex }.collect { (inProgress, firstVisible) ->
                if (!inProgress && scrolling && !listening) {
                    val index = (firstVisible - 1).coerceAtLeast(0)
                    if (index != latestIndex) passages.getOrNull(index)?.let {
                        updateReadingPosition(Position(position.chapter, it.start))
                    }
                }
                scrolling = inProgress
            }
        }
        LazyColumn(state = list, modifier = modifier, contentPadding = PaddingValues(horizontal = options.margin.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(chapter.title, heading, style = MaterialTheme.typography.headlineSmall)
            }
            itemsIndexed(passages, key = { _, passage -> passage.start }) { index, passage ->
                figures[index].orEmpty().forEach { PublicationImage(book, it) }
                val highlight = options.highlight && index == current
                val palette = MaterialTheme.colorScheme
                val typeface = when (options.typeface) {
                    ReadingTypeface.SERIF -> FontFamily.Serif
                    ReadingTypeface.SANS -> FontFamily.SansSerif
                    ReadingTypeface.MONO -> FontFamily.Monospace
                }
                val formatting = styles[index].orEmpty()
                val content = remember(passage, formatting) {
                    buildAnnotatedString {
                        append(passage.text)
                        formatting.forEach { span ->
                            val from = maxOf(span.from, passage.start) - passage.start
                            val to = minOf(span.to, passage.end) - passage.start
                            val style = when (span.kind) {
                                StyleKind.HEADING, StyleKind.STRONG -> SpanStyle(fontWeight = FontWeight.Bold)
                                StyleKind.EMPHASIS, StyleKind.NOTE -> SpanStyle(fontStyle = FontStyle.Italic)
                            }
                            if (to > from) addStyle(style, from, to)
                        }
                    }
                }
                val semantic = if (formatting.any { it.kind == StyleKind.HEADING }) heading else Modifier
                Text(content, touch.then(semantic).fillMaxWidth().background(if (highlight) palette.secondaryContainer else palette.surface)
                    .clickable(onClickLabel = "Set reading position") { seek(Position(position.chapter, passage.start)) }
                    .padding(vertical = 8.dp), fontFamily = typeface, fontSize = font.sp,
                    lineHeight = (font * options.lineSpacing).sp,
                    color = if (highlight) palette.onSecondaryContainer else palette.onSurface)
            }
            figures[passages.size].orEmpty().let { trailing ->
                if (trailing.isNotEmpty()) item { trailing.forEach { PublicationImage(book, it) } }
            }
        }
    }
}

@Composable
private fun PublicationImage(book: Book, figure: Figure) {
    val bitmap by produceState<ImageBitmap?>(null, book.publication, figure.href) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val path = book.publication ?: return@withContext null
                val bytes = BookImport.image(File(path), figure.href) ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
                BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
                )?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image, figure.alternative.ifBlank { null },
        Modifier.fillMaxWidth().heightIn(max = 450.dp), contentScale = ContentScale.Fit)
    else if (figure.alternative.isNotBlank()) Text(figure.alternative)
}

@Composable
private fun SectionLink(entry: ContentsEntry, seek: (Position) -> Unit) {
    TextButton({ seek(entry.position) }, touch.fillMaxWidth().padding(start = (entry.depth.coerceAtMost(6) * 12).dp)) {
        Text(entry.title, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BookSearch(book: Book, close: () -> Unit, seek: (Position) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val matches by produceState<List<Pair<Position, String>>?>(null, book.id, query) {
        value = null
        val needle = query.trim()
        value = if (needle.isBlank()) emptyList() else withContext(Dispatchers.Default) {
            buildList {
                book.chapters.forEachIndexed { index, chapter ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    var from = 0
                    while (size < 100) {
                        val offset = chapter.text.indexOf(needle, from, ignoreCase = true)
                        if (offset < 0) break
                        val snippet = chapter.text.substring((offset - 25).coerceAtLeast(0),
                            (offset + needle.length + 45).coerceAtMost(chapter.text.length)).replace('\n', ' ').trim()
                        add(Position(index, offset) to "${chapter.title} · $snippet")
                        from = offset + needle.length
                    }
                }
            }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text("Find in book", heading) }, text = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it.take(160) }, label = { Text("Search text") }, singleLine = true)
            val results = matches
            if (query.isNotBlank() && results == null) Text("Searching…")
            else if (query.isNotBlank() && results?.isEmpty() == true) Text("No matches.")
            else if (results != null) LazyColumn(Modifier.heightIn(max = 300.dp)) {
                items(results) { (position, snippet) -> Action(snippet) { seek(position) } }
            }
        }
    }, confirmButton = { TextButton(close, touch) { Text("Close") } })
}

@Composable
private fun Listening(
    book: Book, position: Position, s: ReaderState, modifier: Modifier,
    play: () -> Unit, jump: (Int) -> Unit, repeat: (Boolean) -> Unit, chapter: (Int) -> Unit,
    timer: () -> Unit, settings: () -> Unit, bookmarks: () -> Unit, retry: () -> Unit
) {
    val active = s.book?.id == book.id
    val current = book.chapters[position.chapter]
    val details = s.details[book.id] ?: BookDetails()
    val rate = narrationTempo(details.speed ?: s.options.defaultSpeed, details.cadence ?: s.options.defaultCadence)
    val seconds = remember(book, position, rate) { book.estimatedSeconds(position, rate) }
    val remaining = if (seconds >= 3600) "${seconds / 3600} h ${seconds / 60 % 60} min" else "${(seconds + 59) / 60} min"
    ScrollPanel(modifier, centered = true) {
        BookCover(book, Modifier.fillMaxWidth().height(210.dp).clearAndSetSemantics {})
        Text(book.title, heading, style = MaterialTheme.typography.headlineSmall)
        if (book.author.isNotBlank()) Text(book.author)
        Text(current.title, heading, style = MaterialTheme.typography.titleMedium)
        Text("Chapter ${position.chapter + 1} of ${book.chapters.size} · About $remaining remaining")
        val progress = position.offset.toFloat() / current.text.length.coerceAtLeast(1)
        LinearProgressIndicator({ progress.coerceIn(0f, 1f) },
            Modifier.fillMaxWidth().semantics { contentDescription = "Chapter progress" })
        if (active) Text(s.status, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        val complete = position.chapter == book.chapters.lastIndex && position.offset >= current.text.length
        Button(play, touch.fillMaxWidth(), enabled = s.voiceCount > 0) {
            Text(when {
                active && s.playing -> "Pause"
                complete -> "Play from start"
                else -> "Play narration"
            })
        }
        if (s.voiceCount == 0 && s.status == "Voice unavailable") Action("Retry offline voice", onClick = retry)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ jump(-15) }, touch.weight(1f), enabled = active) { Text("Back about 15 s") }
            OutlinedButton({ jump(30) }, touch.weight(1f), enabled = active) { Text("Ahead about 30 s") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ chapter(position.chapter - 1) }, touch.weight(1f), enabled = position.chapter > 0) { Text("Previous chapter") }
            TextButton({ chapter(position.chapter + 1) }, touch.weight(1f), enabled = position.chapter < book.chapters.lastIndex) { Text("Next chapter") }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(12.dp)) {
                SectionHeading("Playback options")
                Action(if (active && s.sleep != null) "Sleep timer · ${s.sleep}" else "Sleep timer", enabled = active, onClick = timer)
                Action("Repeat sentence from its start", enabled = active) { repeat(true) }
                Action("Repeat generated passage", enabled = active) { repeat(false) }
                HorizontalDivider()
                Action("Bookmarks and listening history", onClick = bookmarks)
                Action("Book settings", onClick = settings)
            }
        }
    }
}

private fun readingOptions(global: ReaderOptions, details: BookDetails): ReaderOptions = global.copy(
    typeface = ReadingTypeface.entries.firstOrNull { it.name == details.readingTypeface } ?: global.typeface,
    lineSpacing = details.readingSpacing ?: global.lineSpacing,
    margin = details.readingMargin ?: global.margin,
    highlight = details.readingHighlight ?: global.highlight
)

@Composable
private fun ToolbarMenu(description: String, entries: List<Pair<String, () -> Unit>>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton({ expanded = true }, modifier = Modifier.semantics { contentDescription = description }) {
            Text("⋮", style = MaterialTheme.typography.headlineSmall)
        }
        DropdownMenu(expanded, { expanded = false }) {
            entries.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; action() }, modifier = touch)
            }
        }
    }
}

@Composable
private fun SectionHeading(label: String) {
    Text(label, heading.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, heading.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(close) { Text("Done") }
        }
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun ReadingControls(options: ReaderOptions, font: Float, update: (ReaderOptions) -> Unit, setFont: (Float) -> Unit) {
    Choice("Theme", options.theme.label, ReadingTheme.entries, ReadingTheme::label) { update(options.copy(theme = it)) }
    Choice("Typeface", options.typeface.label, ReadingTypeface.entries, ReadingTypeface::label) { update(options.copy(typeface = it)) }
    LabeledSlider("Text size in sp", font, 16f..36f, 9, setFont)
    LabeledSlider("Line spacing", options.lineSpacing, 1.2f..2f, 7, { update(options.copy(lineSpacing = it)) }, defer = true)
    LabeledSlider("Side margins in dp", options.margin, 12f..40f, 6, { update(options.copy(margin = it)) }, defer = true)
    Toggle("Highlight and follow narration", options.highlight) { update(options.copy(highlight = it)) }
}

@Composable
private fun ScrollPanel(modifier: Modifier, centered: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun DialogPanel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title, heading) }, text = {
        Column(Modifier.fillMaxWidth().heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }, confirmButton = { TextButton(close, touch) { Text("Close") } })
}

@Composable
private fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick, touch.fillMaxWidth(), enabled = enabled, shape = RoundedCornerShape(12.dp)) { Text(label, Modifier.fillMaxWidth()) }
}

@Composable
private fun <T> Choice(title: String, selected: String, values: List<T>, label: (T) -> String, choose: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { expanded = true }, modifier = touch.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(selected, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("⌄", Modifier.padding(start = 12.dp).clearAndSetSemantics {}, color = MaterialTheme.colorScheme.primary)
            }
        }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            values.forEach { value ->
                DropdownMenuItem({ Text(label(value)) }, { choose(value); expanded = false }, modifier = touch)
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, change: (Float) -> Unit,
    defer: Boolean = false
) {
    var draft by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Text("$label · ${"%.2f".format(draft)}")
    Slider(draft, { new ->
        draft = new
        if (!defer) change(new)
    }, touch.fillMaxWidth().semantics { contentDescription = label },
        onValueChangeFinished = if (defer) { { change(draft) } } else null, valueRange = range, steps = steps)
}

@Composable
private fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(value, change, touch.semantics { contentDescription = label })
    }
}

@Composable
private fun SleepDialog(active: String?, close: () -> Unit, select: (Int?, Boolean, Boolean, Boolean) -> Unit) {
    var fade by rememberSaveable { mutableStateOf(false) }
    var bookmark by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf("") }
    DialogPanel("Sleep timer", close) {
        if (active != null) Action("Cancel active timer · $active") { select(null, false, false, false) }
        Toggle("Fade out during the last five seconds of a timed session", fade) { fade = it }
        Toggle("Bookmark timer start", bookmark) { bookmark = it }
        listOf(15, 30, 45, 60).forEach { minutes ->
            Action("$minutes minutes") { select(minutes, false, fade, bookmark) }
        }
        Action("Stop at end of chapter") { select(null, true, false, bookmark) }
        OutlinedTextField(custom, { custom = it.filter(Char::isDigit).take(3) }, label = { Text("Custom duration in minutes") },
            singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
        val minutes = custom.toIntOrNull()
        Action("Start custom timer", enabled = minutes != null && minutes in 1..720) { select(minutes, false, fade, bookmark) }
    }
}

@Composable
private fun EditPronunciation(initial: String, close: () -> Unit, save: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    DialogPanel("Pronunciation dictionary", close) {
        Text("Enter one replacement per line, such as Saoirse = Seer-sha. Replacements affect future synthesis while the book text stays intact.")
        OutlinedTextField(text, { text = it.take(40_000); error = null }, Modifier.fillMaxWidth(),
            label = { Text("Spoken replacements") }, minLines = 4, maxLines = 8, isError = error != null)
        error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        Action("Save dictionary") {
            runCatching { Pronunciation.parse(text) }.fold(
                onSuccess = { save(text) }, onFailure = { error = it.message }
            )
        }
    }
}

private fun rewindLabel(value: Int) = if (value == 0) "Off" else "About $value seconds"

private fun pauseLabel(value: Int?) = value?.let { "$it ms" } ?: "Preset default"
