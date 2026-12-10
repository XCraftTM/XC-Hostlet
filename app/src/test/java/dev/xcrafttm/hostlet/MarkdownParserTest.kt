package dev.xcrafttm.hostlet

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import dev.xcrafttm.hostlet.ui.common.MarkdownParser
import dev.xcrafttm.hostlet.ui.common.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `blockquotes parse nested headings, paragraphs, bold links, and inline icons`() {
        val md = """
            > ### Client Hotkey & Highlighting
            >  Add the [**Hotkey Addon**](https://modrinth.com/datapack/veinminer-client) to only veinmine when pressing a hotkey
            > ### Use as Enchantment? <img src="https://cdn.modrinth.com/icon.png" width=25>
            >  Add the [**Veinminer Enchantment Addon**](https://modrinth.com/datapack/veinminer-enchantment) to limit veinmining!
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val quote = blocks.single() as MdBlock.Quote
        assertEquals(4, quote.blocks.size)
        assertEquals(MdBlock.Heading(3, "Client Hotkey & Highlighting"), quote.blocks[0])

        val p1 = quote.blocks[1] as MdBlock.Paragraph
        val styled1 = MarkdownParser.inline(p1.text, Color.Blue, Color.Gray)
        assertFalse("Bold markers must not leak into rendered link text: ${styled1.text}", "**" in styled1.text)
        assertTrue("Hotkey Addon" in styled1.text)
        assertTrue(styled1.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(styled1.getLinkAnnotations(0, styled1.length).any { (it.item as? LinkAnnotation.Url)?.url == "https://modrinth.com/datapack/veinminer-client" })

        val h2 = quote.blocks[2] as MdBlock.Heading
        val styledH2 = MarkdownParser.inlineWithImages(h2.text, Color.Blue, Color.Gray)
        assertFalse("Raw markdown image syntax must not leak into heading: ${styledH2.text.text}", "![" in styledH2.text.text)
        assertEquals(1, styledH2.images.size)
        assertEquals("https://cdn.modrinth.com/icon.png", styledH2.images.values.single().url)
        assertEquals(25, styledH2.images.values.single().sizeSp)
    }

    @Test
    fun `blockquote with linked banner and trailing br stays one quote`() {
        val md = """
            > **Affordable** Servers?
            > [<img src="https://cdn.modrinth.com/banner.png" width=95%>](https://voltra.gg/r/miraculixx) <br>
            > #AD - Your support helps :)
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertEquals(1, blocks.size)
        val quote = blocks.single() as MdBlock.Quote
        val img = quote.blocks.filterIsInstance<MdBlock.Image>().single()
        assertEquals("https://cdn.modrinth.com/banner.png", img.url)
        assertEquals("https://voltra.gg/r/miraculixx", img.linkUrl)
        assertEquals(null, img.maxWidthDp)
        val texts = quote.blocks.filterIsInstance<MdBlock.Paragraph>().joinToString("\n") { it.text }
        assertTrue("#AD - Your support helps :)" in texts)
    }

    @Test
    fun `inline code and fenced code preserve angle brackets`() {
        val md = """
            Use `/veinminer groups create <name> [<block1>] [<block2>]` or `normal < client < group`.

            ```html
            <div class="keep"><name></div>
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        val p = blocks.filterIsInstance<MdBlock.Paragraph>().single()
        assertTrue("<name>" in p.text)
        assertTrue("<block1>" in p.text)
        assertTrue("normal < client < group" in p.text)

        val code = blocks.filterIsInstance<MdBlock.Code>().single()
        assertEquals("<div class=\"keep\"><name></div>", code.text)
    }

    @Test
    fun `nested details blocks parse with summaries`() {
        val md = """
            <details><summary>General Settings</summary>

            Outer text.

            <details><summary>Anonymous Statistics</summary>

            Inner text.

            </details>
            </details>
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        val outer = blocks.single() as MdBlock.Details
        assertEquals("General Settings", outer.title)
        assertEquals(MdBlock.Paragraph("Outer text."), outer.blocks[0])
        val inner = outer.blocks[1] as MdBlock.Details
        assertEquals("Anonymous Statistics", inner.title)
        assertEquals(MdBlock.Paragraph("Inner text."), inner.blocks.single())
    }
}
