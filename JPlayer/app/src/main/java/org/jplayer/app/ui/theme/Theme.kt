package org.jplayer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.jplayer.core.AppSettings

val JpBlack = Color(0xFF000000)
val JpSurface = Color(0xFF121212)
val JpSurfaceAlt = Color(0xFF1C1C1C)
val JpAccent = Color(0xFF3DDC97)
val JpAccentDim = Color(0xFF1F8A62)
val JpText = Color(0xFFF2F2F2)
val JpMuted = Color(0xFFB0B0B0)
val JpDanger = Color(0xFFFF6B6B)
val JpNew = Color(0xFFFFC107)

data class JpColors(
    val background: Color,
    val surface: Color,
    val text: Color,
    val accent: Color,
)

val LocalJpColors = staticCompositionLocalOf {
    JpColors(JpBlack, JpSurface, JpText, JpAccent)
}

fun accentColor(name: String): Color = when (name) {
    "BLUE" -> Color(0xFF4FC3F7)
    "AMBER" -> Color(0xFFFFC107)
    "ROSE" -> Color(0xFFFF8A80)
    else -> Color(0xFF3DDC97)
}

@Composable
fun JPlayerTheme(settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val accent = accentColor(settings.accent)
    val colors = when (settings.theme) {
        "LIGHT" -> JpColors(Color(0xFFF4F4F4), Color.White, Color(0xFF161616), accent)
        "AMOLED" -> JpColors(Color.Black, Color.Black, JpText, accent)
        else -> JpColors(Color(0xFF0E0E0E), JpSurface, JpText, accent)
    }
    val scheme = if (settings.theme == "LIGHT") {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            background = colors.background,
            surface = colors.surface,
            onBackground = colors.text,
            onSurface = colors.text,
        )
    } else {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent,
            background = colors.background,
            surface = colors.surface,
            onBackground = colors.text,
            onSurface = colors.text,
            surfaceVariant = JpSurfaceAlt,
            onSurfaceVariant = JpMuted,
            error = JpDanger,
        )
    }
    CompositionLocalProvider(LocalJpColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
