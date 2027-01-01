package com.ras4ek.books.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.books.ui.components.AmbientBackground
import com.ras4ek.books.ui.components.AppCard
import com.ras4ek.books.ui.components.GeneratedCover
import com.ras4ek.books.ui.components.ProgressBar
import com.ras4ek.books.ui.components.RastekButton
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Surface2
import com.ras4ek.books.ui.theme.TextMuted
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet
import com.ras4ek.books.ui.theme.VioletSoft
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    AmbientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Пропустить",
                    style = MaterialTheme.typography.labelLarge.copy(color = TextSecondary),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onDone)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> OnboardPage(
                        kicker = "ЧИТАЙ",
                        title = "Любая книга —\nв одном месте",
                        text = "Ищи в открытых библиотеках и каталогах, импортируй свои EPUB, FB2, TXT и PDF. Книги сохраняются на телефоне и открываются даже без интернета.",
                        visual = { OnboardVisualRead() }
                    )
                    1 -> OnboardPage(
                        kicker = "СЛУШАЙ",
                        title = "Книги звучат,\nпока ты в пути",
                        text = "Фоновая озвучка с выбором голоса, скоростью, таймером сна и удобным плеером в шторке. Читай глазами или слушай — переключайся в один тап.",
                        visual = { OnboardVisualListen() }
                    )
                    else -> OnboardPage(
                        kicker = "РАЗВИВАЙСЯ",
                        title = "От нуля\nк сильному уму",
                        text = "12 практических тренировок мышления, подборки лучших книг, XP, уровни и серия дней. Начни с книги «Сила ясного мышления» — она уже ждёт в библиотеке.",
                        visual = { OnboardVisualGrow() }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) { i ->
                    val selected = pagerState.currentPage == i
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .height(7.dp)
                            .width(if (selected) 26.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (selected) Gold else Color.White.copy(alpha = 0.18f))
                    )
                }
            }

            val isLast = pagerState.currentPage == 2
            RastekButton(
                text = if (isLast) "Начать путь" else "Далее",
                onClick = {
                    if (isLast) {
                        onDone()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                icon = if (isLast) Icons.Rounded.AutoStories else Icons.Rounded.ArrowForward,
                height = 56.dp
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Rastek Books · читай, слушай, расти",
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun OnboardPage(
    kicker: String,
    title: String,
    text: String,
    visual: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp),
            contentAlignment = Alignment.Center
        ) {
            visual()
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = kicker,
            style = MaterialTheme.typography.labelMedium.copy(
                color = Gold,
                letterSpacing = 2.6.sp,
                fontWeight = FontWeight.W800
            )
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.displayMedium.copy(textAlign = TextAlign.Center),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(color = TextSecondary, lineHeight = 24.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun OnboardVisualRead() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(240.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Violet.copy(alpha = 0.35f), Violet.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
        )
        GeneratedCover(
            title = "Наедине с собой",
            author = "Марк Аврелий",
            modifier = Modifier
                .offset(x = (-86).dp, y = 12.dp)
                .rotate(-9f)
                .width(118.dp)
                .height(170.dp),
            hue = 3,
            radius = 14.dp,
            titleSize = 11.sp
        )
        GeneratedCover(
            title = "Преступление и наказание",
            author = "Фёдор Достоевский",
            modifier = Modifier
                .offset(x = 88.dp, y = 16.dp)
                .rotate(8f)
                .width(118.dp)
                .height(170.dp),
            hue = 2,
            radius = 14.dp,
            titleSize = 11.sp
        )
        GeneratedCover(
            title = "Сила ясного мышления",
            author = "Rastek Books",
            modifier = Modifier
                .width(146.dp)
                .height(210.dp),
            hue = 0,
            radius = 18.dp,
            titleSize = 15.sp
        )
    }
}

@Composable
private fun OnboardVisualListen() {
    val transition = rememberInfiniteTransition(label = "onboardWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing)),
        label = "wavePhase"
    )
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(250.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Gold.copy(alpha = 0.24f), Violet.copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GeneratedCover(
                    title = "Сила ясного мышления",
                    author = "Rastek Books",
                    modifier = Modifier
                        .width(52.dp)
                        .height(74.dp),
                    hue = 0,
                    radius = 10.dp,
                    titleSize = 7.sp,
                    showBrand = false
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Сила ясного мышления",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Глава 1 · Внимание — валюта мышления",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 2
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                val n = 34
                val step = size.width / n
                val barW = step * 0.55f
                for (i in 0 until n) {
                    val v = 0.22f + 0.78f * abs(sin(i * 0.55f + phase)).toFloat()
                    val h = size.height * v
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(GoldBright, Violet)),
                        topLeft = Offset(i * step, (size.height - h) / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            ProgressBar(progress = 0.42f, color = Gold)
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(30.dp)
                )
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(GoldBright, Gold))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF17120A),
                        modifier = Modifier.size(32.dp)
                    )
                }
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardVisualGrow() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(250.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Gold.copy(alpha = 0.22f), Violet.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
        )
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFFDE9E), Gold))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFF231805),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "УРОВЕНЬ 3",
                        style = MaterialTheme.typography.labelSmall.copy(color = Gold, letterSpacing = 1.6.sp)
                    )
                    Text("Эрудит", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "240 XP · до Мастера 160 XP",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            ProgressBar(progress = 0.6f, color = Violet)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStat(Modifier.weight(1f), Icons.Rounded.Psychology, "12", "тренировок")
                MiniStat(Modifier.weight(1f), Icons.Rounded.AutoStories, "16", "книг")
                MiniStat(Modifier.weight(1f), Icons.Rounded.Bolt, "7", "дней серии")
            }
        }
    }
}

@Composable
private fun MiniStat(modifier: Modifier, icon: ImageVector, value: String, label: String) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2.copy(alpha = 0.8f))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null, tint = VioletSoft, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.copy(color = TextPrimary, fontWeight = FontWeight.W800)
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 10.sp),
            maxLines = 1
        )
    }
}
