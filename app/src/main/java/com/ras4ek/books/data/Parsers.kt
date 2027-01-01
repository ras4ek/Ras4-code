package com.ras4ek.books.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.select.Elements
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class Chapter(val title: String, val text: String)

data class ParsedBook(val title: String, val author: String, val chapters: List<Chapter>)

private fun cleanInline(s: String): String = s
    .replace('\u00A0', ' ')
    .replace('\u200B', ' ')
    .replace("\u00AD", "")
    .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
    .replace(Regex(" *\\n *"), "\n")
    .trim()

private fun localTag(e: Element): String = e.tagName().substringAfter(':').lowercase()

private fun byTag(root: Element, tag: String): List<Element> =
    root.allElements.filter { localTag(it) == tag.lowercase() }

private fun firstByTag(root: Element, tag: String): Element? = byTag(root, tag).firstOrNull()

private fun collectBlocks(el: Element, out: MutableList<String>) {
    for (child in el.children()) {
        val tag = localTag(child)
        when (tag) {
            "script", "style", "head", "svg", "noscript", "template" -> Unit
            "h1", "h2", "h3", "h4", "h5", "h6", "p", "blockquote", "pre", "li", "dt", "dd", "figcaption" -> {
                val t = cleanInline(child.text())
                if (t.isNotEmpty()) out.add(t)
            }
            "hr", "br", "img", "image" -> Unit
            else -> {
                if (child.children().isEmpty()) {
                    val t = cleanInline(child.text())
                    if (t.isNotEmpty()) out.add(t)
                } else {
                    collectBlocks(child, out)
                }
            }
        }
    }
}

private val GUT_START = Regex("\\*{3}\\s*START OF (THE|THIS) PROJECT GUTENBERG[^\\n]*", RegexOption.IGNORE_CASE)
private val GUT_END = Regex("\\*{3}\\s*END OF (THE|THIS) PROJECT GUTENBERG[^\\n]*", RegexOption.IGNORE_CASE)

private fun stripGutenbergHeaderFooter(text: String): Pair<String, Boolean> {
    var t = text
    var ended = false
    GUT_START.find(t)?.let { m -> t = t.substring(m.range.last + 1) }
    GUT_END.find(t)?.let { m ->
        t = t.substring(0, m.range.first)
        ended = true
    }
    return t.trim() to ended
}

private fun looksLikeGutenbergBoilerplate(text: String): Boolean {
    if (text.length > 900) return false
    val low = text.lowercase()
    return (low.contains("project gutenberg") && (low.contains("license") || low.contains("www.gutenberg.org") || low.contains("foundation"))) ||
        low.startsWith("produced by") || low.startsWith("transcriber")
}

fun splitLongChapters(chapters: List<Chapter>, maxLen: Int = 42000, target: Int = 12000): List<Chapter> {
    val out = ArrayList<Chapter>()
    for (ch in chapters) {
        if (ch.text.length <= maxLen) {
            out.add(ch)
            continue
        }
        val paras = ch.text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        var part = 1
        val sb = StringBuilder()
        val firstTitle = ch.title
        fun flushPart() {
            if (sb.isBlank()) return
            val pTitle = if (part == 1) firstTitle else "$firstTitle · часть $part"
            var body = sb.toString().trim()
            if (part > 1) body = "$pTitle\n\n$body"
            out.add(Chapter(pTitle, body))
            sb.setLength(0)
            part++
        }
        var cur = 0
        for (p in paras) {
            if (cur >= target && cur + p.length > target) flushPart()
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(p)
            cur = sb.length
        }
        flushPart()
    }
    return out
}

