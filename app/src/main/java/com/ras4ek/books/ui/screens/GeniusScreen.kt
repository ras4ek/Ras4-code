package com.ras4ek.books.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.BuiltIn
import com.ras4ek.books.data.CuratedCategory
import com.ras4ek.books.data.GENIUS_LEVELS
import com.ras4ek.books.data.GeniusLesson
import com.ras4ek.books.data.levelForXp
import com.ras4ek.books.data.levelProgress
import com.ras4ek.books.data.xpToNextLevel
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.GeneratedCover
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.SectionHeader
import com.ras4ek.books.ui.theme.Coral
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Sky
import com.ras4ek.books.ui.theme.Surface2
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet
import com.ras4ek.books.ui.theme.VioletSoft

@Composable
fun GeniusScreen(
    onOpenLesson: (String) -> Unit,
    onOpenCurated: (CuratedCategory) -> Unit
) {
    val app = LocalRastekApp.current
    val stats by app.store.stats.collectAsStateWithLifecycle()
    val lessonsState by app.store.lessons.collectAsStateWithLifecycle()
    val completedCount = remember(lessonsState) {
        BuiltIn.LESSONS.count { lessonsState[it.id]?.completed == true }
    }
    val level = levelForXp(stats.xp)
    val progress = levelProgress(stats.xp)
    val remain = xpToNextLevel(stats.xp)
    val workout = remember { BuiltIn.lessonOfTheDay() }

    AmbientBackground {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(top = 10.dp, bottom = 170.dp)
        ) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        "RASTEK GENIUS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Gold,
                            letterSpacing = 2.2.sp,
                            fontWeight = FontWeight.W800
                        )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Путь гения", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "От нуля к ясному мышлению: практика, книги и внимание каждый день",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 18.sp)
                    )
                }
                Spacer(Modifier.height(18.dp))
            }

            item {
                LevelHero(
                    levelIndex = level.index,
                    levelName = level.name,
                    motto = level.motto,
                    xp = stats.xp,
                    progress = progress,
                    remain = remain,
                    nextName = GENIUS_LEVELS.getOrNull(level.index + 1)?.name,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            item {
                StatsGrid(
                    streak = stats.streak,
                    chapters = stats.chaptersFinished,
                    books = stats.booksFinished,
                    minutes = stats.totalMinutes,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(22.dp))
            }

            item {
                WorkoutOfDayCard(
                    lesson = workout,
                    completed = lessonsState[workout.id]?.completed == true,
                    onClick = { onOpenLesson(workout.id) },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionHeader(
                    title = "12 тренировок мышления",
                    subtitle = "Пройдено $completedCount из ${BuiltIn.LESSONS.size} · каждая даёт +15 XP",
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            items(BuiltIn.LESSONS, key = { it.id }) { lesson ->
                LessonRow(
                    lesson = lesson,
                    completed = lessonsState[lesson.id]?.completed == true,
                    onClick = { onOpenLesson(lesson.id) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp)
                )
            }

            item {
                Spacer(Modifier.height(20.dp))
                SectionHeader(
                    title = "Книги для роста",
                    subtitle = "Подборки, которые меняют мышление",
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            items(BuiltIn.CURATED_CATEGORIES, key = { it.id }) { category ->
                val index = BuiltIn.CURATED_CATEGORIES.indexOf(category)
                CategoryCard(
                    category = category,
                    index = index,
                    onClick = { onOpenCurated(category) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp)
                )
            }

            item {
                Spacer(Modifier.height(18.dp))
                XpInfoCard(modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}

@Composable
private fun LevelHero(
    levelIndex: Int,
    levelName: String,
    motto: String,
    xp: Int,
    progress: Float,
    remain: Int,
    nextName: String?,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF3A2D78), Color(0xFF1D1B3A), Color(0xFF2B2115))
                )
            )
            .border(1.dp, Gold.copy(alpha = 0.28f), shape)
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = Gold.copy(alpha = 0.10f),
                radius = size.width * 0.55f,
                center = Offset(size.width * 1.02f, size.height * 0.05f)
            )
            drawCircle(
                color = Violet.copy(alpha = 0.16f),
                radius = size.width * 0.45f,
                center = Offset(size.width * 0.05f, size.height * 1.05f)
            )
        }
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(GoldBright, Gold))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFF231805),
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "УРОВЕНЬ ${levelIndex + 1} ИЗ ${GENIUS_LEVELS.size}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = GoldBright,
                            letterSpacing = 1.7.sp,
                            fontWeight = FontWeight.W800
                        )
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        levelName,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFamily = Lora,
                            fontWeight = FontWeight.W700,
                            fontSize = 29.sp,
                            lineHeight = 34.sp,
                            color = TextPrimary
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        motto,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 17.sp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "$xp XP",
                    style = MaterialTheme.typography.labelLarge.copy(
                        color = GoldBright,
                        fontWeight = FontWeight.W800
                    )
                )
                Text(
                    if (remain > 0) "До уровня «${nextName ?: "Гений"}»: $remain XP" else "Максимальный уровень достигнут",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary)
                )
            }
            Spacer(Modifier.height(8.dp))
            ProgressBar(
                progress = progress,
                color = GoldBright,
                trackColor = Color.White.copy(alpha = 0.12f),
                height = 8.dp
            )
        }
    }
}

