package com.ras4ek.books.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.LibraryItem
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.findActivity
import com.ras4ek.books.ui.theme.ReaderPalette
import com.ras4ek.books.ui.theme.readerPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

// ---------- PDF reader (view only, no TTS) ----------

@Composable
fun PdfReader(item: LibraryItem, onBack: () -> Unit) {
    val app = LocalRastekApp.current
    val context = LocalContext.current
    val settings by app.store.settings.collectAsStateWithLifecycle()
    val palette = readerPalette(settings.readerTheme)

    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity, palette.isLight) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
        onDispose {
            val w = activity?.window
            if (w != null) {
                val controller = WindowCompat.getInsetsController(w, w.decorView)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
    }

    val file = remember(item.localFile) {
        item.localFile?.let { File(context.filesDir, it) }
    }
    var engine by remember { mutableStateOf<PdfEngine?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    DisposableEffect(engine) {
        val e = engine
        onDispose { e?.dispose() }
    }

    LaunchedEffect(attempt) {
        loading = true
        error = null
        if (file == null || !file.exists() || file.length() == 0L) {
            error = "Файл PDF не найден на устройстве. Скачай книгу заново из библиотеки."
            loading = false
            return@LaunchedEffect
        }
        val e = PdfEngine(file)
        try {
            val count = e.open()
            if (count <= 0) {
                e.dispose()
                error = "В этом PDF нет страниц."
                loading = false
            } else {
                engine = e
                pageCount = count
                loading = false
            }
        } catch (e2: CancellationException) {
            e.dispose()
            throw e2
        } catch (e2: Exception) {
            e.dispose()
            error = "Не удалось открыть PDF. Возможно, файл повреждён или защищён паролем."
            loading = false
        }
    }

    val currentEngine = engine
    when {
        loading -> ReaderLoading(
            title = item.book.title,
            subtitle = "Открываем PDF…",
            onBack = onBack
        )
        error != null || currentEngine == null -> ReaderError(
            title = item.book.title,
            message = error ?: "Не удалось открыть PDF.",
            onBack = onBack,
            onRetry = {
                loading = true
                engine = null
                attempt++
            }
        )
        else -> PdfContent(
            engine = currentEngine,
            pageCount = pageCount,
            item = item,
            palette = palette,
            onBack = onBack
        )
    }
}

@Composable
private fun PdfContent(
    engine: PdfEngine,
    pageCount: Int,
    item: LibraryItem,
    palette: ReaderPalette,
    onBack: () -> Unit
) {
    val app = LocalRastekApp.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val tts by TtsController.state.collectAsStateWithLifecycle()
    val book = item.book
    val lastPage = (pageCount - 1).coerceAtLeast(0)
    val startPage = if (item.finished) 0 else item.chapter.coerceIn(0, lastPage)
    val widthPx = remember(config.screenWidthDp, density.density) {
        (config.screenWidthDp * density.density * 1.35f).toInt().coerceIn(720, 2200)
    }
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { pageCount })
    var currentPage by remember { mutableIntStateOf(startPage) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var finishFirst by remember { mutableStateOf(false) }
    val currentFraction = if (pageCount > 0) (currentPage + 1f) / pageCount else 0f
    val otherBookTts = tts.isActive && tts.bookId != book.id

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                currentPage = page
                val frac = if (pageCount > 0) ((page + 1f) / pageCount).coerceIn(0f, 1f) else 0f
                app.store.updateProgress(book.id, page, 0, frac)
            }
    }

    fun finishBook() {
        val first = app.store.markFinished(book.id, lastPage, 0)
        finishFirst = first
        showFinishDialog = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        PdfTopBar(
            title = book.title,
            author = book.author,
            palette = palette,
            onBack = onBack
        )
        if (otherBookTts) {
            ReaderMiniTtsBar(
                state = tts,
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 6.dp)
            )
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            pageSpacing = 10.dp
        ) { page ->
            PdfPageView(
                engine = engine,
                pageIndex = page,
                targetWidthPx = widthPx,
                palette = palette
            )
        }
        PdfBottomBar(
            palette = palette,
            pageIndex = currentPage,
            pageCount = pageCount,
            currentFraction = currentFraction,
            bookFinished = item.finished,
            onPrev = {
                scope.launch {
                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                }
            },
            onNext = {
                scope.launch {
                    pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(lastPage))
                }
            },
            onFinish = { finishBook() },
            onRestart = {
                scope.launch { pagerState.animateScrollToPage(0) }
            }
        )
    }

    if (showFinishDialog) {
        InfoDialog(
            title = if (finishFirst) "Книга прочитана!" else "Книга дочитана",
            text = if (finishFirst) {
                "Ты дочитал PDF «${book.title}» до конца. +40 XP начислено, а книга отмечена как прочитанная."
            } else {
                "Ты снова дочитал PDF до конца. Отличная работа!"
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
}

@Composable
private fun PdfTopBar(
    title: String,
    author: String,
    palette: ReaderPalette,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleIconButton(
            icon = Icons.Rounded.ArrowBack,
            contentDescription = "Назад",
            onClick = onBack,
            tint = palette.text,
            bg = palette.surface,
            borderColor = palette.text.copy(alpha = 0.10f),
            size = 42.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.W600
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                author.ifBlank { "Документ PDF" },
                style = MaterialTheme.typography.labelSmall.copy(
                    color = palette.secondary,
                    fontSize = 11.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Pill(
            text = "PDF · без озвучки",
            selected = true,
            accent = palette.accent,
            compact = true
        )
    }
}

@Composable
private fun PdfBottomBar(
    palette: ReaderPalette,
    pageIndex: Int,
    pageCount: Int,
    currentFraction: Float,
    bookFinished: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    onRestart: () -> Unit
) {
    val lastPage = (pageCount - 1).coerceAtLeast(0)
    val onLast = pageIndex >= lastPage
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.bg)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 10.dp)
    ) {
        ProgressBar(
            progress = currentFraction.coerceIn(0f, 1f),
            modifier = Modifier.fillMaxWidth(),
            color = palette.accent,
            trackColor = palette.text.copy(alpha = 0.14f),
            height = 4.dp
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CircleIconButton(
                icon = Icons.Rounded.ChevronLeft,
                contentDescription = "Предыдущая страница",
                onClick = onPrev,
                enabled = pageIndex > 0,
                tint = palette.text,
                bg = palette.surface,
                borderColor = palette.text.copy(alpha = 0.10f),
                size = 46.dp
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Страница ${pageIndex + 1} из $pageCount",
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = palette.text,
                        fontWeight = FontWeight.W700,
                        fontSize = 13.sp
                    )
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Свайп в сторону — следующая страница",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = palette.secondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.W500
                    ),
                    maxLines = 1
                )
            }
            CircleIconButton(
                icon = Icons.Rounded.ChevronRight,
                contentDescription = "Следующая страница",
                onClick = onNext,
                enabled = !onLast,
                tint = palette.text,
                bg = palette.surface,
                borderColor = palette.text.copy(alpha = 0.10f),
                size = 46.dp
            )
        }
        if (onLast) {
            Spacer(Modifier.height(12.dp))
            if (!bookFinished) {
                ReaderAccentButton(
                    text = "Завершить книгу · +40 XP",
                    palette = palette,
                    onClick = onFinish,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.CheckCircle
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Книга прочитана",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = palette.text,
                            fontWeight = FontWeight.W700
                        )
                    )
                    Spacer(Modifier.width(12.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.surface)
                            .border(1.dp, palette.text.copy(alpha = 0.12f), RoundedCornerShape(50))
                            .clickable(onClick = onRestart)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "В начало",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = palette.accent,
                                fontWeight = FontWeight.W700,
                                fontSize = 11.5.sp
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageView(
    engine: PdfEngine,
    pageIndex: Int,
    targetWidthPx: Int,
    palette: ReaderPalette
) {
    var bitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(pageIndex) { mutableStateOf(false) }

    LaunchedEffect(pageIndex, targetWidthPx) {
        if (bitmap == null) {
            failed = false
            try {
                val bmp = engine.render(pageIndex, targetWidthPx)
                if (bmp != null) {
                    bitmap = bmp
                } else {
                    failed = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        when {
            bmp != null -> Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Страница ${pageIndex + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
            failed -> Text(
                "Не удалось отобразить страницу",
                style = MaterialTheme.typography.bodySmall.copy(color = palette.secondary),
                textAlign = TextAlign.Center
            )
            else -> CircularProgressIndicator(
                color = palette.accent,
                strokeWidth = 2.5.dp
            )
        }
    }
}

// Single-threaded PdfRenderer wrapper: all native calls are serialized on one worker thread.
private class PdfEngine(private val file: File) {
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "rastek-pdf") }
    private val dispatcher = executor.asCoroutineDispatcher()
    private var fd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    suspend fun open(): Int = withContext(dispatcher) {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        fd = pfd
        val r = PdfRenderer(pfd)
        renderer = r
        r.pageCount
    }

    suspend fun render(index: Int, targetWidthPx: Int): Bitmap? = withContext(dispatcher) {
        val r = renderer ?: return@withContext null
        if (index < 0 || index >= r.pageCount) return@withContext null
        val page = r.openPage(index)
        try {
            val pw = page.width.coerceAtLeast(1).toFloat()
            val ph = page.height.coerceAtLeast(1).toFloat()
            val scale = (targetWidthPx / pw)
                .coerceAtMost(2200f / pw)
                .coerceAtMost(3200f / ph)
                .coerceAtLeast(0.2f)
            val bw = (pw * scale).roundToInt().coerceAtLeast(1)
            val bh = (ph * scale).roundToInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            val matrix = Matrix()
            matrix.setScale(bw / pw, bh / ph)
            page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        } finally {
            try {
                page.close()
            } catch (_: Exception) {
            }
        }
    }

    fun dispose() {
        try {
            executor.execute {
                try {
                    renderer?.close()
                } catch (_: Exception) {
                }
                try {
                    fd?.close()
                } catch (_: Exception) {
                }
                renderer = null
                fd = null
            }
        } catch (_: Exception) {
            // Executor already shut down.
        }
        try {
            executor.shutdown()
        } catch (_: Exception) {
        }
    }
}
