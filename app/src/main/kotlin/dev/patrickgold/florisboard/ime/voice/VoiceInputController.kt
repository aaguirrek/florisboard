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
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.BuildConfig
import dev.patrickgold.florisboard.ime.assist.AudioTranscriptionResult
import dev.patrickgold.florisboard.ime.assist.GeminiHeliumClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface VoiceInputState {
    data class Idle(val lastCommitted: String = "") : VoiceInputState
    data class Listening(
        val partialText: String = "",
        val rmsDb: Float = 0f,
        val elapsedSeconds: Int = 0,
        val usingGemini: Boolean = false,
    ) : VoiceInputState
    data class Processing(
        val partialText: String = "",
        val usingGemini: Boolean = false,
    ) : VoiceInputState
    data class Error(val message: String, val needsPermission: Boolean = false) : VoiceInputState
}

class VoiceInputController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionCounter = AtomicLong(0L)
    private val stopRequested = AtomicBoolean(false)

    private var recordingJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isDestroyed = false
    private var activeSessionUsesGemini = false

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

    fun startListening(localeTag: String, isIncognito: Boolean = false) {
        mainHandler.post {
            if (isDestroyed) return@post
            if (!hasRecordPermission()) {
                _state.value = VoiceInputState.Error(
                    message = "Se necesita permiso de micrófono para el dictado por voz.",
                    needsPermission = true,
                )
                return@post
            }

            val sessionId = sessionCounter.incrementAndGet()
            stopRequested.set(false)
            recordingJob?.cancel()
            recordingJob = null
            runCatching { speechRecognizer?.cancel() }

            val useGemini = !isIncognito && BuildConfig.GEMINI_API_KEY.isNotBlank()
            activeSessionUsesGemini = useGemini
            if (useGemini) {
                startGeminiRecording(sessionId, localeTag)
            } else {
                startSystemSpeechRecognizer(localeTag)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isDestroyed) return@post
            stopRequested.set(true)
            if (activeSessionUsesGemini) {
                if (_state.value is VoiceInputState.Listening) {
                    _state.value = VoiceInputState.Processing(usingGemini = true)
                }
            } else if (_state.value is VoiceInputState.Listening) {
                runCatching { speechRecognizer?.stopListening() }
                val currentPartial = (_state.value as? VoiceInputState.Listening)?.partialText.orEmpty()
                _state.value = VoiceInputState.Processing(partialText = currentPartial, usingGemini = false)
            }
        }
    }

    fun cancel() {
        mainHandler.post {
            if (isDestroyed) return@post
            sessionCounter.incrementAndGet()
            stopRequested.set(true)
            activeSessionUsesGemini = false
            recordingJob?.cancel()
            recordingJob = null
            runCatching { speechRecognizer?.cancel() }
            _state.value = VoiceInputState.Idle()
        }
    }

    fun destroy() {
        sessionCounter.incrementAndGet()
        stopRequested.set(true)
        isDestroyed = true
        recordingJob?.cancel()
        recordingJob = null
        ioScope.cancel()
        mainHandler.post {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGeminiRecording(sessionId: Long, localeTag: String) {
        _state.value = VoiceInputState.Listening(usingGemini = true)
        recordingJob = ioScope.launch {
            val minBufBytes = AudioRecord.getMinBufferSize(
                WavAudioEncoder.SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBufBytes <= 0) {
                fallbackToSystemOrError(sessionId, localeTag, "No se pudo inicializar el micrófono.")
                return@launch
            }
            val readShortsCount = (maxOf(minBufBytes, 4096) / 2).coerceAtLeast(1024)
            val recorder = createAudioRecorder(readShortsCount * 2)
            if (recorder == null) {
                fallbackToSystemOrError(sessionId, localeTag, "No se pudo abrir el micrófono.")
                return@launch
            }

            val pcmOut = ByteArrayOutputStream(minOf(WavAudioEncoder.MAX_PCM_BYTES, 128 * 1024))
            val sampleBuffer = ShortArray(readShortsCount)
            val startedAtMs = System.currentTimeMillis()
            var hasSpoken = false
            var lastSpeechAtMs = startedAtMs
            var timedOutNoSpeech = false
            var lastUiUpdateMs = 0L

            try {
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    fallbackToSystemOrError(sessionId, localeTag, "No se pudo iniciar la grabación de audio.")
                    return@launch
                }

                while (
                    isActive &&
                    sessionCounter.get() == sessionId &&
                    !stopRequested.get() &&
                    pcmOut.size() < WavAudioEncoder.MAX_PCM_BYTES
                ) {
                    val readCount = recorder.read(sampleBuffer, 0, sampleBuffer.size)
                    if (readCount <= 0) {
                        if (readCount < 0) break
                        continue
                    }
                    val rms = WavAudioEncoder.computeNormalizedRms(sampleBuffer, readCount)
                    val now = System.currentTimeMillis()
                    if (rms >= WavAudioEncoder.SPEECH_RMS_THRESHOLD) {
                        hasSpoken = true
                        lastSpeechAtMs = now
                    }
                    val remainingBytes = WavAudioEncoder.MAX_PCM_BYTES - pcmOut.size()
                    val chunkBytes = WavAudioEncoder.shortsToLittleEndianPcm(sampleBuffer, readCount)
                    val bytesToWrite = minOf(chunkBytes.size, remainingBytes)
                    if (bytesToWrite > 0) {
                        pcmOut.write(chunkBytes, 0, bytesToWrite)
                    }

                    val elapsedMs = now - startedAtMs
                    if (now - lastUiUpdateMs >= 80L) {
                        lastUiUpdateMs = now
                        val elapsedSec = (elapsedMs / 1000L).toInt()
                        if (sessionCounter.get() == sessionId && !stopRequested.get()) {
                            _state.value = VoiceInputState.Listening(
                                rmsDb = rms,
                                elapsedSeconds = elapsedSec,
                                usingGemini = true,
                            )
                        }
                    }

                    if (hasSpoken && (now - lastSpeechAtMs) >= WavAudioEncoder.TRAILING_SILENCE_MS) {
                        break
                    }
                    if (!hasSpoken && elapsedMs >= WavAudioEncoder.INITIAL_NO_SPEECH_TIMEOUT_MS) {
                        timedOutNoSpeech = true
                        break
                    }
                }
            } catch (_: Throwable) {
                if (sessionCounter.get() == sessionId && !isDestroyed) {
                    _state.value = VoiceInputState.Error("Error durante la grabación de audio.")
                }
                return@launch
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }

            if (isDestroyed || sessionCounter.get() != sessionId) return@launch

            if (!hasSpoken && timedOutNoSpeech) {
                _state.value = VoiceInputState.Error("No se detectó voz. Toca el micrófono para reintentar.")
                return@launch
            }

            val pcmBytes = pcmOut.toByteArray()
            if (pcmBytes.size < WavAudioEncoder.MIN_PCM_BYTES) {
                _state.value = VoiceInputState.Error("Audio demasiado corto. Habla un poco más e inténtalo de nuevo.")
                return@launch
            }

            _state.value = VoiceInputState.Processing(usingGemini = true)
            val wavBytes = WavAudioEncoder.encodePcm16MonoToWav(pcmBytes, WavAudioEncoder.SAMPLE_RATE_HZ)
            val result = GeminiHeliumClient.transcribeAudio(
                wavBytes = wavBytes,
                localeTag = localeTag,
                isIncognito = false,
            )

            mainHandler.post {
                if (isDestroyed || sessionCounter.get() != sessionId) return@post
                when (result) {
                    is AudioTranscriptionResult.Success -> {
                        val cleaned = result.text.trim()
                        if (cleaned.isNotEmpty()) {
                            onTranscriptReady(cleaned)
                            _state.value = VoiceInputState.Idle(lastCommitted = cleaned)
                        } else {
                            _state.value = VoiceInputState.Error("No se detectó voz. Toca el micrófono para reintentar.")
                        }
                    }
                    AudioTranscriptionResult.NoSpeech -> {
                        _state.value = VoiceInputState.Error("No se detectó voz. Toca el micrófono para reintentar.")
                    }
                    is AudioTranscriptionResult.Unavailable -> {
                        _state.value = VoiceInputState.Error(
                            "No se pudo transcribir con Cortana. Revisa tu conexión o usa el IME del sistema.",
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecorder(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    WavAudioEncoder.SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                )
            }.getOrNull()
            if (candidate != null) {
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate
                }
                runCatching { candidate.release() }
            }
        }
        return null
    }

    private fun fallbackToSystemOrError(sessionId: Long, localeTag: String, errorMessage: String) {
        mainHandler.post {
            if (isDestroyed || sessionCounter.get() != sessionId) return@post
            if (isRecognitionAvailable()) {
                activeSessionUsesGemini = false
                startSystemSpeechRecognizer(localeTag)
            } else {
                _state.value = VoiceInputState.Error(errorMessage)
            }
        }
    }

    private fun startSystemSpeechRecognizer(localeTag: String) {
        if (!isRecognitionAvailable()) {
            _state.value = VoiceInputState.Error(
                message = "El servicio de reconocimiento de voz del sistema no está disponible.",
                needsPermission = false,
            )
            return
        }
        runCatching {
            ensureRecognizer().startListening(buildRecognizerIntent(localeTag))
            _state.value = VoiceInputState.Listening(usingGemini = false)
        }.onFailure { err ->
            _state.value = VoiceInputState.Error(
                message = err.localizedMessage ?: "No se pudo iniciar el reconocimiento de voz.",
                needsPermission = false,
            )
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
            if (isDestroyed || activeSessionUsesGemini) return
            val current = _state.value
            val partial = (current as? VoiceInputState.Listening)?.partialText.orEmpty()
            _state.value = VoiceInputState.Listening(partialText = partial, rmsDb = 0f, usingGemini = false)
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            if (isDestroyed || activeSessionUsesGemini) return
            val current = _state.value
            if (current is VoiceInputState.Listening && !current.usingGemini) {
                _state.value = current.copy(rmsDb = rmsdB)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (isDestroyed || activeSessionUsesGemini) return
            val current = _state.value
            val partial = (current as? VoiceInputState.Listening)?.partialText.orEmpty()
            _state.value = VoiceInputState.Processing(partialText = partial, usingGemini = false)
        }

        override fun onError(error: Int) {
            if (isDestroyed || activeSessionUsesGemini) return
            val needsPermission = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Error al grabar el audio."
                SpeechRecognizer.ERROR_CLIENT -> "Error del cliente de voz."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permiso de micrófono denegado."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Error de red en el reconocimiento de voz."
                SpeechRecognizer.ERROR_NO_MATCH -> "No se detectó voz. Toca el micrófono para reintentar."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El reconocedor de voz está ocupado."
                SpeechRecognizer.ERROR_SERVER -> "Error del servidor de reconocimiento de voz."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tiempo de escucha agotado. Toca el micrófono para reintentar."
                else -> "Error de reconocimiento de voz ($error)."
            }
            _state.value = VoiceInputState.Error(message = message, needsPermission = needsPermission)
        }

        override fun onResults(results: Bundle?) {
            if (isDestroyed || activeSessionUsesGemini) return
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
            if (isDestroyed || activeSessionUsesGemini) return
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { it.isNotBlank() }
                .orEmpty()
            val current = _state.value
            if (current is VoiceInputState.Listening && !current.usingGemini) {
                _state.value = current.copy(partialText = partial)
            } else if (current is VoiceInputState.Processing && !current.usingGemini && partial.isNotEmpty()) {
                _state.value = current.copy(partialText = partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
