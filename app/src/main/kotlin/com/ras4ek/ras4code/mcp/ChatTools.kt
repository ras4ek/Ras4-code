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

/**
 * The chat_* MCP tools: files that show up right in the conversation as cards the
 * person can open, preview, copy or share.
 */
class ChatTools(private val context: Context) {
    /** Cards are copied into the app; anything bigger than this is too heavy for the chat. */
    private val cardLimit = 160L * 1024 * 1024

    private fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_").trim().trim('.')
        return cleaned.ifBlank { "file" }.take(120)
    }

    /** Resolves a path the model gave: absolute, next to the chat, in the app folder or in phone storage. */
    private fun locate(raw: String, brain: Brain): File? {
        val cleaned = raw.trim().removePrefix("file://").removePrefix("~")
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("/")) {
            val direct = File(cleaned)
            return if (direct.exists()) direct else locate(direct.name, brain)
        }
        val roots = buildList {
            brain.session()?.directory?.let { add(File(it)) }
            add(brain.folder())
            add(brain.engine.workspace)
            add(brain.phone)
            add(File(brain.phone, "Download"))
            add(File(brain.phone, "Documents"))
            add(File(brain.phone, "DCIM"))
            add(File(brain.phone, "Pictures"))
        }.distinctBy { it.absolutePath }
        return roots.asSequence().map { File(it, cleaned) }.firstOrNull { it.exists() }
    }

    private fun zipFolder(folder: File, out: File) {
        val base = folder.absolutePath.trimEnd('/') + "/"
        val baseCanonical = runCatching { folder.canonicalPath.trimEnd('/') + "/" }.getOrDefault(base)
        ZipOutputStream(FileOutputStream(out)).use { zip ->
            folder.walkTopDown().maxDepth(40).forEach { entry ->
                if (!entry.exists() || entry.absolutePath == out.absolutePath) return@forEach
                val canonical = runCatching { entry.canonicalPath }.getOrNull() ?: return@forEach
                // Never pack a link that points outside the folder the person asked for.
                if (!canonical.startsWith(baseCanonical)) return@forEach
                val relative = entry.absolutePath.removePrefix(base)
                if (relative.isEmpty() || relative.startsWith(".")) return@forEach
                if (entry.isDirectory) {
                    zip.putNextEntry(ZipEntry("$relative/"))
                    zip.closeEntry()
                } else if (entry.isFile) {
                    zip.putNextEntry(ZipEntry(relative))
                    entry.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun copyWithLimit(source: File, target: File) {
        source.inputStream().use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > cardLimit) {
                        error(tr(
                            "Файл больше 160 МБ — слишком большой для карточки в чате.",
                            "The file is over 160 MB — too big for a chat card.",
                        ))
                    }
                    output.write(buffer, 0, read)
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
                val found = if (raw.isEmpty()) null else locate(raw, brain)
                when {
                    raw.isEmpty() -> McpResult.text(tr("Не указан путь к файлу.", "No file path given."), true)
                    found == null -> McpResult.text(
                        tr(
                            "Файл не найден: $raw. Проверьте путь относительно папки чата ${brain.folder().absolutePath}.",
                            "File not found: $raw. Check the path relative to the chat folder ${brain.folder().absolutePath}.",
                        ),
                        true,
                    )
                    else -> {
                        val shownName = safeName(
                            args.optString("name").trim().ifBlank {
                                if (found.isDirectory) found.name + ".zip" else found.name
                            },
                        )
                        val folder = File(context.filesDir, "chat_files/${UUID.randomUUID()}").apply { mkdirs() }
                        val card = File(folder, shownName)
                        try {
                            if (found.isDirectory) zipFolder(found, card) else copyWithLimit(found, card)
                        } catch (e: Throwable) {
                            folder.deleteRecursively()
                            throw e
                        }
                        val mime = if (found.isDirectory) "application/zip" else ChatFile.mimeOf(shownName)
                        val caption = args.optString("caption").trim().takeIf { it.isNotEmpty() }
                        val payload = jsonOf(
                            "ok" to true,
                            "name" to shownName,
                            "mime" to mime,
                            "size" to card.length(),
                            "path" to card.absolutePath,
                            "caption" to caption,
                            "message" to tr("Файл показан в чате как карточка: $shownName", "The file is shown in the chat as a card: $shownName"),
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
