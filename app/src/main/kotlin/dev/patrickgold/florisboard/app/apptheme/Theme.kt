/*
 * Copyright (C) 2021-2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.app.apptheme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import dev.patrickgold.florisboard.app.AppTheme
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.jetpref.datastore.model.collectAsState
import org.florisboard.lib.snygg.color.neutralDynamicColorScheme
import org.florisboard.lib.snygg.color.systemAccentOrDefault

private val Wp81CobaltAccent = Color(0xFF0050EF)

@Composable
fun getColorScheme(
    theme: AppTheme,
): ColorScheme {
    val prefs by FlorisPreferenceStore
    val accentColor by prefs.other.accentColor.collectAsState()
    val rawAccent = systemAccentOrDefault(accentColor)
    val wpAccent = if (accentColor == Color.Unspecified) Wp81CobaltAccent else rawAccent
    val isDark = theme.isDark || theme.isAuto && isSystemInDarkTheme()
    val canvas = if (isDark) Color.Black else Color.White
    val onCanvas = if (isDark) Color.White else Color.Black
    val mutedText = if (isDark) Color(0xFF9E9E9E) else Color(0xFF666666)
    val subtleSurface = if (isDark) Color(0xFF141414) else Color(0xFFF2F2F2)
    val outline = if (isDark) Color(0xFF333333) else Color(0xFFCCCCCC)

    return neutralDynamicColorScheme(
        primary = wpAccent,
        isDark = isDark,
        isAmoled = isDark,
        style = PaletteStyle.TonalSpot,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        modifyColorScheme = { scheme ->
            // 100% Windows Phone 8.1 Metro: pure black/white canvas, pure accent color, zero grey card blobs
            scheme.copy(
                primary = wpAccent,
                onPrimary = Color.White,
                primaryContainer = wpAccent,
                onPrimaryContainer = Color.White,
                secondary = wpAccent,
                onSecondary = Color.White,
                secondaryContainer = subtleSurface,
                onSecondaryContainer = onCanvas,
                tertiary = wpAccent,
                onTertiary = Color.White,
                background = canvas,
                onBackground = onCanvas,
                surface = canvas,
                onSurface = onCanvas,
                surfaceVariant = canvas,
                onSurfaceVariant = mutedText,
                surfaceContainerLowest = canvas,
                surfaceContainerLow = canvas,
                surfaceContainer = canvas,
                surfaceContainerHigh = canvas,
                surfaceContainerHighest = subtleSurface,
                outline = outline,
                outlineVariant = outline,
            )
        },
    )
}

@Composable
fun FlorisAppTheme(
    theme: AppTheme,
    content: @Composable () -> Unit,
) {
    val colorScheme = getColorScheme(theme = theme)

    val darkTheme = theme.isDark || theme.isAuto && isSystemInDarkTheme()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content,
    )
}
