package com.ras4ek.books.tts

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.ras4ek.books.RastekApp
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.Chapter
import com.ras4ek.books.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TtsStatus { IDLE, LOADING, PLAYING, PAUSED, COMPLETED, ERROR }

data class TtsVoice(
    val name: String,
    val label: String,
    val locale: String,
    val isNetwork: Boolean = false,
    val isLocal: Boolean = false,
    val quality: Int = 0
)

data class TtsState(
    val status: TtsStatus = TtsStatus.IDLE,
    val bookId: String = "",
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val coverUrl: String? = null,
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val chapterTitle: String = "",
    val chapterProgress: Float = 0f,
    val ready: Boolean = false,
    val voices: List<TtsVoice> = emptyList(),
    val selectedVoice: String = "",
    val warning: String? = null,
    val error: String? = null,
    val timerEndsAt: Long = 0L,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val autoNext: Boolean = true,
    val coverHue: Int = 0
) {
    val isActive: Boolean
        get() = status == TtsStatus.LOADING || status == TtsStatus.PLAYING || status == TtsStatus.PAUSED
    val isPlaying: Boolean get() = status == TtsStatus.PLAYING || status == TtsStatus.LOADING
}

object TtsActions {
    const val ACTION_START = "com.ras4ek.books.tts.START"
    const val ACTION_PAUSE = "com.ras4ek.books.tts.PAUSE"
    const val ACTION_RESUME = "com.ras4ek.books.tts.RESUME"
    const val ACTION_TOGGLE = "com.ras4ek.books.tts.TOGGLE"
    const val ACTION_STOP = "com.ras4ek.books.tts.STOP"
    const val ACTION_NEXT = "com.ras4ek.books.tts.NEXT"
    const val ACTION_PREV = "com.ras4ek.books.tts.PREV"
    const val ACTION_JUMP = "com.ras4ek.books.tts.JUMP"
    const val ACTION_CONFIG = "com.ras4ek.books.tts.CONFIG"
    const val ACTION_TIMER = "com.ras4ek.books.tts.TIMER"

    const val EXTRA_INDEX = "index"
    const val EXTRA_SPEED = "speed"
    const val EXTRA_PITCH = "pitch"
    const val EXTRA_VOICE = "voice"
    const val EXTRA_AUTO_NEXT = "autoNext"
    const val EXTRA_MINUTES = "minutes"
    const val EXTRA_TOKEN = "token"
}

object TtsController {
    private var appContext: Context? = null
    private var store: Store? = null

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    // Queue data (valid only while state.isActive). Accessed on the main thread.
    var queueBook: Book? = null
        private set
    var queueChapters: List<Chapter> = emptyList()
        private set

    // Pending start request for the service (survives until service consumes it).
    var pendingChapter: Int = 0
        internal set

    // Incremented on every new start(); lets the service ignore stale intents.
    var sessionToken: Int = 0
        private set

    fun init(app: Application, store: Store) {
        appContext = app.applicationContext
        this.store = store
        val s = store.settings.value
        _state.value = _state.value.copy(
            speed = s.ttsSpeed,
            pitch = s.ttsPitch,
            selectedVoice = s.voiceName,
            autoNext = s.autoNext
        )
    }

    private fun send(action: String, build: (Intent.() -> Unit)? = null) {
        val ctx = appContext ?: return
        val intent = Intent(ctx, TtsService::class.java).setAction(action)
        build?.invoke(intent)
        try {
            ContextCompat.startForegroundService(ctx, intent)
        } catch (_: Exception) {
            // Background start restriction: ignore silently if the service cannot start.
        }
    }

    // ---------- Public API from UI ----------

