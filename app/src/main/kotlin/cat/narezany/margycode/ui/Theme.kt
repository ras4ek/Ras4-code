package cat.narezany.margycode.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import cat.narezany.margycode.data.Prefs

// Ras4.Code accent: neon mint-cyan.
val Ras4Accent = Color(0xFF5EEAD4)

private val Light = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color.White,
    primaryContainer = Color(0xFFA7F3EA), onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A6360), secondaryContainer = Color(0xFFCCE8E4), onSecondaryContainer = Color(0xFF051F1D),
    tertiary = Color(0xFF4B607C), tertiaryContainer = Color(0xFFD3E4FF), onTertiaryContainer = Color(0xFF071D34),
    background = Color(0xFFF7FAF9), onBackground = Color(0xFF151D1B),
    surface = Color(0xFFF7FAF9), onSurface = Color(0xFF151D1B),
    surfaceVariant = Color(0xFFDDE5E2), onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F5F3),
    surfaceContainer = Color(0xFFEAF0EE), surfaceContainerHigh = Color(0xFFE4EAE8),
    surfaceContainerHighest = Color(0xFFDFE5E3),
)
private val Dark = darkColorScheme(
    primary = Ras4Accent, onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048), onPrimaryContainer = Color(0xFFA7F3EA),
    secondary = Color(0xFFB0CCC7), secondaryContainer = Color(0xFF324B47), onSecondaryContainer = Color(0xFFCCE8E4),
    tertiary = Color(0xFFB3C8E8), tertiaryContainer = Color(0xFF334863), onTertiaryContainer = Color(0xFFD3E4FF),
    background = Color(0xFF0B0F0E), onBackground = Color(0xFFE1E6E4),
    surface = Color(0xFF0B0F0E), onSurface = Color(0xFFE1E6E4),
    surfaceVariant = Color(0xFF3F4946), onSurfaceVariant = Color(0xFFBFC9C5),
    surfaceContainerLowest = Color(0xFF060909), surfaceContainerLow = Color(0xFF121716),
    surfaceContainer = Color(0xFF161C1A), surfaceContainerHigh = Color(0xFF202725),
    surfaceContainerHighest = Color(0xFF2A3230),
)
// Pure #000000 everywhere: AMOLED pixels switch off completely.
private val Amoled = darkColorScheme(
    primary = Ras4Accent, onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF0B3B35), onPrimaryContainer = Color(0xFFB8FFF5),
    secondary = Color(0xFF9FD8CF), secondaryContainer = Color(0xFF11302C), onSecondaryContainer = Color(0xFFD0F6F0),
    tertiary = Color(0xFFB9C8FF), tertiaryContainer = Color(0xFF1C2A52), onTertiaryContainer = Color(0xFFDDE4FF),
    background = Color.Black, onBackground = Color(0xFFE8ECEB),
    surface = Color.Black, onSurface = Color(0xFFE8ECEB),
    surfaceVariant = Color(0xFF191B1E), onSurfaceVariant = Color(0xFF9BA3A8),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF08090A),
    surfaceContainer = Color(0xFF0E0F11), surfaceContainerHigh = Color(0xFF141518),
    surfaceContainerHighest = Color(0xFF1B1C20),
    outline = Color(0xFF3D4046), outlineVariant = Color(0xFF222428),
    error = Color(0xFFFF8A8A), onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF3A1414), onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun Ras4Theme(prefs: Prefs, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (prefs.theme) {
        "light" -> false
        "dark", "amoled" -> true
        else -> systemDark
    }
    val context = LocalContext.current
    val colours = when {
        prefs.theme == "amoled" -> Amoled
        prefs.dynamic && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = colours, content = content)
}
