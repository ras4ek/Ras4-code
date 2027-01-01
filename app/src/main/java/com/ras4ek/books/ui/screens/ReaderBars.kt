package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.AppSettings
import com.ras4ek.books.data.Chapter
import com.ras4ek.books.tts.TtsController
import com.ras4ek.books.tts.TtsState
import com.ras4ek.books.tts.TtsStatus
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.EmptyState
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.ReaderPalette
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

// ---------- Helpers shared by reader UI ----------

private val CHAPTER_PREFIX = Regex("^\\s*(?:глава\\s+\\d+[\\.:)]?\\s+|\\d{1,2}[\\.:)]\\s+)", RegexOption.IGNORE_CASE)

fun displayChapterTitle(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return t
    val cleaned = t.replaceFirst(CHAPTER_PREFIX, "").trim()
    return cleaned.ifBlank { t }
}

fun formatSpeed(speed: Float): String =
    String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.').replace('.', ',')

fun formatPitch(pitch: Float): String =
    String.format(Locale.US, "%.2f", pitch).replace('.', ',')

fun estimateReadingMinutes(text: String): Int =
    (text.length / 1400f).coerceAtLeast(1f).roundToInt()

fun readerOnAccent(palette: ReaderPalette): Color = if (palette.isLight) Color.White else Ink

fun readerTextStyle(settings: AppSettings, palette: ReaderPalette): TextStyle {
    val family = if (settings.readerFont == "sans") Golos else Lora
    return TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.W400,
        fontSize = settings.fontSize.sp,
        lineHeight = (settings.fontSize * settings.lineHeight).sp,
        color = palette.text,
        letterSpacing = 0.1.sp
    )
}

// ---------- Accent button (themed to the active reading palette) ----------

@Composable
fun ReaderAccentButton(
    text: String,
    palette: ReaderPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true
) {
    val onAccent = readerOnAccent(palette)
    Row(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(50))
            .background(palette.accent.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = onAccent, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                color = onAccent,
                fontWeight = FontWeight.W800,
                fontSize = 14.5.sp
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (trailingIcon != null) {
            Spacer(Modifier.width(4.dp))
            Icon(trailingIcon, contentDescription = null, tint = onAccent, modifier = Modifier.size(20.dp))
        }
    }
}

// ---------- Top bar ----------

@Composable
fun ReaderTopBar(
    bookTitle: String,
    chapterTitle: String,
    palette: ReaderPalette,
    onBack: () -> Unit,
    onChapters: () -> Unit,
    onTextSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconBg = palette.surface.copy(alpha = 0.92f)
    val border = palette.text.copy(alpha = 0.10f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        palette.bg.copy(alpha = 0.98f),
                        palette.bg.copy(alpha = 0.90f),
                        palette.bg.copy(alpha = 0f)
                    )
                )
            )
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 22.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleIconButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "Назад",
                onClick = onBack,
                tint = palette.text,
                bg = iconBg,
                borderColor = border,
                size = 42.dp
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    bookTitle,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = palette.secondary,
                        fontSize = 11.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    displayChapterTitle(chapterTitle),
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = palette.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.W600
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.FormatListBulleted,
                contentDescription = "Список глав",
                onClick = onChapters,
                tint = palette.text,
                bg = iconBg,
                borderColor = border,
                size = 42.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                icon = Icons.Rounded.FormatSize,
                contentDescription = "Оформление текста",
                onClick = onTextSettings,
                tint = palette.text,
                bg = iconBg,
                borderColor = border,
                size = 42.dp,
                iconSize = 20.dp
            )
        }
    }
}

// ---------- Bottom control bar ----------

