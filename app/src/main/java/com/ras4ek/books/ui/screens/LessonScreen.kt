package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ras4ek.books.data.BuiltIn
import com.ras4ek.books.data.levelForXp
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.CircleIconButton
import com.ras4ek.books.ui.components.EmptyState
import com.ras4ek.books.ui.components.InfoDialog
import com.ras4ek.books.ui.components.OrnamentDivider
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.RastekButton
import com.ras4ek.books.ui.components.RastekButtonStyle
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun LessonScreen(lessonId: String, onBack: () -> Unit) {
    val app = LocalRastekApp.current
    val lesson = remember(lessonId) { BuiltIn.lessonById(lessonId) }
    if (lesson == null) {
        MissingLesson(onBack = onBack)
        return
    }
    val lessonsState by app.store.lessons.collectAsStateWithLifecycle()
    val completed = lessonsState[lesson.id]?.completed == true
    var note by rememberSaveable(lesson.id) {
        mutableStateOf(app.store.lessons.value[lesson.id]?.note ?: "")
    }
    val latestNote = rememberUpdatedState(note)
    var showXpDialog by remember { mutableStateOf(false) }
    var leveledUpName by remember { mutableStateOf<String?>(null) }
    var savedNote by remember { mutableStateOf(note) }

    LaunchedEffect(note) {
        if (note != savedNote) {
            delay(450)
            app.store.saveLessonNote(lesson.id, note)
            savedNote = note
        }
    }

    DisposableEffect(lesson.id) {
        onDispose {
            app.store.saveLessonNote(lesson.id, latestNote.value)
        }
    }

    AmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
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
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "ТРЕНИРОВКА ${lesson.number} ИЗ ${BuiltIn.LESSONS.size}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Gold,
                            letterSpacing = 1.6.sp,
                            fontWeight = FontWeight.W800
                        )
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${lesson.minutes} ${pluralRu(lesson.minutes, "минута", "минуты", "минут")} · +${lesson.xp} XP",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.W500
                        )
                    )
                }
                if (completed) {
                    Pill(
                        text = "Пройдено",
                        accent = Mint,
                        leading = Icons.Rounded.Check,
                        compact = true
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column {
                        Text(
                            lesson.title,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = Lora,
                                fontWeight = FontWeight.W700,
                                fontSize = 29.sp,
                                lineHeight = 35.sp,
                                color = TextPrimary
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            lesson.subtitle,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = TextSecondary,
                                lineHeight = 23.sp,
                                fontSize = 15.5.sp
                            )
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(
                                text = "${lesson.minutes} ${pluralRu(lesson.minutes, "минута", "минуты", "минут")}",
                                accent = Gold,
                                leading = Icons.Rounded.Timer,
                                compact = true
                            )
                            Pill(
                                text = "+${lesson.xp} XP",
                                accent = Mint,
                                leading = Icons.Rounded.EmojiEvents,
                                compact = true
                            )
                        }
                    }
                }

                item {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Gold)
                            )
                            Spacer(Modifier.width(9.dp))
                            Text("ТЕОРИЯ", style = MaterialTheme.typography.labelSmall.copy(color = Gold))
                        }
                        Spacer(Modifier.height(12.dp))
                        lesson.theory.forEachIndexed { index, paragraph ->
                            if (index > 0) Spacer(Modifier.height(12.dp))
                            Text(
                                paragraph,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextPrimary.copy(alpha = 0.92f),
                                    fontSize = 15.sp,
                                    lineHeight = 24.sp
                                )
                            )
                        }
                    }
                }

                item {
                    Column {
                        Text("Как выполнить", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        lesson.steps.forEachIndexed { index, step ->
                            Row(
                                modifier = Modifier.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Gold.copy(alpha = 0.14f))
                                        .border(1.dp, Gold.copy(alpha = 0.36f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${index + 1}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = Gold,
                                            fontWeight = FontWeight.W800
                                        )
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    step,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = TextPrimary.copy(alpha = 0.92f),
                                        lineHeight = 23.sp,
                                        fontSize = 15.sp
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }

                item {
                    PracticeCard(
                        exercise = lesson.exercise,
                        placeholder = lesson.placeholder,
                        note = note,
                        completed = completed,
                        onNoteChange = { note = it }
                    )
                }

                item {
                    Column {
                        RastekButton(
                            text = if (completed) "Тренировка пройдена" else "Завершить тренировку · +${lesson.xp} XP",
                            onClick = {
                                val beforeLevel = levelForXp(app.store.stats.value.xp).index
                                app.store.saveLessonNote(lesson.id, note)
                                savedNote = note
                                val first = app.store.completeLesson(lesson.id)
                                if (first) {
                                    val afterLevel = levelForXp(app.store.stats.value.xp).index
                                    leveledUpName = if (afterLevel > beforeLevel) {
                                        levelForXp(app.store.stats.value.xp).name
                                    } else null
                                    showXpDialog = true
                                }
                            },
                            enabled = !completed && note.trim().isNotEmpty(),
                            icon = if (completed) Icons.Rounded.CheckCircle else Icons.Rounded.Check,
                            style = if (completed) RastekButtonStyle.Secondary else RastekButtonStyle.Primary,
                            fillWidth = true,
                            height = 56.dp
                        )
                        Spacer(Modifier.height(9.dp))
                        Text(
                            text = when {
                                completed -> "Тренировка уже в твоём пути гения. Заметку можно дополнять в любое время."
                                note.isBlank() -> "Сначала выполни упражнение и запиши результат — хотя бы пару строк."
                                else -> "Нажми, когда выполнишь упражнение: +${lesson.xp} XP и шаг к новому уровню."
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextSecondary,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.W500
                            ),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(18.dp))
                        OrnamentDivider()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Совет: вернись к этой заметке через неделю и сравни, что изменилось в твоём мышлении.",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextMuted,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.W400
                            ),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showXpDialog) {
        val extra = buildString {
            append("«${lesson.title}» — готово. +${lesson.xp} XP начислено.")
            leveledUpName?.let { name ->
                append("\n\nНовый уровень: «$name»! Отличное движение вперёд.")
            }
            if (note.isNotBlank()) {
                append("\n\nЗаметка сохранена — она всегда доступна в этой тренировке.")
            }
        }
        InfoDialog(
            title = "Тренировка пройдена!",
            text = extra,
            confirmLabel = "Отлично",
            onConfirm = { showXpDialog = false },
            icon = Icons.Rounded.EmojiEvents
        )
    }
}

@Composable
private fun PracticeCard(
    exercise: String,
    placeholder: String,
    note: String,
    completed: Boolean,
    onNoteChange: (String) -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0x33F5C26B),
                        Color(0x1A8B7CFF),
                        Color(0x1414161F)
                    )
                )
            )
            .border(1.dp, Gold.copy(alpha = 0.28f), shape)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = null,
                tint = Gold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "ПРАКТИКА",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Gold,
                    letterSpacing = 1.7.sp,
                    fontWeight = FontWeight.W800
                )
            )
            Spacer(Modifier.weight(1f))
            if (completed) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Тренировка пройдена",
                    tint = Mint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(11.dp))
        Text(
            exercise,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 23.sp
            )
        )
        Spacer(Modifier.height(14.dp))
        val inputShape = RoundedCornerShape(16.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 150.dp)
                .clip(inputShape)
                .background(Color.Black.copy(alpha = 0.28f))
                .border(1.dp, Hairline, inputShape)
                .padding(14.dp)
        ) {
            BasicTextField(
                value = note,
                onValueChange = onNoteChange,
                textStyle = TextStyle(
                    fontFamily = Golos,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = TextPrimary
                ),
                cursorBrush = SolidColor(Gold),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 122.dp),
                decorationBox = { innerTextField ->
                    Box {
                        if (note.isEmpty()) {
                            Text(
                                placeholder,
                                style = TextStyle(
                                    fontFamily = Golos,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = TextMuted
                                )
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Заметка сохраняется автоматически",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.W400
                ),
                modifier = Modifier.weight(1f)
            )
            if (note.isNotBlank()) {
                Text(
                    "${note.trim().length} симв.",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W400
                    )
                )
            }
        }
    }
}

@Composable
private fun MissingLesson(onBack: () -> Unit) {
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
                    icon = Icons.Rounded.EmojiEvents,
                    title = "Тренировка не найдена",
                    text = "Возможно, ссылка устарела. Вернись к списку тренировок и выбери другую.",
                    primaryLabel = "Назад",
                    onPrimary = onBack
                )
            }
        }
    }
}
