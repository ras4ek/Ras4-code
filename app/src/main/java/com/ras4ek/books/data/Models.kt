package com.ras4ek.books.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

enum class Source(val label: String) {
    GUTENDEX("Project Gutenberg"),
    ARCHIVE("Internet Archive"),
    WIKISOURCE("Викитека"),
    GOOGLE("Google Книги"),
    OPENLIBRARY("Open Library"),
    LOCAL("Мой файл"),
    BUILTIN("Rastek Books")
}

data class Book(
    val id: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val coverUrl: String? = null,
    val source: Source = Source.GOOGLE,
    val sourceKey: String = "",
    val language: String = "",
    val year: String = "",
    val subjects: List<String> = emptyList(),
    val readUrl: String? = null,
    val readFormat: String = "",
    val webUrl: String? = null,
    val canRead: Boolean = false,
    val isExternal: Boolean = false
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("title", title)
        o.put("author", author)
        o.put("description", description)
        if (coverUrl != null) o.put("coverUrl", coverUrl)
        o.put("source", source.name)
        o.put("sourceKey", sourceKey)
        o.put("language", language)
        o.put("year", year)
        o.put("subjects", JSONArray(subjects))
        if (readUrl != null) o.put("readUrl", readUrl)
        o.put("readFormat", readFormat)
        if (webUrl != null) o.put("webUrl", webUrl)
        o.put("canRead", canRead)
        o.put("isExternal", isExternal)
        return o
    }

    val hasListen: Boolean
        get() = canRead && (readFormat != "pdf") && source != Source.LOCAL || (source == Source.LOCAL && readFormat != "pdf" && canRead)
}

fun bookFromJson(o: JSONObject): Book {
    val subs = mutableListOf<String>()
    val arr = o.optJSONArray("subjects")
    if (arr != null) {
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "")
            if (s.isNotBlank()) subs.add(s)
        }
    }
    val source = runCatching { Source.valueOf(o.optString("source", Source.GOOGLE.name)) }.getOrDefault(Source.GOOGLE)
    return Book(
        id = o.optString("id", ""),
        title = o.optString("title", "Без названия"),
        author = o.optString("author", ""),
        description = o.optString("description", ""),
        coverUrl = o.optString("coverUrl", "").takeIf { it.isNotBlank() },
        source = source,
        sourceKey = o.optString("sourceKey", ""),
        language = o.optString("language", ""),
        year = o.optString("year", ""),
        subjects = subs,
        readUrl = o.optString("readUrl", "").takeIf { it.isNotBlank() },
        readFormat = o.optString("readFormat", ""),
        webUrl = o.optString("webUrl", "").takeIf { it.isNotBlank() },
        canRead = o.optBoolean("canRead", false),
        isExternal = o.optBoolean("isExternal", false)
    )
}

data class LibraryItem(
    val book: Book,
    val localFile: String? = null,
    val format: String = "",
    val addedAt: Long = 0L,
    val lastOpenedAt: Long = 0L,
    val chapter: Int = 0,
    val block: Int = 0,
    val progress: Float = 0f,
    val finished: Boolean = false
) {
    val downloaded: Boolean get() = !localFile.isNullOrBlank()
    val started: Boolean get() = chapter > 0 || block > 0 || progress > 0.01f || lastOpenedAt > 0L

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("book", book.toJson())
        if (localFile != null) o.put("localFile", localFile)
        o.put("format", format)
        o.put("addedAt", addedAt)
        o.put("lastOpenedAt", lastOpenedAt)
        o.put("chapter", chapter)
        o.put("block", block)
        o.put("progress", progress.toDouble())
        o.put("finished", finished)
        return o
    }
}

fun libraryItemFromJson(o: JSONObject): LibraryItem? {
    val b = o.optJSONObject("book") ?: return null
    val book = bookFromJson(b)
    if (book.id.isBlank()) return null
    return LibraryItem(
        book = book,
        localFile = o.optString("localFile", "").takeIf { it.isNotBlank() },
        format = o.optString("format", ""),
        addedAt = o.optLong("addedAt", 0L),
        lastOpenedAt = o.optLong("lastOpenedAt", 0L),
        chapter = o.optInt("chapter", 0),
        block = o.optInt("block", 0),
        progress = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
        finished = o.optBoolean("finished", false)
    )
}

