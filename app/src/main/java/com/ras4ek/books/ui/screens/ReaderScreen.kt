package com.ras4ek.books.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.ras4ek.books.data.AppSettings
import com.ras4ek.books.data.LibraryItem
import com.ras4ek.books.data.ParsedBook
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.tts.TtsState
import com.ras4ek.books.tts.TtsStatus
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.OrnamentDivider
import com.ras4ek.books.ui.components.findActivity
import com.ras4ek.books.ui.components.openTtsSettings
import com.ras4ek.books.ui.components.rememberNotificationPermissionRequester
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.ReaderPalette
import com.ras4ek.books.ui.theme.readerPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

private enum class ReaderSheet { Chapters, Settings, Player }

@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val app = LocalRastekApp.current
    val library by app.store.library.collectAsStateWithLifecycle()
    val item = library.firstOrNull { it.book.id == bookId }

    LaunchedEffect(bookId) {
        if (item != null) app.store.markOpened(bookId)
    }

    if (item == null) {
        ReaderMissing(onBack = onBack)
        return
    }

    if (item.format == "pdf") {
        PdfReader(item = item, onBack = onBack)
        return
    }

    var parsed by remember(bookId) { mutableStateOf<ParsedBook?>(null) }
    var loading by remember(bookId) { mutableStateOf(true) }
    var loadError by remember(bookId) { mutableStateOf<String?>(null) }
    var attempt by remember(bookId) { mutableIntStateOf(0) }

    LaunchedEffect(bookId, attempt) {
        loading = true
        loadError = null
        try {
            val p = withContext(Dispatchers.IO) { app.repository.loadContent(item) }
            if (p.chapters.isEmpty()) {
                loadError = "В этой книге не найден текст для чтения. Попробуй открыть её заново."
            } else {
                parsed = p
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "Не удалось загрузить книгу"
        } finally {
            loading = false
        }
    }

    when {
        loading -> ReaderLoading(
            title = item.book.title,
            subtitle = "Открываем книгу…",
            onBack = onBack
        )
        loadError != null -> ReaderError(
            title = item.book.title,
            message = loadError.orEmpty(),
            onBack = onBack,
            onRetry = {
                loading = true
                attempt++
            }
        )
        parsed != null -> TextReader(item = item, parsed = parsed!!, onBack = onBack)
    }
}