object EpubParser {
    fun parse(file: File, fallbackTitle: String = "Книга", fallbackAuthor: String = "Неизвестный автор"): ParsedBook {
        ZipFile(file).use { zip ->
            val entries = HashMap<String, ZipEntry>()
            val all = zip.entries()
            while (all.hasMoreElements()) {
                val e = all.nextElement()
                val norm = normalizeZipPath(e.name)
                if (!e.isDirectory) entries[norm] = e
            }
            fun read(path: String): ByteArray? {
                val e = entries[path] ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value ?: return null
                return zip.getInputStream(e).use { it.readBytes() }
            }

            val containerBytes = read("META-INF/container.xml")
                ?: throw IllegalStateException("Файл не похож на EPUB: нет container.xml")
            val containerDoc = Jsoup.parse(String(containerBytes, Charsets.UTF_8), "", Parser.xmlParser())
            val rootfile = firstByTag(containerDoc, "rootfile")
                ?: containerDoc.select("[full-path]").firstOrNull()
                ?: throw IllegalStateException("Не удалось найти OPF-файл внутри EPUB")
            val opfPath = normalizeZipPath(rootfile.attr("full-path"))
            val opfBytes = read(opfPath) ?: throw IllegalStateException("OPF-файл не найден внутри EPUB")
            val opfText = decodeXmlBytes(opfBytes)
            val opf = Jsoup.parse(opfText, "", Parser.xmlParser())
            val baseDir = opfPath.substringBeforeLast('/', "")

            val title = cleanInline(firstByTag(opf, "title")?.text().orEmpty()).ifBlank { fallbackTitle }
            val creators = byTag(opf, "creator").map { cleanInline(it.text()) }.filter { it.isNotBlank() }.distinct()
            val author = creators.joinToString(", ").ifBlank { fallbackAuthor }

            val manifest = HashMap<String, Triple<String, String, String>>() // id -> href, mediaType, properties
            val manifestEl = firstByTag(opf, "manifest") ?: opf
            for (item in byTag(manifestEl, "item")) {
                val id = item.attr("id")
                val href = item.attr("href")
                if (id.isNotBlank() && href.isNotBlank()) {
                    manifest[id] = Triple(href, item.attr("media-type"), item.attr("properties"))
                }
            }
            val spineEl = firstByTag(opf, "spine")
            val spineIds = ArrayList<String>()
            if (spineEl != null) {
                for (ref in byTag(spineEl, "itemref")) {
                    if (ref.attr("linear").equals("no", ignoreCase = true)) continue
                    val idref = ref.attr("idref")
                    if (idref.isNotBlank()) spineIds.add(idref)
                }
            }
            if (spineIds.isEmpty()) {
                for ((id, v) in manifest) {
                    if (v.second.contains("html", ignoreCase = true)) spineIds.add(id)
                }
            }

            val chapters = ArrayList<Chapter>()
            var ended = false
            for (idref in spineIds) {
                if (ended) break
                val info = manifest[idref] ?: continue
                val href = info.first
                val media = info.second
                val props = info.third
                if (props.contains("nav", ignoreCase = true)) continue
                if (media.isNotBlank() && !media.contains("html", ignoreCase = true) && !media.contains("xml", ignoreCase = true)) continue
                val path = resolveZipPath(baseDir, href)
                val bytes = read(path) ?: continue
                val doc: Document = try {
                    Jsoup.parse(ByteArrayInputStream(bytes), null, "")
                } catch (e: Exception) {
                    continue
                }
                doc.select("script, style, nav, svg").remove()
                val body = doc.body() ?: continue
                val blocks = ArrayList<String>()
                collectBlocks(body, blocks)
                if (blocks.isEmpty()) {
                    val t = cleanInline(body.text())
                    if (t.isNotEmpty()) blocks.add(t)
                }
                var text = blocks.joinToString("\n\n").trim()
                if (text.isEmpty()) continue
                val (stripped, wasEnd) = stripGutenbergHeaderFooter(text)
                text = stripped.replace(Regex("\\n{3,}"), "\n\n").trim()
                if (wasEnd) ended = true
                if (text.length < 25) continue
                if (looksLikeGutenbergBoilerplate(text)) continue
                val firstLine = text.lineSequence().firstOrNull()?.trim().orEmpty()
                val chTitle = if (firstLine.isNotBlank() && firstLine.length <= 110 && !firstLine.endsWith(".")) firstLine else "Глава ${chapters.size + 1}"
                chapters.add(Chapter(chTitle, text))
            }

            val finalChapters = splitLongChapters(chapters)
            if (finalChapters.isEmpty()) throw IllegalStateException("В этом EPUB не найден текстовый слой книги")
            return ParsedBook(title, author, finalChapters)
        }
    }

    private fun normalizeZipPath(raw: String): String {
        val s = raw.replace('\\', '/').trimStart('/')
        val decoded = smartDecode(s)
        return resolvePath("", decoded)
    }

    private fun resolveZipPath(baseDir: String, href: String): String {
        val clean = href.substringBefore('#').substringBefore('?')
        val decoded = smartDecode(clean)
        return if (decoded.startsWith("/")) resolvePath("", decoded) else resolvePath(baseDir, decoded)
    }

