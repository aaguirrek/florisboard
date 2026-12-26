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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.florisboard.lib.snygg.SnyggAnnotationRule
import org.florisboard.lib.snygg.SnyggSinglePropertySet
import org.florisboard.lib.snygg.SnyggSinglePropertySetEditor
import org.florisboard.lib.snygg.SnyggStylesheet
import org.florisboard.lib.snygg.value.SnyggStaticColorValue
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

const val WP_LAUNCHER_PACKAGE = "com.aistudio.metro82launcher.vqkrmx"
const val WP_THEME_SYNC_AUTHORITY = "com.aistudio.metro82launcher.vqkrmx.theme_sync"
const val WP_THEME_SYNC_PATH = "theme"
val WP_THEME_SYNC_URI: Uri by lazy {
    Uri.parse("content://$WP_THEME_SYNC_AUTHORITY/$WP_THEME_SYNC_PATH")
}

const val WP_THEME_COL_IS_DARK = "is_dark_theme"
const val WP_THEME_COL_ACCENT_ID = "accent_color_id"
const val WP_THEME_COL_ACCENT_ARGB = "accent_color_argb"

private const val VAR_ACCENT_COLOR = "--accent-color"
private const val VAR_ACCENT_COLOR_PRESSED = "--accent-color-pressed"
private const val VAR_ACCENT_COLOR_GLIDE = "--accent-color-glide"
private const val OPAQUE_ALPHA_MASK = 0xFF000000.toInt()
private const val PRESSED_DARKEN_FACTOR = 0.76f
private const val RETRY_MIN_INTERVAL_MS = 5_000L

private val WP_THEME_PROJECTION = arrayOf(
    WP_THEME_COL_IS_DARK,
    WP_THEME_COL_ACCENT_ID,
    WP_THEME_COL_ACCENT_ARGB,
)

data class WpLauncherThemeState(
    val isDarkTheme: Boolean,
    val accentColorId: String,
    val accentColor: Color,
) {
    fun accentColorHex(): String {
        val rgb = accentColor.toArgb() and 0xFFFFFF
        return String.format(Locale.ROOT, "#%06X", rgb)
    }
}

internal fun parseWpThemeCursorRow(
    isDarkInt: Int,
    accentId: String?,
    accentArgb: Int,
): WpLauncherThemeState {
    val cleanId = accentId?.trim()?.takeIf { it.isNotEmpty() } ?: "cobalt"
    val opaqueColor = Color(accentArgb or OPAQUE_ALPHA_MASK)
    return WpLauncherThemeState(
        isDarkTheme = isDarkInt != 0,
        accentColorId = cleanId,
        accentColor = opaqueColor,
    )
}

