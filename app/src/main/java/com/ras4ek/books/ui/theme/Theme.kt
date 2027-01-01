package com.ras4ek.books.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.books.R

// ---------- Brand colors ----------

val Ink = Color(0xFF0B0C10)
val InkSoft = Color(0xFF0E1017)
val Surface1 = Color(0xFF14161F)
val Surface2 = Color(0xFF1B1E2A)
val Surface3 = Color(0xFF252A3A)
val Gold = Color(0xFFF5C26B)
val GoldBright = Color(0xFFFFDE9E)
val GoldDeep = Color(0xFFC9933F)
val Violet = Color(0xFF8B7CFF)
val VioletSoft = Color(0xFFB8AEFF)
val VioletDeep = Color(0xFF5B4BDB)
val Mint = Color(0xFF7CE8C1)
val Coral = Color(0xFFFF7A7A)
val Sky = Color(0xFF8AB4F8)
val TextPrimary = Color(0xFFF4F1EA)
val TextSecondary = Color(0xFFA9ACBC)
val TextMuted = Color(0xFF767A8E)
val Hairline = Color(0x1FFFFFFF)
val HairlineStrong = Color(0x33FFFFFF)

// ---------- Fonts ----------

@OptIn(ExperimentalTextApi::class)
private fun golos(weight: FontWeight, wght: Int): Font = Font(
    resId = R.font.golos_text,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(wght))
)

@OptIn(ExperimentalTextApi::class)
private fun lora(weight: FontWeight, wght: Int, italic: Boolean = false): Font = Font(
    resId = if (italic) R.font.lora_italic else R.font.lora,
    weight = weight,
    style = if (italic) FontStyle.Italic else FontStyle.Normal,
    variationSettings = FontVariation.Settings(FontVariation.weight(wght))
)

val Golos: FontFamily = FontFamily(
    golos(FontWeight.W400, 400),
    golos(FontWeight.W500, 500),
    golos(FontWeight.W600, 600),
    golos(FontWeight.W700, 700),
    golos(FontWeight.W800, 800)
)

val Lora: FontFamily = FontFamily(
    lora(FontWeight.W400, 400),
    lora(FontWeight.W500, 500),
    lora(FontWeight.W600, 600),
    lora(FontWeight.W700, 700),
    lora(FontWeight.W400, 400, italic = true),
    lora(FontWeight.W500, 500, italic = true)
)

// ---------- Typography ----------

val RastekTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Lora, fontWeight = FontWeight.W700, fontSize = 38.sp, lineHeight = 44.sp,
        letterSpacing = (-0.6).sp, color = TextPrimary
    ),
    displayMedium = TextStyle(
        fontFamily = Lora, fontWeight = FontWeight.W700, fontSize = 32.sp, lineHeight = 38.sp,
        letterSpacing = (-0.4).sp, color = TextPrimary
    ),
    displaySmall = TextStyle(
        fontFamily = Lora, fontWeight = FontWeight.W700, fontSize = 27.sp, lineHeight = 33.sp,
        letterSpacing = (-0.3).sp, color = TextPrimary
    ),
    headlineLarge = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W800, fontSize = 28.sp, lineHeight = 34.sp,
        letterSpacing = (-0.4).sp, color = TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W800, fontSize = 24.sp, lineHeight = 30.sp,
        letterSpacing = (-0.3).sp, color = TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W700, fontSize = 21.sp, lineHeight = 27.sp,
        letterSpacing = (-0.2).sp, color = TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W700, fontSize = 19.sp, lineHeight = 25.sp,
        color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 22.sp,
        color = TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W600, fontSize = 14.sp, lineHeight = 19.sp,
        color = TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W400, fontSize = 16.sp, lineHeight = 24.sp,
        color = TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W400, fontSize = 14.5.sp, lineHeight = 21.sp,
        color = TextPrimary
    ),
    bodySmall = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W400, fontSize = 13.sp, lineHeight = 18.sp,
        color = TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W600, fontSize = 14.sp, lineHeight = 18.sp,
        letterSpacing = 0.1.sp, color = TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W600, fontSize = 12.sp, lineHeight = 16.sp,
        letterSpacing = 0.2.sp, color = TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = Golos, fontWeight = FontWeight.W600, fontSize = 11.sp, lineHeight = 14.sp,
        letterSpacing = 0.4.sp, color = TextSecondary
    )
)

