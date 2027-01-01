package com.ras4ek.books.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("rastek_books_store", Context.MODE_PRIVATE)
    private val filesDir: File = context.filesDir

    private val _library = MutableStateFlow(loadLibrary())
    val library: StateFlow<List<LibraryItem>> = _library.asStateFlow()

    private val _stats = MutableStateFlow(loadStats())
    val stats: StateFlow<UserStats> = _stats.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _lessons = MutableStateFlow(loadLessons())
    val lessons: StateFlow<Map<String, LessonState>> = _lessons.asStateFlow()

    private val _recentSearches = MutableStateFlow(loadRecent())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    init {
        if (!prefs.getBoolean("seeded_builtin", false)) {
            seedBuiltin()
        }
    }

    @Synchronized
    private fun seedBuiltin() {
        val builtinBook = BuiltIn.manifestBook()
        if (_library.value.none { it.book.id == builtinBook.id }) {
            val item = LibraryItem(book = builtinBook, format = "builtin", addedAt = System.currentTimeMillis())
            _library.value = listOf(item) + _library.value
            persistLibrary()
        }
        prefs.edit().putBoolean("seeded_builtin", true).apply()
    }

    // ---------- Library ----------

    private fun loadLibrary(): List<LibraryItem> {
        val raw = prefs.getString("library", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<LibraryItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                libraryItemFromJson(o)?.let { out.add(it) }
            }
            out.distinctBy { it.book.id }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun persistLibrary() {
        val arr = JSONArray()
        for (item in _library.value) arr.put(item.toJson())
        prefs.edit().putString("library", arr.toString()).apply()
    }

    @Synchronized
    fun addOrUpdate(item: LibraryItem) {
        val cur = _library.value.toMutableList()
        val idx = cur.indexOfFirst { it.book.id == item.book.id }
        if (idx >= 0) cur[idx] = item else cur.add(0, item)
        _library.value = cur
        persistLibrary()
    }

    @Synchronized
    fun markOpened(id: String) {
        val cur = _library.value.toMutableList()
        val idx = cur.indexOfFirst { it.book.id == id }
        if (idx < 0) return
        cur[idx] = cur[idx].copy(lastOpenedAt = System.currentTimeMillis())
        _library.value = cur
        persistLibrary()
    }

    @Synchronized
    fun updateProgress(id: String, chapter: Int, block: Int, progress: Float, finished: Boolean? = null) {
        val cur = _library.value.toMutableList()
        val idx = cur.indexOfFirst { it.book.id == id }
        if (idx < 0) return
        val old = cur[idx]
        cur[idx] = old.copy(
            chapter = chapter.coerceAtLeast(0),
            block = block.coerceAtLeast(0),
            progress = progress.coerceIn(0f, 1f),
            finished = finished ?: old.finished
        )
        _library.value = cur
        persistLibrary()
    }

    @Synchronized
    fun markFinished(id: String, chapter: Int, block: Int): Boolean {
        val cur = _library.value.toMutableList()
        val idx = cur.indexOfFirst { it.book.id == id }
        if (idx < 0) return false
        val old = cur[idx]
        cur[idx] = old.copy(chapter = chapter, block = block, progress = 1f, finished = true)
        _library.value = cur
        persistLibrary()
        if (old.finished) return false
        _stats.value = _stats.value.copy(booksFinished = _stats.value.booksFinished + 1)
        awardXp(40)
        return true
    }

    @Synchronized
    fun remove(id: String) {
        val cur = _library.value.toMutableList()
        val idx = cur.indexOfFirst { it.book.id == id }
        if (idx < 0) return
        val item = cur.removeAt(idx)
        val lf = item.localFile
        if (!lf.isNullOrBlank()) {
            try {
                val f = File(filesDir, lf)
                val root = filesDir.canonicalPath
                if (f.canonicalPath.startsWith(root) && f.exists()) f.delete()
            } catch (_: Exception) {
            }
        }
        _library.value = cur
        persistLibrary()
    }

    @Synchronized
    fun addChapterFinished() {
        _stats.value = _stats.value.copy(chaptersFinished = _stats.value.chaptersFinished + 1)
        persistStats()
    }

    // ---------- Stats & XP ----------

    private fun loadStats(): UserStats {
        val raw = prefs.getString("stats", null) ?: return UserStats()
        return try {
            UserStats.fromJson(JSONObject(raw))
        } catch (e: Exception) {
            UserStats()
        }
    }

    private fun persistStats() {
        prefs.edit().putString("stats", _stats.value.toJson().toString()).apply()
    }

    @Synchronized
    fun touchActivity() {
        val today = dayKey(0)
        val s = _stats.value
        if (s.lastActiveDay == today) return
        val newStreak = if (s.lastActiveDay == dayKey(-1)) s.streak + 1 else 1
        _stats.value = s.copy(streak = newStreak, lastActiveDay = today)
        persistStats()
    }

    @Synchronized
    fun awardXp(amount: Int) {
        _stats.value = _stats.value.copy(xp = _stats.value.xp + amount)
        touchActivity()
        persistStats()
    }

    @Synchronized
    fun addReadingSeconds(seconds: Int) {
        if (seconds <= 0) return
        val acc = prefs.getInt("reading_sec_remainder", 0) + seconds
        val minutes = acc / 60
        prefs.edit().putInt("reading_sec_remainder", acc % 60).apply()
        if (minutes > 0) {
            _stats.value = _stats.value.copy(totalMinutes = _stats.value.totalMinutes + minutes)
            persistStats()
        }
    }

    // ---------- Settings ----------

    private fun loadSettings(): AppSettings {
        val raw = prefs.getString("settings", null) ?: return AppSettings()
        return try {
            AppSettings.fromJson(JSONObject(raw))
        } catch (e: Exception) {
            AppSettings()
        }
    }

    private fun persistSettings() {
        prefs.edit().putString("settings", _settings.value.toJson().toString()).apply()
    }

    @Synchronized
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        if (next != _settings.value) {
            _settings.value = next
            persistSettings()
        }
    }

    // ---------- Lessons ----------

    private fun loadLessons(): Map<String, LessonState> {
        val raw = prefs.getString("lessons", null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            val out = HashMap<String, LessonState>()
            for (k in o.keys()) {
                val v = o.optJSONObject(k) ?: continue
                out[k] = LessonState.fromJson(v)
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun persistLessons() {
        val o = JSONObject()
        for ((k, v) in _lessons.value) o.put(k, v.toJson())
        prefs.edit().putString("lessons", o.toString()).apply()
    }

    @Synchronized
    fun completeLesson(id: String): Boolean {
        val old = _lessons.value[id] ?: LessonState()
        if (old.completed) return false
        _lessons.value = _lessons.value + (id to old.copy(completed = true))
        persistLessons()
        awardXp(15)
        return true
    }

    @Synchronized
    fun saveLessonNote(id: String, note: String) {
        val old = _lessons.value[id] ?: LessonState()
        if (old.note == note) return
        _lessons.value = _lessons.value + (id to old.copy(note = note))
        persistLessons()
    }

    // ---------- Recent searches ----------

    private fun loadRecent(): List<String> {
        val raw = prefs.getString("recent_searches", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "")
                if (s.isNotBlank()) out.add(s)
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isBlank()) return
        val next = (listOf(q) + _recentSearches.value.filter { !it.equals(q, ignoreCase = true) }).take(8)
        _recentSearches.value = next
        prefs.edit().putString("recent_searches", JSONArray(next).toString()).apply()
    }

    @Synchronized
    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        prefs.edit().remove("recent_searches").apply()
    }

    companion object {
        fun dayKey(offsetDays: Int = 0): String {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, offsetDays)
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        }

        fun prettyDate(ts: Long): String = SimpleDateFormat("d MMM", Locale("ru")).format(Date(ts))
    }
}
