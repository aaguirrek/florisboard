/*
 * Copyright (C) 2025 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.ime.text.gestures

import android.content.Context
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchLayer
import dev.patrickgold.florisboard.ime.nlp.WordSuggestionCandidate
import dev.patrickgold.florisboard.inferFlorisApplication
import dev.patrickgold.florisboard.nlpManager
import dev.patrickgold.florisboard.subtypeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.k3lp.lib.text.K3String
import java.util.concurrent.atomic.AtomicLong

/**
 * Handles glide gesture classification using [K3GlideClassifier] and bridges
 * keyboard3 touch geometry with [NlpManager] and [ImeController].
 */
class GlideTypingManager(context: Context) : GlideTypingGesture.Listener {
    companion object {
        private const val MAX_SUGGESTION_COUNT = 8
    }

    private val prefs by FlorisPreferenceStore
    private val app = context.inferFlorisApplication()
    private val nlpManager by context.nlpManager()
    private val subtypeManager by context.subtypeManager()

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val classifier = K3GlideClassifier()
    private val glideSessionGen = AtomicLong(0L)
    private var pendingCommitJob: Job? = null
    private var lastTime = System.currentTimeMillis()
    private var loadedSubtypeId: Long? = null
    private var loadedCenters: List<GlideKeyCenter>? = null

    fun cancelPendingCommit() {
        glideSessionGen.incrementAndGet()
        pendingCommitJob?.cancel()
        pendingCommitJob = null
        classifier.clear()
    }

    override fun onGlideComplete(data: GlideTypingGesture.Detector.PointerData) {
        if (!prefs.glide.enabled.get()) {
            cancelPendingCommit()
            return
        }
        val expectedGen = glideSessionGen.incrementAndGet()
        pendingCommitJob?.cancel()
        pendingCommitJob = updateSuggestionsAsync(
            maxSuggestionsToShow = MAX_SUGGESTION_COUNT,
            commit = true,
            expectedGen = expectedGen,
        ) {
            classifier.clear()
        }
    }

    override fun onGlideCancelled() {
        cancelPendingCommit()
    }

    override fun onGlideAddPoint(point: GlideTypingGesture.Detector.Position) {
        if (!prefs.glide.enabled.get()) return
        classifier.addPoint(point.x, point.y)

        val time = System.currentTimeMillis()
        if (prefs.glide.showPreview.get() && time - lastTime > prefs.glide.previewRefreshDelay.get()) {
            val expectedGen = glideSessionGen.get()
            updateSuggestionsAsync(
                maxSuggestionsToShow = 1,
                commit = false,
                expectedGen = expectedGen,
            ) {}
            lastTime = time
        }
    }

    /**
     * Updates the internal classifier with the normalized [TouchLayer] key centers
     * and dictionary words for the active [subtype].
     */
    fun setKeyboardLayout(layer: TouchLayer, subtype: Subtype = subtypeManager.activeSubtype) {
        val centers = extractGlideKeyCenters(layer)
        if (centers.isEmpty()) return
        if (loadedSubtypeId == subtype.id && loadedCenters == centers && classifier.isReady) return
        loadedSubtypeId = subtype.id
        loadedCenters = centers

        scope.launch {
            val words = nlpManager.getListOfWords(subtype)
            if (words.isEmpty()) return@launch
            val freqMap = HashMap<String, Double>(words.size)
            for (word in words) {
                freqMap[word] = nlpManager.getFrequencyForWord(subtype, word)
            }
            classifier.setLayoutAndDictionary(centers, freqMap)
        }
    }

    private fun updateSuggestionsAsync(
        maxSuggestionsToShow: Int,
        commit: Boolean,
        expectedGen: Long,
        callback: (Boolean) -> Unit,
    ): Job? {
        if (!classifier.isReady) {
            callback.invoke(false)
            return null
        }

        return scope.launch {
            val classified = classifier.classify(MAX_SUGGESTION_COUNT)
            withContext(Dispatchers.Main) {
                if (glideSessionGen.get() != expectedGen) {
                    callback.invoke(false)
                    return@withContext
                }
                val candidates = classified
                    .take(maxSuggestionsToShow.coerceAtLeast(1))
                    .map { (word, score) ->
                        WordSuggestionCandidate(
                            text = word,
                            confidence = score,
                            isEligibleForAutoCommit = false,
                        )
                    }

                if (candidates.isNotEmpty()) {
                    if (commit) {
                        val top = candidates.first()
                        app.imeController.updateStateBlocking {
                            emitCompletion(top)
                        }
                        nlpManager.suggestDirectly(candidates.drop(1))
                    } else {
                        nlpManager.suggestDirectly(candidates)
                    }
                    callback.invoke(true)
                } else {
                    callback.invoke(false)
                }
            }
        }
    }
}

internal fun extractGlideKeyCenters(layer: TouchLayer): List<GlideKeyCenter> {
    return buildList {
        for (key in layer.keys) {
            val output = key.attrs.output as? K3String ?: continue
            val str = output.toText()
            if (str.length == 1 && str[0].isLetter()) {
                add(
                    GlideKeyCenter(
                        char = str[0].lowercaseChar(),
                        x = key.bounds.center.x,
                        y = key.bounds.center.y,
                    )
                )
            }
        }
    }
}
