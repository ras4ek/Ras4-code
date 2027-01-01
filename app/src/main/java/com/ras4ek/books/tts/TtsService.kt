package com.ras4ek.books.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ras4ek.books.MainActivity
import com.ras4ek.books.R
import com.ras4ek.books.RastekApp
import com.ras4ek.books.data.Store
import java.util.Locale
import kotlin.math.ceil

class TtsService : Service() {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingStart = false
    private var activeBookId = ""
    private var activeToken = -1
    private var initialized = false

    private var chapterIndex = 0
    private var chunks: List<String> = emptyList()
    private var chunkIndex = 0
    private var paused = false
    private var generation = 0
    private var chosenVoiceName = ""

    private val main = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSessionCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStartId = 0

    private val store: Store?
        get() = (application as? RastekApp)?.store

    // ---------- Lifecycle ----------

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSessionCompat(this, "RastekBooks").also { session ->
            session.setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { handleResume() }
                override fun onPause() { pausePlayback() }
                override fun onStop() { handleStop(-1) }
                override fun onSkipToNext() { playNextChapter() }
                override fun onSkipToPrevious() { playPrevChapter() }
            })
            session.isActive = false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            null -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            TtsActions.ACTION_STOP -> {
                handleStop(intent.getIntExtra(TtsActions.EXTRA_TOKEN, -1))
                return START_NOT_STICKY
            }
        }
        if (TtsController.queueBook == null || TtsController.queueChapters.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // Must enter foreground promptly for every startForegroundService() call.
        startForegroundNow()
        when (intent.action) {
            TtsActions.ACTION_START -> handleStart()
            TtsActions.ACTION_RESUME -> handleResume()
            TtsActions.ACTION_PAUSE -> pausePlayback()
            TtsActions.ACTION_TOGGLE -> {
                if (TtsController.state.value.isPlaying) pausePlayback() else handleResume()
            }
            TtsActions.ACTION_NEXT -> playNextChapter()
            TtsActions.ACTION_PREV -> playPrevChapter()
            TtsActions.ACTION_JUMP -> jumpToChapter(intent.getIntExtra(TtsActions.EXTRA_INDEX, 0))
            TtsActions.ACTION_CONFIG -> handleConfig()
            TtsActions.ACTION_TIMER -> applyTimer(intent.getIntExtra(TtsActions.EXTRA_MINUTES, 0))
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        generation++
        releaseWakeLock()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {
        }
        mediaSession = null
        val st = TtsController.state.value
        if (st.isActive) {
            TtsController.update { it.copy(status = TtsStatus.PAUSED, ready = false) }
        }
        super.onDestroy()
    }

    // ---------- Session control ----------

    private fun handleStart() {
        val book = TtsController.queueBook ?: return
        // A new narration session must not inherit a pending sleep timer from the previous book.
        stopTimerSilently()
        activeBookId = book.id
        activeToken = TtsController.sessionToken
        if (!ttsReady || tts == null) {
            pendingStart = true
            TtsController.update { it.copy(status = TtsStatus.LOADING, ready = false, error = null) }
            initTts()
            updateNotification()
            updateSession()
            return
        }
        TtsController.update { it.copy(ready = true, error = null) }
        beginChapter(TtsController.pendingChapter)
    }

    private fun handleResume() {
        val st = TtsController.state.value
        if (st.bookId.isNotBlank()) activeBookId = st.bookId
        if (!ttsReady || tts == null) {
            pendingStart = true
            TtsController.setStatus(TtsStatus.LOADING)
            initTts()
            updateNotification()
            updateSession()
            return
        }
        if (chunks.isEmpty()) {
            beginChapter(st.chapterIndex)
            return
        }
        paused = false
        generation++
        TtsController.setStatus(TtsStatus.PLAYING)
        applyEngineConfig()
        speakCurrentChunk()
    }

    private fun beginChapter(index: Int) {
        val chapters = TtsController.queueChapters
        val book = TtsController.queueBook
        if (chapters.isEmpty() || book == null) {
            stopForegroundAndSelf()
            return
        }
        val idx = index.coerceIn(0, chapters.lastIndex)
        activeBookId = book.id
        TtsController.pendingChapter = idx
        if (!ttsReady || tts == null) {
            pendingStart = true
            TtsController.update {
                it.copy(
                    status = TtsStatus.LOADING,
                    chapterIndex = idx,
                    chapterTitle = chapters[idx].title,
                    totalChapters = chapters.size
                )
            }
            initTts()
            updateNotification()
            return
        }
        chapterIndex = idx
        paused = false
        val chapter = chapters[idx]
        val split = splitIntoChunks(chapter.text)
        chunks = split
        chunkIndex = 0
        generation++
        if (split.isEmpty()) {
            if (idx + 1 < chapters.size) {
                beginChapter(idx + 1)
            } else {
                endSession(TtsStatus.COMPLETED)
            }
            return
        }
        TtsController.update {
            it.copy(
                status = TtsStatus.PLAYING,
                ready = true,
                chapterIndex = idx,
                chapterTitle = chapter.title,
                totalChapters = chapters.size,
                chapterProgress = 0f,
                error = null
            )
        }
        applyEngineConfig()
        acquireWakeLock()
        startForegroundNow()
        updateNotification()
        updateSession()
        speakCurrentChunk()
    }

    private fun speakCurrentChunk() {
        val engine = tts
        val st = TtsController.state.value
        if (engine == null || !ttsReady) {
            pendingStart = true
            return
        }
        if (chunks.isEmpty()) return
        if (chunkIndex !in chunks.indices) chunkIndex = chunks.lastIndex
        val text = chunks[chunkIndex]
        if (text.isBlank()) return
        try {
            engine.setSpeechRate(st.speed.coerceIn(0.5f, 2.2f))
            engine.setPitch(st.pitch.coerceIn(0.6f, 1.4f))
        } catch (_: Exception) {
        }
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        val utteranceId = "rb|$generation|$chunkIndex"
        val result = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        } catch (e: Exception) {
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            failPlayback("Синтез речи не смог озвучить этот фрагмент. Попробуй выбрать другой голос или движок TTS.")
            return
        }
        acquireWakeLock()
        TtsController.update {
            it.copy(
                status = TtsStatus.PLAYING,
                ready = true,
                error = null,
                chapterProgress = if (chunks.isEmpty()) 0f else chunkIndex.toFloat() / chunks.size
            )
        }
        updateNotification()
        updateSession()
    }

    private fun pausePlayback() {
        val st = TtsController.state.value
        if (!st.isActive) return
        if (!ttsReady) pendingStart = false
        generation++
        paused = true
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        TtsController.setStatus(TtsStatus.PAUSED)
        releaseWakeLock()
        updateNotification()
        updateSession()
    }

    private fun jumpToChapter(index: Int) {
        val chapters = TtsController.queueChapters
        if (chapters.isEmpty()) return
        val st = TtsController.state.value
        if (st.status == TtsStatus.PAUSED && ttsReady) {
            // Jumping while paused keeps the paused state but updates the position.
            chapterIndex = index.coerceIn(0, chapters.lastIndex)
            TtsController.pendingChapter = chapterIndex
            chunks = splitIntoChunks(chapters[chapterIndex].text)
            chunkIndex = 0
            paused = true
            TtsController.update {
                it.copy(
                    status = TtsStatus.PAUSED,
                    chapterIndex = chapterIndex,
                    chapterTitle = chapters[chapterIndex].title,
                    chapterProgress = 0f,
                    error = null
                )
            }
            updateNotification()
            updateSession()
            return
        }
        beginChapter(index.coerceIn(0, chapters.lastIndex))
    }

    private fun playNextChapter() {
        val chapters = TtsController.queueChapters
        if (chapters.isEmpty()) return
        val cur = if (TtsController.state.value.isActive) TtsController.state.value.chapterIndex else chapterIndex
        if (cur + 1 >= chapters.size) {
            // Already on the last chapter: if it finished, complete the session; otherwise restart it.
            if (TtsController.state.value.status == TtsStatus.COMPLETED) return
            beginChapter(cur)
            return
        }
        beginChapter(cur + 1)
    }

    private fun playPrevChapter() {
        val chapters = TtsController.queueChapters
        if (chapters.isEmpty()) return
        val cur = if (TtsController.state.value.isActive) TtsController.state.value.chapterIndex else chapterIndex
        beginChapter((cur - 1).coerceAtLeast(0))
    }

    // ---------- Utterance callbacks ----------

    private fun handleUtteranceStart(utteranceId: String?) {
        val (g, c) = parseUtterance(utteranceId) ?: return
        if (g != generation || c != chunkIndex || chunks.isEmpty()) return
        if (TtsController.state.value.status != TtsStatus.PLAYING) {
            TtsController.setStatus(TtsStatus.PLAYING)
            updateNotification()
            updateSession()
        }
    }

    private fun handleUtteranceDone(utteranceId: String?) {
        val (g, c) = parseUtterance(utteranceId) ?: return
        if (g != generation || chunks.isEmpty()) return
        if (c >= chunks.size) return
        if (c != chunkIndex) return
        val next = c + 1
        if (next < chunks.size) {
            chunkIndex = next
            TtsController.update { it.copy(chapterProgress = next.toFloat() / chunks.size) }
            speakCurrentChunk()
        } else {
            onChapterFinished()
        }
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val (g, _) = parseUtterance(utteranceId) ?: return
        if (g != generation) return
        failPlayback("Ошибка синтеза речи. Проверь голосовые данные TTS или выбери другой голос.")
    }

    private fun parseUtterance(id: String?): Pair<Int, Int>? {
        if (id == null) return null
        val parts = id.split('|')
        if (parts.size != 3 || parts[0] != "rb") return null
        val g = parts[1].toIntOrNull() ?: return null
        val c = parts[2].toIntOrNull() ?: return null
        return g to c
    }

    private fun onChapterFinished() {
        generation++
        val st = TtsController.state.value
        TtsController.update { it.copy(ready = true, chapterProgress = 1f) }
        store?.let {
            it.addChapterFinished()
            it.awardXp(5)
        }
        val chapters = TtsController.queueChapters
        if (st.autoNext && chapterIndex + 1 < chapters.size) {
            beginChapter(chapterIndex + 1)
        } else {
            endSession(TtsStatus.COMPLETED)
        }
    }

    private fun failPlayback(message: String) {
        generation++
        paused = false
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        releaseWakeLock()
        if (TtsController.queueBook?.id == activeBookId) {
            TtsController.endSession(TtsStatus.ERROR, message)
        } else {
            TtsController.update { it.copy(status = TtsStatus.ERROR, error = message) }
        }
        try {
            mediaSession?.isActive = false
        } catch (_: Exception) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun endSession(status: TtsStatus) {
        generation++
        paused = false
        chunks = emptyList()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        releaseWakeLock()
        main.removeCallbacks(timerRunnable)
        if (TtsController.sessionToken == activeToken && TtsController.queueBook?.id == activeBookId) {
            TtsController.endSession(status)
        }
        activeToken = -1
        try {
            mediaSession?.isActive = false
        } catch (_: Exception) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleStop(token: Int) {
        // A stop request for an older session must not interrupt a newer playback session.
        if (token >= 0 && activeToken >= 0 && token != activeToken) return
        stopTimerSilently()
        generation++
        paused = false
        pendingStart = false
        chunks = emptyList()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        releaseWakeLock()
        val st = TtsController.state.value
        if (st.isActive && TtsController.sessionToken == activeToken && TtsController.queueBook?.id == activeBookId) {
            TtsController.endSession(TtsStatus.IDLE)
        }
        activeToken = -1
        try {
            mediaSession?.isActive = false
        } catch (_: Exception) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopForegroundAndSelf() {
        releaseWakeLock()
        try {
            mediaSession?.isActive = false
        } catch (_: Exception) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------- Config ----------

    private fun handleConfig() {
        applyEngineConfig()
        val st = TtsController.state.value
        if (st.status == TtsStatus.PLAYING && ttsReady) {
            generation++
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            val expectedGen = generation
            main.postDelayed({
                val now = TtsController.state.value
                if (generation == expectedGen && now.status == TtsStatus.PLAYING) {
                    speakCurrentChunk()
                }
            }, 90)
        }
    }

    private fun applyEngineConfig() {
        val engine = tts ?: return
        if (!ttsReady) return
        val st = TtsController.state.value
        try {
            engine.setSpeechRate(st.speed.coerceIn(0.5f, 2.2f))
            engine.setPitch(st.pitch.coerceIn(0.6f, 1.4f))
        } catch (_: Exception) {
        }
        val wanted = st.selectedVoice
        if (wanted.isNotBlank() && wanted != chosenVoiceName) {
            try {
                val v = engine.voices?.firstOrNull { it.name == wanted }
                if (v != null && engine.setVoice(v) == TextToSpeech.SUCCESS) {
                    chosenVoiceName = wanted
                }
            } catch (_: Exception) {
            }
        }
    }

    // ---------- TTS init ----------

    private fun initTts() {
        if (tts != null || initialized) return
        initialized = true
        val listener = TextToSpeech.OnInitListener { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine == null) {
                        onTtsInitFailed()
                        return@post
                    }
                    try {
                        engine.setOnUtteranceProgressListener(progressListener)
                    } catch (_: Exception) {
                    }
                    ttsReady = true
                    configureLanguageAndVoices()
                    applyEngineConfig()
                    val st = TtsController.state.value
                    if (pendingStart && st.isActive) {
                        pendingStart = false
                        TtsController.update { it.copy(ready = true) }
                        beginChapter(TtsController.pendingChapter)
                    } else {
                        TtsController.update { it.copy(ready = true) }
                    }
                } else {
                    onTtsInitFailed()
                }
            }
        }
        try {
            tts = TextToSpeech(applicationContext, listener)
        } catch (e: Exception) {
            tts = null
            onTtsInitFailed()
        }
    }

    private fun onTtsInitFailed() {
        if (!TtsController.state.value.isActive) return
        ttsReady = false
        pendingStart = false
        val msg = "Синтез речи недоступен. Установи или включи голосовой движок TTS в настройках телефона."
        if (TtsController.queueBook?.id == activeBookId) {
            TtsController.endSession(TtsStatus.ERROR, msg)
        } else {
            TtsController.update { it.copy(status = TtsStatus.ERROR, error = msg) }
        }
        releaseWakeLock()
        stopForegroundAndSelf()
    }

    private fun configureLanguageAndVoices() {
        val engine = tts ?: return
        val allVoices: List<Voice> = try {
            engine.voices?.toList().orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
        val ruVoices = allVoices
            .filter { it.locale.language.equals("ru", true) }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name }
            )
        var warning: String? = null
        val ruLocale = Locale("ru", "RU")
        val langResult = try {
            engine.setLanguage(ruLocale)
        } catch (e: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            warning = if (ruVoices.isEmpty()) {
                "На устройстве не установлен русский голос синтеза речи. Установи русский голос в настройках TTS (Настройки → Специальные возможности → Синтез речи), иначе озвучка может работать неправильно."
            } else {
                "Русский язык недоступен для выбранного движка TTS. Попробуй выбрать другой движок в настройках синтеза речи."
            }
            try {
                engine.setLanguage(Locale.getDefault())
            } catch (_: Exception) {
            }
        }
        val st = TtsController.state.value
        val wanted = st.selectedVoice.ifBlank { store?.settings?.value?.voiceName.orEmpty() }
        val chosen = ruVoices.firstOrNull { it.name == wanted }
            ?: try { engine.defaultVoice?.takeIf { it.locale.language.equals("ru", true) } } catch (e: Exception) { null }
            ?: ruVoices.firstOrNull()
        if (chosen != null) {
            val ok = try {
                engine.setVoice(chosen)
            } catch (e: Exception) {
                TextToSpeech.ERROR
            }
            chosenVoiceName = if (ok == TextToSpeech.SUCCESS) chosen.name else ""
        }
        val listed = (if (ruVoices.isNotEmpty()) ruVoices else allVoices.take(16)).map { v ->
            TtsVoice(
                name = v.name,
                label = prettyVoiceLabel(v),
                locale = v.locale.toLanguageTag(),
                isNetwork = v.isNetworkConnectionRequired,
                isLocal = !v.isNetworkConnectionRequired,
                quality = v.quality
            )
        }
        val selectedName = chosen?.name ?: ""
        TtsController.update {
            it.copy(
                voices = listed,
                selectedVoice = selectedName.ifBlank { it.selectedVoice },
                warning = warning
            )
        }
    }

    private fun prettyVoiceLabel(v: Voice): String {
        val variant = Regex("^[a-z]{2,3}-[a-z]{2,3}-x-([a-z0-9]+)-", RegexOption.IGNORE_CASE)
            .find(v.name)?.groupValues?.getOrNull(1)?.uppercase()
        val quality = when (v.quality) {
            Voice.QUALITY_VERY_HIGH -> "очень высокое качество"
            Voice.QUALITY_HIGH -> "высокое качество"
            Voice.QUALITY_NORMAL -> "среднее качество"
            Voice.QUALITY_LOW -> "низкое качество"
            else -> "обычное качество"
        }
        val head = if (variant != null) "Голос $variant" else v.locale.toLanguageTag()
        val mode = if (v.isNetworkConnectionRequired) "онлайн" else "офлайн"
        return "$head · $mode · $quality"
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            main.post { handleUtteranceStart(utteranceId) }
        }

        override fun onDone(utteranceId: String?) {
            main.post { handleUtteranceDone(utteranceId) }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            main.post { handleUtteranceError(utteranceId) }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            main.post { handleUtteranceError(utteranceId) }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            // Handled through explicit pause / stop / config paths.
        }
    }

    // ---------- Sleep timer ----------

    private val timerRunnable = Runnable {
        if (TtsController.state.value.isActive) {
            pausePlayback()
        }
        stopTimerSilently()
        updateNotification()
        updateSession()
    }

    private fun applyTimer(minutes: Int) {
        main.removeCallbacks(timerRunnable)
        if (minutes <= 0 || !TtsController.state.value.isActive) {
            TtsController.update { it.copy(timerEndsAt = 0L) }
            updateNotification()
            updateSession()
            return
        }
        val ms = minutes * 60_000L
        TtsController.update { it.copy(timerEndsAt = System.currentTimeMillis() + ms) }
        main.postDelayed(timerRunnable, ms)
        updateNotification()
        updateSession()
    }

    private fun stopTimerSilently() {
        main.removeCallbacks(timerRunnable)
        if (TtsController.state.value.timerEndsAt != 0L) {
            TtsController.update { it.copy(timerEndsAt = 0L) }
        }
    }

    // ---------- Notification & MediaSession ----------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Озвучка книг",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Плеер озвучки Rastek Books"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundNow() {
        val notification = buildNotification()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
        } catch (_: Exception) {
            // If the system refuses the foreground start, try again with type 0 (older ROMs).
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, 0)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!TtsController.state.value.isActive) return
        try {
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val st = TtsController.state.value
        val playing = st.status == TtsStatus.PLAYING || st.status == TtsStatus.LOADING
        val toggleAction = if (playing) TtsActions.ACTION_PAUSE else TtsActions.ACTION_RESUME
        val toggleIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val title = st.bookTitle.ifBlank { "Rastek Books" }
        val line = listOfNotNull(
            st.chapterTitle.takeIf { it.isNotBlank() },
            st.bookAuthor.takeIf { it.isNotBlank() }
        ).joinToString(" · ")

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFF5C26B.toInt())
            .setContentTitle(title)
            .setContentText(line)
            .setContentIntent(contentIntent())
            .setDeleteIntent(actionIntent(TtsActions.ACTION_STOP, 9))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(playing)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_previous, "Предыдущая глава", actionIntent(TtsActions.ACTION_PREV, 1))
            .addAction(toggleIcon, if (playing) "Пауза" else "Слушать", actionIntent(toggleAction, 2))
            .addAction(android.R.drawable.ic_media_next, "Следующая глава", actionIntent(TtsActions.ACTION_NEXT, 3))
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        if (st.timerEndsAt > 0L) {
            val mins = ceil((st.timerEndsAt - System.currentTimeMillis()) / 60000.0).toInt().coerceAtLeast(1)
            builder.setSubText("Таймер сна: $mins мин")
        }
        return builder.build()
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TtsService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateSession() {
        val session = mediaSession ?: return
        val st = TtsController.state.value
        val playbackState = when (st.status) {
            TtsStatus.PLAYING, TtsStatus.LOADING -> PlaybackStateCompat.STATE_PLAYING
            TtsStatus.PAUSED -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_STOPPED
        }
        try {
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_STOP or
                            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                    )
                    .setState(playbackState, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, st.speed, SystemClock.elapsedRealtime())
                    .build()
            )
            session.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, st.chapterTitle.ifBlank { st.bookTitle })
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, st.bookTitle)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, st.bookAuthor)
                    .build()
            )
            session.isActive = st.isActive
        } catch (_: Exception) {
        }
    }

    // ---------- Audio focus helpers ----------

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = try {
                pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RastekBooks:tts").apply { setReferenceCounted(false) }
            } catch (e: Exception) {
                null
            }
        }
        try {
            val wl = wakeLock
            if (wl != null && !wl.isHeld) wl.acquire(6 * 60 * 60 * 1000L)
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            val wl = wakeLock
            if (wl != null && wl.isHeld) wl.release()
        } catch (_: Exception) {
        }
    }

    // ---------- Text chunking ----------

    private fun splitIntoChunks(text: String, maxChars: Int = 420): List<String> {
        val clean = text
            .replace("\r", "")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()
        if (clean.isEmpty()) return emptyList()
        val sentences = clean
            .split(Regex("(?<=[.!?…;:])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (sentences.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.isNotBlank()) {
                out.add(sb.toString().trim())
                sb.setLength(0)
            }
        }
        for (raw in sentences) {
            var s = raw
            while (s.length > maxChars) {
                flush()
                var cut = s.lastIndexOf(' ', maxChars)
                if (cut < maxChars / 2) cut = maxChars
                val head = s.substring(0, cut).trim()
                if (head.isNotEmpty()) out.add(head)
                s = s.substring(cut).trim()
            }
            if (s.isEmpty()) continue
            if (sb.isNotEmpty() && sb.length + 1 + s.length > maxChars) flush()
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
        }
        flush()
        return out
    }

    companion object {
        const val CHANNEL_ID = "tts_playback"
        const val NOTIFICATION_ID = 4201
    }
}
