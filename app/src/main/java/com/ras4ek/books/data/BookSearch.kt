package com.ras4ek.books.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    private const val UA = "Mozilla/5.0 (Linux; Android 14; RastekBooks/1.0) AppleWebKit/537.36"

    suspend fun getText(url: String, timeoutMs: Int = 12000, maxBytes: Int = 8 * 1024 * 1024): String =
        withContext(Dispatchers.IO) {
            String(getBytes(url, timeoutMs, timeoutMs, maxBytes.toLong()), Charsets.UTF_8)
        }

    suspend fun getBytes(
        url: String,
        connectTimeoutMs: Int = 12000,
        readTimeoutMs: Int = 25000,
        maxBytes: Long = 60L * 1024 * 1024
    ): ByteArray = withContext(Dispatchers.IO) {
        var current = URL(url)
        var redirects = 0
        while (true) {
            val conn = current.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("Accept-Language", "ru,en;q=0.8")
            try {
                val code = conn.responseCode
                if (code in 300..399 && code != 304) {
                    val loc = conn.getHeaderField("Location")
                    if (loc.isNullOrBlank() || redirects >= 7) throw IOException("Сайт источника не отдал файл")
                    current = URL(current, loc)
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }
                val len = conn.contentLengthLong
                if (len > maxBytes) throw IOException("Файл слишком большой для загрузки")
                val out = ByteArrayOutputStream(if (len in 1..maxBytes) len.toInt() else 8192)
                conn.inputStream.use { inp ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val r = inp.read(buf)
                        if (r < 0) break
                        total += r
                        if (total > maxBytes) throw IOException("Файл слишком большой для загрузки")
                        out.write(buf, 0, r)
                    }
                }
                return@withContext out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ByteArray(0)
    }

    suspend fun postForm(
        url: String,
        formBody: String,
        connectTimeoutMs: Int = 15000,
        readTimeoutMs: Int = 30000,
        maxBytes: Long = 16L * 1024 * 1024
    ): String = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("Accept-Language", "ru,en;q=0.8")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            val payload = formBody.toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val len = conn.contentLengthLong
            if (len > maxBytes) throw IOException("Файл слишком большой для загрузки")
            val out = ByteArrayOutputStream(if (len in 1..maxBytes) len.toInt() else 8192)
            conn.inputStream.use { inp ->
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    total += r
                    if (total > maxBytes) throw IOException("Файл слишком большой для загрузки")
                    out.write(buf, 0, r)
                }
            }
            String(out.toByteArray(), Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }
}

data class SearchResults(
    val query: String,
    val readable: List<Book>,
    val external: List<Book>,
    val failedSources: List<String>,
    val tookMs: Long
) {
    val isEmpty: Boolean get() = readable.isEmpty() && external.isEmpty()
}

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

private fun normalizeKey(s: String): String = s.lowercase().replace(Regex("[^a-zа-яё0-9]+"), "").take(56)

private fun optText(o: JSONObject, key: String): String {
    val v = o.opt(key) ?: return ""
    return when (v) {
        is JSONArray -> (0 until v.length()).mapNotNull { i ->
            when (val x = v.opt(i)) {
                null, JSONObject.NULL -> null
                is String -> x.takeIf { it.isNotBlank() }
                else -> x.toString()
            }
        }.joinToString(", ")
        JSONObject.NULL -> ""
        is String -> v
        else -> v.toString()
    }
}

private fun firstLanguage(o: JSONObject): String {
    val v = o.opt("language")
    val raw = when (v) {
        is JSONArray -> (0 until v.length()).mapNotNull { v.optString(it, "").takeIf { s -> s.isNotBlank() } }.firstOrNull().orEmpty()
        is String -> v
        else -> ""
    }
    return normalizeLanguage(raw)
}

class BookSearch {

