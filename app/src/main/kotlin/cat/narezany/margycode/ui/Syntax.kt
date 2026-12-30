package cat.narezany.margycode.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private class Ink(val keyword: Color, val string: Color, val comment: Color, val number: Color, val call: Color, val punct: Color, val annotation: Color)

private val DarkInk = Ink(
    keyword = Color(0xFFC792EA), string = Color(0xFFC3E88D), comment = Color(0xFF6B7280),
    number = Color(0xFFF78C6C), call = Color(0xFF82AAFF), punct = Color(0xFF89DDFF), annotation = Color(0xFFFFCB6B),
)
private val LightInk = Ink(
    keyword = Color(0xFF8B2BB9), string = Color(0xFF2E7D32), comment = Color(0xFF6B7280),
    number = Color(0xFFC2410C), call = Color(0xFF1D4ED8), punct = Color(0xFF0E7490), annotation = Color(0xFF9A6700),
)

private val KEYWORDS = setOf(
    "abstract", "and", "as", "assert", "async", "await", "begin", "boolean", "break", "byte", "case", "catch",
    "char", "class", "companion", "const", "constructor", "continue", "data", "def", "default", "defer", "del",
    "delete", "do", "done", "double", "elif", "else", "end", "enum", "esac", "except", "export", "extends",
    "extern", "false", "fi", "final", "finally", "float", "fn", "for", "from", "fun", "func", "function", "global",
    "goto", "if", "implements", "import", "in", "inline", "instanceof", "int", "interface", "internal", "is",
    "lambda", "lateinit", "let", "long", "match", "mut", "namespace", "native", "new", "nil", "none", "nonlocal",
    "not", "null", "object", "open", "operator", "or", "out", "override", "package", "pass", "private", "protected",
    "pub", "public", "raise", "readonly", "record", "ref", "return", "sealed", "self", "short", "sizeof", "static",
    "struct", "super", "suspend", "switch", "synchronized", "template", "then", "this", "throw", "throws", "trait",
    "transient", "true", "try", "type", "typealias", "typedef", "typeof", "union", "unsigned", "use", "using", "val",
    "var", "vararg", "virtual", "void", "volatile", "when", "where", "while", "with", "yield",
    "echo", "cd", "printf", "read", "exit", "source", "alias", "unset", "shift",
)
private val SQL_WORDS = setOf(
    "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create", "table", "index",
    "view", "drop", "alter", "join", "left", "right", "inner", "outer", "on", "group", "by", "order", "limit",
    "offset", "having", "distinct", "union", "all", "primary", "key", "foreign", "references", "exists", "between",
    "like", "asc", "desc",
)
private val CSS_WORDS = setOf("important", "inherit", "initial", "unset", "none", "auto", "px", "em", "rem", "vh", "vw", "rgba", "rgb", "hsl", "var", "calc")
private val HASH_LANGS = setOf("py", "python", "pyw", "sh", "bash", "shell", "zsh", "fish", "yaml", "yml", "toml", "rb", "ruby", "r", "perl", "pl", "dockerfile", "makefile", "make", "ini", "conf", "cfg", "properties", "ps1", "powershell", "nix", "elixir", "ex", "nim", "cmake")
private val HTML_LANGS = setOf("html", "htm", "xhtml", "xml", "svg", "vue", "svelte")
private val CSS_LANGS = setOf("css", "scss", "sass", "less", "styl")
private val JSON_LANGS = setOf("json", "jsonc", "json5")
private val SQL_LANGS = setOf("sql", "mysql", "postgres", "postgresql", "sqlite", "plsql")

/** Syntax-coloured source for code blocks; the palette follows the theme (dark on AMOLED black). */
@Composable
fun rememberHighlighted(code: String, lang: String): AnnotatedString {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return remember(code, lang, dark) { highlight(code, lang, if (dark) DarkInk else LightInk) }
}

private fun highlight(code: String, lang: String, ink: Ink): AnnotatedString = buildAnnotatedString {
    val l = lang.trim().lowercase().substringBefore(' ')
    when {
        l in HTML_LANGS -> markup(code, ink)
        l in JSON_LANGS -> json(code, ink)
        else -> codeScan(code, l, ink)
    }
}

private fun AnnotatedString.Builder.piece(s: String, color: Color? = null, italic: Boolean = false, weight: FontWeight? = null) {
    if (s.isEmpty()) return
    if (color == null && !italic && weight == null) { append(s); return }
    withStyle(SpanStyle(color = color ?: Color.Unspecified, fontStyle = if (italic) FontStyle.Italic else null, fontWeight = weight)) { append(s) }
}