internal fun darkenAccentForPressed(accentColor: Color): Color {
    return Color(
        red = (accentColor.red * PRESSED_DARKEN_FACTOR).coerceIn(0f, 1f),
        green = (accentColor.green * PRESSED_DARKEN_FACTOR).coerceIn(0f, 1f),
        blue = (accentColor.blue * PRESSED_DARKEN_FACTOR).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

internal fun SnyggStylesheet.withWpAccentOverride(
    accentColor: Color,
    isNightTheme: Boolean,
): SnyggStylesheet {
    if (accentColor == Color.Unspecified) return this
    val definesSet = rules[SnyggAnnotationRule.Defines] as? SnyggSinglePropertySet ?: return this
    if (!definesSet.properties.containsKey(VAR_ACCENT_COLOR)) return this

    val pureAccent = accentColor.copy(alpha = 1f)
    val pressedAccent = darkenAccentForPressed(pureAccent)
    val glideAccent = pureAccent.copy(alpha = if (isNightTheme) 0.35f else 0.30f)

    val existingAccent = (definesSet.properties[VAR_ACCENT_COLOR] as? SnyggStaticColorValue)?.color
    val hasPressedVar = definesSet.properties.containsKey(VAR_ACCENT_COLOR_PRESSED)
    val hasGlideVar = definesSet.properties.containsKey(VAR_ACCENT_COLOR_GLIDE)
    val existingPressed = (definesSet.properties[VAR_ACCENT_COLOR_PRESSED] as? SnyggStaticColorValue)?.color
    val existingGlide = (definesSet.properties[VAR_ACCENT_COLOR_GLIDE] as? SnyggStaticColorValue)?.color

    val alreadyMatches = existingAccent == pureAccent &&
        (!hasPressedVar || existingPressed == pressedAccent) &&
        (!hasGlideVar || existingGlide == glideAccent)
    if (alreadyMatches) return this

    val editor = edit()
    val definesEditor = editor.rules[SnyggAnnotationRule.Defines] as? SnyggSinglePropertySetEditor ?: return this
    definesEditor.properties[VAR_ACCENT_COLOR] = SnyggStaticColorValue(pureAccent)
    if (hasPressedVar) {
        definesEditor.properties[VAR_ACCENT_COLOR_PRESSED] = SnyggStaticColorValue(pressedAccent)
    }
    if (hasGlideVar) {
        definesEditor.properties[VAR_ACCENT_COLOR_GLIDE] = SnyggStaticColorValue(glideAccent)
    }
    return editor.build()
}

class WpLauncherThemeSync(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<WpLauncherThemeState?>(null)
    val state: StateFlow<WpLauncherThemeState?> = _state.asStateFlow()

    private val refreshSignals = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val started = AtomicBoolean(false)
    private val observerRegistered = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)
    private val lastRetryElapsedMs = AtomicLong(0L)

    private val contentObserver = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            refreshSignals.tryEmit(Unit)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            refreshSignals.tryEmit(Unit)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart ?: return
            if (pkg != WP_LAUNCHER_PACKAGE) return
            when (intent.action) {
                Intent.ACTION_PACKAGE_REMOVED -> {
                    val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    if (!isReplacing) {
                        unregisterObserverSafely()
                        _state.value = null
                    }
                }
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REPLACED -> {
                    unregisterObserverSafely()
                    lastRetryElapsedMs.set(0L)
                    refreshSignals.tryEmit(Unit)
                }
            }
        }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            refreshSignals.collectLatest {
                syncNowIo()
            }
        }
        registerPackageReceiverSafely()
        lastRetryElapsedMs.set(SystemClock.elapsedRealtime())
        refreshSignals.tryEmit(Unit)
    }

    fun refreshIfNeeded() {
        if (!started.get()) return
        if (observerRegistered.get() && _state.value != null) return
        val now = SystemClock.elapsedRealtime()
        val prev = lastRetryElapsedMs.get()
        if (prev != 0L && now - prev < RETRY_MIN_INTERVAL_MS) return
        if (lastRetryElapsedMs.compareAndSet(prev, now)) {
            refreshSignals.tryEmit(Unit)
        }
    }

    fun stop() {
        if (!started.compareAndSet(true, false)) return
        unregisterObserverSafely()
        unregisterPackageReceiverSafely()
        scope.cancel()
    }

    private fun syncNowIo() {
        if (!observerRegistered.get()) {
            try {
                appContext.contentResolver.registerContentObserver(
                    WP_THEME_SYNC_URI,
                    false,
                    contentObserver,
                )
                observerRegistered.set(true)
            } catch (_: SecurityException) {
                observerRegistered.set(false)
                _state.value = null
                return
            } catch (_: IllegalArgumentException) {
                observerRegistered.set(false)
                _state.value = null
                return
            } catch (_: Exception) {
                observerRegistered.set(false)
                _state.value = null
                return
            }
        }

        val fetched = try {
            appContext.contentResolver.query(
                WP_THEME_SYNC_URI,
                WP_THEME_PROJECTION,
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val darkIdx = cursor.getColumnIndex(WP_THEME_COL_IS_DARK)
                val idIdx = cursor.getColumnIndex(WP_THEME_COL_ACCENT_ID)
                val argbIdx = cursor.getColumnIndex(WP_THEME_COL_ACCENT_ARGB)
                if (darkIdx < 0 || idIdx < 0 || argbIdx < 0) return@use null
                if (cursor.isNull(darkIdx) || cursor.isNull(argbIdx)) return@use null
                parseWpThemeCursorRow(
                    isDarkInt = cursor.getInt(darkIdx),
                    accentId = cursor.getString(idIdx),
                    accentArgb = cursor.getInt(argbIdx),
                )
            }
        } catch (_: SecurityException) {
            unregisterObserverSafely()
            null
        } catch (_: Exception) {
            unregisterObserverSafely()
            null
        }

        if (fetched == null && observerRegistered.get()) {
            unregisterObserverSafely()
        }
        _state.value = fetched
    }

    private fun registerPackageReceiverSafely() {
        if (receiverRegistered.get()) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                packageReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            receiverRegistered.set(true)
        }
    }

    private fun unregisterPackageReceiverSafely() {
        if (!receiverRegistered.compareAndSet(true, false)) return
        runCatching {
            appContext.unregisterReceiver(packageReceiver)
        }
    }

    private fun unregisterObserverSafely() {
        if (!observerRegistered.compareAndSet(true, false)) return
        runCatching {
            appContext.contentResolver.unregisterContentObserver(contentObserver)
        }
    }
}
