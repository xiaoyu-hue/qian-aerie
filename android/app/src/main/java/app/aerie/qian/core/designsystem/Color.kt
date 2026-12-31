// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private object Palette {
    val Paper = Color(0xFFFDF9F5)
    val Surface = Color(0xFFF4E8E1)
    val SurfaceElevated = Color(0xFFFAF3EE)
    val ClayRose = Color(0xFF9F5149)
    val ClayRoseLight = Color(0xFFDE9489)
    val OnClayRose = Color(0xFFFFFFFF)
    val OnClayRoseDark = Color(0xFF2A1714)
    val PrimaryContainerLight = Color(0xFFF3DDD7)
    val PrimaryContainerDark = Color(0xFF4A302C)
    val Peach = Color(0xFFE7B7A1)
    val PeachDark = Color(0xFFB98370)
    val Ink = Color(0xFF2E2623)
    val InkDark = Color(0xFFF5EDE8)
    val Muted = Color(0xFF6E625C)
    val MutedDark = Color(0xFFB6A9A2)
    val OutlineLight = Color(0xFFEADDD5)
    val OutlineDark = Color(0xFF3D3430)
    val Charcoal = Color(0xFF1F1B19)
    val CharcoalSurface = Color(0xFF2C2522)
    val CharcoalElevated = Color(0xFF362E2A)
    val Error = Color(0xFFB5433B)
    val ErrorDark = Color(0xFFE07A72)
    val Success = Color(0xFF5C7A5E)
}

data class AerieColorScheme(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val accent: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val error: Color,
    val success: Color,
)

val LightAerieColors = AerieColorScheme(
    background = Palette.Paper,
    surface = Palette.Surface,
    surfaceElevated = Palette.SurfaceElevated,
    primary = Palette.ClayRose,
    onPrimary = Palette.OnClayRose,
    primaryContainer = Palette.PrimaryContainerLight,
    onPrimaryContainer = Palette.Ink,
    accent = Palette.Peach,
    onBackground = Palette.Ink,
    onSurfaceVariant = Palette.Muted,
    outline = Palette.OutlineLight,
    error = Palette.Error,
    success = Palette.Success,
)

val DarkAerieColors = AerieColorScheme(
    background = Palette.Charcoal,
    surface = Palette.CharcoalSurface,
    surfaceElevated = Palette.CharcoalElevated,
    primary = Palette.ClayRoseLight,
    onPrimary = Palette.OnClayRoseDark,
    primaryContainer = Palette.PrimaryContainerDark,
    onPrimaryContainer = Palette.InkDark,
    accent = Palette.PeachDark,
    onBackground = Palette.InkDark,
    onSurfaceVariant = Palette.MutedDark,
    outline = Palette.OutlineDark,
    error = Palette.ErrorDark,
    success = Palette.Success,
)

fun AerieColorScheme.toMaterial3Scheme(isDark: Boolean) = if (isDark) {
    darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = accent,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surface,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        error = error,
    )
} else {
    lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = accent,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surface,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        error = error,
    )
}
