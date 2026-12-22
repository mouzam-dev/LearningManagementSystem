package com.mujassir.daura.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Daura's colours that Material has no place for. `Daura.colors` in any screen. */
@Immutable
data class DauraColors(
    val green: Color, val greenDeep: Color, val gold: Color, val goldDeep: Color, val tip: Color, val ink: Color, val canvas: Color,
    val card: Color, val line: Color, val stripe: Color, val muted: Color, val red: Color, val heroTop: Color, val isDark: Boolean,
)

private val Light = DauraColors(
    green = Color(0xFF1F6438), greenDeep = Color(0xFF133C29), gold = Color(0xFFA2761C), goldDeep = Color(0xFF835D18), tip = Color(0xFFCC8700),
    ink = Color(0xFF232930), canvas = Color(0xFFF6F4EF), card = Color.White, line = Color(0xFFE2DCCF), stripe = Color(0xFFEFECE5),
    muted = Color(0xFF6A6C70), red = Color(0xFFC62828), heroTop = Color(0xFF235A3F), isDark = false,
)
private val Dark = DauraColors(
    green = Color(0xFF68BD84), greenDeep = Color(0xFF133C29), gold = Color(0xFFD9AE55), goldDeep = Color(0xFFE4BF71), tip = Color(0xFFFFB329),
    ink = Color(0xFFF2EDE3), canvas = Color.Black, card = Color(0xFF1C1C1B), line = Color(0xFF3C3B37), stripe = Color(0xFF131312),
    muted = Color(0xFFA5A29B), red = Color(0xFFFF7A70), heroTop = Color(0xFF235A3F), isDark = true,
)

private val LocalColors = staticCompositionLocalOf { Light }

object Daura {
    val colors: DauraColors @Composable get() = LocalColors.current
}

private fun scheme(c: DauraColors) = (if (c.isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = c.green,
    onPrimary = if (c.isDark) Color(0xFF06281A) else Color.White,
    primaryContainer = if (c.isDark) Color(0xFF1E4A31) else Color(0xFFD5EADB),
    onPrimaryContainer = if (c.isDark) Color(0xFFCDEBD6) else Color(0xFF0B3A20),
    secondary = c.goldDeep,
    onSecondary = if (c.isDark) Color(0xFF2E1F00) else Color.White,
    secondaryContainer = if (c.isDark) Color(0xFF4A3914) else Color(0xFFF3E6C8),
    onSecondaryContainer = if (c.isDark) Color(0xFFF6E3B8) else Color(0xFF3F2C06),
    tertiary = c.gold,
    onTertiary = if (c.isDark) Color(0xFF2E1F00) else Color.White,
    background = c.canvas,
    onBackground = c.ink,
    surface = c.canvas,
    onSurface = c.ink,
    surfaceVariant = c.stripe,
    onSurfaceVariant = c.muted,
    surfaceTint = c.green,
    surfaceContainerLowest = c.card,
    surfaceContainerLow = c.card,
    surfaceContainer = if (c.isDark) Color(0xFF161615) else Color(0xFFFBFAF7),
    surfaceContainerHigh = c.card,
    surfaceContainerHighest = if (c.isDark) Color(0xFF2A2A28) else Color(0xFFECE8DF),
    outline = if (c.isDark) Color(0xFF6C6A64) else Color(0xFF9A9488),
    outlineVariant = c.line,
    error = c.red,
    onError = if (c.isDark) Color(0xFF3B0500) else Color.White,
)

/** The same colours for what is drawn outside the app's own screens: the widgets. */
object DauraSchemes {
    val light by lazy { scheme(Light) }
    val dark by lazy { scheme(Dark) }
}

private val DauraShapes = Shapes(
    small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp),
)

/** Daura's own colours always: green, brown and red mean something in recitation marks, so the wallpaper's are not used. */
@Composable
fun DauraTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) Dark else Light
    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors), shapes = DauraShapes, content = content)
    }
}