    suspend fun searchAll(query: String): SearchResults = coroutineScope {
        val q = query.trim()
        val started = System.currentTimeMillis()
        val gutD = async { runCatching { searchGutendex(q) } }
        val wikiD = async { runCatching { searchWikisource(q) } }
        val arcD = async { runCatching { searchArchive(q) } }
        val olD = async { runCatching { searchOpenLibrary(q) } }
        val googleD = async { runCatching { searchGoogle(q) } }

        val failed = ArrayList<String>()
        fun <T> take(name: String, r: Result<T>, fallback: T): T = r.getOrElse {
            failed.add(name)
            fallback
        }

        val gut = take("Project Gutenberg", gutD.await(), emptyList())
        val wiki = take("Викитека", wikiD.await(), emptyList())
        val arc = take("Internet Archive", arcD.await(), emptyList())
        val ol = take("Open Library", olD.await(), emptyList())
        val google = take("Google Книги", googleD.await(), emptyList())

        val olReadable = ol.filter { it.canRead }
        val olExternal = ol.filter { !it.canRead }
        val googleReadable = google.filter { it.canRead }
        val googleExternal = google.filter { !it.canRead }

        val cyrillic = q.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' }
        fun priority(b: Book): Int {
            if (cyrillic) {
                return when (b.source) {
                    Source.WIKISOURCE -> 0
                    Source.ARCHIVE -> 1
                    Source.GUTENDEX -> 2
                    Source.GOOGLE -> 3
                    else -> 4
                }
            }
            return when (b.source) {
                Source.GUTENDEX -> 0
                Source.ARCHIVE -> 1
                Source.WIKISOURCE -> 2
                Source.GOOGLE -> 3
                else -> 4
            }
        }

        val allReadable = (gut + wiki + arc + olReadable + googleReadable)
            .sortedWith(compareBy<Book> { priority(it) })
        val seenTitles = HashSet<String>()
        val readable = ArrayList<Book>()
        for (b in allReadable) {
            val key = normalizeKey(b.title)
            if (key.isBlank() || seenTitles.add(key)) readable.add(b)
            if (readable.size >= 36) break
        }

        val external = ArrayList<Book>()
        for (b in (olExternal + googleExternal)) {
            val key = normalizeKey(b.title)
            if (key.isNotBlank() && key in seenTitles) continue
            if (external.any { normalizeKey(it.title) == key }) continue
            external.add(b)
            if (external.size >= 24) break
        }

        SearchResults(
            query = q,
            readable = readable,
            external = external,
            failedSources = failed,
            tookMs = System.currentTimeMillis() - started
        )
    }

    suspend fun trending(): List<Book> {
        return runCatching {
            val json = JSONObject(Http.getText("https://gutendex.com/books/", 10000))
            parseGutendex(json, 12)
        }.getOrElse { emptyList() }
    }

    // ---------- Gutendex / Project Gutenberg ----------

    private suspend fun searchGutendex(query: String): List<Book> {
        val json = JSONObject(Http.getText("https://gutendex.com/books/?search=${enc(query)}", 11000))
        return parseGutendex(json, 16)
    }

    private fun parseGutendex(json: JSONObject, limit: Int): List<Book> {
        val arr = json.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Book>()
        for (i in 0 until arr.length()) {
            if (out.size >= limit) break
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            if (id <= 0) continue
            val fm = o.optJSONObject("formats")
            val fmt = pickGutenbergFormat(fm) ?: continue
            val title = cleanText(o.optString("title", "")).ifBlank { "Книга #$id" }
            val authors = ArrayList<String>()
            val aArr = o.optJSONArray("authors")
            if (aArr != null) {
                for (j in 0 until aArr.length()) {
                    val a = aArr.optJSONObject(j) ?: continue
                    val n = prettyAuthor(cleanText(a.optString("name", "")))
                    if (n.isNotBlank()) authors.add(n)
                }
            }
            val author = authors.distinct().take(2).joinToString(", ").ifBlank { "Неизвестный автор" }
            val subjects = ArrayList<String>()
            val sArr = o.optJSONArray("subjects")
            if (sArr != null) {
                for (j in 0 until sArr.length()) {
                    val s = cleanText(sArr.optString(j, ""))
                    if (s.isNotBlank()) subjects.add(s)
                }
            }
            val langs = ArrayList<String>()
            val lArr = o.optJSONArray("languages")
            if (lArr != null) {
                for (j in 0 until lArr.length()) {
                    val l = normalizeLanguage(lArr.optString(j, ""))
                    if (l.isNotBlank()) langs.add(l)
                }
            }
            val cover = fm?.let { f ->
                f.keys().asSequence().firstOrNull { it.startsWith("image/jpeg", true) }?.let { k ->
                    f.optString(k, "").takeIf { it.startsWith("http") }?.replaceFirst("http://", "https://")
                }
            }
            val desc = if (subjects.isNotEmpty()) {
                "Project Gutenberg · Темы: ${subjects.take(3).joinToString(", ")}."
            } else {
                "Классика из открытой библиотеки Project Gutenberg. Можно читать и слушать офлайн."
            }
            out.add(
                Book(
                    id = "gut-$id",
                    title = title,
                    author = author,
                    description = desc,
                    coverUrl = cover,
                    source = Source.GUTENDEX,
                    sourceKey = id.toString(),
                    language = langs.joinToString(", "),
                    subjects = subjects.take(5),
                    readUrl = fmt.second,
                    readFormat = fmt.first,
                    webUrl = "https://www.gutenberg.org/ebooks/$id",
                    canRead = true,
                    isExternal = false
                )
            )
        }
        return out
    }