    private fun resolvePath(base: String, relative: String): String {
        val raw = if (base.isBlank()) relative else "$base/$relative"
        val parts = ArrayList<String>()
        for (p in raw.split('/')) {
            when (p) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(p)
            }
        }
        return parts.joinToString("/")
    }

    private fun smartDecode(s: String): String {
        if (!s.contains('%')) return s
        return try {
            // Decode percent-escapes without turning '+' into a space.
            val b = StringBuilder()
            var i = 0
            val bytes = java.io.ByteArrayOutputStream()
            while (i < s.length) {
                val c = s[i]
                if (c == '%' && i + 2 < s.length) {
                    val hex = s.substring(i + 1, i + 3)
                    val v = hex.toIntOrNull(16)
                    if (v != null) {
                        bytes.write(v)
                        i += 3
                        continue
                    }
                }
                if (bytes.size() > 0) {
                    b.append(String(bytes.toByteArray(), Charsets.UTF_8))
                    bytes.reset()
                }
                b.append(c)
                i++
            }
            if (bytes.size() > 0) b.append(String(bytes.toByteArray(), Charsets.UTF_8))
            b.toString()
        } catch (e: Exception) {
            s
        }
    }

    private fun decodeXmlBytes(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val enc = Regex("encoding=[\"']([^\"']+)[\"']").find(head)?.groupValues?.get(1)
        val cs = try {
            if (enc != null) Charset.forName(enc) else Charsets.UTF_8
        } catch (e: Exception) {
            Charsets.UTF_8
        }
        return String(bytes, cs).removePrefix("\uFEFF")
    }
}

object Fb2Parser {
    fun parse(file: File, fallbackTitle: String = "Книга", fallbackAuthor: String = "Неизвестный автор"): ParsedBook {
        val bytes = file.readBytes()
        val head = String(bytes, 0, minOf(bytes.size, 400), Charsets.ISO_8859_1)
        val enc = Regex("encoding=[\"']([^\"']+)[\"']").find(head)?.groupValues?.get(1)
        val cs = try {
            if (enc != null) Charset.forName(enc) else Charsets.UTF_8
        } catch (e: Exception) {
            Charsets.UTF_8
        }
        val xml = String(bytes, cs).removePrefix("\uFEFF")
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val titleInfo = firstByTag(doc, "title-info") ?: doc
        val title = cleanInline(firstByTag(titleInfo, "book-title")?.text().orEmpty()).ifBlank { fallbackTitle }
        val authors = ArrayList<String>()
        for (a in byTag(titleInfo, "author")) {
            val first = cleanInline(firstByTag(a, "first-name")?.text().orEmpty())
            val middle = cleanInline(firstByTag(a, "middle-name")?.text().orEmpty())
            val last = cleanInline(firstByTag(a, "last-name")?.text().orEmpty())
            val nick = cleanInline(firstByTag(a, "nickname")?.text().orEmpty())
            val name = listOf(first, middle, last).filter { it.isNotBlank() }.joinToString(" ").trim().ifBlank { nick }
            if (name.isNotBlank()) authors.add(name)
        }
        val author = authors.distinct().joinToString(", ").ifBlank { fallbackAuthor }

        val chapters = ArrayList<Chapter>()
        val bodies = byTag(doc, "body").filter {
            val n = it.attr("name").lowercase()
            n != "notes" && n != "comments"
        }
        for (body in bodies) {
            val topSections = body.children().filter { localTag(it) == "section" }
            if (topSections.isEmpty()) {
                val blocks = extractFb2Blocks(body)
                if (blocks.isNotEmpty()) {
                    chapters.add(Chapter("Глава ${chapters.size + 1}", blocks.joinToString("\n\n")))
                }
            } else {
                for (sec in topSections) addSection(sec, chapters)
            }
        }
        if (chapters.isEmpty()) {
            val blocks = byTag(doc, "p").map { cleanInline(it.text()) }.filter { it.isNotBlank() }
            if (blocks.isNotEmpty()) chapters.add(Chapter(title, blocks.joinToString("\n\n")))
        }
        if (chapters.isEmpty()) throw IllegalStateException("В FB2 не найден текст")
        return ParsedBook(title, author, splitLongChapters(chapters))
    }

