package com.swiftshelf.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.util.zip.ZipInputStream

/**
 * EPUB parser that extracts text chapters, spine reading order, and TOC entries.
 * Skips binary media assets (images, fonts, audio/video) during decompression to avoid OOM on TV devices.
 */
object EPUBParser {

    private const val MAX_ENTRY_BYTES = 10 * 1024 * 1024 // 10 MB per text/XML entry

    private val ALLOWED_TEXT_EXTENSIONS = setOf(
        "xml", "opf", "ncx", "xhtml", "html", "htm", "txt"
    )

    private val BLOCK_TAGS = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "blockquote", "pre", "hr", "section", "article",
        "header", "footer", "aside", "main", "nav",
        "figure", "figcaption", "table", "tr", "dt", "dd"
    )

    data class EPUBContent(
        val title: String,
        val chapters: List<Chapter>,
        val spineItems: List<SpineItem>,
        val tocChapters: List<TOCChapter>
    )

    data class Chapter(
        val title: String?,
        val htmlContent: String
    )

    data class SpineItem(
        val htmlContent: String,
        /** Canonical normalized path inside the EPUB zip archive. */
        val href: String
    )

    data class TOCChapter(
        val title: String,
        /** Canonical normalized path inside the EPUB zip archive (matches SpineItem.href). */
        val href: String,
        val fragmentId: String?
    )

    fun parse(data: ByteArray): EPUBContent {
        val textFiles = mutableMapOf<String, String>()

        ZipInputStream(ByteArrayInputStream(data)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val normalizedEntryName = normalizeZipPath(entry.name)
                if (!entry.isDirectory && shouldReadEntry(normalizedEntryName)) {
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    var len: Int
                    var total = 0
                    while (zis.read(chunk).also { len = it } != -1) {
                        total += len
                        if (total > MAX_ENTRY_BYTES) break
                        buffer.write(chunk, 0, len)
                    }
                    if (total <= MAX_ENTRY_BYTES) {
                        textFiles[normalizedEntryName] = buffer.toString(Charsets.UTF_8.name())
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val containerXml = textFiles["META-INF/container.xml"]
            ?: throw IllegalStateException("No META-INF/container.xml found in EPUB")

        val contentOpfPath = normalizeZipPath(parseContainer(containerXml))
        val contentOpfDir = parentDir(contentOpfPath)

        val contentOpfData = findFile(textFiles, contentOpfPath)
            ?: throw IllegalStateException("No content.opf found at $contentOpfPath")

        val opf = parseContentOpf(contentOpfData)

        // Build spine items with canonical full paths so TOC links always resolve reliably
        val spineItems = opf.spineIds.mapNotNull { id ->
            val rawHref = opf.manifest[id] ?: return@mapNotNull null
            val resolvedPath = resolveRelativePath(contentOpfDir, rawHref)
            val htmlContent = findFile(textFiles, resolvedPath) ?: return@mapNotNull null
            SpineItem(htmlContent = htmlContent, href = resolvedPath)
        }

        // Parse TOC — prefer EPUB 3 Nav if present, fallback to EPUB 2 NCX
        val tocPath = opf.navPath ?: opf.ncxPath
        val tocChapters = tocPath?.let { rawToc ->
            val resolvedTocPath = resolveRelativePath(contentOpfDir, rawToc)
            val tocDir = parentDir(resolvedTocPath)
            findFile(textFiles, resolvedTocPath)?.let { tocContent ->
                parseTOC(tocContent, tocDir)
            }
        } ?: emptyList()

        val chapters = spineItems.map { Chapter(title = null, htmlContent = it.htmlContent) }

        return EPUBContent(
            title = opf.title,
            chapters = chapters,
            spineItems = spineItems,
            tocChapters = tocChapters
        )
    }

    private fun shouldReadEntry(entryName: String): Boolean {
        if (entryName.equals("META-INF/container.xml", ignoreCase = true)) return true
        val ext = entryName.substringAfterLast('.', "").lowercase()
        return ext in ALLOWED_TEXT_EXTENSIONS
    }

    private fun findFile(files: Map<String, String>, path: String): String? {
        return files[path] ?: files[decodeUrlPath(path)]
    }

    private fun parseContainer(xml: String): String {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val fullPath = doc.select("rootfile").firstOrNull()?.attr("full-path")?.trim()
        if (!fullPath.isNullOrEmpty()) return fullPath

        // Fallback regex supporting both single and double quotes
        val regex = """full-path\s*=\s*["']([^"']+)["']""".toRegex()
        return regex.find(xml)?.groupValues?.get(1)
            ?: throw IllegalStateException("Could not find content.opf path in container.xml")
    }

    private fun parseContentOpf(xml: String): ContentOpfResult {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())

        val title = doc.select("dc|title, title").firstOrNull()?.text()?.takeIf { it.isNotBlank() }
            ?: "Unknown"

        val manifest = mutableMapOf<String, String>()
        var navPath: String? = null
        var ncxPath: String? = null

        doc.select("manifest > item, item").forEach { item ->
            val id = item.attr("id")
            val href = item.attr("href")
            val mediaType = item.attr("media-type")
            val properties = item.attr("properties").split(Regex("\\s+"))

            if (id.isNotEmpty() && href.isNotEmpty()) {
                manifest[id] = href
                if ("nav" in properties && navPath == null) {
                    navPath = href
                } else if (mediaType == "application/x-dtbncx+xml" && ncxPath == null) {
                    ncxPath = href
                }
            }
        }

        val spineIds = doc.select("spine > itemref, itemref").mapNotNull { itemref ->
            itemref.attr("idref").takeIf { it.isNotEmpty() }
        }

        return ContentOpfResult(title, manifest, spineIds, navPath, ncxPath)
    }

    private data class ContentOpfResult(
        val title: String,
        val manifest: Map<String, String>,
        val spineIds: List<String>,
        val navPath: String?,
        val ncxPath: String?
    )

    private fun parseTOC(content: String, tocDir: String): List<TOCChapter> {
        val chapters = mutableListOf<TOCChapter>()
        if (content.contains("<ncx", ignoreCase = true)) {
            parseNCX(content, tocDir, chapters)
        } else if (content.contains("<nav", ignoreCase = true)) {
            parseNav(content, tocDir, chapters)
        }
        return chapters
    }

    private fun parseNCX(content: String, tocDir: String, chapters: MutableList<TOCChapter>) {
        val doc = Jsoup.parse(content, "", Parser.xmlParser())
        doc.select("navPoint").forEach { navPoint ->
            val title = navPoint.select("> navLabel > text").firstOrNull()?.text()
                ?: navPoint.select("text").firstOrNull()?.text()
                ?: return@forEach
            val src = navPoint.select("> content").firstOrNull()?.attr("src")
                ?: navPoint.select("content").firstOrNull()?.attr("src")
                ?: return@forEach

            if (title.isNotBlank() && src.isNotBlank()) {
                val (rawHref, fragmentId) = splitHrefAndFragment(src)
                val resolvedHref = resolveRelativePath(tocDir, rawHref)
                chapters.add(TOCChapter(title = title.trim(), href = resolvedHref, fragmentId = fragmentId))
            }
        }
    }

    private fun parseNav(content: String, tocDir: String, chapters: MutableList<TOCChapter>) {
        val doc = Jsoup.parse(content)
        val tocNav = doc.select("nav[epub\\:type=toc], nav#toc").firstOrNull()
            ?: doc.select("nav").firstOrNull()

        tocNav?.select("a")?.forEach { link ->
            val title = link.text().trim()
            val src = link.attr("href").trim()
            if (title.isNotEmpty() && src.isNotEmpty()) {
                val (rawHref, fragmentId) = splitHrefAndFragment(src)
                val resolvedHref = resolveRelativePath(tocDir, rawHref)
                chapters.add(TOCChapter(title = title, href = resolvedHref, fragmentId = fragmentId))
            }
        }
    }

    private fun splitHrefAndFragment(src: String): Pair<String, String?> {
        val parts = src.split("#", limit = 2)
        return Pair(parts[0], parts.getOrNull(1))
    }

    private fun parentDir(path: String): String {
        val normalized = normalizeZipPath(path)
        return if ('/' in normalized) normalized.substringBeforeLast('/') else ""
    }

    internal fun resolveRelativePath(baseDir: String, relativeHref: String): String {
        val decoded = decodeUrlPath(relativeHref.trim())
        val combined = if (baseDir.isNotEmpty() && !decoded.startsWith("/")) {
            "$baseDir/$decoded"
        } else {
            decoded
        }
        return normalizeZipPath(combined)
    }

    internal fun normalizeZipPath(rawPath: String): String {
        val segments = mutableListOf<String>()
        rawPath.replace('\\', '/').split('/').forEach { segment ->
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(segment)
            }
        }
        return segments.joinToString("/")
    }

    private fun decodeUrlPath(path: String): String {
        return try {
            URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name())
        } catch (_: Exception) {
            path
        }
    }

    /**
     * Converts HTML content to clean plain text while preserving paragraph breaks (`\n\n`)
     * and explicit line breaks (`<br>`). Avoids `Jsoup.text()` which collapses all newlines.
     */
    fun htmlToPlainText(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("script, style, head").remove()

        val root = doc.body() ?: doc
        val sb = StringBuilder()

        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                when (node) {
                    is TextNode -> {
                        val text = node.wholeText.replace(Regex("[\\r\\n\\t]+"), " ")
                        if (text.isNotEmpty()) {
                            sb.append(text)
                        }
                    }

                    is Element -> {
                        val tag = node.normalName()
                        if (tag == "br") {
                            sb.append("\n")
                        } else if (tag in BLOCK_TAGS && sb.isNotEmpty() && !sb.endsWith("\n\n")) {
                            sb.append("\n\n")
                        }
                    }
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node is Element) {
                    val tag = node.normalName()
                    if (tag in BLOCK_TAGS && sb.isNotEmpty() && !sb.endsWith("\n\n")) {
                        sb.append("\n\n")
                    }
                }
            }
        }, root)

        return sb.toString()
            .replace(Regex("[ ]{2,}"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
