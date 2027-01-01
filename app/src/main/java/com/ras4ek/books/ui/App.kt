package com.ras4ek.books.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.navArgument
import com.ras4ek.books.RastekApp
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.CuratedBook
import com.ras4ek.books.data.CuratedCategory
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.tts.TtsState
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.BookCover
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.GeneratedCover
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.screens.DetailScreen
import com.ras4ek.books.ui.screens.GeniusScreen
import com.ras4ek.books.ui.screens.HomeScreen
import com.ras4ek.books.ui.screens.LessonScreen
import com.ras4ek.books.ui.screens.LibraryScreen
import com.ras4ek.books.ui.screens.OnboardingScreen
import com.ras4ek.books.ui.screens.ReaderScreen
import com.ras4ek.books.ui.screens.SearchScreen
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet

val LocalRastekApp = staticCompositionLocalOf<RastekApp> { error("RastekApp is not provided") }

object NavBus {
    var selectedBook: Book? = null
    var pendingSearchQuery: String? = null
}

@Composable
fun RastekRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as RastekApp
    val settings by app.store.settings.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalRastekApp provides app) {
        if (!settings.onboardingDone) {
            OnboardingScreen(onDone = { app.store.updateSettings { it.copy(onboardingDone = true) } })
        } else {
            MainNavigation()
        }
    }
}

@Composable
private fun MainNavigation() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    val tabs = remember { setOf("home", "search", "library", "genius") }
    val showBottom = route in tabs
    val readerRoute = route.startsWith("reader/")
    var curatedCategory by remember { mutableStateOf<CuratedCategory?>(null) }
    val tts by TtsController.state.collectAsStateWithLifecycle()

    fun selectTab(target: String) {
        nav.navigate(target) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openBook(book: Book) {
        NavBus.selectedBook = book
        nav.navigate("detail")
    }

    fun openReader(bookId: String) {
        nav.navigate("reader/$bookId")
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.fillMaxSize()
        ) {
            composable("home") {
                HomeScreen(
                    onOpenBook = { openBook(it) },
                    onOpenReader = { openReader(it) },
                    onOpenSearch = { selectTab("search") },
                    onOpenGenius = { selectTab("genius") },
                    onOpenCurated = { curatedCategory = it }
                )
            }
            composable("search") {
                SearchScreen(onOpenBook = { openBook(it) })
            }
            composable("library") {
                LibraryScreen(
                    onOpenDetail = { openBook(it) },
                    onOpenReader = { openReader(it) },
                    onOpenSearch = { selectTab("search") }
                )
            }
            composable("genius") {
                GeniusScreen(
                    onOpenLesson = { id -> nav.navigate("lesson/$id") },
                    onOpenCurated = { curatedCategory = it }
                )
            }
            composable("detail") {
                DetailScreen(
                    onBack = { nav.popBackStack() },
                    onOpenReader = { openReader(it) }
                )
            }
            composable(
                route = "reader/{bookId}",
                arguments = listOf(navArgument("bookId") { type = NavType.StringType })
            ) { entry ->
                val bookId = entry.arguments?.getString("bookId").orEmpty()
                ReaderScreen(bookId = bookId, onBack = { nav.popBackStack() })
            }
            composable(
                route = "lesson/{lessonId}",
                arguments = listOf(navArgument("lessonId") { type = NavType.StringType })
            ) { entry ->
                val lessonId = entry.arguments?.getString("lessonId").orEmpty()
                LessonScreen(lessonId = lessonId, onBack = { nav.popBackStack() })
            }
        }

        val showGlobalMini = tts.isActive && !readerRoute
        if (showBottom || showGlobalMini) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(top = 8.dp, bottom = if (showBottom) 8.dp else 10.dp)
            ) {
                if (showGlobalMini) {
                    MiniPlayerBar(
                        state = tts,
                        onOpen = {
                            if (tts.bookId.isNotBlank()) {
                                nav.navigate("reader/${tts.bookId}") { launchSingleTop = true }
                            }
                        },
                        modifier = Modifier.padding(bottom = if (showBottom) 10.dp else 0.dp)
                    )
                }
                if (showBottom) {
                    BottomBar(currentRoute = route, onSelect = { selectTab(it) })
                }
            }
        }
    }

    curatedCategory?.let { cat ->
        CuratedSheet(
            category = cat,
            onDismiss = { curatedCategory = null },
            onSearchQuery = { q ->
                curatedCategory = null
                NavBus.pendingSearchQuery = q
                selectTab("search")
            }
        )
    }
}

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

