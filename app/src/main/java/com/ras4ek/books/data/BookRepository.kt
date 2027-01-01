package com.ras4ek.books.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger

sealed interface OpenResult {
    data class Ready(val item: LibraryItem, val parsed: ParsedBook?, val pdfFile: File? = null) : OpenResult
    data class External(val url: String?, val message: String) : OpenResult
}

class ExternalOnlyException(val url: String?, message: String) : Exception(message)

class BookRepository(private val context: Context, private val store: Store) {
    private val filesDir: File = context.filesDir
    private val booksDir: File = File(filesDir, "books").apply { mkdirs() }
    private val parsedCacheDir: File = File(context.cacheDir, "parsed").apply { mkdirs() }
    private val search = BookSearch()

    suspend fun searchAll(query: String): SearchResults = search.searchAll(query)
    suspend fun trending(): List<Book> = search.trending()

    // ---------- Open / resolve books ----------

    suspend fun openBook(book: Book, progress: (String) -> Unit): OpenResult = withContext(Dispatchers.IO) {
        val existing = store.library.value.firstOrNull { it.book.id == book.id }
        val now = System.currentTimeMillis()

        if (book.source == Source.BUILTIN) {
            if (existing == null) {
                store.addOrUpdate(LibraryItem(book = book, format = "builtin", addedAt = now))
            }
            store.markOpened(book.id)
            return@withContext OpenResult.Ready(freshItem(book.id), BuiltIn.parsedBook(), null)
        }

        // 1. Already downloaded / imported or cached locally.
        if (existing != null && !existing.localFile.isNullOrBlank()) {
            val file = File(filesDir, existing.localFile!!)
            if (file.exists() && file.length() > 0) {
                if (existing.format == "pdf") {
                    store.markOpened(book.id)
                    return@withContext OpenResult.Ready(freshItem(book.id), null, file)
                }
                try {
                    progress("Открываем книгу…")
                    val parsed = loadLocalParsed(existing)
                    val updatedBook = updateBookMeta(existing.book, parsed)
                    if (updatedBook != existing.book) store.addOrUpdate(existing.copy(book = updatedBook))
                    store.markOpened(book.id)
                    return@withContext OpenResult.Ready(freshItem(book.id), parsed, null)
                } catch (e: Exception) {
                    if (book.source == Source.LOCAL) {
                        throw IllegalStateException(e.message ?: "Не удалось открыть файл книги")
                    }
                    // Online copy is damaged: try to download it again below.
                }
            } else if (book.source == Source.LOCAL) {
                throw IllegalStateException("Файл книги не найден. Импортируй его заново.")
            }
        }

        // 2. External-only book.
        if (book.isExternal || !book.canRead || book.source == Source.OPENLIBRARY) {
            return@withContext OpenResult.External(
                book.webUrl,
                "Полный текст этой книги не находится в открытом доступе. Открыть страницу источника, чтобы посмотреть описание, фрагмент или взять книгу в библиотеке?"
            )
        }

        // 3. Download from an open source.
        try {
            if (book.source == Source.WIKISOURCE) {
                progress("Открываем страницу в Викитеке…")
                val parsed = WikisourceFetcher.fetch(book, progress)
                progress("Сохраняем главы…")
                val fileName = "wikisource_${hex(book.id)}.wsjson"
                val target = File(booksDir, fileName)
                atomicWrite(target, WikisourceFetcher.encode(parsed).toByteArray(Charsets.UTF_8))
                deleteParsedCache(book.id)
                saveParsedCache(book.id, parsed)
                val updatedBook = updateBookMeta(book, parsed)
                val item = LibraryItem(
                    book = updatedBook,
                    localFile = "books/$fileName",
                    format = "txt",
                    addedAt = existing?.addedAt ?: now,
                    lastOpenedAt = existing?.lastOpenedAt ?: 0L,
                    chapter = existing?.chapter ?: 0,
                    block = existing?.block ?: 0,
                    progress = existing?.progress ?: 0f,
                    finished = existing?.finished ?: false
                )
                store.addOrUpdate(item)
                store.markOpened(book.id)
                return@withContext OpenResult.Ready(freshItem(book.id), parsed, null)
            }

            progress("Скачиваем книгу…")
            val downloaded: Pair<String, ByteArray> = when (book.source) {
                Source.GUTENDEX -> downloadGutenberg(book)
                Source.ARCHIVE -> downloadArchive(book, progress)
                Source.GOOGLE -> downloadGoogle(book)
                else -> throw IllegalStateException("Этот источник пока не поддерживается для чтения внутри приложения")
            }
            val fmt = downloaded.first
            val bytes = downloaded.second
            if (bytes.isEmpty()) throw IOException("Источник вернул пустой файл")

            val fileName = "${book.source.name.lowercase()}_${hex(book.id)}.$fmt"
            val target = File(booksDir, fileName)
            progress("Сохраняем книгу…")
            atomicWrite(target, bytes)
            deleteParsedCache(book.id)

            val baseItem = LibraryItem(
                book = book,
                localFile = "books/$fileName",
                format = fmt,
                addedAt = existing?.addedAt ?: now,
                lastOpenedAt = existing?.lastOpenedAt ?: 0L,
                chapter = existing?.chapter ?: 0,
                block = existing?.block ?: 0,
                progress = existing?.progress ?: 0f,
                finished = existing?.finished ?: false
            )

            if (fmt == "pdf") {
                store.addOrUpdate(baseItem)
                store.markOpened(book.id)
                return@withContext OpenResult.Ready(freshItem(book.id), null, target)
            }

            progress("Распаковываем главы…")
            val parsed = parseByFormat(target, fmt, book.title, book.author)
            val updatedBook = updateBookMeta(book, parsed)
            saveParsedCache(book.id, parsed)
            store.addOrUpdate(baseItem.copy(book = updatedBook))
            store.markOpened(book.id)
            OpenResult.Ready(freshItem(book.id), parsed, null)
        } catch (e: ExternalOnlyException) {
            OpenResult.External(e.url ?: book.webUrl, e.message ?: "Полный текст доступен только на сайте источника.")
        } catch (e: IOException) {
            val msg = e.message.orEmpty()
            if (msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 404")) {
                if (book.source == Source.ARCHIVE || book.source == Source.GOOGLE) {
                    OpenResult.External(book.webUrl, "Источник не отдаёт полный текст автоматически. Открыть страницу книги на сайте?")
                } else {
                    throw IllegalStateException("Источник не отдал файл ($msg). Попробуй позже или открой книгу на сайте источника.")
                }
            } else if (msg.startsWith("HTTP 429")) {
                throw IllegalStateException("Источник временно ограничил запросы. Попробуй через минуту или выбери другое издание.")
            } else {
                throw IllegalStateException("Не удалось скачать книгу. Проверь интернет и попробуй ещё раз.")
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(e.message ?: "Не удалось открыть книгу")
        }
    }

    private fun freshItem(id: String): LibraryItem =
        store.library.value.firstOrNull { it.book.id == id }
            ?: throw IllegalStateException("Книга не найдена в библиотеке")

    private fun updateBookMeta(book: Book, parsed: ParsedBook): Book {
        var b = book
        if (parsed.author.isNotBlank() && parsed.author != "Неизвестный автор") {
            if (b.author.isBlank() || b.author == "Неизвестный автор" || b.author == "Викитека" || b.source == Source.WIKISOURCE) {
                b = b.copy(author = parsed.author)
            }
        }
        if (b.title.isBlank() && parsed.title.isNotBlank()) b = b.copy(title = parsed.title)
        return b
    }

    private fun parseByFormat(file: File, format: String, title: String, author: String): ParsedBook {
        val a = author.ifBlank { "Неизвестный автор" }
        return when (format) {
            "epub" -> EpubParser.parse(file, title, a)
            "fb2" -> Fb2Parser.parse(file, title, a)
            "txt" -> TxtParser.parse(file, title, a)
            "html" -> TxtParser.parseHtml(file.readBytes(), title, a)
            else -> throw IllegalStateException("Формат «$format» пока не поддерживается")
        }
    }

    private suspend fun loadLocalParsed(item: LibraryItem): ParsedBook = withContext(Dispatchers.IO) {
        val cached = loadParsedCache(item.book.id)
        if (cached != null) return@withContext cached
        val lf = item.localFile ?: throw IllegalStateException("Файл книги не найден")
        val file = File(filesDir, lf)
        if (!file.exists()) throw IllegalStateException("Файл книги не найден. Скачай книгу заново.")
        val parsed = if (item.book.source == Source.WIKISOURCE && file.name.endsWith(".wsjson")) {
            WikisourceFetcher.decode(file, item.book.title, item.book.author)
        } else {
            parseByFormat(file, item.format, item.book.title, item.book.author)
        }
        saveParsedCache(item.book.id, parsed)
        parsed
    }

    suspend fun loadContent(item: LibraryItem): ParsedBook = withContext(Dispatchers.IO) {
        if (item.book.source == Source.BUILTIN) return@withContext BuiltIn.parsedBook()
        loadLocalParsed(item)
    }

    // ---------- Downloads ----------

    private suspend fun downloadGutenberg(book: Book): Pair<String, ByteArray> {
        val url = book.readUrl ?: throw IllegalStateException("У этой книги нет доступного файла")
        val fmt = book.readFormat.ifBlank { "epub" }
        val bytes = Http.getBytes(url, 15000, 30000, 55L * 1024 * 1024)
        return when (fmt) {
            "epub" -> {
                if (!looksLikeZip(bytes)) throw IOException("Источник вернул файл не в формате EPUB")
                "epub" to bytes
            }
            "html" -> {
                val parsed = TxtParser.parseHtml(bytes, book.title, book.author)
                "txt" to parsed.chapters.joinToString("\n\n") { it.text }.toByteArray(Charsets.UTF_8)
            }
            else -> "txt" to bytes
        }
    }

    private suspend fun downloadArchive(book: Book, progress: (String) -> Unit): Pair<String, ByteArray> {
        val id = book.sourceKey.ifBlank { throw IllegalStateException("Не указан идентификатор книги в архиве") }
        progress("Ищем текст в Internet Archive…")
        val metaUrl = "https://archive.org/metadata/${Uri.encode(id)}"
        val meta = try {
            JSONObject(Http.getText(metaUrl, 14000, 15 * 1024 * 1024))
        } catch (e: IOException) {
            throw IOException(e.message ?: "HTTP error")
        }
        val files = meta.optJSONArray("files") ?: throw IllegalStateException("В архиве нет файлов для этой книги")
        data class F(val name: String, val size: Long, val isPrivate: Boolean)
        val list = ArrayList<F>()
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name", "").trim()
            if (name.isBlank()) continue
            val priv = f.optString("private", "").equals("true", true)
            val size = f.optString("size", "0").toLongOrNull() ?: 0L
            list.add(F(name, size, priv))
        }
        val candidates = list.filter { !it.isPrivate && it.size != 0L && it.name.lowercase().endsWith(".txt") && !it.name.lowercase().contains("scandata") && !it.name.lowercase().contains("_meta") }
        val preferred = candidates.firstOrNull { it.name.substringAfterLast('/') == "${id}_djvu.txt" }
            ?: candidates.filter { it.name.lowercase().endsWith("_djvu.txt") }.maxByOrNull { it.size }
            ?: candidates.maxByOrNull { it.size }
            ?: throw ExternalOnlyException(book.webUrl, "У этой книги в Internet Archive нет открытого текстового файла. Открыть страницу на сайте?")
        progress("Скачиваем текст из архива…")
        val encodedName = preferred.name.split('/').joinToString("/") { Uri.encode(it) }
        val url = "https://archive.org/download/${Uri.encode(id)}/$encodedName"
        val bytes = Http.getBytes(url, 15000, 30000, 45L * 1024 * 1024)
        return "txt" to bytes
    }

