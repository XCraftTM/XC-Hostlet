package dev.xcrafttm.hostlet.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/** One block of a Markdown document. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Image(val url: String, val linkUrl: String? = null, val maxWidthDp: Int? = null) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Details(val title: String, val blocks: List<MdBlock>) : MdBlock
    data class Item(val depth: Int, val marker: String, val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

/** An image embedded inline inside a line of text (e.g. a small icon in a heading). */
data class MdInlineImage(val url: String, val sizeSp: Int = 20)

/** Parsed inline text along with any inline images referenced via [appendInlineContent]. */
data class MdInline(val text: AnnotatedString, val images: Map<String, MdInlineImage>)

/**
 * A small Markdown reader for project pages and change notes as Modrinth has them: headings,
 * paragraphs, lists, nested quotes, collapsible `<details>`, code, rules, tables and images,
 * plus the HTML authors mix in (`<img>`, `<a>`, `<br>`, headings, `<center>` and friends).
 */
object MarkdownParser {
    private const val DETAILS_OPEN = "\u0001DETAILS_OPEN"
    private const val DETAILS_CLOSE = "\u0001DETAILS_CLOSE"
    private const val SUMMARY_PREFIX = "\u0001SUMMARY:"
    private const val WIDTH_PREFIX = "\u0001W="
    private const val SMALL_INLINE_PX = 48