    private fun addSection(sec: Element, out: MutableList<Chapter>) {
        val titleEls = sec.children().filter { localTag(it) == "title" }
        val secTitle = titleEls.joinToString(" ") { cleanInline(it.text()) }.trim()
        val blocks = extractFb2Blocks(sec, skipTitle = true)
        if (blocks.isNotEmpty()) {
            val chTitle = secTitle.ifBlank { "Глава ${out.size + 1}" }
            val parts = ArrayList<String>()
            if (secTitle.isNotBlank()) parts.add(secTitle)
            parts.addAll(blocks)
            out.add(Chapter(chTitle, parts.joinToString("\n\n")))
        }
        for (child in sec.children()) {
            if (localTag(child) == "section") addSection(child, out)
        }
    }

    private fun extractFb2Blocks(container: Element, skipTitle: Boolean = false): List<String> {
        val out = ArrayList<String>()
        for (child in container.children()) {
            val tag = localTag(child)
            when (tag) {
                "section" -> Unit
                "title" -> if (!skipTitle) {
                    val t = cleanInline(child.text())
                    if (t.isNotEmpty()) out.add(t)
                }
                "p", "subtitle", "v", "text-author" -> {
                    val t = cleanInline(child.text())
                    if (t.isNotEmpty()) out.add(t)
                }
                "poem", "stanza", "epigraph", "cite", "annotation" -> {
                    for (v in child.allElements) {
                        when (localTag(v)) {
                            "p", "v", "subtitle", "text-author" -> {
                                val t = cleanInline(v.text())
                                if (t.isNotEmpty() && !out.contains(t)) out.add(t)
                            }
                        }
                    }
                }
                "table" -> {
                    for (tr in byTag(child, "tr")) {
                        val cells = tr.children().filter { localTag(it) == "td" || localTag(it) == "th" }
                            .map { cleanInline(it.text()) }.filter { it.isNotEmpty() }
                        if (cells.isNotEmpty()) out.add(cells.joinToString(" | "))
                    }
                }
                "image", "binary", "empty-line" -> Unit
                else -> {
                    if (child.children().isEmpty()) {
                        val t = cleanInline(child.text())
                        if (t.isNotEmpty()) out.add(t)
                    }
                }
            }
        }
        return out
    }
}

object TxtParser {
    private val KEYWORD_HEADING = Regex(
        "^(?i)(глава|часть|книга|том|отдел|chapter|part|book)\\s+(?:[ivxlcdm]+|\\d+|[а-яё]+(?:ая|яя|ья|ой|ый|ий|ое|ее|ье)|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?:[\\s.:—\\-].*)?$"
    )
    private val SIMPLE_HEADING = Regex(
        "^(?i)(пролог|эпилог|prologue|epilogue|предисловие|введение|заключение|послесловие|от автора|благодарности|примечания)$"
    )
    private val ROMAN_HEADING = Regex("^[IVXLCDM]{1,7}[.)]?$")
    private val PAGE_NUMBER = Regex("^\\d{1,4}$")

