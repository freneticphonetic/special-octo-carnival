package com.alex.storyshelf.data

import com.alex.storyshelf.domain.*
import java.io.*
import java.net.URI
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** Plain-text EPUB reading in declared spine order. No extraction to disk or external entities. */
object BookImport {
    const val MAX_FILE = 96 * 1024 * 1024L
    private const val MAX_XML = 8 * 1024 * 1024
    private const val MAX_TEXT = 12 * 1024 * 1024
    fun copyLimited(input: InputStream, output: OutputStream, max: Long = MAX_FILE) {
        val b = ByteArray(32768); var total = 0L
        while (true) { val n = input.read(b); if (n < 0) break; total += n; require(total <= max) { "Book exceeds size limit" }; output.write(b, 0, n) }
    }
    private fun parse(bytes: ByteArray): Element {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        // EPUB XHTML can contain a harmless HTML doctype; reject internal subsets.
        // Strip the declaration (ASCII-compatible EPUB XML); reject embedded entity declarations.
        val raw = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        require(!Regex("<!ENTITY|<!DOCTYPE[^>]*\\[", RegexOption.IGNORE_CASE).containsMatchIn(raw)) { "Unsupported XML entity declaration" }
        val clean = raw.replace(Regex("<!DOCTYPE[^>]*>", RegexOption.IGNORE_CASE), "")
        require(!clean.contains("<!DOCTYPE", true) && !clean.contains("<!ENTITY", true)) { "Invalid XML declaration" }
        return builder.parse(InputSource(StringReader(clean))).documentElement
    }
    private fun Element.all(name: String): List<Element> = getElementsByTagNameNS("*", name).let { list -> (0 until list.length).map { list.item(it) as Element } }
    private fun Element.firstText(name: String) = all(name).firstOrNull()?.textContent?.trim().orEmpty()
    private fun ZipFile.xml(path: String): Element {
        val entry = getEntry(path) ?: error("Missing EPUB entry: $path")
        return parse(getInputStream(entry).use { input -> ByteArrayOutputStream().also { copyLimited(input, it, MAX_XML.toLong()) }.toByteArray() })
    }
    private fun ZipFile.html(path: String): Element {
        val entry = getEntry(path) ?: error("Missing EPUB entry: $path")
        val bytes = getInputStream(entry).use { input ->
            ByteArrayOutputStream().also { copyLimited(input, it, MAX_XML.toLong()) }.toByteArray()
        }
        val raw = bytes.toString(Charsets.UTF_8)
        require(!Regex("<!ENTITY|<!DOCTYPE[^>]*\\[", RegexOption.IGNORE_CASE).containsMatchIn(raw)) { "Unsupported XML entity declaration" }
        // Established HTML parser handles imperfect EPUB markup without executing scripts or fetching resources.
        return org.jsoup.helper.W3CDom().namespaceAware(true)
            .fromJsoup(org.jsoup.Jsoup.parse(raw)).documentElement
    }
    private fun resolve(base: String, href: String): String {
        val uri = URI(href.replace(" ", "%20")); require(!uri.isAbsolute && uri.rawAuthority == null) { "External ebook resource" }
        val resolved = URI(null, null, "/$base", null).resolve(uri).normalize().path
        require(resolved.startsWith('/') && resolved.split('/').none { it == ".." }) { "Invalid EPUB path" }
        return resolved.removePrefix("/")
    }
    private val blocks = setOf("p", "div", "section", "article", "h1", "h2", "h3", "h4", "h5", "h6", "li", "blockquote", "br", "pre", "tr", "hr")
    private val skipped = setOf("head", "script", "style", "svg", "nav", "noscript")
    private data class RawMark(val from: Int, val to: Int, val kind: StyleKind)
    private class Projection {
        val text = StringBuilder()
        val styles = mutableListOf<RawMark>()
        val figures = mutableListOf<Figure>()
        val anchors = linkedMapOf<String, Int>()
    }

