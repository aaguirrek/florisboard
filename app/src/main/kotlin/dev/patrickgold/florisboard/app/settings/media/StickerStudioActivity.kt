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

package dev.patrickgold.florisboard.app.settings.media

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.AppTheme
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.apptheme.FlorisAppTheme
import dev.patrickgold.florisboard.ime.theme.LocalThemeController
import dev.patrickgold.florisboard.inferFlorisApplication
import dev.patrickgold.florisboard.lib.FlorisLocale
import org.florisboard.lib.compose.ProvideLocalizedResources
import org.florisboard.lib.kotlin.collectIn
import java.util.concurrent.atomic.AtomicBoolean

class StickerStudioActivity : ComponentActivity() {
    private val prefs by FlorisPreferenceStore
    private val appContext by lazy { inferFlorisApplication() }
    private var appTheme by mutableStateOf(AppTheme.AUTO)
    private var resourcesContext by mutableStateOf<android.content.Context?>(null)
    private var sharedUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        resourcesContext = this
        sharedUris = extractImageUris(intent)

        // Defer reading datastore prefs until FlorisApplication finishes loading (cold-start share safety)
        val isModelLoaded = AtomicBoolean(false)
        appContext.preferenceStoreLoaded.collectIn(lifecycleScope) { loaded ->
            if (!loaded || isModelLoaded.getAndSet(true)) return@collectIn

            prefs.other.settingsTheme.asFlow().collectIn(lifecycleScope) {
                appTheme = it
            }
            prefs.other.settingsLanguage.asFlow().collectIn(lifecycleScope) { tag ->
                val config = Configuration(resources.configuration)
                val locale = if (tag == "auto") FlorisLocale.default() else FlorisLocale.fromTag(tag)
                config.setLocale(locale.base)
                resourcesContext = createConfigurationContext(config)
            }

            setContent {
                val resCtx = resourcesContext ?: this@StickerStudioActivity
                ProvideLocalizedResources(
                    resCtx,
                    appName = R.string.app_name,
                ) {
                    CompositionLocalProvider(LocalThemeController provides appContext.themeController) {
                        FlorisAppTheme(theme = appTheme) {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                            ) {
                                StickerStudioScreen(
                                    initialSharedUris = sharedUris,
                                    onClose = { finish() },
                                    onSharedUrisConsumed = { sharedUris = emptyList() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appContext.wpLauncherThemeSync.refreshIfNeeded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractImageUris(intent)
        if (incoming.isNotEmpty()) {
            sharedUris = (sharedUris + incoming).distinct()
        }
    }

    private fun extractImageUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val uris = linkedSetOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.add(it)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.forEach {
                    uris.add(it)
                }
            }
        }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        }
        return uris.toList()
    }
}
