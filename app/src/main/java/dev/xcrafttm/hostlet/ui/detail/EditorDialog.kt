package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.Grouped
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
    private val COMMENT = Regex("""(?m)(^|\s)(?:#|//).*$""")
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
            "conf" -> { paint(STRING, c.string); paint(COMMENT, c.comment); paint(KEY_COLON, c.key, 1); paint(KEY_EQUALS, c.key, 1); paint(LITERAL, c.literal) }
            "properties", "toml", "ini", "cfg", "secret" -> { paint(STRING, c.string); paint(COMMENT, c.comment); paint(SECTION, c.key); paint(KEY_EQUALS, c.key, 1); paint(LITERAL, c.literal) }
            "log" -> paint(LOG_PROBLEM, c.problem)
            else -> return AnnotatedString(text)
        }
        return AnnotatedString(text, spans)
    }
}

/** The file editor: structured Visual form mode for configs + syntax-highlighted Raw mode, validation and backup restore. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EditorDialog(file: OpenFile, vm: FilesViewModel) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui", Context.MODE_PRIVATE) }
    var wrap by remember { mutableStateOf(prefs.getBoolean("editor-wrap", true)) }
    var confirmClose by remember { mutableStateOf(false) }
    var syntaxWarning by remember { mutableStateOf<ConfigError?>(null) }
    val close = { if (file.changed) confirmClose = true else vm.close() }
    val name = file.path.substringAfterLast('/')
    val supportsVisual = remember(name) { ConfigDocument.supportsVisual(name) }
    val fields = remember(file.text, name) { if (supportsVisual) ConfigDocument.parse(file.text, name) else emptyList() }
    var visualMode by remember(file.path) { mutableStateOf(supportsVisual && ConfigDocument.parse(file.text, name).isNotEmpty()) }
    var optionQuery by remember(file.path, file.initialFilter) { mutableStateOf(file.initialFilter) }

    // The field keeps cursor and selection itself; the view model only gets the text.
    var value by remember(file.path) { mutableStateOf(TextFieldValue(file.text)) }
    if (value.text != file.text) value = value.copy(text = file.text)

    val colors = SyntaxColors(
        comment = MaterialTheme.colorScheme.outline, key = MaterialTheme.colorScheme.primary,
        string = MaterialTheme.colorScheme.tertiary, literal = MaterialTheme.colorScheme.secondary, problem = MaterialTheme.colorScheme.error,
    )
    val highlight = remember(name, colors) { VisualTransformation { TransformedText(Syntax.highlight(it.text, name, colors), OffsetMapping.Identity) } }

    fun requestSave() {
        val err = ConfigDocument.validate(file.text, name)
        if (err != null) syntaxWarning = err else vm.save()
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = {
                        if (file.canRestore) {
                            IconButton(onClick = vm::restoreBackup) { Icon(Icons.Rounded.History, stringResource(R.string.editor_restore)) }
                        }
                        if (!visualMode) {
                            IconToggleButton(checked = wrap, onCheckedChange = { wrap = it; prefs.edit().putBoolean("editor-wrap", it).apply() }) {
                                Icon(Icons.AutoMirrored.Rounded.WrapText, stringResource(R.string.editor_wrap))
                            }
                        }
                        IconButton(onClick = ::requestSave, enabled = file.changed) { Icon(Icons.Rounded.Save, stringResource(R.string.save)) }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
                if (supportsVisual) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Choice(
                            listOf(true, false),
                            visualMode,
                            label = { v -> stringResource(if (v) R.string.editor_visual else R.string.editor_raw) },
                        ) { visualMode = it }
                    }
                }
                if (visualMode) {
                    if (fields.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.editor_no_fields), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        val filteredFields = remember(fields, optionQuery) { ConfigDocument.filterFields(fields, optionQuery) }
                        OutlinedTextField(
                            value = optionQuery,
                            onValueChange = { optionQuery = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = {
                                if (optionQuery.isNotEmpty()) {
                                    IconButton(onClick = { optionQuery = "" }) {
                                        Icon(Icons.Rounded.Close, stringResource(R.string.clear))
                                    }
                                }
                            },
                            placeholder = { Text(stringResource(R.string.editor_search_options)) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        if (filteredFields.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.editor_no_matches), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            val grouped = remember(filteredFields) { filteredFields.groupBy { it.section } }
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                grouped.forEach { (section, sectionFields) ->
                                    Grouped(title = section.ifEmpty { null }) {
                                        sectionFields.forEach { f ->
                                            row {
                                                VisualConfigRow(f) { updated ->
                                                    vm.edit(ConfigDocument.update(file.text, name, f, updated))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val vertical = rememberScrollState()
                    val horizontal = rememberScrollState()
                    var viewport by remember { mutableIntStateOf(0) }
                    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    val margin = with(LocalDensity.current) { 28.dp.roundToPx() }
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
                    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it.height }) {
                        BasicTextField(
                            value = value,
                            onValueChange = { value = it; if (it.text != file.text) vm.edit(it.text) },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = highlight,
                            onTextLayout = { layout = it },
                            modifier = Modifier.fillMaxSize().verticalScroll(vertical)
                                .then(if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(horizontal))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
    syntaxWarning?.let { err ->
        AlertDialog(
            onDismissRequest = { syntaxWarning = null },
            title = { Text(stringResource(R.string.editor_validation_title)) },
            text = { Text(stringResource(R.string.editor_validation_line, err.line, err.message)) },
            confirmButton = {
                TextButton(onClick = { syntaxWarning = null; vm.save() }) {
                    Text(stringResource(R.string.editor_save_anyway), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { syntaxWarning = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(stringResource(R.string.files_discard_title)) },
        confirmButton = { TextButton(onClick = { confirmClose = false; vm.close() }) { Text(stringResource(R.string.files_discard)) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisualConfigRow(field: ConfigField, onChange: (ConfigValueKind) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(field.label, style = MaterialTheme.typography.titleSmall)
                Text(field.key, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.outline)
                field.comment?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (field.kind is ConfigValueKind.Bool) {
                Spacer(Modifier.width(12.dp))
                Switch(checked = field.kind.value, onCheckedChange = { onChange(ConfigValueKind.Bool(it)) })
            }
        }
        when (val k = field.kind) {
            is ConfigValueKind.Bool -> Unit
            is ConfigValueKind.Number -> {
                OutlinedTextField(
                    value = k.value,
                    onValueChange = { v ->
                        val cleaned = v.filterIndexed { i, c -> c.isDigit() || (c == '-' && i == 0) || (k.decimal && c == '.') }
                        onChange(ConfigValueKind.Number(cleaned, k.decimal))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (k.decimal) KeyboardType.Decimal else KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is ConfigValueKind.Text -> {
                OutlinedTextField(
                    value = k.value,
                    onValueChange = { onChange(ConfigValueKind.Text(it)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is ConfigValueKind.ListItems -> {
                var draft by remember(field.path) { mutableStateOf("") }
                if (k.items.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        k.items.forEachIndexed { idx, item ->
                            InputChip(
                                selected = false,
                                onClick = { onChange(ConfigValueKind.ListItems(k.items.filterIndexed { i, _ -> i != idx })) },
                                label = { Text(item) },
                                trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(stringResource(R.string.editor_add_item)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalIconButton(
                        enabled = draft.isNotBlank(),
                        onClick = {
                            val add = draft.trim()
                            draft = ""
                            onChange(ConfigValueKind.ListItems(k.items + add))
                        },
                    ) { Icon(Icons.Rounded.Add, stringResource(R.string.editor_add_item)) }
                }
            }
        }
    }
}