@Composable
private fun BottomBar(currentRoute: String, onSelect: (String) -> Unit) {
    val items = listOf(
        BottomItem("home", "Главная", Icons.Rounded.Home),
        BottomItem("search", "Поиск", Icons.Rounded.Search),
        BottomItem("library", "Библиотека", Icons.Rounded.MenuBook),
        BottomItem("genius", "Гений", Icons.Rounded.Psychology)
    )
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(18.dp, shape, spotColor = Color.Black, ambientColor = Color.Black)
            .clip(shape)
            .background(Color(0xFF141724))
            .border(1.dp, Hairline, shape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            val bg = if (selected) {
                Brush.horizontalGradient(listOf(Gold.copy(alpha = 0.22f), Violet.copy(alpha = 0.16f)))
            } else {
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
            }
            val tint = if (selected) GoldBright else TextSecondary
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(bg)
                    .clickable { onSelect(item.route) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(23.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.W700 else FontWeight.W500
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    state: TtsState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val playing = state.isPlaying
    val overall = if (state.totalChapters > 0) {
        ((state.chapterIndex + state.chapterProgress) / state.totalChapters).coerceIn(0f, 1f)
    } else 0f
    val book = remember(state.bookId, state.bookTitle, state.bookAuthor, state.coverUrl) {
        Book(
            id = state.bookId,
            title = state.bookTitle.ifBlank { "Rastek Books" },
            author = state.bookAuthor,
            coverUrl = state.coverUrl
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, spotColor = Color.Black, ambientColor = Color.Black)
            .clip(shape)
            .background(Color(0xFF1A1D2B))
            .border(1.dp, Hairline, shape)
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                book = book,
                modifier = Modifier
                    .width(42.dp)
                    .height(42.dp),
                radius = 10.dp,
                titleSize = 5.5.sp
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.bookTitle.ifBlank { "Озвучка" },
                    style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (state.chapterTitle.isNotBlank()) "Гл. ${state.chapterIndex + 1} · ${state.chapterTitle}" else "Готовим озвучку…",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "Пауза" else "Слушать",
                onClick = { TtsController.toggle() },
                tint = Ink,
                bg = Gold,
                borderColor = Color.Transparent,
                size = 40.dp,
                iconSize = 24.dp
            )
            Spacer(Modifier.width(4.dp))
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Остановить озвучку",
                onClick = { TtsController.stop() },
                tint = TextSecondary,
                bg = Color.Transparent,
                borderColor = Color.Transparent,
                size = 36.dp,
                iconSize = 20.dp
            )
        }
        ProgressBar(
            progress = overall,
            modifier = Modifier.fillMaxWidth(),
            color = Gold,
            trackColor = Color.White.copy(alpha = 0.06f),
            height = 3.dp
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CuratedSheet(
    category: CuratedCategory,
    onDismiss: () -> Unit,
    onSearchQuery: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF12141E),
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
        ) {
            Text(
                "ПОДБОРКА",
                style = MaterialTheme.typography.labelSmall.copy(color = Gold, letterSpacing = 2.sp)
            )
            Spacer(Modifier.height(6.dp))
            Text(category.title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(category.subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary))
            Spacer(Modifier.height(14.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 530.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(category.books, key = { it.id }) { cb ->
                    CuratedBookCard(cb = cb, onFind = { onSearchQuery(cb.query) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Поиск идёт по открытым библиотекам и каталогам. Современные книги откроются на официальных страницах издателей и магазинов.",
                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary.copy(alpha = 0.75f), lineHeight = 16.sp)
            )
        }
    }
}

@Composable
private fun CuratedBookCard(cb: CuratedBook, onFind: () -> Unit) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF191C29),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            GeneratedCover(
                title = cb.title,
                author = cb.author,
                modifier = Modifier
                    .width(56.dp)
                    .height(80.dp),
                hue = cb.title.hashCode(),
                radius = 10.dp,
                titleSize = 6.5.sp,
                showBrand = false
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(cb.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    cb.author,
                    style = MaterialTheme.typography.bodySmall.copy(color = Gold.copy(alpha = 0.9f), fontWeight = FontWeight.W600),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    cb.why,
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 17.sp),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (cb.freeHint) {
                        Pill("Свободный оригинал", accent = Mint, compact = true)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Gold)
                            .clickable(onClick = onFind)
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = Ink,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Найти",
                            style = MaterialTheme.typography.labelMedium.copy(color = Ink, fontWeight = FontWeight.W800)
                        )
                    }
                }
            }
        }
    }
}