    private fun extract(node: Node, out: Projection, path: String, depth: Int = 0) {
        require(depth < 256) { "EPUB markup too deeply nested" }
        if (node.nodeType == Node.TEXT_NODE || node.nodeType == Node.CDATA_SECTION_NODE) {
            out.text.append(node.nodeValue.replace(Regex("\\s+"), " "))
            return
        }
        if (node !is Element) return
        val name = (node.localName ?: node.nodeName).lowercase()
        if (name in skipped) return
        if (name in blocks) out.text.append('\n')
        val start = out.text.length
        node.getAttribute("id").takeIf(String::isNotBlank)?.let { out.anchors.putIfAbsent(it, start) }
        if (name == "img") {
            val source = node.getAttribute("src")
            if (source.isNotBlank() && out.figures.size < 1000) {
                runCatching { resolve(path, source) }.getOrNull()?.let {
                    out.figures += Figure(start, it, node.getAttribute("alt").take(1000))
                }
            }
        }
        for (i in 0 until node.childNodes.length) extract(node.childNodes.item(i), out, path, depth + 1)
        val style = when {
            name in setOf("h1", "h2", "h3", "h4", "h5", "h6") -> StyleKind.HEADING
            name == "em" || name == "i" -> StyleKind.EMPHASIS
            name == "strong" || name == "b" -> StyleKind.STRONG
            node.getAttributeNS("http://www.idpf.org/2007/ops", "type").split(' ').any { it in setOf("footnote", "endnote", "noteref") } -> StyleKind.NOTE
            else -> null
        }
        if (style != null && start < out.text.length && out.styles.size < 50_000) out.styles += RawMark(start, out.text.length, style)
        if (name in blocks) out.text.append('\n')
        require(out.text.length <= MAX_TEXT) { "Chapter too large" }
    }

    private data class Line(val rawStart: Int, val rawEnd: Int, val start: Int)
    private fun project(body: Element, href: String, title: String): Pair<Chapter, Map<String, Int>> {
        val projection = Projection()
        extract(body, projection, href)
        val lines = mutableListOf<Line>()
        val text = buildString {
            var rawIndex = 0
            projection.text.lineSequence().forEach { line ->
                val first = line.indexOfFirst { !it.isWhitespace() }
                if (first >= 0) {
                    val last = line.indexOfLast { !it.isWhitespace() } + 1
                    if (isNotEmpty()) append('\n')
                    lines += Line(rawIndex + first, rawIndex + last, length)
                    append(line, first, last)
                }
                rawIndex += line.length + 1
            }
        }
        fun offset(raw: Int): Int {
            val result = lines.binarySearchBy(raw) { it.rawEnd }
            val index = if (result < 0) -result - 1 else result
            val line = lines.getOrNull(index) ?: return text.length
            return line.start + (raw - line.rawStart).coerceAtLeast(0)
        }
        val styles = projection.styles.mapNotNull { mark ->
            val from = offset(mark.from)
            val to = offset(mark.to)
            if (to > from) TextStyleRange(from, to, mark.kind) else null
        }
        val figures = projection.figures.map { it.copy(offset = offset(it.offset)) }
        return Chapter(title, text, href, styles, figures) to projection.anchors.mapValues { offset(it.value) }
    }

    private fun Element.children(name: String): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
            .filter { (it.localName ?: it.nodeName).equals(name, true) }

