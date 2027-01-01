package com.ras4ek.books.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.File
import java.io.IOException
import java.net.URLEncoder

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
                val fileName = "wikisource_${hex(book.id)}.txt"
                val target = File(booksDir, fileName)
                atomicWrite(target, parsed.chapters.joinToString("\n\n") { it.text }.toByteArray(Charsets.UTF_8))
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
        val parsed = parseByFormat(file, item.format, item.book.title, item.book.author)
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
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } ?: throw IllegalStateException("Не удалось открыть выбранный файл")
        if (bytes.isEmpty()) throw IllegalStateException("Файл пустой")
        if (bytes.size > 80 * 1024 * 1024) throw IllegalStateException("Файл больше 80 МБ — слишком большой для импорта")

        val name = displayName?.takeIf { it.isNotBlank() } ?: "book"
        val extFromName = name.substringAfterLast('.', "").lowercase()
        val ext = when {
            extFromName in setOf("epub", "fb2", "txt", "pdf") -> extFromName
            mime?.contains("epub", true) == true -> "epub"
            mime?.contains("fb2", true) == true || mime?.contains("fictionbook", true) == true -> "fb2"
            mime == "application/pdf" -> "pdf"
            mime?.startsWith("text/", true) == true -> "txt"
            looksLikeZip(bytes) -> "epub"
            bytes.size > 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() -> "pdf"
            else -> "txt"
        }
        val now = System.currentTimeMillis()
        val id = "local-$now"
        val fileName = "import_${now}.$ext"
        val target = File(booksDir, fileName)
        atomicWrite(target, bytes)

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
    private const val MAX_CHAPTERS = 120

    private data class WikiPage(
        val title: String,
        val html: String,
        val author: String,
        val text: String,
        val subLinks: List<String>,
        val otherLinks: List<String>
    )

    suspend fun fetch(book: Book, progress: (String) -> Unit): ParsedBook {
        val start = book.sourceKey.ifBlank { throw IllegalStateException("Не указана страница Викитеки") }
        val parse = parsePage(start) ?: throw IllegalStateException("Викитека не отдала страницу книги")
        val rootTitle = cleanText(parse.optString("title", start)).ifBlank { start }
        val rootPage = analyzePage(parse, rootTitle)
        val parsed = buildFrom(rootPage, book, progress, depth = 0)
        return parsed.copy(title = book.title.ifBlank { parsed.title })
    }

    private suspend fun buildFrom(page: WikiPage, book: Book, progress: (String) -> Unit, depth: Int): ParsedBook {
        val leaves = leafLinks(page)
        if (leaves.isNotEmpty()) {
            progress("Загружаем главы из Викитеки…")
            val fetched = fetchLeaves(page, leaves)
            if (fetched.isNotEmpty()) {
                val author = page.author.ifBlank { fetched.firstNotNullOfOrNull { it.second } ?: "Викитека" }
                return ParsedBook(book.title, author, splitLongChapters(fetched.map { it.first }))
            }
        }

        val own = page.text.trim()
        if (own.length >= 200) {
            val chTitle = book.title.ifBlank { cleanText(page.title.substringBefore(" (")) }
            val text = ensureHeading(chTitle, own)
            return ParsedBook(book.title, page.author.ifBlank { "Викитека" }, splitLongChapters(listOf(Chapter(chTitle, text))))
        }

        if (depth < 1) {
            val next = page.otherLinks.firstOrNull { link ->
                !link.equals(page.title, true) && !link.contains("значения", true) && link.length > 1
            }
            if (next != null) {
                val nextParse = runCatching { parsePage(next) }.getOrNull()
                if (nextParse != null) {
                    val t = cleanText(nextParse.optString("title", next)).ifBlank { next }
                    val nextPage = analyzePage(nextParse, t)
                    if (nextPage.text.length >= 80 || nextPage.subLinks.isNotEmpty()) {
                        return buildFrom(nextPage, book, progress, depth + 1)
                    }
                }
            }
        }

        if (own.isNotBlank()) {
            val chTitle = book.title.ifBlank { "Текст" }
            return ParsedBook(book.title, page.author.ifBlank { "Викитека" }, listOf(Chapter(chTitle, ensureHeading(chTitle, own))))
        }
        throw IllegalStateException("В Викитеке не найден текст этой страницы. Открой её на сайте источника.")
    }

    private fun leafLinks(page: WikiPage): List<String> {
        val links = page.subLinks
        if (links.isEmpty()) return emptyList()
        val leaves = LinkedHashSet<String>()
        for (l in links) {
            val isParent = links.any { it != l && it.startsWith("$l/") }
            if (!isParent) leaves.add(l)
        }
        return leaves.take(MAX_CHAPTERS)
    }

    private suspend fun fetchLeaves(page: WikiPage, leaves: List<String>): List<Pair<Chapter, String?>> = coroutineScope {
        val sem = Semaphore(5)
        val base = page.title
        leaves.mapIndexed { idx, link ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val parse = runCatching { parsePage(link) }.getOrNull() ?: return@withPermit null
                    val actualTitle = cleanText(parse.optString("title", link)).ifBlank { link }
                    val leaf = analyzePage(parse, actualTitle)
                    val body = leaf.text.trim()
                    if (body.length < 3) return@withPermit null
                    val rel = link.removePrefix("$base/").let { if (it == link) link.substringAfterLast('/') else it }
                    val chTitle = rel.replace('/', ' ').replace("_", " ").replace(Regex("\\s+"), " ").trim().ifBlank { "Глава ${idx + 1}" }
                    val chapter = Chapter(chTitle, ensureHeading(chTitle, body))
                    chapter to leaf.author.takeIf { it.isNotBlank() }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun ensureHeading(title: String, text: String): String {
        val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstLine.equals(title, ignoreCase = true) || firstLine.startsWith(title, ignoreCase = true)) return text
        return "$title\n\n$text"
    }

    private suspend fun parsePage(title: String): JSONObject? {
        val url = "$API?action=parse&page=${enc(title)}&prop=text&format=json&formatversion=2&disableeditsection=1&disabletoc=1&redirects=1"
        val raw = Http.getText(url, 15000, 14 * 1024 * 1024)
        val json = JSONObject(raw)
        return json.optJSONObject("parse")
    }

    private fun analyzePage(parse: JSONObject, fallbackTitle: String): WikiPage {
        val title = cleanText(parse.optString("title", fallbackTitle)).ifBlank { fallbackTitle }
        val html = parse.optString("text", "")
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
                    ".sistersitebox, .mw-authority-control, .ws-header, .navigation-not-searchable, .mw-collapsible-toggle"
            ).remove()
            collectBlocks(root, blocks)
            if (blocks.isEmpty()) {
                val t = cleanText(root.text())
                if (t.isNotBlank()) blocks.add(t)
            }
        }
        return WikiPage(title, html, author, blocks.joinToString("\n\n"), sub.toList(), other.toList())
    }

    private fun collectBlocks(el: Element, out: MutableList<String>) {
        for (child in el.children()) {
            val tag = child.tagName().lowercase()
            when (tag) {
                "script", "style", "sup", "table", "figure" -> Unit
                "p", "h1", "h2", "h3", "h4", "h5", "h6", "li", "dd", "dt", "blockquote", "pre" -> {
                    val t = cleanText(child.text())
                    if (t.isNotEmpty()) out.add(t)
                }
                "br", "hr" -> Unit
                else -> {
                    if (child.children().isEmpty()) {
                        val t = cleanText(child.text())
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