    private suspend fun downloadGoogle(book: Book): Pair<String, ByteArray> {
        val url = book.readUrl ?: throw ExternalOnlyException(book.webUrl, "Google Книги не предлагают скачать этот файл. Открыть страницу книги?")
        val fmt = book.readFormat.ifBlank { "epub" }
        val bytes = Http.getBytes(url, 15000, 30000, 55L * 1024 * 1024)
        if (fmt == "epub" && !looksLikeZip(bytes)) {
            throw ExternalOnlyException(book.webUrl, "Google Книги не отдали EPUB автоматически. Открыть книгу на сайте?")
        }
        if (fmt == "pdf" && !(bytes.size > 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())) {
            throw ExternalOnlyException(book.webUrl, "Google Книги не отдали PDF автоматически. Открыть книгу на сайте?")
        }
        return fmt to bytes
    }

    private fun looksLikeZip(b: ByteArray): Boolean = b.size > 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()

    // ---------- Local file import ----------

    suspend fun importFromUri(uri: Uri, displayName: String?, mime: String?, progress: (String) -> Unit): OpenResult = withContext(Dispatchers.IO) {
        progress("Читаем файл…")
        val now = System.currentTimeMillis()
        val tmp = File(booksDir, "import_${now}.part")
        val head = ByteArray(8)
        var headLen = 0
        var total = 0L
        try {
            val stream = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                null
            } ?: throw IllegalStateException("Не удалось открыть выбранный файл")
            stream.use { inp ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = inp.read(buf)
                        if (r < 0) break
                        total += r
                        if (total > 80L * 1024 * 1024) {
                            throw IllegalStateException("Файл больше 80 МБ — слишком большой для импорта")
                        }
                        if (headLen < head.size) {
                            val n = minOf(r, head.size - headLen)
                            System.arraycopy(buf, 0, head, headLen, n)
                            headLen += n
                        }
                        out.write(buf, 0, r)
                    }
                }
            }
        } catch (e: IllegalStateException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            throw IllegalStateException("Не удалось открыть выбранный файл")
        }
        if (total == 0L) {
            tmp.delete()
            throw IllegalStateException("Файл пустой")
        }
        val headBytes = head.copyOf(headLen)

        val name = displayName?.takeIf { it.isNotBlank() } ?: "book"
        val extFromName = name.substringAfterLast('.', "").lowercase()
        val ext = when {
            extFromName in setOf("epub", "fb2", "txt", "pdf") -> extFromName
            mime?.contains("epub", true) == true -> "epub"
            mime?.contains("fb2", true) == true || mime?.contains("fictionbook", true) == true -> "fb2"
            mime == "application/pdf" -> "pdf"
            mime?.startsWith("text/", true) == true -> "txt"
            looksLikeZip(headBytes) -> "epub"
            headBytes.size > 4 && headBytes[0] == '%'.code.toByte() && headBytes[1] == 'P'.code.toByte() -> "pdf"
            else -> "txt"
        }
        val id = "local-$now"
        var fileName = "import_${now}.$ext"
        var target = File(booksDir, fileName)
        var suffix = 1
        while (target.exists()) {
            fileName = "import_${now}_${suffix++}.$ext"
            target = File(booksDir, fileName)
        }
        if (!tmp.renameTo(target)) {
            try {
                tmp.copyTo(target, overwrite = true)
            } finally {
                tmp.delete()
            }
        }

        var parsed: ParsedBook? = null
        try {
            if (ext != "pdf") {
                progress("Готовим книгу…")
                val fallbackTitle = name.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Моя книга" }
                parsed = parseByFormat(target, ext, fallbackTitle, "Неизвестный автор")
                saveParsedCache(id, parsed)
            }
        } catch (e: Exception) {
            target.delete()
            deleteParsedCache(id)
            throw IllegalStateException(e.message ?: "Не удалось прочитать файл. Поддерживаются EPUB, FB2, TXT и PDF.")
        }

        val fallbackTitle = name.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Моя книга" }
        val title = parsed?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val author = parsed?.author?.takeIf { it.isNotBlank() && it != "Неизвестный автор" } ?: "Мой файл"
        val book = Book(
            id = id,
            title = title,
            author = author,
            description = if (ext == "pdf") {
                "Импортированная книга · PDF. Доступно чтение страниц; озвучка для PDF не поддерживается."
            } else {
                "Импортированная книга · ${ext.uppercase()}. Чтение и озвучка работают без интернета."
            },
            source = Source.LOCAL,
            sourceKey = name,
            language = "",
            subjects = listOf("Мой файл", ext.uppercase()),
            readFormat = ext,
            canRead = true,
            isExternal = false
        )
        val item = LibraryItem(book = book, localFile = "books/$fileName", format = ext, addedAt = now, lastOpenedAt = 0L)
        store.addOrUpdate(item)
        store.markOpened(id)
        OpenResult.Ready(freshItem(id), parsed, if (ext == "pdf") target else null)
    }

    // ---------- Parsed-content cache ----------

    private fun cacheFile(bookId: String): File = File(parsedCacheDir, "${hex(bookId)}.json")

    private fun saveParsedCache(bookId: String, parsed: ParsedBook) {
        try {
            val o = JSONObject()
            o.put("title", parsed.title)
            o.put("author", parsed.author)
            val arr = JSONArray()
            for (c in parsed.chapters) {
                arr.put(JSONObject().put("title", c.title).put("text", c.text))
            }
            o.put("chapters", arr)
            atomicWrite(cacheFile(bookId), o.toString().toByteArray(Charsets.UTF_8))
        } catch (_: Exception) {
        }
    }

    private fun loadParsedCache(bookId: String): ParsedBook? {
        return try {
            val f = cacheFile(bookId)
            if (!f.exists() || f.length() == 0L) return null
            val o = JSONObject(String(f.readBytes(), Charsets.UTF_8))
            val arr = o.optJSONArray("chapters") ?: return null
            val chapters = ArrayList<Chapter>(arr.length())
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val text = c.optString("text", "")
                if (text.isNotBlank()) chapters.add(Chapter(c.optString("title", "Глава ${i + 1}"), text))
            }
            if (chapters.isEmpty()) return null
            ParsedBook(o.optString("title", "Книга"), o.optString("author", "Неизвестный автор"), chapters)
        } catch (e: Exception) {
            null
        }
    }

    private fun deleteParsedCache(bookId: String) {
        try {
            cacheFile(bookId).delete()
        } catch (_: Exception) {
        }
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".part")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    private fun hex(s: String): String = Integer.toHexString(s.hashCode())

    @Suppress("unused")
    private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

