package com.varkula.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.varkula.app.model.ActiveTheme
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.ThemeChoice
import com.varkula.app.model.ThemePalette
import com.varkula.app.model.parseHexColor
import com.varkula.app.model.resolveActiveTheme
import com.varkula.app.model.themePalette

/** Цвета для превью темы в списке «Темы». */
data class ThemeSwatch(val background: Color, val card: Color, val accent: Color)

private data class ExtraColors(val success: Color, val accentBright: Color)

private val LocalExtra = staticCompositionLocalOf {
    ExtraColors(Color(0xFF3FB950), Color(0xFFFF6B6B))
}

/** Зелёный «работает» — свой в каждой теме, чтобы читался на любом фоне. */
val SuccessColor: Color
    @Composable get() = LocalExtra.current.success

/** Яркий вариант акцента для звёздочек и второстепенных акцентов. */
val AccentBright: Color
    @Composable get() = LocalExtra.current.accentBright

private fun varkulaDarkScheme(
    background: Color,
    surface: Color,
    card: Color,
    field: Color,
    line: Color,
    outline: Color,
    accent: Color,
    accentBright: Color,
    soft: Color,
    softStrong: Color,
    text: Color,
    muted: Color,
): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = softStrong,
    onPrimaryContainer = accentBright,
    inversePrimary = accent,
    secondary = accentBright,
    onSecondary = Color(0xFF1A0A0B),
    secondaryContainer = soft,
    onSecondaryContainer = text,
    tertiary = accentBright,
    onTertiary = Color(0xFF1A0A0B),
    tertiaryContainer = softStrong,
    onTertiaryContainer = accentBright,
    background = background,
    onBackground = text,
    surface = surface,
    onSurface = text,
    surfaceVariant = field,
    onSurfaceVariant = muted,
    surfaceTint = accent,
    inverseSurface = text,
    inverseOnSurface = surface,
    error = accentBright,
    onError = Color(0xFF1A0607),
    errorContainer = softStrong,
    onErrorContainer = Color(0xFFFFDAD6),
    outline = outline,
    outlineVariant = line,
    scrim = Color.Black,
    surfaceBright = card,
    surfaceContainer = card,
    surfaceContainerHigh = card,
    surfaceContainerHighest = field,
    surfaceContainerLow = surface,
    surfaceContainerLowest = background,
    surfaceDim = background,
)

// Чёрно-красная — палитра исходного макета: фон #0B0B0F, карточка #1B1B22, акцент #E5484D.
private val BlackRedScheme = varkulaDarkScheme(
    background = Color(0xFF0B0B0F),
    surface = Color(0xFF131318),
    card = Color(0xFF1B1B22),
    field = Color(0xFF23232C),
    line = Color(0xFF2A2A34),
    outline = Color(0xFF3E3E4A),
    accent = Color(0xFFE5484D),
    accentBright = Color(0xFFFF6B6B),
    soft = Color(0xFF2A1215),
    softStrong = Color(0xFF3B161A),
    text = Color(0xFFF3F3F5),
    muted = Color(0xFF9A9AA6),
)

private val DarkScheme = varkulaDarkScheme(
    background = Color(0xFF0F1115),
    surface = Color(0xFF13161B),
    card = Color(0xFF1C2028),
    field = Color(0xFF232833),
    line = Color(0xFF2A303C),
    outline = Color(0xFF3C4554),
    accent = Color(0xFF8B94A7),
    accentBright = Color(0xFFC0C8D8),
    soft = Color(0xFF232A36),
    softStrong = Color(0xFF2C3545),
    text = Color(0xFFECEFF4),
    muted = Color(0xFF8B94A7),
)

private val BlueScheme = varkulaDarkScheme(
    background = Color(0xFF0A0F1C),
    surface = Color(0xFF0E1526),
    card = Color(0xFF141D33),
    field = Color(0xFF19243F),
    line = Color(0xFF1F2B47),
    outline = Color(0xFF2E4066),
    accent = Color(0xFF3B82F6),
    accentBright = Color(0xFF60A5FA),
    soft = Color(0xFF12203D),
    softStrong = Color(0xFF1A2C50),
    text = Color(0xFFEAF0FF),
    muted = Color(0xFF8FA1C7),
)

