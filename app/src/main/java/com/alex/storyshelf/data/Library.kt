package com.alex.storyshelf.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.alex.storyshelf.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.security.MessageDigest
import android.util.AtomicFile

class Library(private val context: Context) {
    internal val dir = File(context.filesDir, "books").apply { mkdirs() }
    internal val prefs = context.getSharedPreferences("shelf", Context.MODE_PRIVATE)
    internal fun file(id: String) = File(dir, "$id.json")
    var damagedEntries = 0
        private set

    private fun read(source: File): Book = decode(JSONObject(AtomicFile(source).readFully().toString(Charsets.UTF_8)))
        .also { require(it.id == source.nameWithoutExtension) { "Inconsistent book identifier" } }
    internal fun write(book: Book) {
        val target = AtomicFile(file(book.id))
        val output = target.startWrite()
        try {
            output.write(encode(book).toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(output)
        } catch (e: Exception) {
            target.failWrite(output)
            throw e
        }
    }
    fun books(): List<Book> {
        // Seed once, off the UI thread, to make the one-page listening check immediate.
        if (!prefs.getBoolean("sample-added", false)) {
            val sample = Book("storyshelf-sample", "StoryShelf test page", "Included listening sample",
                listOf(Chapter("A page at the window", context.assets.open("sample-page.txt")
                    .bufferedReader().use { it.readText().trim() })))
            if (!file(sample.id).exists()) write(sample)
            prefs.edit().putBoolean("sample-added", true).apply()
        }
        damagedEntries = 0
        val records = dir.listFiles().orEmpty().mapNotNull {
            when {
                it.name.endsWith(".json.bak") -> File(dir, it.name.removeSuffix(".bak"))
                it.extension == "json" -> it
                else -> null
            }
        }.distinct()
        return records.mapNotNull {
            try { read(it) } catch (_: Exception) { damagedEntries++; null }
        }.sortedBy { it.title.lowercase() }
    }
    fun import(uri: Uri, existing: List<Book> = emptyList()): Book {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Untitled"
        val id = UUID.randomUUID().toString(); val temp = File(dir, "$id.tmp")
        var cover: File? = null
        var retained: File? = null
        try {
            resolver.openInputStream(uri)?.use { input -> temp.outputStream().use { BookImport.copyLimited(input, it) } } ?: error("Cannot open book")
            val fingerprint = sha256(temp)
            existing.firstOrNull { it.fingerprint == fingerprint }?.let { return it }
            val epub = name.endsWith(".epub", true) || resolver.getType(uri) == "application/epub+zip" || temp.inputStream().use { it.read() == 80 && it.read() == 75 }
            var book = if (epub) BookImport.epub(temp, id, name.substringBeforeLast('.')) else {
                require(name.endsWith(".txt", true) || resolver.getType(uri) == "text/plain") { "Choose an EPUB or TXT book" }
                BookImport.txt(temp, id, name.substringBeforeLast('.'))
            }
            if (epub) runCatching { BookImport.epubCover(temp)?.let { cover = storeCover(id, it) } }
            val original = File(dir, "$id-original.${if (epub) "epub" else "txt"}")
            check(temp.renameTo(original)) { "Could not preserve the original publication" }
            retained = original
            book = book.copy(coverPath = cover?.absolutePath, publication = original.absolutePath, fingerprint = fingerprint)
            write(book)
            return book
        } catch (e: Exception) {
            cover?.delete()
            retained?.delete()
            throw e
        } finally { temp.delete() }
    }

    fun remove(book: Book) {
        check(file(book.id).isFile) { "Book is already missing" }
        AtomicFile(file(book.id)).delete()
        check(!file(book.id).exists()) { "Could not remove book" }
        book.coverPath?.let { File(it).delete() }
        book.publication?.let { File(it).delete() }
        prefs.edit().remove(book.id).remove("details:${book.id}").apply()
    }
    private fun storeCover(id: String, bytes: ByteArray): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 40_000_000) { "Choose a supported cover image" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })) { "Cannot read cover image" }
        val target = File(dir, "$id-cover-${UUID.randomUUID()}.jpg")
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) { "Cannot save cover" } }
        } catch (e: Exception) { target.delete(); throw e } finally { bitmap.recycle() }
        return target
    }
    fun cover(book: Book, uri: Uri): Book {
        val temp = File(dir, "cover-${UUID.randomUUID()}.tmp")
        var target: File? = null
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { BookImport.copyLimited(input, it) } } ?: error("Cannot open cover")
            val epub = temp.inputStream().use { it.read() == 80 && it.read() == 75 }
            val bytes = if (epub) BookImport.epubCover(temp) ?: error("No supported embedded cover found in this EPUB") else {
                require(temp.length() <= 8 * 1024 * 1024) { "Cover image too large" }; temp.readBytes()
            }
            target = storeCover(book.id, bytes)
            val updated = book.copy(coverPath = target.absolutePath)
            write(updated)
            book.coverPath?.let { File(it).delete() }
            return updated
        } catch (e: Exception) { target?.delete(); throw e } finally { temp.delete() }
    }
    fun position(book: Book): Position {
        val parts = prefs.getString(book.id, "0:0").orEmpty().split(':'); val i = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, book.chapters.lastIndex)
        return Position(i, (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, book.chapters[i].text.length))
    }
    fun save(book: Book, position: Position) { prefs.edit().putString(book.id, "${position.chapter}:${position.offset}").apply() }
    fun selectedId(): String? = prefs.getString("selected", null)
    fun select(book: Book?) { prefs.edit().putString("selected", book?.id).apply() }
    fun details(book: Book): BookDetails = BookDetails.decode(prefs.getString("details:${book.id}", null))
    fun saveDetails(book: Book, details: BookDetails) {
        prefs.edit().putString("details:${book.id}", details.encode().toString()).apply()
    }
    internal fun encode(book: Book) = JSONObject()
        .put("schema", 2)
        .put("cover", book.coverPath?.let { File(it).name })
        .put("publication", book.publication?.let { File(it).name })
        .put("fingerprint", book.fingerprint)
        .put("id", book.id).put("title", book.title).put("author", book.author)
        .put("chapters", JSONArray().apply {
            book.chapters.forEach { chapter ->
                put(JSONObject().put("title", chapter.title).put("text", chapter.text).put("href", chapter.href)
                    .put("styles", JSONArray().apply {
                        chapter.styles.forEach { put(JSONObject().put("from", it.from).put("to", it.to).put("kind", it.kind.name)) }
                    }).put("figures", JSONArray().apply {
                        chapter.figures.forEach { put(JSONObject().put("offset", it.offset).put("href", it.href).put("alt", it.alternative)) }
                    }))
            }
        })
        .put("contents", encodeContents(book.contents))
        .put("landmarks", encodeContents(book.landmarks))

    private fun encodeContents(entries: List<ContentsEntry>) = JSONArray().apply {
        entries.forEach { put(it.position.encode().put("title", it.title).put("depth", it.depth)) }
    }
    private fun decodeContents(json: JSONObject, key: String): List<ContentsEntry> =
        json.optJSONArray(key).items(4000).map { ContentsEntry(it.getString("title"), it.position(), it.optInt("depth").coerceIn(0, 25)) }

    internal fun decode(json: JSONObject, root: File = dir): Book {
        require(json.optInt("schema", 1) in 1..2) { "Unsupported book format" }
        val id = json.getString("id")
        require(validId(id)) { "Invalid book identifier" }
        val chapters = json.getJSONArray("chapters")
        fun asset(key: String, pattern: Regex): String? = json.optionalString(key)?.let { name ->
            require(pattern.matches(name)) { "Invalid book attachment name" }
            File(root, name).takeIf(File::isFile)?.absolutePath
        }
        return Book(id, json.getString("title"), json.getString("author"), (0 until chapters.length()).map {
            val chapter = chapters.getJSONObject(it)
            val text = chapter.getString("text")
            val styles = chapter.optJSONArray("styles").items(50_000).mapNotNull { item ->
                val from = item.getInt("from")
                val to = item.getInt("to")
                val kind = StyleKind.entries.firstOrNull { it.name == item.optString("kind") }
                if (kind != null && from >= 0 && from < to && to <= text.length) TextStyleRange(from, to, kind) else null
            }
            val figures = chapter.optJSONArray("figures").items(1000).map { item ->
                Figure(item.getInt("offset").coerceIn(0, text.length), item.getString("href"), item.optString("alt"))
            }
            Chapter(chapter.getString("title"), text, chapter.optionalString("href"), styles, figures)
        }, asset("cover", Regex("${Regex.escape(id)}-cover-[a-fA-F0-9-]+\\.jpg")),
            asset("publication", Regex("${Regex.escape(id)}-original\\.(epub|txt)")),
            json.optionalString("fingerprint")?.takeIf { it.matches(Regex("[0-9a-f]{64}")) },
            decodeContents(json, "contents"), decodeContents(json, "landmarks"))
    }
}

private fun JSONArray?.items(limit: Int): List<JSONObject> =
    if (this == null) emptyList() else (0 until length().coerceAtMost(limit)).mapNotNull(::optJSONObject)

internal fun JSONObject.optionalString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal fun validId(id: String): Boolean = id.matches(Regex("[a-zA-Z0-9-]{1,80}"))
internal fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(32768)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