// Serif text helpers used outside MaterialTheme typography slots.
val SerifDisplay: TextStyle = TextStyle(
    fontFamily = Lora, fontWeight = FontWeight.W700, fontSize = 24.sp, lineHeight = 30.sp,
    letterSpacing = (-0.2).sp, color = TextPrimary
)
val SerifTitle: TextStyle = TextStyle(
    fontFamily = Lora, fontWeight = FontWeight.W600, fontSize = 19.sp, lineHeight = 25.sp,
    color = TextPrimary
)
val SerifItalic: TextStyle = TextStyle(
    fontFamily = Lora, fontWeight = FontWeight.W500, fontStyle = FontStyle.Italic,
    fontSize = 17.sp, lineHeight = 26.sp, color = TextPrimary
)

private val RastekColors = darkColorScheme(
    primary = Gold,
    onPrimary = Ink,
    primaryContainer = GoldDeep,
    onPrimaryContainer = Ink,
    secondary = Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2A2550),
    onSecondaryContainer = VioletSoft,
    tertiary = Mint,
    onTertiary = Ink,
    background = Ink,
    onBackground = TextPrimary,
    surface = Surface1,
    onSurface = TextPrimary,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextSecondary,
    outline = Color(0xFF3B4056),
    outlineVariant = Color(0xFF2A2E40),
    error = Coral,
    onError = Ink,
    scrim = Color(0xCC000000)
)

private val RastekShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun RastekTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RastekColors,
        typography = RastekTypography,
        shapes = RastekShapes,
        content = content
    )
}

// ---------- Reader palettes ----------

data class ReaderPalette(
    val key: String,
    val name: String,
    val bg: Color,
    val bgSoft: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val surface: Color,
    val isLight: Boolean
)

val ReaderPalettes: List<ReaderPalette> = listOf(
    ReaderPalette(
        key = "night", name = "Ночь",
        bg = Color(0xFF0B0C11), bgSoft = Color(0xFF11131B), text = Color(0xFFDAD6CE),
        secondary = Color(0xFF8D8F9C), accent = Gold, surface = Color(0xFF171A24), isLight = false
    ),
    ReaderPalette(
        key = "graphite", name = "Графит",
        bg = Color(0xFF1B1D21), bgSoft = Color(0xFF22252A), text = Color(0xFFC8CBD2),
        secondary = Color(0xFF8B8F99), accent = Color(0xFFF2C879), surface = Color(0xFF2A2E35), isLight = false
    ),
    ReaderPalette(
        key = "sepia", name = "Сепия",
        bg = Color(0xFFF3E7CE), bgSoft = Color(0xFFEDE0C4), text = Color(0xFF3A2E22),
        secondary = Color(0xFF7B6954), accent = Color(0xFF9A6B2F), surface = Color(0xFFE8D9B9), isLight = true
    ),
    ReaderPalette(
        key = "paper", name = "Бумага",
        bg = Color(0xFFFAF8F2), bgSoft = Color(0xFFF3F0E8), text = Color(0xFF1E1F23),
        secondary = Color(0xFF6B6E78), accent = Color(0xFF5B4BDB), surface = Color(0xFFFFFFFF), isLight = true
    )
)

fun readerPalette(key: String): ReaderPalette =
    ReaderPalettes.firstOrNull { it.key == key } ?: ReaderPalettes.first()

// ---------- Cover color palettes ----------

val CoverPalettes: List<List<Color>> = listOf(
    listOf(Color(0xFF261C56), Color(0xFF7C5CFF), Color(0xFFB79CFF)),
    listOf(Color(0xFF0F2C42), Color(0xFF1E88A8), Color(0xFF7CE8E0)),
    listOf(Color(0xFF43192A), Color(0xFFC2455F), Color(0xFFFF9AA8)),
    listOf(Color(0xFF35240C), Color(0xFFC98B2E), Color(0xFFFFD48A)),
    listOf(Color(0xFF0F2E22), Color(0xFF219A72), Color(0xFF9AF0CF)),
    listOf(Color(0xFF28345C), Color(0xFF4E7DE0), Color(0xFFA9C4FF)),
    listOf(Color(0xFF35203F), Color(0xFFA44EC7), Color(0xFFE7B0FF)),
    listOf(Color(0xFF3B1E14), Color(0xFFD06A3F), Color(0xFFFFBE92))
)

fun coverPalette(hue: Int): List<Color> {
    val n = CoverPalettes.size
    val idx = ((hue % n) + n) % n
    return CoverPalettes[idx]
}
