package dev.xcrafttm.hostlet.ui.detail

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Editable value type in the visual config form. */
sealed interface ConfigValueKind {
    data class Bool(val value: Boolean) : ConfigValueKind
    data class Number(val value: String, val decimal: Boolean) : ConfigValueKind
    data class Text(val value: String) : ConfigValueKind
    data class ListItems(val items: List<String>) : ConfigValueKind
}

/** One structured field extracted from a YAML, TOML, JSON, or `.properties` file. */
data class ConfigField(
    val path: String,
    val section: String,
    val key: String,
    val label: String,
    val comment: String?,
    val kind: ConfigValueKind,
    val lineIndex: Int,
)

/** A syntax issue caught before saving a config file. */
data class ConfigError(val line: Int, val message: String)

/**
 * Lightweight, comment-preserving structured parser, in-place updater, and syntax validator for
 * common Minecraft server and plugin/mod config files (`.yml`, `.yaml`, `.toml`, `.json`,
 * `.properties`, `.cfg`, `.conf`, `.ini`).
 */
object ConfigDocument {
    private val VISUAL_EXTS = setOf("yml", "yaml", "toml", "json", "properties", "cfg", "conf", "ini")
    private val PRETTY_JSON = Json { prettyPrint = true }

    fun supportsVisual(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in VISUAL_EXTS

    /** Filters visual config fields by label, key, path, section, comment, or current value. */
    fun filterFields(fields: List<ConfigField>, query: String): List<ConfigField> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return fields
        return fields.filter { f ->
            f.label.lowercase().contains(q) ||
                f.key.lowercase().contains(q) ||
                f.path.lowercase().contains(q) ||
                f.section.lowercase().contains(q) ||
                (f.comment?.lowercase()?.contains(q) == true) ||
                when (val k = f.kind) {
                    is ConfigValueKind.Bool -> k.value.toString().contains(q)
                    is ConfigValueKind.Number -> k.value.lowercase().contains(q)
                    is ConfigValueKind.Text -> k.value.lowercase().contains(q)
                    is ConfigValueKind.ListItems -> k.items.any { it.lowercase().contains(q) }
                }
        }
    }

    fun humanLabel(key: String): String = key
        .replace('-', ' ')
        .replace('_', ' ')
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .trim()
        .replaceFirstChar { it.uppercase() }

    /** Parses [text] into editable fields; returns empty if unsupported or unparseable. */
    fun parse(text: String, fileName: String): List<ConfigField> = when (fileName.substringAfterLast('.', "").lowercase()) {
        "yml", "yaml" -> parseYaml(text)
        "json" -> parseJson(text)
        "conf" -> parseHocon(text)
        "toml", "properties", "cfg", "ini" -> parseKeyValue(text)
        else -> emptyList()
    }