data class AppSettings(
    val fontSize: Float = 19f,
    val lineHeight: Float = 1.55f,
    val readerTheme: String = "night",
    val readerFont: String = "serif",
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val voiceName: String = "",
    val autoNext: Boolean = true,
    val onboardingDone: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("fontSize", fontSize.toDouble())
        .put("lineHeight", lineHeight.toDouble())
        .put("readerTheme", readerTheme)
        .put("readerFont", readerFont)
        .put("ttsSpeed", ttsSpeed.toDouble())
        .put("ttsPitch", ttsPitch.toDouble())
        .put("voiceName", voiceName)
        .put("autoNext", autoNext)
        .put("onboardingDone", onboardingDone)

    companion object {
        fun fromJson(o: JSONObject) = AppSettings(
            fontSize = o.optDouble("fontSize", 19.0).toFloat().coerceIn(14f, 30f),
            lineHeight = o.optDouble("lineHeight", 1.55).toFloat().coerceIn(1.25f, 2.1f),
            readerTheme = o.optString("readerTheme", "night").takeIf { it in setOf("night", "graphite", "sepia", "paper") } ?: "night",
            readerFont = o.optString("readerFont", "serif").takeIf { it in setOf("serif", "sans") } ?: "serif",
            ttsSpeed = o.optDouble("ttsSpeed", 1.0).toFloat().coerceIn(0.5f, 2.2f),
            ttsPitch = o.optDouble("ttsPitch", 1.0).toFloat().coerceIn(0.6f, 1.4f),
            voiceName = o.optString("voiceName", ""),
            autoNext = o.optBoolean("autoNext", true),
            onboardingDone = o.optBoolean("onboardingDone", false)
        )
    }
}

data class UserStats(
    val xp: Int = 0,
    val streak: Int = 0,
    val lastActiveDay: String = "",
    val totalMinutes: Int = 0,
    val chaptersFinished: Int = 0,
    val booksFinished: Int = 0
) {
    fun toJson(): JSONObject = JSONObject()
        .put("xp", xp)
        .put("streak", streak)
        .put("lastActiveDay", lastActiveDay)
        .put("totalMinutes", totalMinutes)
        .put("chaptersFinished", chaptersFinished)
        .put("booksFinished", booksFinished)

    companion object {
        fun fromJson(o: JSONObject) = UserStats(
            xp = o.optInt("xp", 0),
            streak = o.optInt("streak", 0),
            lastActiveDay = o.optString("lastActiveDay", ""),
            totalMinutes = o.optInt("totalMinutes", 0),
            chaptersFinished = o.optInt("chaptersFinished", 0),
            booksFinished = o.optInt("booksFinished", 0)
        )
    }
}

data class LessonState(
    val completed: Boolean = false,
    val note: String = ""
) {
    fun toJson(): JSONObject = JSONObject().put("completed", completed).put("note", note)
    companion object {
        fun fromJson(o: JSONObject) = LessonState(o.optBoolean("completed", false), o.optString("note", ""))
    }
}

data class GeniusLevel(val index: Int, val name: String, val minXp: Int, val nextXp: Int?, val motto: String)

val GENIUS_LEVELS = listOf(
    GeniusLevel(0, "Новичок", 0, 40, "Каждый мастер когда-то был новичком"),
    GeniusLevel(1, "Ученик", 40, 120, "Привычки формируются здесь"),
    GeniusLevel(2, "Мыслитель", 120, 240, "Ты уже видишь связи между идеями"),
    GeniusLevel(3, "Эрудит", 240, 400, "Широкий взгляд и ясные аргументы"),
    GeniusLevel(4, "Мастер", 400, 600, "Сложное становится простым"),
    GeniusLevel(5, "Гений", 600, null, "Ты мыслишь, учишься и создаёшь")
)

fun levelForXp(xp: Int): GeniusLevel {
    var result = GENIUS_LEVELS.first()
    for (lvl in GENIUS_LEVELS) if (xp >= lvl.minXp) result = lvl
    return result
}

fun levelProgress(xp: Int): Float {
    val lvl = levelForXp(xp)
    val next = lvl.nextXp ?: return 1f
    val span = (next - lvl.minXp).coerceAtLeast(1)
    return ((xp - lvl.minXp).toFloat() / span).coerceIn(0f, 1f)
}

fun xpToNextLevel(xp: Int): Int {
    val next = levelForXp(xp).nextXp ?: return 0
    return max(0, next - xp)
}