@Composable
private fun StatsGrid(streak: Int, chapters: Int, books: Int, minutes: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                icon = Icons.Rounded.LocalFireDepartment,
                tint = Coral,
                value = streak.toString(),
                label = "дней подряд",
                modifier = Modifier.weight(1f)
            )
            StatCard(
                icon = Icons.Rounded.MenuBook,
                tint = Gold,
                value = chapters.toString(),
                label = "глав пройдено",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                icon = Icons.Rounded.AutoStories,
                tint = Mint,
                value = books.toString(),
                label = "книг дочитано",
                modifier = Modifier.weight(1f)
            )
            StatCard(
                icon = Icons.Rounded.Timer,
                tint = VioletSoft,
                value = formatReadingTime(minutes),
                label = "время чтения",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun formatReadingTime(minutes: Int): String {
    if (minutes < 60) return "$minutes мин"
    val h = minutes / 60
    val m = minutes % 60
    return if (m == 0) "$h ч" else "$h ч $m м"
}

@Composable
private fun StatCard(
    icon: ImageVector,
    tint: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = Golos,
                        fontWeight = FontWeight.W800,
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        color = TextPrimary
                    ),
                    maxLines = 1
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W500
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WorkoutOfDayCard(
    lesson: GeniusLesson,
    completed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF2A2340), Color(0xFF1C1E2E), Color(0xFF262013))
                )
            )
            .border(1.dp, Gold.copy(alpha = 0.3f), shape)
            .clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(
                    text = "ТРЕНИРОВКА ДНЯ",
                    accent = Gold,
                    leading = Icons.Rounded.LocalFireDepartment,
                    compact = true
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "№${lesson.number} · ${lesson.minutes} мин",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary)
                )
            }
            Spacer(Modifier.height(13.dp))
            Text(
                lesson.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = Lora,
                    fontWeight = FontWeight.W600,
                    fontSize = 22.sp,
                    lineHeight = 28.sp
                )
            )
            Spacer(Modifier.height(5.dp))
            Text(
                lesson.subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary, lineHeight = 20.sp)
            )
            Spacer(Modifier.height(15.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (completed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = Mint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Уже пройдено",
                            style = MaterialTheme.typography.labelMedium.copy(color = Mint)
                        )
                    }
                } else {
                    Text(
                        "+${lesson.xp} XP за выполнение",
                        style = MaterialTheme.typography.labelMedium.copy(color = Gold)
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Gold)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (completed) "Открыть" else "Начать",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Ink,
                            fontWeight = FontWeight.W800
                        )
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        if (completed) Icons.Rounded.ChevronRight else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Ink,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LessonRow(
    lesson: GeniusLesson,
    completed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tone = lessonTone(lesson.tone)
    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (completed) Mint.copy(alpha = 0.16f) else tone.copy(alpha = 0.15f))
                    .border(
                        1.dp,
                        if (completed) Mint.copy(alpha = 0.45f) else tone.copy(alpha = 0.35f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (completed) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Пройдено",
                        tint = Mint,
                        modifier = Modifier.size(21.dp)
                    )
                } else {
                    Text(
                        lesson.number.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = tone,
                            fontWeight = FontWeight.W800
                        )
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    lesson.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    lesson.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${lesson.minutes} мин",
                        style = MaterialTheme.typography.labelSmall.copy(color = Gold, fontSize = 11.sp)
                    )
                    Text(
                        "  ·  +${lesson.xp} XP",
                        style = MaterialTheme.typography.labelSmall.copy(color = Mint, fontSize = 11.sp)
                    )
                    if (completed) {
                        Text(
                            "  ·  пройдено",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 11.sp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CategoryCard(
    category: CuratedCategory,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val freeCount = category.books.count { it.freeHint }
    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            category.books.take(3).forEach { cb ->
                GeneratedCover(
                    title = cb.title,
                    author = cb.author,
                    modifier = Modifier
                        .width(54.dp)
                        .height(76.dp),
                    hue = cb.tone + index + 1,
                    radius = 10.dp,
                    titleSize = 6.5.sp,
                    showBrand = false
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Gold.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.height(13.dp))
        Text(
            "ПОДБОРКА",
            style = MaterialTheme.typography.labelSmall.copy(
                color = Gold,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.W800
            )
        )
        Spacer(Modifier.height(4.dp))
        Text(
            category.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            category.subtitle,
            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 18.sp)
        )
        Spacer(Modifier.height(11.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${category.books.size} ${pluralRu(category.books.size, "книга", "книги", "книг")}",
                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 11.5.sp)
            )
            if (freeCount > 0) {
                Spacer(Modifier.width(8.dp))
                Pill(
                    text = "$freeCount свободно",
                    accent = Mint,
                    compact = true
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Смотреть",
                style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W700)
            )
        }
    }
}

@Composable
private fun XpInfoCard(modifier: Modifier = Modifier) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Surface2.copy(alpha = 0.55f),
        contentPadding = PaddingValues(18.dp)
    ) {
        Text("Как растёт уровень", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(11.dp))
        XpRow("Глава книги — +5 XP", "За каждую прочитанную или прослушанную главу.")
        Spacer(Modifier.height(9.dp))
        XpRow("Тренировка — +15 XP", "За завершённое упражнение с заметкой.")
        Spacer(Modifier.height(9.dp))
        XpRow("Дочитанная книга — +40 XP", "Начисляется один раз за книгу, включая PDF.")
        Spacer(Modifier.height(9.dp))
        XpRow("Серия дней", "Растёт, когда ты завершаешь главы и тренировки каждый день.")
    }
}

@Composable
private fun XpRow(title: String, text: String) {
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
            Text(
                title,
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.W700
                )
            )
            Text(
                text,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary, lineHeight = 18.sp)
            )
        }
    }
}

private fun lessonTone(tone: Int): Color = when (((tone % 4) + 4) % 4) {
    0 -> Gold
    1 -> VioletSoft
    2 -> Mint
    else -> Sky
}