    /** Updates [field] in [text] while preserving comments and surrounding formatting. */
    fun update(text: String, fileName: String, field: ConfigField, newValue: ConfigValueKind): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "json" -> updateJson(text, field.path, newValue)
            "yml", "yaml" -> updateYaml(text, field, newValue)
            "conf" -> updateHocon(text, field, newValue)
            else -> updateKeyValue(text, field, newValue, isToml = ext == "toml")
        }
    }

    /** Basic syntax validation before saving; returns null when valid. */
    fun validate(text: String, fileName: String): ConfigError? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "json" -> runCatching { Json.parseToJsonElement(text); null }.getOrElse { e ->
                val msg = e.message?.lineSequence()?.firstOrNull() ?: "Invalid JSON"
                val line = Regex("""offset\s+(\d+)""").find(msg)?.groupValues?.get(1)?.toIntOrNull()?.let { off ->
                    text.take(off.coerceAtMost(text.length)).count { it == '\n' } + 1
                } ?: 1
                ConfigError(line, msg)
            }
            "yml", "yaml" -> validateYaml(text)
            "conf" -> validateHocon(text)
            "toml" -> validateToml(text)
            else -> null
        }
    }

    // --------------------------------------------------------------------------------- YAML

    private fun parseYaml(text: String): List<ConfigField> {
        val lines = text.lines()
        val out = ArrayList<ConfigField>()
        val stack = ArrayList<Pair<Int, String>>() // indent to key
        val commentBuf = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed == "---") {
                commentBuf.clear()
                i++
                continue
            }
            if (trimmed.startsWith("#")) {
                commentBuf += trimmed.removePrefix("#").trim()
                i++
                continue
            }
            if (trimmed.startsWith("- ")) {
                commentBuf.clear()
                i++
                continue
            }
            val indent = raw.takeWhile { it == ' ' }.length
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.lastIndex)

            val colon = findUnquotedColon(trimmed)
            if (colon <= 0) {
                commentBuf.clear()
                i++
                continue
            }
            val key = trimmed.substring(0, colon).trim().trim('"', '\'')
            val rest = stripInlineComment(trimmed.substring(colon + 1)).trim()
            val comment = commentBuf.joinToString(" ").trim().takeIf { it.isNotEmpty() }
            commentBuf.clear()

            val section = stack.joinToString(" › ") { humanLabel(it.second) }
            val path = (stack.map { it.second } + key).joinToString(".")

            if (rest.isEmpty()) {
                // Peek next non-blank/non-comment line: list items or nested section?
                var next = i + 1
                while (next < lines.size && (lines[next].isBlank() || lines[next].trim().startsWith("#"))) next++
                if (next < lines.size) {
                    val nextRaw = lines[next]
                    val nextIndent = nextRaw.takeWhile { it == ' ' }.length
                    val nextTrim = nextRaw.trim()
                    if (nextTrim.startsWith("- ") && nextIndent >= indent) {
                        val items = ArrayList<String>()
                        var j = next
                        while (j < lines.size) {
                            val lr = lines[j]
                            val lt = lr.trim()
                            val li = lr.takeWhile { it == ' ' }.length
                            if (lt.isEmpty() || lt.startsWith("#")) { j++; continue }
                            if (li < nextIndent || !lt.startsWith("- ")) break
                            val itemVal = stripInlineComment(lt.removePrefix("- ")).trim().trim('"', '\'')
                            items += itemVal
                            j++
                        }
                        out += ConfigField(path, section, key, humanLabel(key), comment, ConfigValueKind.ListItems(items), i)
                        i = j
                        continue
                    } else if (nextIndent > indent) {
                        stack += indent to key
                        i++
                        continue
                    }
                }
                i++
                continue
            }

            if (rest == "[]" || (rest.startsWith("[") && rest.endsWith("]"))) {
                val inner = rest.substring(1, rest.length - 1).trim()
                val items = if (inner.isEmpty()) emptyList() else splitList(inner)
                out += ConfigField(path, section, key, humanLabel(key), comment, ConfigValueKind.ListItems(items), i)
            } else if (!rest.startsWith("{") && rest != "|" && rest != ">" && rest != "|-" && rest != ">-") {
                out += ConfigField(path, section, key, humanLabel(key), comment, parseScalar(rest), i)
            }
            i++
        }
        return out
    }

    private fun updateYaml(text: String, field: ConfigField, newValue: ConfigValueKind): String {
        val lines = text.lines().toMutableList()
        val idx = field.lineIndex
        if (idx !in lines.indices) return text
        val orig = lines[idx]
        val indent = orig.takeWhile { it == ' ' }.length
        val prefix = " ".repeat(indent)
        val colon = findUnquotedColon(orig.trim())
        if (colon <= 0) return text
        val keyPart = orig.trim().substring(0, colon)

        when (newValue) {
            is ConfigValueKind.Bool -> lines[idx] = "$prefix$keyPart: ${newValue.value}"
            is ConfigValueKind.Number -> lines[idx] = "$prefix$keyPart: ${newValue.value.ifBlank { "0" }}"
            is ConfigValueKind.Text -> {
                val rawRest = orig.trim().substring(colon + 1).trim()
                val quoted = when {
                    rawRest.startsWith("\"") -> "\"${newValue.value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
                    rawRest.startsWith("'") -> "'${newValue.value.replace("'", "''")}'"
                    needsYamlQuote(newValue.value) -> "\"${newValue.value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
                    else -> newValue.value
                }
                lines[idx] = "$prefix$keyPart: $quoted"
            }
            is ConfigValueKind.ListItems -> {
                val rawRest = stripInlineComment(orig.trim().substring(colon + 1)).trim()
                if (rawRest.startsWith("[") && rawRest.endsWith("]")) {
                    val formatted = newValue.items.joinToString(", ") { formatYamlItem(it) }
                    lines[idx] = "$prefix$keyPart: [$formatted]"
                } else {
                    // Replace indented "- item" lines beneath this key.
                    var j = idx + 1
                    var itemIndent = indent + 2
                    while (j < lines.size) {
                        val lt = lines[j].trim()
                        val li = lines[j].takeWhile { it == ' ' }.length
                        if (lt.isEmpty() || lt.startsWith("#")) break
                        if (li < indent || !lt.startsWith("- ")) break
                        itemIndent = li
                        j++
                    }
                    val replacement = if (newValue.items.isEmpty()) {
                        lines[idx] = "$prefix$keyPart: []"
                        emptyList()
                    } else {
                        lines[idx] = "$prefix$keyPart:"
                        newValue.items.map { " ".repeat(itemIndent) + "- ${formatYamlItem(it)}" }
                    }
                    val before = lines.subList(0, idx + 1).toList()
                    val after = lines.subList(j, lines.size).toList()
                    return (before + replacement + after).joinToString("\n")
                }
            }
        }
        return lines.joinToString("\n")
    }

    private fun validateYaml(text: String): ConfigError? {
        val lines = text.lines()
        for (i in lines.indices) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val leading = raw.takeWhile { it == ' ' || it == '\t' }
            if ('\t' in leading) return ConfigError(i + 1, "Tabs are not allowed in YAML indentation — use spaces.")
            val unclosed = findUnclosedQuote(stripInlineComment(trimmed))
            if (unclosed != null) return ConfigError(i + 1, "Unclosed $unclosed quote.")
            if (trimmed.contains('[') && !trimmed.contains(']') && !trimmed.startsWith("#")) {
                val rest = trimmed.substringAfter(':', "")
                if (rest.trim().startsWith("[") && !rest.trim().endsWith("]")) {
                    return ConfigError(i + 1, "Unclosed '[' bracket.")
                }
            }
        }
        return null
    }

    // ------------------------------------------------------------------------------- HOCON (.conf)

    private fun parseHocon(text: String): List<ConfigField> {
        val lines = text.lines()
        val out = ArrayList<ConfigField>()
        val stack = ArrayList<String>()
        val commentBuf = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty()) {
                commentBuf.clear()
                i++
                continue
            }
            if (trimmed.startsWith("#") || trimmed.startsWith("//")) {
                val c = if (trimmed.startsWith("//")) trimmed.drop(2) else trimmed.drop(1)
                commentBuf += c.trim()
                i++
                continue
            }
            val code = stripHoconComment(trimmed).trim()
            if (code.isEmpty()) {
                i++
                continue
            }
            if (code == "}" || code == "},") {
                if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                commentBuf.clear()
                i++
                continue
            }

            // Section header with brace: `log: {`, `log = {`, or `log {`
            val sepIdx = findHoconSeparator(code)
            if (sepIdx < 0) {
                val brace = code.indexOf('{')
                if (brace > 0 && code.substring(brace).trim() == "{") {
                    val key = code.substring(0, brace).trim().trim('"', '\'')
                    if (key.isNotEmpty()) stack += key
                }
                commentBuf.clear()
                i++
                continue
            }

            val key = code.substring(0, sepIdx).trim().trim('"', '\'')
            val rest = code.substring(sepIdx + 1).trim().trimEnd(',').trim()
            val comment = commentBuf.joinToString(" ").trim().takeIf { it.isNotEmpty() }
            commentBuf.clear()

            if (key.isEmpty()) {
                i++
                continue
            }

            // Nested object block
            if (rest == "{") {
                stack += key
                i++
                continue
            }
            // Empty or inline object (e.g. `foo: {}`) -> skip for visual form
            if (rest.startsWith("{")) {
                if (!rest.endsWith("}")) stack += key
                i++
                continue
            }

            val section = stack.joinToString(" › ") { humanLabel(it) }
            val path = (stack + key).joinToString(".")

            // Inline list: `key: [a, b]`
            if (rest.startsWith("[") && rest.endsWith("]")) {
                val inner = rest.substring(1, rest.length - 1).trim()
                val items = if (inner.isEmpty()) emptyList() else splitList(inner)
                out += ConfigField(path, section, key, humanLabel(key), comment, ConfigValueKind.ListItems(items), i)
                i++
                continue
            }

            // Multi-line list: `key: [` ... `]`
            if (rest == "[") {
                val items = ArrayList<String>()
                var j = i + 1
                var closed = false
                while (j < lines.size) {
                    val lc = stripHoconComment(lines[j]).trim()
                    if (lc.isEmpty()) { j++; continue }
                    if (lc == "]" || lc == "],") { closed = true; j++; break }
                    if (lc.startsWith("{")) {
                        // List of objects (e.g. complex blocks) — skip to matching `]`
                        var depth = 0
                        while (j < lines.size) {
                            val s = stripHoconComment(lines[j])
                            depth += s.count { it == '[' } - s.count { it == ']' }
                            j++
                            if (depth < 0) { closed = true; break }
                        }
                        items.clear()
                        break
                    }
                    items += lc.trimEnd(',').trim().trim('"', '\'')
                    j++
                }
                if (closed && (items.isNotEmpty() || j == i + 2)) {
                    out += ConfigField(path, section, key, humanLabel(key), comment, ConfigValueKind.ListItems(items), i)
                }
                i = j
                continue
            }

            // Scalar value
            if (rest.isNotEmpty()) {
                out += ConfigField(path, section, key, humanLabel(key), comment, parseScalar(rest), i)
            }
            i++
        }
        return out
    }

    private fun updateHocon(text: String, field: ConfigField, newValue: ConfigValueKind): String {
        val lines = text.lines().toMutableList()
        val idx = field.lineIndex
        if (idx !in lines.indices) return text
        val orig = lines[idx]
        val indent = orig.takeWhile { it == ' ' || it == '\t' }
        val trimmed = orig.trim()
        val sepIdx = findHoconSeparator(trimmed)
        if (sepIdx <= 0) return text
        val sep = trimmed[sepIdx]
        val keyPart = trimmed.substring(0, sepIdx).trimEnd()
        val sepOut = if (sep == '=') " = " else ": "
        val rawRest = stripHoconComment(trimmed.substring(sepIdx + 1)).trim()
        val trailingComma = if (rawRest.endsWith(",")) "," else ""
        val cleanRest = rawRest.trimEnd(',').trim()

        when (newValue) {
            is ConfigValueKind.Bool -> lines[idx] = "$indent$keyPart$sepOut${newValue.value}$trailingComma"
            is ConfigValueKind.Number -> lines[idx] = "$indent$keyPart$sepOut${newValue.value.ifBlank { "0" }}$trailingComma"
            is ConfigValueKind.Text -> {
                val quoted = when {
                    cleanRest.startsWith("\"") -> "\"${newValue.value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
                    cleanRest.startsWith("'") -> "'${newValue.value.replace("'", "\\'")}'"
                    needsYamlQuote(newValue.value) -> "\"${newValue.value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
                    else -> newValue.value
                }
                lines[idx] = "$indent$keyPart$sepOut$quoted$trailingComma"
            }
            is ConfigValueKind.ListItems -> {
                if (cleanRest == "[") {
                    var j = idx + 1
                    var itemIndent = "$indent  "
                    while (j < lines.size) {
                        val lc = stripHoconComment(lines[j]).trim()
                        if (lc == "]" || lc == "],") break
                        if (lc.isNotEmpty()) itemIndent = lines[j].takeWhile { it == ' ' || it == '\t' }
                        j++
                    }
                    if (j < lines.size) {
                        val before = lines.subList(0, idx + 1).toList()
                        val after = lines.subList(j, lines.size).toList()
                        val middle = newValue.items.map { "$itemIndent\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
                        return (before + middle + after).joinToString("\n")
                    }
                }
                val formatted = newValue.items.joinToString(", ") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
                lines[idx] = "$indent$keyPart$sepOut[$formatted]$trailingComma"
            }
        }
        return lines.joinToString("\n")
    }

    private fun validateHocon(text: String): ConfigError? {
        val lines = text.lines()
        var braceDepth = 0
        var bracketDepth = 0
        for (i in lines.indices) {
            val code = stripHoconComment(lines[i]).trim()
            if (code.isEmpty()) continue
            val unclosed = findUnclosedQuote(code)
            if (unclosed != null) return ConfigError(i + 1, "Unclosed $unclosed quote.")
            var q: Char? = null
            for (cIdx in code.indices) {
                val c = code[cIdx]
                if (q != null) {
                    if (c == q && (cIdx == 0 || code[cIdx - 1] != '\\')) q = null
                } else when (c) {
                    '"', '\'' -> q = c
                    '{' -> braceDepth++
                    '}' -> {
                        braceDepth--
                        if (braceDepth < 0) return ConfigError(i + 1, "Unexpected closing '}'.")
                    }
                    '[' -> bracketDepth++
                    ']' -> {
                        bracketDepth--
                        if (bracketDepth < 0) return ConfigError(i + 1, "Unexpected closing ']'.")
                    }
                }
            }
        }
        if (braceDepth > 0) return ConfigError(lines.size, "Unclosed '{' block.")
        if (bracketDepth > 0) return ConfigError(lines.size, "Unclosed '[' list.")
        return null
    }

    private fun findHoconSeparator(s: String): Int {
        var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) {
                if (c == q && (i == 0 || s[i - 1] != '\\')) q = null
            } else when (c) {
                '"', '\'' -> q = c
                ':', '=' -> return i
                '{', '[' -> return -1
            }
        }
        return -1
    }

    private fun stripHoconComment(s: String): String {
        var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) {
                if (c == q && (i == 0 || s[i - 1] != '\\')) q = null
            } else when (c) {
                '"', '\'' -> q = c
                '#' -> if (i == 0 || s[i - 1].isWhitespace()) return s.substring(0, i)
                '/' -> if (i + 1 < s.length && s[i + 1] == '/' && (i == 0 || s[i - 1].isWhitespace())) return s.substring(0, i)
            }
        }
        return s
    }

    // ---------------------------------------------------------------------- TOML / Properties

    private fun parseKeyValue(text: String): List<ConfigField> {
        val lines = text.lines()
        val out = ArrayList<ConfigField>()
        var section = ""
        val commentBuf = ArrayList<String>()
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty()) {
                commentBuf.clear()
                continue
            }
            if (trimmed.startsWith("#") || trimmed.startsWith(";")) {
                commentBuf += trimmed.drop(1).trim()
                continue
            }
            if (trimmed.startsWith("[") && trimmed.endsWith("]") && !trimmed.contains('=')) {
                section = trimmed.trim('[', ']').split('.').joinToString(" › ") { humanLabel(it) }
                commentBuf.clear()
                continue
            }
            val eq = trimmed.indexOf('=')
            if (eq <= 0) {
                commentBuf.clear()
                continue
            }
            val key = trimmed.substring(0, eq).trim()
            val rest = stripInlineComment(trimmed.substring(eq + 1)).trim()
            val comment = commentBuf.joinToString(" ").trim().takeIf { it.isNotEmpty() }
            commentBuf.clear()
            val path = if (section.isEmpty()) key else "$section.$key"
            val kind = if (rest.startsWith("[") && rest.endsWith("]")) {
                val inner = rest.substring(1, rest.length - 1).trim()
                ConfigValueKind.ListItems(if (inner.isEmpty()) emptyList() else splitList(inner))
            } else {
                parseScalar(rest)
            }
            out += ConfigField(path, section, key, humanLabel(key), comment, kind, i)
        }
        return out
    }

    private fun updateKeyValue(text: String, field: ConfigField, newValue: ConfigValueKind, isToml: Boolean): String {
        val lines = text.lines().toMutableList()
        val idx = field.lineIndex
        if (idx !in lines.indices) return text
        val orig = lines[idx]
        val eq = orig.indexOf('=')
        if (eq <= 0) return text
        val left = orig.substring(0, eq)
        val rawRight = orig.substring(eq + 1)
        val sep = if (rawRight.startsWith(" ")) " " else ""
        val formatted = when (newValue) {
            is ConfigValueKind.Bool -> newValue.value.toString()
            is ConfigValueKind.Number -> newValue.value.ifBlank { "0" }
            is ConfigValueKind.Text -> {
                val tr = rawRight.trim()
                when {
                    tr.startsWith("\"") || isToml -> "\"${newValue.value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
                    tr.startsWith("'") -> "'${newValue.value}'"
                    else -> newValue.value
                }
            }
            is ConfigValueKind.ListItems -> "[${newValue.items.joinToString(", ") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }}]"
        }
        lines[idx] = "$left=$sep$formatted"
        return lines.joinToString("\n")
    }

    private fun validateToml(text: String): ConfigError? {
        val lines = text.lines()
        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (trimmed.startsWith("[") && !trimmed.contains('=') && !trimmed.endsWith("]")) {
                return ConfigError(i + 1, "Unclosed section header '['.")
            }
            val unclosed = findUnclosedQuote(stripInlineComment(trimmed))
            if (unclosed != null) return ConfigError(i + 1, "Unclosed $unclosed quote.")
        }
        return null
    }

    // --------------------------------------------------------------------------------- JSON

    private fun parseJson(text: String): List<ConfigField> {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return emptyList()
        val out = ArrayList<ConfigField>()
        fun walk(obj: JsonObject, prefix: List<String>) {
            for ((k, v) in obj) {
                val section = prefix.joinToString(" › ") { humanLabel(it) }
                val path = (prefix + k).joinToString(".")
                when (v) {
                    is JsonObject -> walk(v, prefix + k)
                    is JsonPrimitive -> {
                        val kind = when {
                            v.isString -> ConfigValueKind.Text(v.content)
                            v.booleanOrNull != null -> ConfigValueKind.Bool(v.booleanOrNull!!)
                            v.longOrNull != null -> ConfigValueKind.Number(v.content, decimal = false)
                            v.doubleOrNull != null -> ConfigValueKind.Number(v.content, decimal = true)
                            else -> ConfigValueKind.Text(v.content)
                        }
                        out += ConfigField(path, section, k, humanLabel(k), null, kind, 0)
                    }
                    is JsonArray -> {
                        if (v.all { it is JsonPrimitive }) {
                            out += ConfigField(path, section, k, humanLabel(k), null, ConfigValueKind.ListItems(v.map { (it as JsonPrimitive).content }), 0)
                        }
                    }
                }
            }
        }
        walk(root, emptyList())
        return out
    }

    private fun updateJson(text: String, path: String, newValue: ConfigValueKind): String {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return text
        val parts = path.split('.')
        fun set(obj: JsonObject, idx: Int): JsonObject {
            val key = parts[idx]
            val map = LinkedHashMap<String, JsonElement>(obj)
            map[key] = if (idx == parts.lastIndex) {
                when (newValue) {
                    is ConfigValueKind.Bool -> JsonPrimitive(newValue.value)
                    is ConfigValueKind.Number -> {
                        if (newValue.decimal) JsonPrimitive(newValue.value.toDoubleOrNull() ?: 0.0)
                        else JsonPrimitive(newValue.value.toLongOrNull() ?: 0L)
                    }
                    is ConfigValueKind.Text -> JsonPrimitive(newValue.value)
                    is ConfigValueKind.ListItems -> JsonArray(newValue.items.map { JsonPrimitive(it) })
                }
            } else {
                val child = obj[key] as? JsonObject ?: JsonObject(emptyMap())
                set(child, idx + 1)
            }
            return JsonObject(map)
        }
        return PRETTY_JSON.encodeToString(JsonObject.serializer(), set(root, 0)) + "\n"
    }

    // ------------------------------------------------------------------------------ Helpers

    private fun parseScalar(raw: String): ConfigValueKind {
        val t = raw.trim()
        if ((t.startsWith("\"") && t.endsWith("\"") && t.length >= 2) || (t.startsWith("'") && t.endsWith("'") && t.length >= 2)) {
            return ConfigValueKind.Text(t.substring(1, t.length - 1))
        }
        return when (t.lowercase()) {
            "true" -> ConfigValueKind.Bool(true)
            "false" -> ConfigValueKind.Bool(false)
            else -> when {
                t.toLongOrNull() != null -> ConfigValueKind.Number(t, decimal = false)
                t.toDoubleOrNull() != null -> ConfigValueKind.Number(t, decimal = true)
                else -> ConfigValueKind.Text(t)
            }
        }
    }

    private fun needsYamlQuote(v: String): Boolean =
        v.isEmpty() || v.lowercase() in setOf("true", "false", "null", "yes", "no") || v.any { it in ":#{}[],&*?|<>=!%@`" } || v.startsWith(" ") || v.endsWith(" ")

    private fun formatYamlItem(v: String): String =
        if (needsYamlQuote(v)) "\"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\"" else v

    private fun findUnquotedColon(s: String): Int {
        var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) {
                if (c == q && (i == 0 || s[i - 1] != '\\')) q = null
            } else when (c) {
                '"', '\'' -> q = c
                ':' -> if (i + 1 == s.length || s[i + 1] == ' ' || s[i + 1] == '\t') return i
            }
        }
        return -1
    }

    private fun stripInlineComment(s: String): String {
        var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) {
                if (c == q && (i == 0 || s[i - 1] != '\\')) q = null
            } else when (c) {
                '"', '\'' -> q = c
                '#' -> if (i == 0 || s[i - 1].isWhitespace()) return s.substring(0, i)
            }
        }
        return s
    }

    private fun findUnclosedQuote(s: String): Char? {
        var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) {
                if (c == q && (i == 0 || s[i - 1] != '\\')) q = null
            } else if (c == '"' || c == '\'') {
                q = c
            }
        }
        return q
    }

    private fun splitList(inner: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var q: Char? = null
        for (i in inner.indices) {
            val c = inner[i]
            if (q != null) {
                if (c == q && (i == 0 || inner[i - 1] != '\\')) q = null else cur.append(c)
            } else when (c) {
                '"', '\'' -> q = c
                ',' -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
        }
        val last = cur.toString().trim()
        if (last.isNotEmpty()) out += last
        return out
    }
}
