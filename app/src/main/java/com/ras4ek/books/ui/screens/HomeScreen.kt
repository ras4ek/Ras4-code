package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.BuiltIn
import com.ras4ek.books.data.CuratedCategory
import com.ras4ek.books.data.LibraryItem
import com.ras4ek.books.data.Source
import com.ras4ek.books.data.levelForXp
import com.ras4ek.books.data.levelProgress
import com.ras4ek.books.data.xpToNextLevel
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.BookCover
import com.ras4ek.books.ui.components.BusyDialog
import com.ras4ek.books.ui.components.GeneratedCover
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.RastekButton
import com.ras4ek.books.ui.components.RastekButtonStyle
import com.ras4ek.books.ui.components.SectionHeader
import com.ras4ek.books.ui.components.rememberFileImporter
import com.ras4ek.books.ui.components.rememberNotificationPermissionRequester
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Surface2
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet
import com.ras4ek.books.ui.theme.VioletSoft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

@Composable
fun HomeScreen(
    onOpenBook: (Book) -> Unit,
    onOpenReader: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGenius: () -> Unit,
    onOpenCurated: (CuratedCategory) -> Unit
) {
    val app = LocalRastekApp.current
    val library by app.store.library.collectAsStateWithLifecycle()
    val stats by app.store.stats.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val requestNotifications = rememberNotificationPermissionRequester()

    var busyMsg by remember { mutableStateOf<String?>(null) }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var listenBusy by remember { mutableStateOf(false) }

    val importFile = rememberFileImporter(
        onBusy = { busyMsg = it },
        onReady = { res -> onOpenReader(res.item.book.id) },
        onError = { dialogError = it }
    )

    val continueItem = remember(library) {
        val readable = library.filter { it.downloaded || it.book.source == Source.BUILTIN }
        readable.filter { it.lastOpenedAt > 0 && !it.finished }.maxByOrNull { it.lastOpenedAt }
            ?: readable.firstOrNull { it.book.source == Source.BUILTIN && it.started }
            ?: readable.firstOrNull { it.started }
            ?: readable.firstOrNull()
            ?: library.firstOrNull()
    }

    fun listenTo(item: LibraryItem) {
        if (listenBusy) return
        if (item.format == "pdf") {
            dialogError = "PDF-книги можно читать постранично, а озвучка для PDF не поддерживается."
            return
        }
        scope.launch {
            listenBusy = true
            try {
                val parsed = withContext(Dispatchers.IO) { app.repository.loadContent(item) }
                if (parsed.chapters.isNotEmpty()) {
                    requestNotifications()
                    TtsController.start(
                        item.book,
                        parsed.chapters,
                        item.chapter.coerceIn(0, parsed.chapters.lastIndex)
                    )
                    onOpenReader(item.book.id)
                } else {
                    dialogError = "В этой книге не найден текст для озвучки."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dialogError = e.message ?: "Не удалось подготовить озвучку"
            } finally {
                listenBusy = false
            }
        }
    }

    AmbientBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 160.dp)
        ) {
            item {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "RASTEK BOOKS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Gold,
                                letterSpacing = 2.2.sp,
                                fontWeight = FontWeight.W800
                            )
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            greeting(),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Violet, Color(0xFF4A3BB8))))
                            .border(1.5.dp, Gold.copy(alpha = 0.65f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "R",
                            style = TextStyleBrand(fontSize = 21, weight = FontWeight.W800)
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            item {
                ContinueHero(
                    item = continueItem,
                    listenBusy = listenBusy,
                    onRead = { item ->
                        if (item.downloaded || item.book.source == Source.BUILTIN) onOpenReader(item.book.id)
                        else onOpenBook(item.book)
                    },
                    onListen = { item -> listenTo(item) }
                )
                Spacer(Modifier.height(18.dp))
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickAction("Найти книгу", Icons.Rounded.Search, Gold, onOpenSearch, Modifier.weight(1f))
                    QuickAction("Импорт файла", Icons.Rounded.UploadFile, VioletSoft, { importFile() }, Modifier.weight(1f))
                    QuickAction("Путь гения", Icons.Rounded.Psychology, Mint, onOpenGenius, Modifier.weight(1f))
                }
                Spacer(Modifier.height(18.dp))
            }

            item {
                GeniusMiniCard(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    onClick = onOpenGenius
                )
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionHeader(
                    title = "Книги для роста",
                    subtitle = "Подборки, которые меняют мышление",
                    actionLabel = "Все подборки",
                    onAction = onOpenGenius,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            item {
                val shelf = remember {
                    BuiltIn.CURATED_CATEGORIES.flatMap { cat -> cat.books.take(2).map { it to cat } }.take(8)
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(shelf, key = { it.first.id }) { (cb, cat) ->
                        Column(
                            modifier = Modifier
                                .width(128.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenCurated(cat) }
                        ) {
                            GeneratedCover(
                                title = cb.title,
                                author = cb.author,
                                modifier = Modifier
                                    .width(128.dp)
                                    .height(182.dp),
                                hue = cb.title.hashCode(),
                                radius = 16.dp,
                                titleSize = 12.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                cb.why,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextSecondary,
                                    lineHeight = 17.sp,
                                    fontSize = 12.5.sp
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            item {
                QuoteCard(modifier = Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(18.dp))
            }

            item {
                HowItWorksCard(modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }

    busyMsg?.let { msg ->
        BusyDialog(title = "Импортируем книгу", message = msg)
    }
    dialogError?.let { err ->
        InfoDialog(
            title = "Не получилось",
            text = err,
            confirmLabel = "Понятно",
            onConfirm = { dialogError = null }
        )
    }
}

private fun TextStyleBrand(fontSize: Int, weight: FontWeight) =
    androidx.compose.ui.text.TextStyle(
        fontFamily = Golos,
        fontWeight = weight,
        fontSize = fontSize.sp,
        color = Color.White
    )

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Доброе утро, Rastek"
        in 12..17 -> "Добрый день, Rastek"
        in 18..22 -> "Добрый вечер, Rastek"
        else -> "Доброй ночи, Rastek"
    }
}

@Composable
private fun ContinueHero(
    item: LibraryItem?,
    listenBusy: Boolean,
    onRead: (LibraryItem) -> Unit,
    onListen: (LibraryItem) -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF2B2458), Color(0xFF181B2B), Color(0xFF211B12))
                )
            )
            .border(1.dp, Hairline, shape)
    ) {
        Column(Modifier.padding(18.dp)) {
            if (item == null) {
                Text(
                    "ТВОЯ БИБЛИОТЕКА",
                    style = MaterialTheme.typography.labelSmall.copy(color = Gold, letterSpacing = 1.8.sp)
                )
                Spacer(Modifier.height(6.dp))
                Text("Начни с книги, которая уже ждёт", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Найди книгу в открытых библиотеках или импортируй свой файл. Всё, что ты читаешь и слушаешь, будет храниться здесь.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 18.sp)
                )
                return@Column
            }
            val canReadHere = item.downloaded || item.book.source == Source.BUILTIN
            val canListen = canReadHere && item.format != "pdf"
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(
                    book = item.book,
                    modifier = Modifier
                        .width(92.dp)
                        .height(134.dp),
                    radius = 14.dp,
                    titleSize = 10.sp
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val label = when {
                        !canReadHere -> "В БИБЛИОТЕКЕ"
                        item.finished -> "ПРОЧИТАНО"
                        item.started -> "ПРОДОЛЖИТЬ"
                        else -> "НАЧАТЬ ЧИТАТЬ"
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Gold,
                            letterSpacing = 1.8.sp,
                            fontWeight = FontWeight.W800
                        )
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        item.book.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = Lora,
                            fontWeight = FontWeight.W600,
                            lineHeight = 24.sp
                        ),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        item.book.author,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.started && canReadHere) {
                        Spacer(Modifier.height(12.dp))
                        ProgressBar(progress = item.progress, color = Gold, height = 5.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${(item.progress * 100).toInt().coerceIn(0, 100)}% · ${if (item.finished) "книга завершена" else "глава ${item.chapter + 1}"}",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary)
                        )
                    } else if (!canReadHere) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Карточка книги. Открой, чтобы перейти на сайт источника.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontSize = 12.sp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RastekButton(
                    text = when {
                        !canReadHere -> "Открыть карточку"
                        item.finished -> "Перечитать"
                        item.started -> "Продолжить"
                        else -> "Читать"
                    },
                    onClick = { onRead(item) },
                    icon = if (canReadHere) Icons.Rounded.AutoStories else Icons.Rounded.ChevronRight,
                    modifier = Modifier.weight(1f),
                    height = 50.dp
                )
                if (canListen) {
                    RastekButton(
                        text = "Слушать",
                        onClick = { onListen(item) },
                        icon = Icons.Rounded.Headphones,
                        style = RastekButtonStyle.Secondary,
                        loading = listenBusy,
                        modifier = Modifier.weight(1f),
                        height = 50.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAction(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.height(108.dp),
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.W600,
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp,
                    fontSize = 12.sp
                ),
                maxLines = 2
            )
        }
    }
}

