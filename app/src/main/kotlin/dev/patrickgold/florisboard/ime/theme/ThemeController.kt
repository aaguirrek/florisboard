/*
 * Copyright (C) 2020-2026 The FlorisBoard Contributors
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

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.ime.extension.ExtensionComponentName
import dev.patrickgold.florisboard.ime.extension.ExtensionController
import dev.patrickgold.florisboard.ime.extension.ThemeExtension
import dev.patrickgold.florisboard.ime.extension.extCoreTheme
import dev.patrickgold.florisboard.ime.io.FlorisRef
import dev.patrickgold.florisboard.ime.io.Storage
import dev.patrickgold.florisboard.ime.io.StorageController
import dev.patrickgold.florisboard.ime.io.readText
import dev.patrickgold.florisboard.lib.util.TimeUtils.javaLocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.florisboard.lib.snygg.SnyggStylesheet
import org.florisboard.lib.snygg.value.SnyggStaticColorValue
import java.time.LocalTime
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

const val WP_THEME_EXTENSION_ID = "io.github.supsm.wp_florisboard"
val WP_DAY_THEME_ID = ExtensionComponentName(WP_THEME_EXTENSION_ID, "wp_light")
val WP_NIGHT_THEME_ID = ExtensionComponentName(WP_THEME_EXTENSION_ID, "wp_dark")
private val LEGACY_DAY_THEME_ID = extCoreTheme("floris_day")
private val LEGACY_NIGHT_THEME_ID = extCoreTheme("floris_night")

internal fun resolveEffectiveThemeMode(
    themeMode: PreferredThemeMode,
    systemThemeMode: SystemThemeMode,
    sunriseTime: LocalTime,
    sunsetTime: LocalTime,
    localTime: LocalTime,
    syncWithWpLauncher: Boolean,
    wpTheme: WpLauncherThemeState?,
): EffectiveThemeMode {
    if (syncWithWpLauncher && wpTheme != null) {
        return if (wpTheme.isDarkTheme) EffectiveThemeMode.NIGHT else EffectiveThemeMode.DAY
    }
    return when (themeMode) {
        PreferredThemeMode.ALWAYS_DAY -> EffectiveThemeMode.DAY
        PreferredThemeMode.ALWAYS_NIGHT -> EffectiveThemeMode.NIGHT
        PreferredThemeMode.FOLLOW_SYSTEM -> when (systemThemeMode) {
            SystemThemeMode.NIGHT -> EffectiveThemeMode.NIGHT
            else -> EffectiveThemeMode.DAY
        }
        PreferredThemeMode.FOLLOW_TIME -> {
            if (localTime in sunriseTime..sunsetTime) {
                EffectiveThemeMode.DAY
            } else {
                EffectiveThemeMode.NIGHT
            }
        }
    }
}

internal fun resolveEffectiveThemeName(
    themeMode: EffectiveThemeMode,
    dayThemeId: ExtensionComponentName,
    nightThemeId: ExtensionComponentName,
    previewThemeId: ExtensionComponentName?,
    wpSyncActive: Boolean,
    hasWpThemeExtension: Boolean,
): ExtensionComponentName {
    if (previewThemeId != null) return previewThemeId
    return when (themeMode) {
        EffectiveThemeMode.DAY -> {
            if (wpSyncActive && hasWpThemeExtension && dayThemeId == LEGACY_DAY_THEME_ID) {
                WP_DAY_THEME_ID
            } else {
                dayThemeId
            }
        }
        EffectiveThemeMode.NIGHT -> {
            if (wpSyncActive && hasWpThemeExtension && nightThemeId == LEGACY_NIGHT_THEME_ID) {
                WP_NIGHT_THEME_ID
            } else {
                nightThemeId
            }
        }
    }
}

/**
 * Provides the [ThemeController] instance this composition tree is associated with.
 */
val LocalThemeController = staticCompositionLocalOf<ThemeController> {
    error("No theme controller is associated with this composition tree.")
}

