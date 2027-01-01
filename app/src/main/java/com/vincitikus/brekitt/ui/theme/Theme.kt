package com.vincitikus.brekitt.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.vincitikus.brekitt.data.settings.AppTheme
import com.vincitikus.brekitt.ui.components.StickScrolling

/** One theme's colours: the ground from dark to light, the main colour, two that go with it, and text. */
class Palette(
    val night: Color, val panel: Color, val panelHigh: Color, val outline: Color,
    val accent: Color, val highlight: Color, val third: Color, val text: Color, val textDim: Color,
    /** The four colours of the moving background, and how strongly each shows. */
    val waves: List<Pair<Color, Float>>,
)

/** The yellow of the app logo leads in every theme. */
private val LogoYellow = Color(0xFFFFC933)

val AppTheme.palette: Palette
    get() = when (this) {
        AppTheme.Navy -> NavyPalette
        AppTheme.Black -> BlackPalette
        AppTheme.Teal -> TealPalette
    }

private val NavyPalette = Palette(
    night = Color(0xFF0E1024), panel = Color(0xFF1B1F3B), panelHigh = Color(0xFF2A3058), outline = Color(0xFF3C4374),
    accent = LogoYellow, highlight = Color(0xFFC4A1FF), third = Color(0xFF5CD6C0), text = Color(0xFFF7F4E9), textDim = Color(0xFFA9ADCB),
    waves = listOf(Color(0xFF8F6BFF) to 1f, Color(0xFF3D55D6) to 0.95f, Color(0xFF3FB8AE) to 0.62f, LogoYellow to 0.34f),
)
private val BlackPalette = Palette(
    night = Color(0xFF0C0C0D), panel = Color(0xFF18181A), panelHigh = Color(0xFF262629), outline = Color(0xFF3D3D42),
    accent = LogoYellow, highlight = Color(0xFFFFF0C2), third = Color(0xFFFF9F43), text = Color(0xFFF7F5F0), textDim = Color(0xFFA3A09A),
    waves = listOf(LogoYellow to 0.72f, Color(0xFF5B4A1C) to 0.9f, Color(0xFFFF9F43) to 0.5f, Color(0xFF3A3A40) to 1f),
)
private val TealPalette = Palette(
    night = Color(0xFF07171B), panel = Color(0xFF0F272D), panelHigh = Color(0xFF19393F), outline = Color(0xFF29535B),
    accent = LogoYellow, highlight = Color(0xFF4FE3C1), third = Color(0xFFFF8A5C), text = Color(0xFFF1F7F2), textDim = Color(0xFF93B0B0),
    waves = listOf(Color(0xFF4FE3C1) to 0.72f, Color(0xFF137C86) to 1f, Color(0xFF2FA7A0) to 0.9f, LogoYellow to 0.26f),
)

/** The colours of the theme in use. Whatever reads them is drawn again when the theme changes, so never keep one in a constant. */
object Neon {
    var palette by mutableStateOf(NavyPalette)
        internal set

    val Night get() = palette.night
    val Panel get() = palette.panel
    val PanelHigh get() = palette.panelHigh
    val Accent get() = palette.accent
    val Highlight get() = palette.highlight
    val Third get() = palette.third
    val Text get() = palette.text
    val TextDim get() = palette.textDim
    val Success = Color(0xFF3DF5A0)
    val Error = Color(0xFFFF5470)

    val Stripe get() = Brush.horizontalGradient(listOf(Accent, Highlight))
}

private fun Palette.scheme() = darkColorScheme(
    primary = accent,
    onPrimary = night,
    secondary = highlight,
    onSecondary = night,
    tertiary = third,
    background = night,
    onBackground = text,
    surface = panel,
    onSurface = text,
    surfaceVariant = panelHigh,
    onSurfaceVariant = textDim,
    surfaceContainer = panel,
    surfaceContainerHigh = panelHigh,
    surfaceContainerHighest = panelHigh,
    error = Neon.Error,
    outline = outline,
)

private val Base = Typography()
private val Display = FontFamily.SansSerif

private val AppTypography = Base.copy(
    headlineLarge = Base.headlineLarge.copy(fontFamily = Display, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp),
    headlineMedium = Base.headlineMedium.copy(fontFamily = Display, fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
)

val CaptionStyle get() = TextStyle(fontSize = 12.sp, color = Neon.TextDim)

/** How much larger or smaller than usual text is, by the Text Size setting. */
val LocalTextScale = staticCompositionLocalOf { 1f }

/** This size with the Text Size setting applied, for text that uses none of the theme's styles. */
val TextUnit.scaled: TextUnit @Composable get() = this * LocalTextScale.current

@Composable
fun BrekittTheme(textPercent: Int = 100, theme: AppTheme = AppTheme.Navy, content: @Composable () -> Unit) {
    val palette = theme.palette
    if (Neon.palette !== palette) Neon.palette = palette
    val scheme = remember(palette) { palette.scheme() }
    val factor = textPercent.coerceIn(70, 160) / 100f
    val typography = remember(textPercent) { AppTypography.scaled(factor) }
    MaterialTheme(colorScheme = scheme, typography = typography) {
        // Screens draw straight onto the night background, so text defaults to the light colour.
        CompositionLocalProvider(LocalContentColor provides Neon.Text, LocalTextScale provides factor) { StickScrolling(content) }
    }
}

/** Every text style of the app, larger or smaller by [factor]. Popups follow, since they read the same styles. */
private fun Typography.scaled(factor: Float): Typography {
    if (factor == 1f) return this
    fun TextStyle.sized() = copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)
    return copy(
        displayLarge = displayLarge.sized(), displayMedium = displayMedium.sized(), displaySmall = displaySmall.sized(),
        headlineLarge = headlineLarge.sized(), headlineMedium = headlineMedium.sized(), headlineSmall = headlineSmall.sized(),
        titleLarge = titleLarge.sized(), titleMedium = titleMedium.sized(), titleSmall = titleSmall.sized(),
        bodyLarge = bodyLarge.sized(), bodyMedium = bodyMedium.sized(), bodySmall = bodySmall.sized(),
        labelLarge = labelLarge.sized(), labelMedium = labelMedium.sized(), labelSmall = labelSmall.sized(),
    )
}
