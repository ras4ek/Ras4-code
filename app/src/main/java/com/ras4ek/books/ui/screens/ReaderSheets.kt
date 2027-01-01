package com.ras4ek.books.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.books.data.AppSettings
import com.ras4ek.books.data.Chapter
import com.ras4ek.books.tts.TtsState
import com.ras4ek.books.ui.components.Pill
import com.ras4ek.books.ui.components.RastekButton
import com.ras4ek.books.ui.components.RastekButtonStyle
import com.ras4ek.books.ui.components.openTtsSettings
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.HairlineStrong
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.ReaderPalette
import com.ras4ek.books.ui.theme.ReaderPalettes
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.readerPalette
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.ceil

private val SheetContainerColor = Color(0xFF12141E)

// ---------- Chapters bottom sheet ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSheet(
    chapters: List<Chapter>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetContainerColor,
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Text(
                "СОДЕРЖАНИЕ",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Gold,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Главы",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${chapters.size} ${pluralRu(chapters.size, "глава", "главы", "глав")}",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextSecondary)
                )
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(chapters) { index, ch ->
                    val current = index == currentIndex
                    val minutes = remember(ch.text) { estimateReadingMinutes(ch.text) }
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (current) Gold.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.035f))
                            .border(1.dp, if (current) Gold.copy(alpha = 0.35f) else Hairline, shape)
                            .clickable { onSelect(index) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (current) Gold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                (index + 1).toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = if (current) Gold else TextSecondary,
                                    fontWeight = FontWeight.W700
                                )
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                displayChapterTitle(ch.title.ifBlank { "Глава ${index + 1}" }),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = if (current) Gold else TextPrimary,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "≈ $minutes ${pluralRu(minutes, "минута", "минуты", "минут")} чтения" +
                                    if (current) " · открыта сейчас" else "",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (current) Gold.copy(alpha = 0.8f) else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.W500
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (current) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.AutoStories,
                                contentDescription = "Текущая глава",
                                tint = Gold,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- Text appearance bottom sheet ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activePalette = readerPalette(settings.readerTheme)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetContainerColor,
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            Text(
                "ОФОРМЛЕНИЕ",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Gold,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800
                )
            )
            Spacer(Modifier.height(6.dp))
            Text("Чтение", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))

            // Live preview of the current text settings.
            val previewSettings = settings.copy(fontSize = settings.fontSize.coerceAtMost(22f))
            val previewShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(previewShape)
                    .background(activePalette.bg)
                    .border(1.dp, activePalette.text.copy(alpha = 0.10f), previewShape)
                    .padding(16.dp)
            ) {
                Text(
                    "Ясное мышление начинается с внимания. Читай в том ритме, который удобен именно тебе.",
                    style = readerTextStyle(previewSettings, activePalette)
                )
            }

            Spacer(Modifier.height(18.dp))
            SheetSectionTitle("Тема")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReaderPalettes.forEach { p ->
                    val selected = p.key == settings.readerTheme
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) Gold.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.04f))
                            .border(1.dp, if (selected) Gold.copy(alpha = 0.55f) else Hairline, shape)
                            .clickable { onUpdate { s -> s.copy(readerTheme = p.key) } }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(p.bg)
                                .border(1.dp, p.text.copy(alpha = 0.25f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Aa",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = Lora,
                                    fontWeight = FontWeight.W600,
                                    fontSize = 14.sp,
                                    color = p.text
                                )
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            p.name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (selected) Gold else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.W700 else FontWeight.W500
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            SheetSectionTitle("Шрифт")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill(
                    text = "С засечками · Lora",
                    selected = settings.readerFont == "serif",
                    onClick = { onUpdate { s -> s.copy(readerFont = "serif") } },
                    accent = Gold,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    text = "Без засечек · Golos",
                    selected = settings.readerFont == "sans",
                    onClick = { onUpdate { s -> s.copy(readerFont = "sans") } },
                    accent = Gold,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SheetSectionTitle("Размер текста", Modifier.weight(1f))
                Text(
                    "${settings.fontSize.toInt()} pt",
                    style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W800)
                )
            }
            Slider(
                value = settings.fontSize.coerceIn(14f, 30f),
                onValueChange = { v ->
                    onUpdate { s -> s.copy(fontSize = v.coerceIn(14f, 30f)) }
                },
                valueRange = 14f..30f,
                steps = 15,
                colors = rastekSliderColors()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("14", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
                Spacer(Modifier.weight(1f))
                Text("30", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SheetSectionTitle("Межстрочный интервал", Modifier.weight(1f))
                Text(
                    "${formatPitch(settings.lineHeight)}×",
                    style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W800)
                )
            }
            Slider(
                value = settings.lineHeight.coerceIn(1.25f, 2.1f),
                onValueChange = { v ->
                    onUpdate { s -> s.copy(lineHeight = v.coerceIn(1.25f, 2.1f)) }
                },
                valueRange = 1.25f..2.1f,
                steps = 16,
                colors = rastekSliderColors()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Плотнее", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
                Spacer(Modifier.weight(1f))
                Text("Просторнее", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Настройки применяются сразу и сохраняются для всех книг.",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.W500,
                    lineHeight = 15.sp
                )
            )
        }
    }
}

