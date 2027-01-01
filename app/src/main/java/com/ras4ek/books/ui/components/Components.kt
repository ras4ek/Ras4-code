package com.ras4ek.books.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.ras4ek.books.data.Book
import com.ras4ek.books.data.OpenResult
import com.ras4ek.books.data.Source
import com.ras4ek.books.ui.LocalRastekApp
import com.ras4ek.books.ui.theme.Coral
import com.ras4ek.books.ui.theme.Gold
import com.ras4ek.books.ui.theme.GoldBright
import com.ras4ek.books.ui.theme.Golos
import com.ras4ek.books.ui.theme.Hairline
import com.ras4ek.books.ui.theme.Ink
import com.ras4ek.books.ui.theme.Lora
import com.ras4ek.books.ui.theme.Mint
import com.ras4ek.books.ui.theme.Sky
import com.ras4ek.books.ui.theme.Surface1
import com.ras4ek.books.ui.theme.Surface3
import com.ras4ek.books.ui.theme.TextPrimary
import com.ras4ek.books.ui.theme.TextSecondary
import com.ras4ek.books.ui.theme.Violet
import com.ras4ek.books.ui.theme.VioletSoft
import com.ras4ek.books.ui.theme.coverPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- Background ----------

@Composable
fun AmbientBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Ink)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF101222), Ink, Color(0xFF090A0E))
                    )
                )
                val r1 = size.width * 0.95f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x3B8B7CFF), Color(0x148B7CFF), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.03f),
                        radius = r1
                    ),
                    radius = r1,
                    center = Offset(size.width * 0.12f, size.height * 0.03f)
                )
                val r2 = size.width * 0.85f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x2AF5C26B), Color(0x0FF5C26B), Color.Transparent),
                        center = Offset(size.width * 0.98f, size.height * 0.38f),
                        radius = r2
                    ),
                    radius = r2,
                    center = Offset(size.width * 0.98f, size.height * 0.38f)
                )
            },
        content = content
    )
}

// ---------- Cards & buttons ----------

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(22.dp),
    color: Color = Surface1.copy(alpha = 0.94f),
    borderColor: Color = Hairline,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val base = modifier
        .clip(shape)
        .background(color)
        .border(1.dp, borderColor, shape)
    val clickable = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Column(modifier = base.then(clickable).padding(contentPadding), content = content)
}

enum class RastekButtonStyle { Primary, Secondary, Ghost }

@Composable
fun RastekButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    style: RastekButtonStyle = RastekButtonStyle.Primary,
    fillWidth: Boolean = true,
    height: Dp = 54.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "btnScale")
    val active = enabled && !loading
    val brush: Brush = when (style) {
        RastekButtonStyle.Primary -> Brush.horizontalGradient(listOf(Color(0xFFFFE3AB), Color(0xFFF5C26B)))
        RastekButtonStyle.Secondary -> Brush.linearGradient(listOf(Color(0x428B7CFF), Color(0x248B7CFF)))
        RastekButtonStyle.Ghost -> Brush.linearGradient(listOf(Color(0x1CFFFFFF), Color(0x0DFFFFFF)))
    }
    val contentColor = when (style) {
        RastekButtonStyle.Primary -> Ink
        RastekButtonStyle.Secondary -> VioletSoft
        RastekButtonStyle.Ghost -> TextPrimary
    }
    val borderColor = when (style) {
        RastekButtonStyle.Primary -> Color.Transparent
        RastekButtonStyle.Secondary -> Violet.copy(alpha = 0.45f)
        RastekButtonStyle.Ghost -> Hairline
    }
    Box(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(RoundedCornerShape(16.dp))
            .background(brush)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = contentColor),
                enabled = active,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.W700,
                    color = contentColor
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    bg: Color = Color.White.copy(alpha = 0.07f),
    borderColor: Color = Hairline,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    accent: Color = Gold,
    compact: Boolean = false,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(50)
    val bg = if (selected) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.055f)
    val border = if (selected) accent.copy(alpha = 0.6f) else Hairline
    val fg = when {
        !enabled -> TextSecondary.copy(alpha = 0.5f)
        selected -> accent
        else -> TextSecondary
    }
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 6.dp else 9.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                color = fg,
                fontWeight = if (selected) FontWeight.W700 else FontWeight.W500,
                fontSize = if (compact) 12.sp else 13.sp
            ),
            maxLines = 1
        )
    }
}

// ---------- Covers ----------