    fun start(book: Book, chapters: List<Chapter>, chapterIndex: Int = 0) {
        if (chapters.isEmpty()) return
        val s = store?.settings?.value
        sessionToken++
        queueBook = book
        queueChapters = chapters
        val idx = chapterIndex.coerceIn(0, chapters.lastIndex)
        pendingChapter = idx
        _state.value = TtsState(
            status = TtsStatus.LOADING,
            bookId = book.id,
            bookTitle = book.title,
            bookAuthor = book.author,
            coverUrl = book.coverUrl,
            chapterIndex = idx,
            totalChapters = chapters.size,
            chapterTitle = chapters.getOrNull(idx)?.title.orEmpty(),
            chapterProgress = 0f,
            ready = false,
            voices = _state.value.voices,
            selectedVoice = s?.voiceName ?: _state.value.selectedVoice,
            warning = _state.value.warning,
            error = null,
            timerEndsAt = 0L,
            speed = s?.ttsSpeed ?: _state.value.speed,
            pitch = s?.ttsPitch ?: _state.value.pitch,
            autoNext = s?.autoNext ?: _state.value.autoNext,
            coverHue = book.title.hashCode()
        )
        send(TtsActions.ACTION_START)
    }

    fun pause() {
        if (_state.value.isActive) send(TtsActions.ACTION_PAUSE)
    }

    fun resume() {
        if (_state.value.status == TtsStatus.PAUSED || _state.value.status == TtsStatus.LOADING)
            send(TtsActions.ACTION_RESUME)
    }

    fun toggle() {
        val st = _state.value.status
        when (st) {
            TtsStatus.PLAYING, TtsStatus.LOADING -> pause()
            TtsStatus.PAUSED -> resume()
            else -> Unit
        }
    }

    fun stop() {
        val token = sessionToken
        clearQueue()
        send(TtsActions.ACTION_STOP) { putExtra(TtsActions.EXTRA_TOKEN, token) }
    }

    fun nextChapter() {
        if (_state.value.isActive) send(TtsActions.ACTION_NEXT)
    }

    fun prevChapter() {
        if (_state.value.isActive) send(TtsActions.ACTION_PREV)
    }

    fun jumpToChapter(index: Int) {
        if (!_state.value.isActive) return
        if (index !in queueChapters.indices) return
        send(TtsActions.ACTION_JUMP) { putExtra(TtsActions.EXTRA_INDEX, index) }
    }

    fun applyConfig(speed: Float, pitch: Float, voice: String, autoNext: Boolean) {
        val sp = speed.coerceIn(0.5f, 2.2f)
        val pt = pitch.coerceIn(0.6f, 1.4f)
        store?.updateSettings {
            it.copy(ttsSpeed = sp, ttsPitch = pt, voiceName = voice, autoNext = autoNext)
        }
        if (!_state.value.isActive) {
            _state.value = _state.value.copy(speed = sp, pitch = pt, selectedVoice = voice, autoNext = autoNext)
            return
        }
        val changed = sp != _state.value.speed || pt != _state.value.pitch ||
            voice != _state.value.selectedVoice || autoNext != _state.value.autoNext
        _state.value = _state.value.copy(speed = sp, pitch = pt, selectedVoice = voice, autoNext = autoNext)
        if (changed) {
            send(TtsActions.ACTION_CONFIG) {
                putExtra(TtsActions.EXTRA_SPEED, sp)
                putExtra(TtsActions.EXTRA_PITCH, pt)
                putExtra(TtsActions.EXTRA_VOICE, voice)
                putExtra(TtsActions.EXTRA_AUTO_NEXT, autoNext)
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        if (!_state.value.isActive) return
        send(TtsActions.ACTION_TIMER) { putExtra(TtsActions.EXTRA_MINUTES, minutes) }
    }

    // ---------- Internal API used by the service ----------

    internal fun clearQueue() {
        queueBook = null
        queueChapters = emptyList()
        _state.value = _state.value.copy(
            status = TtsStatus.IDLE,
            ready = false,
            chapterProgress = 0f,
            timerEndsAt = 0L,
            error = null
        )
    }

    internal fun endSession(status: TtsStatus, error: String? = null) {
        queueBook = null
        queueChapters = emptyList()
        _state.value = _state.value.copy(
            status = status,
            ready = status == TtsStatus.COMPLETED,
            chapterProgress = if (status == TtsStatus.COMPLETED) 1f else 0f,
            timerEndsAt = 0L,
            error = error
        )
    }

    internal fun update(transform: (TtsState) -> TtsState) {
        _state.value = transform(_state.value)
    }

    internal fun setStatus(status: TtsStatus) {
        _state.value = _state.value.copy(status = status)
    }
}