    private fun navigation(
        zip: ZipFile, opf: Element, root: String, manifest: Map<String, Element>,
        chapters: List<Chapter>, anchors: Map<String, Map<String, Int>>
    ): Pair<List<ContentsEntry>, List<ContentsEntry>> {
        val byHref = chapters.mapIndexedNotNull { index, chapter -> chapter.href?.let { it to index } }.toMap()
        fun entry(base: String, link: String, label: String, depth: Int): ContentsEntry? {
            if (link.isBlank() || label.isBlank()) return null
            val href = if (link.startsWith('#')) base else resolve(base, link)
            val index = byHref[href] ?: return null
            val fragment = URI(link.replace(" ", "%20")).fragment
            return ContentsEntry(label.take(600), Position(index, fragment?.let { anchors[href]?.get(it) } ?: 0), depth)
        }
        val nav = manifest.values.firstOrNull { "nav" in it.getAttribute("properties").split(Regex("\\s+")) }
        if (nav != null) {
            val base = resolve(root, nav.getAttribute("href"))
            val page = zip.xml(base)
            fun entries(kind: String): List<ContentsEntry> = buildList {
                val navElement = page.all("nav").firstOrNull { it.getAttributeNS("http://www.idpf.org/2007/ops", "type") == kind }
                    ?: return@buildList
                fun visit(list: Element, depth: Int) {
                    if (depth > 25 || size >= 4000) return
                    list.children("li").forEach { item ->
                        item.children("a").firstOrNull()?.let { link ->
                            if (size < 4000) entry(base, link.getAttribute("href"), link.textContent.trim(), depth)?.let(::add)
                        }
                        item.children("ol").forEach { visit(it, depth + 1) }
                    }
                }
                navElement.children("ol").forEach { visit(it, 0) }
            }
            return entries("toc") to entries("landmarks")
        }
        val ncx = manifest[opf.all("spine").firstOrNull()?.getAttribute("toc")]
            ?: manifest.values.firstOrNull { it.getAttribute("media-type") == "application/x-dtbncx+xml" }
        val entries = if (ncx == null) emptyList() else {
            val base = resolve(root, ncx.getAttribute("href"))
            val document = zip.xml(base)
            buildList {
                fun visit(point: Element, depth: Int) {
                    if (depth > 25 || size >= 4000) return
                    val link = point.children("content").firstOrNull()?.getAttribute("src").orEmpty()
                    val label = point.children("navLabel").firstOrNull()?.firstText("text").orEmpty()
                    entry(base, link, label, depth)?.let(::add)
                    point.children("navPoint").forEach { visit(it, depth + 1) }
                }
                document.all("navMap").firstOrNull()?.children("navPoint")?.forEach { visit(it, 0) }
            }
        }
        val guide = opf.all("reference").take(4000).mapNotNull {
            entry(root, it.getAttribute("href"), it.getAttribute("title").ifBlank { it.getAttribute("type") }, 0)
        }
        return entries to guide
    }

