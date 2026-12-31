package com.ras4ek.ras4code.data

import android.webkit.MimeTypeMap
import java.io.File

/** A file shown in chat: attached by the person or sent by the agent. */
data class ChatFile(
    val path: String,
    val name: String,
    val mime: String,
    val size: Long,
) {
    val isImage get() = mime.startsWith("image/")
    val isPdf get() = mime == "application/pdf"
    val ext get() = name.substringAfterLast('.', "").lowercase()
    val isMarkdown get() = ext in setOf("md", "markdown", "mdown", "mkd")
    val isHtml get() = ext in setOf("html", "htm", "xhtml") || mime == "text/html"
    val isSvg get() = ext == "svg" || mime == "image/svg+xml"
    val isText get() = isTextMime(mime, ext)
    val sizeText get() = formatSize(size)

    companion object {
        fun of(path: String, name: String? = null, mime: String? = null): ChatFile? {
            val f = File(path)
            if (!f.isFile) return null
            val n = name?.takeIf { it.isNotBlank() } ?: f.name
            return ChatFile(f.absolutePath, n, mime?.takeIf { it.isNotBlank() } ?: mimeOf(n), f.length())
        }

        fun mimeOf(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext.isEmpty()) return "application/octet-stream"
            val special = mapOf(
                "md" to "text/markdown", "markdown" to "text/markdown",
                "kt" to "text/x-kotlin", "kts" to "text/x-kotlin",
                "json" to "application/json", "jsonc" to "application/json",
                "yaml" to "text/yaml", "yml" to "text/yaml", "toml" to "text/x-toml",
                "xml" to "text/xml", "html" to "text/html", "htm" to "text/html",
                "css" to "text/css", "js" to "text/javascript", "mjs" to "text/javascript",
                "ts" to "text/typescript", "tsx" to "text/typescript", "jsx" to "text/javascript",
                "py" to "text/x-python", "java" to "text/x-java", "sh" to "text/x-sh",
                "sql" to "text/x-sql", "csv" to "text/csv", "tsv" to "text/tab-separated-values",
                "log" to "text/plain", "ini" to "text/plain", "cfg" to "text/plain",
                "conf" to "text/plain", "properties" to "text/plain", "gradle" to "text/plain",
                "svg" to "image/svg+xml", "pdf" to "application/pdf",
                "zip" to "application/zip", "rar" to "application/vnd.rar",
                "7z" to "application/x-7z-compressed", "tar" to "application/x-tar",
                "gz" to "application/gzip", "apk" to "application/vnd.android.package-archive",
                "mp3" to "audio/mpeg", "wav" to "audio/wav", "ogg" to "audio/ogg",
                "mp4" to "video/mp4", "webm" to "video/webm", "mkv" to "video/x-matroska",
            )
            special[ext]?.let { return it }
            val known = runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
            if (known != null) return known
            return if (ext in TEXT_EXTENSIONS) "text/plain" else "application/octet-stream"
        }
    }
}

val TEXT_EXTENSIONS = setOf(
    "txt", "text", "md", "markdown", "mdown", "mkd", "rst", "adoc", "log",
    "json", "jsonc", "json5", "yaml", "yml", "toml", "xml", "html", "htm", "xhtml",
    "css", "scss", "sass", "less", "styl", "js", "mjs", "cjs", "jsx", "ts", "tsx",
    "kt", "kts", "java", "py", "pyw", "rb", "go", "rs", "c", "h", "cc", "cpp", "cxx",
    "hpp", "hh", "cs", "php", "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1",
    "sql", "csv", "tsv", "ini", "cfg", "conf", "env", "properties", "gradle",
    "groovy", "lua", "dart", "swift", "m", "mm", "r", "pl", "pm", "ex", "exs",
    "erl", "hs", "clj", "cljs", "zig", "nim", "asm", "s", "vue", "svelte", "diff",
    "patch", "tex", "pro", "makefile", "dockerfile", "gitignore", "editorconfig",
    "lock", "proto", "graphql", "gql", "vue", "svg", "srt", "vtt",
)

fun isTextMime(mime: String, ext: String): Boolean {
    if (ext in TEXT_EXTENSIONS) return true
    if (mime.startsWith("text/")) return true
    if (mime in setOf("application/json", "application/xml", "application/javascript", "application/x-sh", "image/svg+xml")) return true
    return mime.endsWith("+json") || mime.endsWith("+xml")
}

fun formatSize(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes < 1024 -> "$bytes Б"
    bytes < 1024 * 1024 -> "%.1f КБ".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f МБ".format(bytes / (1024.0 * 1024))
    else -> "%.2f ГБ".format(bytes / (1024.0 * 1024 * 1024))
}
