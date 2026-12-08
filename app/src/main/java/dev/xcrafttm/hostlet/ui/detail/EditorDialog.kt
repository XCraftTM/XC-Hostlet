package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xcrafttm.hostlet.R

/** Colours of the editor's syntax highlighting. */
internal data class SyntaxColors(val comment: Color, val key: Color, val string: Color, val literal: Color, val problem: Color)

/**
 * Light syntax highlighting for the files a server has: comments, keys, strings and numbers in
 * properties/TOML/INI, YAML and JSON; warnings and errors in logs. Positions stay the same, only
 * colours are added.
 */
internal object Syntax {
    private val COMMENT = Regex("""(?m)(^|\s)#.*$""")
    private val STRING = Regex(""""(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)*'""")
    private val LITERAL = Regex("""(?<![\w.-])(?:true|false|null|yes|no|on|off|-?\d+(?:\.\d+)?)(?![\w.-])""")
    private val KEY_EQUALS = Regex("""(?m)^[ \t]*([\w.\-]+)[ \t]*(?==)""")
    private val KEY_COLON = Regex("""(?m)^[ \t-]*([\w.\-/ ]+?)(?=:(\s|$))""")
    private val SECTION = Regex("""(?m)^[ \t]*\[.*]\s*$""")
    private val JSON_KEY = Regex(""""(?:[^"\\\n]|\\.)*"(?=\s*:)""")
    private val LOG_PROBLEM = Regex("""(?m)^.*(?:WARN|ERROR|SEVERE|FATAL|Exception).*$""")

    /** Files up to this size are highlighted; beyond it the editor stays plain so typing stays fluid. */
    private const val LIMIT = 150_000

    fun highlight(text: String, fileName: String, c: SyntaxColors): AnnotatedString {
        if (text.length > LIMIT) return AnnotatedString(text)
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val spans = ArrayList<AnnotatedString.Range<SpanStyle>>()
        // Later rules must not paint inside what an earlier one took (e.g. a "#" inside a string).
        val taken = BooleanArray(text.length)
        fun paint(regex: Regex, color: Color, group: Int = 0) {
            for (m in regex.findAll(text)) {
                val r = (if (group == 0) m.range else m.groups[group]?.range) ?: continue
                if (r.isEmpty() || taken[r.first] || taken[r.last]) continue
                for (i in r) taken[i] = true
                spans += AnnotatedString.Range(SpanStyle(color = color), r.first, r.last + 1)
            }
        }
        when (ext) {
            "json", "json5", "mcmeta" -> { paint(JSON_KEY, c.key); paint(STRING, c.string); paint(LITERAL, c.literal) }
            "yml", "yaml" -> { paint(STRING, c.string); paint(COMMENT, c.comment); paint(KEY_COLON, c.key, 1); paint(LITERAL, c.literal) }
            "properties", "toml", "ini", "cfg", "conf", "secret" -> { paint(STRING, c.string); paint(COMMENT, c.comment); paint(SECTION, c.key); paint(KEY_EQUALS, c.key, 1); paint(LITERAL, c.literal) }
            "log" -> paint(LOG_PROBLEM, c.problem)
            else -> return AnnotatedString(text)
        }
        return AnnotatedString(text, spans)
    }
}

/** The file editor: coloured syntax, optional line wrapping, and the cursor stays in view. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorDialog(file: OpenFile, vm: FilesViewModel) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var wrap by remember { mutableStateOf(prefs.getBoolean("editor-wrap", true)) }
    var confirmClose by remember { mutableStateOf(false) }
    val close = { if (file.changed) confirmClose = true else vm.close() }
    // The field keeps cursor and selection itself; the view model only gets the text.
    var value by remember(file.path) { mutableStateOf(TextFieldValue(file.text)) }
    if (value.text != file.text) value = value.copy(text = file.text)

    val colors = SyntaxColors(
        comment = MaterialTheme.colorScheme.outline, key = MaterialTheme.colorScheme.primary,
        string = MaterialTheme.colorScheme.tertiary, literal = MaterialTheme.colorScheme.secondary, problem = MaterialTheme.colorScheme.error,
    )
    val name = file.path.substringAfterLast('/')
    val highlight = remember(name, colors) { VisualTransformation { TransformedText(Syntax.highlight(it.text, name, colors), OffsetMapping.Identity) } }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = {
                        IconToggleButton(checked = wrap, onCheckedChange = { wrap = it; prefs.edit().putBoolean("editor-wrap", it).apply() }) {
                            Icon(Icons.AutoMirrored.Rounded.WrapText, stringResource(R.string.editor_wrap))
                        }
                        IconButton(onClick = vm::save, enabled = file.changed) { Icon(Icons.Rounded.Save, stringResource(R.string.save)) }
                    },
                )
            },
        ) { pad ->
            val vertical = rememberScrollState()
            val horizontal = rememberScrollState()
            var viewport by remember { mutableIntStateOf(0) }
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            val margin = with(LocalDensity.current) { 28.dp.roundToPx() }
            // Keep the cursor's line visible: when it moves, and when the keyboard shrinks the view.
            LaunchedEffect(viewport, value.selection, layout) {
                val l = layout ?: return@LaunchedEffect
                if (viewport <= 0) return@LaunchedEffect
                val cursor = l.getCursorRect(value.selection.end.coerceIn(0, l.layoutInput.text.length))
                val top = cursor.top.toInt()
                val bottom = cursor.bottom.toInt()
                when {
                    bottom + margin > vertical.value + viewport -> vertical.scrollTo(bottom + margin - viewport)
                    top - margin < vertical.value -> vertical.scrollTo((top - margin).coerceAtLeast(0))
                }
            }
            Box(Modifier.padding(pad).fillMaxSize().imePadding().onSizeChanged { viewport = it.height }) {
                BasicTextField(
                    value = value,
                    onValueChange = { value = it; if (it.text != file.text) vm.edit(it.text) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    visualTransformation = highlight,
                    onTextLayout = { layout = it },
                    // Without wrapping, long lines stay whole and the view scrolls sideways instead.
                    modifier = Modifier.fillMaxSize().verticalScroll(vertical)
                        .then(if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(horizontal))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(stringResource(R.string.files_discard_title)) },
        confirmButton = { TextButton(onClick = { confirmClose = false; vm.close() }) { Text(stringResource(R.string.files_discard)) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
