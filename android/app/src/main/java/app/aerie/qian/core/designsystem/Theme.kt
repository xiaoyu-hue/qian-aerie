// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun AerieTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkAerieColors else LightAerieColors
    MaterialTheme(
        colorScheme = colors.toMaterial3Scheme(darkTheme),
        typography = AerieTypography,
        shapes = AerieShapes,
        content = content,
    )
}