/**
 * Core class which manages the keyboard theme. Note, that this does not affect the UI theme of the
 * Settings Activities.
 */
class ThemeController(
    storageController: StorageController,
    extensionController: ExtensionController,
    initialSystemThemeMode: SystemThemeMode = SystemThemeMode.UNKNOWN,
    val wpLauncherThemeState: StateFlow<WpLauncherThemeState?> = MutableStateFlow(null),
) {
    private val prefs by FlorisPreferenceStore
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val themeCache = ConcurrentHashMap<ExtensionComponentName, Theme>()

    val activeSystemThemeMode = MutableStateFlow(initialSystemThemeMode)
    val activePreviewThemeId = MutableStateFlow<ExtensionComponentName?>(null)
    val activePreviewTheme = MutableStateFlow<Theme?>(null)

    val effectiveThemeIndex = extensionController.activeIndex.map { extensionIndex ->
        val themeExtensions = buildMap(extensionIndex.extensions.size) {
            extensionIndex.extensions.forEach { (extensionId, extension) ->
                if (extension is ThemeExtension) {
                    put(extensionId, extension)
                }
            }
        }
        themeCache.clear()
        ThemeIndex(themeExtensions)
    }.stateIn(scope, SharingStarted.Eagerly, ThemeIndex(emptyMap()))

    private val activeWpThemeFlow = combine(
        prefs.theme.syncWithWpLauncher.asFlow(),
        wpLauncherThemeState,
    ) { syncEnabled, wpTheme ->
        if (syncEnabled) wpTheme else null
    }.distinctUntilChanged()

    val isWpLauncherSyncActive: StateFlow<Boolean> = activeWpThemeFlow
        .map { it != null }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    val effectiveAccentColor: StateFlow<Color> = combine(
        prefs.theme.accentColor.asFlow(),
        activeWpThemeFlow,
    ) { userAccent, wpTheme ->
        wpTheme?.accentColor ?: userAccent
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, Color.Unspecified)

    private val effectiveLocalTime = flow {
        while (true) {
            val now = LocalTime.now()
            emit(now)
            delay(1.minutes - now.second.seconds)
        }
    }

    private data class LocalThemeSchedule(
        val themeMode: PreferredThemeMode,
        val systemThemeMode: SystemThemeMode,
        val sunriseTime: LocalTime,
        val sunsetTime: LocalTime,
        val localTime: LocalTime,
    )

    private val localThemeSchedule = combine(
        prefs.theme.mode.asFlow(),
        activeSystemThemeMode,
        prefs.theme.sunriseTime.asFlow(),
        prefs.theme.sunsetTime.asFlow(),
        effectiveLocalTime,
    ) { themeMode, systemThemeMode, sunriseTime, sunsetTime, localTime ->
        LocalThemeSchedule(
            themeMode = themeMode,
            systemThemeMode = systemThemeMode,
            sunriseTime = sunriseTime.javaLocalTime,
            sunsetTime = sunsetTime.javaLocalTime,
            localTime = localTime,
        )
    }

    private val effectiveThemeMode = combine(
        localThemeSchedule,
        activeWpThemeFlow,
    ) { schedule, wpTheme ->
        resolveEffectiveThemeMode(
            themeMode = schedule.themeMode,
            systemThemeMode = schedule.systemThemeMode,
            sunriseTime = schedule.sunriseTime,
            sunsetTime = schedule.sunsetTime,
            localTime = schedule.localTime,
            syncWithWpLauncher = wpTheme != null,
            wpTheme = wpTheme,
        )
    }.distinctUntilChanged()

    private val wpSyncAndExtensionAvailable = combine(
        isWpLauncherSyncActive,
        effectiveThemeIndex,
    ) { wpSyncActive, themeIndex ->
        wpSyncActive to themeIndex.extensions.containsKey(WP_THEME_EXTENSION_ID)
    }.distinctUntilChanged()

    val effectiveThemeName: StateFlow<ExtensionComponentName> = combine(
        effectiveThemeMode,
        prefs.theme.dayThemeId.asFlow(),
        prefs.theme.nightThemeId.asFlow(),
        activePreviewThemeId,
        wpSyncAndExtensionAvailable,
    ) { themeMode, dayThemeId, nightThemeId, previewThemeId, (wpSyncActive, hasWpExt) ->
        resolveEffectiveThemeName(
            themeMode = themeMode,
            dayThemeId = dayThemeId,
            nightThemeId = nightThemeId,
            previewThemeId = previewThemeId,
            wpSyncActive = wpSyncActive,
            hasWpThemeExtension = hasWpExt,
        )
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, WP_NIGHT_THEME_ID)

    val effectiveTheme = combine(
        storageController.activeStorage,
        effectiveThemeIndex,
        effectiveThemeName,
        activePreviewTheme,
    ) { storage, themeIndex, themeName, previewThemeInfo ->
        if (previewThemeInfo != null) {
            return@combine previewThemeInfo
        }
        val cachedInfo = themeCache[themeName]
        if (cachedInfo != null && cachedInfo.storage === storage) {
            return@combine cachedInfo
        }
        val themeExt = themeIndex.extensions[themeName.extensionId] ?:
            return@combine Theme.DEFAULT.copy(
                loadFailure = LoadFailure(null, null, Exception("no extension with id ${themeName.extensionId} found"))
            )
        val themeExtRef = themeExt.sourceRef
        val themeConfig = themeExt.manifest.themes.find { it.id == themeName.componentId } ?:
            return@combine Theme.DEFAULT.copy(
                loadFailure = LoadFailure(themeExt.manifest, null, Exception("no component with id ${themeName.componentId} found"))
            )
        runCatching {
            val stylesheetRef = themeExtRef.subRef(themeConfig.stylesheetPath())
            val stylesheetJson = storage.readText(stylesheetRef)
            SnyggStylesheet.fromJson(stylesheetJson).getOrThrow()
        }.fold(
            onSuccess = { newStylesheet ->
                val newInfo = Theme(themeName, themeConfig, newStylesheet, themeExtRef, storage, null)
                themeCache[themeName] = newInfo
                newInfo
            },
            onFailure = { cause ->
                Theme.DEFAULT.copy(
                    loadFailure = LoadFailure(themeExt.manifest, themeConfig, cause)
                )
            },
        )
    }.stateIn(scope, SharingStarted.Eagerly, Theme.DEFAULT)

    data class ThemeIndex(
        val extensions: Map<String, ThemeExtension>,
    )

    data class Theme(
        val name: ExtensionComponentName,
        val config: ThemeExtension.ThemeComponent,
        val stylesheet: SnyggStylesheet,
        val extensionRef: FlorisRef?,
        val storage: Storage?,
        val loadFailure: LoadFailure?,
    ) {
        override fun toString(): String {
            return "ThemeInfo(name=$name, config=$config, extensionRef=$extensionRef)"
        }

        companion object {
            val DEFAULT = Theme(
                name = extCoreTheme("base"),
                config = ThemeExtension.ThemeComponent(id = "base", name = "Base", authors = listOf()),
                stylesheet = FlorisImeThemeBaseStyle,
                extensionRef = null,
                storage = null,
                loadFailure = null,
            )
        }
    }

    data class LoadFailure(
        val manifest: ThemeExtension.Manifest?,
        val component: ThemeExtension.ThemeComponent?,
        val cause: Throwable,
    )

    data class RemoteColors(
        val packageName: String,
        val colorPrimary: SnyggStaticColorValue?,
        val colorPrimaryVariant: SnyggStaticColorValue?,
        val colorSecondary: SnyggStaticColorValue?,
    ) {
        companion object {
            val DEFAULT = RemoteColors("undefined", null, null, null)
        }
    }
}