@Composable
fun GeneratedCover(
    title: String,
    author: String,
    modifier: Modifier = Modifier,
    hue: Int = title.hashCode(),
    radius: Dp = 16.dp,
    titleSize: TextUnit = 13.sp,
    showText: Boolean = true,
    showBrand: Boolean = true
) {
    val colors = coverPalette(hue)
    val shape = RoundedCornerShape(radius)
    val pad = (radius.value * 0.7f).coerceIn(6f, 16f).dp
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(colors = listOf(colors[0], colors[1])))
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = size.width * 0.75f,
                center = Offset(size.width * 1.05f, size.height * 0.08f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.02f, size.height * 0.98f)
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.36f)),
                    startY = size.height * 0.42f,
                    endY = size.height
                )
            )
        }
        if (showText) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    Modifier
                        .width((radius.value * 1.8f).coerceAtLeast(14f).dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors[2].copy(alpha = 0.92f))
                )
                Column {
                    Text(
                        text = title,
                        style = TextStyle(
                            fontFamily = Lora,
                            fontWeight = FontWeight.W700,
                            fontSize = titleSize,
                            lineHeight = titleSize * 1.18f,
                            color = Color.White
                        ),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (author.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = author,
                            style = TextStyle(
                                fontFamily = Golos,
                                fontWeight = FontWeight.W500,
                                fontSize = (titleSize.value * 0.7f).coerceAtLeast(8f).sp,
                                lineHeight = (titleSize.value * 0.95f).sp,
                                color = Color.White.copy(alpha = 0.78f)
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (showBrand) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "RASTEK BOOKS",
                            style = TextStyle(
                                fontFamily = Golos,
                                fontWeight = FontWeight.W700,
                                fontSize = 6.5.sp,
                                letterSpacing = 1.2.sp,
                                color = colors[2].copy(alpha = 0.95f)
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookCover(
    book: Book,
    modifier: Modifier = Modifier,
    radius: Dp = 16.dp,
    titleSize: TextUnit = 13.sp
) {
    val shape = RoundedCornerShape(radius)
    val url = book.coverUrl
    if (url.isNullOrBlank()) {
        GeneratedCover(
            title = book.title,
            author = book.author,
            modifier = modifier,
            hue = book.title.hashCode(),
            radius = radius,
            titleSize = titleSize
        )
    } else {
        val context = LocalContext.current
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
            contentDescription = "Обложка «${book.title}»",
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
            loading = {
                GeneratedCover(
                    title = book.title,
                    author = book.author,
                    modifier = Modifier.fillMaxSize(),
                    hue = book.title.hashCode(),
                    radius = radius,
                    titleSize = titleSize
                )
            },
            error = {
                GeneratedCover(
                    title = book.title,
                    author = book.author,
                    modifier = Modifier.fillMaxSize(),
                    hue = book.title.hashCode(),
                    radius = radius,
                    titleSize = titleSize
                )
            }
        )
    }
}

@Composable
fun BookCoverShadowed(
    book: Book,
    modifier: Modifier = Modifier,
    radius: Dp = 16.dp,
    titleSize: TextUnit = 13.sp
) {
    Box(
        modifier = modifier.shadow(
            elevation = 18.dp,
            shape = RoundedCornerShape(radius),
            ambientColor = Color.Black,
            spotColor = Violet.copy(alpha = 0.5f)
        )
    ) {
        BookCover(book = book, modifier = Modifier.fillMaxSize(), radius = radius, titleSize = titleSize)
    }
}

// ---------- Badges, progress ----------

fun sourceColor(source: Source): Color = when (source) {
    Source.GUTENDEX -> Mint
    Source.WIKISOURCE -> Gold
    Source.ARCHIVE -> VioletSoft
    Source.GOOGLE -> Sky
    Source.OPENLIBRARY -> Color(0xFF9EE07A)
    Source.LOCAL -> Coral
    Source.BUILTIN -> Gold
}

@Composable
fun SourceBadge(source: Source, modifier: Modifier = Modifier, suffix: String? = null) {
    val color = sourceColor(source)
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.26f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = if (suffix != null) "${source.label} · $suffix" else source.label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = color,
                fontWeight = FontWeight.W700,
                letterSpacing = 0.1.sp
            ),
            maxLines = 1
        )
    }
}

@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Gold,
    trackColor: Color = Color.White.copy(alpha = 0.09f),
    height: Dp = 6.dp
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(450),
        label = "progressBar"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        if (p > 0.004f) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(p)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.8f), color)))
            )
        }
    }
}

