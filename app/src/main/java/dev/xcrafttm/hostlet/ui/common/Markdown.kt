package dev.xcrafttm.hostlet.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/** One block of a Markdown document. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Image(val url: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Item(val depth: Int, val marker: String, val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

/**
 * A small Markdown reader for project pages and change notes as Modrinth has them: headings,
 * paragraphs, lists, quotes, code, rules, tables and images, plus the HTML authors mix in
 * (`<img>`, `<a>`, `<br>`, headings, `<center>` and friends).
 */
object MarkdownParser {
    private val IMG_TAG = Regex("""<img\b[^>]*?\bsrc\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val A_TAG = Regex("""<a\b[^>]*?\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val H_TAG = Regex("""<h([1-6])\b[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val IMAGE = Regex("""!\[[^\]]*]\(\s*([^)\s]+)[^)]*\)""")
    private val LINKED_IMAGE = Regex("""\[\s*(!\[[^\]]*]\([^)]*\))\s*]\([^)]*\)""")
    private val LIST = Regex("""^(\s*)([-*+]|\d+[.)])\s+(.*)$""")
    private val TABLE_RULE = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

    /** Turns the HTML that shows up in Markdown bodies into Markdown; other tags are dropped. */
    fun html(text: String): String = text
        .replace("\r\n", "\n")
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        .let { H_TAG.replace(it) { m -> "\n" + "#".repeat(m.groupValues[1].toInt()) + " " + m.groupValues[2].trim() + "\n" } }
        .let { A_TAG.replace(it) { m -> "[" + m.groupValues[2].trim() + "](" + m.groupValues[1] + ")" } }
        .let { IMG_TAG.replace(it) { m -> "![](" + m.groupValues[1] + ")" } }
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</(p|div|center|details|summary|ul|ol|table|tr)>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<li\\b[^>]*>", RegexOption.IGNORE_CASE), "\n- ")
        .replace(Regex("</?(b|strong)\\b[^>]*>", RegexOption.IGNORE_CASE), "**")
        .replace(Regex("</?(i|em)\\b[^>]*>", RegexOption.IGNORE_CASE), "*")
        .replace(Regex("</?code\\b[^>]*>", RegexOption.IGNORE_CASE), "`")
        .replace(Regex("</?[a-zA-Z][^>]*>"), "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'")

    private fun cells(line: String) = line.trim().trim('|').split('|').map { it.trim() }

    fun parse(source: String): List<MdBlock> {
        val lines = html(source).lines()
        val out = ArrayList<MdBlock>()
        val paragraph = StringBuilder()
        fun flush() {
            if (paragraph.isBlank()) { paragraph.clear(); return }
            // Images stand on their own; the text around them stays a paragraph.
            var rest = LINKED_IMAGE.replace(paragraph.toString()) { it.groupValues[1] }
            while (true) {
                val m = IMAGE.find(rest) ?: break
                rest.substring(0, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { out += MdBlock.Paragraph(it) }
                out += MdBlock.Image(m.groupValues[1])
                rest = rest.substring(m.range.last + 1)
            }
            rest.trim().takeIf { it.isNotEmpty() }?.let { out += MdBlock.Paragraph(it) }
            paragraph.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t.startsWith("```") || t.startsWith("~~~") -> {
                    flush()
                    val fence = t.take(3)
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith(fence)) { code.appendLine(lines[i]); i++ }
                    out += MdBlock.Code(code.toString().trimEnd())
                }
                t.isEmpty() -> flush()
                t.startsWith("#") && t.trimStart('#').let { it.isEmpty() || it.startsWith(" ") } -> {
                    flush()
                    out += MdBlock.Heading(t.takeWhile { it == '#' }.length.coerceAtMost(6), t.trimStart('#').trim().trimEnd('#').trim())
                }
                Regex("""^([-*_])(\s*\1){2,}$""").matches(t) -> { flush(); out += MdBlock.Rule }
                t.startsWith(">") -> {
                    flush()
                    val quote = StringBuilder(t.removePrefix(">").trim())
                    while (i + 1 < lines.size && lines[i + 1].trim().startsWith(">")) { i++; quote.append(' ').append(lines[i].trim().removePrefix(">").trim()) }
                    out += MdBlock.Quote(quote.toString())
                }
                '|' in t && i + 1 < lines.size && TABLE_RULE.matches(lines[i + 1]) && '-' in lines[i + 1] -> {
                    flush()
                    val header = cells(t)
                    val rows = ArrayList<List<String>>()
                    i += 2
                    while (i < lines.size && '|' in lines[i] && lines[i].isNotBlank()) { rows += cells(lines[i]); i++ }
                    i--
                    out += MdBlock.Table(header, rows)
                }
                LIST.matches(line) -> {
                    flush()
                    val m = LIST.find(line)!!
                    val marker = m.groupValues[2].let { if (it.first().isDigit()) it.trimEnd(')', '.') + "." else "•" }
                    out += MdBlock.Item((m.groupValues[1].replace("\t", "    ").length / 2).coerceAtMost(4), marker, m.groupValues[3].trim())
                }
                else -> { if (paragraph.isNotEmpty()) paragraph.append(if (line.endsWith("  ")) "\n" else " "); paragraph.append(t) }
            }
            i++
        }
        flush()
        return out
    }

    private val INLINE = Regex("""(`[^`\n]+`)|(\*\*[^*\n]+\*\*)|(__[^_\n]+__)|(~~[^~\n]+~~)|(\*[^*\n]+\*)|((?<![\w])_[^_\n]+_(?![\w]))|(\[[^\]\n]+]\([^)\s]+[^)]*\))|(https?://[^\s<>)]+)""")

    /** Bold, italic, code, strike-through and links of one piece of text. */
    fun inline(text: String, link: Color, codeBackground: Color): AnnotatedString = buildAnnotatedString {
        var last = 0
        for (m in INLINE.findAll(text)) {
            append(text.substring(last, m.range.first))
            val v = m.value
            when {
                v.startsWith("`") -> { pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)); append(v.trim('`')); pop() }
                v.startsWith("**") || v.startsWith("__") -> { pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(inline(v.substring(2, v.length - 2), link, codeBackground)); pop() }
                v.startsWith("~~") -> { pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)); append(v.substring(2, v.length - 2)); pop() }
                v.startsWith("*") || v.startsWith("_") -> { pushStyle(SpanStyle(fontStyle = FontStyle.Italic)); append(inline(v.substring(1, v.length - 1), link, codeBackground)); pop() }
                else -> {
                    val label = if (v.startsWith("[")) v.substring(1, v.indexOf("](")) else v
                    val url = if (v.startsWith("[")) v.substring(v.indexOf("](") + 2, v.length - 1).substringBefore(' ') else v
                    val styles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
                    if (url.startsWith("http")) pushLink(LinkAnnotation.Url(url, styles)) else pushStyle(SpanStyle(color = link))
                    append(label)
                    pop()
                }
            }
            last = m.range.last + 1
        }
        append(text.substring(last))
    }
}