@Composable
fun ReaderBottomBar(
    palette: ReaderPalette,
    status: TtsStatus,
    activeForBook: Boolean,
    chapterIndex: Int,
    totalChapters: Int,
    chapterFraction: Float,
    speed: Float,
    hasWarning: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val onAccent = readerOnAccent(palette)
    val fraction = chapterFraction.coerceIn(0f, 1f)
    val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
    val loading = activeForBook && status == TtsStatus.LOADING
    val playing = activeForBook && status == TtsStatus.PLAYING
    val paused = activeForBook && status == TtsStatus.PAUSED
    val label = when {
        loading -> "Готовим…"
        playing -> "Пауза"
        paused -> "Продолжить"
        else -> "Слушать"
    }
    val mainIcon: ImageVector = when {
        playing -> Icons.Rounded.Pause
        paused -> Icons.Rounded.PlayArrow
        else -> Icons.Rounded.Headphones
    }
    val iconBg = palette.surface.copy(alpha = 0.9f)
    val iconBorder = palette.text.copy(alpha = 0.10f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        palette.bg.copy(alpha = 0f),
                        palette.bg.copy(alpha = 0.92f),
                        palette.bg
                    )
                )
            )
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 26.dp, bottom = 10.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Глава ${chapterIndex + 1} из $totalChapters",
                    style = MaterialTheme.typography.labelSmall.copy(color = palette.secondary, fontSize = 11.5.sp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "$pct%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = palette.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.W800
                    )
                )
            }
            Spacer(Modifier.height(6.dp))
            ProgressBar(
                progress = fraction,
                modifier = Modifier.fillMaxWidth(),
                color = palette.accent,
                trackColor = palette.text.copy(alpha = 0.14f),
                height = 4.dp
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CircleIconButton(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = "Предыдущая глава",
                    onClick = onPrev,
                    enabled = chapterIndex > 0,
                    tint = palette.text,
                    bg = iconBg,
                    borderColor = iconBorder,
                    size = 46.dp
                )
                Row(
                    modifier = Modifier
                        .height(52.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(palette.accent, palette.accent.copy(alpha = 0.86f))
                            )
                        )
                        .clickable(onClick = onPlayPause)
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = onAccent,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            mainIcon,
                            contentDescription = null,
                            tint = onAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = onAccent,
                            fontWeight = FontWeight.W800,
                            fontSize = 15.sp
                        ),
                        maxLines = 1
                    )
                }
                CircleIconButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = "Следующая глава",
                    onClick = onNext,
                    enabled = chapterIndex < totalChapters - 1,
                    tint = palette.text,
                    bg = iconBg,
                    borderColor = iconBorder,
                    size = 46.dp
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.surface.copy(alpha = 0.85f))
                        .border(1.dp, iconBorder, RoundedCornerShape(50))
                        .clickable(onClick = onOpenPlayer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Озвучка и таймер · ${formatSpeed(speed)}×",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = palette.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W600
                        ),
                        maxLines = 1
                    )
                    if (hasWarning) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = "Нет подходящего русского голоса",
                            tint = palette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---------- Compact TTS bar shown while reading controls are hidden ----------

@Composable
fun ReaderMiniTtsBar(
    state: TtsState,
    palette: ReaderPalette,
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    showStop: Boolean = true
) {
    val shape = RoundedCornerShape(20.dp)
    val onAccent = readerOnAccent(palette)
    val overall = ((state.chapterIndex + state.chapterProgress) / state.totalChapters.coerceAtLeast(1))
        .coerceIn(0f, 1f)
    val playing = state.status == TtsStatus.PLAYING
    val loading = state.status == TtsStatus.LOADING
    val hasNext = state.chapterIndex + 1 < state.totalChapters
    val titleText = if (state.chapterTitle.isNotBlank()) {
        displayChapterTitle(state.chapterTitle)
    } else {
        "Глава ${state.chapterIndex + 1}"
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.text.copy(alpha = 0.12f), shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(if (onExpand != null) Modifier.clickable(onClick = onExpand) else Modifier)
            ) {
                Text(
                    titleText,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = palette.text,
                        fontSize = 13.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Озвучка · глава ${state.chapterIndex + 1} из ${state.totalChapters}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = palette.secondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W500
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .clickable { TtsController.toggle() },
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = onAccent,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Пауза" else "Продолжить",
                        tint = onAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.width(2.dp))
            if (hasNext) {
                CircleIconButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = "Следующая глава",
                    onClick = { TtsController.nextChapter() },
                    tint = palette.text,
                    bg = Color.Transparent,
                    borderColor = Color.Transparent,
                    size = 38.dp,
                    iconSize = 20.dp
                )
            }
            if (showStop) {
                CircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Остановить озвучку",
                    onClick = { TtsController.stop() },
                    tint = palette.secondary,
                    bg = Color.Transparent,
                    borderColor = Color.Transparent,
                    size = 38.dp,
                    iconSize = 20.dp
                )
            }
        }
        ProgressBar(
            progress = overall,
            modifier = Modifier.fillMaxWidth(),
            color = palette.accent,
            trackColor = palette.text.copy(alpha = 0.12f),
            height = 3.dp
        )
    }
}

