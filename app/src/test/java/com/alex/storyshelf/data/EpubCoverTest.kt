package com.alex.storyshelf.data

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubCoverTest {
    private fun fixture(metadata: String, manifest: String, guide: String = "", extra: Map<String, ByteArray> = emptyMap(), check: (File) -> Unit) {
        val file = File.createTempFile("epub-cover", ".epub")
        try {
            val entries = mapOf(
                "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>".toByteArray(),
                "OPS/book.opf" to "<package><metadata>$metadata</metadata><manifest>$manifest</manifest>$guide</package>".toByteArray()
            ) + extra
            ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
            check(file)
        } finally { file.delete() }
    }
    @Test fun epub3CoverPropertyAndEscapedPath() {
        val bytes = byteArrayOf(1,2,3,4)
        fixture("", "<item id='art' href='images/front%20art.jpg' media-type='image/jpeg' properties='nav cover-image' />", extra = mapOf("OPS/images/front art.jpg" to bytes)) {
            assertArrayEquals(bytes, BookImport.epubCover(it))
        }
    }
    @Test fun epub2MetadataCover() {
        val bytes = byteArrayOf(5,6,7)
        fixture("<meta name='cover' content='art'/>", "<item id='art' href='art.png' media-type='image/png'/>", extra = mapOf("OPS/art.png" to bytes)) {
            assertArrayEquals(bytes, BookImport.epubCover(it))
        }
    }
    @Test fun guideXhtmlSvgWrapperResolvesRelativeImage() {
        val bytes = byteArrayOf(9,8,7)
        fixture("", "<item id='front' href='pages/front.xhtml' media-type='application/xhtml+xml'/>", "<guide><reference type='cover' href='pages/front.xhtml'/></guide>", mapOf(
            "OPS/pages/front.xhtml" to "<html xmlns:xlink='http://www.w3.org/1999/xlink'><body><svg><image xlink:href='../art.jpg'/></svg></body></html>".toByteArray(),
            "OPS/art.jpg" to bytes)) { assertArrayEquals(bytes, BookImport.epubCover(it)) }
    }
    @Test fun noCoverIsOptional() { fixture("", "") { assertNull(BookImport.epubCover(it)) } }
}
