package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.LibraryItem
import com.ras4ek.books.data.OpenResult
import com.ras4ek.books.data.Source
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.NavBus
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.BookCoverShadowed
import com.ras4ek.books.ui.components.BusyDialog
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.EmptyState
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.RastekButton
import com.ras4ek.books.ui.components.RastekButtonStyle
import com.ras4ek.books.ui.components.SectionHeader
import com.ras4ek.books.ui.components.SourceBadge
import com.ras4ek.books.ui.components.openExternal
import com.ras4ek.books.ui.components.rememberNotificationPermissionRequester
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.VioletSoft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onOpenReader: (String) -> Unit
) {
    val initialBook = remember { NavBus.selectedBook }
    if (initialBook == null) {
        DetailMissing(onBack = onBack)
        return
    }
    val app = LocalRastekApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val requestNotifications = rememberNotificationPermissionRequester()
    val library by app.store.library.collectAsStateWithLifecycle()
    val item = library.firstOrNull { it.book.id == initialBook.id }
    val book = item?.book ?: initialBook

    var busyMsg by remember { mutableStateOf<String?>(null) }
    var busyTitle by remember { mutableStateOf("Готовим книгу") }
    var busyJob by remember { mutableStateOf<Job?>(null) }
    val busyActive = remember { AtomicBoolean(false) }
    var externalDialog by remember { mutableStateOf<Pair<String?, String>?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var listenBusy by remember { mutableStateOf(false) }

    val readableHere = item != null && (item.downloaded || item.book.source == Source.BUILTIN)
    val isPdf = readableHere && item?.format == "pdf"
    val couldDownload = book.canRead && book.source != Source.OPENLIBRARY && !book.isExternal
    val canAttemptRead = readableHere || couldDownload
    val canListen = !isPdf && canAttemptRead
    val hasUrl = !book.webUrl.isNullOrBlank()
    val isBookmarkable = item == null || (!item.downloaded && item.book.source != Source.BUILTIN)
    val isBookmarked = item != null
    val formatLabel = formatLabelOf(item, book)

    val mainLabel = when {
        readableHere && isPdf -> if (item?.finished == true) "Открыть PDF" else "Читать PDF"
        readableHere -> when {
            item?.finished == true -> "Перечитать"
            item?.started == true -> "Продолжить"
            else -> "Читать"
        }
        canAttemptRead -> "Читать"
        hasUrl -> "Найти на сайте"
        else -> "Ссылка недоступна"
    }
    val mainIcon: ImageVector = if (canAttemptRead) Icons.Rounded.AutoStories else Icons.Rounded.OpenInNew
    val mainEnabled = canAttemptRead || hasUrl

    val hint = when {
        readableHere && isPdf ->
            "PDF открывается постранично прямо в приложении. Озвучка для PDF не поддерживается."
        readableHere && book.source == Source.BUILTIN ->
            "Встроенная книга Rastek Books. Читается и слушается без интернета."
        readableHere ->
            "Книга сохранена на телефоне и доступна без интернета."
        canAttemptRead ->
            "Книга загрузится из открытого источника и сохранится на телефоне — потом её можно читать и слушать офлайн."
        hasUrl ->
            "Полный текст защищён авторским правом или недоступен для скачивания. Книга откроется на официальном сайте источника."
        else ->
            "У этой книги нет доступной ссылки на источник."
    }

    fun toggleBookmark() {
        val cur = app.store.library.value.firstOrNull { it.book.id == book.id }
        if (cur == null) {
            app.store.addOrUpdate(
                LibraryItem(
                    book = book,
                    format = "",
                    addedAt = System.currentTimeMillis()
                )
            )
        } else if (!cur.downloaded && cur.book.source != Source.BUILTIN) {
            if (TtsController.state.value.bookId == cur.book.id) TtsController.stop()
            app.store.remove(cur.book.id)
        }
    }

    fun openMain() {
        if (!canAttemptRead) {
            if (!hasUrl) {
                errorText = "У этой книги нет ссылки на источник."
                return
            }
            val ok = openExternal(context, book.webUrl)
            if (!ok) errorText = "Не удалось открыть ссылку в браузере. Возможно, на телефоне не установлен браузер."
            return
        }
        if (busyMsg != null) return
        busyTitle = "Готовим книгу"
        busyMsg = "Начинаем…"
        busyActive.set(true)
        busyJob = scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    app.repository.openBook(book) { msg ->
                        scope.launch { if (busyActive.get()) busyMsg = msg }
                    }
                }
                busyActive.set(false)
                busyMsg = null
                when (res) {
                    is OpenResult.Ready -> onOpenReader(res.item.book.id)
                    is OpenResult.External -> externalDialog = res.url to res.message
                }
            } catch (e: CancellationException) {
                busyActive.set(false)
                busyMsg = null
                throw e
            } catch (e: Exception) {
                busyActive.set(false)
                busyMsg = null
                errorText = e.message ?: "Не удалось открыть книгу"
            }
        }
    }

    fun startListening() {
        if (listenBusy || busyMsg != null) return
        if (isPdf) {
            errorText = "PDF-книги можно читать постранично, а озвучка для PDF не поддерживается."
            return
        }
        listenBusy = true
        busyTitle = "Готовим озвучку"
        busyMsg = "Загружаем текст книги…"
        busyActive.set(true)
        busyJob = scope.launch {
            try {
                var cur = app.store.library.value.firstOrNull { it.book.id == book.id }
                if (cur == null || (!cur.downloaded && cur.book.source != Source.BUILTIN)) {
                    busyMsg = "Скачиваем книгу…"
                    val res = withContext(Dispatchers.IO) {
                        app.repository.openBook(book) { msg ->
                            scope.launch { if (busyActive.get()) busyMsg = msg }
                        }
                    }
                    when (res) {
                        is OpenResult.External -> {
                            busyMsg = null
                            externalDialog = res.url to res.message
                            return@launch
                        }
                        is OpenResult.Ready -> cur = res.item
                    }
                }
                val readyItem = cur ?: run {
                    errorText = "Книга не найдена в библиотеке. Попробуй открыть её заново."
                    return@launch
                }
                if (readyItem.format == "pdf") {
                    errorText = "PDF-книги можно читать постранично, а озвучка для PDF не поддерживается."
                    return@launch
                }
                busyMsg = "Готовим главы для озвучки…"
                val parsed = withContext(Dispatchers.IO) { app.repository.loadContent(readyItem) }
                if (parsed.chapters.isEmpty()) {
                    errorText = "В этой книге не найден текст для озвучки."
                    return@launch
                }
                requestNotifications()
                TtsController.start(
                    readyItem.book,
                    parsed.chapters,
                    readyItem.chapter.coerceIn(0, parsed.chapters.lastIndex)
                )
                busyActive.set(false)
                busyMsg = null
                onOpenReader(readyItem.book.id)
            } catch (e: CancellationException) {
                busyActive.set(false)
                busyMsg = null
                throw e
            } catch (e: Exception) {
                busyActive.set(false)
                busyMsg = null
                errorText = e.message ?: "Не удалось подготовить озвучку"
            } finally {
                listenBusy = false
                busyActive.set(false)
                busyMsg = null
            }
        }
    }

    AmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Назад",
                    onClick = onBack
                )
                Spacer(Modifier.weight(1f))
                if (isBookmarkable) {
                    CircleIconButton(
                        icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isBookmarked) "Убрать из библиотеки" else "Сохранить в библиотеку",
                        onClick = { toggleBookmark() },
                        tint = if (isBookmarked) Gold else TextPrimary,
                        bg = if (isBookmarked) Gold.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.07f),
                        borderColor = if (isBookmarked) Gold.copy(alpha = 0.4f) else Hairline
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 130.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    DetailHero(
                        book = book,
                        item = item,
                        readableHere = readableHere,
                        isPdf = isPdf,
                        formatLabel = formatLabel
                    )
                }

                if (item != null && readableHere && (item.started || item.finished)) {
                    item {
                        DetailProgressCard(item = item, isPdf = isPdf)
                    }
                }

                item {
                    Column {
                        RastekButton(
                            text = mainLabel,
                            onClick = { openMain() },
                            icon = mainIcon,
                            enabled = mainEnabled,
                            fillWidth = true,
                            height = 56.dp
                        )
                        if (canListen) {
                            Spacer(Modifier.height(10.dp))
                            RastekButton(
                                text = "Слушать книгу",
                                onClick = { startListening() },
                                icon = Icons.Rounded.Headphones,
                                loading = listenBusy,
                                style = RastekButtonStyle.Secondary,
                                fillWidth = true,
                                height = 54.dp
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextSecondary,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.W500
                            ),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                if (book.description.isNotBlank()) {
                    item {
                        Column {
                            SectionHeader(title = "О книге")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = book.description.trim(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextPrimary.copy(alpha = 0.9f),
                                    fontSize = 15.5.sp,
                                    lineHeight = 24.sp
                                )
                            )
                        }
                    }
                }

                if (book.subjects.isNotEmpty()) {
                    item {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            book.subjects.take(8).forEach { subject ->
                                Pill(
                                    text = subject,
                                    accent = VioletSoft,
                                    compact = true
                                )
                            }
                        }
                    }
                }

                item {
                    DetailInfoCard(
                        book = book,
                        readableHere = readableHere,
                        isPdf = isPdf,
                        canAttemptRead = canAttemptRead,
                        formatLabel = formatLabel
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.035f))
                            .border(1.dp, Hairline, RoundedCornerShape(18.dp))
                            .padding(14.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(16.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            "Rastek Books не хранит пиратские копии. Книги в открытом доступе читаются из легальных источников, а современные издания открываются на официальных страницах издателей, магазинов и библиотек.",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextSecondary.copy(alpha = 0.85f),
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.W400
                            )
                        )
                    }
                }
            }
        }
    }

    busyMsg?.let { msg ->
        BusyDialog(
            title = busyTitle,
            message = msg,
            onCancel = {
                busyActive.set(false)
                busyJob?.cancel()
                busyJob = null
                busyMsg = null
                listenBusy = false
            }
        )
    }

    externalDialog?.let { dialog ->
        val url = dialog.first
        val message = dialog.second
        InfoDialog(
            title = "Книга на сайте источника",
            text = message,
            confirmLabel = "Закрыть",
            onConfirm = { externalDialog = null },
            onDismiss = { externalDialog = null },
            icon = Icons.Rounded.OpenInNew,
            extraLabel = if (!url.isNullOrBlank()) "Открыть на сайте" else null,
            onExtra = if (!url.isNullOrBlank()) {
                {
                    externalDialog = null
                    val ok = openExternal(context, url)
                    if (!ok) {
                        errorText = "Не удалось открыть ссылку в браузере. Возможно, на телефоне не установлен браузер."
                    }
                }
            } else null
        )
    }

    errorText?.let { err ->
        InfoDialog(
            title = "Не получилось",
            text = err,
            confirmLabel = "Понятно",
            onConfirm = { errorText = null },
            onDismiss = { errorText = null },
            icon = Icons.Rounded.ErrorOutline
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHero(
    book: Book,
    item: LibraryItem?,
    readableHere: Boolean,
    isPdf: Boolean,
    formatLabel: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        BookCoverShadowed(
            book = book,
            modifier = Modifier
                .width(132.dp)
                .height(196.dp),
            radius = 18.dp,
            titleSize = 12.sp
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            SourceBadge(book.source)
            Spacer(Modifier.height(10.dp))
            Text(
                book.title,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = Lora,
                    fontWeight = FontWeight.W700,
                    fontSize = 25.sp,
                    lineHeight = 31.sp,
                    color = TextPrimary
                ),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                book.author.ifBlank { "Неизвестный автор" },
                style = MaterialTheme.typography.titleSmall.copy(
                    color = Gold,
                    fontWeight = FontWeight.W600,
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOf(book.language, book.year).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(9.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    readableHere && isPdf -> Pill("PDF", accent = Gold, compact = true)
                    readableHere && book.source == Source.BUILTIN ->
                        Pill("Встроенная", accent = Gold, compact = true)
                    readableHere && item?.downloaded == true ->
                        Pill("Офлайн", accent = Mint, compact = true, leading = Icons.Rounded.Download)
                    item != null ->
                        Pill("В библиотеке", accent = VioletSoft, compact = true, leading = Icons.Rounded.Check)
                    formatLabel.isNotBlank() && formatLabel != "—" ->
                        Pill(formatLabel, accent = VioletSoft, compact = true)
                }
                if (item?.finished == true) {
                    Pill("Прочитано", accent = Mint, compact = true, leading = Icons.Rounded.Check)
                }
            }
        }
    }
}

@Composable
private fun DetailProgressCard(item: LibraryItem, isPdf: Boolean) {
    val pct = if (item.finished) 100 else (item.progress * 100).toInt().coerceIn(0, 100)
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isPdf) "Прогресс чтения PDF" else "Прогресс чтения",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        item.finished -> "Книга прочитана до конца"
                        isPdf -> "Страница ${item.chapter + 1}"
                        else -> "Глава ${item.chapter + 1}"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
            Text(
                "$pct%",
                style = MaterialTheme.typography.titleLarge.copy(
                    color = if (item.finished) Mint else Gold,
                    fontWeight = FontWeight.W800
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        ProgressBar(
            progress = if (item.finished) 1f else item.progress,
            color = if (item.finished) Mint else Gold,
            height = 7.dp
        )
    }
}

@Composable
private fun DetailInfoCard(
    book: Book,
    readableHere: Boolean,
    isPdf: Boolean,
    canAttemptRead: Boolean,
    formatLabel: String
) {
    val access = when {
        readableHere && isPdf -> "Чтение PDF в приложении"
        readableHere -> "Читать и слушать в приложении, офлайн"
        canAttemptRead -> "Скачать из открытого источника"
        else -> "Официальная страница источника"
    }
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Text("Источник и доступ", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        DetailInfoRow("Источник", book.source.label)
        if (formatLabel.isNotBlank() && formatLabel != "—") {
            Spacer(Modifier.height(9.dp))
            DetailInfoRow("Формат", formatLabel)
        }
        Spacer(Modifier.height(9.dp))
        DetailInfoRow("Доступ", access)
        if (book.language.isNotBlank()) {
            Spacer(Modifier.height(9.dp))
            DetailInfoRow("Язык", book.language)
        }
        if (book.year.isNotBlank()) {
            Spacer(Modifier.height(9.dp))
            DetailInfoRow("Год", book.year)
        }
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.W500
            ),
            modifier = Modifier.weight(0.38f)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextPrimary,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.W500
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.62f)
        )
    }
}

private fun formatLabelOf(item: LibraryItem?, book: Book): String {
    val fmt = when {
        item?.book?.source == Source.BUILTIN -> "builtin"
        item != null && item.downloaded -> item.format
        else -> book.readFormat
    }.lowercase()
    return when (fmt) {
        "pdf" -> "PDF"
        "epub" -> "EPUB"
        "fb2" -> "FB2"
        "txt" -> "TXT"
        "builtin" -> "Встроенная книга"
        "wikisource" -> "Главы Викитеки"
        "archive-text" -> "Текст Internet Archive"
        "html" -> "HTML"
        "" -> "—"
        else -> fmt.uppercase()
    }
}

@Composable
private fun DetailMissing(onBack: () -> Unit) {
    AmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Назад",
                    onClick = onBack
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    icon = Icons.Rounded.Info,
                    title = "Книга не выбрана",
                    text = "Вернись в поиск или библиотеку и выбери книгу.",
                    primaryLabel = "Назад",
                    onPrimary = onBack
                )
            }
        }
    }
}
