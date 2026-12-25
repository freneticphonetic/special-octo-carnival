package com.alex.storyshelf.data

import android.net.Uri
import com.alex.storyshelf.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PublicationsAndBackupTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun fixture(): File = File(context.cacheDir, "Fiction.epub").also { file ->
        val records = mapOf(
            "META-INF/container.xml" to "<container><rootfile full-path='OPS/book.opf'/></container>",
            "OPS/book.opf" to """<package><metadata><title>Fiction</title><creator>A. Writer</creator></metadata>
                <manifest><item id="read" href="chapter.xhtml" media-type="application/xhtml+xml"/>
                <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="read"/></spine></package>""",
            "OPS/chapter.xhtml" to """<html><body><h1 id="start">Chapter One</h1>
                <p>Look at <em>the field</em>.</p><img src="im.png" alt="A tree by the river"/>
                <h2 id="end">The end</h2></body></html>""",
            "OPS/nav.xhtml" to """<html xmlns:epub="http://www.idpf.org/2007/ops"><body>
                <nav epub:type="toc"><ol><li><a href="chapter.xhtml#start">Start</a><ol>
                <li><a href="chapter.xhtml#end">End</a></li></ol></li></ol></nav>
                <nav epub:type="landmarks"><ol><li><a href="chapter.xhtml#start">Body</a></li></ol></nav>
                </body></html>"""
        )
        ZipOutputStream(file.outputStream()).use { zip ->
            records.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test fun epubOriginalAndNavigationAndPresentationSurviveRoundTrip() {
        val library = Library(context)
        val file = fixture()
        val book = library.import(Uri.fromFile(file))
        assertArrayEquals(file.readBytes(), File(requireNotNull(book.publication)).readBytes())
        assertEquals(book.id, library.import(Uri.fromFile(file), listOf(book)).id)
        val chapter = book.chapters.single()
        assertEquals("Chapter One\nLook at the field.\nThe end", chapter.text)
        assertEquals("the field", chapter.styles.first { it.kind == StyleKind.EMPHASIS }.let { chapter.text.substring(it.from, it.to) })
        assertEquals("A tree by the river", chapter.figures.single().alternative)
        assertEquals(1, book.contents.last().depth)
        assertEquals(chapter.text.indexOf("The end"), book.contents.last().position.offset)
        assertEquals("Body", book.landmarks.single().title)
        assertEquals("OPS/chapter.xhtml", book.location(book.contents.last().position).resource)
        assertEquals(book, library.books().single { it.id == book.id })
        val position = Position(0, 10)
        library.save(book, position)
        library.saveDetails(book, BookDetails(voice = 1, cadence = Cadence.BEDTIME, readingFont = 27f, readingTypeface = "MONO", readingHighlight = false,
            bookmarks = listOf(Bookmark("bookmark", "Bedside", position)),
            visits = listOf(ListeningVisit(1, position))))
        val archive = ShelfArchive(context, library)
        val backup = Uri.fromFile(File(context.cacheDir, "library.zip"))
        archive.export(backup, listOf(book))
        assertEquals(1, archive.restore(backup, listOf(book)).skipped)
        library.remove(book)
        val restored = archive.restore(backup, emptyList()).books.single()
        assertEquals(book, restored)
        assertEquals(position, library.position(restored))
        assertEquals("Bedside", library.details(restored).bookmarks.single().name)
        assertEquals(Cadence.BEDTIME, library.details(restored).cadence)
        assertEquals(27f, requireNotNull(library.details(restored).readingFont), 0f)
        assertEquals("MONO", library.details(restored).readingTypeface)
        assertEquals(false, library.details(restored).readingHighlight)
        assertEquals(position, library.details(restored).visits.single().position)
        assertArrayEquals(file.readBytes(), File(requireNotNull(restored.publication)).readBytes())
    }

    @Test fun legacyTextAndPositionSurviveAndCorruptBookIsIsolated() {
        val library = Library(context)
        library.file("legacy").writeText("""{"id":"legacy","title":"Prior book","author":"","chapters":[{"title":"One","text":"A prior paragraph."}]}""")
        library.file("bad").writeText("{")
        library.prefs.edit().putString("legacy", "0:7").commit()
        val book = library.books().single { it.id == "legacy" }
        assertEquals(Position(0, 7), library.position(book))
        assertNull(book.publication)
        assertEquals(1, library.damagedEntries)
        assertTrue(library.file("bad").isFile)
    }

    @Test fun archiveRejectsInvalidAttachmentBeforeWritingBooks() {
        val file = File(context.cacheDir, "bad.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            mapOf("storyshelf.json" to """{"format":"StoryShelf","version":1,"books":[],"sha256":{"../elsewhere":"0000"}}""",
                "../elsewhere" to "invalid").forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
        }
        val library = Library(context)
        assertThrows(IllegalArgumentException::class.java) { ShelfArchive(context, library).restore(Uri.fromFile(file), emptyList()) }
        assertFalse(File(context.cacheDir, "elsewhere").exists())
        assertFalse(library.dir.listFiles().orEmpty().any { it.extension == "json" })
    }
    @Test fun inheritedAndExplicitBaselineRemainDistinct() {
        assertNull(BookDetails.decode(BookDetails().encode().toString()).cadence)
        val legacy = BookDetails.decode("""{"cadence":"BASELINE","voice":1,"speed":0.8}""")
        assertEquals(Cadence.BASELINE, legacy.cadence)
        assertEquals(1, legacy.voice)
        assertEquals(0.8f, requireNotNull(legacy.speed), 0f)
        assertNull(legacy.readingFont)
    }

    @Test fun restoreVersionOneBackupWithoutNewPreferenceKeys() {
        val library = Library(context)
        val book = Book("older-book", "Older book", "", listOf(Chapter("One", "A prior paragraph.")))
        val prefs = context.getSharedPreferences("reader-settings", 0)
        prefs.edit().putFloat("font", 32f).commit()
        val manifest = JSONObject("""{
            "format":"StoryShelf","version":1,"sessionBook":"older-book","sha256":{},
            "settings":{"font":24,"voice":1,"speed":0.8,"theme":"DARK"},
            "books":[{"position":{"chapter":0,"offset":7},"details":{
                "cadence":"BASELINE","voice":1,"speed":0.8,"pronunciation":"read = reed",
                "bookmarks":[{"id":"old","name":"Old place","chapter":0,"offset":7}]
            }}]
        }""".trimIndent())
        manifest.getJSONArray("books").getJSONObject(0).put("record", library.encode(book))
        val file = File(context.cacheDir, "0.4.0-backup.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("storyshelf.json"))
            zip.write(manifest.toString().toByteArray())
            zip.closeEntry()
        }
        val result = ShelfArchive(context, library).restore(Uri.fromFile(file), emptyList())
        val restored = result.books.single()
        val details = library.details(restored)
        assertEquals(book, restored)
        assertEquals(book, result.sessionBook)
        assertEquals(Position(0, 7), library.position(restored))
        assertEquals(Bookmark("old", "Old place", Position(0, 7)), details.bookmarks.single())
        assertEquals("read = reed", details.pronunciation)
        assertEquals(Cadence.BASELINE, details.cadence)
        assertNull(details.readingFont)
        assertFalse(prefs.contains("cadence"))
        assertEquals(32f, prefs.getFloat("font", 0f), 0f)
        assertEquals(1, prefs.getInt("voice", -1))
        assertEquals(0.8f, prefs.getFloat("speed", 0f), 0f)
    }

}