@Composable
private fun TextReader(item: LibraryItem, parsed: ParsedBook, onBack: () -> Unit) {
    val app = LocalRastekApp.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val settings by app.store.settings.collectAsStateWithLifecycle()
    val tts by TtsController.state.collectAsStateWithLifecycle()
    val requestNotifications = rememberNotificationPermissionRequester()

    val book = item.book
    val chapters = parsed.chapters
    val palette = readerPalette(settings.readerTheme)

    val startChapter = remember(book.id) {
        val st = TtsController.state.value
        when {
            st.isActive && st.bookId == book.id && st.chapterIndex in chapters.indices -> st.chapterIndex
            item.finished -> 0
            else -> item.chapter.coerceIn(0, chapters.lastIndex)
        }
    }
    var chapterIndex by rememberSaveable(book.id) { mutableIntStateOf(startChapter) }
    val safeChapter = chapterIndex.coerceIn(0, chapters.lastIndex)
    val chapter = chapters[safeChapter]
    val paragraphs = remember(safeChapter, chapter.text) { splitParagraphs(chapter.text) }

    val ttsForThisBook = tts.isActive && tts.bookId == book.id
    val ttsHandlesXp = ttsForThisBook

    var controlsVisible by rememberSaveable(book.id) { mutableStateOf(true) }
    var sheet by remember(book.id) { mutableStateOf<ReaderSheet?>(null) }
    var chapterFraction by remember(safeChapter) { mutableFloatStateOf(0f) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var finishFirstTime by remember { mutableStateOf(false) }
    var dismissedError by remember(book.id) { mutableStateOf<String?>(null) }
    var warningShown by rememberSaveable(book.id) { mutableStateOf(false) }
    val readAwarded = remember(book.id) { mutableSetOf<Int>() }

    val initialBlock = remember(safeChapter) {
        val cur = app.store.library.value.firstOrNull { it.book.id == book.id }
        if (cur != null && !cur.finished && cur.chapter == safeChapter) {
            cur.block.coerceAtLeast(0)
        } else {
            0
        }
    }

    fun goToChapter(target: Int) {
        val idx = target.coerceIn(0, chapters.lastIndex)
        chapterIndex = idx
        if (ttsForThisBook && tts.chapterIndex != idx) {
            TtsController.jumpToChapter(idx)
        }
    }

    fun awardReadingChapter(index: Int) {
        if (ttsForThisBook) return
        if (readAwarded.add(index)) {
            app.store.addChapterFinished()
            app.store.awardXp(5)
        }
    }

    fun startOrToggleTts() {
        dismissedError = null
        if (ttsForThisBook) {
            TtsController.toggle()
        } else {
            requestNotifications()
            TtsController.start(book, chapters, safeChapter)
        }
    }

    fun onNextFromEnd() {
        val idx = safeChapter
        awardReadingChapter(idx)
        if (idx < chapters.lastIndex) goToChapter(idx + 1)
    }

    fun onFinishBook() {
        val idx = safeChapter
        // The last chapter may already have been rewarded by the TTS service.
        val narratedLast = tts.bookId == book.id && tts.status == TtsStatus.COMPLETED && tts.chapterIndex == idx
        if (!narratedLast) awardReadingChapter(idx)
        val first = app.store.markFinished(book.id, idx, paragraphs.size + 1)
        finishFirstTime = first
        showFinishDialog = true
    }

    // Follow the narration when it moves to another chapter.
    LaunchedEffect(ttsForThisBook, tts.chapterIndex) {
        if (ttsForThisBook && tts.chapterIndex in chapters.indices && tts.chapterIndex != chapterIndex) {
            chapterIndex = tts.chapterIndex
        }
    }

    // Reading time accounting while the screen is in the foreground.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(15_000)
                app.store.addReadingSeconds(15)
            }
        }
    }

    // Immersive reading: hide system bars together with the reader controls.
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(controlsVisible) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (controlsVisible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        onDispose { }
    }
    DisposableEffect(activity, palette.isLight) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
        onDispose { }
    }
    DisposableEffect(activity) {
        onDispose {
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    val topInset = WindowInsets.statusBars.getTop(density)
    val bottomInset = WindowInsets.navigationBars.getBottom(density)
    val topPad = with(density) { topInset.toDp() } + 78.dp
    val bottomPad = with(density) { bottomInset.toDp() } + 186.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        key(safeChapter) {
            ChapterContent(
                bookId = book.id,
                chapterIndex = safeChapter,
                chapterTitle = chapter.title,
                paragraphs = paragraphs,
                totalChapters = chapters.size,
                initialBlock = initialBlock,
                palette = palette,
                settings = settings,
                ttsHandlesXp = ttsHandlesXp,
                bookFinished = item.finished,
                topPad = topPad,
                bottomPad = bottomPad,
                onToggleControls = { controlsVisible = !controlsVisible },
                onFraction = { chapterFraction = it },
                onNextChapter = { onNextFromEnd() },
                onFinishBook = { onFinishBook() },
                onRestartBook = { goToChapter(0) }
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { -it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            ReaderTopBar(
                bookTitle = book.title,
                chapterTitle = chapter.title.ifBlank { "Глава ${safeChapter + 1}" },
                palette = palette,
                onBack = onBack,
                onChapters = { sheet = ReaderSheet.Chapters },
                onTextSettings = { sheet = ReaderSheet.Settings }
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ReaderBottomBar(
                palette = palette,
                status = tts.status,
                activeForBook = ttsForThisBook,
                chapterIndex = safeChapter,
                totalChapters = chapters.size,
                chapterFraction = chapterFraction,
                speed = tts.speed,
                hasWarning = tts.warning != null,
                onPrev = { goToChapter(safeChapter - 1) },
                onNext = { goToChapter(safeChapter + 1) },
                onPlayPause = { startOrToggleTts() },
                onOpenPlayer = { sheet = ReaderSheet.Player }
            )
        }

        AnimatedVisibility(
            visible = !controlsVisible && ttsForThisBook,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ReaderMiniTtsBar(
                state = tts,
                palette = palette,
                onExpand = { controlsVisible = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 14.dp)
                    .navigationBarsPadding()
            )
        }

        when (sheet) {
            ReaderSheet.Chapters -> ChapterSheet(
                chapters = chapters,
                currentIndex = safeChapter,
                onSelect = { idx ->
                    sheet = null
                    goToChapter(idx)
                },
                onDismiss = { sheet = null }
            )
            ReaderSheet.Settings -> ReaderSettingsSheet(
                settings = settings,
                onUpdate = { transform -> app.store.updateSettings(transform) },
                onDismiss = { sheet = null }
            )
            ReaderSheet.Player -> PlayerSheet(
                state = tts,
                activeForBook = ttsForThisBook,
                onConfig = { sp, pt, voice, auto -> TtsController.applyConfig(sp, pt, voice, auto) },
                onTimer = { minutes -> TtsController.setSleepTimer(minutes) },
                onStartHere = { startOrToggleTts() },
                onDismiss = { sheet = null }
            )
            null -> Unit
        }

        if (showFinishDialog) {
            InfoDialog(
                title = if (finishFirstTime) "Книга прочитана!" else "Книга дочитана",
                text = if (finishFirstTime) {
                    "Ты дочитал «${book.title}» до конца. +40 XP начислено, а книга отмечена как прочитанная."
                } else {
                    "Ты снова дочитал «${book.title}» до конца. Отличная работа!"
                },
                confirmLabel = "К библиотеке",
                onConfirm = {
                    showFinishDialog = false
                    onBack()
                },
                onDismiss = { showFinishDialog = false },
                extraLabel = "Остаться",
                onExtra = { showFinishDialog = false },
                icon = Icons.Rounded.EmojiEvents
            )
        }

        val activeError = tts.error?.takeIf { tts.bookId == book.id && it != dismissedError }
        if (activeError != null) {
            InfoDialog(
                title = "Озвучка остановилась",
                text = activeError,
                confirmLabel = "Понятно",
                onConfirm = { dismissedError = activeError },
                onDismiss = { dismissedError = activeError },
                icon = Icons.Rounded.Warning,
                extraLabel = "Настройки TTS",
                onExtra = {
                    dismissedError = activeError
                    openTtsSettings(context)
                }
            )
        }

        val warningText = tts.warning
        if (ttsForThisBook && warningText != null && !warningShown && sheet != ReaderSheet.Player) {
            InfoDialog(
                title = "Голос для озвучки",
                text = warningText,
                confirmLabel = "Понятно",
                onConfirm = { warningShown = true },
                onDismiss = { warningShown = true },
                icon = Icons.Rounded.Warning,
                extraLabel = "Настройки TTS",
                onExtra = {
                    warningShown = true
                    openTtsSettings(context)
                }
            )
        }
    }
}

@Composable
private fun ChapterContent(
    bookId: String,
    chapterIndex: Int,
    chapterTitle: String,
    paragraphs: List<String>,
    totalChapters: Int,
    initialBlock: Int,
    palette: ReaderPalette,
    settings: AppSettings,
    ttsHandlesXp: Boolean,
    bookFinished: Boolean,
    topPad: Dp,
    bottomPad: Dp,
    onToggleControls: () -> Unit,
    onFraction: (Float) -> Unit,
    onNextChapter: () -> Unit,
    onFinishBook: () -> Unit,
    onRestartBook: () -> Unit
) {
    val app = LocalRastekApp.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialBlock.coerceIn(0, paragraphs.size + 1)
    )
    val latestToggle = rememberUpdatedState(onToggleControls)
    val latestFraction = rememberUpdatedState(onFraction)
    val total = totalChapters.coerceAtLeast(1)

    LaunchedEffect(bookId, chapterIndex, paragraphs.size) {
        snapshotFlow {
            val first = listState.firstVisibleItemIndex
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            first to last
        }
            .conflate()
            .collectLatest { (first, last) ->
                val fraction = when {
                    paragraphs.isEmpty() -> 1f
                    last >= paragraphs.size + 1 -> 1f
                    else -> (last.coerceAtMost(paragraphs.size).toFloat() / paragraphs.size).coerceIn(0f, 1f)
                }
                latestFraction.value(fraction)
                delay(650)
                val overall = ((chapterIndex + fraction) / total.toFloat()).coerceIn(0f, 1f)
                app.store.updateProgress(bookId, chapterIndex, first, overall)
            }
    }

    val textStyle = remember(settings.readerFont, settings.fontSize, settings.lineHeight, palette) {
        readerTextStyle(settings, palette)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { latestToggle.value() })
            },
        contentPadding = PaddingValues(
            start = 22.dp,
            end = 22.dp,
            top = topPad,
            bottom = bottomPad
        )
    ) {
        item(key = "chapter-header") {
            ChapterHeader(
                chapterIndex = chapterIndex,
                totalChapters = totalChapters,
                title = chapterTitle,
                palette = palette,
                settings = settings
            )
        }
        itemsIndexed(
            items = paragraphs,
            key = { idx, _ -> "p-$idx" }
        ) { idx, paragraph ->
            Text(
                text = paragraph,
                style = textStyle,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (idx == paragraphs.lastIndex) 0.dp else (settings.fontSize * 0.72f).dp)
            )
        }
        item(key = "chapter-end") {
            ChapterEndCard(
                palette = palette,
                chapterIndex = chapterIndex,
                totalChapters = totalChapters,
                bookFinished = bookFinished,
                ttsHandlesXp = ttsHandlesXp,
                onNext = onNextChapter,
                onFinish = onFinishBook,
                onRestart = onRestartBook
            )
        }
    }
}

