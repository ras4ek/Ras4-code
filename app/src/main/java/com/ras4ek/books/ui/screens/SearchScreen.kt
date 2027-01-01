package com.ras4ek.books.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ras4ek.books.RastekApp
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.SearchResults
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.NavBus
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.BookCover
import com.ras4ek.books.ui.components.EmptyState
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.SectionHeader
import com.ras4ek.books.ui.components.SkeletonBox
import com.ras4ek.books.ui.components.SourceBadge
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Surface1
import com.ras4ek.books.ui.theme.Surface3
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet
import com.ras4ek.books.ui.theme.VioletSoft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    val results: SearchResults? = null,
    val error: String? = null,
    val trending: List<Book> = emptyList(),
    val trendingLoading: Boolean = true
)

class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RastekApp
    private val _ui = MutableStateFlow(SearchUiState())
    val ui: StateFlow<SearchUiState> = _ui.asStateFlow()

    private var searchJob: Job? = null
    private var seq = 0
    private var trendingStarted = false

    fun loadTrending() {
        if (trendingStarted) return
        trendingStarted = true
        viewModelScope.launch {
            val t = try {
                app.repository.trending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _ui.update { it.copy(trending = t, trendingLoading = false) }
        }
    }

    fun search(query: String) {
        val q = query.trim()
        if (q.isBlank()) {
            clear()
            return
        }
        val cur = _ui.value
        if (q == cur.query && (cur.loading || cur.results?.query == q)) return
        searchJob?.cancel()
        val mySeq = ++seq
        _ui.update { it.copy(query = q, loading = true, error = null) }
        searchJob = viewModelScope.launch {
            try {
                val res = app.repository.searchAll(q)
                if (mySeq != seq) return@launch
                _ui.update { it.copy(loading = false, results = res, error = null, query = q) }
                app.store.addSearch(q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (mySeq != seq) return@launch
                _ui.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "Не удалось выполнить поиск",
                        results = null
                    )
                }
            }
        }
    }

    fun clear() {
        searchJob?.cancel()
        seq++
        _ui.update { it.copy(query = "", loading = false, error = null, results = null) }
    }

    fun retry() {
        val q = _ui.value.query
        if (q.isNotBlank()) {
            _ui.update { it.copy(results = null, error = null) }
            search(q)
        }
    }
}

private val GENRES = listOf(
    "Достоевский", "Толстой", "Пушкин", "Психология", "Философия",
    "Фантастика", "Детективы", "Приключения", "Классика", "Поэзия", "История", "Наука"
)

