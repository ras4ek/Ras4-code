package com.ras4ek.ras4code

import android.content.Context
import com.ras4ek.ras4code.mcp.McpResult
import com.ras4ek.ras4code.mcp.McpTool
import com.ras4ek.ras4code.mcp.boolProp
import com.ras4ek.ras4code.mcp.intProp
import com.ras4ek.ras4code.mcp.stringProp
import com.ras4ek.ras4code.mcp.toolSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File

/** Tools for the live project map: search symbols and files, read the architecture note. */
class MapTools(private val context: Context) {
    private fun rootOf(brain: Brain, raw: String): File {
        val path = raw.trim()
        if (path.isNotEmpty()) {
            val direct = File(path)
            if (direct.isDirectory) return direct
        }
        return (brain.session()?.directory?.takeIf { it.isNotBlank() }?.let { File(it) }
            ?: brain.folder()).let { if (it.isDirectory) it else brain.folder() }
    }

    fun definitions(brain: Brain): List<McpTool> = listOf(
        McpTool(
            "map_update",
            tr(
                "Пересобрать живую карту проекта: файлы, символы, импорты и заметку по архитектуре. Обычно карта обновляется сама, но можно вызвать вручную после крупных изменений.",
                "Rebuild the live project map: files, symbols, imports and the architecture note. It normally refreshes itself, but can be called manually after big changes.",
            ),
            toolSchema(
                listOf(),
                "path" to stringProp(tr("Папка проекта (необязательно; по умолчанию папка текущего чата).", "Project folder (optional; the current chat folder by default).")),
                "force" to boolProp(tr("Пересобрать даже если файлы не менялись.", "Rebuild even if files did not change.")),
            ),
        ) { args ->
            try {
                val result = runBlocking(Dispatchers.IO) {
                    val root = rootOf(brain, args.optString("path"))
                    val force = if (args.has("force")) args.optBoolean("force", true) else true
                    val data = brain.projectMap.ensure(root, force)
                    brain.refreshPrompt()
                    brain.projectMap.stats(root, data)
                }
                McpResult.text(result)
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },

        McpTool(
            "map_find",
            tr(
                "Найти в живой карте проекта файлы, символы (классы, функции, переменные) или импорты по подстроке. Быстрее, чем перечитывать проект через поиск по файлам.",
                "Search the live project map for files, symbols (classes, functions, variables) or imports by substring. Faster than rescanning the project.",
            ),
            toolSchema(
                listOf("query"),
                "query" to stringProp(tr("Что искать: имя файла, символа или импорта.", "What to look for: file, symbol or import name.")),
                "limit" to intProp(tr("Сколько результатов вернуть, по умолчанию 25, максимум 60.", "How many results, default 25, max 60.")),
                "path" to stringProp(tr("Папка проекта (необязательно).", "Project folder (optional).")),
            ),
        ) { args ->
            val query = args.optString("query").trim()
            if (query.isEmpty()) {
                McpResult.text(tr("Пустой запрос.", "Empty query."), true)
            } else {
                try {
                    val limit = args.optInt("limit", 25).coerceIn(1, 60)
                    val text = runBlocking(Dispatchers.IO) {
                        brain.projectMap.find(rootOf(brain, args.optString("path")), query, limit)
                    }
                    McpResult.text(text)
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            }
        },

        McpTool(
            "map_file",
            tr(
                "Показать из живой карты файла его символы с номерами строк и импорты. Удобно, чтобы быстро понять структуру файла перед чтением.",
                "Show a file's symbols with line numbers and its imports from the live map. Handy to understand a file before reading it.",
            ),
            toolSchema(
                listOf("file"),
                "file" to stringProp(tr("Путь или имя файла (можно часть пути).", "File path or name (a path fragment works).")),
                "path" to stringProp(tr("Папка проекта (необязательно).", "Project folder (optional).")),
            ),
        ) { args ->
            val file = args.optString("file").trim()
            if (file.isEmpty()) {
                McpResult.text(tr("Укажите файл.", "Specify a file."), true)
            } else {
                try {
                    val text = runBlocking(Dispatchers.IO) {
                        brain.projectMap.fileOutline(rootOf(brain, args.optString("path")), file)
                    }
                    McpResult.text(text)
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            }
        },

        McpTool(
            "map_architecture",
            tr(
                "Показать сохранённую память по архитектуре проекта: структура папок, ключевые файлы и символы, связи по импортам. Она уже подмешивается в инструкции, а этот инструмент возвращает её целиком и обновляет при необходимости.",
                "Show the saved architecture memory of the project: folder structure, key files and symbols, import links. It is already included in the instructions; this tool returns the full note and refreshes it if needed.",
            ),
            toolSchema(
                listOf(),
                "path" to stringProp(tr("Папка проекта (необязательно).", "Project folder (optional).")),
                "refresh" to boolProp(tr("Обновить карту перед показом.", "Refresh the map before showing.")),
            ),
        ) { args ->
            try {
                val text = runBlocking(Dispatchers.IO) {
                    val root = rootOf(brain, args.optString("path"))
                    if (args.has("refresh") && args.optBoolean("refresh", true)) {
                        brain.projectMap.ensure(root, force = true)
                        brain.refreshPrompt()
                    }
                    brain.projectMap.architectureFor(root)
                }
                McpResult.text(text)
            } catch (e: Throwable) {
                McpResult.text(e.message ?: e.toString(), true)
            }
        },
    )
}