@Composable
private fun ChapterHeader(
    chapterIndex: Int,
    totalChapters: Int,
    title: String,
    palette: ReaderPalette,
    settings: AppSettings
) {
    val titleFamily = if (settings.readerFont == "serif") Lora else Golos
    val shownTitle = displayChapterTitle(title.ifBlank { "Глава ${chapterIndex + 1}" })
    val titleSize = (settings.fontSize * 1.45f).coerceIn(23f, 34f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 24.dp)
    ) {
        Text(
            "ГЛАВА ${chapterIndex + 1} ИЗ $totalChapters",
            style = MaterialTheme.typography.labelSmall.copy(
                color = palette.accent,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                fontSize = 11.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = shownTitle,
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = titleFamily,
                fontWeight = FontWeight.W700,
                fontSize = titleSize.sp,
                lineHeight = (titleSize * 1.18f).sp,
                color = palette.text
            )
        )
        Spacer(Modifier.height(18.dp))
        OrnamentDivider(modifier = Modifier.fillMaxWidth(), color = palette.accent)
    }
}

private fun splitParagraphs(text: String): List<String> {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (normalized.isEmpty()) return emptyList()
    val blocks = normalized.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    if (blocks.isEmpty()) return listOf(normalized)
    // A single giant block with only single line breaks is split into readable paragraphs.
    if (blocks.size == 1 && blocks[0].length > 1400) {
        val lines = blocks[0].split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size > 1) return lines
    }
    return blocks
}
