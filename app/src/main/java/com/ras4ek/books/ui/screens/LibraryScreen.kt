package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.LibraryItem
import com.ras4ek.books.data.Source
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.BookCover
import com.ras4ek.books.ui.components.BusyDialog
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.EmptyState
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.SourceBadge
import com.ras4ek.books.ui.components.rememberFileImporter
import com.ras4ek.books.ui.components.rememberNotificationPermissionRequester
import com.ras4ek.books.ui.theme.Coral
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Surface2
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.VioletSoft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(
    onOpenDetail: (Book) -> Unit,
    onOpenReader: (String) -> Unit,
    onOpenSearch: () -> Unit
) {
    val app = LocalRastekApp.current
    val library by app.store.library.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val requestNotifications = rememberNotificationPermissionRequester()

    var filter by rememberSaveable { mutableIntStateOf(0) }
    var busyMsg by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var listenBusyId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }
    var openMenuId by remember { mutableStateOf<String?>(null) }

    val importFile = rememberFileImporter(
        onBusy = { busyMsg = it },
        onReady = { res -> onOpenReader(res.item.book.id) },
        onError = { errorText = it }
    )

    fun readableHere(item: LibraryItem): Boolean =
        item.downloaded || item.book.source == Source.BUILTIN

    fun canListen(item: LibraryItem): Boolean = readableHere(item) && item.format != "pdf"

    fun openItem(item: LibraryItem) {
        if (readableHere(item)) onOpenReader(item.book.id) else onOpenDetail(item.book)
    }

    fun listen(item: LibraryItem) {
        if (listenBusyId != null) return
        if (item.format == "pdf") {
            errorText = "PDF-книги можно читать постранично, а озвучка для PDF не поддерживается."
            return
        }
        scope.launch {
            listenBusyId = item.book.id
            try {
                val parsed = withContext(Dispatchers.IO) { app.repository.loadContent(item) }
                if (parsed.chapters.isEmpty()) {
                    errorText = "В этой книге не найден текст для озвучки."
                } else {
                    requestNotifications()
                    TtsController.start(
                        item.book,
                        parsed.chapters,
                        item.chapter.coerceIn(0, parsed.chapters.lastIndex)
                    )
                    onOpenReader(item.book.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = e.message ?: "Не удалось подготовить озвучку"
            } finally {
                listenBusyId = null
            }
        }
    }

    val readingCount = remember(library) {
        library.count { readableHere(it) && it.started && !it.finished }
    }
    val doneCount = remember(library) { library.count { it.finished } }
    val filtered = remember(library, filter) {
        when (filter) {
            1 -> library.filter { readableHere(it) && it.started && !it.finished }
            2 -> library.filter { it.finished }
            else -> library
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
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Библиотека", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${library.size} ${pluralRu(library.size, "книга", "книги", "книг")} · $doneCount прочитано",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                CircleIconButton(
                    icon = Icons.Rounded.UploadFile,
                    contentDescription = "Импортировать файл",
                    onClick = { importFile() },
                    tint = Gold,
                    bg = Gold.copy(alpha = 0.12f),
                    borderColor = Gold.copy(alpha = 0.3f),
                    size = 46.dp
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill(
                    text = "Все · ${library.size}",
                    selected = filter == 0,
                    onClick = { filter = 0 },
                    compact = true
                )
                Pill(
                    text = "Читаю · $readingCount",
                    selected = filter == 1,
                    onClick = { filter = 1 },
                    accent = Mint,
                    leading = Icons.Rounded.PlayArrow,
                    compact = true
                )
                Pill(
                    text = "Готово · $doneCount",
                    selected = filter == 2,
                    onClick = { filter = 2 },
                    accent = VioletSoft,
                    leading = Icons.Rounded.Check,
                    compact = true
                )
            }

            Spacer(Modifier.height(6.dp))

            when {
                library.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 120.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.AutoStories,
                            title = "Библиотека пока пуста",
                            text = "Найди книгу в открытых библиотеках или импортируй свою — EPUB, FB2, TXT или PDF. Всё сохранённое будет доступно офлайн.",
                            primaryLabel = "Найти книгу",
                            onPrimary = onOpenSearch,
                            secondaryLabel = "Импортировать файл",
                            onSecondary = { importFile() }
                        )
                    }
                }
                filtered.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 120.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when (filter) {
                                1 -> "Сейчас нет книг, которые ты читаешь. Открой любую — и она появится здесь."
                                2 -> "Пока нет прочитанных книг. Дочитай первую — и она займёт достойное место в этом списке."
                                else -> "Здесь пока ничего нет."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 36.dp)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 170.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filtered, key = { it.book.id }) { item ->
                            val readable = readableHere(item)
                            LibraryRow(
                                item = item,
                                readable = readable,
                                listenBusy = listenBusyId == item.book.id,
                                menuOpen = openMenuId == item.book.id,
                                onOpen = { openItem(item) },
                                onListen = { listen(item) },
                                onDetails = { onOpenDetail(item.book) },
                                onDelete = { deleteTarget = item },
                                onMenuToggle = { open -> openMenuId = if (open) item.book.id else null }
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "Книги хранятся на телефоне и доступны без интернета",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 11.sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    busyMsg?.let { msg ->
        BusyDialog(title = "Импортируем книгу", message = msg)
    }

    errorText?.let { err ->
        InfoDialog(
            title = "Не получилось",
            text = err,
            confirmLabel = "Понятно",
            onConfirm = { errorText = null }
        )
    }

    deleteTarget?.let { target ->
        val text = when {
            target.book.source == Source.LOCAL ->
                "Импортированный файл будет удалён с телефона. Это действие нельзя отменить."
            target.downloaded ->
                "Книга исчезнет из библиотеки, а скачанный файл будет удалён с телефона. Ты сможешь найти и открыть её снова."
            else ->
                "Карточка книги исчезнет из библиотеки. Найти её снова можно через поиск."
        }
        InfoDialog(
            title = "Удалить книгу?",
            text = "«${target.book.title}»\n\n$text",
            confirmLabel = "Удалить",
            onConfirm = {
                if (TtsController.state.value.bookId == target.book.id) TtsController.stop()
                app.store.remove(target.book.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
            extraLabel = "Отмена",
            onExtra = { deleteTarget = null },
            icon = Icons.Rounded.Delete
        )
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    readable: Boolean,
    listenBusy: Boolean,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onListen: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onMenuToggle: (Boolean) -> Unit
) {
    val isPdf = item.format == "pdf"
    val canListen = readable && !isPdf
    val pct = (item.progress * 100).toInt().coerceIn(0, 100)

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            BookCover(
                book = item.book,
                modifier = Modifier
                    .width(64.dp)
                    .height(94.dp),
                radius = 12.dp,
                titleSize = 8.sp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.book.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.book.author.ifBlank { "Неизвестный автор" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Gold.copy(alpha = 0.9f),
                                fontWeight = FontWeight.W600
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        CircleIconButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = "Действия с книгой",
                            onClick = { onMenuToggle(true) },
                            tint = TextSecondary,
                            bg = Color.White.copy(alpha = 0.05f),
                            borderColor = Hairline,
                            size = 34.dp,
                            iconSize = 19.dp
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { onMenuToggle(false) }
                        ) {
                            if (readable) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (item.finished) "Перечитать" else if (item.started) "Продолжить чтение" else "Читать",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = Gold, modifier = Modifier.size(19.dp))
                                    },
                                    onClick = {
                                        onMenuToggle(false)
                                        onOpen()
                                    }
                                )
                            }
                            if (canListen) {
                                DropdownMenuItem(
                                    text = { Text("Слушать", style = MaterialTheme.typography.bodyMedium) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Mint, modifier = Modifier.size(19.dp))
                                    },
                                    onClick = {
                                        onMenuToggle(false)
                                        onListen()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Описание книги", style = MaterialTheme.typography.bodyMedium) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Info, contentDescription = null, tint = VioletSoft, modifier = Modifier.size(19.dp))
                                },
                                onClick = {
                                    onMenuToggle(false)
                                    onDetails()
                                }
                            )
                            if (item.book.source != Source.BUILTIN) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Удалить",
                                            style = MaterialTheme.typography.bodyMedium.copy(color = Coral)
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = Coral, modifier = Modifier.size(19.dp))
                                    },
                                    onClick = {
                                        onMenuToggle(false)
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceBadge(item.book.source)
                    if (isPdf) {
                        Spacer(Modifier.width(6.dp))
                        Pill("PDF · без озвучки", compact = true, accent = Gold)
                    } else if (readable && item.downloaded) {
                        Spacer(Modifier.width(6.dp))
                        Pill("Офлайн", compact = true, accent = Mint)
                    }
                }
                if (readable && (item.started || item.finished)) {
                    Spacer(Modifier.height(10.dp))
                    ProgressBar(progress = if (item.finished) 1f else item.progress, color = if (item.finished) Mint else Gold, height = 5.dp)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = when {
                            item.finished -> if (isPdf) "PDF прочитан" else "Книга прочитана"
                            isPdf -> "Страница ${item.chapter + 1} · $pct%"
                            else -> "Глава ${item.chapter + 1} · $pct%"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 11.sp)
                    )
                } else if (!readable) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Карточка книги · откроется на сайте источника",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Gold.copy(alpha = 0.13f))
                    .border(1.dp, Gold.copy(alpha = 0.3f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (readable) Icons.Rounded.AutoStories else Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (readable) {
                        when {
                            isPdf -> if (item.finished) "Открыть PDF" else "Читать PDF"
                            item.finished -> "Перечитать"
                            item.started -> "Продолжить"
                            else -> "Читать"
                        }
                    } else "Открыть карточку",
                    style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W700, fontSize = 12.sp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (canListen) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Mint.copy(alpha = 0.13f))
                        .border(1.dp, Mint.copy(alpha = 0.32f), RoundedCornerShape(50))
                        .clickable(enabled = !listenBusy, onClick = onListen),
                    contentAlignment = Alignment.Center
                ) {
                    if (listenBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Mint,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Headphones,
                            contentDescription = "Слушать книгу",
                            tint = Mint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = when {
                    !readable -> "В библиотеке"
                    isPdf -> "PDF"
                    item.book.source == Source.BUILTIN -> "Встроенная"
                    else -> item.format.uppercase().ifBlank { "Книга" }
                },
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 11.sp)
            )
        }
    }
}

fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> many
        mod10 == 1 -> one
        mod10 in 2..4 -> few
        else -> many
    }
}
