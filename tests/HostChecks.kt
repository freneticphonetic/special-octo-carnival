package com.alex.storyshelf.tests
import com.alex.storyshelf.domain.*
import com.alex.storyshelf.data.BookImport
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun main() {
    var count = 0
    fun test(name: String, body: () -> Unit) { body(); count++; println("PASS $name") }
    val content = "Dr. Lane went outside. The night was still, and the air smelled of rain.\n" + "A long sentence with many words, a gentle pause, and another clause. ".repeat(25) + "😳 End."
    test("chunk coverage and exact offsets") {
        val parts = ChunkPlanner.plan(content).toList()
        check(parts.first().text.length <= 72); check(parts.drop(1).all { it.text.length <= 220 })
        check(parts.zipWithNext().all { (a,b) -> a.end <= b.start })
        check(parts.all { content.substring(it.start,it.end).trimEnd() == it.text })
        check(parts.joinToString("") { it.text }.filterNot(Char::isWhitespace) == content.filterNot(Char::isWhitespace))
    }
    test("resume and unicode") {
        val n = content.indexOf("😳"); check(ChunkPlanner.plan(content,n+1).first().text.startsWith("😳"))
        check(ChunkPlanner.plan(content,content.length).none())
        check(ChunkPlanner.plan("   \n  ").none())
        check(ChunkPlanner.plan("a".repeat(500)).sumOf { it.text.length } == 500)
    }
    test("cross-chapter narration") {
        val book = Book("x","Test","",listOf(Chapter("One","Hello. World."),Chapter("Two","Goodbye.")))
        val units = ChunkPlanner.book(book,Position(0,7)).toList()
        check(units.first().text == "World."); check(units.last().next == Position(1,8))
    }
    test("PCM conversion") { check(pcm16(floatArrayOf(-2f,-1f,0f,1f,2f,Float.NaN)).contentEquals(shortArrayOf(-32768,-32768,0,32767,32767,0))) }
    val temp = kotlin.io.path.createTempDirectory().toFile()
    try {
        fun fixture(name: String, entries: Map<String,String>): File = File(temp,name).also { f -> ZipOutputStream(f.outputStream()).use { out -> entries.forEach { (k,v) -> out.putNextEntry(ZipEntry(k)); out.write(v.toByteArray()); out.closeEntry() } } }
        val base = linkedMapOf(
            "META-INF/container.xml" to "<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>",
            "OPS/book.opf" to "<package xmlns='http://www.idpf.org/2007/opf' xmlns:dc='http://purl.org/dc/elements/1.1/'><metadata><dc:title>Night Train</dc:title><dc:creator>Author</dc:creator></metadata><manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/><item id='b' href='b%20chapter.xhtml#body' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='b'/><itemref idref='a'/></spine></package>",
            "OPS/a.xhtml" to "<html xmlns='http://www.w3.org/1999/xhtml'><body><p>End &amp; done.</p></body></html>",
            "OPS/b chapter.xhtml" to "<!DOCTYPE html><html xmlns='http://www.w3.org/1999/xhtml'><body><h1>Opening</h1><p>First <em>chapter.</em></p><script>ignore()</script></body></html>"
        )
        test("EPUB metadata, escaped path, spine and text") {
            val b = BookImport.epub(fixture("ok.epub",base),"id","fallback"); check(b.title == "Night Train" && b.author == "Author"); check(b.chapters.map {it.text} == listOf("Opening\nFirst chapter.","End & done."))
        }
        test("reject XML entity declarations") {
            val bad = base.toMutableMap(); bad["OPS/a.xhtml"] = "<!DOCTYPE html [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><html><body>&x;</body></html>"
            check(runCatching { BookImport.epub(fixture("bad.epub",bad),"id","fallback") }.isFailure)
        }
        test("TXT import newline normalization") { val f = File(temp,"a.txt").apply { writeText("\uFEFFHi\r\nThere\rFriend") }; check(BookImport.txt(f,"a","A").chapters.single().text == "Hi\nThere\nFriend") }
        test("bounded input copying") { check(runCatching { BookImport.copyLimited("abcdef".byteInputStream(), java.io.ByteArrayOutputStream(), 5) }.isFailure) }
    } finally { temp.deleteRecursively() }
    println("$count host checks passed")
}