private fun isIdentChar(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

private fun scanString(code: String, start: Int, quote: Char): Int {
    val n = code.length
    var j = start + 1
    if (quote.code != 96 && j + 1 < n && code[j] == quote && code[j + 1] == quote) {
        val triple = quote.toString() + quote + quote
        val close = code.indexOf(triple, j + 2)
        return if (close < 0) n else close + 3
    }
    while (j < n) {
        val c = code[j]
        if (c == '\\') { j += 2; continue }
        if (c == quote) return j + 1
        if (quote.code != 96 && c == '\n') return j
        j++
    }
    return n
}

private fun AnnotatedString.Builder.codeScan(code: String, lang: String, ink: Ink) {
    val hashComments = lang in HASH_LANGS
    val sql = lang in SQL_LANGS
    val css = lang in CSS_LANGS
    val words = when {
        sql -> KEYWORDS + SQL_WORDS
        css -> KEYWORDS + CSS_WORDS
        else -> KEYWORDS
    }
    var i = 0
    val n = code.length
    while (i < n) {
        val ch = code[i]
        val next = if (i + 1 < n) code[i + 1] else ' '
        when {
            ch == '/' && next == '/' && !hashComments && !sql -> {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            ch == '/' && next == '*' -> {
                val close = code.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            hashComments && ch == '#' -> {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            css && ch == '#' -> {
                var j = i + 1
                while (j < n && code[j].isLetterOrDigit()) j++
                piece(code.substring(i, j), ink.number)
                i = j
            }
            sql && ch == '-' && next == '-' -> {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            ch == '"' || ch == '\'' || ch.code == 96 -> {
                val end = scanString(code, i, ch)
                piece(code.substring(i, end), ink.string)
                i = end
            }
            ch.isDigit() && !(i > 0 && isIdentChar(code[i - 1])) -> {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                piece(code.substring(i, j), ink.number)
                i = j
            }
            (ch == '@' || ch == '$') && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '_') -> {
                var j = i + 1
                while (j < n && isIdentChar(code[j])) j++
                piece(code.substring(i, j), ink.annotation)
                i = j
            }
            ch.isLetter() || ch == '_' -> {
                var j = i + 1
                while (j < n && isIdentChar(code[j])) j++
                val word = code.substring(i, j)
                when {
                    word.lowercase() in words -> piece(word, if (word == "true" || word == "false" || word == "null") ink.number else ink.keyword)
                    else -> {
                        var k = j
                        while (k < n && (code[k] == ' ' || code[k] == '\t')) k++
                        if (k < n && code[k] == '(') piece(word, ink.call) else append(word)
                    }
                }
                i = j
            }
            ch in "{}[]()<>+-*/%=!&|^~?:;,.\\" -> { piece(ch.toString(), ink.punct); i++ }
            else -> { append(ch); i++ }
        }
    }
}

private fun AnnotatedString.Builder.markup(code: String, ink: Ink) {
    var i = 0
    val n = code.length
    while (i < n) {
        when {
            code.startsWith("<!--", i) -> {
                val close = code.indexOf("-->", i + 4)
                val end = if (close < 0) n else close + 3
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            code[i] == '<' -> {
                piece("<", ink.punct)
                i++
                if (i < n && (code[i] == '/' || code[i] == '!' || code[i] == '?')) { piece(code[i].toString(), ink.punct); i++ }
                val nameStart = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '-' || code[i] == '_' || code[i] == ':' || code[i] == '.')) i++
                if (i > nameStart) piece(code.substring(nameStart, i), ink.keyword)
                while (i < n && code[i] != '>') {
                    val c = code[i]
                    when {
                        c == '"' || c == '\'' -> { val end = scanString(code, i, c); piece(code.substring(i, end), ink.string); i = end }
                        c.isLetter() || c == '_' || c == ':' || c == '@' || c == '#' -> {
                            val s = i
                            while (i < n && (code[i].isLetterOrDigit() || code[i] == '-' || code[i] == '_' || code[i] == ':' || code[i] == '@' || code[i] == '#' || code[i] == '.')) i++
                            var k = i
                            while (k < n && (code[k] == ' ' || code[k] == '\n' || code[k] == '\t')) k++
                            if (k < n && code[k] == '=') piece(code.substring(s, i), ink.annotation) else piece(code.substring(s, i))
                        }
                        c.isDigit() -> {
                            var j = i + 1
                            while (j < n && (code[j].isDigit() || code[j] == '.' || code[j] == '%')) j++
                            piece(code.substring(i, j), ink.number); i = j
                        }
                        c == '=' || c == '/' || c == '&' || c == ';' -> { piece(c.toString(), ink.punct); i++ }
                        else -> { append(c); i++ }
                    }
                }
                if (i < n && code[i] == '>') { piece(">", ink.punct); i++ }
            }
            code[i] == '&' -> {
                val semi = code.indexOf(';', i)
                if (semi > i && semi - i <= 10) { piece(code.substring(i, semi + 1), ink.number); i = semi + 1 } else { append('&'); i++ }
            }
            else -> { append(code[i]); i++ }
        }
    }
}

private fun AnnotatedString.Builder.json(code: String, ink: Ink) {
    var i = 0
    val n = code.length
    while (i < n) {
        val c = code[i]
        val next = if (i + 1 < n) code[i + 1] else ' '
        when {
            c == '"' -> {
                val end = scanString(code, i, c)
                var k = end
                while (k < n && (code[k] == ' ' || code[k] == '\n' || code[k] == '\t' || code[k] == '\r')) k++
                piece(code.substring(i, end), if (k < n && code[k] == ':') ink.annotation else ink.string)
                i = end
            }
            c == '/' && next == '/' -> {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            c == '/' && next == '*' -> {
                val close = code.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                piece(code.substring(i, end), ink.comment, italic = true)
                i = end
            }
            c.isDigit() || (c == '-' && i + 1 < n && code[i + 1].isDigit()) -> {
                var j = i + 1
                while (j < n && (code[j].isDigit() || code[j] == '.' || code[j] == 'e' || code[j] == 'E' || code[j] == '+' || code[j] == '-')) j++
                piece(code.substring(i, j), ink.number)
                i = j
            }
            c.isLetter() -> {
                var j = i + 1
                while (j < n && isIdentChar(code[j])) j++
                val w = code.substring(i, j)
                if (w == "true" || w == "false" || w == "null") piece(w, ink.keyword) else append(w)
                i = j
            }
            c in "{}[],:" -> { piece(c.toString(), ink.punct); i++ }
            else -> { append(c); i++ }
        }
    }
}