@Composable
fun SearchScreen(onOpenBook: (Book) -> Unit) {
    val app = LocalRastekApp.current
    val vm: SearchViewModel = viewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val recent by app.store.recentSearches.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(NavBus.pendingSearchQuery) {
        val pending = NavBus.pendingSearchQuery
        if (!pending.isNullOrBlank()) {
            query = pending
            NavBus.pendingSearchQuery = null
        }
    }

    LaunchedEffect(Unit) {
        vm.loadTrending()
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            vm.clear()
            return@LaunchedEffect
        }
        delay(450)
        vm.search(q)
    }

    AmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Text("Поиск книг", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Открытые библиотеки и каталоги в одном месте",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
                Spacer(Modifier.height(14.dp))
                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = {
                        focusManager.clearFocus()
                        val q = query.trim()
                        if (q.length >= 2) vm.search(q)
                    },
                    onClear = {
                        query = ""
                        vm.clear()
                    }
                )
                val showGenres = ui.results == null && !ui.loading
                if (showGenres) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GENRES.forEach { g ->
                            Pill(
                                text = g,
                                selected = query.trim().equals(g, ignoreCase = true),
                                onClick = { query = g },
                                compact = true
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            when {
                ui.loading -> SearchSkeletonList()
                ui.error != null -> SearchError(
                    message = ui.error ?: "Ошибка поиска",
                    onRetry = { vm.retry() }
                )
                ui.results != null -> {
                    val res = ui.results!!
                    if (res.isEmpty) {
                        NoResults(
                            failedSources = res.failedSources,
                            onRetry = { vm.retry() }
                        )
                    } else {
                        ResultsList(
                            results = res,
                            filter = filter,
                            onFilterChange = { filter = it },
                            onOpenBook = onOpenBook
                        )
                    }
                }
                else -> IdleContent(
                    recent = recent,
                    trending = ui.trending,
                    trendingLoading = ui.trendingLoading,
                    onQuery = { query = it },
                    onClearRecent = { app.store.clearRecentSearches() },
                    onOpenBook = onOpenBook
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(shape)
            .background(Surface1)
            .border(1.dp, if (focused) Gold.copy(alpha = 0.5f) else Hairline, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = if (focused) Gold else TextSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = Golos,
                fontSize = 16.sp,
                fontWeight = FontWeight.W500,
                color = TextPrimary
            ),
            cursorBrush = SolidColor(Gold),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "Автор, название или тема…",
                            style = TextStyle(
                                fontFamily = Golos,
                                fontSize = 16.sp,
                                color = TextMuted
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable(onClick = onClear),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Очистить",
                    tint = TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdleContent(
    recent: List<String>,
    trending: List<Book>,
    trendingLoading: Boolean,
    onQuery: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenBook: (Book) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 160.dp, top = 6.dp)
    ) {
        if (recent.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Недавние запросы",
                    actionLabel = "Очистить",
                    onAction = onClearRecent,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recent.forEach { q ->
                        Pill(
                            text = q,
                            leading = Icons.Rounded.History,
                            onClick = { onQuery(q) },
                            compact = true
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        item {
            SectionHeader(
                title = "Популярное в открытой библиотеке",
                subtitle = "Project Gutenberg · классика на разных языках",
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(12.dp))
            if (trendingLoading) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(5) {
                        Column(Modifier.width(118.dp)) {
                            SkeletonBox(
                                Modifier
                                    .width(118.dp)
                                    .height(168.dp),
                                RoundedCornerShape(14.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            SkeletonBox(
                                Modifier
                                    .width(100.dp)
                                    .height(13.dp),
                                RoundedCornerShape(6.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            SkeletonBox(
                                Modifier
                                    .width(70.dp)
                                    .height(11.dp),
                                RoundedCornerShape(6.dp)
                            )
                        }
                    }
                }
            } else if (trending.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(trending, key = { it.id }) { book ->
                        TrendingCard(book = book, onClick = { onOpenBook(book) })
                    }
                }
            } else {
                Text(
                    "Популярные книги сейчас недоступны — проверь подключение к интернету.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }

        item {
            AppCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(22.dp),
                color = Surface1.copy(alpha = 0.8f),
                contentPadding = PaddingValues(18.dp)
            ) {
                Text("Где мы ищем", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Project Gutenberg, русская Викитека, Internet Archive и Open Library — их книги можно читать и слушать прямо в приложении. Google Книги и Open Library помогают найти описание и официальную страницу современной книги.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 19.sp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Если книга защищена авторским правом, Rastek Books не хранит её пиратскую копию, а открывает официальный сайт издателя, магазина или библиотеки.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary.copy(alpha = 0.82f), lineHeight = 19.sp)
                )
            }
        }
    }
}

@Composable
private fun TrendingCard(book: Book, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(118.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        BookCover(
            book = book,
            modifier = Modifier
                .width(118.dp)
                .height(168.dp),
            radius = 14.dp,
            titleSize = 10.5.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            book.author,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = TextSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ResultsList(
    results: SearchResults,
    filter: Int,
    onFilterChange: (Int) -> Unit,
    onOpenBook: (Book) -> Unit
) {
    val readable = results.readable
    val external = results.external
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 160.dp, top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill(
                    text = "Все · ${readable.size + external.size}",
                    selected = filter == 0,
                    onClick = { onFilterChange(0) },
                    compact = true
                )
                Pill(
                    text = "Читать · ${readable.size}",
                    selected = filter == 1,
                    onClick = { onFilterChange(1) },
                    accent = Mint,
                    compact = true
                )
                Pill(
                    text = "Найти · ${external.size}",
                    selected = filter == 2,
                    onClick = { onFilterChange(2) },
                    accent = VioletSoft,
                    compact = true
                )
            }
        }

        if (filter == 0 || filter == 1) {
            if (readable.isNotEmpty()) {
                item {
                    Text(
                        "МОЖНО ЧИТАТЬ И СЛУШАТЬ СЕЙЧАС",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Gold,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.W800
                        ),
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }
                items(readable, key = { "r-${it.id}" }) { book ->
                    BookRow(book = book, readable = true, onClick = { onOpenBook(book) })
                }
            } else if (filter == 1) {
                item {
                    FilterHint("В открытых источниках по этому запросу ничего не нашлось. Попробуй изменить запрос или загляни в раздел «Найти».")
                }
            }
        }

        if (filter == 0 || filter == 2) {
            if (external.isNotEmpty()) {
                item {
                    Text(
                        "НАЙТИ НА САЙТЕ ИСТОЧНИКА",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = VioletSoft,
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.W800
                        ),
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }
                items(external, key = { "e-${it.id}" }) { book ->
                    BookRow(book = book, readable = false, onClick = { onOpenBook(book) })
                }
            } else if (filter == 2) {
                item {
                    FilterHint("В каталогах не нашлось дополнительных изданий. Попробуй другой запрос.")
                }
            }
        }

        if (results.failedSources.isNotEmpty()) {
            item {
                Text(
                    "Не ответили: ${results.failedSources.joinToString(", ")}. Часть выдачи могла не загрузиться.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted, fontSize = 12.sp),
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun FilterHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .padding(16.dp)
    )
}

@Composable
fun BookRow(
    book: Book,
    readable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            BookCover(
                book = book,
                modifier = Modifier
                    .width(64.dp)
                    .height(94.dp),
                radius = 12.dp,
                titleSize = 8.sp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    book.author.ifBlank { "Неизвестный автор" },
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = Gold.copy(alpha = 0.9f),
                        fontWeight = FontWeight.W600
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceBadge(book.source)
                    val meta = listOf(book.language, book.year).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (book.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        book.description,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 17.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (readable) {
                    when (book.readFormat) {
                        "pdf" -> "PDF · чтение без озвучки"
                        "wikisource" -> "Викитека · чтение и озвучка"
                        "archive-text" -> "Текст из архива · чтение и озвучка"
                        else -> "Чтение и озвучка офлайн"
                    }
                } else {
                    "Описание и официальная страница"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (readable) Mint.copy(alpha = 0.9f) else VioletSoft.copy(alpha = 0.9f),
                    fontSize = 11.sp
                ),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (readable) Gold else Violet.copy(alpha = 0.22f))
                    .border(
                        1.dp,
                        if (readable) Color.Transparent else Violet.copy(alpha = 0.5f),
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    if (readable) "Открыть" else "Найти",
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = if (readable) Color(0xFF17120A) else VioletSoft,
                        fontWeight = FontWeight.W800
                    )
                )
            }
        }
    }
}

@Composable
private fun SearchSkeletonList() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 160.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(5) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    SkeletonBox(
                        Modifier
                            .width(64.dp)
                            .height(94.dp),
                        RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        SkeletonBox(
                            Modifier
                                .fillMaxWidth(0.85f)
                                .height(17.dp),
                            RoundedCornerShape(7.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        SkeletonBox(
                            Modifier
                                .fillMaxWidth(0.5f)
                                .height(13.dp),
                            RoundedCornerShape(6.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        SkeletonBox(
                            Modifier
                                .fillMaxWidth(0.4f)
                                .height(16.dp),
                            RoundedCornerShape(8.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        SkeletonBox(
                            Modifier
                                .fillMaxWidth()
                                .height(12.dp),
                            RoundedCornerShape(6.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        SkeletonBox(
                            Modifier
                                .fillMaxWidth(0.75f)
                                .height(12.dp),
                            RoundedCornerShape(6.dp)
                        )
                    }
                }
            }
        }
        item {
            Text(
                "Ищем в открытых библиотеках и каталогах…",
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun SearchError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        EmptyState(
            icon = Icons.Rounded.WifiOff,
            title = "Поиск не удался",
            text = message,
            primaryLabel = "Повторить",
            onPrimary = onRetry
        )
    }
}

@Composable
private fun NoResults(failedSources: List<String>, onRetry: () -> Unit) {
    val allFailed = failedSources.size >= 3
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        EmptyState(
            icon = if (allFailed) Icons.Rounded.WifiOff else Icons.Rounded.Refresh,
            title = if (allFailed) "Источники не ответили" else "Ничего не нашлось",
            text = if (allFailed) {
                "Проверь подключение к интернету и попробуй ещё раз. Некоторые источники могли быть временно недоступны."
            } else {
                "Попробуй указать только фамилию автора или часть названия. Современные книги ищи по точному названию — они появятся в разделе «Найти»."
            },
            primaryLabel = if (allFailed) "Повторить" else null,
            onPrimary = if (allFailed) onRetry else null
        )
    }
}
