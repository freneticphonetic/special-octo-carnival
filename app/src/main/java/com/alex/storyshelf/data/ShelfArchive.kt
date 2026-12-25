package com.alex.storyshelf.data

import android.content.Context
import android.net.Uri
import com.alex.storyshelf.domain.Book
import com.alex.storyshelf.domain.Voices
import com.alex.storyshelf.domain.clamp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** A portable local ZIP. Restore adds books and keeps existing records on conflicts. */
class ShelfArchive(private val context: Context, private val library: Library) {
    private val settings = context.getSharedPreferences("reader-settings", Context.MODE_PRIVATE)

    fun export(uri: Uri, books: List<Book>) {
        val manifest = JSONObject().put("format", "StoryShelf").put("version", 1)
            .put("settings", JSONObject(settings.all))
            .put("sessionBook", library.selectedId())
            .put("books", JSONArray().apply {
                books.forEach { book ->
                    put(JSONObject().put("record", library.encode(book))
                        .put("position", library.position(book).encode())
                        .put("details", library.details(book).encode()))
                }
            })
        val attachments = books.flatMap(::attachments).distinctBy { it.name }
        manifest.put("sha256", JSONObject(attachments.associate { it.name to sha256(it) }))
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write backup")
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("storyshelf.json"))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            attachments.forEach { file ->
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    data class Restored(val books: List<Book>, val skipped: Int, val sessionBook: Book?)

    fun restore(uri: Uri, existing: List<Book>): Restored {
        val stage = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "restore-").toFile()
        try {
            val archive = File(stage, "archive.zip")
            val source = context.contentResolver.openInputStream(uri) ?: error("Cannot open backup")
            source.use { input ->
                archive.outputStream().use { BookImport.copyLimited(input, it, MAX_ARCHIVE) }
            }
            val records: JSONArray
            val preferences: JSONObject?
            val sessionBook: String?
            ZipFile(archive).use { zip ->
                require(zip.size() <= 20_001) { "Backup has too many files" }
                val manifestEntry = requireNotNull(zip.getEntry("storyshelf.json")) { "Missing backup manifest" }
                val manifest = zip.getInputStream(manifestEntry).use { input ->
                    val buffer = java.io.ByteArrayOutputStream()
                    BookImport.copyLimited(input, buffer, MAX_MANIFEST)
                    JSONObject(buffer.toString(Charsets.UTF_8.name()))
                }
                require(manifest.optString("format") == "StoryShelf" && manifest.optInt("version") == 1) {
                    "Unsupported StoryShelf backup version"
                }
                records = manifest.getJSONArray("books")
                require(records.length() <= 10_000) { "Backup has too many books" }
                preferences = manifest.optJSONObject("settings")
                sessionBook = manifest.optionalString("sessionBook")
                val hashes = manifest.getJSONObject("sha256")
                val entries = zip.entries().asSequence().filter { it.name != "storyshelf.json" }.toList()
                require(entries.size == hashes.length() && entries.map { it.name }.distinct().size == entries.size) {
                    "Backup files do not match the manifest"
                }
                var unpacked = 0L
                entries.forEach { entry ->
                    require(ASSET.matches(entry.name) && !entry.isDirectory) { "Invalid path in backup" }
                    val target = File(stage, entry.name)
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output ->
                            BookImport.copyLimited(input, output, minOf(BookImport.MAX_FILE, MAX_ARCHIVE - unpacked))
                        }
                    }
                    unpacked += target.length()
                    require(sha256(target) == hashes.getString(entry.name)) { "Backup attachment failed its checksum" }
                }
            }
            val ids = HashSet<String>()
            val decoded = (0 until records.length()).map { index ->
                val entry = records.getJSONObject(index)
                val record = entry.getJSONObject("record")
                val book = library.decode(record, stage)
                require(ids.add(book.id)) { "Repeated book in backup" }
                require(record.optionalString("cover") == book.coverPath?.let { File(it).name } &&
                    record.optionalString("publication") == book.publication?.let { File(it).name }) {
                    "Missing book attachment"
                }
                if (book.publication != null) require(sha256(File(book.publication)) == book.fingerprint) {
                    "Original publication failed its checksum"
                }
                val details = BookDetails.decode(entry.getJSONObject("details"))
                RestoreRecord(book, book.clamp(entry.getJSONObject("position").position()), details)
            }
            val imported = mutableListOf<Book>()
            val fingerprints = existing.mapNotNull { it.fingerprint }.toMutableSet()
            val pending = decoded.filter { item ->
                val book = item.book
                !library.file(book.id).exists() && !File(library.dir, "${book.id}.json.bak").exists() &&
                    (book.fingerprint == null || fingerprints.add(book.fingerprint))
            }
            try {
                pending.forEach { entry ->
                    val copied = mutableListOf<File>()
                    try {
                        fun install(path: String?): String? = path?.let {
                            val src = File(it)
                            val dest = File(library.dir, src.name)
                            val temp = File.createTempFile("restore-", ".part", library.dir)
                            try {
                                src.copyTo(temp, overwrite = true)
                                check(!dest.exists() || sha256(dest) == sha256(src)) { "Conflicting book attachment" }
                                if (!dest.exists()) {
                                    check(temp.renameTo(dest)) { "Cannot restore book attachment" }
                                    copied += dest
                                }
                                dest.absolutePath
                            } finally { temp.delete() }
                        }
                        val book = entry.book.copy(
                            coverPath = install(entry.book.coverPath),
                            publication = install(entry.book.publication)
                        )
                        library.write(book)
                        imported += book
                        library.save(book, entry.position)
                        library.saveDetails(book, entry.details)
                    } catch (e: Exception) {
                        copied.forEach { it.delete() }
                        throw e
                    }
                }
                if (preferences != null) restoreSettings(preferences)
            } catch (e: Exception) {
                imported.forEach { runCatching { library.remove(it) } }
                throw e
            }
            val recoveredSession = imported.firstOrNull { it.id == sessionBook }
                ?.takeIf { library.selectedId() == null }
            recoveredSession?.let(library::select)
            return Restored(imported, records.length() - imported.size, recoveredSession)
        } finally { stage.deleteRecursively() }
    }

    private fun restoreSettings(source: JSONObject) {
        val edit = settings.edit()
        fun float(key: String, range: ClosedFloatingPointRange<Float>) {
            source.optDouble(key).toFloat().takeIf { it in range }?.let { if (!settings.contains(key)) edit.putFloat(key, it) }
        }
        fun string(key: String, limit: Int) {
            source.optionalString(key)?.take(limit)?.let { if (!settings.contains(key)) edit.putString(key, it) }
        }
        fun number(key: String, range: IntRange) {
            source.optInt(key, -1).takeIf { it in range }?.let { if (!settings.contains(key)) edit.putInt(key, it) }
        }
        source.optInt("voice", -1).takeIf { it in Voices.available }?.let { if (!settings.contains("voice")) edit.putInt("voice", it) }
        number("rewindAfter", 0..120)
        float("speed", 0.7f..1.5f)
        float("font", 16f..36f)
        float("lineSpacing", 1.2f..2f)
        float("margin", 12f..40f)
        string("cadence", 30)
        string("theme", 30)
        string("typeface", 30)
        string("pronunciation", 40_000)
        if (source.has("highlight") && !settings.contains("highlight")) {
            edit.putBoolean("highlight", source.optBoolean("highlight"))
        }
        edit.apply()
    }

    private fun attachments(book: Book): List<File> =
        listOfNotNull(book.coverPath, book.publication).map(::File)

    private data class RestoreRecord(val book: Book, val position: com.alex.storyshelf.domain.Position, val details: BookDetails)

    private companion object {
        const val MAX_ARCHIVE = 2L * 1024 * 1024 * 1024
        const val MAX_MANIFEST = 96L * 1024 * 1024
        val ASSET = Regex("[a-zA-Z0-9-]{1,80}-(?:cover-[a-fA-F0-9-]+\\.jpg|original\\.(?:epub|txt))")
    }
}