    fun image(file: File, href: String): ByteArray? = ZipFile(file).use { zip ->
        val entry = zip.getEntry(href) ?: return@use null
        if (entry.isDirectory) return@use null
        zip.getInputStream(entry).use { input ->
            ByteArrayOutputStream().also { copyLimited(input, it, MAX_XML.toLong()) }.toByteArray()
        }
    }
    fun epub(file: File, id: String, fallback: String): Book = ZipFile(file).use { zip ->
        require(zip.size() <= 20000) { "Too many EPUB entries" }
        val container = zip.xml("META-INF/container.xml")
        val root = container.all("rootfile").firstOrNull()?.getAttribute("full-path").orEmpty(); require(root.isNotBlank()) { "No EPUB package" }
        val opf = zip.xml(root)
        val manifest = opf.all("item").associateBy { it.getAttribute("id") }
        var total = 0
        val anchors = mutableMapOf<String, Map<String, Int>>()
        val chapters = opf.all("itemref").filter { it.getAttribute("linear") != "no" }.mapIndexedNotNull { i, ref ->
            val item = manifest[ref.getAttribute("idref")] ?: error("Broken EPUB spine")
            val type = item.getAttribute("media-type")
            if (type !in setOf("application/xhtml+xml", "text/html")) return@mapIndexedNotNull null
            val href = resolve(root, item.getAttribute("href"))
            val html = zip.html(href)
            val body = html.all("body").firstOrNull() ?: error("Missing chapter body")
            val title = body.firstText("h1").ifBlank { body.firstText("h2") }.ifBlank { "Section ${i+1}" }
            val (chapter, addresses) = project(body, href, title)
            total += chapter.text.length
            require(total <= MAX_TEXT) { "Book text exceeds size limit" }
            anchors[href] = addresses
            chapter.takeIf { it.text.isNotBlank() || it.figures.isNotEmpty() }
        }
        require(chapters.isNotEmpty()) { "No readable content in EPUB" }
        val (contents, landmarks) = runCatching { navigation(zip, opf, root, manifest, chapters, anchors) }
            .getOrDefault(emptyList<ContentsEntry>() to emptyList())
        Book(id, opf.firstText("title").ifBlank { fallback }, opf.firstText("creator"), chapters,
            contents = contents, landmarks = landmarks)
    }
    /** EPUB 3 cover-image, EPUB 2 metadata, then guide/cover-page image. No remote fetches. */
    fun epubCover(file: File): ByteArray? = ZipFile(file).use { zip ->
        require(zip.size() <= 20000) { "Too many EPUB entries" }
        val root = zip.xml("META-INF/container.xml").all("rootfile").firstOrNull()?.getAttribute("full-path") ?: return@use null
        val opf = zip.xml(root)
        val items = opf.all("item")
        val metaId = opf.all("meta").firstOrNull { it.getAttribute("name").equals("cover", true) }?.getAttribute("content")
        val candidates = mutableListOf<String>()
        items.filter { "cover-image" in it.getAttribute("properties").split(Regex("\\s+")) }.forEach { candidates += resolve(root, it.getAttribute("href")) }
        items.filter { it.getAttribute("id") == metaId }.forEach { candidates += resolve(root, it.getAttribute("href")) }
        opf.all("reference").filter { it.getAttribute("type").equals("cover", true) }.forEach { candidates += resolve(root, it.getAttribute("href")) }
        items.filter { "cover" in it.getAttribute("id").lowercase() || "cover" in it.getAttribute("href").lowercase() }.forEach { candidates += resolve(root, it.getAttribute("href")) }
        fun bytes(path: String): ByteArray? {
            val entry = zip.getEntry(path) ?: return null
            if (entry.isDirectory) return null
            return zip.getInputStream(entry).use { input -> ByteArrayOutputStream().also { copyLimited(input, it, MAX_XML.toLong()) }.toByteArray() }
        }
        for (path in candidates.distinct()) {
            val data = bytes(path) ?: continue
            val type = items.firstOrNull { resolve(root, it.getAttribute("href")) == path }?.getAttribute("media-type").orEmpty()
            if ((type.startsWith("image/") && type != "image/svg+xml") || path.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif")) return@use data
            if (type in setOf("application/xhtml+xml", "text/html", "image/svg+xml") || path.endsWith(".xhtml", true) || path.endsWith(".svg", true)) {
                val page = runCatching { parse(data) }.getOrNull() ?: continue
                for (image in page.all("img") + page.all("image")) {
                    val src = image.getAttribute("src").ifBlank { image.getAttribute("href") }.ifBlank { image.getAttributeNS("http://www.w3.org/1999/xlink", "href") }
                    if (src.isBlank()) continue
                    val imageData = runCatching { bytes(resolve(path, src)) }.getOrNull()
                    if (imageData != null) return@use imageData
                }
            }
        }
        null
    }
    fun txt(file: File, id: String, title: String): Book {
        require(file.length() <= MAX_TEXT) { "Text book too large" }
        val text = file.readText().removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
        require(text.isNotBlank()) { "Empty text book" }
        // Split huge documents at paragraph boundaries for responsive reader lists.
        val sections = mutableListOf<Chapter>(); val buf = StringBuilder()
        for (line in text.lineSequence()) {
            if (buf.length >= 16000) { sections += Chapter("Section ${sections.size+1}", buf.toString().trimEnd()); buf.clear() }
            buf.append(line).append('\n')
        }
        if (buf.isNotBlank()) sections += Chapter("Section ${sections.size+1}", buf.toString().trimEnd())
        return Book(id, title, "", sections)
    }
}