@Composable
private fun GeniusMiniCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val app = LocalRastekApp.current
    val stats by app.store.stats.collectAsStateWithLifecycle()
    val level = levelForXp(stats.xp)
    val progress = levelProgress(stats.xp)
    val remain = xpToNextLevel(stats.xp)
    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(GoldBright, Gold))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = Color(0xFF231805),
                    modifier = Modifier.size(25.dp)
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Уровень ${level.index + 1} · ${level.name}",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (stats.streak > 0) "Серия дней: ${stats.streak} · XP: ${stats.xp}" else "XP: ${stats.xp} · начни серию сегодня",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        ProgressBar(progress = progress, color = Gold, height = 6.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            if (remain > 0) "До следующего уровня осталось $remain XP" else "Максимальный уровень достигнут — ты гений!",
            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary)
        )
    }
}

@Composable
private fun QuoteCard(modifier: Modifier = Modifier) {
    val quote = remember { BuiltIn.quoteOfDay() }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0x2EF5C26B), Color(0x148B7CFF), Color(0x0AFFFFFF))
                )
            )
            .border(1.dp, Gold.copy(alpha = 0.22f), shape)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                "ЦИТАТА ДНЯ",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Gold,
                    letterSpacing = 1.8.sp,
                    fontWeight = FontWeight.W800
                )
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "«${quote.text}»",
                style = androidx.compose.ui.text.TextStyle(
                    fontFamily = Lora,
                    fontWeight = FontWeight.W500,
                    fontStyle = FontStyle.Italic,
                    fontSize = 17.sp,
                    lineHeight = 26.sp,
                    color = TextPrimary
                )
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "— ${quote.author}",
                style = MaterialTheme.typography.labelMedium.copy(color = Gold.copy(alpha = 0.95f))
            )
        }
    }
}

@Composable
private fun HowItWorksCard(modifier: Modifier = Modifier) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Surface2.copy(alpha = 0.55f),
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Как это работает", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))
        HowRow("Открытые источники", "Project Gutenberg, Викитека, Internet Archive, Open Library и Google Книги — книги читаются и слушаются офлайн.")
        Spacer(Modifier.height(9.dp))
        HowRow("Современные книги", "Rastek Books помогает найти книгу и открывает официальную страницу издателя, магазина или библиотеки.")
        Spacer(Modifier.height(9.dp))
        HowRow("Свои файлы", "Импортируй EPUB, FB2, TXT или PDF — файл останется на телефоне и будет доступен без интернета.")
    }
}

@Composable
private fun HowRow(title: String, text: String) {
    Row {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(Gold)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.labelMedium.copy(color = TextPrimary, fontWeight = FontWeight.W700))
            Text(text, style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 18.sp))
        }
    }
}