@Composable
fun SkeletonBox(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
    Box(modifier.clip(shape).background(Color.White.copy(alpha = alpha * 0.15f)))
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(color = Gold, fontSize = 13.sp)
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Violet.copy(alpha = 0.28f), Gold.copy(alpha = 0.12f))
                    )
                )
                .border(1.dp, Hairline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary), textAlign = TextAlign.Center)
        if (primaryLabel != null && onPrimary != null) {
            Spacer(Modifier.height(22.dp))
            RastekButton(primaryLabel, onPrimary, fillWidth = true)
        }
        if (secondaryLabel != null && onSecondary != null) {
            Spacer(Modifier.height(10.dp))
            RastekButton(secondaryLabel, onSecondary, style = RastekButtonStyle.Secondary, fillWidth = true)
        }
    }
}

// ---------- Dialogs ----------

@Composable
fun InfoDialog(
    title: String,
    text: String,
    confirmLabel: String = "Понятно",
    onConfirm: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    icon: ImageVector? = null,
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = { if (onDismiss != null) onDismiss() else onConfirm() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Surface1)
                    .border(1.dp, Hairline, RoundedCornerShape(26.dp))
                    .padding(22.dp)
            ) {
                if (icon != null) {
                    Box(
                        Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Gold.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary))
                Spacer(Modifier.height(20.dp))
                if (extraLabel != null && onExtra != null) {
                    RastekButton(extraLabel, onExtra, style = RastekButtonStyle.Secondary, fillWidth = true, height = 50.dp)
                    Spacer(Modifier.height(10.dp))
                }
                RastekButton(confirmLabel, onConfirm, fillWidth = true, height = 50.dp)
            }
        }
    }
}

@Composable
fun BusyDialog(title: String, message: String, onCancel: (() -> Unit)? = null) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Surface1)
                    .border(1.dp, Hairline, RoundedCornerShape(26.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(Violet.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = Gold,
                        strokeWidth = 2.5.dp
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message.ifBlank { "Подожди немного…" },
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                    textAlign = TextAlign.Center
                )
                if (onCancel != null) {
                    Spacer(Modifier.height(18.dp))
                    RastekButton("Отмена", onCancel, style = RastekButtonStyle.Ghost, fillWidth = true, height = 46.dp)
                }
            }
        }
    }
}

// ---------- Helpers ----------

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun openExternal(context: Context, url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = try {
        Uri.parse(url)
    } catch (e: Exception) {
        return false
    }
    return try {
        val customTabs = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()
        customTabs.launchUrl(context, uri)
        true
    } catch (e: Exception) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e2: Exception) {
            false
        }
    }
}

fun openTtsSettings(context: Context) {
    val candidates = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_SETTINGS)
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
    }
}

fun openAppNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

fun queryDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx) else null
            } else null
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
fun rememberNotificationPermissionRequester(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun rememberFileImporter(
    onBusy: (String?) -> Unit,
    onReady: (OpenResult.Ready) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val app = LocalRastekApp.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onBusy("Читаем файл и готовим книгу…")
            try {
                val name = queryDisplayName(context, uri)
                val mime = try {
                    context.contentResolver.getType(uri)
                } catch (e: Exception) {
                    null
                }
                val res = withContext(Dispatchers.IO) {
                    app.repository.importFromUri(uri, name, mime) { }
                }
                onBusy(null)
                when (res) {
                    is OpenResult.Ready -> onReady(res)
                    is OpenResult.External -> onError(res.message)
                }
            } catch (e: CancellationException) {
                onBusy(null)
                throw e
            } catch (e: Exception) {
                onBusy(null)
                onError(e.message ?: "Не удалось импортировать файл")
            }
        }
    }
    return {
        try {
            launcher.launch(arrayOf("*/*"))
        } catch (e: Exception) {
            onError("Не удалось открыть выбор файла")
        }
    }
}

// Decorative divider with a small diamond in the middle.
@Composable
fun OrnamentDivider(modifier: Modifier = Modifier, color: Color = Gold) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, color.copy(alpha = 0.35f))))
        )
        Box(
            Modifier
                .padding(horizontal = 10.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.75f))
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        )
    }
}

@Suppress("unused")
private val cardStrokeUnused = BorderStroke(1.dp, Hairline)
@Suppress("unused")
private val surfaceUnused = Surface3
@Suppress("unused")
private val goldBrightUnused = GoldBright
@Suppress("unused")
private val goldUnused = Gold
