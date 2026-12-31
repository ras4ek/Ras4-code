package com.ras4ek.ras4code.ui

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

/** One syntax palette: every token kind gets a colour that fits the current theme. */
private class CodePalette(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val call: Color,
    val punct: Color,
    val annotation: Color,
)

private val DarkPalette = CodePalette(
    keyword = Color(0xFFC792EA),
    string = Color(0xFFC3E88D),
    comment = Color(0xFF6B7280),
    number = Color(0xFFF78C6C),
    call = Color(0xFF82AAFF),
    punct = Color(0xFF89DDFF),
    annotation = Color(0xFFFFCB6B),
)

private val LightPalette = CodePalette(
    keyword = Color(0xFF8B2BB9),
    string = Color(0xFF2E7D32),
    comment = Color(0xFF6B7280),
    number = Color(0xFFC2410C),
    call = Color(0xFF1D4ED8),
    punct = Color(0xFF0E7490),
    annotation = Color(0xFF9A6700),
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

private val CSS_WORDS = setOf(
    "important", "inherit", "initial", "unset", "none", "auto", "px", "em", "rem", "vh", "vw",
    "rgba", "rgb", "hsl", "var", "calc",
)

private val HASH_LANGS = setOf(
    "py", "python", "pyw", "sh", "bash", "shell", "zsh", "fish", "yaml", "yml", "toml", "rb", "ruby", "r",
    "perl", "pl", "dockerfile", "makefile", "make", "ini", "conf", "cfg", "properties", "ps1", "powershell",
    "nix", "elixir", "ex", "nim", "cmake",
)
private val HTML_LANGS = setOf("html", "htm", "xhtml", "xml", "svg", "vue", "svelte")
private val CSS_LANGS = setOf("css", "scss", "sass", "less", "styl")
private val JSON_LANGS = setOf("json", "jsonc", "json5")
private val SQL_LANGS = setOf("sql", "mysql", "postgres", "postgresql", "sqlite", "plsql")

/** Syntax-coloured code for fenced blocks; the palette follows the background brightness. */
@Composable
fun rememberHighlighted(code: String, lang: String): AnnotatedString {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return remember(code, lang, dark) { colourCode(code, lang, if (dark) DarkPalette else LightPalette) }
}

private fun colourCode(code: String, lang: String, palette: CodePalette): AnnotatedString = buildAnnotatedString {
    val name = lang.trim().lowercase().substringBefore(' ')
    when {
        name in HTML_LANGS -> paintMarkup(code, palette)
        name in JSON_LANGS -> paintJson(code, palette)
        else -> paintGeneric(code, name, palette)
    }
}

private fun AnnotatedString.Builder.paint(
    text: String,
    colour: Color? = null,
    italic: Boolean = false,
    weight: FontWeight? = null,
) {
    if (text.isEmpty()) return
    if (colour == null && !italic && weight == null) {
        append(text)
        return
    }
    withStyle(SpanStyle(color = colour ?: Color.Unspecified, fontStyle = if (italic) FontStyle.Italic else null, fontWeight = weight)) {
        append(text)
    }
}

private fun identifierPart(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

/** Where a quoted string that starts at [start] ends (exclusive). */
private fun quotedEnd(code: String, start: Int, quote: Char): Int {
    val n = code.length
    var at = start + 1
    if (quote.code != 96 && at + 1 < n && code[at] == quote && code[at + 1] == quote) {
        val triple = "$quote$quote$quote"
        val close = code.indexOf(triple, at + 2)
        return if (close < 0) n else close + 3
    }
    while (at < n) {
        val c = code[at]
        if (c == '\\') {
            at += 2
            continue
        }
        if (c == quote) return at + 1
        if (quote.code != 96 && c == '\n') return at
        at++
    }
    return n
}

private fun lineEnd(code: String, from: Int): Int =
    code.indexOf('\n', from).let { if (it < 0) code.length else it }

private fun AnnotatedString.Builder.paintGeneric(code: String, lang: String, palette: CodePalette) {
    val hashComments = lang in HASH_LANGS
    val sqlLike = lang in SQL_LANGS
    val cssLike = lang in CSS_LANGS
    val reserved = when {
        sqlLike -> KEYWORDS + SQL_WORDS
        cssLike -> KEYWORDS + CSS_WORDS
        else -> KEYWORDS
    }
    var at = 0
    val n = code.length
    while (at < n) {
        val c = code[at]
        val next = if (at + 1 < n) code[at + 1] else ' '
        when {
            c == '/' && next == '/' && !hashComments && !sqlLike -> {
                val end = lineEnd(code, at)
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            c == '/' && next == '*' -> {
                val close = code.indexOf("*/", at + 2)
                val end = if (close < 0) n else close + 2
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            hashComments && c == '#' -> {
                val end = lineEnd(code, at)
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            cssLike && c == '#' -> {
                var end = at + 1
                while (end < n && code[end].isLetterOrDigit()) end++
                paint(code.substring(at, end), palette.number)
                at = end
            }
            sqlLike && c == '-' && next == '-' -> {
                val end = lineEnd(code, at)
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            c == '"' || c == '\'' || c.code == 96 -> {
                val end = quotedEnd(code, at, c)
                paint(code.substring(at, end), palette.string)
                at = end
            }
            c.isDigit() && !(at > 0 && identifierPart(code[at - 1])) -> {
                var end = at + 1
                while (end < n && (code[end].isLetterOrDigit() || code[end] == '.' || code[end] == '_')) end++
                paint(code.substring(at, end), palette.number)
                at = end
            }
            (c == '@' || c == '$') && at + 1 < n && (code[at + 1].isLetter() || code[at + 1] == '_') -> {
                var end = at + 1
                while (end < n && identifierPart(code[end])) end++
                paint(code.substring(at, end), palette.annotation)
                at = end
            }
            c.isLetter() || c == '_' -> {
                var end = at + 1
                while (end < n && identifierPart(code[end])) end++
                val word = code.substring(at, end)
                if (word.lowercase() in reserved) {
                    val lit = word == "true" || word == "false" || word == "null"
                    paint(word, if (lit) palette.number else palette.keyword)
                } else {
                    var look = end
                    while (look < n && (code[look] == ' ' || code[look] == '\t')) look++
                    if (look < n && code[look] == '(') paint(word, palette.call) else append(word)
                }
                at = end
            }
            c in "{}[]()<>+-*/%=!&|^~?:;,.\\" -> {
                paint(c.toString(), palette.punct)
                at++
            }
            else -> {
                append(c)
                at++
            }
        }
    }
}

private fun AnnotatedString.Builder.paintMarkup(code: String, palette: CodePalette) {
    var at = 0
    val n = code.length
    while (at < n) {
        when {
            code.startsWith("<!--", at) -> {
                val close = code.indexOf("-->", at + 4)
                val end = if (close < 0) n else close + 3
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            code[at] == '<' -> {
                paint("<", palette.punct)
                at++
                if (at < n && (code[at] == '/' || code[at] == '!' || code[at] == '?')) {
                    paint(code[at].toString(), palette.punct)
                    at++
                }
                val tagStart = at
                while (at < n && (code[at].isLetterOrDigit() || code[at] == '-' || code[at] == '_' || code[at] == ':' || code[at] == '.')) at++
                if (at > tagStart) paint(code.substring(tagStart, at), palette.keyword)
                while (at < n && code[at] != '>') {
                    val c = code[at]
                    when {
                        c == '"' || c == '\'' -> {
                            val end = quotedEnd(code, at, c)
                            paint(code.substring(at, end), palette.string)
                            at = end
                        }
                        c.isLetter() || c == '_' || c == ':' || c == '@' || c == '#' -> {
                            val start = at
                            while (at < n && (code[at].isLetterOrDigit() || code[at] == '-' || code[at] == '_' ||
                                    code[at] == ':' || code[at] == '@' || code[at] == '#' || code[at] == '.')) at++
                            var after = at
                            while (after < n && (code[after] == ' ' || code[after] == '\n' || code[after] == '\t')) after++
                            paint(code.substring(start, at), if (after < n && code[after] == '=') palette.annotation else null)
                        }
                        c.isDigit() -> {
                            var end = at + 1
                            while (end < n && (code[end].isDigit() || code[end] == '.' || code[end] == '%')) end++
                            paint(code.substring(at, end), palette.number)
                            at = end
                        }
                        c == '=' || c == '/' || c == '&' || c == ';' -> {
                            paint(c.toString(), palette.punct)
                            at++
                        }
                        else -> {
                            append(c)
                            at++
                        }
                    }
                }
                if (at < n && code[at] == '>') {
                    paint(">", palette.punct)
                    at++
                }
            }
            code[at] == '&' -> {
                val semi = code.indexOf(';', at)
                if (semi > at && semi - at <= 10) {
                    paint(code.substring(at, semi + 1), palette.number)
                    at = semi + 1
                } else {
                    append('&')
                    at++
                }
            }
            else -> {
                append(code[at])
                at++
            }
        }
    }
}

private fun AnnotatedString.Builder.paintJson(code: String, palette: CodePalette) {
    var at = 0
    val n = code.length
    while (at < n) {
        val c = code[at]
        val next = if (at + 1 < n) code[at + 1] else ' '
        when {
            c == '"' -> {
                val end = quotedEnd(code, at, c)
                var look = end
                while (look < n && (code[look] == ' ' || code[look] == '\n' || code[look] == '\t' || code[look] == '\r')) look++
                paint(code.substring(at, end), if (look < n && code[look] == ':') palette.annotation else palette.string)
                at = end
            }
            c == '/' && next == '/' -> {
                val end = lineEnd(code, at)
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            c == '/' && next == '*' -> {
                val close = code.indexOf("*/", at + 2)
                val end = if (close < 0) n else close + 2
                paint(code.substring(at, end), palette.comment, italic = true)
                at = end
            }
            c.isDigit() || (c == '-' && at + 1 < n && code[at + 1].isDigit()) -> {
                var end = at + 1
                while (end < n && (code[end].isDigit() || code[end] == '.' || code[end] == 'e' || code[end] == 'E' ||
                        code[end] == '+' || code[end] == '-')) end++
                paint(code.substring(at, end), palette.number)
                at = end
            }
            c.isLetter() -> {
                var end = at + 1
                while (end < n && identifierPart(code[end])) end++
                val word = code.substring(at, end)
                if (word == "true" || word == "false" || word == "null") paint(word, palette.keyword) else append(word)
                at = end
            }
            c in "{}[],:" -> {
                paint(c.toString(), palette.punct)
                at++
            }
            else -> {
                append(c)
                at++
            }
        }
    }
}
