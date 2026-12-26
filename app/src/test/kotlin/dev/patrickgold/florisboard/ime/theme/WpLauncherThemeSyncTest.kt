/*
 * Copyright (C) 2026 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.ime.theme

import androidx.compose.ui.graphics.Color
import dev.patrickgold.florisboard.app.AppTheme
import dev.patrickgold.florisboard.app.apptheme.resolveAppAccentColor
import dev.patrickgold.florisboard.app.apptheme.resolveAppDarkTheme
import dev.patrickgold.florisboard.ime.extension.ExtensionComponentName
import dev.patrickgold.florisboard.ime.extension.extCoreTheme
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.florisboard.lib.snygg.SnyggAnnotationRule
import org.florisboard.lib.snygg.SnyggRule
import org.florisboard.lib.snygg.SnyggSinglePropertySet
import org.florisboard.lib.snygg.SnyggStylesheet
import org.florisboard.lib.snygg.value.SnyggDefinedVarValue
import org.florisboard.lib.snygg.value.SnyggStaticColorValue
import java.io.File
import java.time.LocalTime

class WpLauncherThemeSyncTest : FunSpec({
    val extDir = File("src/main/assets/extensions/io.github.supsm.wp_florisboard/stylesheets")

    test("parseWpThemeCursorRow maps dark/light, defaults blank id, and forces opaque alpha") {
        val emerald = parseWpThemeCursorRow(isDarkInt = 1, accentId = "emerald", accentArgb = 0x00008A00)
        emerald.isDarkTheme.shouldBeTrue()
        emerald.accentColorId shouldBe "emerald"
        emerald.accentColor shouldBe Color(0xFF008A00)
        emerald.accentColorHex() shouldBe "#008A00"

        val lightFallback = parseWpThemeCursorRow(isDarkInt = 0, accentId = "  ", accentArgb = 0x44D80073)
        lightFallback.isDarkTheme.shouldBeFalse()
        lightFallback.accentColorId shouldBe "cobalt"
        lightFallback.accentColor shouldBe Color(0xFFD80073)
        lightFallback.accentColorHex() shouldBe "#D80073"
    }

    test("withWpAccentOverride injects exact pure accent into bundled wp_dark and wp_light stylesheets") {
        val darkSheet = SnyggStylesheet.fromJson(File(extDir, "wp_dark.json").readText()).getOrThrow()
        val lightSheet = SnyggStylesheet.fromJson(File(extDir, "wp_light.json").readText()).getOrThrow()
        val pressedActionRule = SnyggRule.fromOrNull("smartbar-action-key:pressed")!!

        for (pureAccent in listOf(Color(0xFF008A00), Color(0xFFD80073), Color(0xFFFA6800))) {
            val expectedPressed = darkenAccentForPressed(pureAccent)

            val overriddenDark = darkSheet.withWpAccentOverride(pureAccent, isNightTheme = true)
            val darkDefines = overriddenDark.rules[SnyggAnnotationRule.Defines] as SnyggSinglePropertySet
            (darkDefines.properties["--accent-color"] as SnyggStaticColorValue).color shouldBe pureAccent
            (darkDefines.properties["--accent-color-pressed"] as SnyggStaticColorValue).color shouldBe expectedPressed
            (darkDefines.properties["--accent-color-glide"] as SnyggStaticColorValue).color shouldBe pureAccent.copy(alpha = 0.35f)

            val pressedRuleSet = overriddenDark.rules[pressedActionRule] as SnyggSinglePropertySet
            (pressedRuleSet.background as SnyggDefinedVarValue).key shouldBe "--accent-color"
            val roundTripped = SnyggStylesheet.fromJson(overriddenDark.toJson().getOrThrow()).getOrThrow()
            val roundTrippedDefines = roundTripped.rules[SnyggAnnotationRule.Defines] as SnyggSinglePropertySet
            (roundTrippedDefines.properties["--accent-color"] as SnyggStaticColorValue).color shouldBe pureAccent

            val overriddenLight = lightSheet.withWpAccentOverride(pureAccent, isNightTheme = false)
            val lightDefines = overriddenLight.rules[SnyggAnnotationRule.Defines] as SnyggSinglePropertySet
            (lightDefines.properties["--accent-color"] as SnyggStaticColorValue).color shouldBe pureAccent
            (lightDefines.properties["--accent-color-pressed"] as SnyggStaticColorValue).color shouldBe expectedPressed
            (lightDefines.properties["--accent-color-glide"] as SnyggStaticColorValue).color shouldBe pureAccent.copy(alpha = 0.30f)
        }
    }

    test("withWpAccentOverride is a zero-allocation no-op when unspecified or unchanged") {
        val darkSheet = SnyggStylesheet.fromJson(File(extDir, "wp_dark.json").readText()).getOrThrow()
        darkSheet.withWpAccentOverride(Color.Unspecified, isNightTheme = true) shouldBeSameInstanceAs darkSheet
        darkSheet.withWpAccentOverride(Color(0xFF0050EF), isNightTheme = true).let { once ->
            once.withWpAccentOverride(Color(0xFF0050EF), isNightTheme = true) shouldBeSameInstanceAs once
        }
    }

    test("resolveEffectiveThemeMode prioritizes synced WP Launcher theme and falls back locally") {
        val wpLight = WpLauncherThemeState(isDarkTheme = false, accentColorId = "orange", accentColor = Color(0xFFFA6800))
        val wpDark = WpLauncherThemeState(isDarkTheme = true, accentColorId = "crimson", accentColor = Color(0xFFA20025))
        val noon = LocalTime.of(12, 0)
        val sunrise = LocalTime.of(6, 0)
        val sunset = LocalTime.of(18, 0)

        resolveEffectiveThemeMode(
            themeMode = PreferredThemeMode.ALWAYS_NIGHT,
            systemThemeMode = SystemThemeMode.NIGHT,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            localTime = noon,
            syncWithWpLauncher = true,
            wpTheme = wpLight,
        ) shouldBe EffectiveThemeMode.DAY

        resolveEffectiveThemeMode(
            themeMode = PreferredThemeMode.ALWAYS_DAY,
            systemThemeMode = SystemThemeMode.DAY,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            localTime = noon,
            syncWithWpLauncher = true,
            wpTheme = wpDark,
        ) shouldBe EffectiveThemeMode.NIGHT

        resolveEffectiveThemeMode(
            themeMode = PreferredThemeMode.ALWAYS_DAY,
            systemThemeMode = SystemThemeMode.NIGHT,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            localTime = noon,
            syncWithWpLauncher = false,
            wpTheme = wpDark,
        ) shouldBe EffectiveThemeMode.DAY

        resolveEffectiveThemeMode(
            themeMode = PreferredThemeMode.FOLLOW_SYSTEM,
            systemThemeMode = SystemThemeMode.NIGHT,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            localTime = noon,
            syncWithWpLauncher = true,
            wpTheme = null,
        ) shouldBe EffectiveThemeMode.NIGHT
    }

    test("resolveEffectiveThemeName maps legacy defaults to WP themes while preserving custom and preview themes") {
        val customTheme = ExtensionComponentName("com.example.custom", "my_theme")
        val previewTheme = ExtensionComponentName("com.example.custom", "preview_theme")

        resolveEffectiveThemeName(
            themeMode = EffectiveThemeMode.DAY,
            dayThemeId = extCoreTheme("floris_day"),
            nightThemeId = extCoreTheme("floris_night"),
            previewThemeId = null,
            wpSyncActive = true,
            hasWpThemeExtension = true,
        ) shouldBe WP_DAY_THEME_ID

        resolveEffectiveThemeName(
            themeMode = EffectiveThemeMode.NIGHT,
            dayThemeId = extCoreTheme("floris_day"),
            nightThemeId = extCoreTheme("floris_night"),
            previewThemeId = null,
            wpSyncActive = true,
            hasWpThemeExtension = true,
        ) shouldBe WP_NIGHT_THEME_ID

        resolveEffectiveThemeName(
            themeMode = EffectiveThemeMode.NIGHT,
            dayThemeId = extCoreTheme("floris_day"),
            nightThemeId = customTheme,
            previewThemeId = null,
            wpSyncActive = true,
            hasWpThemeExtension = true,
        ) shouldBe customTheme

        resolveEffectiveThemeName(
            themeMode = EffectiveThemeMode.DAY,
            dayThemeId = extCoreTheme("floris_day"),
            nightThemeId = extCoreTheme("floris_night"),
            previewThemeId = previewTheme,
            wpSyncActive = true,
            hasWpThemeExtension = true,
        ) shouldBe previewTheme

        resolveEffectiveThemeName(
            themeMode = EffectiveThemeMode.DAY,
            dayThemeId = extCoreTheme("floris_day"),
            nightThemeId = extCoreTheme("floris_night"),
            previewThemeId = null,
            wpSyncActive = false,
            hasWpThemeExtension = true,
        ) shouldBe extCoreTheme("floris_day")
    }

    test("resolveAppDarkTheme and resolveAppAccentColor mirror WP Launcher in Settings UI") {
        val wpLightMagenta = WpLauncherThemeState(isDarkTheme = false, accentColorId = "magenta", accentColor = Color(0xFFD80073))
        resolveAppDarkTheme(
            theme = AppTheme.DARK,
            systemIsDark = true,
            syncWithWpLauncher = true,
            wpTheme = wpLightMagenta,
        ).shouldBeFalse()
        resolveAppAccentColor(
            userAccent = Color(0xFF008A00),
            systemAccent = Color(0xFF4CAF50),
            syncWithWpLauncher = true,
            wpTheme = wpLightMagenta,
        ) shouldBe Color(0xFFD80073)

        resolveAppDarkTheme(
            theme = AppTheme.DARK,
            systemIsDark = false,
            syncWithWpLauncher = false,
            wpTheme = wpLightMagenta,
        ).shouldBeTrue()
        resolveAppAccentColor(
            userAccent = Color.Unspecified,
            systemAccent = Color(0xFF4CAF50),
            syncWithWpLauncher = true,
            wpTheme = null,
        ) shouldBe Color(0xFF0050EF)
        resolveAppAccentColor(
            userAccent = Color(0xFF008A00),
            systemAccent = Color(0xFF008A00),
            syncWithWpLauncher = false,
            wpTheme = wpLightMagenta,
        ) shouldBe Color(0xFF008A00)
    }
})