@Composable
private fun SheetSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(
            color = TextPrimary,
            fontWeight = FontWeight.W700,
            fontSize = 14.5.sp
        ),
        modifier = modifier
    )
}

// ---------- TTS player bottom sheet ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSheet(
    state: TtsState,
    activeForBook: Boolean,
    onConfig: (Float, Float, String, Boolean) -> Unit,
    onTimer: (Int) -> Unit,
    onStartHere: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pitchValue by remember(state.pitch) { mutableFloatStateOf(state.pitch) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.timerEndsAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val timerActive = state.timerEndsAt > now
    val remainingMin = if (timerActive) ceil((state.timerEndsAt - now) / 60000.0).toInt().coerceAtLeast(1) else 0
    val activeTimerBucket = when {
        !timerActive -> 0
        remainingMin <= 5 -> 5
        remainingMin <= 15 -> 15
        remainingMin <= 30 -> 30
        else -> 60
    }
    val speedChips = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetContainerColor,
        contentColor = TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            Text(
                "ОЗВУЧКА",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Gold,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800
                )
            )
            Spacer(Modifier.height(6.dp))
            Text("Плеер и голос", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                if (activeForBook && state.chapterTitle.isNotBlank()) {
                    "Глава ${state.chapterIndex + 1}: ${displayChapterTitle(state.chapterTitle)}"
                } else {
                    "Настройки сохранятся и применятся при запуске озвучки."
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextSecondary,
                    lineHeight = 18.sp
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (!activeForBook) {
                Spacer(Modifier.height(14.dp))
                RastekButton(
                    text = "Слушать с этой главы",
                    onClick = onStartHere,
                    icon = Icons.Rounded.Headphones,
                    fillWidth = true,
                    height = 52.dp
                )
            }

            state.warning?.let { warning ->
                Spacer(Modifier.height(14.dp))
                TtsWarningCard(warning = warning, onOpenSettings = { openTtsSettings(context) })
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SheetSectionTitle("Скорость", Modifier.weight(1f))
                Text(
                    "${formatSpeed(state.speed)}×",
                    style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W800)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                speedChips.forEach { sp ->
                    Pill(
                        text = "${formatSpeed(sp)}×",
                        selected = abs(state.speed - sp) < 0.01f,
                        onClick = { onConfig(sp, pitchValue, state.selectedVoice, state.autoNext) },
                        accent = Gold,
                        compact = true
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SheetSectionTitle("Тон голоса", Modifier.weight(1f))
                Text(
                    formatPitch(pitchValue),
                    style = MaterialTheme.typography.labelMedium.copy(color = Gold, fontWeight = FontWeight.W800)
                )
            }
            Slider(
                value = pitchValue.coerceIn(0.6f, 1.4f),
                onValueChange = { pitchValue = it.coerceIn(0.6f, 1.4f) },
                onValueChangeFinished = {
                    onConfig(state.speed, pitchValue, state.selectedVoice, state.autoNext)
                },
                valueRange = 0.6f..1.4f,
                colors = rastekSliderColors()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Ниже", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
                Spacer(Modifier.weight(1f))
                Text("Выше", style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp))
            }

            Spacer(Modifier.height(10.dp))
            val autoShape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(autoShape)
                    .background(Color.White.copy(alpha = 0.035f))
                    .border(1.dp, Hairline, autoShape)
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Автопереход",
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp)
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "Следующая глава включится сама",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    )
                }
                Switch(
                    checked = state.autoNext,
                    onCheckedChange = { onConfig(state.speed, pitchValue, state.selectedVoice, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Ink,
                        checkedTrackColor = Gold,
                        checkedBorderColor = Gold,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                        uncheckedBorderColor = HairlineStrong
                    )
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SheetSectionTitle("Таймер сна", Modifier.weight(1f))
                Icon(
                    Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 5, 15, 30, 60).forEach { minutes ->
                    Pill(
                        text = if (minutes == 0) "Выкл" else "$minutes мин",
                        selected = activeTimerBucket == minutes,
                        onClick = { onTimer(minutes) },
                        accent = Gold,
                        compact = true,
                        enabled = state.isActive
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (timerActive) {
                    "Озвучка остановится примерно через $remainingMin ${pluralRu(remainingMin, "минуту", "минуты", "минут")}."
                } else if (!state.isActive) {
                    "Таймер доступен, когда озвучка запущена."
                } else {
                    "Таймер выключен. Музыка и книга остановятся сами, когда ты уснёшь."
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            )

            Spacer(Modifier.height(20.dp))
            SheetSectionTitle("Голос")
            Spacer(Modifier.height(3.dp))
            Text(
                "Голоса синтеза речи, установленные на устройстве",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            )
            Spacer(Modifier.height(8.dp))
            if (state.voices.isEmpty()) {
                val hintShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(hintShape)
                        .background(Color.White.copy(alpha = 0.035f))
                        .border(1.dp, Hairline, hintShape)
                        .padding(14.dp)
                ) {
                    Text(
                        "Список голосов появится после первого запуска озвучки. Если русский голос не установлен, приложение подскажет, где его включить.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextSecondary,
                            lineHeight = 18.sp,
                            fontSize = 12.5.sp
                        )
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.voices.forEach { voice ->
                        val selected = voice.name == state.selectedVoice
                        val voiceShape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(voiceShape)
                                .background(if (selected) Gold.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.03f))
                                .border(1.dp, if (selected) Gold.copy(alpha = 0.4f) else Hairline, voiceShape)
                                .clickable {
                                    onConfig(state.speed, pitchValue, voice.name, state.autoNext)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, if (selected) Gold else TextMuted, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(Gold)
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                voice.label,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Скорость и тон меняются сразу, даже во время чтения. Голос переключается со следующей фразы.",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.W500,
                    lineHeight = 15.sp
                )
            )
        }
    }
}

@Composable
private fun TtsWarningCard(warning: String, onOpenSettings: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Gold.copy(alpha = 0.11f))
            .border(1.dp, Gold.copy(alpha = 0.35f), shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                tint = Gold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Голос для озвучки",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = Gold,
                    fontWeight = FontWeight.W700
                )
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            warning,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextPrimary.copy(alpha = 0.9f),
                lineHeight = 19.sp,
                fontSize = 13.sp
            )
        )
        Spacer(Modifier.height(11.dp))
        RastekButton(
            text = "Настройки синтеза речи",
            onClick = onOpenSettings,
            icon = Icons.Rounded.Settings,
            style = RastekButtonStyle.Ghost,
            fillWidth = true,
            height = 42.dp
        )
    }
}

@Composable
private fun rastekSliderColors() = SliderDefaults.colors(
    thumbColor = Gold,
    activeTrackColor = Gold,
    inactiveTrackColor = Color.White.copy(alpha = 0.14f),
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent
)