private val GreenScheme = varkulaDarkScheme(
    background = Color(0xFF0A120D),
    surface = Color(0xFF0D1811),
    card = Color(0xFF14251A),
    field = Color(0xFF193021),
    line = Color(0xFF1E3626),
    outline = Color(0xFF2C4D37),
    accent = Color(0xFF3FB950),
    accentBright = Color(0xFF56D364),
    soft = Color(0xFF132A1B),
    softStrong = Color(0xFF1A3824),
    text = Color(0xFFEAF5ED),
    muted = Color(0xFF8FA898),
)

private val PurpleScheme = varkulaDarkScheme(
    background = Color(0xFF100B1A),
    surface = Color(0xFF140E20),
    card = Color(0xFF1E1530),
    field = Color(0xFF261B3D),
    line = Color(0xFF2E2246),
    outline = Color(0xFF443164),
    accent = Color(0xFFA855F7),
    accentBright = Color(0xFFC084FC),
    soft = Color(0xFF221636),
    softStrong = Color(0xFF2C1D47),
    text = Color(0xFFF3ECFF),
    muted = Color(0xFFA093BA),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFE5484D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF9D7D7),
    onPrimaryContainer = Color(0xFFC93C42),
    inversePrimary = Color(0xFFFFB4B4),
    secondary = Color(0xFFC93C42),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFCE8E8),
    onSecondaryContainer = Color(0xFF1A1A1F),
    tertiary = Color(0xFFC93C42),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF9D7D7),
    onTertiaryContainer = Color(0xFF9E2A30),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF1A1A1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1A1F),
    surfaceVariant = Color(0xFFEFEFF3),
    onSurfaceVariant = Color(0xFF6B6B76),
    surfaceTint = Color(0xFFE5484D),
    inverseSurface = Color(0xFF1A1A1F),
    inverseOnSurface = Color(0xFFF5F5F7),
    error = Color(0xFFC93C42),
    onError = Color.White,
    errorContainer = Color(0xFFF9D7D7),
    onErrorContainer = Color(0xFF7A1F24),
    outline = Color(0xFFC9C9D2),
    outlineVariant = Color(0xFFE2E2E8),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEFEFF3),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainerLowest = Color.White,
    surfaceDim = Color(0xFFEFEFF3),
)

private fun schemeFor(theme: ThemeChoice): ColorScheme = when (theme) {
    ThemeChoice.BLACK_RED -> BlackRedScheme
    ThemeChoice.DARK -> DarkScheme
    ThemeChoice.BLUE -> BlueScheme
    ThemeChoice.GREEN -> GreenScheme
    ThemeChoice.PURPLE -> PurpleScheme
    ThemeChoice.LIGHT -> LightScheme
}

private fun extraFor(theme: ThemeChoice): ExtraColors = when (theme) {
    ThemeChoice.BLACK_RED -> ExtraColors(Color(0xFF3FB950), Color(0xFFFF6B6B))
    ThemeChoice.DARK -> ExtraColors(Color(0xFF3FB950), Color(0xFFC0C8D8))
    ThemeChoice.BLUE -> ExtraColors(Color(0xFF3FB950), Color(0xFF60A5FA))
    ThemeChoice.GREEN -> ExtraColors(Color(0xFF56D364), Color(0xFF56D364))
    ThemeChoice.PURPLE -> ExtraColors(Color(0xFF3FB950), Color(0xFFC084FC))
    ThemeChoice.LIGHT -> ExtraColors(Color(0xFF1F883D), Color(0xFFC93C42))
}

fun themeSwatch(theme: ThemeChoice): ThemeSwatch = when (theme) {
    ThemeChoice.BLACK_RED -> ThemeSwatch(Color(0xFF0B0B0F), Color(0xFF1B1B22), Color(0xFFE5484D))
    ThemeChoice.DARK -> ThemeSwatch(Color(0xFF0F1115), Color(0xFF1C2028), Color(0xFF8B94A7))
    ThemeChoice.BLUE -> ThemeSwatch(Color(0xFF0A0F1C), Color(0xFF141D33), Color(0xFF3B82F6))
    ThemeChoice.GREEN -> ThemeSwatch(Color(0xFF0A120D), Color(0xFF14251A), Color(0xFF3FB950))
    ThemeChoice.PURPLE -> ThemeSwatch(Color(0xFF100B1A), Color(0xFF1E1530), Color(0xFFA855F7))
    ThemeChoice.LIGHT -> ThemeSwatch(Color(0xFFF5F5F7), Color(0xFFFFFFFF), Color(0xFFE5484D))
}