    private fun isHeading(p: String): Boolean =
        p.length <= 110 && (KEYWORD_HEADING.matches(p) || SIMPLE_HEADING.matches(p) || ROMAN_HEADING.matches(p))

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: Exception) {
            null
        }
        if (utf8 != null) return utf8.replace("\uFEFF", "")
        return try {
            String(bytes, Charset.forName("windows-1251"))
        } catch (e: Exception) {
            String(bytes, Charsets.UTF_8)
        }
    }

    fun parse(file: File, fallbackTitle: String = "Книга", fallbackAuthor: String = "Неизвестный автор"): ParsedBook {
        return parseText(decode(file.readBytes()), fallbackTitle, fallbackAuthor)
    }

    fun parseText(raw: String, title: String, author: String): ParsedBook {
        var text = raw.replace("\r\n", "\n").replace('\r', '\n')
            .replace("\uFEFF", "").replace("\u200B", "").replace('\u00A0', ' ')
        GUT_START.find(text)?.let { m -> text = text.substring(m.range.last + 1) }
        GUT_END.find(text)?.let { m -> text = text.substring(0, m.range.first) }
        text = text.trim()
        if (text.isEmpty()) throw IllegalStateException("Текстовый файл пуст")

        var chunks = text.split(Regex("\\n[ \\t]*\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (chunks.size < 2) {
            chunks = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        }
        val paragraphs = chunks.mapNotNull { chunk ->
            val joined = cleanInline(chunk).replace(Regex("\\s*\\n\\s*"), " ").replace(Regex("\\s+"), " ").trim()
            if (joined.isBlank() || PAGE_NUMBER.matches(joined)) null else joined
        }
        if (paragraphs.isEmpty()) throw IllegalStateException("В тексте не найдено содержимое")

        val out = ArrayList<Chapter>()
        var curTitle: String? = null
        val curParas = ArrayList<String>()
        var hasBody = false

        fun flush() {
            if (hasBody && curParas.isNotEmpty()) {
                val chTitle = curTitle?.takeIf { it.isNotBlank() }
                    ?: if (out.isEmpty()) title else "Глава ${out.size + 1}"
                val body = curParas.joinToString("\n\n")
                if (looksLikeGutenbergBoilerplate(body).not()) {
                    out.add(Chapter(chTitle, body))
                }
            }
            curTitle = null
            curParas.clear()
            hasBody = false
        }

        for (p in paragraphs) {
            if (isHeading(p)) {
                if (hasBody) flush()
                if (curTitle == null) curTitle = p
                curParas.add(p)
            } else {
                curParas.add(p)
                hasBody = true
            }
        }
        flush()

        if (out.isEmpty()) {
            val body = paragraphs.joinToString("\n\n")
            out.add(Chapter(title, body))
        }
        val finalChapters = splitLongChapters(out)
        if (finalChapters.isEmpty()) throw IllegalStateException("Не удалось разобрать текст книги")
        return ParsedBook(title, author, finalChapters)
    }

    fun parseHtml(bytes: ByteArray, fallbackTitle: String, fallbackAuthor: String): ParsedBook {
        val doc = Jsoup.parse(ByteArrayInputStream(bytes), null, "")
        doc.select("script, style, nav, svg, head").remove()
        val body = doc.body() ?: doc
        val blocks = ArrayList<String>()
        collectBlocks(body, blocks)
        val text = blocks.joinToString("\n\n")
        val htmlTitle = cleanInline(doc.title()).ifBlank { fallbackTitle }
        return parseText(text, htmlTitle, fallbackAuthor)
    }
}

fun normalizeLanguage(raw: String): String {
    val s = raw.trim().lowercase()
    if (s.isBlank()) return ""
    val first = s.split(",", ";", " ", "/").firstOrNull { it.isNotBlank() }?.trim() ?: s
    return when (first) {
        "ru", "rus", "russian", "русский", "ru-ru" -> "Русский"
        "en", "eng", "english", "английский", "en-us", "en-gb" -> "Английский"
        "fr", "fre", "fra", "french", "французский" -> "Французский"
        "de", "ger", "deu", "german", "немецкий" -> "Немецкий"
        "es", "spa", "spanish", "испанский" -> "Испанский"
        "it", "ita", "italian", "итальянский" -> "Итальянский"
        "pt", "por", "portuguese", "португальский" -> "Португальский"
        "la", "lat", "latin", "латинский" -> "Латинский"
        "zh", "chi", "zho", "chinese", "китайский" -> "Китайский"
        "ja", "jpn", "japanese", "японский" -> "Японский"
        "pl", "pol", "polish", "польский" -> "Польский"
        "uk", "ukr", "ukrainian", "украинский" -> "Украинский"
        "nl", "dut", "nld", "dutch", "нидерландский" -> "Нидерландский"
        "sv", "swe", "swedish", "шведский" -> "Шведский"
        "cs", "cze", "ces", "czech", "чешский" -> "Чешский"
        "ar", "ara", "arabic", "арабский" -> "Арабский"
        else -> raw.trim().replaceFirstChar { it.uppercase() }
    }
}

fun prettyAuthor(raw: String): String {
    val s = raw.trim()
    if (s.isBlank()) return ""
    if (s.contains(",") && s.count { it == ',' } == 1) {
        val (last, first) = s.split(",", limit = 2).map { it.trim() }
        if (last.isNotBlank() && first.isNotBlank() && last.length < 40 && first.length < 40) {
            return "$first $last"
        }
    }
    return s
}

@Suppress("unused")
private fun safeUri(raw: String): String? = try {
    URI(raw).toString()
} catch (e: Exception) {
    null
}