    private fun pickGutenbergFormat(fm: JSONObject?): Pair<String, String>? {
        if (fm == null) return null
        val keys = fm.keys().asSequence().toList()
        fun urlFor(pred: (String) -> Boolean): String? {
            for (k in keys) {
                if (!pred(k)) continue
                val u = fm.optString(k, "")
                if (u.startsWith("http://") || u.startsWith("https://")) return u.replaceFirst("http://", "https://")
            }
            return null
        }
        val epub = urlFor { it.equals("application/epub+zip", true) }
            ?: urlFor { it.contains("epub", true) && !it.contains("images", true) && !it.contains("noimages", true) }
            ?: urlFor { it.contains("epub", true) }
        if (epub != null) return "epub" to epub
        val txt = urlFor { it.equals("text/plain; charset=utf-8", true) }
            ?: urlFor { it.startsWith("text/plain", true) && it.contains("utf-8", true) }
            ?: urlFor { it.startsWith("text/plain", true) && !it.contains("zip", true) }
        if (txt != null) return "txt" to txt
        val html = urlFor { it.startsWith("text/html", true) }
        if (html != null) return "html" to html
        return null
    }

    // ---------- Russian Wikisource ----------

    private val wikiNoisePrefixes = listOf(
        "ЭСБЕ/", "МЭСБЕ/", "БСЭ1/", "РБС/", "ЕЭБЕ/", "Православная богословская энциклопедия/",
        "Энциклопедический словарь", "Толковый словарь", "Автор:", "Викитека:", "Файл:", "Категория:", "Шаблон:", "Обсуждение:"
    )

    private suspend fun searchWikisource(query: String): List<Book> {
        val url = "https://ru.wikisource.org/w/api.php?action=query&list=search&srsearch=${enc(query)}&srnamespace=0&srlimit=16&format=json&formatversion=2"
        val json = JSONObject(Http.getText(url, 11000))
        val arr = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()

        data class Hit(val base: String, val snippet: String)
        val hits = ArrayList<Hit>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawTitle = cleanText(o.optString("title", ""))
            if (rawTitle.isBlank()) continue
            if (wikiNoisePrefixes.any { rawTitle.startsWith(it) }) continue
            val base = rawTitle.substringBefore('/').trim()
            if (base.isBlank()) continue
            if (base.endsWith("(значения)")) continue
            if (!seen.add(base)) continue
            val snippet = cleanText(Jsoup.parse(o.optString("snippet", "")).text()).take(200)
            hits.add(Hit(base, snippet))
        }
        if (hits.isEmpty()) return emptyList()

        val withParen = hits.filter { it.base.contains(" (") }.map { it.base }
        val filtered = hits.filter { h ->
            val shadowedByEdition = !h.base.contains(" (") && withParen.any { it.startsWith(h.base + " (") }
            !shadowedByEdition
        }.ifEmpty { hits }

