package com.ras4ek.ras4code

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * A lightweight, always-rebuildable map of the current project: files, symbols, imports
 * and a short architecture note. The model reads the note and searches the map instead
 * of rescanning the whole project on every question.
 */
class ProjectMap(private val context: Context) {
    data class Symbol(val name: String, val kind: String, val line: Int)

    data class Entry(
        val path: String,
        val lang: String,
        val lines: Int,
        val size: Long,
        val symbols: List<Symbol>,
        val imports: List<String>,
    )

    data class Data(
        val root: String,
        val updated: Long,
        val signature: String,
        val truncated: Boolean,
        val entries: List<Entry>,
    )

    private val baseDir get() = File(context.filesDir, "project_maps")

    private fun sha1(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun key(root: File) = sha1(root.absolutePath).take(16)

    private fun dir(root: File) = File(baseDir, key(root))

    private fun indexFile(root: File) = File(dir(root), "index.json")

    private fun archFile(root: File) = File(dir(root), "architecture.md")

    private data class Scanned(val files: List<File>, val truncated: Boolean)

    private fun skipDir(name: String): Boolean {
        if (name.startsWith(".")) return true
        return name in SKIP_DIRS
    }

    private fun language(name: String): String? {
        val lower = name.lowercase()
        val dot = lower.lastIndexOf('.')
        if (dot < 0) return null
        return LANGS[lower.substring(dot + 1)]
    }

    private fun scan(root: File): Scanned {
        if (!root.isDirectory) return Scanned(emptyList(), false)
        val out = ArrayList<File>()
        var truncated = false
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = runCatching { current.listFiles() }.getOrNull()?.sortedBy { it.name } ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    if (!skipDir(child.name)) stack.add(child)
                } else if (child.isFile) {
                    if (out.size >= MAX_FILES) {
                        truncated = true
                        break
                    }
                    val ext = child.name.substringAfterLast('.', "").lowercase()
                    if (ext in BINARY_EXT || child.length() > MAX_FILE_BYTES) continue
                    out.add(child)
                }
            }
            if (truncated) break
        }
        out.sortBy { it.absolutePath }
        return Scanned(out, truncated)
    }

    private fun signature(root: File, files: List<File>): String {
        val sb = StringBuilder()
        for (file in files) {
            val rel = file.absolutePath.removePrefix(root.absolutePath).trimStart('/')
            sb.append(rel).append(':').append(file.length()).append(':').append(file.lastModified()).append('\n')
        }
        return sha1(sb.toString())
    }

    @Synchronized
    fun ensure(root: File, force: Boolean = false): Data {
        val scanned = scan(root)
        val sig = signature(root, scanned.files)
        if (!force) {
            loadIndex(root)?.takeIf { it.signature == sig }?.let { return it }
        }
        val entries = ArrayList<Entry>(scanned.files.size)
        for (file in scanned.files) {
            val rel = file.absolutePath.removePrefix(root.absolutePath).trimStart('/')
            val lang = language(file.name) ?: "other"
            val lines = runCatching { file.readLines() }.getOrNull()
            val lineCount = lines?.size ?: 0
            val symbols = if (lang != "other") symbolsFor(lang, lines.orEmpty()) else emptyList()
            val imports = if (lang != "other") importsFor(lines.orEmpty()) else emptyList()
            entries.add(Entry(rel, lang, lineCount, file.length(), symbols, imports))
        }
        val data = Data(root.absolutePath, System.currentTimeMillis(), sig, scanned.truncated, entries)
        runCatching {
            dir(root).mkdirs()
            indexFile(root).writeText(toJson(data).toString())
            archFile(root).writeText(architecture(data))
        }
        return data
    }

    /** Reads the last saved architecture note without touching the disk tree. */
    fun cachedArchitecture(root: File): String =
        archFile(root).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }.orEmpty()

    fun architectureFor(root: File): String = cachedArchitecture(root).ifBlank { architecture(ensure(root)) }

    fun find(root: File, query: String, limit: Int = 25): String {
        val data = ensure(root)
        val needle = query.trim()
        if (needle.isEmpty()) return "Пустой запрос."
        val hits = ArrayList<String>()
        for (entry in data.entries) {
            if (entry.path.contains(needle, ignoreCase = true)) {
                hits.add("${entry.path}:1 — файл (${entry.lang}, ${entry.lines} строк)")
            }
            for (s in entry.symbols) {
                if (s.name.contains(needle, ignoreCase = true)) {
                    hits.add("${entry.path}:${s.line} — ${s.kind} ${s.name}")
                }
            }
            for (imp in entry.imports) {
                if (imp.contains(needle, ignoreCase = true)) {
                    hits.add("${entry.path} — импорт $imp")
                }
            }
            if (hits.size >= limit * 3) break
        }
        val unique = hits.distinct().take(limit)
        return if (unique.isEmpty()) {
            "В карте проекта ничего не найдено по запросу «$needle». Файлов в карте: ${data.entries.size}."
        } else {
            buildString {
                appendLine("Найдено в карте проекта (${unique.size}):")
                unique.forEach { appendLine("• $it") }
            }.trim()
        }
    }

    fun fileOutline(root: File, query: String): String {
        val data = ensure(root)
        val needle = query.trim().trimStart('/')
        if (needle.isEmpty()) return "Укажите файл."
        val entry = data.entries.firstOrNull { it.path == needle }
            ?: data.entries.firstOrNull { it.path.endsWith("/$needle") }
            ?: data.entries.firstOrNull { it.path.endsWith(needle) }
            ?: data.entries.firstOrNull { it.path.contains(needle, ignoreCase = true) }
            ?: return "Файл «$needle» не найден в карте проекта."
        return buildString {
            appendLine("${entry.path} (${entry.lang}, ${entry.lines} строк, ${entry.size} байт)")
            if (entry.symbols.isEmpty()) appendLine("Символы: не распознаны") else {
                appendLine("Символы:")
                entry.symbols.forEach { appendLine("• строка ${it.line}: ${it.kind} ${it.name}") }
            }
            if (entry.imports.isNotEmpty()) {
                appendLine("Импорты:")
                entry.imports.forEach { appendLine("• $it") }
            }
        }.trim()
    }

    fun stats(root: File, data: Data = ensure(root)): String = buildString {
        appendLine("Карта проекта: ${data.root}")
        appendLine("Файлов: ${data.entries.size}${if (data.truncated) " (часть пропущена из-за лимита)" else ""}")
        val langCounts = data.entries.groupingBy { it.lang }.eachCount().entries
            .sortedByDescending { it.value }.joinToString(", ") { "${it.key}: ${it.value}" }
        appendLine("Языки: $langCounts")
        appendLine("Символов: ${data.entries.sumOf { it.symbols.size }}")
        appendLine("Сохранённая память по архитектуре: files/project_maps/${key(root)}/architecture.md")
    }.trim()

    private fun loadIndex(root: File): Data? = runCatching {
        val file = indexFile(root)
        if (!file.isFile) return null
        val o = JSONObject(file.readText())
        val arr = o.optJSONArray("entries") ?: JSONArray()
        val entries = ArrayList<Entry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val syms = ArrayList<Symbol>()
            val sa = e.optJSONArray("symbols")
            if (sa != null) for (j in 0 until sa.length()) {
                val s = sa.optJSONObject(j) ?: continue
                syms.add(Symbol(s.optString("name"), s.optString("kind"), s.optInt("line")))
            }
            val imps = ArrayList<String>()
            val ia = e.optJSONArray("imports")
            if (ia != null) for (j in 0 until ia.length()) {
                val value = ia.optString(j)
                if (value.isNotEmpty()) imps.add(value)
            }
            entries.add(
                Entry(
                    path = e.optString("path"),
                    lang = e.optString("lang"),
                    lines = e.optInt("lines"),
                    size = e.optLong("size"),
                    symbols = syms,
                    imports = imps,
                ),
            )
        }
        Data(
            root = o.optString("root"),
            updated = o.optLong("updated"),
            signature = o.optString("signature"),
            truncated = o.optBoolean("truncated"),
            entries = entries,
        )
    }.getOrNull()

    private fun toJson(data: Data): JSONObject {
        val entries = JSONArray()
        for (e in data.entries) {
            val syms = JSONArray()
            for (s in e.symbols) {
                syms.put(JSONObject().put("name", s.name).put("kind", s.kind).put("line", s.line))
            }
            val imps = JSONArray()
            for (i in e.imports) imps.put(i)
            entries.put(
                JSONObject()
                    .put("path", e.path)
                    .put("lang", e.lang)
                    .put("lines", e.lines)
                    .put("size", e.size)
                    .put("symbols", syms)
                    .put("imports", imps),
            )
        }
        return JSONObject()
            .put("root", data.root)
            .put("updated", data.updated)
            .put("signature", data.signature)
            .put("truncated", data.truncated)
            .put("entries", entries)
    }

    private fun architecture(data: Data): String {
        val sb = StringBuilder()
        sb.appendLine("# Живая карта проекта")
        sb.appendLine()
        sb.appendLine("Проект: ${data.root}")
        val langs = data.entries.groupingBy { it.lang }.eachCount().entries
            .sortedByDescending { it.value }.joinToString(", ") { "${it.key}: ${it.value}" }
        sb.appendLine("Файлов: ${data.entries.size}${if (data.truncated) " (часть не вошла в лимит)" else ""}. Языки: $langs.")
        sb.appendLine()
        val groups = data.entries.groupingBy { e ->
            val first = e.path.substringBefore('/', "")
            if (first.isEmpty()) "корень" else "$first/"
        }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
        if (groups.isNotEmpty()) {
            sb.appendLine("## Структура")
            groups.take(18).forEach { (name, count) -> sb.appendLine("- $name — $count файлов") }
            sb.appendLine()
        }
        val withSymbols = data.entries.filter { it.symbols.isNotEmpty() }
            .sortedWith(compareByDescending<Entry> { it.symbols.size }.thenBy { it.path })
        if (withSymbols.isNotEmpty()) {
            sb.appendLine("## Ключевые файлы и символы")
            for (entry in withSymbols.take(32)) {
                val shown = entry.symbols.take(10).joinToString(", ") { "${it.kind} ${it.name}" }
                val more = if (entry.symbols.size > 10) " …" else ""
                sb.appendLine("- ${entry.path}: $shown$more")
            }
            sb.appendLine()
        }
        val linked = data.entries.filter { it.imports.isNotEmpty() }.take(24)
        if (linked.isNotEmpty()) {
            sb.appendLine("## Связи (импорты)")
            for (entry in linked) {
                sb.appendLine("- ${entry.path} → ${entry.imports.take(6).joinToString(", ")}")
            }
            sb.appendLine()
        }
        sb.appendLine("Карта обновляется автоматически перед сообщениями и после работы агента. Используй chat_map_find и chat_map_file, чтобы не перечитывать проект целиком.")
        return sb.toString().take(7000)
    }

    private fun symbolsFor(lang: String, lines: List<String>): List<Symbol> {
        val out = ArrayList<Symbol>()
        val seen = HashSet<String>()
        fun add(kind: String, name: String, line: Int) {
            if (name.isBlank() || name in CONTROL_WORDS) return
            val key = "$kind:$name"
            if (seen.add(key) && out.size < MAX_SYMBOLS) out.add(Symbol(name, kind, line))
        }
        val limit = minOf(lines.size, 12000)
        for (i in 0 until limit) {
            val line = lines[i]
            when (lang) {
                "kt", "java", "cs" -> {
                    val cls = Regex("""^\s*(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:public|private|protected|internal|open|final|abstract|sealed|data|inner|enum|annotation|value|inline|suspend|override|operator|infix|tailrec|external|const|lateinit|companion|expect|actual|static|synchronized|native|transient|volatile|default)\s+)*(class|interface|object|enum class|enum|record|typealias)\s+([A-Za-z_]\w*)""")
                        .find(line)
                    if (cls != null) add(cls.groupValues[1], cls.groupValues[2], i + 1)
                    if (lang == "kt") {
                        val funMatch = Regex("""\bfun\s+(?:<[^>]+>\s+)?(?:[\w.<>?, ]+\.)?([A-Za-z_]\w*)\s*\(""").find(line)
                        if (funMatch != null) add("fun", funMatch.groupValues[1], i + 1)
                        val valMatch = Regex("""^\s*(?:(?:private|public|internal|protected|const|lateinit|override)\s+)*(?:val|var)\s+([A-Za-z_]\w*)""").find(line)
                        if (valMatch != null) add("val", valMatch.groupValues[1], i + 1)
                    }
                }
                "js", "ts", "jsx", "tsx", "vue", "svelte" -> {
                    val cls = Regex("""^\s*(?:export\s+)?(?:default\s+)?(?:abstract\s+)?(class|interface|type|enum|namespace)\s+([A-Za-z_$]\w*)""").find(line)
                    if (cls != null) add(cls.groupValues[1], cls.groupValues[2], i + 1)
                    val fn = Regex("""^\s*(?:export\s+)?(?:default\s+)?(?:async\s+)?function\s*\*?\s*([A-Za-z_$]\w*)""").find(line)
                    if (fn != null) add("function", fn.groupValues[1], i + 1)
                    val arrow = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$]\w*)\s*=\s*(?:async\s*)?(?:\([^)]*\)|[A-Za-z_$]\w*)\s*=>""").find(line)
                    if (arrow != null) add("function", arrow.groupValues[1], i + 1)
                }
                "py" -> {
                    val m = Regex("""^\s*(?:async\s+)?(def|class)\s+([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                }
                "go" -> {
                    val m = Regex("""^\s*(func)\s+(?:\([^)]*\)\s*)?([A-Za-z_]\w*)""").find(line)
                    if (m != null) add("func", m.groupValues[2], i + 1)
                    val t = Regex("""^\s*(type)\s+([A-Za-z_]\w*)""").find(line)
                    if (t != null) add("type", t.groupValues[2], i + 1)
                }
                "rs" -> {
                    val m = Regex("""^\s*(?:pub(?:\([^)]*\))?\s+)?(fn|struct|enum|trait|impl|type|const|static)\s+([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                }
                "c", "h", "cpp", "cc", "cxx", "hpp" -> {
                    val m = Regex("""^\s*(class|struct|enum|namespace|typedef)\s+([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                    val fn = Regex("""^[A-Za-z_][\w:<>,*&\s]*\s+([A-Za-z_]\w*)\s*\([^;]*\)\s*\{?\s*$""").find(line)
                    if (fn != null) add("fun", fn.groupValues[1], i + 1)
                }
                "swift" -> {
                    val m = Regex("""^\s*(?:(?:public|private|internal|fileprivate|open|final|static|class|override|mutating|@\w+)\s+)*(class|struct|enum|protocol|extension|func|typealias)\s+(?:\w+\.)?([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                }
                "php" -> {
                    val m = Regex("""^\s*(?:(?:public|private|protected|static|final|abstract)\s+)*(class|interface|trait|function)\s+([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                }
                "rb" -> {
                    val m = Regex("""^\s*(class|module|def)\s+([A-Za-z_]\w*)""").find(line)
                    if (m != null) add(m.groupValues[1], m.groupValues[2], i + 1)
                }
                "sh", "bash" -> {
                    val m = Regex("""^\s*(?:function\s+)?([A-Za-z_]\w*)\s*\(\s*\)""").find(line)
                    if (m != null) add("func", m.groupValues[1], i + 1)
                }
            }
        }
        return out
    }

    private fun importsFor(lines: List<String>): List<String> {
        val out = ArrayList<String>()
        val limit = minOf(lines.size, 12000)
        for (i in 0 until limit) {
            val raw = lines[i].trim()
            if (raw.isEmpty() || raw.startsWith("//") || raw.startsWith("#") && !raw.startsWith("#include")) continue
            val line = when {
                raw.startsWith("import ") || raw.startsWith("from ") ||
                    raw.startsWith("#include") || raw.startsWith("use ") ||
                    raw.startsWith("using ") || raw.startsWith("require(") ||
                    raw.startsWith("extern crate ") || raw.contains("require(") && raw.length < 200 ->
                    raw
                else -> continue
            }
            var value = ""
            val quoted = Regex("""["']([^"']+)["']""").find(line)?.groupValues?.get(1).orEmpty()
            if (quoted.isNotEmpty()) {
                value = quoted
            } else if (line.startsWith("from ")) {
                value = line.removePrefix("from ").substringBefore(" import").trim()
            } else if (line.startsWith("#include")) {
                value = line.removePrefix("#include").trim().trim('<', '>', '"')
            } else if (line.startsWith("import ")) {
                value = line.removePrefix("import ").substringBefore(" as ").trim()
            } else if (line.startsWith("use ")) {
                value = line.removePrefix("use ").substringBefore(" as ").substringBefore(';').trim()
            } else if (line.startsWith("using ")) {
                value = line.removePrefix("using ").substringBefore(';').trim()
            } else if (line.startsWith("extern crate ")) {
                value = line.removePrefix("extern crate ").substringBefore(';').trim()
            }
            value = value.trim().trimEnd(';')
            if (value.isNotEmpty() && value.length <= 160 && value !in out) {
                out.add(value)
                if (out.size >= 40) break
            }
        }
        return out
    }

    companion object {
        private const val MAX_FILES = 2500
        private const val MAX_FILE_BYTES = 400_000L
        private const val MAX_SYMBOLS = 80
        private val SKIP_DIRS = setOf(
            "node_modules", "build", "dist", "out", "target", "vendor", ".gradle",
            "coverage", "__pycache__", "venv", "Pods", "DerivedData", "jniLibs",
        )
        private val BINARY_EXT = setOf(
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "svgz", "mp3", "mp4", "wav", "ogg",
            "zip", "tar", "gz", "rar", "7z", "apk", "aab", "jar", "class", "dex", "so", "dll", "exe",
            "pdf", "ttf", "otf", "woff", "woff2", "db", "sqlite", "bin", "wasm", "p12", "keystore",
        )
        private val LANGS = mapOf(
            "kt" to "kt", "kts" to "kt", "java" to "java", "cs" to "cs",
            "js" to "js", "mjs" to "js", "cjs" to "js", "jsx" to "jsx", "ts" to "ts", "tsx" to "tsx",
            "vue" to "vue", "svelte" to "svelte", "py" to "py", "go" to "go", "rs" to "rs",
            "c" to "c", "h" to "h", "cpp" to "cpp", "cc" to "cpp", "cxx" to "cpp", "hpp" to "hpp",
            "swift" to "swift", "php" to "php", "rb" to "rb", "sh" to "sh", "bash" to "bash",
            "json" to "other", "yaml" to "other", "yml" to "other", "toml" to "other",
            "md" to "other", "txt" to "other", "xml" to "other", "html" to "other", "css" to "other",
            "sql" to "other", "gradle" to "other", "properties" to "other",
        )
        private val CONTROL_WORDS = setOf("if", "for", "while", "when", "switch", "catch", "return", "else", "try", "do")
    }
}