// ---------- Wikisource resolver ----------

private object WikisourceFetcher {
    private const val API = "https://ru.wikisource.org/w/api.php"
    private const val RENDER = "https://ru.wikisource.org/w/index.php"
    private const val MAX_CHAPTERS = 400
    private const val MAX_DEPTH = 5
    private const val HTML_CONCURRENCY = 3
    private const val WIKI_BATCH = 40
    private const val MAX_PAGE_BYTES = 24L * 1024 * 1024

    private data class WikiPage(
        val title: String,
        val author: String,
        val text: String,
        val subLinks: List<String>,
        val otherLinks: List<String> = emptyList()
    )

    private data class Fetched(
        val link: String,
        val page: WikiPage?,
        val error: String? = null
    )

    private data class Collected(
        val chapters: List<Chapter>,
        val author: String = "",
        val chars: Int = 0
    )

    suspend fun fetch(book: Book, progress: (String) -> Unit): ParsedBook {
        val start = book.sourceKey.ifBlank { throw IllegalStateException("Не указана страница Викитеки") }
        val root = try {
            loadPage(start)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Викитека не отдала страницу книги. Проверь интернет и попробуй ещё раз.")
        }
        var result = collect(root, book, progress, depth = 0, rootTitle = root.title)
        if (result.chapters.isEmpty()) {
            // Some overview pages link to the full text outside their own subpage tree.
            val alt = root.otherLinks.firstOrNull { plausibleAlternate(it, root.title) }
            if (alt != null) {
                val altPage = runCatching { loadPage(alt) }.getOrNull()
                if (altPage != null) {
                    val altResult = collect(altPage, book, progress, depth = 1, rootTitle = altPage.title)
                    if (altResult.chapters.isNotEmpty()) result = altResult
                }
            }
        }
        if (result.chapters.isEmpty()) {
            throw IllegalStateException("В Викитеке не найден текст этой страницы. Попробуй выбрать другое издание или открой страницу на сайте источника.")
        }
        val title = book.title.ifBlank { cleanText(root.title.substringBefore(" (")) }
        val author = root.author.ifBlank { result.author.ifBlank { "Викитека" } }
        return ParsedBook(title, author, splitLongChapters(result.chapters.take(MAX_CHAPTERS)))
    }

