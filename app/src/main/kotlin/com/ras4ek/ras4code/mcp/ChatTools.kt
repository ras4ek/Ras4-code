package com.ras4ek.ras4code.mcp

import android.content.Context
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.tr
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The chat_* MCP tools: things that appear in the conversation for the person to open. */
class ChatTools(private val context: Context) {
    private val maxBytes = 160L * 1024 * 1024

    private fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_").trim().trim('.')
        return cleaned.ifBlank { "file" }.take(120)
    }

    private fun candidate(raw: String, brain: Brain): File? {
        val cleaned = raw.trim().removePrefix("file://").removePrefix("~")
        if (cleaned.isEmpty()) return null
        val direct = File(cleaned)
        if (cleaned.startsWith("/")) return direct.takeIf { it.exists() } ?: candidate(direct.name, brain)
        val roots = listOfNotNull(
            brain.session()?.directory?.let { File(it) },
            brain.folder(),
            brain.engine.workspace,
            brain.phone,
        ) + listOf(
            File(brain.phone, "Download"),
            File(brain.phone, "Documents"),
            File(brain.phone, "DCIM"),
            File(brain.phone, "Pictures"),
        )
        return roots.map { File(it, cleaned) }.firstOrNull { it.exists() }
    }

    private fun zipFolder(dir: File, out: File) {
        val base = dir.absolutePath.trimEnd('/') + "/"
        ZipOutputStream(FileOutputStream(out)).use { zip ->
            dir.walkTopDown().forEach { f ->
                if (!f.exists() || f.absolutePath == out.absolutePath) return@forEach
                val rel = f.absolutePath.removePrefix(base)
                if (rel.isEmpty() || rel.startsWith(".")) return@forEach
                if (f.isDirectory) {
                    zip.putNextEntry(ZipEntry("$rel/"))
                    zip.closeEntry()
                } else if (f.isFile) {
                    zip.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun copyCapped(src: File, dst: File) {
        src.inputStream().use { ins ->
            dst.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) error(tr("Файл больше 160 МБ — слишком большой для карточки в чате.",
                        "The file is over 160 MB — too big for a chat card."))
                    out.write(buf, 0, n)
                }
            }
        }
    }

    fun definitions(brain: Brain): List<McpTool> = listOf(
        McpTool(
            "send_file",
            tr(
                "Показать файл человеку в чате как красивую карточку: он сможет открыть его, посмотреть код, скопировать или скачать. Вызывайте, когда создали или нашли файл, который нужен человеку. Путь можно указать относительно рабочей папки чата.",
                "Show a file to the person in the chat as a neat card: they can open it, view code, copy or download it. Call it whenever you created or found a file the person needs. The path may be relative to the chat's working folder.",
            ),
            toolSchema(
                listOf("path"),
                "path" to stringProp(tr("Путь к файлу или папке на телефоне.", "Path to the file or folder on the phone.")),
                "name" to stringProp(tr("Имя, под которым показать файл (по умолчанию настоящее имя).", "Name to show for the file (real name by default).")),
                "caption" to stringProp(tr("Короткая подпись: что это за файл и зачем он человеку.", "A short caption: what the file is and why the person needs it.")),
            ),
        ) { args ->
            try {
                val raw = args.optString("path").trim()
                val found = if (raw.isEmpty()) null else candidate(raw, brain)
                when {
                    raw.isEmpty() -> McpResult.text(tr("Не указан путь к файлу.", "No file path given."), true)
                    found == null -> McpResult.text(
                        tr("Файл не найден: $raw. Проверьте путь относительно папки чата ${brain.folder().absolutePath}.",
                            "File not found: $raw. Check the path relative to the chat folder ${brain.folder().absolutePath}."),
                        true,
                    )
                    else -> {
                        val displayName = safeName(
                            args.optString("name").trim().ifBlank {
                                if (found.isDirectory) found.name + ".zip" else found.name
                            },
                        )
                        val dir = File(context.filesDir, "chat_files/${UUID.randomUUID()}").apply { mkdirs() }
                        val out = File(dir, displayName)
                        try {
                            if (found.isDirectory) zipFolder(found, out) else copyCapped(found, out)
                        } catch (e: Throwable) {
                            dir.deleteRecursively()
                            throw e
                        }
                        val mime = if (found.isDirectory) "application/zip" else ChatFile.mimeOf(displayName)
                        val caption = args.optString("caption").trim().takeIf { it.isNotEmpty() }
                        val payload = jsonOf(
                            "ok" to true,
                            "name" to displayName,
                            "mime" to mime,
                            "size" to out.length(),
                            "path" to out.absolutePath,
                            "caption" to caption,
                            "message" to tr("Файл показан в чате как карточка: $displayName", "The file is shown in the chat as a card: $displayName"),
                        )
                        McpResult.text(payload.toString())
                    }
                }
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },
    )
}