// ---------- End-of-chapter card ----------

@Composable
fun ChapterEndCard(
    palette: ReaderPalette,
    chapterIndex: Int,
    totalChapters: Int,
    bookFinished: Boolean,
    ttsHandlesXp: Boolean,
    onNext: () -> Unit,
    onFinish: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLast = chapterIndex >= totalChapters - 1
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 26.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.text.copy(alpha = 0.10f), shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isLast) Icons.Rounded.EmojiEvents else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            when {
                !isLast -> "Глава дочитана"
                bookFinished -> "Книга прочитана"
                else -> "Последняя глава позади"
            },
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = Lora,
                fontWeight = FontWeight.W700,
                color = palette.text
            ),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                !isLast && ttsHandlesXp -> "Озвучка читает дальше — можно слушать или продолжить глазами."
                !isLast -> "Отличный шаг. Перейди к следующей главе — и получишь +5 XP за прочитанную."
                bookFinished -> "Ты уже дочитывал эту книгу до конца. Можно перечитать её в любой момент."
                else -> "Ты прошёл книгу до конца. Заверши её и получи +40 XP."
            },
            style = MaterialTheme.typography.bodySmall.copy(
                color = palette.secondary,
                lineHeight = 19.sp,
                fontSize = 13.sp
            ),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        when {
            !isLast -> ReaderAccentButton(
                text = "Следующая глава",
                palette = palette,
                onClick = onNext,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = Icons.Rounded.ChevronRight
            )
            bookFinished -> ReaderAccentButton(
                text = "Перечитать с начала",
                palette = palette,
                onClick = onRestart,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Refresh
            )
            else -> ReaderAccentButton(
                text = "Завершить книгу · +40 XP",
                palette = palette,
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Check
            )
        }
    }
}

// ---------- Loading / error / missing states (dark app theme) ----------

@Composable
fun ReaderLoading(title: String, subtitle: String, onBack: () -> Unit) {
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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    CircularProgressIndicator(color = Gold, strokeWidth = 3.dp)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun ReaderError(title: String, message: String, onBack: () -> Unit, onRetry: (() -> Unit)? = null) {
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
                    icon = Icons.Rounded.ErrorOutline,
                    title = "Не удалось открыть книгу",
                    text = "«$title»\n\n$message",
                    primaryLabel = if (onRetry != null) "Повторить" else "Назад",
                    onPrimary = { if (onRetry != null) onRetry() else onBack() },
                    secondaryLabel = if (onRetry != null) "Назад" else null,
                    onSecondary = if (onRetry != null) onBack else null
                )
            }
        }
    }
}

@Composable
fun ReaderMissing(onBack: () -> Unit) {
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
                    icon = Icons.Rounded.AutoStories,
                    title = "Книга не найдена",
                    text = "Возможно, она была удалена из библиотеки. Найди её снова в поиске или открой другой файл.",
                    primaryLabel = "Назад",
                    onPrimary = onBack
                )
            }
        }
    }
}

// Kept for future reader chrome that needs the active palette/settings without re-reading the store.
@Composable
fun rememberReaderPalette(): ReaderPalette {
    val app = LocalRastekApp.current
    val settings by app.store.settings.collectAsStateWithLifecycle()
    return com.ras4ek.books.ui.theme.readerPalette(settings.readerTheme)
}