    fun encode(parsed: ParsedBook): String {
        val o = JSONObject()
        o.put("title", parsed.title)
        o.put("author", parsed.author)
        val arr = JSONArray()
        for (c in parsed.chapters) {
            arr.put(JSONObject().put("title", c.title).put("text", c.text))
        }
        o.put("chapters", arr)
        return o.toString()
    }

    fun decode(file: File, fallbackTitle: String, fallbackAuthor: String): ParsedBook {
        val o = JSONObject(String(file.readBytes(), Charsets.UTF_8))
        val arr = o.optJSONArray("chapters") ?: throw IllegalStateException("Файл книги повреждён")
        val chapters = ArrayList<Chapter>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val text = c.optString("text", "")
            if (text.isNotBlank()) chapters.add(Chapter(c.optString("title", "Глава ${i + 1}"), text))
        }
        if (chapters.isEmpty()) throw IllegalStateException("В файле книги нет текста")
        return ParsedBook(
            o.optString("title", fallbackTitle).ifBlank { fallbackTitle },
            o.optString("author", fallbackAuthor).ifBlank { fallbackAuthor },
            chapters
        )
    }

    private suspend fun collect(
        page: WikiPage,
        book: Book,
        progress: (String) -> Unit,
        depth: Int,
        rootTitle: String
    ): Collected {
        val direct = directChildren(page.title, page.subLinks)
        var editionError: Exception? = null
        if (direct.isNotEmpty() && depth < MAX_DEPTH) {
            val modern = direct.filterNot { isOldOrthography(it) }

            val structural = modern.filterNot { isEditionLink(it, page.title) }
            val editions = modern.filter { isEditionLink(it, page.title) }

            if (structural.isNotEmpty()) {
                val res = collectChildren(page, structural, book, progress, depth, rootTitle, pickBest = false)
                if (res.chapters.isNotEmpty()) return res
            }
            if (editions.isNotEmpty()) {
                // Try every modern edition separately, so a temporary problem with one
                // edition does not prevent another one from opening.
                val successes = ArrayList<Collected>()
                for (edition in editions) {
                    try {
                        val res = collectChildren(page, listOf(edition), book, progress, depth, rootTitle, pickBest = true)
                        if (res.chapters.isNotEmpty()) successes.add(res)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        editionError = e
                    }
                }
                val best = successes.maxWithOrNull(compareBy<Collected> { it.chapters.size }.thenBy { it.chars })
                if (best != null) return best
            }
        }

        val own = page.text.trim()
        if (own.length >= 200) {
            val chTitle = if (depth == 0) {
                book.title.ifBlank { cleanText(page.title.substringBefore(" (")) }
            } else {
                chapterTitle(page.title, rootTitle, book)
            }
            val body = ensureHeading(chTitle, own)
            return Collected(listOf(Chapter(chTitle, body)), page.author, own.length)
        }

        // Last resort: old-orthography edition, only if no modern text was found.
        if (direct.isNotEmpty() && depth < MAX_DEPTH) {
            val old = direct.filter { isOldOrthography(it) }
            if (old.isNotEmpty()) {
                val successes = ArrayList<Collected>()
                var oldError: Exception? = null
                for (edition in old) {
                    try {
                        val res = collectChildren(page, listOf(edition), book, progress, depth, rootTitle, pickBest = true)
                        if (res.chapters.isNotEmpty()) successes.add(res)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        oldError = e
                    }
                }
                val best = successes.maxWithOrNull(compareBy<Collected> { it.chapters.size }.thenBy { it.chars })
                if (best != null) return best
                if (editionError == null) editionError = oldError
            }
        }

        if (editionError != null) throw editionError
        return Collected(emptyList(), page.author, 0)
    }

    private suspend fun collectChildren(
        parent: WikiPage,
        links: List<String>,
        book: Book,
        progress: (String) -> Unit,
        depth: Int,
        rootTitle: String,
        pickBest: Boolean
    ): Collected {
        val prefix = if (pickBest) "Загружаем издание" else "Загружаем главы"
        val fetched = fetchChildren(links, progress, prefix)
        val results = ArrayList<Collected>()
        for (f in fetched) {
            val page = f.page ?: continue
            val subDirect = directChildren(page.title, page.subLinks)
            val col = if (subDirect.isNotEmpty() && depth + 1 < MAX_DEPTH) {
                collect(page, book, progress, depth + 1, rootTitle)
            } else {
                val body = page.text.trim()
                if (body.length < 3) {
                    Collected(emptyList(), page.author, 0)
                } else {
                    val chTitle = chapterTitle(f.link, rootTitle, book)
                    Collected(listOf(Chapter(chTitle, ensureHeading(chTitle, body))), page.author, body.length)
                }
            }
            if (col.chapters.isNotEmpty()) results.add(col)
        }
        if (results.isEmpty()) return Collected(emptyList(), parent.author, 0)
        if (pickBest) {
            return results.maxWithOrNull(compareBy<Collected> { it.chapters.size }.thenBy { it.chars }) ?: results.first()
        }
        val out = ArrayList<Chapter>()
        var author = ""
        var chars = 0
        for (r in results) {
            if (out.size >= MAX_CHAPTERS) break
            val room = MAX_CHAPTERS - out.size
            out.addAll(if (r.chapters.size > room) r.chapters.take(room) else r.chapters)
            if (author.isBlank() && r.author.isNotBlank()) author = r.author
            chars += r.chars
        }
        return Collected(out, author, chars)
    }

    private suspend fun fetchChildren(
        links: List<String>,
        progress: (String) -> Unit,
        prefix: String
    ): List<Fetched> {
        val texts = fetchWikitexts(links, progress, prefix)
        val out = arrayOfNulls<Fetched>(links.size)
        val htmlNeeded = ArrayList<Int>()
        for ((idx, link) in links.withIndex()) {
            val content = texts[link]
            if (content == null || wikiNeedsHtml(content)) {
                htmlNeeded.add(idx)
                continue
            }
            val text = wikitextToText(content)
            val subs = wikiSubLinks(link, content)
            if (text.length < 3 && subs.isEmpty()) {
                htmlNeeded.add(idx)
                continue
            }
            out[idx] = Fetched(link, WikiPage(link, "", text, subs))
        }
        if (htmlNeeded.isNotEmpty()) {
            val htmlLinks = htmlNeeded.map { links[it] }
            val fetched = fetchHtmlBatch(htmlLinks, progress, "Догружаем текст")
            for ((j, idx) in htmlNeeded.withIndex()) {
                val f = fetched[j]
                if (f.page == null && !isPermanent(f.error)) {
                    throw IllegalStateException("Викитека загрузила не все главы. Попробуй ещё раз через минуту.")
                }
                out[idx] = f
            }
        }
        return out.mapIndexed { idx, f -> f ?: Fetched(links[idx], null, "HTTP 404") }
    }

    private suspend fun fetchWikitexts(
        links: List<String>,
        progress: (String) -> Unit,
        prefix: String
    ): Map<String, String?> {
        val result = HashMap<String, String?>()
        val total = links.size
        var done = 0
        progress("$prefix… 0 из $total")
        for (chunk in links.chunked(WIKI_BATCH)) {
            val form = "titles=" + enc(chunk.joinToString("|"))
            val url = "$API?action=query&format=json&formatversion=2&prop=revisions&rvslots=main&rvprop=content&redirects=1"
            var json: JSONObject? = null
            var lastError: Exception? = null
            for (attempt in 0 until 3) {
                try {
                    json = JSONObject(Http.postForm(url, form, 15000, 30000, 16L * 1024 * 1024))
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    if (attempt < 2) {
                        val slow = e.message.orEmpty().contains("429")
                        delay(if (slow) 2000L * (attempt + 1) else 1000L * (attempt + 1))
                    }
                }
            }
            val parsedJson = json
            if (parsedJson == null) {
                val msg = lastError?.message.orEmpty()
                if (isPermanent(msg)) {
                    // Nothing usable for this chunk; individual pages will be reported as missing.
                } else {
                    throw IllegalStateException("Викитека временно не отдала текст глав. Попробуй ещё раз через минуту.")
                }
            } else {
                val q = parsedJson.optJSONObject("query")
                val normMap = HashMap<String, String>()
                q?.optJSONArray("normalized")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        normMap[o.optString("from", "")] = o.optString("to", "")
                    }
                }
                val redirMap = HashMap<String, String>()
                q?.optJSONArray("redirects")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        redirMap[o.optString("from", "")] = o.optString("to", "")
                    }
                }
                val contentByTitle = HashMap<String, String?>()
                val pages = q?.optJSONArray("pages")
                if (pages != null) {
                    for (i in 0 until pages.length()) {
                        val p = pages.optJSONObject(i) ?: continue
                        val t = p.optString("title", "")
                        if (p.has("missing")) {
                            contentByTitle[t] = null
                            continue
                        }
                        val revs = p.optJSONArray("revisions")
                        val content = revs?.optJSONObject(0)?.optJSONObject("slots")?.optJSONObject("main")?.optString("content", "")
                        contentByTitle[t] = content
                    }
                }
                for (link in chunk) {
                    val n = normMap[link] ?: link
                    val r = redirMap[n] ?: n
                    result[link] = contentByTitle[r] ?: contentByTitle[n] ?: contentByTitle[link]
                }
            }
            done += chunk.size
            progress(if (done >= total) "$prefix… готово ($total)" else "$prefix… $done из $total")
            if (done < total) delay(650)
        }
        return result
    }

    private suspend fun fetchHtmlBatch(
        links: List<String>,
        progress: (String) -> Unit,
        prefix: String
    ): List<Fetched> {
        val total = links.size
        val done = AtomicInteger(0)
        progress("$prefix… 0 из $total")
        return coroutineScope {
            val sem = Semaphore(HTML_CONCURRENCY)
            links.map { link ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val f = try {
                            Fetched(link, loadPage(link))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Fetched(link, null, e.message ?: "network error")
                        }
                        delay(140)
                        val n = done.incrementAndGet()
                        progress(if (n >= total) "$prefix… готово ($total)" else "$prefix… $n из $total")
                        f
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun loadPage(title: String, attempts: Int = 4): WikiPage {
        val url = "$RENDER?title=${enc(title)}&action=render"
        var last: Exception? = null
        var wait = 1000L
        val tries = attempts.coerceAtLeast(1)
        for (i in 0 until tries) {
            try {
                val bytes = Http.getBytes(url, 15000, 30000, MAX_PAGE_BYTES)
                val html = String(bytes, Charsets.UTF_8)
                if (html.contains("mw-parser-output") || html.contains("mw-content-text")) {
                    return analyzePage(title, html)
                }
                last = IOException("Викитека вернула пустую страницу")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                val msg = e.message.orEmpty()
                if (msg.contains("HTTP 404") || msg.contains("HTTP 410")) break
            }
            if (i + 1 < tries) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(6000L)
            }
        }
        throw last ?: IOException("Викитека не отвечает")
    }

    private fun analyzePage(requestedTitle: String, html: String): WikiPage {
        val title = cleanText(requestedTitle)
        val doc = Jsoup.parse(html)
        val author = doc.selectFirst("#ws-author")?.text()?.replace(Regex("(?i)^автор\\s*"), "")?.trim().orEmpty()
            .ifBlank { doc.selectFirst(".ws-author")?.text()?.trim().orEmpty() }

        val sub = LinkedHashSet<String>()
        val other = LinkedHashSet<String>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("href")
            if (!href.startsWith("/wiki/")) continue
            val raw = href.removePrefix("/wiki/").substringBefore('#').substringBefore('?')
            if (raw.isBlank()) continue
            val decoded = Uri.decode(raw).replace('_', ' ').replace(Regex("\\s+"), " ").trim()
            if (decoded.isBlank() || decoded.contains(':')) continue
            if (decoded.startsWith("$title/") && decoded.length > title.length + 1) {
                sub.add(decoded)
            } else if (!decoded.equals(title, true)) {
                other.add(decoded)
            }
        }

        val root = doc.selectFirst(".mw-parser-output") ?: doc.body()
        val blocks = ArrayList<String>()
        if (root != null) {
            root.select(
                "#headertemplate, .ws-noexport, #ws-footer, .headertemplate, .mw-editsection, sup.reference, .reference, " +
                    ".references, .mw-references-wrap, .refbegin, table, .navbox, .catlinks, .licenseContainer, " +
                    "style, script, .noprint, .mw-empty-elt, .hatnote, .dablink, #toc, .toc, .metadata, " +
                    ".sistersitebox, .mw-authority-control, .ws-header, .navigation-not-searchable, .mw-collapsible-toggle, " +
                    ".ws-nav, .ws-footer, .printfooter, .mw-jump-link, .mw-hidden-catlinks, .mw-normal-catlinks, .mw-indicators"
            ).remove()
            collectBlocks(root, blocks)
            if (blocks.isEmpty()) {
                val t = cleanText(root.text())
                if (t.isNotBlank()) blocks.add(t)
            }
        }
        return WikiPage(title, author, blocks.joinToString("\n\n"), sub.toList(), other.toList())
    }

    // ---------- Wikitext helpers ----------

    private fun wikiNeedsHtml(content: String): Boolean {
        val clean = content.replace(Regex("(?s)<!--.*?-->"), "")
        val t = clean.trimStart()
        if (t.startsWith("#REDIRECT", true) || t.startsWith("#перенаправление", true)) return true
        if (Regex("(?i)<pages\\b").containsMatchIn(clean)) return true
        if (Regex("\\{\\{:\\s*[^}]+\\}\\}").containsMatchIn(clean)) return true
        // Parser functions (#tag:poem, #lst, #invoke, ...) and poetry layout templates
        // are much safer to render through MediaWiki itself than to parse by hand.
        if (Regex("\\{\\{\\s*#").containsMatchIn(clean)) return true
        if (Regex("(?i)\\{\\{\\s*(?:poem-title|poem-section)\\b").containsMatchIn(clean)) return true
        return false
    }

    private fun wikiSubLinks(title: String, raw: String): List<String> {
        val src = raw.replace(Regex("(?s)<!--.*?-->"), "")
        val out = LinkedHashSet<String>()
        val rx = Regex("\\[\\[([^\\[\\]]+)\\]\\]")
        for (m in rx.findAll(src)) {
            val target = m.groupValues[1].substringBefore('|').substringBefore('#').trim()
            if (target.isEmpty()) continue
            val resolved = resolveWikiTarget(title, target) ?: continue
            if (!resolved.startsWith("$title/") || resolved.length <= title.length + 1) continue
            if (resolved.contains(':')) continue
            val norm = cleanText(resolved.replace('_', ' '))
            if (norm.length > title.length + 1) out.add(norm)
        }
        return out.toList()
    }

    private fun resolveWikiTarget(base: String, target: String): String? {
        var t = target.replace('_', ' ').trim()
        if (t.startsWith("/")) return base + t
        if (t.startsWith("./")) t = t.substring(2)
        if (t.startsWith("../")) {
            val parts = base.split('/').toMutableList()
            while (t.startsWith("../")) {
                if (parts.size > 1) parts.removeAt(parts.size - 1)
                t = t.substring(3)
            }
            return (parts + t).joinToString("/")
        }
        if (t.startsWith("$base/")) return t
        return null
    }

    private fun wikitextToText(raw: String): String {
        if (raw.isBlank()) return ""
        var s = raw.replace("\r\n", "\n").replace('\r', '\n')
        s = Regex("(?s)<!--.*?-->").replace(s, "")
        s = Regex("(?is)<noinclude\\b[^>]*>.*?</noinclude>").replace(s, "\n\n")
        s = Regex("(?is)<includeonly\\b[^>]*>.*?</includeonly>").replace(s, "")
        s = Regex("(?i)</?noinclude\\b[^>]*>").replace(s, "")
        s = Regex("(?is)<ref\\b[^>]*/>").replace(s, "")
        s = Regex("(?is)<ref\\b[^>]*>.*?</ref>").replace(s, "")
        s = Regex("(?is)<references\\b[^>]*/>").replace(s, "")
        s = Regex("(?is)<references\\b[^>]*>.*?</references>").replace(s, "")
        s = Regex("(?s)<poem\\b[^>]*>(.*?)</poem>").replace(s) { m ->
            "\n\n" + m.groupValues[1].replace("\n", "\n\n") + "\n\n"
        }
        s = processTemplates(s, 0)
        s = Regex("(?s)\\{\\|.*?\\|\\}").replace(s, "\n\n")
        s = processWikiLinks(s)
        s = Regex("\\[https?://[^\\]\\s]+\\s+([^\\]]+)\\]").replace(s) { it.groupValues[1] }
        s = Regex("\\[https?://[^\\]]+\\]").replace(s, "")
        s = Regex("'{2,5}").replace(s, "")
        s = Regex("__[A-Za-zА-Яа-яЁё0-9]+__").replace(s, "")

        val headingRx = Regex("^(={1,6})\\s*(.*?)\\s*\\1\\s*$")
        s = s.lines().joinToString("\n") { line ->
            val t = line.trim()
            val m = headingRx.matchEntire(t)
            if (m != null) "\n\n" + m.groupValues[2].trim() + "\n\n" else line
        }
        s = s.lines().joinToString("\n") { line ->
            val t = line.trimStart()
            if (t.isNotEmpty() && (t[0] == '*' || t[0] == '#' || t[0] == ':' || t[0] == ';')) {
                t.dropWhile { it == '*' || it == '#' || it == ':' || it == ';' }.trimStart()
            } else {
                line
            }
        }
        s = Regex("(?m)^-{4,}\\s*$").replace(s, "\n\n")
        s = Regex("(?i)<br\\s*/?>").replace(s, "\n")
        s = Regex("(?i)</?(?:div|p|center|blockquote|pre|dd|dt|dl|ul|ol|li|h[1-6])\\b[^>]*>").replace(s, "\n\n")
        s = Regex("(?i)<[^>]+>").replace(s, "")
        s = Parser.unescapeEntities(s, false)
            .replace('\u00A0', ' ')
            .replace('\u200B', ' ')
        s = Regex("[ \\t]+").replace(s, " ")

        val paras = ArrayList<String>()
        val cur = ArrayList<String>()
        fun flush() {
            if (cur.isNotEmpty()) {
                paras.add(cur.joinToString(" "))
                cur.clear()
            }
        }
        for (line in s.split('\n')) {
            val t = line.trim()
            if (t.isEmpty()) flush() else cur.add(t)
        }
        flush()
        val filtered = ArrayList<String>()
        for (p in paras) {
            val low = p.lowercase()
            if (low.contains("переход на страницу") && low.contains("аудио")) continue
            filtered.add(p)
        }
        val tailRx = Regex("(?i)^(примечания|примечание|сноски|литература|источники|категории|комментарии|пропущенные строфы)$")
        while (filtered.isNotEmpty() && tailRx.matches(filtered.last().trim())) filtered.removeAt(filtered.size - 1)
        return filtered.joinToString("\n\n")
    }

    private fun processTemplates(input: String, depth: Int): String {
        if (depth > 6 || !input.contains("{{")) return input
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            if (input.startsWith("{{", i)) {
                var level = 0
                var j = i
                while (j < input.length - 1) {
                    if (input.startsWith("{{", j)) {
                        level++
                        j += 2
                        continue
                    }
                    if (input.startsWith("}}", j)) {
                        level--
                        j += 2
                        if (level == 0) break
                        continue
                    }
                    j++
                }
                if (level != 0) {
                    sb.append("{{")
                    i += 2
                    continue
                }
                val inner = input.substring(i + 2, j - 2)
                sb.append(renderTemplate(inner, depth + 1))
                i = j
            } else {
                sb.append(input[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun splitTemplateParams(inner: String): List<String> {
        val parts = ArrayList<String>()
        val cur = StringBuilder()
        var brace = 0
        var link = 0
        var i = 0
        while (i < inner.length) {
            if (inner.startsWith("{{", i)) {
                brace++
                cur.append("{{")
                i += 2
                continue
            }
            if (inner.startsWith("}}", i) && brace > 0) {
                brace--
                cur.append("}}")
                i += 2
                continue
            }
            if (inner.startsWith("[[", i)) {
                link++
                cur.append("[[")
                i += 2
                continue
            }
            if (inner.startsWith("]]", i) && link > 0) {
                link--
                cur.append("]]")
                i += 2
                continue
            }
            val c = inner[i]
            if (c == '|' && brace == 0 && link == 0) {
                parts.add(cur.toString())
                cur.setLength(0)
                i++
                continue
            }
            cur.append(c)
            i++
        }
        parts.add(cur.toString())
        return parts
    }

    private fun renderTemplate(inner: String, depth: Int): String {
        val parts = splitTemplateParams(inner)
        if (parts.isEmpty()) return ""
        val rawName = parts[0].trim()
        val name = rawName.substringBefore(':').trim().lowercase().replace('_', ' ')
        val params = parts.drop(1)
        fun clean(v: String): String = processTemplates(v, depth).trim()
        fun paramValue(p: String): String {
            val t = p.trim()
            if (t.isEmpty()) return ""
            val eq = t.indexOf('=')
            if (eq > 0) {
                val key = t.substring(0, eq).trim()
                if (key.matches(Regex("[\\p{L}_][\\p{L}0-9_ .-]*"))) return t.substring(eq + 1).trim()
            }
            return t
        }

        if (name.startsWith("lang") || name == "nowrap" || name == "nobr" || name == "noitalic" || name == "nobold" || name == "abbr") {
            val candidate = params.lastOrNull() ?: return ""
            val eq = candidate.indexOf('=')
            val key = if (eq > 0) candidate.substring(0, eq).trim() else ""
            val keep = key.isEmpty() || key.lowercase() in setOf("текст", "text", "1")
            if (!keep) return ""
            return clean(paramValue(candidate))
        }
        if (name == "roman" || name == "рим") {
            val value = params.lastOrNull()?.let { paramValue(it).trim().toIntOrNull() } ?: return ""
            return toRoman(value)
        }
        if (name == "poem-section") {
            val candidate = params.firstOrNull() ?: return ""
            return clean(paramValue(candidate))
        }
        if (name.startsWith("эпиграф") || name == "цитата" || name == "blockquote") {
            val vals = params.mapNotNull { p ->
                val v = clean(paramValue(p))
                if (v.isEmpty() || v.matches(Regex("\\d{1,3}"))) null else v
            }
            return vals.joinToString("\n\n")
        }
        return ""
    }

    private fun toRoman(value: Int): String {
        if (value <= 0) return value.toString()
        var n = value.coerceAtMost(3999)
        val numbers = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val symbols = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        val sb = StringBuilder()
        for (i in numbers.indices) {
            while (n >= numbers[i]) {
                sb.append(symbols[i])
                n -= numbers[i]
            }
        }
        return sb.toString()
    }

    private fun processWikiLinks(input: String): String {
        if (!input.contains("[[")) return input
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            val start = input.indexOf("[[", i)
            if (start < 0) {
                sb.append(input, i, input.length)
                break
            }
            sb.append(input, i, start)
            val end = input.indexOf("]]", start + 2)
            if (end < 0) {
                sb.append(input, start, input.length)
                break
            }
            val inner = input.substring(start + 2, end)
            val pipe = inner.indexOf('|')
            val target = (if (pipe >= 0) inner.substring(0, pipe) else inner).trim()
            val label = if (pipe >= 0) inner.substring(pipe + 1).trim() else ""
            val low = target.lowercase()
            val isFile = low.startsWith("файл:") || low.startsWith("file:") || low.startsWith("изображение:") || low.startsWith("image:") || low.startsWith("медиа:") || low.startsWith("media:")
            val isCat = low.startsWith("категория:") || low.startsWith("category:")
            val isInterwiki = Regex("^[a-z]{2,3}(?:-[a-z]+)?:").containsMatchIn(low)
            if (!isFile && !isCat && !isInterwiki) {
                val text = if (label.isNotEmpty()) label else target.substringBefore('#')
                sb.append(text)
            }
            i = end + 2
        }
        return sb.toString()
    }

    // ---------- Structure & labels ----------

    private fun directChildren(parentTitle: String, subLinks: List<String>): List<String> {
        if (subLinks.isEmpty()) return emptyList()
        val all = subLinks.toHashSet()
        val out = LinkedHashSet<String>()
        for (l in subLinks) {
            var parent: String? = null
            var idx = l.lastIndexOf('/')
            while (idx > parentTitle.length) {
                val cand = l.substring(0, idx)
                if (cand.startsWith("$parentTitle/") && all.contains(cand)) {
                    parent = cand
                    break
                }
                idx = l.lastIndexOf('/', idx - 1)
            }
            if (parent == null) out.add(l)
        }
        return out.toList()
    }

    private fun chapterTitle(link: String, rootTitle: String, book: Book): String {
        val rel = if (link.startsWith("$rootTitle/")) link.removePrefix("$rootTitle/") else link.substringAfterLast('/')
        val parts = rel.split('/').map { it.trim() }.filter { it.isNotEmpty() && !isEditionSegment(it) }
        val pretty = parts.joinToString(" · ")
        return pretty.ifBlank { book.title.ifBlank { "Текст" } }
    }

    private fun isOldOrthography(link: String): Boolean {
        val seg = link.substringAfterLast('/').trim()
        return seg.equals("ДО", true) || Regex("""\(\s*ДО\s*\)$""", RegexOption.IGNORE_CASE).containsMatchIn(seg)
    }

    private fun isEditionSegment(s: String): Boolean {
        val t = s.trim()
        if (t.equals("СО", true) || t.equals("ДО", true)) return true
        if (Regex("""\(\s*(?:СО|ДО)\s*\)$""", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        if (Regex("""^(?:СС|ПСС|СО|Собрание сочинений)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        return false
    }

    private fun isEditionLink(link: String, parentTitle: String): Boolean {
        val rel = if (link.startsWith("$parentTitle/")) link.removePrefix("$parentTitle/") else link.substringAfterLast('/')
        return isEditionSegment(rel)
    }

    private fun plausibleAlternate(link: String, currentTitle: String): Boolean {
        if (link.equals(currentTitle, true)) return false
        if (link.length < 2) return false
        val low = link.lowercase()
        if (low.contains("значения") || low.contains("энциклопед") || low.contains("словарь")) return false
        if (low.startsWith("список") || low.startsWith("категория") || low.startsWith("шаблон")) return false
        if (isOldOrthography(link)) return false
        return true
    }

    private fun isPermanent(error: String?): Boolean {
        val m = error.orEmpty()
        return m.contains("HTTP 404") || m.contains("HTTP 410")
    }

    private fun ensureHeading(title: String, text: String): String {
        val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstLine.equals(title, ignoreCase = true) || firstLine.startsWith(title, ignoreCase = true)) return text
        return "$title\n\n$text"
    }

    private fun rawBlockText(el: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            for (child in node.childNodes()) {
                when (child) {
                    is TextNode -> sb.append(child.wholeText)
                    is Element -> {
                        val tag = child.tagName().lowercase()
                        if (tag == "br") {
                            sb.append('\n')
                        } else {
                            val block = tag == "p" || tag == "div" || tag == "li" || tag == "tr"
                            if (block) sb.append('\n')
                            walk(child)
                            if (block) sb.append('\n')
                        }
                    }
                }
            }
        }
        walk(el)
        return sb.toString()
    }

    private fun cleanBlock(s: String): String = s
        .replace('\u00A0', ' ')
        .replace('\u200B', ' ')
        .replace("\u00AD", "")
        .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
        .replace(Regex(" *\\n *"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private fun collectBlocks(el: Element, out: MutableList<String>) {
        for (child in el.children()) {
            val tag = child.tagName().lowercase()
            when (tag) {
                "script", "style", "sup", "table", "figure" -> Unit
                "p", "h1", "h2", "h3", "h4", "h5", "h6", "li", "dd", "dt", "blockquote", "pre" -> {
                    val t = cleanBlock(rawBlockText(child))
                    if (t.isNotEmpty()) out.add(t)
                }
                "br", "hr" -> Unit
                else -> {
                    if (child.children().isEmpty()) {
                        val t = cleanBlock(rawBlockText(child))
                        if (t.isNotEmpty()) out.add(t)
                    } else {
                        collectBlocks(child, out)
                    }
                }
            }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