    private val IMG_TAG = Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC = Regex("""\bsrc\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
    private val ATTR_WIDTH = Regex("""\bwidth\s*=\s*["']?(\d+)(%?)(?:px)?["']?""", RegexOption.IGNORE_CASE)
    private val A_TAG = Regex("""<a\b[^>]*?\bhref\s*=\s*(?:"([^"]+)"|'([^']+)')[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val H_TAG = Regex("""<h([1-6])\b[^>]*>(.*?)</h\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BLOCKQUOTE_TAG = Regex("""<blockquote\b[^>]*>(.*?)</blockquote>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SUMMARY_TAG = Regex("""<summary\b[^>]*>(.*?)</summary>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val BR_TAG = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val INLINE_CODE_SPAN = Regex("""`[^`\n]+`""")

    // Matches either a linked image [![alt](img)](link) or a standalone image ![alt](img).
    private val BLOCK_IMAGE = Regex("""\[\s*!\[([^\]]*)]\(\s*([^)\s]+)[^)]*\)\s*]\(\s*([^)\s]+)[^)]*\)|!\[([^\]]*)]\(\s*([^)\s]+)[^)]*\)""")
    private val LIST = Regex("""^(\s*)([-*+]|\d+[.)])\s+(.*)$""")
    private val TABLE_RULE = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")
    private val HR_RULE = Regex("""^([-*_])(\s*\1){2,}$""")

    /**
     * Turns the HTML that shows up in Markdown bodies into Markdown; other tags are dropped.
     * Fenced code blocks and inline backtick code spans are preserved verbatim so placeholders
     * like `` `/cmd <name>` `` are never stripped as HTML tags.
     */
    fun html(text: String): String {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.lines()
        val out = StringBuilder()
        val chunk = StringBuilder()
        var inFence: String? = null
        fun flushChunk() {
            if (chunk.isEmpty()) return
            out.append(transformHtmlOutsideCode(chunk.toString()))
            chunk.clear()
        }
        lines.forEachIndexed { idx, line ->
            val t = line.trimStart()
            val nl = if (idx < lines.lastIndex) "\n" else ""
            val fence = inFence
            if (fence != null) {
                out.append(line).append(nl)
                if (t.startsWith(fence)) inFence = null
            } else if (t.startsWith("```") || t.startsWith("~~~")) {
                flushChunk()
                inFence = t.take(3)
                out.append(line).append(nl)
            } else {
                chunk.append(line).append(nl)
            }
        }
        flushChunk()
        return out.toString()
    }

    private fun transformHtmlOutsideCode(chunk: String): String {
        val saved = ArrayList<String>()
        val protected = INLINE_CODE_SPAN.replace(chunk) { m ->
            val id = saved.size
            saved += m.value
            "\u0002$id\u0003"
        }
        var s = protected
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .let {
                BLOCKQUOTE_TAG.replace(it) { m ->
                    "\n" + m.groupValues[1].trim().lines().joinToString("\n") { line -> "> $line" } + "\n"
                }
            }
            .let { SUMMARY_TAG.replace(it) { m -> "\n$SUMMARY_PREFIX" + m.groupValues[1].replace('\n', ' ').trim() + "\n" } }
            .replace(Regex("<details\\b[^>]*>", RegexOption.IGNORE_CASE), "\n$DETAILS_OPEN\n")
            .replace(Regex("</details>", RegexOption.IGNORE_CASE), "\n$DETAILS_CLOSE\n")
            .let { H_TAG.replace(it) { m -> "\n" + "#".repeat(m.groupValues[1].toInt()) + " " + m.groupValues[2].replace('\n', ' ').trim() + "\n" } }
            .replace(Regex("<hr\\s*/?>", RegexOption.IGNORE_CASE), "\n---\n")
            .let {
                IMG_TAG.replace(it) { m ->
                    val attrs = m.groupValues[1]
                    val srcMatch = ATTR_SRC.find(attrs) ?: return@replace ""
                    val src = srcMatch.groupValues.drop(1).firstOrNull { g -> g.isNotEmpty() }.orEmpty()
                    val wMatch = ATTR_WIDTH.find(attrs)
                    val pxWidth = if (wMatch != null && wMatch.groupValues[2].isEmpty()) wMatch.groupValues[1].toIntOrNull() else null
                    val alt = if (pxWidth != null) "$WIDTH_PREFIX$pxWidth" else ""
                    "![$alt]($src)"
                }
            }
            .let {
                A_TAG.replace(it) { m ->
                    val href = m.groupValues[1].ifEmpty { m.groupValues[2] }
                    "[" + m.groupValues[3].trim() + "](" + href + ")"
                }
            }
            .replace(Regex("</(p|div|center|ul|ol|table|tr)>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li\\b[^>]*>", RegexOption.IGNORE_CASE), "\n- ")
            .replace(Regex("</?(b|strong)\\b[^>]*>", RegexOption.IGNORE_CASE), "**")
            .replace(Regex("</?(i|em)\\b[^>]*>", RegexOption.IGNORE_CASE), "*")
            .replace(Regex("</?(s|del)\\b[^>]*>", RegexOption.IGNORE_CASE), "~~")
            .replace(Regex("</?code\\b[^>]*>", RegexOption.IGNORE_CASE), "`")
            // Convert <br> without breaking blockquotes or turning single line breaks into blank paragraphs.
            .lines().joinToString("\n") { line ->
                if (!BR_TAG.containsMatchIn(line)) line
                else {
                    val quotePrefix = Regex("""^(\s*(?:>\s*)+)""").find(line)?.groupValues?.get(1).orEmpty()
                    val withoutTrailing = line.replace(Regex("""<br\s*/?>\s*$""", RegexOption.IGNORE_CASE), "  ")
                    BR_TAG.replace(withoutTrailing, "  \n$quotePrefix")
                }
            }
            .replace(Regex("</?[a-zA-Z][^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")

        if (saved.isNotEmpty()) {
            s = Regex("\u0002(\\d+)\u0003").replace(s) { m -> saved.getOrElse(m.groupValues[1].toInt()) { "" } }
        }
        return s
    }

    private fun widthHint(alt: String): Int? =
        if (alt.startsWith(WIDTH_PREFIX)) alt.removePrefix(WIDTH_PREFIX).toIntOrNull() else null

    private fun cells(line: String) = line.trim().trim('|').split('|').map { it.trim() }

    fun parse(source: String): List<MdBlock> = parseLines(html(source).lines(), depth = 0)

    private fun parseLines(lines: List<String>, depth: Int): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        val paragraph = StringBuilder()

        fun flush() {
            if (paragraph.isBlank()) { paragraph.clear(); return }
            val text = paragraph.toString()
            // Extract standalone / large images as their own blocks while keeping tiny inline icons inside text.
            var cursor = 0
            val pending = StringBuilder()
            fun flushPending() {
                pending.toString().trim().takeIf { it.isNotEmpty() }?.let { out += MdBlock.Paragraph(it) }
                pending.clear()
            }
            val matches = BLOCK_IMAGE.findAll(text).toList()
            val nonImageText = BLOCK_IMAGE.replace(text, "").trim()
            for (m in matches) {
                val linked = m.groupValues[2].isNotEmpty()
                val alt = if (linked) m.groupValues[1] else m.groupValues[4]
                val imgUrl = if (linked) m.groupValues[2] else m.groupValues[5]
                val linkUrl = if (linked) m.groupValues[3] else null
                val w = widthHint(alt)
                val keepInline = w != null && w <= SMALL_INLINE_PX && nonImageText.isNotEmpty()
                if (keepInline) {
                    pending.append(text.substring(cursor, m.range.last + 1))
                } else {
                    pending.append(text.substring(cursor, m.range.first))
                    flushPending()
                    out += MdBlock.Image(url = imgUrl, linkUrl = linkUrl, maxWidthDp = w)
                }
                cursor = m.range.last + 1
            }
            pending.append(text.substring(cursor))
            flushPending()
            paragraph.clear()
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t == DETAILS_OPEN && depth < 8 -> {
                    flush()
                    var open = 1
                    val inner = ArrayList<String>()
                    var title = ""
                    i++
                    while (i < lines.size && open > 0) {
                        val lt = lines[i].trim()
                        when {
                            lt == DETAILS_OPEN -> { open++; inner += lines[i] }
                            lt == DETAILS_CLOSE -> { open--; if (open > 0) inner += lines[i] }
                            open == 1 && title.isEmpty() && lt.startsWith(SUMMARY_PREFIX) -> title = lt.removePrefix(SUMMARY_PREFIX).trim()
                            else -> inner += lines[i]
                        }
                        i++
                    }
                    i--
                    out += MdBlock.Details(title.ifBlank { "Details" }, parseLines(inner, depth + 1))
                }
                t == DETAILS_OPEN || t == DETAILS_CLOSE -> flush()
                t.startsWith(SUMMARY_PREFIX) -> {
                    flush()
                    val title = t.removePrefix(SUMMARY_PREFIX).trim()
                    if (title.isNotEmpty()) out += MdBlock.Heading(4, title)
                }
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
                HR_RULE.matches(t) -> { flush(); out += MdBlock.Rule }
                t.startsWith(">") && depth < 8 -> {
                    flush()
                    val quoteLines = ArrayList<String>()
                    while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                        val stripped = lines[i].trimStart().removePrefix(">").let { if (it.startsWith(" ")) it.substring(1) else it }
                        quoteLines += stripped
                        i++
                    }
                    i--
                    val inner = parseLines(quoteLines, depth + 1)
                    if (inner.isNotEmpty()) out += MdBlock.Quote(inner)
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
                else -> {
                    val hardBreak = line.endsWith("  ")
                    if (paragraph.isNotEmpty() && !paragraph.endsWith("\n")) paragraph.append(" ")
                    paragraph.append(t)
                    if (hardBreak) paragraph.append("\n")
                }
            }
            i++
        }
        flush()
        return out
    }

    private val INLINE = Regex(
        """(\\[\\`*_{}\[\]()#+\-.!~])""" +
            """|(`[^`\n]+`)""" +
            """|(\[\s*!\[[^\]]*]\(\s*[^)\s]+[^)]*\)\s*]\(\s*[^)\s]+[^)]*\))""" +
            """|(!\[[^\]]*]\(\s*[^)\s]+[^)]*\))""" +
            """|(\*\*\*[^*\n]+\*\*\*)""" +
            """|(___[^_\n]+___)""" +
            """|(\*\*[^*\n]+\*\*)""" +
            """|(__[^_\n]+__)""" +
            """|(~~[^~\n]+~~)""" +
            """|(\*[^*\n]+\*)""" +
            """|((?<![\w])_[^_\n]+_(?![\w]))""" +
            """|(\[[^\]\n]+]\(\s*[^)\s]+[^)]*\))""" +
            """|(https?://[^\s<>)]+)""",
    )

    /** Bold, italic, code, strike-through, links and inline images of one piece of text. */
    fun inlineWithImages(text: String, link: Color, codeBackground: Color): MdInline {
        val images = LinkedHashMap<String, MdInlineImage>()
        val styled = buildInline(text, link, codeBackground, images)
        return MdInline(styled, images)
    }

    /** Bold, italic, code, strike-through and links of one piece of text. */
    fun inline(text: String, link: Color, codeBackground: Color): AnnotatedString =
        inlineWithImages(text, link, codeBackground).text

    private fun buildInline(
        text: String,
        link: Color,
        codeBackground: Color,
        images: MutableMap<String, MdInlineImage>,
    ): AnnotatedString = buildAnnotatedString {
        var last = 0
        for (m in INLINE.findAll(text)) {
            append(text.substring(last, m.range.first))
            val v = m.value
            when {
                v.startsWith("\\") && v.length == 2 -> append(v[1])
                v.startsWith("`") -> {
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground))
                    append(v.substring(1, v.length - 1))
                    pop()
                }
                v.startsWith("!") || (v.startsWith("[") && BLOCK_IMAGE.matches(v)) -> {
                    val bm = BLOCK_IMAGE.matchEntire(v)
                    if (bm != null) {
                        val linked = bm.groupValues[2].isNotEmpty()
                        val alt = if (linked) bm.groupValues[1] else bm.groupValues[4]
                        val imgUrl = if (linked) bm.groupValues[2] else bm.groupValues[5]
                        val linkUrl = if (linked) bm.groupValues[3] else null
                        val sizeSp = (widthHint(alt) ?: 22).coerceIn(14, 36)
                        val id = "img_${images.size}"
                        images[id] = MdInlineImage(imgUrl, sizeSp)
                        val hasLink = linkUrl != null && linkUrl.startsWith("http")
                        if (hasLink) pushLink(LinkAnnotation.Url(linkUrl))
                        appendInlineContent(id, alt.takeUnless { it.startsWith(WIDTH_PREFIX) }.orEmpty().ifBlank { " " })
                        if (hasLink) pop()
                    } else {
                        append(v)
                    }
                }
                v.startsWith("***") || v.startsWith("___") -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                    append(buildInline(v.substring(3, v.length - 3), link, codeBackground, images))
                    pop()
                }
                v.startsWith("**") || v.startsWith("__") -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(buildInline(v.substring(2, v.length - 2), link, codeBackground, images))
                    pop()
                }
                v.startsWith("~~") -> {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(buildInline(v.substring(2, v.length - 2), link, codeBackground, images))
                    pop()
                }
                v.startsWith("*") || v.startsWith("_") -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(buildInline(v.substring(1, v.length - 1), link, codeBackground, images))
                    pop()
                }
                v.startsWith("[") -> {
                    val split = v.indexOf("](")
                    val label = v.substring(1, split)
                    val url = v.substring(split + 2, v.length - 1).trim().substringBefore(' ')
                    val styles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
                    if (url.startsWith("http")) pushLink(LinkAnnotation.Url(url, styles)) else pushStyle(SpanStyle(color = link))
                    append(buildInline(label, link, codeBackground, images))
                    pop()
                }
                else -> {
                    val clean = v.trimEnd('.', ',', ';', ':')
                    val trail = v.substring(clean.length)
                    val styles = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
                    pushLink(LinkAnnotation.Url(clean, styles))
                    append(clean)
                    pop()
                    if (trail.isNotEmpty()) append(trail)
                }
            }
            last = m.range.last + 1
        }
        append(text.substring(last))
    }
}