        val out = ArrayList<Book>()
        for (h in filtered.take(12)) {
            val (displayTitle, displayAuthor) = splitWikiTitle(h.base)
            val desc = if (h.snippet.isNotBlank()) "Викитека · ${h.snippet}" else "Открытый текст из русской Викитеки."
            out.add(
                Book(
                    id = "wiki-${Integer.toHexString(h.base.hashCode())}",
                    title = displayTitle,
                    author = displayAuthor,
                    description = desc,
                    coverUrl = null,
                    source = Source.WIKISOURCE,
                    sourceKey = h.base,
                    language = "Русский",
                    subjects = listOf("Викитека", "Классика"),
                    readFormat = "wikisource",
                    webUrl = "https://ru.wikisource.org/wiki/${Uri.encode(h.base.replace(' ', '_'))}",
                    canRead = true,
                    isExternal = false
                )
            )
        }
        return out
    }

    private fun splitWikiTitle(base: String): Pair<String, String> {
        val m = Regex("^(.*)\\s\\(([^()]{2,40})\\)$").find(base) ?: return base to "Викитека"
        val title = m.groupValues[1].trim()
        val inner = m.groupValues[2].trim()
        if (looksLikePersonName(inner)) return title to inner
        return base to "Викитека"
    }

    private fun looksLikePersonName(inner: String): Boolean {
        if (inner.length < 2 || inner.any { it.isDigit() }) return false
        val low = inner.lowercase()
        val bad = listOf("издан", "редакц", "перевод", "том", "сборник", "значен", "версия", "книга", "повесть", "роман", "пьеса", "поэма", "рассказ", "сказка", "цикл", "часть", "песн", "глава", "вариант", "список", "указатель", "энциклопед", "словарь", "журнал", "газета", "сцен", "драма", "комед", "трагед", "стих", "проза")
        if (bad.any { low.startsWith(it) || low.contains(" $it") }) return false
        val tokens = inner.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 5) return false
        for (t in tokens) {
            val c = t.firstOrNull() ?: return false
            if (!(c.isUpperCase() || c == '(')) return false
            if (!t.all { it.isLetter() || it == '.' || it == '-' || it == '(' || it == ')' }) return false
        }
        return true
    }

    // ---------- Internet Archive ----------

    private val archiveNoise = listOf(
        "критик", "очерк", "исследован", "комментар", "реферат", "анализ", "библиограф",
        "материалы", "словарь", "энциклопед", "учебник", "пособие", "лекции", "сборник статей",
        "реценз", "диссертац", "конспект", "методич", "программа", "указатель", "каталог"
    )

    private suspend fun searchArchive(query: String): List<Book> {
        val safe = query.replace("\"", " ").replace("(", " ").replace(")", " ").replace(":", " ").trim()
        if (safe.isBlank()) return emptyList()
        val lucene = "(title:(\"$safe\") OR creator:(\"$safe\")) AND mediatype:texts AND -collection:(inlibrary OR printdisabled)"
        val url = "https://archive.org/advancedsearch.php?q=${enc(lucene)}" +
            "&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=year&fl[]=language&fl[]=downloads&fl[]=collection" +
            "&sort[]=${enc("downloads desc")}&rows=16&page=1&output=json"
        val json = JSONObject(Http.getText(url, 13000))
        val docs = json.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()

        data class Raw(val book: Book, val noise: Boolean)
        val raws = ArrayList<Raw>()
        for (i in 0 until docs.length()) {
            val o = docs.optJSONObject(i) ?: continue
            val identifier = o.optString("identifier", "").trim()
            if (identifier.isBlank()) continue
            val title = cleanText(optText(o, "title"))
            if (title.isBlank()) continue
            val coll = o.optJSONArray("collection")
            var blocked = false
            if (coll != null) {
                for (j in 0 until coll.length()) {
                    val c = coll.optString(j, "").lowercase()
                    if (c == "inlibrary" || c == "printdisabled" || c.startsWith("lending")) {
                        blocked = true
                        break
                    }
                }
            }
            if (blocked) continue
            val creator = prettyAuthor(cleanText(optText(o, "creator"))).ifBlank { "Неизвестный автор" }
            val year = cleanText(optText(o, "year")).take(4)
            val lang = firstLanguage(o)
            val desc = buildString {
                append("Открытый текст из Internet Archive.")
                if (year.isNotBlank()) append(" Год: $year.")
                append(" Можно читать и слушать офлайн.")
            }
            val lowTitle = title.lowercase()
            val isNoise = archiveNoise.any { lowTitle.contains(it) }
            val book = Book(
                id = "ia-${Integer.toHexString(identifier.hashCode())}",
                title = title,
                author = creator,
                description = desc,
                coverUrl = "https://archive.org/services/img/${Uri.encode(identifier)}",
                source = Source.ARCHIVE,
                sourceKey = identifier,
                language = lang,
                year = year,
                readFormat = "archive-text",
                webUrl = "https://archive.org/details/${Uri.encode(identifier)}",
                canRead = true,
                isExternal = false
            )
            raws.add(Raw(book, isNoise))
        }
        val good = raws.filter { !it.noise }
        val chosen = if (good.isNotEmpty()) good else raws
        val seen = HashSet<String>()
        return chosen.map { it.book }.filter { seen.add(normalizeKey(it.title)) }.take(12)
    }

    // ---------- Open Library ----------

    private suspend fun searchOpenLibrary(query: String): List<Book> {
        val url = "https://openlibrary.org/search.json?q=${enc(query)}&limit=14" +
            "&fields=key,title,author_name,first_publish_year,cover_i,language,ia,ebook_access,subject,edition_count"
        val json = JSONObject(Http.getText(url, 12000))
        val docs = json.optJSONArray("docs") ?: return emptyList()
        val out = ArrayList<Book>()
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val title = cleanText(d.optString("title", ""))
            if (title.isBlank()) continue
            val key = d.optString("key", "").trim()
            val authors = ArrayList<String>()
            val aArr = d.optJSONArray("author_name")
            if (aArr != null) {
                for (j in 0 until aArr.length()) {
                    val a = cleanText(aArr.optString(j, ""))
                    if (a.isNotBlank()) authors.add(a)
                }
            }
            val author = authors.take(2).joinToString(", ").ifBlank { "Неизвестный автор" }
            val year = if (d.has("first_publish_year") && !d.isNull("first_publish_year")) d.optInt("first_publish_year", 0).let { if (it > 0) it.toString() else "" } else ""
            val cover = if (d.has("cover_i") && !d.isNull("cover_i")) "https://covers.openlibrary.org/b/id/${d.optInt("cover_i")}-L.jpg" else null
            val lang = firstLanguage(d)
            val subjects = ArrayList<String>()
            val subArr = d.optJSONArray("subject")
            if (subArr != null) {
                for (j in 0 until minOf(subArr.length(), 8)) {
                    val s = cleanText(subArr.optString(j, ""))
                    if (s.isNotBlank()) subjects.add(s.replaceFirstChar { it.uppercase() })
                }
            }
            val access = d.optString("ebook_access", "")
            val ia = d.optJSONArray("ia")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it, "").trim() }.firstOrNull { it.isNotBlank() }
            }.orEmpty()

            if (access == "public" && ia.isNotBlank()) {
                out.add(
                    Book(
                        id = "ia-${Integer.toHexString(ia.hashCode())}",
                        title = title,
                        author = author,
                        description = "Открытый текст через Internet Archive и Open Library. Можно читать и слушать офлайн.",
                        coverUrl = "https://archive.org/services/img/${Uri.encode(ia)}",
                        source = Source.ARCHIVE,
                        sourceKey = ia,
                        language = lang,
                        year = year,
                        subjects = subjects.take(4),
                        readFormat = "archive-text",
                        webUrl = "https://archive.org/details/${Uri.encode(ia)}",
                        canRead = true,
                        isExternal = false
                    )
                )
            } else {
                val desc = when (access) {
                    "borrowable" -> "Доступна для чтения в цифровой библиотеке Open Library: книгу можно взять на время на сайте."
                    "printdisabled" -> "Издание доступно в защищённом формате для людей с нарушениями зрения. Подробности — на Open Library."
                    else -> "Карточка книги в Open Library: издания, библиотеки и магазины. Полный текст откроется на сайте источника."
                }
                val web = if (key.startsWith("http")) key else "https://openlibrary.org$key"
                out.add(
                    Book(
                        id = "ol-${Integer.toHexString(key.hashCode())}",
                        title = title,
                        author = author,
                        description = desc,
                        coverUrl = cover,
                        source = Source.OPENLIBRARY,
                        sourceKey = key,
                        language = lang,
                        year = year,
                        subjects = subjects.take(4),
                        readFormat = "",
                        webUrl = web,
                        canRead = false,
                        isExternal = true
                    )
                )
            }
        }
        return out
    }

    // ---------- Google Books ----------

    private suspend fun searchGoogle(query: String): List<Book> {
        val url = "https://www.googleapis.com/books/v1/volumes?q=${enc(query)}&maxResults=20&printType=books"
        val json = JSONObject(Http.getText(url, 9000))
        val items = json.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Book>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val volId = item.optString("id", "").trim()
            val vi = item.optJSONObject("volumeInfo") ?: continue
            val title = cleanText(vi.optString("title", ""))
            if (title.isBlank() || volId.isBlank()) continue
            val subtitle = cleanText(vi.optString("subtitle", ""))
            val fullTitle = if (subtitle.isNotBlank() && !title.contains(subtitle, ignoreCase = true)) "$title. $subtitle" else title
            val authors = ArrayList<String>()
            val aArr = vi.optJSONArray("authors")
            if (aArr != null) {
                for (j in 0 until aArr.length()) {
                    val a = cleanText(aArr.optString(j, ""))
                    if (a.isNotBlank()) authors.add(a)
                }
            }
            val author = authors.take(2).joinToString(", ").ifBlank { "Неизвестный автор" }
            val descRaw = Jsoup.parse(vi.optString("description", "")).text()
            val desc = cleanText(descRaw).let { if (it.length > 360) it.take(357).trimEnd() + "…" else it }
            val cover = vi.optJSONObject("imageLinks")?.let { links ->
                (links.optString("thumbnail", "").ifBlank { links.optString("smallThumbnail", "") })
                    .replaceFirst("http://", "https://").takeIf { it.startsWith("https://") }
            }
            val year = vi.optString("publishedDate", "").take(4)
            val lang = normalizeLanguage(vi.optString("language", ""))
            val subjects = ArrayList<String>()
            val cArr = vi.optJSONArray("categories")
            if (cArr != null) {
                for (j in 0 until cArr.length()) {
                    val s = cleanText(cArr.optString(j, ""))
                    if (s.isNotBlank()) subjects.add(s)
                }
            }
            val access = item.optJSONObject("accessInfo")
            val view = access?.optString("viewability", "").orEmpty()
            val epub = access?.optJSONObject("epub")
            val pdf = access?.optJSONObject("pdf")
            val epubLink = epub?.optString("downloadLink", "").orEmpty()
            val pdfLink = pdf?.optString("downloadLink", "").orEmpty()
            val isPublic = view == "ALL_PUBLIC"
            val safeVolId = volId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val web = vi.optString("infoLink", "").ifBlank { vi.optString("previewLink", "") }.ifBlank { "https://books.google.com/books?id=${enc(volId)}" }

            if (isPublic && epubLink.startsWith("http")) {
                out.add(
                    Book(
                        id = "gb-$safeVolId",
                        title = fullTitle,
                        author = author,
                        description = (if (desc.isNotBlank()) "$desc " else "") + "Полный текст в открытом доступе Google Книг.",
                        coverUrl = cover,
                        source = Source.GOOGLE,
                        sourceKey = volId,
                        language = lang,
                        year = year,
                        subjects = subjects.take(4),
                        readUrl = epubLink.replaceFirst("http://", "https://"),
                        readFormat = "epub",
                        webUrl = web,
                        canRead = true,
                        isExternal = false
                    )
                )
            } else if (isPublic && pdfLink.startsWith("http")) {
                out.add(
                    Book(
                        id = "gb-$safeVolId",
                        title = fullTitle,
                        author = author,
                        description = (if (desc.isNotBlank()) "$desc " else "") + "Полный текст в открытом доступе Google Книг (PDF).",
                        coverUrl = cover,
                        source = Source.GOOGLE,
                        sourceKey = volId,
                        language = lang,
                        year = year,
                        subjects = subjects.take(4),
                        readUrl = pdfLink.replaceFirst("http://", "https://"),
                        readFormat = "pdf",
                        webUrl = web,
                        canRead = true,
                        isExternal = false
                    )
                )
            } else {
                val prefix = when (view) {
                    "PARTIAL", "SAMPLE" -> "Есть фрагмент для чтения. "
                    else -> ""
                }
                val extDesc = prefix + desc.ifBlank { "Карточка книги в Google Книгах: описание, издания и предложения магазинов." }
                out.add(
                    Book(
                        id = "gb-$safeVolId",
                        title = fullTitle,
                        author = author,
                        description = extDesc,
                        coverUrl = cover,
                        source = Source.GOOGLE,
                        sourceKey = volId,
                        language = lang,
                        year = year,
                        subjects = subjects.take(4),
                        readFormat = "",
                        webUrl = web,
                        canRead = false,
                        isExternal = true
                    )
                )
            }
        }
        return out
    }
}

fun cleanText(s: String): String = s
    .replace('\u00A0', ' ')
    .replace("\u200B", "")
    .replace(Regex("\\s+"), " ")
    .trim()