/** Shows Markdown (with the HTML Modrinth pages use): text, lists, tables, code and images. */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    val link = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    @Composable fun styled(s: String) = remember(s, link) { MarkdownParser.inline(s, link, codeBackground) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) when (b) {
            is MdBlock.Heading -> Text(
                styled(b.text),
                style = when (b.level) { 1 -> MaterialTheme.typography.headlineSmall; 2 -> MaterialTheme.typography.titleLarge; 3 -> MaterialTheme.typography.titleMedium; else -> MaterialTheme.typography.titleSmall },
                modifier = Modifier.padding(top = 6.dp),
            )
            is MdBlock.Paragraph -> Text(styled(b.text), style = MaterialTheme.typography.bodyMedium)
            is MdBlock.Image -> AsyncImage(model = b.url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp))
            is MdBlock.Code -> Box(Modifier.fillMaxWidth().background(codeBackground, MaterialTheme.shapes.small).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Text(b.text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            is MdBlock.Quote -> Row {
                Box(Modifier.width(3.dp).heightIn(min = 20.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Text(styled(b.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
            }
            is MdBlock.Item -> Row(Modifier.padding(start = (b.depth * 14).dp)) {
                Text(b.marker, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(22.dp))
                Text(styled(b.text), style = MaterialTheme.typography.bodyMedium)
            }
            is MdBlock.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)) {
                val columns = maxOf(b.header.size, b.rows.maxOfOrNull { it.size } ?: 0)
                @Composable fun row(cells: List<String>, header: Boolean) = Row(if (header) Modifier.background(codeBackground) else Modifier) {
                    repeat(columns) { c ->
                        Text(
                            styled(cells.getOrElse(c) { "" }), style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (header) FontWeight.Bold else null, modifier = Modifier.width(150.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
                row(b.header, true)
                b.rows.forEach { r -> HorizontalDivider(Modifier.width((150 * columns).dp), color = MaterialTheme.colorScheme.outlineVariant); row(r, false) }
            }
            MdBlock.Rule -> HorizontalDivider()
        }
    }
}
