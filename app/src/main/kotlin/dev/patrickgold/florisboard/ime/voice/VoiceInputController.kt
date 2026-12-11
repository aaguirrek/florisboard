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

package dev.patrickgold.florisboard.ime.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceInputState {
    data class Idle(val lastCommitted: String = "") : VoiceInputState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceInputState
    data class Processing(val partialText: String = "") : VoiceInputState
    data class Error(val message: String, val needsPermission: Boolean = false) : VoiceInputState
}

class VoiceInputController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isDestroyed = false

    private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle())
    val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRecognitionAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    fun startListening(localeTag: String) {
        mainHandler.post {
            if (isDestroyed) return@post
            if (!hasRecordPermission()) {
                _state.value = VoiceInputState.Error(
                    message = "Microphone permission is required for integrated voice dictation.",
                    needsPermission = true,
                )
                return@post
            }
            if (!isRecognitionAvailable()) {
                _state.value = VoiceInputState.Error(
                    message = "On-device or system speech recognition service is unavailable.",
                    needsPermission = false,
                )
                return@post
            }

            runCatching {
                ensureRecognizer().startListening(buildRecognizerIntent(localeTag))
                _state.value = VoiceInputState.Listening()
            }.onFailure { err ->
                _state.value = VoiceInputState.Error(
                    message = err.localizedMessage ?: "Failed to start voice recognition.",
                    needsPermission = false,
                )
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isDestroyed) return@post
            runCatching { speechRecognizer?.stopListening() }
            val currentPartial = when (val s = _state.value) {
                is VoiceInputState.Listening -> s.partialText
                is VoiceInputState.Processing -> s.partialText
                else -> ""
            }
            _state.value = VoiceInputState.Processing(currentPartial)
        }
    }

    fun cancel() {
        mainHandler.post {
            if (isDestroyed) return@post
            runCatching { speechRecognizer?.cancel() }
            _state.value = VoiceInputState.Idle()
        }
    }

    fun destroy() {
        mainHandler.post {
            isDestroyed = true
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }

    private fun buildRecognizerIntent(localeTag: String): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (localeTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        speechRecognizer?.let { return it }
        return SpeechRecognizer.createSpeechRecognizer(context).also { recognizer ->
            recognizer.setRecognitionListener(listener)
            speechRecognizer = recognizer
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            val current = _state.value
            val partial = (current as? VoiceInputState.Listening)?.partialText.orEmpty()
            _state.value = VoiceInputState.Listening(partialText = partial, rmsDb = 0f)
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            val current = _state.value
            if (current is VoiceInputState.Listening) {
                _state.value = current.copy(rmsDb = rmsdB)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            val current = _state.value
            val partial = (current as? VoiceInputState.Listening)?.partialText.orEmpty()
            _state.value = VoiceInputState.Processing(partial)
        }

        override fun onError(error: Int) {
            val needsPermission = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> "Voice client error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network speech error."
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Tap microphone to retry."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
                SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap microphone to retry."
                else -> "Speech recognition error ($error)."
            }
            _state.value = VoiceInputState.Error(message = message, needsPermission = needsPermission)
        }

        override fun onResults(results: Bundle?) {
            val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            if (best.isNotEmpty()) {
                onTranscriptReady(best)
            }
            _state.value = VoiceInputState.Idle(lastCommitted = best)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
                .orEmpty()
            val current = _state.value
            if (current is VoiceInputState.Listening) {
                _state.value = current.copy(partialText = partial)
            } else if (current is VoiceInputState.Processing && partial.isNotEmpty()) {
                _state.value = current.copy(partialText = partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
