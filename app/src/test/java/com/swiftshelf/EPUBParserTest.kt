package com.swiftshelf

import com.swiftshelf.epub.EPUBParser
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EPUBParserTest {

    @Test
    fun `htmlToPlainText preserves paragraph breaks and line breaks`() {
        val html = """
            <html>
              <head><style>p { color: red; }</style></head>
              <body>
                <h1>Chapter One</h1>
                <p>First paragraph with <em>italic</em> text.</p>
                <p>Second paragraph<br/>with a line break.</p>
              </body>
            </html>
        """.trimIndent()

        val text = EPUBParser.htmlToPlainText(html)
        val paragraphs = text.split("\n\n")

        assertEquals(3, paragraphs.size)
        assertEquals("Chapter One", paragraphs[0])
        assertEquals("First paragraph with italic text.", paragraphs[1])
        assertEquals("Second paragraph\nwith a line break.", paragraphs[2])
    }

    @Test
    fun `parse resolves single-quoted container, URL-encoded paths, and relative TOC hrefs`() {
        val epubBytes = createTestEpub(
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path='OEBPS/content.opf' media-type='application/oebps-package+xml'/>
                      </rootfiles>
                    </container>
                """.trimIndent(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0"?>
                    <package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/">
                      <metadata><dc:title>Test Book</dc:title></metadata>
                      <manifest>
                        <item id="nav" href="nav/toc.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="ch1" href="text/Chapter%201.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav/toc.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <nav epub:type="toc">
                          <ol><li><a href="../text/Chapter%201.xhtml#start">Beginning</a></li></ol>
                        </nav>
                      </body>
                    </html>
                """.trimIndent(),
                "OEBPS/text/Chapter 1.xhtml" to "<html><body><p>Hello TV Reader</p></body></html>",
                "OEBPS/images/huge.jpg" to "BINARY_IMAGE_DATA"
            )
        )

        val content = EPUBParser.parse(epubBytes)

        assertEquals("Test Book", content.title)
        assertEquals(1, content.spineItems.size)
        assertEquals("OEBPS/text/Chapter 1.xhtml", content.spineItems[0].href)
        assertEquals("Hello TV Reader", EPUBParser.htmlToPlainText(content.spineItems[0].htmlContent))
        assertEquals(1, content.tocChapters.size)
        assertEquals("Beginning", content.tocChapters[0].title)
        assertEquals("OEBPS/text/Chapter 1.xhtml", content.tocChapters[0].href)
        assertEquals("start", content.tocChapters[0].fragmentId)
    }

    private fun createTestEpub(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