/** Свотч своей темы для списка «Мои темы»: фон, карточка и акцент. */
fun customThemeSwatch(theme: CustomTheme): ThemeSwatch = ThemeSwatch(
    hexToColor(theme.background, 0xFF000000),
    hexToColor(theme.card, 0xFF1A1A1A),
    hexToColor(theme.accent, 0xFF808080),
)

/** Цвет из строки #RRGGBB; запасной — если строка вдруг испорчена. */
internal fun hexToColor(hex: String, fallback: Long): Color = Color(parseHexColor(hex) ?: fallback)

/** Схема Material из палитры своей темы: те же роли, что у встроенных, но из пяти цветов человека. */
private fun customScheme(p: ThemePalette): ColorScheme {
    val background = hexToColor(p.background, 0xFF000000)
    val surface = hexToColor(p.surface, 0xFF121212)
    val card = hexToColor(p.card, 0xFF1A1A1A)
    val field = hexToColor(p.field, 0xFF222222)
    val line = hexToColor(p.line, 0xFF333333)
    val outline = hexToColor(p.outline, 0xFF444444)
    val accent = hexToColor(p.accent, 0xFF888888)
    val accentBright = hexToColor(p.accentBright, 0xFFFF6B6B)
    val soft = hexToColor(p.soft, 0xFF2A1215)
    val softStrong = hexToColor(p.softStrong, 0xFF3B161A)
    val text = hexToColor(p.text, 0xFFFFFFFF)
    val muted = hexToColor(p.muted, 0xFF999999)
    val onAccent = hexToColor(p.onAccent, 0xFFFFFFFF)
    val base = if (p.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = softStrong,
        onPrimaryContainer = accentBright,
        inversePrimary = accent,
        secondary = accentBright,
        onSecondary = onAccent,
        secondaryContainer = soft,
        onSecondaryContainer = text,
        tertiary = accentBright,
        onTertiary = onAccent,
        tertiaryContainer = softStrong,
        onTertiaryContainer = accentBright,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = field,
        onSurfaceVariant = muted,
        surfaceTint = accent,
        inverseSurface = text,
        inverseOnSurface = surface,
        error = if (p.isDark) accentBright else Color(0xFFC93C42),
        onError = if (p.isDark) onAccent else Color.White,
        errorContainer = softStrong,
        onErrorContainer = if (p.isDark) Color(0xFFFFDAD6) else text,
        outline = outline,
        outlineVariant = line,
        scrim = Color.Black,
        surfaceBright = card,
        surfaceContainer = card,
        surfaceContainerHigh = card,
        surfaceContainerHighest = field,
        surfaceContainerLow = surface,
        surfaceContainerLowest = background,
        surfaceDim = background,
    )
}

@Composable
fun VarkulaTheme(
    theme: ThemeChoice = ThemeChoice.BLACK_RED,
    followSystem: Boolean = true,
    customTheme: CustomTheme? = null,
    content: @Composable () -> Unit,
) {
    val active = resolveActiveTheme(theme, customTheme, followSystem, isSystemInDarkTheme())
    val palette = (active as? ActiveTheme.Custom)?.let { themePalette(it.theme) }
    val scheme = if (palette != null) customScheme(palette) else schemeFor((active as ActiveTheme.BuiltIn).choice)
    val extra = when {
        palette != null -> ExtraColors(hexToColor(palette.success, 0xFF3FB950), hexToColor(palette.accentBright, 0xFFFF6B6B))
        else -> extraFor((active as ActiveTheme.BuiltIn).choice)
    }
    val dark = palette?.isDark ?: (active as ActiveTheme.BuiltIn).choice.isDark
    val view = LocalView.current
    // Статус-бар и навигационная панель следуют теме: в тёмных — тёмный фон и светлые значки.
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = scheme.background.toArgb()
            window.navigationBarColor = scheme.background.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(
            colorScheme = scheme,
            content = content,
        )
    }
}