/** Shows Markdown (with the HTML Modrinth pages use): text, lists, quotes, details, tables, code and images. */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    val link = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    MarkdownBlocks(blocks, link, codeBackground, modifier)
}

@Composable
private fun MdText(
    raw: String,
    link: Color,
    codeBackground: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
) {
    val parsed = remember(raw, link, codeBackground) { MarkdownParser.inlineWithImages(raw, link, codeBackground) }
    val inlineContent = remember(parsed.images) {
        parsed.images.mapValues { (_, img) ->
            InlineTextContent(Placeholder(img.sizeSp.sp, img.sizeSp.sp, PlaceholderVerticalAlign.TextCenter)) {
                AsyncImage(model = img.url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
    Text(parsed.text, modifier = modifier, style = style, fontWeight = fontWeight, inlineContent = inlineContent)
}

@Composable
private fun MarkdownBlocks(blocks: List<MdBlock>, link: Color, codeBackground: Color, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val quoteBar = MaterialTheme.colorScheme.outlineVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) when (b) {
            is MdBlock.Heading -> MdText(
                b.text, link, codeBackground,
                style = when (b.level) {
                    1 -> MaterialTheme.typography.headlineSmall
                    2 -> MaterialTheme.typography.titleLarge
                    3 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.titleSmall
                },
                modifier = Modifier.padding(top = 6.dp),
            )
            is MdBlock.Paragraph -> MdText(b.text, link, codeBackground, style = MaterialTheme.typography.bodyMedium)
            is MdBlock.Image -> {
                var imgMod = Modifier
                    .let { if (b.maxWidthDp != null) it.widthIn(max = b.maxWidthDp.dp) else it.fillMaxWidth() }
                    .heightIn(max = 360.dp)
                    .clip(RoundedCornerShape(10.dp))
                val target = b.linkUrl?.takeIf { it.startsWith("http") }
                if (target != null) imgMod = imgMod.clickable { try { uriHandler.openUri(target) } catch (_: Exception) {} }
                AsyncImage(model = b.url, contentDescription = null, contentScale = ContentScale.Fit, modifier = imgMod)
            }
            is MdBlock.Code -> Box(Modifier.fillMaxWidth().background(codeBackground, MaterialTheme.shapes.small).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Text(b.text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            is MdBlock.Quote -> Box(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawRoundRect(
                            color = quoteBar,
                            topLeft = Offset.Zero,
                            size = Size(3.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                    .padding(start = 13.dp, top = 2.dp, bottom = 2.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    MarkdownBlocks(b.blocks, link, codeBackground)
                }
            }
            is MdBlock.Details -> {
                var open by rememberSaveable(b.title) { mutableStateOf(false) }
                Surface(shape = Expressive.Card, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                null, tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            MdText(b.title, link, codeBackground, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        }
                        AnimatedVisibility(visible = open) {
                            MarkdownBlocks(b.blocks, link, codeBackground, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp))
                        }
                    }
                }
            }
            is MdBlock.Item -> Row(Modifier.padding(start = (b.depth * 14).dp)) {
                Text(b.marker, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(22.dp))
                MdText(b.text, link, codeBackground, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
            is MdBlock.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)) {
                val columns = maxOf(b.header.size, b.rows.maxOfOrNull { it.size } ?: 0)
                @Composable fun row(cells: List<String>, header: Boolean) = Row(if (header) Modifier.background(codeBackground) else Modifier) {
                    repeat(columns) { c ->
                        MdText(
                            cells.getOrElse(c) { "" }, link, codeBackground,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (header) FontWeight.Bold else null,
                            modifier = Modifier.width(150.dp).padding(horizontal = 8.dp, vertical = 6.dp),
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
